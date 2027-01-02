package echo.music.iad1tya.generate

import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.daos.RecommendationExclusionDao
import echo.music.iad1tya.db.daos.SongPlayStatsDao
import echo.music.iad1tya.db.entities.SongPlayStatsEntity
import echo.music.iad1tya.utils.lastfm.LastFmTasteApi
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

const val SIMILAR_TRACK_BONUS = 2.0f
const val SIMILAR_ARTIST_BONUS = 1.0f
const val TAG_MATCH_BONUS = 1.5f
const val GENRE_MATCH_BONUS = 1.0f

fun scoreCandidateWithExternals(
  baseScore: Float,
  isSimilarTrack: Boolean = false,
  isSimilarArtist: Boolean = false,
  matchesTopGenre: Boolean = false,
  matchesGenrePreference: Boolean = false,
): Float {
  var score = baseScore
  if (isSimilarTrack) score += SIMILAR_TRACK_BONUS
  if (isSimilarArtist) score += SIMILAR_ARTIST_BONUS
  if (matchesTopGenre) score += TAG_MATCH_BONUS
  if (matchesGenrePreference) score += GENRE_MATCH_BONUS
  return score
}

@Singleton
open class RecommendationEngine
@Inject
constructor(
  private val songPlayStatsDao: SongPlayStatsDao,
  private val recommendationExclusionDao: RecommendationExclusionDao,
  private val tasteProfileProvider: TasteProfileProvider,
  private val lastFmTasteApi: LastFmTasteApi,
  private val genresRepository: GenresRepository? = null,
  private val database: MusicDatabase? = null,
) : LocalTasteEngine(songPlayStatsDao, recommendationExclusionDao, database) {
  var allowNullDatabaseForTesting: Boolean = false

  private val _lastReasons = MutableStateFlow<Map<String, RecommendationReason>>(emptyMap())
  /** Transparent "Why this track?" metadata for the most recently generated mix. */
  val lastReasons: StateFlow<Map<String, RecommendationReason>> = _lastReasons.asStateFlow()

  override suspend fun generate(count: Int): Result<String> =
    withContext(Dispatchers.IO) {
      try {
        val exclusions = recommendationExclusionDao.getAll().map { it.trackKey }.toSet()
        val timeOfDay = currentTimeOfDay()
        val now = System.currentTimeMillis()
        val thirtyDaysAgo = now - 30L * 86_400_000L

        val recentStats =
          songPlayStatsDao.mostPlayedSince(thirtyDaysAgo, limit = 100).ifEmpty {
            songPlayStatsDao.recentlyPlayed(limit = 20)
          }

        val likedSongs = database?.likedSongsByRowIdAsc()?.firstOrNull().orEmpty()
        val likedKeys =
          likedSongs
            .map { song ->
              trackKeyOf(song.song.title, song.artists.joinToString(", ") { it.name })
            }
            .toSet()
        val hiddenSongIds =
          likedSongs.filter { it.song.hideFromQuickPicks }.map { it.song.id }.toSet()

        // Cold-start fallback when song_play_stats is empty: bootstrap from liked songs / YT home.
        if (recentStats.isEmpty()) {
          val coldCandidates = buildColdStartCandidates(likedSongs.map { it.song.id }, exclusions)
          if (coldCandidates.isEmpty()) {
            return@withContext Result.failure(
              IllegalStateException("No listening history available yet"),
            )
          }
          val scoredCold =
            coldCandidates.map {
              RecommendationScorer.scoreCandidate(
                song = it,
                localStats = null,
                isLiked = false,
                isFromYouTubeRelated = true,
                nowMs = now,
                timeOfDay = timeOfDay,
              )
            }
          val picked = RecommendationScorer.rerankWithDiversity(scoredCold, count)
          if (picked.isEmpty()) {
            return@withContext Result.failure(
              IllegalStateException("No listening history available yet"),
            )
          }
          val playlistId = "local_taste_daily_mix"
          if (database == null && !allowNullDatabaseForTesting) {
            return@withContext Result.failure(
              IllegalStateException("Database not available to persist playlist"),
            )
          }
          _lastReasons.value =
            picked.associate {
              it.song.id to RecommendationReason(it.song.id, it.reason, it.isDiscovery)
            }
          persistPlaylist(playlistId, "Taste Mix (Starter)", picked.map { it.song })
          return@withContext Result.success(playlistId)
        }

        val eligibleSeeds =
          recentStats
            .filter { it.trackKey !in exclusions && applyCandidateFilter(it) }
            .sortedByDescending {
              RecommendationScorer.scoreLocalTrack(it, it.trackKey in likedKeys, now, timeOfDay)
            }

        if (eligibleSeeds.isEmpty()) {
          return@withContext Result.failure(
            IllegalStateException("All candidate tracks have been excluded"),
          )
        }

        // Load audio context (BPM + Camelot key) for the top seed when cached in Room.
        val topSeedAudio =
          eligibleSeeds.firstOrNull()?.videoId?.let { vid ->
            runCatching {
              database?.beatInfo(vid)?.let { info ->
                if (info.confidence >= 0.3f) {
                  AudioMatchContext(
                    bpm = info.bpm.takeIf { it > 0f },
                    keyPitchClass = info.keyPitchClass,
                    keyIsMinor = info.keyIsMinor,
                  )
                } else {
                  null
                }
              }
            }
              .getOrNull()
          }

        // 1. Fetch taste profile (cached 1hr) and normalized top genres.
        val tasteProfile = runCatching { tasteProfileProvider.get() }.getOrNull()
        val userGenreWeights = mutableMapOf<String, Float>()
        tasteProfile?.topGenres?.forEachIndexed { idx, g ->
          val norm = ((tasteProfile.topGenres.size - idx).toFloat() / tasteProfile.topGenres.size)
          val k = g.trim().lowercase()
          userGenreWeights[k] = maxOf(userGenreWeights[k] ?: 0f, norm)
        }
        genresRepository?.let { repo ->
          runCatching {
            repo.topGenres(15).forEach { gw ->
              val k = gw.genre.trim().lowercase()
              userGenreWeights[k] = maxOf(userGenreWeights[k] ?: 0f, gw.weight.coerceIn(0f, 1f))
            }
          }
        }

        // 2. Fetch Last.fm external signals in parallel, keeping actual match scores!
        val topSeeds = eligibleSeeds.take(3)
        val similarTrackMatch = mutableMapOf<String, Float>()
        val similarArtistMatch = mutableMapOf<String, Float>()
        val externalCandidates = mutableListOf<SongItem>()
        val ytSearchLimiter = Semaphore(4)

        try {
          coroutineScope {
            val externalResults =
              topSeeds
                .map { seed ->
                  async {
                    val tracksRes = lastFmTasteApi.getSimilarTracks(seed.artist, seed.title)
                    val artistsRes = lastFmTasteApi.getSimilarArtists(seed.artist)
                    Triple(
                      seed,
                      tracksRes.getOrNull().orEmpty(),
                      artistsRes.getOrNull().orEmpty(),
                    )
                  }
                }
                .awaitAll()

            val tracksToResolve = mutableListOf<Pair<String, String>>()
            val seenResolveKeys = mutableSetOf<String>()
            for ((_, tracks, artists) in externalResults) {
              for (t in tracks) {
                val key = trackKeyOf(t.name, t.artist)
                val match = (t.match ?: 0.5).toFloat().coerceIn(0f, 1f)
                similarTrackMatch[key] = maxOf(similarTrackMatch[key] ?: 0f, match)
              }
              for (a in artists) {
                val name = a.name.trim().lowercase()
                val match = (a.match ?: 0.5).toFloat().coerceIn(0f, 1f)
                similarArtistMatch[name] = maxOf(similarArtistMatch[name] ?: 0f, match)
              }
              for (track in tracks.sortedByDescending { it.match ?: 0.0 }.take(5)) {
                val key = trackKeyOf(track.name, track.artist)
                if (key !in exclusions && seenResolveKeys.add(key)) {
                  tracksToResolve.add(track.artist to track.name)
                }
              }
            }

            val resolved =
              tracksToResolve
                .take(12)
                .map { (artist, name) ->
                  async {
                    ytSearchLimiter.withPermit {
                      withTimeoutOrNull(4000L) {
                        runCatching {
                          YouTube.search(
                              query = "$artist $name",
                              filter = YouTube.SearchFilter.FILTER_SONG,
                            )
                            .getOrNull()
                            ?.items
                            ?.filterIsInstance<SongItem>()
                            ?.firstOrNull()
                        }
                          .getOrNull()
                      }
                    }
                  }
                }
                .awaitAll()
                .filterNotNull()
            externalCandidates.addAll(resolved)
          }
        } catch (e: Exception) {
          Timber.d(e, "External signal expansion failed, continuing with local seeds")
        }

        // 3. Local YouTube related expansion in parallel across top 5 seeds.
        val seedVideoIds = eligibleSeeds.mapNotNull { it.videoId }.distinct().take(5)
        val localCandidateIds = mutableSetOf<String>()
        val localCandidates = mutableListOf<SongItem>()

        coroutineScope {
          val fetched =
            seedVideoIds
              .map { videoId ->
                async {
                  withTimeoutOrNull(5000L) {
                    val items = mutableListOf<SongItem>()
                    val nextResult =
                      runCatching { YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull() }
                        .getOrNull()
                    nextResult?.items?.filterIsInstance<SongItem>()?.let { items.addAll(it) }
                    nextResult?.relatedEndpoint?.let { endpoint ->
                      runCatching { YouTube.related(endpoint).getOrNull()?.songs }
                        .getOrNull()
                        ?.let { items.addAll(it) }
                    }
                    items
                  }
                    .orEmpty()
                }
              }
              .awaitAll()
          for (list in fetched) {
            for (s in list) {
              localCandidateIds.add(s.id)
              localCandidates.add(s)
            }
          }
        }

        // 4. Interleave external & local candidates BEFORE capping so neither starves the other.
        val seenKeys = exclusions.toMutableSet()
        val maxCandidatesToScore = (count * 4).coerceAtLeast(40)
        val combinedCandidates =
          RecommendationScorer.interleaveCandidates(externalCandidates, localCandidates)
            .distinctBy { it.id }
            .filter { songItem ->
              if (songItem.id in hiddenSongIds) return@filter false
              val artistName = songItem.artists.joinToString(", ") { it.name }.trim()
              val key = trackKeyOf(songItem.title, artistName)
              if (key in seenKeys) false
              else {
                seenKeys.add(key)
                true
              }
            }
            .take(maxCandidatesToScore)

        val candidateKeys =
          combinedCandidates.map { songItem ->
            trackKeyOf(songItem.title, songItem.artists.joinToString(", ") { it.name }.trim())
          }
        val statsByKey: Map<String, SongPlayStatsEntity> =
          songPlayStatsDao.findByKeys(candidateKeys).associateBy { it.trackKey }

        // Resolve candidate artist genres once per distinct normalized lead artist.
        val distinctArtists =
          combinedCandidates
            .flatMap { splitArtistNames(it.artists.joinToString(", ") { a -> a.name }).take(1) }
            .distinct()

        val genresByArtist: Map<String, List<String>> =
          if (genresRepository != null && distinctArtists.isNotEmpty()) {
            withTimeoutOrNull(2500L) {
              coroutineScope {
                distinctArtists
                  .map { artist ->
                    async {
                      artist to
                        runCatching { genresRepository.genresForArtist(artist) }
                          .getOrDefault(emptyList())
                    }
                  }
                  .awaitAll()
                  .toMap()
              }
            } ?: emptyMap()
          } else {
            emptyMap()
          }

        // Optional cached audio metadata for harmonic/BPM scoring.
        val audioById = mutableMapOf<String, AudioMatchContext>()
        if (topSeedAudio != null && database != null) {
          for (item in combinedCandidates) {
            runCatching {
              database.beatInfo(item.id)?.takeIf { it.confidence >= 0.3f }?.let { info ->
                audioById[item.id] =
                  AudioMatchContext(
                    bpm = info.bpm.takeIf { it > 0f },
                    keyPitchClass = info.keyPitchClass,
                    keyIsMinor = info.keyIsMinor,
                  )
              }
            }
          }
        }

        // 5. Score with calibrated formula (no double-counted genre bonus, no regex title bugs!).
        val scoredCandidates =
          combinedCandidates.map { songItem ->
            val artistName = songItem.artists.joinToString(", ") { it.name }.trim()
            val key = trackKeyOf(songItem.title, artistName)
            val artists = splitArtistNames(artistName)
            val leadArtist = artists.firstOrNull().orEmpty()

            val localStats = statsByKey[key]
            val trackMatch = similarTrackMatch[key] ?: 0f
            val artistMatch = artists.maxOfOrNull { similarArtistMatch[it] ?: 0f } ?: 0f

            val candidateGenres = genresByArtist[leadArtist].orEmpty()
            val genreOverlap =
              if (userGenreWeights.isNotEmpty() && candidateGenres.isNotEmpty()) {
                val matchedWeights = candidateGenres.mapNotNull { userGenreWeights[it.lowercase()] }
                if (matchedWeights.isEmpty()) 0f
                else matchedWeights.sortedDescending().take(3).average().toFloat().coerceIn(0f, 1f)
              } else {
                0f
              }

            RecommendationScorer.scoreCandidate(
              song = songItem,
              localStats = localStats,
              isLiked = key in likedKeys,
              similarTrackMatch = trackMatch,
              similarArtistMatch = artistMatch,
              genreOverlapScore = genreOverlap,
              isFromYouTubeRelated = songItem.id in localCandidateIds,
              seedContext = topSeedAudio,
              candidateAudio = audioById[songItem.id],
              nowMs = now,
              timeOfDay = timeOfDay,
            )
          }

        // 6. Rerank with MMR-inspired diversity, dedup, and exploration ratio.
        val ranked =
          RecommendationScorer.rerankWithDiversity(
            candidates = scoredCandidates,
            limit = count,
            artistSpacing = 2,
            maxPerArtist = 2,
            minDiscoveryRatio = 0.25f,
          )

        val finalScored =
          if (ranked.size >= 5) {
            ranked
          } else {
            val fallback =
              eligibleSeeds
                .filter { it.videoId != null }
                .take(count)
                .map { stats ->
                  val item =
                    SongItem(
                      id = stats.videoId!!,
                      title = stats.title,
                      artists =
                        listOf(com.music.innertube.models.Artist(name = stats.artist, id = null)),
                      album = null,
                      duration = null,
                      thumbnail = stats.artworkUrl.orEmpty(),
                    )
                  RecommendationScorer.scoreCandidate(
                    song = item,
                    localStats = stats,
                    isLiked = stats.trackKey in likedKeys,
                    nowMs = now,
                    timeOfDay = timeOfDay,
                  )
                }
            (ranked + fallback).distinctBy { it.song.id }.take(count)
          }

        if (finalScored.isEmpty()) {
          return@withContext super.generate(count)
        }

        // Reuse a stable daily-mix ID instead of leaking orphaned timestamped playlists.
        val playlistId = "local_taste_daily_mix"
        val playlistName = "Taste Mix (${timeOfDay.replaceFirstChar { it.uppercase() }})"

        if (database == null && !allowNullDatabaseForTesting) {
          return@withContext Result.failure(
            IllegalStateException("Database not available to persist playlist"),
          )
        }

        _lastReasons.value =
          finalScored.associate {
            it.song.id to RecommendationReason(it.song.id, it.reason, it.isDiscovery)
          }

        persistPlaylist(playlistId, playlistName, finalScored.map { it.song })
        Result.success(playlistId)
      } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Timber.e(e, "RecommendationEngine generation failed, attempting local fallback")
        super.generate(count)
      }
    }

  private suspend fun buildColdStartCandidates(
    likedIds: List<String>,
    exclusions: Set<String>,
  ): List<SongItem> {
    val results = mutableListOf<SongItem>()
    for (seedId in likedIds.take(2)) {
      runCatching { YouTube.next(WatchEndpoint(videoId = seedId)).getOrNull() }
        .getOrNull()
        ?.items
        ?.filterIsInstance<SongItem>()
        ?.let { results.addAll(it) }
    }
    if (results.isEmpty()) {
      runCatching { YouTube.home().getOrNull() }
        .getOrNull()
        ?.sections
        ?.flatMap { it.items }
        ?.filterIsInstance<SongItem>()
        ?.let { results.addAll(it) }
    }
    return results
      .distinctBy { it.id }
      .filter { song ->
        trackKeyOf(song.title, song.artists.joinToString(", ") { it.name }.trim()) !in exclusions
      }
  }
}
