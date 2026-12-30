package echo.music.iad1tya.lyrics

import android.content.Context
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.LyricsProviderOrderKey
import echo.music.iad1tya.constants.PreferredLyricsSourceKey
import echo.music.iad1tya.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.playback.LyricsWithProvider
import echo.music.iad1tya.utils.NetworkConnectivityObserver
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.get
import echo.music.iad1tya.utils.reportException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class LyricsHelper
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val networkConnectivity: NetworkConnectivityObserver,
) {

  private suspend fun resolveLyricsProviders(): List<LyricsProvider> {
    val orderString = context.dataStore[LyricsProviderOrderKey].orEmpty()
    return LyricsProviderRegistry.orderedProviderNames(orderString)
      .mapNotNull { LyricsProviderRegistry.getProviderByName(it) }
      .filter { it.isEnabled(context) }
  }

  private val cache = LruCache<String, List<LyricsResult>>(MAX_CACHE_SIZE)
  private val isrcCache = LruCache<String, String>(128)
  private val inFlightRequests = ConcurrentHashMap<String, Deferred<LyricsWithProvider>>()
  private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var currentLyricsJob: Job? = null

  fun evictCache(mediaId: String) {
    cache.remove(mediaId)
  }

  suspend fun getLyrics(
    mediaMetadata: MediaMetadata,
    forceRefresh: Boolean = false,
  ): LyricsWithProvider {
    currentLyricsJob?.cancel()

    if (forceRefresh) {
      cache.remove(mediaMetadata.id)
      inFlightRequests.remove(mediaMetadata.id)?.cancel()
    } else {
      val cached = cache.get(mediaMetadata.id)?.firstOrNull()
      if (cached != null) {
        return LyricsWithProvider(cached.lyrics, cached.providerName)
      }
    }

    val isNetworkAvailable =
      try {
        networkConnectivity.isCurrentlyConnected()
      } catch (e: Exception) {
        true
      }

    if (!isNetworkAvailable) {
      return LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")
    }

    // Shared fetches live in fetchScope, not the first caller's scope, so one caller being
    // cancelled (e.g. collectLatest on a song switch) can't fail the others awaiting it.
    val created =
      fetchScope.async(start = CoroutineStart.LAZY) { fetchFirstSyncedLyrics(mediaMetadata) }
    val existing = inFlightRequests.putIfAbsent(mediaMetadata.id, created)
    val shared =
      existing
        ?: created.also {
          it.invokeOnCompletion { inFlightRequests.remove(mediaMetadata.id, created) }
          it.start()
        }
    if (existing != null) created.cancel()
    return shared.await()
  }

  private suspend fun resolveRecordingIsrc(mediaMetadata: MediaMetadata): String? {
    isrcCache.get(mediaMetadata.id)?.let { return it }
    val found =
      withTimeoutOrNull(ISRC_LOOKUP_TIMEOUT_MS) {
        runCatching {
          BiniLyricsProvider.identify(
            title = mediaMetadata.title,
            artist = mediaMetadata.artists.joinToString { it.name },
            durationSeconds = mediaMetadata.duration.takeIf { it > 0 },
            album = mediaMetadata.album?.title,
          )?.isrc?.takeIf { it.isNotBlank() }
        }.getOrNull()
      }
    if (!found.isNullOrBlank()) {
      isrcCache.put(mediaMetadata.id, found)
    }
    return found
  }

  private suspend fun fetchFirstSyncedLyrics(mediaMetadata: MediaMetadata): LyricsWithProvider {
    val preferredSource = context.dataStore[PreferredLyricsSourceKey].orEmpty()
    val recordingIsrc = resolveRecordingIsrc(mediaMetadata)
    val expectedDuration = mediaMetadata.duration.takeIf { it > 0 }

    // If user explicitly picked a specific source (not AUTO), query it directly first.
    if (preferredSource.isNotBlank() && !preferredSource.equals("AUTO", ignoreCase = true)) {
      val chosen = LyricsProviderRegistry.getProviderByName(preferredSource)
      if (chosen != null) {
        val raw = fetchLyricsFromProvider(chosen, mediaMetadata, recordingIsrc)
        val usable = raw?.takeIf { it != LYRICS_NOT_FOUND && it.isNotBlank() }
        if (usable != null) {
          val isSynced = LyricsUtils.hasSyncedLyrics(usable)
          val cleaned =
            if (isSynced) LyricsTimingUtils.normalizeLrcText(usable).ifBlank { usable }
            else LyricsTimingUtils.safePlainText(usable) ?: usable
          cache.put(mediaMetadata.id, listOf(LyricsResult(chosen.name, cleaned)))
          return LyricsWithProvider(cleaned, chosen.name)
        }
        return LyricsWithProvider(LYRICS_NOT_FOUND, chosen.name)
      }
    }

    val providers = resolveLyricsProviders()
    if (providers.isEmpty()) return LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")

    // Resolve the exact recording ISRC once so LastWaveOriginals, LrcRed, BiniLyrics, and
    // LyricsPlus all match the same cut instead of drifting on title-only fuzzy lookups.

    return coroutineScope {
      val outcomes = ConcurrentHashMap<String, ProviderOutcome>()
      val lyricsByProvider = ConcurrentHashMap<String, String>()
      val channel = Channel<Unit>(providers.size)
      val order = providers.map { it.name }

      providers.forEach { provider ->
        launch {
          val rawLyrics = fetchLyricsFromProvider(provider, mediaMetadata, recordingIsrc)
          val usable = rawLyrics?.takeIf { it != LYRICS_NOT_FOUND && it.isNotBlank() }
          if (usable == null) {
            outcomes[provider.name] = ProviderOutcome.FAILED
          } else {
            val isSynced = LyricsUtils.hasSyncedLyrics(usable)
            // Reject synced timelines that clearly belong to the wrong cut/edit.
            if (isSynced && !LyricsTimingUtils.isPlausibleLrc(usable, expectedDuration)) {
              outcomes[provider.name] = ProviderOutcome.FAILED
            } else {
              val cleaned =
                if (isSynced) LyricsTimingUtils.normalizeLrcText(usable).ifBlank { usable }
                else LyricsTimingUtils.safePlainText(usable) ?: usable
              lyricsByProvider[provider.name] = cleaned
              outcomes[provider.name] =
                when {
                  isSynced && LyricsTimingUtils.isWordSyncedLrc(cleaned) -> ProviderOutcome.WORD_SYNC
                  isSynced -> ProviderOutcome.SYNCED
                  else -> ProviderOutcome.UNSYNCED
                }
            }
          }
          channel.send(Unit)
        }
      }

      // Race up to RACE_TOTAL_MS so a slow provider never stalls lyrics indefinitely while still
      // giving word-sync providers priority over line-sync and unsynced hits.
      withTimeoutOrNull(RACE_TOTAL_MS) {
        repeat(providers.size) {
          channel.receive()
          when (val choice = LyricsProviderRegistry.chooseProvider(order, outcomes)) {
            is ProviderChoice.Selected -> {
              val lyrics = lyricsByProvider[choice.name] ?: return@repeat
              coroutineContext.cancelChildren()
              cache.put(mediaMetadata.id, listOf(LyricsResult(choice.name, lyrics)))
              return@withTimeoutOrNull LyricsWithProvider(lyrics, choice.name)
            }
            ProviderChoice.None ->
              return@withTimeoutOrNull LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")
            ProviderChoice.Pending -> Unit
          }
        }
        null
      }?.let { return@coroutineScope it }

      // Deadline reached: pick best settled result strictly by WORD_SYNC > SYNCED > UNSYNCED.
      coroutineContext.cancelChildren()
      val bestName =
        order.firstOrNull { outcomes[it] == ProviderOutcome.WORD_SYNC }
          ?: order.firstOrNull { outcomes[it] == ProviderOutcome.SYNCED }
          ?: order.firstOrNull { outcomes[it] == ProviderOutcome.UNSYNCED }
      if (bestName != null) {
        val lyrics = lyricsByProvider[bestName]
        if (!lyrics.isNullOrBlank()) {
          cache.put(mediaMetadata.id, listOf(LyricsResult(bestName, lyrics)))
          return@coroutineScope LyricsWithProvider(lyrics, bestName)
        }
      }

      LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")
    }
  }

  private suspend fun fetchLyricsFromProvider(
    provider: LyricsProvider,
    mediaMetadata: MediaMetadata,
    isrc: String? = null,
  ): String? =
    withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
      try {
        val artist = mediaMetadata.artists.joinToString { it.name }
        val result =
          if (provider is IsrcAwareLyricsProvider) {
            provider.getLyricsWithIsrc(
              id = mediaMetadata.id,
              title = mediaMetadata.title,
              artist = artist,
              duration = mediaMetadata.duration,
              album = mediaMetadata.album?.title,
              isrc = isrc,
            )
          } else {
            provider.getLyrics(
              mediaMetadata.id,
              mediaMetadata.title,
              artist,
              mediaMetadata.duration,
              mediaMetadata.album?.title,
            )
          }
        result.getOrElse {
          if (it is CancellationException) throw it
          reportException(it)
          null
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        reportException(e)
        null
      }
    }

  suspend fun getAllLyrics(
    mediaId: String,
    songTitle: String,
    songArtists: String,
    duration: Int,
    album: String? = null,
    callback: (LyricsResult) -> Unit,
  ) {
    currentLyricsJob?.cancel()

    val cacheKey = "$songArtists-$songTitle".replace(" ", "")
    cache.get(cacheKey)?.let { results ->
      results.forEach { callback(it) }
      return
    }

    val isNetworkAvailable =
      try {
        networkConnectivity.isCurrentlyConnected()
      } catch (e: Exception) {
        true
      }

    if (!isNetworkAvailable) {
      return
    }

    val allResult = java.util.concurrent.CopyOnWriteArrayList<LyricsResult>()
    val providers = resolveLyricsProviders()
    currentLyricsJob =
      CoroutineScope(SupervisorJob()).launch {
        val jobs = providers.mapNotNull { provider ->
          if (provider.isEnabled(context)) {
            launch {
              try {
                provider.getAllLyrics(mediaId, songTitle, songArtists, duration, album) { lyrics ->
                  val result = LyricsResult(provider.name, lyrics)
                  allResult += result
                  callback(result)
                }
              } catch (e: Exception) {
                reportException(e)
              }
            }
          } else null
        }
        jobs.forEach { it.join() }
        cache.put(cacheKey, allResult.toList())
      }

    currentLyricsJob?.join()
  }

  fun cancelCurrentLyricsJob() {
    currentLyricsJob?.cancel()
    currentLyricsJob = null
  }

  companion object {
    private const val MAX_CACHE_SIZE = 20
    private const val PROVIDER_TIMEOUT_MS = 6_000L
    private const val RACE_TOTAL_MS = 8_500L
    private const val ISRC_LOOKUP_TIMEOUT_MS = 2_500L
  }
}

data class LyricsResult(
  val providerName: String,
  val lyrics: String,
)
