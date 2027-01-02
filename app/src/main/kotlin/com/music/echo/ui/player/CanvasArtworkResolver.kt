package echo.music.iad1tya.ui.player

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.PowerManager
import android.util.LruCache
import com.music.innertube.YouTube
import echo.music.iad1tya.applecanvas.AppleMusicCanvasProvider
import echo.music.iad1tya.canvas.CanvasArtwork
import echo.music.iad1tya.canvas.TidalCanvasProvider
import echo.music.iad1tya.spotify.Spotify
import java.io.File
import java.net.Proxy
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Serializable
private data class CachedCanvasDiskEntry(
  val artwork: CanvasArtwork? = null,
  val cachedAtMs: Long,
  val isMiss: Boolean = false,
)

/**
 * Device-aware policy helper determining whether heavy animated artwork / video canvases should
 * run and at what quality. Respects data saver, battery saver, reduced motion, low-RAM, and
 * metered-network constraints.
 */
data class ArtworkMotionPolicy(
  val allowVideoCanvas: Boolean,
  val allowProceduralMotion: Boolean,
  val allowHighBitrateVideo: Boolean,
  val isLowRam: Boolean,
) {
  companion object {
    fun evaluate(
      context: Context,
      userCanvasEnabled: Boolean,
      dataSaverEnabled: Boolean,
      reduceMotion: Boolean,
      animationsOff: Boolean,
      wifiOnlyVideo: Boolean = false,
    ): ArtworkMotionPolicy {
      val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
      val powerSave = pm?.isPowerSaveMode == true
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val isLowRam = am?.isLowRamDevice == true
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      val metered = cm?.isActiveNetworkMetered == true

      val motionAllowed = !reduceMotion && !animationsOff && !powerSave
      val videoAllowed =
        userCanvasEnabled && !dataSaverEnabled && motionAllowed && (!wifiOnlyVideo || !metered)
      val highBitrate = videoAllowed && !isLowRam && !metered

      return ArtworkMotionPolicy(
        allowVideoCanvas = videoAllowed,
        allowProceduralMotion = motionAllowed,
        allowHighBitrateVideo = highBitrate,
        isLowRam = isLowRam,
      )
    }
  }
}

/**
 * Unified resolver for real animated cover canvases (Apple Music Motion Art -> Spotify Canvas ->
 * Tidal Canvas), replacing duplicated fetch logic across Player, Thumbnail, Ambient, and Album.
 *
 * Features:
 * - Shared OkHttpClient pool (fixes per-mount client churn)
 * - In-memory LRU + persistent disk cache (`filesDir/canvas_cache/`) with TTL
 * - Negative caching so missing canvases are not hammered on every song switch
 */
object CanvasArtworkResolver {

  private const val HIT_TTL_MS = 7L * 24 * 60 * 60 * 1000 // 7 days
  private const val MISS_TTL_MS = 24L * 60 * 60 * 1000 // 24 hours
  private const val CACHE_DIR_NAME = "canvas_cache"

  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  private val memoryCache = LruCache<String, CachedCanvasDiskEntry>(256)

  @Volatile private var cachedClient: OkHttpClient? = null
  @Volatile private var cachedProxy: Proxy? = null

  fun sharedOkHttpClient(proxy: Proxy? = YouTube.proxy): OkHttpClient {
    val existing = cachedClient
    if (existing != null && cachedProxy == proxy) return existing
    synchronized(this) {
      val recheck = cachedClient
      if (recheck != null && cachedProxy == proxy) return recheck
      val created =
        OkHttpClient.Builder()
          .proxy(proxy)
          .connectTimeout(12, TimeUnit.SECONDS)
          .readTimeout(20, TimeUnit.SECONDS)
          .addInterceptor { chain ->
            val request = chain.request()
            val host = request.url.host
            val isYouTubeMediaHost =
              host.endsWith("googlevideo.com") ||
                host.endsWith("googleusercontent.com") ||
                host.endsWith("youtube.com") ||
                host.endsWith("youtube-nocookie.com") ||
                host.endsWith("ytimg.com")
            if (!isYouTubeMediaHost) return@addInterceptor chain.proceed(request)

            val url = request.url.toString()
            val extraHeaders =
              echo.music.iad1tya.utils.InnerTubeXResolver.headersFor(url)
                ?: echo.music.iad1tya.utils.PlayerClient.forStreamUrl(url).mediaHeaders()
            val builder = request.newBuilder()
            for ((k, v) in extraHeaders) builder.header(k, v)
            chain.proceed(builder.build())
          }
          .build()
      cachedProxy = proxy
      cachedClient = created
      return created
    }
  }

  suspend fun resolve(
    context: Context,
    mediaId: String,
    songTitleRaw: String,
    artistNameRaw: String,
    albumNameRaw: String,
    storefront: String = defaultStorefront(),
  ): CanvasArtwork? =
    withContext(Dispatchers.IO) {
      if (mediaId.isBlank()) return@withContext null
      val now = System.currentTimeMillis()

      readCached(context, mediaId, now)?.let { entry ->
        return@withContext if (entry.isMiss) null else entry.artwork
      }

      val songTitle = normalizeCanvasSongTitle(songTitleRaw)
      val artistName = normalizeCanvasArtistName(artistNameRaw)

      val fetched =
        linkedSetOf(
            songTitle to artistName,
            songTitleRaw to artistName,
            songTitle to artistNameRaw,
            songTitleRaw to artistNameRaw,
          )
          .filter { (song, artist) -> song.isNotBlank() && artist.isNotBlank() }
          .firstNotNullOfOrNull { (song, artist) ->
            if (albumNameRaw.isNotBlank()) {
              runCatching {
                  AppleMusicCanvasProvider.getByAlbumArtist(
                    album = albumNameRaw,
                    artist = artist,
                    storefront = storefront,
                  )
                }
                .getOrNull()
                ?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
                ?.let {
                  return@firstNotNullOfOrNull it
                }
            }

            runCatching { Spotify.getCanvasForSong(title = song, artist = artist) }
              .getOrNull()
              ?.let { spotifyUrl ->
                return@firstNotNullOfOrNull CanvasArtwork(
                  name = song,
                  artist = artist,
                  animated = spotifyUrl,
                )
              }

            runCatching {
                AppleMusicCanvasProvider.getBySongArtist(
                  song = song,
                  artist = artist,
                  album = albumNameRaw,
                  storefront = storefront,
                )
              }
              .getOrNull()
              ?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
              ?: runCatching {
                  TidalCanvasProvider.getBySongArtist(
                    song = song,
                    artist = artist,
                    album = albumNameRaw,
                  )
                }
                .getOrNull()
                ?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
          }

      val validated =
        fetched?.takeIf { artwork ->
          validateCanvasMatch(artwork, songTitleRaw, artistNameRaw, albumNameRaw)
        }

      val entry =
        CachedCanvasDiskEntry(
          artwork = validated,
          cachedAtMs = now,
          isMiss = validated == null,
        )
      writeCached(context, mediaId, entry)
      validated?.let { CanvasArtworkPlaybackCache.put(mediaId, it) }
      validated
    }

  private fun validateCanvasMatch(
    artwork: CanvasArtwork,
    songTitleRaw: String,
    artistNameRaw: String,
    albumNameRaw: String,
  ): Boolean {
    if (artwork.isYouTubeSnippet) return true
    val resultArtist = artwork.artist
    val artistMatches =
      if (resultArtist != null && artistNameRaw.isNotBlank()) {
        val normResult = normalizeCanvasArtistName(resultArtist)
        val normRequested = normalizeCanvasArtistName(artistNameRaw)
        resultArtist.contains(artistNameRaw, ignoreCase = true) ||
          artistNameRaw.contains(resultArtist, ignoreCase = true) ||
          normResult.contains(normRequested, ignoreCase = true) ||
          normRequested.contains(normResult, ignoreCase = true)
      } else {
        true
      }

    val titleMatches =
      when {
        artwork.albumName != null && albumNameRaw.isNotBlank() ->
          artwork.albumName!!.contains(albumNameRaw, ignoreCase = true) ||
            albumNameRaw.contains(artwork.albumName!!, ignoreCase = true)
        artwork.name != null && songTitleRaw.isNotBlank() ->
          artwork.name!!.contains(songTitleRaw, ignoreCase = true) ||
            songTitleRaw.contains(artwork.name!!, ignoreCase = true)
        else -> true
      }

    return artistMatches && titleMatches
  }

  private fun cacheFile(context: Context, mediaId: String): File {
    val safeName = mediaId.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val dir = File(context.filesDir, CACHE_DIR_NAME)
    if (!dir.exists()) dir.mkdirs()
    return File(dir, "$safeName.json")
  }

  private fun readCached(context: Context, mediaId: String, now: Long): CachedCanvasDiskEntry? {
    memoryCache.get(mediaId)?.let { entry ->
      val ttl = if (entry.isMiss) MISS_TTL_MS else HIT_TTL_MS
      if (now - entry.cachedAtMs < ttl) return entry
      memoryCache.remove(mediaId)
    }

    val file = cacheFile(context, mediaId)
    if (!file.isFile) return null
    val entry =
      runCatching { json.decodeFromString<CachedCanvasDiskEntry>(file.readText()) }.getOrNull()
        ?: return null
    val ttl = if (entry.isMiss) MISS_TTL_MS else HIT_TTL_MS
    return if (now - entry.cachedAtMs < ttl) {
      memoryCache.put(mediaId, entry)
      entry
    } else {
      runCatching { file.delete() }
      null
    }
  }

  private fun writeCached(context: Context, mediaId: String, entry: CachedCanvasDiskEntry) {
    memoryCache.put(mediaId, entry)
    runCatching {
      cacheFile(context, mediaId).writeText(json.encodeToString(entry))
    }
  }

  fun defaultStorefront(): String {
    val country = Locale.getDefault().country
    return if (country.length == 2) country.lowercase(Locale.ROOT) else "us"
  }
}
