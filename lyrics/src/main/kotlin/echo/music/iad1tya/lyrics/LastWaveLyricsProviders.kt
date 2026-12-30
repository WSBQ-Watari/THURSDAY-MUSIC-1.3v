package echo.music.iad1tya.lyrics

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Shared HTTP client and JSON config for lyrics providers ported from LastWave-native (GPL-3.0).
 */
internal object LastWaveLyricsHttp {
  const val USER_AGENT =
    "ThursdayMusic/1.3 (https://github.com/WSBQ-Watari/THURSDAY-MUSIC-1.3v)"

  val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }

  val client: HttpClient by lazy {
    HttpClient(OkHttp) {
      engine {
        config {
          connectTimeout(5, TimeUnit.SECONDS)
          readTimeout(8, TimeUnit.SECONDS)
          callTimeout(10, TimeUnit.SECONDS)
          retryOnConnectionFailure(true)
        }
      }
      expectSuccess = false
    }
  }

  suspend fun getText(
    url: String,
    accept: String = "application/json, text/xml, */*",
    params: Map<String, String> = emptyMap(),
  ): String? =
    try {
      val resp =
        client.get(url) {
          header("User-Agent", USER_AGENT)
          header("Accept", accept)
          params.forEach { (k, v) -> parameter(k, v) }
        }
      if (resp.status.isSuccess()) resp.bodyAsText() else null
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
}

/** Optional interface implemented by providers that can accept a pre-resolved recording ISRC. */
interface IsrcAwareLyricsProvider : LyricsProvider {
  suspend fun getLyricsWithIsrc(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String? = null,
    isrc: String? = null,
  ): Result<String>
}

// ── 1. LastWave Originals (clashgram.org) ────────────────────────────────────

@Serializable
private data class LwLyricsResponse(
  val durationMs: Long = 0L,
  val lines: List<LwLyricsLine> = emptyList(),
)

@Serializable
private data class LwLyricsLine(
  val start: Long = 0L,
  val end: Long? = null,
  val text: String = "",
  val isBg: Boolean = false,
  val vocalist: String? = null,
  val words: List<LwLyricsWord> = emptyList(),
)

@Serializable
private data class LwLyricsWord(
  val text: String = "",
  val start: Long = 0L,
  val end: Long? = null,
)

object LastWaveOriginalsLyricsProvider : IsrcAwareLyricsProvider {
  override val name = "LastWaveOriginals"

  override fun isEnabled(context: Context): Boolean = true

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> = getLyricsWithIsrc(id, title, artist, duration, album, isrc = null)

  override suspend fun getLyricsWithIsrc(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
    isrc: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanTitle = LyricsTimingUtils.cleanSearchTitle(title)
        val cleanArtist = LyricsTimingUtils.cleanSearchArtist(artist)
        val lrc =
          query(cleanTitle, cleanArtist, album, duration, isrc, id)
            ?: if (cleanTitle != title || cleanArtist != artist) {
              query(title, artist, album, duration, isrc, id)
            } else null
        lrc ?: throw IllegalStateException("LastWave Originals unavailable")
      }
    }

  private suspend fun query(
    title: String,
    artist: String,
    album: String?,
    duration: Int,
    isrc: String?,
    videoId: String?,
  ): String? {
    val params = buildMap {
      if (title.isNotBlank()) put("title", title)
      if (artist.isNotBlank()) put("artist", artist)
      if (!album.isNullOrBlank()) put("album", album)
      if (duration > 0) put("duration", duration.toString())
      if (!isrc.isNullOrBlank()) put("isrc", isrc)
      if (!videoId.isNullOrBlank() && !videoId.startsWith("addon_")) put("yt_id", videoId)
    }
    if (params.isEmpty()) return null
    val body = LastWaveLyricsHttp.getText("https://clashgram.org/v1/lyrics", "application/json", params)
      ?: return null
    val resp = runCatching { LastWaveLyricsHttp.json.decodeFromString<LwLyricsResponse>(body) }.getOrNull()
      ?: return null
    val entries = resp.lines.sortedBy { it.start }
    val lines =
      entries.mapIndexedNotNull { idx, entry ->
        if (entry.text.isBlank()) return@mapIndexedNotNull null
        val nextStart = entries.asSequence().drop(idx + 1).firstOrNull { it.start > entry.start }?.start
        val end = entry.end ?: nextStart ?: resp.durationMs
        val pieces = entry.words.withIndex().filter { it.value.text.isNotBlank() }
        var cursor = 0
        val syls =
          pieces.mapIndexed { wi, piece ->
            val w = piece.value
            val wordText = w.text.trim()
            val pos = entry.text.indexOf(wordText, cursor)
            val separated =
              if (pos >= 0) {
                entry.text.substring(cursor, pos).any { it.isWhitespace() }
              } else {
                w.text.first().isWhitespace() ||
                  pieces.getOrNull(wi - 1)?.let { prev ->
                    entry.words.subList(prev.index, piece.index).any { it.text.lastOrNull()?.isWhitespace() == true }
                  } == true
              }
            if (pos >= 0) cursor = pos + wordText.length
            val wEnd = w.end ?: pieces.getOrNull(wi + 1)?.value?.start ?: end
            TimedLyricSyllable(
              timeMs = w.start.coerceAtLeast(0L),
              durationMs = (wEnd - w.start).coerceAtLeast(0L),
              text = wordText,
              isBackground = entry.isBg,
              appendToPrevious = wi > 0 && !separated,
            )
          }
        TimedLyricLine(
          timeMs = entry.start.coerceAtLeast(0L),
          durationMs = (end - entry.start).coerceAtLeast(0L),
          text = entry.text.trim(),
          syllables = syls,
          agent = if (entry.vocalist == "v2") "v2" else null,
          isBackground = entry.isBg,
        )
      }
    if (lines.isEmpty() || !LyricsTimingUtils.plausibleDuration(lines, duration.takeIf { it > 0 })) {
      return null
    }
    return LyricsTimingUtils.toLrcString(lines).takeIf { it.isNotBlank() }
  }
}

// ── 2. BiniLyrics (ISRC resolver + Apple TTML word-sync) ─────────────────────

@Serializable
private data class BiniSearchResp(val results: List<BiniEntry> = emptyList())

@Serializable
data class BiniEntry(
  @SerialName("track_name") val trackName: String? = null,
  @SerialName("artist_name") val artistName: String? = null,
  @SerialName("album_name") val albumName: String? = null,
  val duration: Int? = null,
  val isrc: String? = null,
  @SerialName("timing_type") val timingType: String? = null,
  val lyricsUrl: String? = null,
)

object BiniLyricsProvider : IsrcAwareLyricsProvider {
  override val name = "BiniLyrics"

  override fun isEnabled(context: Context): Boolean = true

  suspend fun identify(
    title: String,
    artist: String,
    durationSeconds: Int? = null,
    album: String? = null,
    isrc: String? = null,
  ): BiniEntry? =
    withContext(Dispatchers.IO) {
      if (!isrc.isNullOrBlank()) {
        return@withContext query(mapOf("isrc" to isrc.trim()))
          .sortedByDescending { it.timingType.equals("word", ignoreCase = true) }
          .firstOrNull()
      }
      val cleanTitle = LyricsTimingUtils.cleanSearchTitle(title)
      val cleanArtist = LyricsTimingUtils.cleanSearchArtist(artist)
      if (cleanTitle.isBlank()) return@withContext null
      val shaped = buildMap {
        put("track", cleanTitle)
        put("artist", cleanArtist)
        if (!album.isNullOrBlank()) put("album", album.trim())
        if (durationSeconds != null && durationSeconds > 0) put("duration", durationSeconds.toString())
      }
      selectBest(query(shaped), title, artist, durationSeconds)
        ?: selectBest(
          query(mapOf("q" to if (cleanArtist.isBlank()) cleanTitle else "$cleanArtist - $cleanTitle")),
          title,
          artist,
          durationSeconds,
        )
    }

  private suspend fun query(params: Map<String, String>): List<BiniEntry> {
    val body = LastWaveLyricsHttp.getText("https://lyrics-api.binimum.org/", "application/json", params)
      ?: return emptyList()
    return runCatching { LastWaveLyricsHttp.json.decodeFromString<BiniSearchResp>(body).results }
      .getOrDefault(emptyList())
  }

  private fun selectBest(
    hits: List<BiniEntry>,
    title: String,
    artist: String,
    durationSeconds: Int?,
  ): BiniEntry? {
    if (hits.isEmpty()) return null
    val reqTitle = LyricsTimingUtils.cleanSearchTitle(title)
    val reqArtist = LyricsTimingUtils.cleanSearchArtist(artist)
    return hits
      .filter { LyricsTimingUtils.sameVersion(title, it.trackName.orEmpty()) }
      .map { hit ->
        var score = 0
        val candTitle = LyricsTimingUtils.cleanSearchTitle(hit.trackName.orEmpty())
        if (candTitle.equals(reqTitle, ignoreCase = true)) score += 3
        else if (LyricsTimingUtils.titlesMatch(candTitle, reqTitle)) score += 1
        if (LyricsTimingUtils.artistMatches(LyricsTimingUtils.cleanSearchArtist(hit.artistName.orEmpty()), reqArtist)) {
          score += 2
        }
        if (durationSeconds != null && durationSeconds > 0 && (hit.duration ?: 0) > 0) {
          score +=
            when (abs((hit.duration ?: 0) - durationSeconds)) {
              in 0..3 -> 3
              in 4..10 -> 1
              else -> 0
            }
        }
        hit to score
      }
      .filter { it.second >= 5 }
      .sortedWith(
        compareByDescending<Pair<BiniEntry, Int>> { it.second }
          .thenByDescending { it.first.timingType.equals("word", ignoreCase = true) }
          .thenBy { (hit, _) ->
            if (durationSeconds != null && durationSeconds > 0 && (hit.duration ?: 0) > 0) {
              abs((hit.duration ?: 0) - durationSeconds)
            } else 0
          },
      )
      .firstOrNull()
      ?.first
  }

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> = getLyricsWithIsrc(id, title, artist, duration, album, isrc = null)

  override suspend fun getLyricsWithIsrc(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
    isrc: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val validDur = duration.takeIf { it > 0 }
        val hit = identify(title, artist, validDur, album, isrc)
          ?: throw IllegalStateException("BiniLyrics no match")
        val url = hit.lyricsUrl?.takeIf { it.isNotBlank() }
          ?: throw IllegalStateException("BiniLyrics missing URL")
        val ttml = LastWaveLyricsHttp.getText(url, "application/xml, text/xml, */*")
          ?: throw IllegalStateException("BiniLyrics fetch failed")
        val lines = LyricsTimingUtils.parseTtml(ttml)
        if (lines.isEmpty() || !LyricsTimingUtils.plausibleDuration(lines, validDur)) {
          throw IllegalStateException("BiniLyrics invalid or mismatched timing")
        }
        LyricsTimingUtils.toLrcString(lines)
      }
    }
}

// ── 3. LRC.red (ISRC-exact Apple TTML word-sync) ─────────────────────────────

object LrcRedLyricsProvider : IsrcAwareLyricsProvider {
  override val name = "LrcRed"

  override fun isEnabled(context: Context): Boolean = true

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> = getLyricsWithIsrc(id, title, artist, duration, album, isrc = null)

  override suspend fun getLyricsWithIsrc(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
    isrc: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val validDur = duration.takeIf { it > 0 }
        val resolvedIsrc =
          isrc?.takeIf { it.isNotBlank() }
            ?: BiniLyricsProvider.identify(title, artist, validDur, album)?.isrc
            ?: throw IllegalStateException("LrcRed requires ISRC")
        val clean = resolvedIsrc.trim().uppercase(Locale.ROOT)
        if (clean.length != 12) throw IllegalStateException("Invalid ISRC")

        val ttml = LastWaveLyricsHttp.getText("https://lrc.red/s/$clean.ttml", "*/*")
        if (!ttml.isNullOrBlank()) {
          val lines = LyricsTimingUtils.parseTtml(ttml)
          if (lines.isNotEmpty() && LyricsTimingUtils.plausibleDuration(lines, validDur)) {
            return@runCatching LyricsTimingUtils.toLrcString(lines)
          }
        }
        val lrc = LastWaveLyricsHttp.getText("https://lrc.red/s/$clean.lrc", "*/*")
        if (!lrc.isNullOrBlank() && LyricsTimingUtils.isPlausibleLrc(lrc, validDur)) {
          val normalized = LyricsTimingUtils.normalizeLrcText(lrc)
          if (normalized.isNotBlank()) return@runCatching normalized
        }
        throw IllegalStateException("LrcRed unavailable")
      }
    }
}

// ── 4. Apple Music (iTunes Search + paxsenix TTML / v2) ──────────────────────

@Serializable
private data class ItunesSearchResp(val results: List<ItunesTrack> = emptyList())

@Serializable
private data class ItunesTrack(
  val trackId: Long = 0L,
  val trackName: String = "",
  val artistName: String = "",
  val trackTimeMillis: Long = 0L,
)

@Serializable
private data class AmPaxEnvelope(
  val lyrics: List<AmPaxLine> = emptyList(),
  val lrc: String? = null,
  val plain: String? = null,
)

@Serializable
private data class AmPaxLine(
  val timestamp: Long = 0L,
  val endtime: Long = 0L,
  val duration: Long = 0L,
  val text: List<AmPaxWord> = emptyList(),
  val background: Boolean = false,
  val backgroundText: List<AmPaxWord> = emptyList(),
)

@Serializable
private data class AmPaxWord(
  val text: String = "",
  val timestamp: Long = 0L,
  val endtime: Long = 0L,
  val duration: Long = 0L,
  val part: Boolean = false,
)

object AppleMusicLyricsProvider : LyricsProvider {
  override val name = "AppleMusic"

  override fun isEnabled(context: Context): Boolean = true

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val validDur = duration.takeIf { it > 0 }
        val trackId = findItunesTrackId(title, artist, validDur)
          ?: throw IllegalStateException("Apple Music track not found")

        // Prefer direct TTML for syllable-accurate timing.
        val ttmlRaw =
          LastWaveLyricsHttp.getText(
            "https://lyrics.paxsenix.org/apple-music/lyrics",
            "application/json, text/xml, */*",
            mapOf("id" to trackId.toString(), "ttml" to "true"),
          )
        if (!ttmlRaw.isNullOrBlank()) {
          val ttml = extractTtml(ttmlRaw.trim()) ?: ttmlRaw.trim()
          if ("<tt" in ttml.lowercase(Locale.ROOT)) {
            val lines = LyricsTimingUtils.parseTtml(ttml)
            if (lines.isNotEmpty() && LyricsTimingUtils.plausibleDuration(lines, validDur)) {
              return@runCatching LyricsTimingUtils.toLrcString(lines)
            }
          }
        }

        val envRaw =
          LastWaveLyricsHttp.getText(
            "https://lyrics.paxsenix.org/apple-music/lyrics",
            "application/json",
            mapOf("id" to trackId.toString(), "v" to "2"),
          ) ?: throw IllegalStateException("Apple Music envelope unavailable")
        val env = LastWaveLyricsHttp.json.decodeFromString<AmPaxEnvelope>(envRaw)
        val lines =
          env.lyrics.mapNotNull { line ->
            val srcWords =
              line.text.filter { it.text.isNotBlank() }.ifEmpty { line.backgroundText.filter { it.text.isNotBlank() } }
            if (srcWords.isEmpty()) return@mapNotNull null
            val leads = line.text.any { it.text.isNotBlank() }
            val syls =
              srcWords.mapIndexed { idx, w ->
                val dur = if (w.duration > 0L) w.duration else (w.endtime - w.timestamp).coerceAtLeast(0L)
                TimedLyricSyllable(
                  timeMs = w.timestamp.coerceAtLeast(0L),
                  durationMs = dur,
                  text = w.text.trim(),
                  isBackground = line.background || !leads,
                  appendToPrevious = leads && w.part && idx > 0,
                )
              }
            val text =
              syls.joinToString("") { (if (it.appendToPrevious) "" else " ") + it.text }.trim()
            val dur = if (line.duration > 0L) line.duration else (line.endtime - line.timestamp).coerceAtLeast(0L)
            TimedLyricLine(line.timestamp.coerceAtLeast(0L), dur, text, syls, isBackground = line.background || !leads)
          }
        if (lines.isNotEmpty() && LyricsTimingUtils.plausibleDuration(lines, validDur)) {
          return@runCatching LyricsTimingUtils.toLrcString(lines)
        }
        env.lrc?.takeIf { it.isNotBlank() && LyricsTimingUtils.isPlausibleLrc(it, validDur) }?.let {
          return@runCatching LyricsTimingUtils.normalizeLrcText(it)
        }
        env.plain?.let { LyricsTimingUtils.safePlainText(it) }
          ?: throw IllegalStateException("Apple Music empty lyrics")
      }
    }

  private suspend fun findItunesTrackId(title: String, artist: String, durationSec: Int?): Long? {
    val cleanTitle = LyricsTimingUtils.cleanSearchTitle(title)
    val cleanArtist = LyricsTimingUtils.cleanSearchArtist(artist)
    val term = "$cleanTitle $cleanArtist".trim()
    if (term.isBlank()) return null
    val body =
      LastWaveLyricsHttp.getText(
        "https://itunes.apple.com/search",
        "application/json",
        mapOf("term" to term, "entity" to "song", "limit" to "10"),
      ) ?: return null
    val resp = runCatching { LastWaveLyricsHttp.json.decodeFromString<ItunesSearchResp>(body) }.getOrNull()
      ?: return null
    return resp.results
      .filter { LyricsTimingUtils.sameVersion(title, it.trackName) }
      .mapNotNull { item ->
        val tMatch = LyricsTimingUtils.titlesMatch(LyricsTimingUtils.cleanSearchTitle(item.trackName), cleanTitle)
        val aMatch = LyricsTimingUtils.artistMatches(LyricsTimingUtils.cleanSearchArtist(item.artistName), cleanArtist)
        if (!tMatch || !aMatch) return@mapNotNull null
        val durDiff =
          if (durationSec != null && durationSec > 0 && item.trackTimeMillis > 0) {
            abs((item.trackTimeMillis / 1000L).toInt() - durationSec)
          } else 0
        val score =
          (if (LyricsTimingUtils.cleanSearchTitle(item.trackName).equals(cleanTitle, true)) 40 else 20) +
            (if (durDiff <= 3) 40 else if (durDiff <= 10) 20 else if (durDiff > 30) -50 else 0)
        item.trackId to score
      }
      .filter { it.second >= 20 }
      .maxByOrNull { it.second }
      ?.first
  }

  private fun extractTtml(raw: String): String? {
    if (!raw.startsWith("{") && !raw.startsWith("[")) return raw
    return runCatching { findTtmlElement(LastWaveLyricsHttp.json.parseToJsonElement(raw)) }.getOrNull()
  }

  private fun findTtmlElement(el: JsonElement): String? =
    when (el) {
      is JsonPrimitive -> if (el.isString) el.content.takeIf { "<tt" in it.lowercase(Locale.ROOT) } else null
      is JsonArray -> el.firstNotNullOfOrNull(::findTtmlElement)
      is JsonObject -> {
        val keys = listOf("ttml", "ttmlContent", "lyrics", "lrc", "content", "text", "data", "result")
        keys.firstNotNullOfOrNull { k -> el[k]?.let(::findTtmlElement) }
          ?: el.values.firstNotNullOfOrNull(::findTtmlElement)
      }
    }
}

// ── 5. LyricsPlus (multi-mirror race) ────────────────────────────────────────

@Serializable
private data class LpResponse(val lyrics: List<LpLine>? = null)

@Serializable
private data class LpLine(
  val time: Long? = null,
  val duration: Long? = null,
  val text: String? = null,
  @SerialName("syllabus") val syllabus: List<LpSyllable>? = null,
)

@Serializable
private data class LpSyllable(
  val time: Long? = null,
  val duration: Long? = null,
  val text: String? = null,
)

object LyricsPlusLyricsProvider : IsrcAwareLyricsProvider {
  override val name = "LyricsPlus"
  private val preferredHost = AtomicReference<String?>(null)
  private val hosts =
    listOf(
      "https://lyricsplus.prjktla.my.id",
      "https://lyricsplus.atomix.one",
      "https://lyricsplus.binimum.org",
      "https://lyricsplus.prjktla.workers.dev",
      "https://lyricsplus-seven.vercel.app",
      "https://lyrics-plus-backend.vercel.app",
    )

  override fun isEnabled(context: Context): Boolean = true

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> = getLyricsWithIsrc(id, title, artist, duration, album, isrc = null)

  override suspend fun getLyricsWithIsrc(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
    isrc: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanTitle = LyricsTimingUtils.cleanSearchTitle(title)
        val cleanArtist = LyricsTimingUtils.cleanSearchArtist(artist)
        val validDur = duration.takeIf { it > 0 }
        val ordered =
          preferredHost.get()?.let { listOf(it) + hosts.filter { h -> h != it } } ?: hosts
        val winner =
          coroutineScope {
            val active =
              ordered
                .associateWith { host ->
                  async(Dispatchers.IO) {
                    queryHost(host, cleanTitle, cleanArtist, validDur, album, isrc)
                  }
                }
                .toMutableMap()
            try {
              while (active.isNotEmpty()) {
                val (host, lrc) =
                  select<Pair<String, String?>> {
                    active.forEach { (h, d) -> d.onAwait { h to it } }
                  }
                active.remove(host)
                if (!lrc.isNullOrBlank()) {
                  preferredHost.set(host)
                  return@coroutineScope lrc
                }
              }
              null
            } finally {
              active.values.forEach { it.cancel() }
            }
          }
        winner ?: throw IllegalStateException("LyricsPlus unavailable")
      }
    }

  private suspend fun queryHost(
    host: String,
    title: String,
    artist: String,
    durationSec: Int?,
    album: String?,
    isrc: String?,
  ): String? {
    val params = buildMap {
      put("title", title)
      put("artist", artist)
      if (durationSec != null && durationSec > 0) put("duration", durationSec.toString())
      if (!album.isNullOrBlank()) put("album", album.trim())
      if (!isrc.isNullOrBlank()) put("isrc", isrc.trim())
    }
    val body = LastWaveLyricsHttp.getText("$host/v2/lyrics/get", "application/json", params)
      ?: return null
    val resp = runCatching { LastWaveLyricsHttp.json.decodeFromString<LpResponse>(body) }.getOrNull()
      ?: return null
    val lines =
      resp.lyrics.orEmpty().mapNotNull { entry ->
        val start = entry.time ?: return@mapNotNull null
        val dur = entry.duration?.takeIf { it > 0L } ?: 0L
        val syls = mergeSyllables(entry.syllabus.orEmpty())
        if (syls.isNotEmpty()) {
          TimedLyricLine(
            timeMs = minOf(start, syls.first().timeMs),
            durationMs = dur,
            text = syls.joinToString(" ") { it.text },
            syllables = syls,
          )
        } else {
          entry.text?.trim()?.takeIf { it.isNotEmpty() }?.let { TimedLyricLine(start, dur, it) }
        }
      }
    if (lines.isEmpty() || !LyricsTimingUtils.plausibleDuration(lines, durationSec)) return null
    return LyricsTimingUtils.toLrcString(lines).takeIf { it.isNotBlank() }
  }

  private fun mergeSyllables(items: List<LpSyllable>): List<TimedLyricSyllable> {
    val out = mutableListOf<TimedLyricSyllable>()
    val buf = StringBuilder()
    var start = 0L
    var end = 0L
    fun flush() {
      if (buf.isEmpty()) return
      out += TimedLyricSyllable(start, (end - start).coerceAtLeast(0L), buf.toString())
      buf.setLength(0)
    }
    for (p in items) {
      val raw = p.text ?: continue
      val t = raw.trim()
      if (t.isEmpty()) {
        flush()
        continue
      }
      val ts = p.time ?: continue
      val attach = buf.isNotEmpty() && !raw.first().isWhitespace()
      if (!attach) flush()
      if (buf.isEmpty()) {
        start = ts
        end = ts
      }
      buf.append(t)
      end = maxOf(end, ts + (p.duration ?: 0L))
      if (raw.last().isWhitespace()) flush()
    }
    flush()
    return out
  }
}

// ── 6. NetEase (YRC word-sync + LRC line-sync) ───────────────────────────────

@Serializable private data class NeSearchResp(val result: NeSearchResult? = null)
@Serializable private data class NeSearchResult(val songs: List<NeSong> = emptyList())
@Serializable
private data class NeSong(
  val id: Long = 0L,
  val name: String = "",
  val duration: Long = 0L,
  val artists: List<NeArtist> = emptyList(),
  val alias: List<String> = emptyList(),
)
@Serializable private data class NeArtist(val name: String = "")
@Serializable private data class NeLyricResp(val lrc: NeLyric? = null, val yrc: NeLyric? = null)
@Serializable private data class NeLyric(val lyric: String? = null)

object NetEaseLyricsProvider : LyricsProvider {
  override val name = "NetEase"
  private val YRC_LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
  private val YRC_WORD = Regex("""\((\d+),(\d+),-?\d+\)(.*?)(?=\(\d+,\d+,-?\d+\)|$)""")
  private val LRC_LINE = Regex("""^\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?](.*)$""")

  override fun isEnabled(context: Context): Boolean = true

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanTitle = LyricsTimingUtils.cleanSearchTitle(title)
        val cleanArtist = LyricsTimingUtils.cleanSearchArtist(artist)
        val validDur = duration.takeIf { it > 0 }
        val searchBody =
          LastWaveLyricsHttp.getText(
            "https://music.163.com/api/search/get",
            "application/json",
            mapOf("s" to "$cleanTitle $cleanArtist".trim(), "type" to "1", "limit" to "10"),
          ) ?: throw IllegalStateException("NetEase search failed")
        val songs =
          LastWaveLyricsHttp.json.decodeFromString<NeSearchResp>(searchBody).result?.songs.orEmpty()
        val bestId =
          songs
            .filter {
              validDur == null || abs((it.duration / 1000L).toInt() - validDur) <= 8
            }
            .mapNotNull { s ->
              val allTitles = listOf(s.name) + s.alias
              val tOk =
                allTitles.any { t ->
                  LyricsTimingUtils.titlesMatch(LyricsTimingUtils.cleanSearchTitle(t), cleanTitle) &&
                    LyricsTimingUtils.sameVersion(title, t)
                }
              val aOk =
                cleanArtist.isBlank() ||
                  s.artists.any { a -> LyricsTimingUtils.artistMatches(a.name, cleanArtist) }
              if (!tOk || !aOk) return@mapNotNull null
              val score =
                (if (allTitles.any { it.equals(cleanTitle, true) }) 4 else 2) + (if (aOk) 2 else 0)
              s.id to score
            }
            .maxByOrNull { it.second }
            ?.first ?: throw IllegalStateException("NetEase no match")

        val lyricBody =
          LastWaveLyricsHttp.getText(
            "https://music.163.com/api/song/lyric",
            "application/json",
            mapOf("id" to bestId.toString(), "lv" to "1", "yv" to "1"),
          ) ?: throw IllegalStateException("NetEase lyric failed")
        val resp = LastWaveLyricsHttp.json.decodeFromString<NeLyricResp>(lyricBody)
        val yrcLines = resp.yrc?.lyric?.let(::parseYrc).orEmpty()
        val lines =
          if (yrcLines.isNotEmpty()) yrcLines else resp.lrc?.lyric?.let(::parseLrc).orEmpty()
        val clean = lines.filterNot { LyricsTimingUtils.shouldSuppress(it.text) }
        if (
          clean.isEmpty() ||
            clean.any { "\u7EAF\u97F3\u4E50" in it.text } ||
            !LyricsTimingUtils.plausibleDuration(clean, validDur)
        ) {
          throw IllegalStateException("NetEase unusable lyrics")
        }
        LyricsTimingUtils.toLrcString(clean)
      }
    }

  private fun parseYrc(raw: String): List<TimedLyricLine> =
    raw.lineSequence().mapNotNull { line ->
      val m = YRC_LINE.matchEntire(line.trim()) ?: return@mapNotNull null
      val start = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
      val dur = m.groupValues[2].toLongOrNull() ?: 0L
      val syls =
        YRC_WORD.findAll(m.groupValues[3]).mapNotNull { wm ->
          val ws = wm.groupValues[1].toLongOrNull() ?: return@mapNotNull null
          val wd = wm.groupValues[2].toLongOrNull() ?: 0L
          val wt = wm.groupValues[3].trim()
          if (wt.isEmpty()) null else TimedLyricSyllable(ws, wd, wt)
        }.toList()
      val text = syls.joinToString(" ") { it.text }.trim()
      if (text.isBlank()) null else TimedLyricLine(start, dur, text, syls)
    }.toList()

  private fun parseLrc(raw: String): List<TimedLyricLine> =
    raw.lineSequence().mapNotNull { line ->
      val m = LRC_LINE.matchEntire(line.trim()) ?: return@mapNotNull null
      val start =
        LyricsTimingUtils.stampToMs(
          m.groupValues[1].toLongOrNull() ?: 0L,
          m.groupValues[2].toLongOrNull() ?: 0L,
          m.groupValues[3],
        )
      val text = m.groupValues[4].trim()
      if (text.isBlank()) null else TimedLyricLine(start, 0L, text)
    }.toList()
}

// ── 7. Megalobiz (community line-sync LRC fallback) ──────────────────────────

object MegalobizLyricsProvider : LyricsProvider {
  override val name = "Megalobiz"
  private val LRC_LINK = Regex("""href=["'](/lrc/maker/download/[^"']+)["']""", RegexOption.IGNORE_CASE)
  private val LRC_BODY =
    Regex("""id=["']lrc_[^"']*_details["'][^>]*>(.*?)</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

  override fun isEnabled(context: Context): Boolean = true

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val q = "${LyricsTimingUtils.cleanSearchArtist(artist)} ${LyricsTimingUtils.cleanSearchTitle(title)}".trim()
        if (q.isBlank()) throw IllegalStateException("Empty query")
        val search =
          LastWaveLyricsHttp.getText(
            "https://www.megalobiz.com/searchall",
            "text/html",
            mapOf("qry" to q),
          ) ?: throw IllegalStateException("Megalobiz search failed")
        val path = LRC_LINK.find(search)?.groupValues?.get(1)?.replace("&amp;", "&")
          ?: throw IllegalStateException("Megalobiz no result")
        val page = LastWaveLyricsHttp.getText("https://www.megalobiz.com$path", "text/html")
          ?: throw IllegalStateException("Megalobiz page failed")
        val raw = LRC_BODY.find(page)?.groupValues?.get(1)
          ?: throw IllegalStateException("Megalobiz body missing")
        val lrc =
          LyricsTimingUtils.decodeEntities(
            raw.replace(Regex("""(?i)<br\s*/?>"""), "\n").replace(Regex("""<[^>]+>"""), ""),
          )
        if (!LyricsTimingUtils.isPlausibleLrc(lrc, duration.takeIf { it > 0 })) {
          throw IllegalStateException("Megalobiz duration mismatch")
        }
        val normalized = LyricsTimingUtils.normalizeLrcText(lrc)
        normalized.ifBlank { throw IllegalStateException("Megalobiz empty") }
      }
    }
}

// ── 8. Genius (plain-text last resort, regex extraction, no extra deps) ──────

@Serializable private data class GeniusSearchResp(val response: GeniusResponse? = null)
@Serializable private data class GeniusResponse(val sections: List<GeniusSection> = emptyList())
@Serializable private data class GeniusSection(val type: String = "", val hits: List<GeniusHit> = emptyList())
@Serializable private data class GeniusHit(val result: GeniusResult? = null)
@Serializable
private data class GeniusResult(
  val title: String = "",
  @SerialName("artist_names") val artistNames: String = "",
  val path: String = "",
  val url: String = "",
)

object GeniusLyricsProvider : LyricsProvider {
  override val name = "Genius"
  private val CONTAINER =
    Regex("""<div[^>]*data-lyrics-container=["']true["'][^>]*>(.*?)</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

  override fun isEnabled(context: Context): Boolean = true

  override suspend fun getLyrics(
    id: String,
    title: String,
    artist: String,
    duration: Int,
    album: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanTitle = LyricsTimingUtils.cleanSearchTitle(title)
        val cleanArtist = LyricsTimingUtils.cleanSearchArtist(artist)
        val q = "$cleanArtist $cleanTitle".trim()
        val encoded = URLEncoder.encode(q, "UTF-8")
        val body =
          LastWaveLyricsHttp.getText("https://genius.com/api/search/multi?q=$encoded", "application/json")
            ?: throw IllegalStateException("Genius search failed")
        val hits =
          LastWaveLyricsHttp.json.decodeFromString<GeniusSearchResp>(body)
            .response?.sections
            ?.firstOrNull { it.type == "song" }
            ?.hits
            ?.mapNotNull { it.result }
            .orEmpty()
        val best =
          hits
            .filter {
              !it.path.contains("translation", true) &&
                !it.path.contains("tracklist", true) &&
                LyricsTimingUtils.titlesMatch(it.title, cleanTitle) &&
                (cleanArtist.isBlank() || LyricsTimingUtils.artistMatches(it.artistNames, cleanArtist))
            }
            .firstOrNull()
            ?: throw IllegalStateException("Genius no match")
        val html = LastWaveLyricsHttp.getText(best.url, "text/html")
          ?: throw IllegalStateException("Genius page failed")
        val blocks = CONTAINER.findAll(html).map { it.groupValues[1] }.toList()
        if (blocks.isEmpty()) throw IllegalStateException("Genius container missing")
        val text =
          blocks.joinToString("\n") { block ->
            LyricsTimingUtils.decodeEntities(
              block
                .replace(Regex("""(?i)<(script|style)[^>]*>.*?</\1>""", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("""(?i)<br\s*/?>"""), "\n")
                .replace(Regex("""(?i)</p>"""), "\n")
                .replace(Regex("""<[^>]+>"""), ""),
            )
          }
            .replace(Regex("""\d*You might also like""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\d*Embed\s*$""", RegexOption.IGNORE_CASE), "")
        LyricsTimingUtils.safePlainText(text)
          ?: throw IllegalStateException("Genius empty")
      }
    }
}
