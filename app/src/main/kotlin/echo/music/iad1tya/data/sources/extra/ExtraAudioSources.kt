package echo.music.iad1tya.data.sources.extra

import android.util.Base64
import com.music.echo.extensions.AddonStreamResponse
import echo.music.iad1tya.utils.TrackMatcher
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class ExtraStreamResult(
  val url: String,
  val sourceName: String,
  val qualityLabel: String,
  val codec: String,
)

/**
 * Built-in extra audio sources adapted from Mochy Music's JioSaavn and Monochrome modules.
 * Uses Echo's OkHttp + kotlinx.serialization stack with no external account required.
 */
object ExtraAudioSources {
  private val json = Json { ignoreUnknownKeys = true }

  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build()

  private const val SAAVN_API = "https://www.jiosaavn.com/api.php"
  private const val SAAVN_MEDIA_KEY = "38346591"
  private const val MONOCHROME_SERVER = "https://tracks.monochrome.st"
  private const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

  suspend fun testJioSaavn(): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url =
          "$SAAVN_API?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=1&q=test"
        val req =
          Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .header("Cookie", "explicit_content=1")
            .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          "JioSaavn reachable (AAC up to 320 kbps)"
        }
      }
    }

  suspend fun testMonochrome(): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val url = "$MONOCHROME_SERVER/search/tracks?q=test&limit=1"
        val req =
          Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          "Monochrome reachable (Lossless FLAC)"
        }
      }
    }

  suspend fun resolveAsAddonStream(
    title: String?,
    artist: String?,
    enableMonochrome: Boolean,
    enableJioSaavn: Boolean,
    expectedDurationMs: Long? = null,
  ): AddonStreamResponse? {
    val result =
      resolveStream(
        title = title.orEmpty(),
        artist = artist.orEmpty(),
        enableMonochrome = enableMonochrome,
        enableJioSaavn = enableJioSaavn,
        expectedDurationMs = expectedDurationMs,
      ) ?: return null
    val isFlac = result.codec.equals("FLAC", ignoreCase = true)
    return AddonStreamResponse(
      url = result.url,
      format = if (isFlac) "flac" else "aac",
      quality = result.qualityLabel,
      streamQuality = result.qualityLabel,
      audioQuality = if (isFlac) "LOSSLESS" else "HIGH",
      codec = result.codec,
    )
  }

  suspend fun resolveStream(
    title: String,
    artist: String,
    enableMonochrome: Boolean,
    enableJioSaavn: Boolean,
    expectedDurationMs: Long? = null,
  ): ExtraStreamResult? =
    withContext(Dispatchers.IO) {
      val cleanTitle = TrackMatcher.baseTitle(title).ifBlank { title.trim() }
      val cleanArtist = artist.removeSuffix(" - Topic").trim()
      val query = listOf(cleanTitle, cleanArtist).filter { it.isNotEmpty() }.joinToString(" ")
      if (query.isBlank()) return@withContext null
      val expectedDurationSec = expectedDurationMs?.takeIf { it > 0 }?.div(1000L)?.toInt()

      if (enableMonochrome) {
        resolveMonochrome(query, title, cleanArtist, expectedDurationSec)?.let { return@withContext it }
      }
      if (enableJioSaavn) {
        resolveJioSaavn(query, title, cleanArtist, expectedDurationSec)?.let { return@withContext it }
      }
      null
    }

  private fun resolveMonochrome(
    query: String,
    wantedTitle: String,
    wantedArtist: String,
    expectedDurationSec: Int?,
  ): ExtraStreamResult? =
    runCatching {
      val url = "$MONOCHROME_SERVER/search/tracks?q=${encode(query)}&limit=10"
      val req =
        Request.Builder()
          .url(url)
          .header("Accept", "application/json")
          .header("User-Agent", USER_AGENT)
          .build()
      val body =
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@runCatching null
          resp.body?.string()
        } ?: return@runCatching null

      val root = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
      val tracks = root["tracks"] as? JsonArray ?: return@runCatching null

      // Strictly score every candidate before touching its stream URL (prevents wrong song/dub).
      val ranked =
        tracks
          .mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            if ((obj["playable"] as? JsonPrimitive)?.booleanOrNull == false) {
              return@mapNotNull null
            }
            val id =
              (obj["trackId"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["id"] as? JsonPrimitive)?.contentOrNull
                ?: return@mapNotNull null
            val candTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val candArtist =
              (obj["artist"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["artists"] as? JsonArray)
                  ?.mapNotNull { (it as? JsonObject)?.get("name")?.let { n -> (n as? JsonPrimitive)?.contentOrNull } ?: (it as? JsonPrimitive)?.contentOrNull }
                  ?.joinToString(", ")
                ?: ""
            val candAlbum = (obj["album"] as? JsonPrimitive)?.contentOrNull
            val candDuration =
              (obj["duration"] as? JsonPrimitive)?.intOrNull
                ?: (obj["durationMs"] as? JsonPrimitive)?.longOrNull?.div(1000L)?.toInt()
            val score =
              TrackMatcher.scoreAudioCandidate(
                wantedTitle = wantedTitle,
                wantedArtist = wantedArtist,
                expectedDurationSec = expectedDurationSec,
                candidateTitle = candTitle,
                candidateArtist = candArtist,
                candidateDurationSec = candDuration,
                candidateAlbum = candAlbum,
                maxDurationDiffSec = 6,
              ) ?: return@mapNotNull null
            id to score
          }
          .sortedByDescending { it.second }

      for ((trackId, _) in ranked) {
        val streamUrl = "$MONOCHROME_SERVER/track/$trackId"
        val headReq =
          Request.Builder()
            .url(streamUrl)
            .header("User-Agent", USER_AGENT)
            .header("Range", "bytes=0-41")
            .build()
        val ok = runCatching { httpClient.newCall(headReq).execute().use { it.isSuccessful } }.getOrDefault(false)
        if (ok) {
          return@runCatching ExtraStreamResult(
            url = streamUrl,
            sourceName = "Monochrome",
            qualityLabel = "FLAC Lossless",
            codec = "FLAC",
          )
        }
      }
      null
    }.getOrNull()

  private fun resolveJioSaavn(
    query: String,
    wantedTitle: String,
    wantedArtist: String,
    expectedDurationSec: Int?,
  ): ExtraStreamResult? =
    runCatching {
      val url =
        "$SAAVN_API?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=10&q=${encode(query)}"
      val req =
        Request.Builder()
          .url(url)
          .header("Accept", "application/json")
          .header("User-Agent", USER_AGENT)
          .header("Cookie", "explicit_content=1")
          .build()
      val body =
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@runCatching null
          resp.body?.string()
        } ?: return@runCatching null

      val root = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
      val results = root["results"] as? JsonArray ?: return@runCatching null

      val best =
        results
          .mapNotNull { el ->
            val song = el as? JsonObject ?: return@mapNotNull null
            val more = song["more_info"] as? JsonObject ?: return@mapNotNull null
            val encrypted =
              (more["encrypted_media_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val candTitle = (song["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val primaryArtists =
              ((more["artistMap"] as? JsonObject)?.get("primary_artists") as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.get("name")?.let { n -> (n as? JsonPrimitive)?.contentOrNull } }
                ?.joinToString(", ")
                .orEmpty()
            val candArtist =
              primaryArtists.ifBlank {
                (song["subtitle"] as? JsonPrimitive)?.contentOrNull.orEmpty().substringBefore(" - ")
              }
            val candAlbum = (more["album"] as? JsonPrimitive)?.contentOrNull
            val candLang = (song["language"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val candDuration =
              (more["duration"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                ?: (more["duration"] as? JsonPrimitive)?.intOrNull
            val score =
              TrackMatcher.scoreAudioCandidate(
                wantedTitle = wantedTitle,
                wantedArtist = wantedArtist,
                expectedDurationSec = expectedDurationSec,
                candidateTitle = candTitle,
                candidateArtist = candArtist,
                candidateDurationSec = candDuration,
                candidateAlbum = listOfNotNull(candAlbum, candLang.takeIf { it.isNotBlank() }).joinToString(" "),
                maxDurationDiffSec = 6,
              ) ?: return@mapNotNull null
            Triple(encrypted, more, score)
          }
          .maxByOrNull { it.third } ?: return@runCatching null

      val (encrypted, more, _) = best
      val decrypted = decryptSaavnUrl(encrypted) ?: return@runCatching null
      val has320 =
        (more["320kbps"] as? JsonPrimitive)?.contentOrNull.equals("true", ignoreCase = true)
      val bestUrl = if (has320) upgradeSaavnBitrate(decrypted, 320) else decrypted
      ExtraStreamResult(
        url = bestUrl,
        sourceName = "JioSaavn",
        qualityLabel = if (has320) "AAC 320" else "AAC 160",
        codec = "AAC",
      )
    }.getOrNull()

  private fun decryptSaavnUrl(encrypted: String): String? =
    runCatching {
      val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(SAAVN_MEDIA_KEY.toByteArray(), "DES"))
      val rawBytes = Base64.decode(encrypted.trim(), Base64.DEFAULT)
      String(cipher.doFinal(rawBytes), Charsets.UTF_8).trim()
    }.getOrNull()?.takeIf { it.startsWith("http") }

  private fun upgradeSaavnBitrate(url: String, kbps: Int): String {
    val pattern = Regex("_(12|48|96|160|320)\\.(mp4|m4a|aac|mp3)(?=[?#]|$)", RegexOption.IGNORE_CASE)
    val match = pattern.find(url) ?: return url
    val candidate = url.replaceRange(match.range, "_$kbps.${match.groupValues[2]}")
    val req =
      Request.Builder()
        .url(candidate)
        .header("User-Agent", USER_AGENT)
        .header("Range", "bytes=0-1")
        .build()
    val ok = runCatching { httpClient.newCall(req).execute().use { it.isSuccessful } }.getOrDefault(false)
    return if (ok) candidate else url
  }

  private fun encode(text: String): String =
    URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
