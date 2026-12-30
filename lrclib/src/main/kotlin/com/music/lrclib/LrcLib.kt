package com.music.lrclib

import com.music.lrclib.models.Track
import com.music.lrclib.models.bestMatchingFor
import com.music.lrclib.models.bestMatchingForRelaxed
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json

object LrcLib {
  private const val STRICT_DURATION_DELTA = 8.0
  private const val RELAXED_DURATION_DELTA = 30.0
  private const val USER_AGENT =
    "ThursdayMusic/1.3 (https://github.com/WSBQ-Watari/THURSDAY-MUSIC-1.3v)"

  private val client by lazy {
    HttpClient(CIO) {
      install(HttpTimeout) {
        requestTimeoutMillis = 8_000
        connectTimeoutMillis = 5_000
        socketTimeoutMillis = 8_000
      }
      install(ContentNegotiation) {
        json(
          Json {
            isLenient = true
            ignoreUnknownKeys = true
          },
        )
      }

      defaultRequest {
        url("https://lrclib.net")
        header("User-Agent", USER_AGENT)
      }

      expectSuccess = false
    }
  }

  private val VERSION_KEYWORDS =
    mapOf(
      "live" to "live",
      "concert" to "live",
      "session" to "live",
      "unplugged" to "unplugged",
      "acoustic" to "acoustic",
      "remix" to "remix",
      "cover" to "cover",
      "karaoke" to "karaoke",
      "instrumental" to "instrumental",
      "slowed" to "slowed",
      "sped up" to "sped",
      "speed up" to "sped",
      "spedup" to "sped",
      "nightcore" to "sped",
      "demo" to "demo",
      "lullaby" to "lullaby",
      "8d" to "8d",
    )

  private val LANGUAGE_TOKENS =
    setOf(
      "telugu", "tamil", "hindi", "kannada", "malayalam", "punjabi", "marathi",
      "gujarati", "bengali", "bhojpuri", "odia", "urdu", "haryanvi", "nepali",
      "sinhala", "english", "spanish", "french", "german", "italian", "portuguese",
      "japanese", "korean", "chinese", "arabic", "turkish", "persian", "russian",
      "indonesian", "malay", "thai", "vietnamese", "tagalog",
    )

  private fun cleanTitlePreserveVersion(raw: String): String {
    var out = raw
    out =
      out.replace(
        Regex("""(?i)\s*[(\[](?:feat\.?|ft\.?|featuring|with)[^)\]]*[)\]]"""),
        "",
      )
    out = out.replace(Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\s+.*$"""), "")
    out =
      out.replace(
        Regex(
          """(?i)\s*[(\[]\s*(?:official\s*)?(?:music\s*)?(?:video|audio|visuali[sz]er|lyrics?\s*video|lyrics?|m/?v|hd|hq|4k|full\s*song)\s*[)\]]""",
        ),
        "",
      )
    out = out.replace(Regex("""(?i)\s*[(\[]\s*official\s*[)\]]"""), "")
    return out.replace(Regex("""\s+"""), " ").trim().ifBlank { raw.trim() }
  }

  private fun cleanArtistName(raw: String): String =
    raw
      .removeSuffix(" - Topic")
      .replace(Regex("""(?i)\s*[(\[](?:feat\.?|ft\.?)[^)\]]*[)\]]"""), "")
      .replace(Regex("""(?i)\s*(?:feat\.?|ft\.?)\s+.*$"""), "")
      .trim()

  private fun versionTags(rawTitle: String): Set<String> {
    val tags = mutableSetOf<String>()
    val segments = mutableListOf<String>()
    Regex("""[({\[]+(.*?)[)}\]]+""").findAll(rawTitle).forEach { segments.add(it.groupValues[1]) }
    Regex("""\s*[-–—:]\s*([^-–—:(\[]+)\s*$""").find(rawTitle)?.let { segments.add(it.groupValues[1]) }
    for (segment in segments) {
      val lower = " ${segment.lowercase(Locale.ROOT)} "
      for ((keyword, tag) in VERSION_KEYWORDS) {
        if (lower.contains(keyword)) tags.add(tag)
      }
    }
    return tags
  }

  private fun languageConflict(a: String, b: String): Boolean {
    fun langs(text: String) =
      text
        .lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .split(' ')
        .filter { it in LANGUAGE_TOKENS }
        .toSet()
    val left = langs(a)
    val right = langs(b)
    return left.isNotEmpty() && right.isNotEmpty() && left.none(right::contains)
  }

  private fun sameVersion(reqTitle: String, candTitle: String): Boolean =
    versionTags(reqTitle) == versionTags(candTitle) && !languageConflict(reqTitle, candTitle)

  private fun stripLeadingArtistPrefix(raw: String): String {
    val stripped = raw.replace(Regex("""^\s*.+?\s*[-–—:]\s+(?=\S)"""), "").trim()
    return if (stripped.length >= 2) stripped else raw.trim()
  }

  private fun titlesMatch(candidateTitle: String, requestTitle: String): Boolean {
    return listOf(candidateTitle, stripLeadingArtistPrefix(candidateTitle)).any { cand ->
      val ca = cand.trim()
      val cb = requestTitle.trim()
      if (ca.isBlank() || cb.isBlank()) return@any false
      if (ca.equals(cb, ignoreCase = true)) return@any true
      if (ca.contains(cb, ignoreCase = true) || cb.contains(ca, ignoreCase = true)) {
        val ratio = minOf(ca.length, cb.length).toDouble() / maxOf(ca.length, cb.length)
        if (ratio >= 0.7) return@any true
      }
      calculateTokenOverlap(ca, cb) >= 0.5
    }
  }

  private fun artistMatches(candidateArtist: String, requestArtist: String): Boolean {
    val ca = candidateArtist.trim()
    val ra = requestArtist.trim()
    if (ca.isBlank() || ra.isBlank()) return false
    if (ca.equals(ra, ignoreCase = true)) return true
    if (ca.contains(ra, ignoreCase = true) || ra.contains(ca, ignoreCase = true)) {
      if (minOf(ca.length, ra.length) < 4) return calculateTokenOverlap(ca, ra) >= 0.5
      val ratio = minOf(ca.length, ra.length).toDouble() / maxOf(ca.length, ra.length)
      if (ratio >= 0.6) return true
    }
    return calculateTokenOverlap(ca, ra) >= 0.5
  }

  private fun calculateTokenOverlap(s1: String, s2: String): Double {
    val a = s1.lowercase(Locale.ROOT).split(Regex("""\s+""")).filter { it.isNotBlank() }.toSet()
    val b = s2.lowercase(Locale.ROOT).split(Regex("""\s+""")).filter { it.isNotBlank() }.toSet()
    val union = a.union(b).size
    return if (union > 0) a.intersect(b).size.toDouble() / union else 0.0
  }

  private suspend fun getLyricsExact(
    trackName: String,
    artistName: String,
    albumName: String?,
    duration: Int?,
  ): Track? = runCatching {
    val resp =
      client.get("/api/get") {
        parameter("track_name", trackName.trim())
        parameter("artist_name", artistName.trim())
        if (!albumName.isNullOrBlank()) parameter("album_name", albumName.trim())
        if (duration != null && duration > 0) parameter("duration", duration)
      }
    if (!resp.status.isSuccess()) return@runCatching null
    resp.body<Track>()
  }.getOrNull()

  private suspend fun queryLyricsWithParams(
    trackName: String? = null,
    artistName: String? = null,
    albumName: String? = null,
    query: String? = null,
  ): List<Track> = runCatching {
    val resp =
      client.get("/api/search") {
        if (query != null) parameter("q", query)
        if (trackName != null) parameter("track_name", trackName)
        if (artistName != null) parameter("artist_name", artistName)
        if (albumName != null) parameter("album_name", albumName)
      }
    if (!resp.status.isSuccess()) return@runCatching emptyList()
    resp.body<List<Track>>()
  }
    .getOrDefault(emptyList())

  private suspend fun queryLyrics(
    artist: String,
    title: String,
    album: String? = null,
  ): List<Track> {
    val cleanedTitle = cleanTitlePreserveVersion(title)
    val cleanedArtist = cleanArtistName(artist)
    val primaryArtist =
      cleanedArtist.split(",", "&", ";", "/").firstOrNull()?.trim()?.ifBlank { cleanedArtist }
        ?: cleanedArtist

    // Always keep artist in query first so homonym titles don't drown out the real recording.
    var results =
      queryLyricsWithParams(trackName = cleanedTitle, artistName = primaryArtist, albumName = album)
        .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
    if (results.isNotEmpty()) return results

    if (primaryArtist != cleanedArtist) {
      results =
        queryLyricsWithParams(
            trackName = cleanedTitle,
            artistName = cleanedArtist,
            albumName = album,
          )
          .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
      if (results.isNotEmpty()) return results
    }

    results =
      queryLyricsWithParams(query = "$cleanedArtist $cleanedTitle".trim()).filter {
        !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank()
      }
    if (results.isNotEmpty()) return results

    if (cleanedTitle != title.trim() || cleanedArtist != artist.trim()) {
      results =
        queryLyricsWithParams(trackName = title.trim(), artistName = artist.trim()).filter {
          !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank()
        }
    }

    return results
  }

  private fun selectVerifiedBest(
    candidates: List<Track>,
    rawTitle: String,
    cleanTitle: String,
    cleanArtist: String,
    duration: Int,
  ): Track? {
    data class Scored(val record: Track, val delta: Double)

    val matched =
      candidates
        .mapNotNull { cand ->
          val candArtist = cleanArtistName(cand.artistName)
          if (cleanArtist.isNotBlank() && !artistMatches(candArtist, cleanArtist)) {
            return@mapNotNull null
          }
          if (!sameVersion(rawTitle, cand.trackName)) return@mapNotNull null
          val candTitle = cleanTitlePreserveVersion(cand.trackName)
          if (!titlesMatch(candTitle, cleanTitle)) return@mapNotNull null
          val delta =
            if (duration > 0 && cand.duration > 0.0) abs(cand.duration - duration) else 0.0
          Scored(cand, delta)
        }
        .sortedBy { it.delta }

    if (matched.isEmpty()) return null

    fun pick(predicate: (Track) -> Boolean, maxDelta: Double): Track? =
      matched.firstOrNull { it.delta <= maxDelta && predicate(it.record) }?.record

    // Strict version pin first (<=8s), then relaxed (<=30s) for MV/intro lengths, never wrong song.
    return pick({ !it.syncedLyrics.isNullOrBlank() }, STRICT_DURATION_DELTA)
      ?: pick({ !it.syncedLyrics.isNullOrBlank() }, RELAXED_DURATION_DELTA)
      ?: pick({ !it.syncedLyrics.isNullOrBlank() }, if (duration > 0) 45.0 else Double.MAX_VALUE)
      ?: pick({ !it.plainLyrics.isNullOrBlank() }, STRICT_DURATION_DELTA)
      ?: pick({ !it.plainLyrics.isNullOrBlank() }, RELAXED_DURATION_DELTA)
      ?: matched.firstOrNull { !it.record.plainLyrics.isNullOrBlank() }?.record
  }

  suspend fun getLyrics(
    title: String,
    artist: String,
    duration: Int,
    album: String? = null,
  ) = runCatching {
    val cleanTitle = cleanTitlePreserveVersion(title)
    val cleanArtist = cleanArtistName(artist)
    val validDuration = duration.takeIf { it > 0 }

    // 1. Exact matches via /api/get, strictest first (pins exact album/duration cut).
    val exactAttempts =
      buildList {
        add(Triple(title, artist, album to validDuration))
        add(Triple(title, artist, null to validDuration))
        if (cleanTitle != title || cleanArtist != artist) {
          add(Triple(cleanTitle, cleanArtist, album to validDuration))
          add(Triple(cleanTitle, cleanArtist, null to validDuration))
        }
        // Only try duration-less exact lookup as fallback after duration-pinned lookups.
        add(Triple(cleanTitle, cleanArtist, null to null))
      }.distinct()

    for ((t, a, params) in exactAttempts) {
      val exact = getLyricsExact(t, a, params.first, params.second) ?: continue
      val text = exact.syncedLyrics?.takeIf { it.isNotBlank() } ?: exact.plainLyrics?.takeIf { it.isNotBlank() }
      if (text != null) {
        return@runCatching text
      }
    }

    // 2. Strict /api/search fallback (artist gate + version/language gate + tiered duration).
    val tracks = queryLyrics(artist, title, album)
    val best = selectVerifiedBest(tracks, title, cleanTitle, cleanArtist, duration)
    val text =
      best?.let { it.syncedLyrics?.takeIf { s -> s.isNotBlank() } ?: it.plainLyrics?.takeIf { p -> p.isNotBlank() } }
    if (text != null) {
      return@runCatching text
    } else {
      throw IllegalStateException("Lyrics unavailable")
    }
  }

  suspend fun getAllLyrics(
    title: String,
    artist: String,
    duration: Int,
    album: String? = null,
    callback: (String) -> Unit,
  ) {
    val cleanTitle = cleanTitlePreserveVersion(title)
    val cleanArtist = cleanArtistName(artist)
    val tracks = queryLyrics(artist, title, album)
    var count = 0
    var plain = 0

    val verifiedTracks =
      tracks.filter { cand ->
        (cleanArtist.isBlank() || artistMatches(cleanArtistName(cand.artistName), cleanArtist)) &&
          sameVersion(title, cand.trackName) &&
          titlesMatch(cleanTitlePreserveVersion(cand.trackName), cleanTitle)
      }

    val sortedTracks =
      when {
        duration <= 0 -> {
          verifiedTracks.sortedByDescending { track ->
            var score = 0.0
            if (!track.syncedLyrics.isNullOrBlank()) score += 1.0
            score +=
              (calculateStringSimilarity(cleanTitle, track.trackName) +
                calculateStringSimilarity(cleanArtist, track.artistName)) / 2.0
            score
          }
        }
        else -> {
          verifiedTracks.sortedBy { abs(it.duration.toInt() - duration) }
        }
      }

    sortedTracks.forEach { track ->
      currentCoroutineContext().ensureActive()
      if (count <= 4) {
        if (!track.syncedLyrics.isNullOrBlank() && duration <= 0) {
          count++
          track.syncedLyrics.let(callback)
        } else {
          val delta = abs(track.duration.toInt() - duration)
          if (!track.syncedLyrics.isNullOrBlank() && delta <= 15) {
            count++
            track.syncedLyrics.let(callback)
          }
          if (!track.plainLyrics.isNullOrBlank() && delta <= 15 && plain == 0) {
            count++
            plain++
            track.plainLyrics.let(callback)
          }
        }
      }
    }
  }

  private fun calculateStringSimilarity(str1: String, str2: String): Double {
    val s1 = str1.trim().lowercase()
    val s2 = str2.trim().lowercase()

    if (s1 == s2) return 1.0
    if (s1.isEmpty() || s2.isEmpty()) return 0.0

    return when {
      s1.contains(s2) || s2.contains(s1) -> 0.8
      else -> {
        val maxLength = maxOf(s1.length, s2.length)
        val distance = levenshteinDistance(s1, s2)
        1.0 - (distance.toDouble() / maxLength)
      }
    }
  }

  private fun levenshteinDistance(str1: String, str2: String): Int {
    val len1 = str1.length
    val len2 = str2.length
    val matrix = Array(len1 + 1) { IntArray(len2 + 1) }

    for (i in 0..len1) matrix[i][0] = i
    for (j in 0..len2) matrix[0][j] = j

    for (i in 1..len1) {
      for (j in 1..len2) {
        val cost = if (str1[i - 1] == str2[j - 1]) 0 else 1
        matrix[i][j] =
          minOf(
            matrix[i - 1][j] + 1, // deletion
            matrix[i][j - 1] + 1, // insertion
            matrix[i - 1][j - 1] + cost, // substitution
          )
      }
    }

    return matrix[len1][len2]
  }

  suspend fun lyrics(
    artist: String,
    title: String,
  ) = runCatching { queryLyrics(artist = artist, title = title, album = null) }

  @JvmInline
  value class Lyrics(
    val text: String,
  ) {
    val sentences
      get() = runCatching {
        buildMap {
          put(0L, "")
          text
            .trim()
            .lines()
            .filter { it.length >= 10 }
            .forEach {
              put(
                it[8].digitToInt() * 10L +
                  it[7].digitToInt() * 100 +
                  it[5].digitToInt() * 1000 +
                  it[4].digitToInt() * 10000 +
                  it[2].digitToInt() * 60 * 1000 +
                  it[1].digitToInt() * 600 * 1000,
                it.substring(10),
              )
            }
        }
      }
        .getOrNull()
  }
}
