package com.music.echo.extensions

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.TrackMatcher
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class AddonEndpoint(
  val id: String,
  val name: String,
  val url: String,
  val enabled: Boolean = true,
)

@Serializable
data class AddonSearchResponse(
  val tracks: List<AddonTrack> = emptyList(),
)

@Serializable
data class AddonTrack(
  val id: String = "",
  val title: String = "",
  val artist: String = "",
  val album: String? = null,
  val duration: Int? = null,
  val artworkURL: String? = null,
  val albumArtworkURL: String? = null,
  val audioQuality: String? = null,
  val bitDepth: Int? = null,
  val isExplicit: Boolean? = null,
  val atmos: Boolean = false,
) {
  val isDolbyAtmos: Boolean
    get() = atmos || ATMOS_HINT.containsMatchIn("${audioQuality.orEmpty()} $title")
}

@Serializable
data class AddonStreamResponse(
  val url: String = "",
  val format: String = "",
  val quality: String = "",
  val streamQuality: String = "",
  val audioQuality: String = "",
  val codec: String? = null,
  val bitDepth: Int? = null,
  val sampleRate: Double? = null,
  val bitrate: Int? = null,
  val atmos: Boolean = false,
) {
  val isDolbyAtmos: Boolean
    get() = atmos || ATMOS_HINT.containsMatchIn("$format $quality $streamQuality $audioQuality ${codec.orEmpty()}")
}

private val ATMOS_HINT = Regex("""atmos|dolby|eac3[_-]?joc|ec-?3|ac-?4|mha1|mhm1""", RegexOption.IGNORE_CASE)

@Serializable
data class AddonManifestSetting(
  val key: String = "",
  val defaultValue: String? = null,
  val options: List<String> = emptyList(),
)

@Serializable
data class AddonManifest(
  val id: String = "",
  val name: String = "",
  val version: String = "",
  val settings: List<AddonManifestSetting> = emptyList(),
)

@Singleton
class ExtensionManager
@Inject
constructor(
  @ApplicationContext private val context: Context,
) {
  /**
   * Addon requests run inside the player's blocking resolve path, so a configured-but-unreachable
   * host must fail fast instead of stacking several default 10s timeouts per base and delaying the
   * YouTube fallback.
   */
  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
      .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
      .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
      .fastFallback(true)
      .dns(
        object : okhttp3.Dns {
          override fun lookup(hostname: String): List<java.net.InetAddress> {
            val system =
              try {
                okhttp3.Dns.SYSTEM.lookup(hostname)
              } catch (e: Exception) {
                emptyList()
              }
            if (hostname.endsWith(".vercel.app", ignoreCase = true)) {
              val vercelIps =
                listOfNotNull(
                  runCatching { java.net.InetAddress.getByName("76.76.21.21") }.getOrNull(),
                  runCatching { java.net.InetAddress.getByName("76.76.21.22") }.getOrNull(),
                )
              return (vercelIps + system).distinct()
            }
            return system.ifEmpty { okhttp3.Dns.SYSTEM.lookup(hostname) }
          }
        },
      )
      .build()
  private val ADDONS_KEY = stringPreferencesKey("extensions_addons_list")
  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }
  private val manifestCache = ConcurrentHashMap<String, Pair<Long, AddonManifest>>()
  @Volatile private var consecutiveFailures = 0
  @Volatile private var cooldownUntilMs = 0L

  private fun isCoolingDown(): Boolean {
    val cooling = System.currentTimeMillis() < cooldownUntilMs
    if (!cooling && consecutiveFailures > 0) consecutiveFailures = 0
    return cooling
  }

  private fun noteFailure() {
    consecutiveFailures++
    if (consecutiveFailures >= FAILURE_COOLDOWN_THRESHOLD) {
      cooldownUntilMs = System.currentTimeMillis() + FAILURE_COOLDOWN_MS
    }
  }

  private fun noteSuccess() {
    consecutiveFailures = 0
    cooldownUntilMs = 0L
  }

  private fun isDecoyStream(url: String?): Boolean {
    if (url.isNullOrBlank()) return true
    val lower = url.lowercase(Locale.ROOT)
    return lower.contains("pranks-cdn") || lower.contains("definatelynagato")
  }

  private suspend fun fetchManifest(baseUrl: String): AddonManifest? {
    val clean = sanitizeUrl(baseUrl)
    val now = System.currentTimeMillis()
    manifestCache[clean]?.let { (at, manifest) ->
      if (now - at < MANIFEST_TTL_MS) return manifest
    }
    return runCatching {
      val request = Request.Builder().url("$clean/manifest.json").build()
      httpClient.newCall(request).execute().use { res ->
        val body = res.body?.string()
        if (res.isSuccessful && !body.isNullOrEmpty()) {
          json.decodeFromString<AddonManifest>(body).also { manifestCache[clean] = now to it }
        } else null
      }
    }.getOrNull()
  }

  private fun matchQualityOption(requested: String, options: List<String>): String {
    if (options.isEmpty()) return requested
    fun norm(v: String) = v.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
    val tiers = QUALITY_FALLBACK[requested] ?: listOf(requested)
    for (tier in tiers) {
      val words = QUALITY_WORDS[tier] ?: listOf(norm(tier))
      for (word in words) {
        options.firstOrNull { norm(it) == word }?.let { return it }
      }
    }
    return requested
  }

  private suspend fun buildQualityQuery(baseUrl: String, tier: String, atmos: Boolean = false): String {
    val manifest = fetchManifest(baseUrl)
    val declared = manifest?.settings.orEmpty()
    val params = LinkedHashMap<String, String>()
    declared.forEach { s -> s.defaultValue?.let { if (s.key.isNotBlank()) params[s.key] = it } }
    val options = declared.firstOrNull { it.key == "quality" }?.options.orEmpty()
    params["quality"] = matchQualityOption(tier, options)
    params["atmos"] = if (atmos) "auto" else "none"
    return params.entries.joinToString("&") { "${encodeQuery(it.key)}=${encodeQuery(it.value)}" }
  }

  fun sanitizeUrl(url: String): String {
    var u = url.trim()
    if (!u.startsWith("http://") && !u.startsWith("https://")) {
      u = "https://$u"
    }
    u = u.removeSuffix("/")
    if (u.endsWith("/manifest.json", ignoreCase = true)) {
      u = u.substringBeforeLast("/manifest.json")
    }
    return u.removeSuffix("/")
  }

  suspend fun getAddons(): List<AddonEndpoint> {
    val jsonStr = context.dataStore.data.map { it[ADDONS_KEY] }.first() ?: "[]"
    return try {
      json.decodeFromString<List<AddonEndpoint>>(jsonStr).map {
        it.copy(url = sanitizeUrl(it.url))
      }
    } catch (e: Exception) {
      emptyList()
    }
  }

  suspend fun hasEnabledAddons(): Boolean = getAddons().any { it.enabled }

  suspend fun fetchAddonName(baseUrl: String): String? =
    withContext(Dispatchers.IO) {
      try {
        val manifestUrl = "${baseUrl.removeSuffix("/")}/manifest.json"
        val request = Request.Builder().url(manifestUrl).build()
        val response = httpClient.newCall(request).execute()
        response.use { res ->
          val body = res.body?.string()
          if (res.isSuccessful && !body.isNullOrEmpty()) {
            val manifest = json.decodeFromString<AddonManifest>(body)
            if (manifest.name.isNotBlank()) return@withContext manifest.name
          }
        }
      } catch (e: Exception) {
        android.util.Log.w(
          "ExtensionManager",
          "Could not fetch manifest for $baseUrl: ${e.message}",
        )
      }
      null
    }

  suspend fun addAddon(endpoint: AddonEndpoint) {
    val sanitizedUrl = sanitizeUrl(endpoint.url)
    val resolvedName =
      if (endpoint.name.isBlank()) {
        fetchAddonName(sanitizedUrl) ?: "Custom Addon"
      } else {
        endpoint.name
      }
    val current = getAddons().toMutableList()
    current.add(endpoint.copy(name = resolvedName, url = sanitizedUrl))
    context.dataStore.edit {
      it[ADDONS_KEY] = json.encodeToString(current)
    }
  }

  suspend fun toggleAddon(id: String, enabled: Boolean) {
    val current = getAddons().map { if (it.id == id) it.copy(enabled = enabled) else it }
    context.dataStore.edit {
      it[ADDONS_KEY] = json.encodeToString(current)
    }
  }

  suspend fun removeAddon(id: String) {
    val current = getAddons().filter { it.id != id }
    context.dataStore.edit {
      it[ADDONS_KEY] = json.encodeToString(current)
    }
  }

  private fun baseUrlFor(addon: AddonEndpoint): String = sanitizeUrl(addon.url)

  private fun encodeQuery(value: String): String = URLEncoder.encode(value, "UTF-8")

  /**
   * Robust addon-track parsing. The public track id itself is base64url and contains `_`/`-`, so a
   * naive split("_") breaks. Match by addon id prefix.
   */
  private fun findAddonForFullId(
    fullId: String,
    addons: List<AddonEndpoint>,
  ): Pair<AddonEndpoint, String>? {
    if (!fullId.startsWith("addon_")) return null
    val rest = fullId.removePrefix("addon_")
    // Longest addon-id match first so similar prefixes don't collide.
    for (addon in addons.sortedByDescending { it.id.length }) {
      if (rest == addon.id) return addon to ""
      if (rest.startsWith(addon.id + "_")) {
        return addon to rest.removePrefix(addon.id + "_")
      }
    }
    return null
  }

  /**
   * Strict replacement match powered by [TrackMatcher] (Unicode-safe, ±5s duration tolerance,
   * version/take consistency, and dubbed language conflict rejection).
   */
  private fun selectBestMatch(
    tracks: List<AddonTrack>,
    title: String,
    artist: String,
    durationMs: Long?,
    preferAtmos: Boolean = true,
  ): AddonTrack? {
    if (tracks.isEmpty()) return null
    val expectedSec = durationMs?.takeIf { it > 0 }?.div(1000L)?.toInt()

    return tracks
      .mapNotNull { track ->
        if (track.id.isBlank() || track.title.isBlank()) return@mapNotNull null
        // Strict Unicode-safe match with ±5s duration tolerance and dub/version rejection.
        val score =
          TrackMatcher.scoreAudioCandidate(
            wantedTitle = title,
            wantedArtist = artist,
            expectedDurationSec = expectedSec,
            candidateTitle = track.title,
            candidateArtist = track.artist,
            candidateDurationSec = track.duration,
            candidateAlbum = track.album,
            maxDurationDiffSec = 5,
            candidateExplicit = track.isExplicit,
          ) ?: return@mapNotNull null
        val qualityBonus =
          when {
            preferAtmos && track.isDolbyAtmos -> 60
            (track.bitDepth ?: 0) > 16 ||
              track.audioQuality?.contains("HI_RES", ignoreCase = true) == true ||
              track.audioQuality?.contains("HI-RES", ignoreCase = true) == true -> 40
            else -> 0
          }
        track to (score + qualityBonus)
      }
      .maxByOrNull { it.second }
      ?.first
  }

  suspend fun search(query: String): List<SongItem> =
    withContext(Dispatchers.IO) {
      val addons = getAddons().filter { it.enabled }
      val results = mutableListOf<SongItem>()

      for (addon in addons) {
        try {
          val baseUrl = baseUrlFor(addon)
          val searchUrl = "${baseUrl.removeSuffix("/")}/search?q=${encodeQuery(query)}"
          val request = Request.Builder().url(searchUrl).build()
          val response = httpClient.newCall(request).execute()
          val body = response.body?.string()

          if (response.isSuccessful && !body.isNullOrEmpty()) {
            val addonResponse: AddonSearchResponse = json.decodeFromString(body)
            val addonResults = addonResponse.tracks
            results.addAll(
              addonResults.map {
                SongItem(
                  id = "addon_${addon.id}_${it.id}",
                  title = it.title,
                  artists = listOf(Artist(name = it.artist, id = null)),
                  thumbnail = it.artworkURL ?: it.albumArtworkURL ?: "",
                  duration = it.duration,
                )
              },
            )
          }
        } catch (e: Exception) {
          e.printStackTrace()
        }
      }
      results
    }

  suspend fun getStreamUrl(fullId: String): String? =
    withContext(Dispatchers.IO) {
      // fullId format: addon_{addonId}_{trackId}; trackId itself may contain "_".
      val addons = getAddons().filter { it.enabled }
      val (addon, trackId) = findAddonForFullId(fullId, addons) ?: return@withContext null
      if (trackId.isBlank()) return@withContext null

      try {
        val baseUrl = baseUrlFor(addon)
        // BitChord contract is /stream/:id (path param), not /stream?id=.
        // Encoded as a single path segment so ? # / in ids can't split the URL.
        val streamUrlReq =
          "${baseUrl.removeSuffix("/")}/stream/${Uri.encode(trackId)}?quality=LOSSLESS"
        val request = Request.Builder().url(streamUrlReq).build()
        val response = httpClient.newCall(request).execute()
        val body = response.body?.string()

        if (response.isSuccessful && !body.isNullOrEmpty()) {
          val streamRes: AddonStreamResponse = json.decodeFromString(body)
          return@withContext streamRes.url
        }
      } catch (e: Exception) {
        e.printStackTrace()
      }
      null
    }

  private fun cleanTitleForSearch(title: String): String {
    return title
      .replace(Regex("(?i)\\s*\\((feat\\.|ft\\.|featuring)\\s+[^)]+\\)"), "")
      .replace(Regex("(?i)\\s*\\[(feat\\.|ft\\.|featuring)\\s+[^]]+\\]"), "")
      .replace(
        Regex(
          "(?i)\\s*-\\s*(official\\s+video|official\\s+audio|audio|video|lyric\\s+video)",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .replace(
        Regex(
          "(?i)\\s*\\((official\\s+video|official\\s+audio|audio|video|lyrics?)\\)",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .replace(
        Regex(
          "(?i)\\s*\\[(official\\s+video|official\\s+audio|audio|video|lyrics?)\\]",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .trim()
  }

  /**
   * Title and artist of an upload titled "Artist - Title", such as a fan upload under its channel's
   * name: the channel is not the artist, so matching it as given always fails.
   */
  private fun uploadIdentity(title: String): Pair<String, String>? {
    val parts = cleanTitleForSearch(title).split(Regex("\\s+[-–—]\\s+"), limit = 2)
    if (parts.size != 2) return null
    val left = parts[0].trim()
    val right = parts[1].trim()
    if (left.isEmpty() || right.isEmpty()) return null
    return right to left
  }

  /**
   * Resolves a playable add-on stream for the requested track.
   *
   * When [preferredAddonId] identifies an enabled provider, only that provider is queried. A
   * missing or disabled preferred provider is treated as Automatic and searches all enabled
   * providers. A miss returns null rather than silently selecting a different source.
   */
  suspend fun resolveStream(
    title: String?,
    artist: String?,
    duration: Long?,
    videoId: String,
    preferredAddonId: String? = null,
    enableAtmos: Boolean = true,
  ): AddonStreamResponse? =
    withContext(Dispatchers.IO) {
      val addons = getAddons().filter { it.enabled }
      val preferredAddon = addons.firstOrNull { it.id == preferredAddonId }
      val selectedAddons = if (preferredAddon == null) addons else listOf(preferredAddon)
      if (selectedAddons.isEmpty()) return@withContext null
      if (!videoId.startsWith("addon_") && isCoolingDown()) return@withContext null

      val qualityLadder = if (enableAtmos) QUALITY_LADDER_ATMOS else QUALITY_LADDER_LOSSLESS

      if (videoId.startsWith("addon_")) {
        val directMatch = findAddonForFullId(videoId, selectedAddons)
        if (directMatch != null && directMatch.second.isNotBlank()) {
          val (targetAddon, trackId) = directMatch
          val base = baseUrlFor(targetAddon).removeSuffix("/")
          for (tier in qualityLadder) {
            val query = buildQualityQuery(base, tier, atmos = enableAtmos)
            val streamData = fetchStream("$base/stream/${Uri.encode(trackId)}?$query")
            if (streamData != null) {
              noteSuccess()
              return@withContext streamData
            }
          }
          return@withContext null
        } else if (preferredAddonId == null) {
          return@withContext null
        }
        // When another provider is explicitly selected, the original add-on
        // ID cannot be reused. Continue below and match the queue metadata.
      }

      if (title == null || artist == null) return@withContext null

      // Who and what to look for: the song as given, then, for an upload titled
      // "Artist - Title" under someone else's channel, the two halves of its title.
      val identities = buildList {
        add(title to artist)
        uploadIdentity(title)?.let { if (it !in this) add(it) }
      }
      val candidates = buildList {
        for ((wantTitle, wantArtist) in identities) {
          val cleanTitle = cleanTitleForSearch(wantTitle)
          val primaryArtist =
            wantArtist.split(",", "&", "•", ";", "/").firstOrNull()?.trim() ?: wantArtist
          val q1 = "$cleanTitle $primaryArtist".trim()
          add(Triple(q1, wantTitle, wantArtist))
          val q2 = "$wantTitle $wantArtist".trim()
          if (q2 != q1) add(Triple(q2, wantTitle, wantArtist))
        }
      }

      for (addon in selectedAddons) {
        val baseUrl = baseUrlFor(addon)
        // BitChord source prefixes can fail independently. Preserve its
        // root-provider retry behavior for both automatic and manual picks.
        val searchBases = buildList {
          add(baseUrl)
          val hostRoot = stripSourcePrefix(baseUrl)
          if (hostRoot != null) {
            BASE_ALTERNATIVES.forEach { alternative ->
              val candidate = hostRoot + alternative
              if (candidate != baseUrl && candidate !in this) add(candidate)
            }
          }
        }

        for (searchBase in searchBases) {
          var match: AddonTrack? = null
          for ((query, wantTitle, wantArtist) in candidates) {
            android.util.Log.d("ExtensionManager", "Searching add-on $searchBase for $query")
            val searchUrl =
              "${searchBase.removeSuffix("/")}/search?q=${encodeQuery(query)}&atmos=${if (enableAtmos) "auto" else "none"}"
            val searchResponse =
              try {
                httpClient.newCall(Request.Builder().url(searchUrl).build()).execute()
              } catch (e: Exception) {
                if (isHostUnreachable(e)) {
                  android.util.Log.e(
                    "ExtensionManager",
                    "Add-on connection failed for $searchBase",
                    e,
                  )
                  break
                }
                android.util.Log.e(
                  "ExtensionManager",
                  "Add-on search request failed for $searchBase",
                  e,
                )
                continue
              }

            val currentMatch =
              try {
                searchResponse.use { response ->
                  val body = response.body?.string()
                  if (!response.isSuccessful || body.isNullOrEmpty()) {
                    android.util.Log.e(
                      "ExtensionManager",
                      "Search failed: ${response.code} from $searchBase",
                    )
                    null
                  } else {
                    selectBestMatch(
                      json.decodeFromString<AddonSearchResponse>(body).tracks,
                      wantTitle,
                      wantArtist,
                      duration,
                      preferAtmos = enableAtmos,
                    )
                  }
                }
              } catch (e: Exception) {
                android.util.Log.e("ExtensionManager", "Add-on response failed for $searchBase", e)
                null
              }

            if (currentMatch != null) {
              match = currentMatch
              break
            }
          }

          val matchedTrack = match
          if (matchedTrack == null) {
            android.util.Log.e(
              "ExtensionManager",
              "No reliable add-on match for $title - $artist on $searchBase",
            )
            continue
          }
          android.util.Log.d(
            "ExtensionManager",
            "Matched track: ${matchedTrack.title} by ${matchedTrack.artist}. Fetching stream...",
          )
          val cleanBase = searchBase.removeSuffix("/")
          // Try Dolby Atmos (if enabled) -> Hi-Res -> lossless -> 320 kbps.
          for (tier in qualityLadder) {
            val query = buildQualityQuery(cleanBase, tier, atmos = enableAtmos)
            val streamData = fetchStream("$cleanBase/stream/${Uri.encode(matchedTrack.id)}?$query")
            if (streamData != null) {
              noteSuccess()
              return@withContext streamData
            }
          }
        }
      }
      noteFailure()
      null
    }

  private suspend fun fetchStream(url: String): AddonStreamResponse? {
    repeat(2) { attempt ->
      try {
        val req =
          Request.Builder()
            .url(url)
            .header("X-LW-Intent", "stream")
            .header("User-Agent", "ThursdayMusic-Player/1.3")
            .build()
        httpClient.newCall(req).execute().use { response ->
          if (response.code == 429 && attempt == 0) {
            val retryAfterMs =
              response.header("Retry-After")?.trim()?.toLongOrNull()?.times(1_000L)
                ?.coerceIn(0L, 2_000L) ?: 1_000L
            delay(retryAfterMs)
            return@use
          }
          val body = response.body?.string()
          if (response.isSuccessful && !body.isNullOrEmpty()) {
            val parsed = json.decodeFromString<AddonStreamResponse>(body)
            if (parsed.url.isNotBlank() && !isDecoyStream(parsed.url)) {
              return parsed
            }
          } else {
            android.util.Log.e(
              "ExtensionManager",
              "Stream request failed: ${response.code} ${response.message}",
            )
          }
          return null
        }
      } catch (e: Exception) {
        android.util.Log.e("ExtensionManager", "Add-on stream request failed", e)
        return null
      }
    }
    return null
  }

  /**
   * True when [e], thrown by `Call.execute()`, means the host itself could not be reached (DNS,
   * refused, no route, connect timeout). Only these apply to every base on the same host; read
   * timeouts, TLS and protocol errors come from a reachable server and may not affect the other
   * prefixes.
   */
  private fun isHostUnreachable(e: Exception): Boolean =
    when (e) {
      is java.net.UnknownHostException,
      is java.net.ConnectException,
      is java.net.NoRouteToHostException -> true
      // OkHttp reports a connect timeout as SocketTimeoutException("connect timed out"),
      // the same type as a read timeout, so tell them apart by message.
      is java.net.SocketTimeoutException ->
        e.message?.contains("connect", ignoreCase = true) == true
      else -> false
    }

  /**
   * Removes a trailing BitChord source prefix ("/a", "/b", "/c") from a base URL.
   *
   * Only the last path segment is considered: a plain substring search would also match inside the
   * scheme ("https://host" contains "/a" in "//a…"), which truncated the URL to "https:/" and
   * produced unusable candidates.
   */
  private fun stripSourcePrefix(baseUrl: String): String? {
    val trimmed = baseUrl.removeSuffix("/")
    val lastSlash = trimmed.lastIndexOf('/')
    if (lastSlash < 0) return null
    val schemeEnd = trimmed.indexOf("://")
    // Do not treat the scheme separator as a path segment boundary.
    if (schemeEnd >= 0 && lastSlash <= schemeEnd + 2) return null
    val lastSegment = trimmed.substring(lastSlash + 1)
    return if (SOURCE_PREFIXES.contains(lastSegment)) {
      trimmed.substring(0, lastSlash)
    } else {
      null
    }
  }

  private companion object {
    const val MANIFEST_TTL_MS = 10 * 60_000L
    const val FAILURE_COOLDOWN_THRESHOLD = 3
    const val FAILURE_COOLDOWN_MS = 30_000L
    val QUALITY_LADDER_ATMOS = listOf("atmos", "hi_res", "lossless", "high")
    val QUALITY_LADDER_LOSSLESS = listOf("hi_res", "lossless", "high")
    val QUALITY_WORDS =
      mapOf(
        "atmos" to listOf("atmos", "dolbyatmos", "spatial"),
        "hi_res" to listOf("hires", "hireslossless", "max", "24bit", "hiresflac"),
        "lossless" to listOf("lossless", "flac", "cd", "16bit"),
        "high" to listOf("high", "320", "320kbps", "mp3320"),
        "low" to listOf("low", "96", "128", "normal", "datasaver"),
      )
    val QUALITY_FALLBACK =
      mapOf(
        "atmos" to listOf("atmos", "hi_res", "lossless"),
        "hi_res" to listOf("hi_res", "lossless"),
        "lossless" to listOf("lossless", "hi_res"),
      )

    /** Isolated BitChord source prefixes tried when the configured one fails. */
    val BASE_ALTERNATIVES = listOf("", "/c", "/a")
    val SOURCE_PREFIXES = setOf("a", "b", "c")
  }
}
