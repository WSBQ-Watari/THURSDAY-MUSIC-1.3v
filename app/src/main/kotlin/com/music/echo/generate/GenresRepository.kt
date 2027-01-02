package echo.music.iad1tya.generate

import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.daos.SongPlayStatsDao
import echo.music.iad1tya.utils.lastfm.LastFmTasteApi
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

data class GenreWeight(
  val genre: String,
  val weight: Float,
)

private data class CachedArtistGenres(
  val genres: List<String>,
  val timestamp: Long,
)

const val GENRE_CACHE_TTL_MILLIS = 60L * 60 * 1000 // 1 hour

@Singleton
open class GenresRepository
@Inject
constructor(
  private val database: MusicDatabase? = null,
  private val tasteApi: LastFmTasteApi,
  private val tasteProfileProvider: TasteProfileProvider,
  private val songPlayStatsDao: SongPlayStatsDao? = null,
) {
  private val statsDao: SongPlayStatsDao?
    get() = songPlayStatsDao ?: database?.songPlayStatsDao

  // Keyed by normalized lead artist (not full trackKey) so multiple tracks by the same artist
  // share cache entries and avoid hammering Last.fm.
  private val artistGenresCache = ConcurrentHashMap<String, CachedArtistGenres>()

  open suspend fun topGenres(limit: Int = 10): List<GenreWeight> =
    withContext(Dispatchers.IO) {
      val profileScores = mutableMapOf<String, Float>()
      val historyScores = mutableMapOf<String, Float>()

      // 1. Normalized taste-profile genre signal in [0f, 1f] (rank-decayed).
      try {
        val profile = tasteProfileProvider.get()
        if (profile != null && profile.topGenres.isNotEmpty()) {
          val n = profile.topGenres.size.toFloat()
          profile.topGenres.forEachIndexed { index, genre ->
            val key = genre.trim().lowercase()
            if (key.isNotEmpty()) {
              val rankWeight = ((n - index) / n).coerceIn(0f, 1f)
              profileScores[key] = profileScores.getOrDefault(key, 0f) + rankWeight
            }
          }
        }
      } catch (e: Exception) {
        Timber.d(e, "Error reading taste profile for top genres")
      }

      // 2. Normalized listening-history genre signal in [0f, 1f] (log-minutes, avoiding raw ms
      // swamping TasteProfile by 100x-1000x).
      try {
        val topTracks = statsDao?.mostPlayedSince(0L, limit = 20).orEmpty()
        if (topTracks.isNotEmpty()) {
          coroutineScope {
            val genreDeferreds = topTracks.map { stats ->
              async {
                val genres =
                  withTimeoutOrNull(2000L) { genresForTrack(stats.trackKey) }.orEmpty()
                stats to genres
              }
            }
            val results = genreDeferreds.map { it.await() }
            for ((stats, genres) in results) {
              val playMinutes = (stats.totalPlayTimeMs.coerceAtLeast(0L) / 60_000.0)
              val trackWeight = ln(1.0 + playMinutes).toFloat().coerceAtLeast(0.1f)
              for (genre in genres) {
                val key = genre.trim().lowercase()
                if (key.isNotEmpty()) {
                  historyScores[key] = historyScores.getOrDefault(key, 0f) + trackWeight
                }
              }
            }
          }
        }
      } catch (e: Exception) {
        Timber.d(e, "Error aggregating genres from play stats")
      }

      // Blend both sources on a common [0, 1] scale (55% listening history, 45% Last.fm profile).
      val maxProfile = profileScores.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
      val maxHistory = historyScores.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
      val allKeys = profileScores.keys + historyScores.keys

      allKeys
        .map { key ->
          val pNorm = (profileScores[key] ?: 0f) / maxProfile
          val hNorm = (historyScores[key] ?: 0f) / maxHistory
          val combined =
            when {
              profileScores.isNotEmpty() && historyScores.isNotEmpty() -> 0.55f * hNorm + 0.45f * pNorm
              historyScores.isNotEmpty() -> hNorm
              else -> pNorm
            }
          GenreWeight(genre = key, weight = combined)
        }
        .sortedByDescending { it.weight }
        .take(limit)
    }

  open suspend fun genresForTrack(trackKey: String): List<String> =
    withContext(Dispatchers.IO) {
      val parts = trackKey.split("|")
      val rawArtist = if (parts.size >= 2) parts[1].trim() else ""
      val leadArtist = splitArtistNames(rawArtist).firstOrNull().orEmpty()
      if (leadArtist.isBlank()) {
        return@withContext emptyList()
      }
      genresForArtist(leadArtist)
    }

  open suspend fun genresForArtist(artist: String): List<String> =
    withContext(Dispatchers.IO) {
      val normalizedArtist = artist.trim().lowercase()
      if (normalizedArtist.isBlank()) return@withContext emptyList()

      val now = System.currentTimeMillis()
      artistGenresCache[normalizedArtist]?.let { cached ->
        if (now - cached.timestamp < GENRE_CACHE_TTL_MILLIS) {
          return@withContext cached.genres
        }
      }

      val tagsResult =
        try {
          tasteApi.getTopTags(normalizedArtist)
        } catch (e: Exception) {
          Timber.d(e, "Failed to get tags for artist: $normalizedArtist")
          null
        }

      if (tagsResult != null && tagsResult.isSuccess) {
        val fetched =
          tagsResult
            .getOrNull()
            .orEmpty()
            .sortedByDescending { it.count }
            .map { it.name.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        artistGenresCache[normalizedArtist] = CachedArtistGenres(genres = fetched, timestamp = now)
        fetched
      } else {
        if (tagsResult != null && tagsResult.isFailure) {
          Timber.d(tagsResult.exceptionOrNull(), "Failed to get tags for artist: $normalizedArtist")
        }
        emptyList()
      }
    }

  fun clearCache() {
    artistGenresCache.clear()
  }
}

internal fun splitArtistNames(artistString: String): List<String> =
  artistString
    .split(",", "&", " feat. ", " ft. ", " featuring ", " x ", "×")
    .map { it.trim().lowercase() }
    .filter { it.isNotEmpty() }
