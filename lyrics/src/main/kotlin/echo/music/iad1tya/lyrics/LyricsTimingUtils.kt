package echo.music.iad1tya.lyrics

import java.io.StringReader
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/**
 * Timed lyric model and accuracy/sanitization helpers adapted from LastWave-native (GPL-3.0).
 * Serializes back to Thursday Music's native LRC / Enhanced LRC format so every screen works
 * unchanged while fixing duplicate timestamps, overlaps, `[offset:]`, `lyricOffset`, and wrong-cut
 * timelines.
 */
data class TimedLyricSyllable(
  val timeMs: Long,
  val durationMs: Long,
  val text: String,
  val isBackground: Boolean = false,
  val appendToPrevious: Boolean = false,
)

data class TimedLyricLine(
  val timeMs: Long,
  val durationMs: Long = 0L,
  val text: String,
  val syllables: List<TimedLyricSyllable> = emptyList(),
  val agent: String? = null,
  val isBackground: Boolean = false,
) {
  val hasSyllables: Boolean
    get() = syllables.isNotEmpty()
}

object LyricsTimingUtils {
  private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]""")
  private val WORD_STAMP_REGEX = Regex("""<(\d{1,3}):(\d{2})[.:](\d{1,3})>""")
  private val OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
  private val WHITESPACE = Regex("""\s+""")

  private val CREDIT_ROW =
    Regex(
      """^(?:lyrics?|words?|music|song|composition|arrangement|translation|romani[sz]ation|transcription|sync(?:ed|hroni[sz]ed)?|tim(?:ed|ing)|subtitles?|lrc|karaoke)?\s*(?:written|composed|produced|arranged|performed|provided|licensed|powered|courtesy|translated|romani[sz]ed|transcribed|synced|synchroni[sz]ed|timed|edited|encoded|uploaded|submitted|contributed|mixed|mastered)\s*(?:by|of)\b.*$""",
      RegexOption.IGNORE_CASE,
    )
  private val CREDIT_LABEL =
    Regex(
      """^(?:lyricists?|lyrics|composers?|music|writers?|songwriters?|producers?|arrangers?|arrangement|mix(?:ing)?|master(?:ing)?|engineers?|publishers?|label|copyright|credits?|contributors?|source|provider|translators?|translation|transcriber|lrc\s*maker|title|artist|album|creator|author|length|offset|by|作词|作詞|作曲|编曲|編曲|词|詞|曲|制作人|製作人|监制|監製|混音|母带|母帶|录音|錄音|和声|和聲)\s*[:：].*$""",
      RegexOption.IGNORE_CASE,
    )
  private val LRC_ID_TAG =
    Regex("""^\[(?:ar|ti|al|au|by|offset|length|re|ve|tool|#)\s*:[^\]]*]$""", RegexOption.IGNORE_CASE)
  private val PROVIDER_ROW =
    Regex(
      """^(?:(?:lyrics|synced lyrics|lrc)\s*(?:from|via|by|on)?\s*)?(?:lrclib|genius|kugou|netease|qq\s*music|spotify|apple\s*music|binilyrics|paxsenix|lyricsplus|megalobiz|unison|betterlyrics|lyricfind|petitlyrics|azlyrics|youtube\s*music)(?:\.com)?\s*(?:lyrics)?\s*$""",
      RegexOption.IGNORE_CASE,
    )
  private val FILLER_ROW =
    Regex("""^(?:纯音乐[，,\s]*请欣赏.*|纯音乐.*|此歌曲为没有填词的纯音乐.*|没有填词.*|暂无歌词.*|歌词加载中.*|無歌詞.*|インストゥルメンタル.*)$""")
  private val SECTION_HEADER =
    Regex(
      """^[\[(]\s*(?:intro|outro|verse|pre[-\s]?chorus|post[-\s]?chorus|chorus|hook|bridge|refrain|interlude|break|drop|breakdown|instrumental|solo|guitar\s*solo|piano\s*solo|music|applause|cheering|beat\s*drop|spoken|skit)(?:\s*\d+)?(?:\s*[:\-–].*)?\s*[\])]$""",
      RegexOption.IGNORE_CASE,
    )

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

  fun shouldSuppress(text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty()) return false
    return CREDIT_ROW.matches(t) ||
      CREDIT_LABEL.matches(t) ||
      LRC_ID_TAG.matches(t) ||
      PROVIDER_ROW.matches(t) ||
      FILLER_ROW.matches(t) ||
      SECTION_HEADER.matches(t)
  }

  fun decodeEntities(raw: String): String {
    if ('&' !in raw) return raw
    return raw
      .replace(Regex("&#x([0-9a-fA-F]+);")) {
        runCatching { it.groupValues[1].toInt(16).toChar().toString() }.getOrDefault(it.value)
      }
      .replace(Regex("&#(\\d+);")) {
        runCatching { it.groupValues[1].toInt().toChar().toString() }.getOrDefault(it.value)
      }
      .replace("&nbsp;", " ")
      .replace("&quot;", "\"")
      .replace("&apos;", "'")
      .replace("&#39;", "'")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&amp;", "&")
  }

  fun cleanSearchTitle(raw: String): String =
    raw
      .replace(Regex("""(?i)\s*[(\[](?:feat\.?|ft\.?|featuring|with)[^)\]]*[)\]]"""), " ")
      .replace(Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\.?\s+.*$"""), " ")
      .replace(
        Regex(
          """(?i)\s*[(\[]\s*(?:official\s*)?(?:music\s*)?(?:video|audio|visuali[sz]er|lyrics?\s*video|lyrics?|m/?v|hd|hq|4k|full\s*song)\s*[)\]]""",
        ),
        " ",
      )
      .replace(Regex("""(?i)\s*[(\[]\s*official\s*[)\]]"""), " ")
      .replace(WHITESPACE, " ")
      .trim()
      .trimEnd(',', '-', '–', '—')
      .trim()
      .ifBlank { raw.trim() }

  fun cleanSearchArtist(raw: String): String =
    raw
      .removeSuffix(" - Topic")
      .replace(Regex("""(?i)\s*[(\[](?:feat\.?|ft\.?)[^)\]]*[)\]]"""), "")
      .replace(Regex("""(?i)\s*(?:feat\.?|ft\.?)\s+.*$"""), "")
      .trim()
      .ifBlank { raw.trim() }

  fun sameVersion(requestTitle: String, candidateTitle: String): Boolean {
    fun versionTags(title: String): Set<String> {
      val tags = mutableSetOf<String>()
      val segments = mutableListOf<String>()
      Regex("""[({\[]+(.*?)[)}\]]+""").findAll(title).forEach { segments.add(it.groupValues[1]) }
      Regex("""\s*[-–—:]\s*([^-–—:(\[]+)\s*$""").find(title)?.let { segments.add(it.groupValues[1]) }
      for (segment in segments) {
        val lower = " ${segment.lowercase(Locale.ROOT)} "
        for ((kw, tag) in VERSION_KEYWORDS) {
          if (lower.contains(kw)) tags.add(tag)
        }
      }
      return tags
    }
    fun langs(text: String) =
      text
        .lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .split(' ')
        .filter { it in LANGUAGE_TOKENS }
        .toSet()

    if (versionTags(requestTitle) != versionTags(candidateTitle)) return false
    val l1 = langs(requestTitle)
    val l2 = langs(candidateTitle)
    if (l1.isNotEmpty() && l2.isNotEmpty() && l1.none(l2::contains)) return false
    return true
  }

  fun titlesMatch(candidate: String, request: String): Boolean {
    val stripped = candidate.replace(Regex("""^\s*.+?\s*[-–—:]\s+(?=\S)"""), "").trim()
    return listOf(candidate, if (stripped.length >= 2) stripped else candidate).any { c ->
      val a = c.trim().lowercase(Locale.ROOT)
      val b = request.trim().lowercase(Locale.ROOT)
      if (a.isBlank() || b.isBlank()) return@any false
      if (a == b) return@any true
      if (a.contains(b) || b.contains(a)) {
        val ratio = minOf(a.length, b.length).toDouble() / maxOf(a.length, b.length)
        if (ratio >= 0.7) return@any true
      }
      tokenDice(a, b) >= 0.5
    }
  }

  fun artistMatches(candidate: String, request: String): Boolean {
    val a = candidate.trim().lowercase(Locale.ROOT)
    val b = request.trim().lowercase(Locale.ROOT)
    if (a.isBlank() || b.isBlank()) return false
    if (a == b) return true
    if (a.contains(b) || b.contains(a)) {
      if (minOf(a.length, b.length) < 4) return tokenDice(a, b) >= 0.5
      val ratio = minOf(a.length, b.length).toDouble() / maxOf(a.length, b.length)
      if (ratio >= 0.6) return true
    }
    return tokenDice(a, b) >= 0.5
  }

  private fun tokenDice(a: String, b: String): Double {
    val sa = a.split(Regex("""\s+""")).filter { it.isNotBlank() }.toSet()
    val sb = b.split(Regex("""\s+""")).filter { it.isNotBlank() }.toSet()
    val union = sa.union(sb).size
    return if (union > 0) sa.intersect(sb).size.toDouble() / union else 0.0
  }

  /**
   * Rejects timelines that clearly belong to a different cut/song (running 45s+ past the track
   * or covering under half while missing 90s+).
   */
  fun plausibleDuration(lines: List<TimedLyricLine>, durationSeconds: Int?): Boolean {
    if (durationSeconds == null || durationSeconds <= 0) return true
    if (lines.size < 3) return true
    val expectedMs = durationSeconds * 1000L
    if (expectedMs < 60_000L) return true
    val endMs =
      lines.maxOfOrNull { line ->
        val sylEnd = line.syllables.maxOfOrNull { it.timeMs + it.durationMs } ?: 0L
        maxOf(line.timeMs + line.durationMs, sylEnd, line.timeMs)
      } ?: return true
    if (endMs <= 0L) return true
    if (endMs > expectedMs + 45_000L) return false
    if (endMs < expectedMs * 0.5 && expectedMs - endMs > 90_000L) return false
    return true
  }

  /** Validates raw LRC/Enhanced LRC output from any provider against the track duration. */
  fun isPlausibleLrc(lrc: String, durationSeconds: Int?): Boolean {
    if (durationSeconds == null || durationSeconds <= 0) return true
    val parsed = parseLrc(lrc)
    if (parsed.isEmpty()) return true
    return plausibleDuration(parsed, durationSeconds)
  }

  /**
   * Edge-to-edge normalization: collapses duplicate lines and clamps overlapping line/syllable ends
   * to the next start so two rows never light up simultaneously.
   */
  fun normalizeTiming(lines: List<TimedLyricLine>): List<TimedLyricLine> {
    if (lines.isEmpty()) return lines
    val cleaned = lines.filterNot { shouldSuppress(it.text) }.sortedBy { it.timeMs }
    val deduped = ArrayList<TimedLyricLine>(cleaned.size)
    for (line in cleaned) {
      val prev = deduped.lastOrNull()
      if (
        prev != null &&
          prev.timeMs == line.timeMs &&
          prev.text.trim() == line.text.trim() &&
          prev.syllables.size == line.syllables.size
      ) {
        continue
      }
      deduped += line
    }
    return deduped.mapIndexed { index, line ->
      val nextStart = deduped.getOrNull(index + 1)?.timeMs
      var duration = line.durationMs
      if (duration > 0 && nextStart != null && nextStart > line.timeMs && line.timeMs + duration > nextStart) {
        duration = nextStart - line.timeMs
      }
      val lineEnd =
        if (duration > 0) line.timeMs + duration
        else line.syllables.maxOfOrNull { it.timeMs + it.durationMs } ?: line.timeMs
      val syllables =
        if (line.syllables.isEmpty()) {
          emptyList()
        } else {
          val ordered = line.syllables.sortedBy { it.timeMs }
          ordered.mapIndexed { si, syl ->
            val nextSylStart = ordered.getOrNull(si + 1)?.timeMs
            var end = syl.timeMs + syl.durationMs
            if (nextSylStart != null && nextSylStart > syl.timeMs && end > nextSylStart) {
              end = nextSylStart
            }
            if (lineEnd > syl.timeMs && end > lineEnd) end = lineEnd
            if (end < syl.timeMs) end = syl.timeMs
            if (end - syl.timeMs != syl.durationMs) syl.copy(durationMs = end - syl.timeMs) else syl
          }
        }
      line.copy(durationMs = duration.coerceAtLeast(0L), syllables = syllables)
    }
  }

  /** Detects Enhanced LRC word-timing tags (`<mm:ss.xx>word`) or TTML-derived word tokens. */
  fun isWordSyncedLrc(lrc: String): Boolean {
    if (lrc.isBlank()) return false
    return WORD_STAMP_REGEX.containsMatchIn(lrc) || lrc.contains("|") && lrc.contains("<") && lrc.contains(">")
  }

  /** Applies `[offset:±ms]` inside LRC files and returns normalized LRC lines. */
  fun normalizeLrcText(rawLrc: String): String {
    if (rawLrc.isBlank()) return rawLrc
    val parsed = parseLrc(rawLrc)
    if (parsed.isEmpty()) {
      return rawLrc.lines().filterNot { shouldSuppress(it) }.joinToString("\n").trim()
    }
    return toLrcString(normalizeTiming(parsed))
  }

  fun parseLrc(lrcContent: String): List<TimedLyricLine> {
    data class Raw(val timeMs: Long, val body: String)
    val raws = mutableListOf<Raw>()
    var offsetMs = 0L

    for (line in lrcContent.lines()) {
      val trimmed = line.trim()
      if (trimmed.isEmpty()) continue
      val offsetMatch = OFFSET_REGEX.find(trimmed)
      if (offsetMatch != null) {
        offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
        continue
      }
      val matches = TIMESTAMP_REGEX.findAll(trimmed).toList()
      if (matches.isEmpty()) continue
      val body = trimmed.replace(TIMESTAMP_REGEX, "")
      for (match in matches) {
        val ms =
          stampToMs(
            match.groupValues[1].toLongOrNull() ?: 0L,
            match.groupValues[2].toLongOrNull() ?: 0L,
            match.groupValues.getOrNull(3).orEmpty(),
          ) - offsetMs
        raws += Raw(ms.coerceAtLeast(0L), body)
      }
    }
    raws.sortBy { it.timeMs }

    val out = ArrayList<TimedLyricLine>(raws.size)
    raws.forEachIndexed { index, raw ->
      val nextStart = raws.getOrNull(index + 1)?.timeMs
      var body = raw.body.trimStart()
      var agent: String? = null
      val agentMatch = Regex("""^\{agent:([^}]+)\}""").find(body)
      if (agentMatch != null) {
        agent = agentMatch.groupValues[1]
        body = body.removePrefix(agentMatch.value)
      }
      val isBg = body.startsWith("{bg}")
      if (isBg) body = body.removePrefix("{bg}")
      val words = parseWordRuns(body, raw.timeMs, nextStart, offsetMs)
      val cleanText = decodeEntities(body.replace(WORD_STAMP_REGEX, "")).replace(WHITESPACE, " ").trim()
      if (cleanText.isBlank()) return@forEachIndexed
      val start = if (words.isNotEmpty()) minOf(raw.timeMs, words.first().timeMs) else raw.timeMs
      val duration = if (nextStart != null && nextStart > start) nextStart - start else 0L
      out +=
        TimedLyricLine(
          timeMs = start,
          durationMs = duration,
          text = cleanText,
          syllables = words,
          agent = agent,
          isBackground = isBg,
        )
    }
    return out
  }

  private fun parseWordRuns(
    body: String,
    lineStartMs: Long,
    lineEndMs: Long?,
    offsetMs: Long,
  ): List<TimedLyricSyllable> {
    val marks = WORD_STAMP_REGEX.findAll(body).toList()
    if (marks.isEmpty()) return emptyList()
    val runs = mutableListOf<Pair<Long, String>>()
    val first = marks.first()
    val lead = body.substring(0, first.range.first)
    if (lead.trim().isNotEmpty()) {
      val firstMs =
        stampToMs(
          first.groupValues[1].toLongOrNull() ?: 0L,
          first.groupValues[2].toLongOrNull() ?: 0L,
          first.groupValues[3],
        ) - offsetMs
      runs += minOf(lineStartMs, firstMs.coerceAtLeast(0L)) to lead
    }
    marks.forEachIndexed { i, mark ->
      val until = marks.getOrNull(i + 1)?.range?.first ?: body.length
      val ms =
        stampToMs(
          mark.groupValues[1].toLongOrNull() ?: 0L,
          mark.groupValues[2].toLongOrNull() ?: 0L,
          mark.groupValues[3],
        ) - offsetMs
      runs += ms.coerceAtLeast(0L) to body.substring(mark.range.last + 1, until)
    }
    return runs.mapIndexedNotNull { i, (ms, rawText) ->
      val text = decodeEntities(rawText).trim()
      if (text.isEmpty()) return@mapIndexedNotNull null
      val endMs = runs.getOrNull(i + 1)?.first ?: lineEndMs ?: (ms + 600L)
      TimedLyricSyllable(ms, (endMs - ms).coerceAtLeast(0L), text)
    }
  }

  fun stampToMs(minutes: Long, seconds: Long, fraction: String): Long {
    val fracMs =
      when (fraction.length) {
        1 -> (fraction.toLongOrNull() ?: 0L) * 100
        2 -> (fraction.toLongOrNull() ?: 0L) * 10
        3 -> fraction.toLongOrNull() ?: 0L
        else -> 0L
      }
    return minutes * 60_000L + seconds * 1_000L + fracMs
  }

  fun formatStamp(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val minutes = clamped / 60_000L
    val seconds = (clamped % 60_000L) / 1_000L
    val millis = clamped % 1_000L
    return String.format(Locale.ROOT, "%02d:%02d.%03d", minutes, seconds, millis)
  }

  /** Serializes to Thursday Music's native Enhanced LRC / standard LRC format. */
  fun toLrcString(lines: List<TimedLyricLine>): String {
    val normalized = normalizeTiming(lines)
    if (normalized.isEmpty()) return ""
    return buildString {
      for (line in normalized) {
        val text = line.text.trim()
        if (text.isEmpty()) continue
        append('[').append(formatStamp(line.timeMs)).append(']')
        if (!line.agent.isNullOrBlank()) append("{agent:${line.agent}}")
        if (line.isBackground) append("{bg}")
        if (line.syllables.isNotEmpty()) {
          line.syllables.forEachIndexed { idx, syl ->
            if (idx > 0 && !syl.appendToPrevious) append(' ')
            append('<').append(formatStamp(syl.timeMs)).append('>').append(syl.text.trim())
          }
        } else {
          append(text)
        }
        append('\n')
      }
    }.trimEnd()
  }

  /** Parses TTML (with `<audio lyricOffset="…"/>`, `x-bg`, `x-roman` skip, word timing). */
  fun parseTtml(ttml: String): List<TimedLyricLine> {
    if (ttml.isBlank() || "<p" !in ttml.lowercase(Locale.ROOT)) return emptyList()
    return runCatching {
      val factory =
        DocumentBuilderFactory.newInstance().apply {
          isNamespaceAware = false
          runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
          runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
          runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
          runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
          runCatching { isExpandEntityReferences = false }
        }
      val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(ttml)))
      val offsetMs = readLyricOffsetMs(doc)
      val paragraphs = doc.getElementsByTagName("p")
      val out = ArrayList<TimedLyricLine>(paragraphs.length)
      for (i in 0 until paragraphs.length) {
        val p = paragraphs.item(i) as? Element ?: continue
        val begin = attrTimeMs(p, "begin") ?: continue
        val end = attrTimeMs(p, "end")
        val agent = attrByLocal(p, "agent").ifBlank { null }
        val leadSyls = mutableListOf<TimedLyricSyllable>()
        val bgSyls = mutableListOf<TimedLyricSyllable>()
        collectTtmlSpans(p, leadSyls, bgSyls, isBg = false)
        val leadText = directLeadText(p).replace(WHITESPACE, " ").trim()
        val finalLeadText =
          if (leadText.isNotEmpty()) leadText
          else leadSyls.joinToString("") { (if (it.appendToPrevious) "" else " ") + it.text }.trim()
        if (finalLeadText.isNotEmpty()) {
          val lineStart = (minOf(begin, leadSyls.firstOrNull()?.timeMs ?: begin) + offsetMs).coerceAtLeast(0L)
          val rawDur = if (end != null && end > begin) end - begin else 0L
          val shiftedLead =
            leadSyls.map { it.copy(timeMs = (it.timeMs + offsetMs).coerceAtLeast(0L)) }
          out += TimedLyricLine(lineStart, rawDur, finalLeadText, shiftedLead, agent = agent)
        }
        if (bgSyls.isNotEmpty()) {
          val bgStart = (bgSyls.first().timeMs + offsetMs).coerceAtLeast(0L)
          val bgEnd = bgSyls.maxOf { it.timeMs + it.durationMs } + offsetMs
          val bgText =
            bgSyls.joinToString("") { (if (it.appendToPrevious) "" else " ") + it.text }.trim()
          val shiftedBg =
            bgSyls.map { it.copy(timeMs = (it.timeMs + offsetMs).coerceAtLeast(0L), isBackground = true) }
          if (bgText.isNotEmpty()) {
            out += TimedLyricLine(bgStart, (bgEnd - bgStart).coerceAtLeast(0L), bgText, shiftedBg, agent = agent, isBackground = true)
          }
        }
      }
      normalizeTiming(out)
    }.getOrDefault(emptyList())
  }

  private fun collectTtmlSpans(
    node: Node,
    leadOut: MutableList<TimedLyricSyllable>,
    bgOut: MutableList<TimedLyricSyllable>,
    isBg: Boolean,
  ) {
    val children = node.childNodes
    for (i in 0 until children.length) {
      val child = children.item(i)
      if (child.nodeType != Node.ELEMENT_NODE) continue
      val el = child as Element
      if (el.tagName.substringAfter(':').lowercase(Locale.ROOT) != "span") continue
      val role = attrByLocal(el, "role")
      if (role == "x-translation" || role == "x-roman") continue
      val childBg = isBg || role == "x-bg"
      val begin = attrTimeMs(el, "begin")
      val end = attrTimeMs(el, "end")
      val hasChildSpan =
        (0 until el.childNodes.length).any { idx ->
          val c = el.childNodes.item(idx)
          c.nodeType == Node.ELEMENT_NODE &&
            (c as Element).tagName.substringAfter(':').lowercase(Locale.ROOT) == "span"
        }
      if (hasChildSpan) {
        collectTtmlSpans(el, leadOut, bgOut, childBg)
      } else if (begin != null) {
        val rawText = el.textContent.orEmpty()
        val trimmed = rawText.trim()
        if (trimmed.isNotEmpty()) {
          val prev = child.previousSibling
          val leadingSpace =
            prev?.nodeType == Node.TEXT_NODE && prev.textContent?.any { it.isWhitespace() } == true
          val target = if (childBg) bgOut else leadOut
          val append =
            target.isNotEmpty() && !leadingSpace && (rawText.firstOrNull()?.isWhitespace() != true)
          val dur = if (end != null && end > begin) end - begin else 0L
          target += TimedLyricSyllable(begin, dur, trimmed, isBackground = childBg, appendToPrevious = append)
        }
      }
    }
  }

  private fun directLeadText(p: Element): String {
    val sb = StringBuilder()
    val children = p.childNodes
    for (i in 0 until children.length) {
      val node = children.item(i)
      when (node.nodeType) {
        Node.TEXT_NODE -> sb.append(node.textContent)
        Node.ELEMENT_NODE -> {
          val el = node as Element
          val role = attrByLocal(el, "role")
          if (role != "x-bg" && role != "x-translation" && role != "x-roman") {
            sb.append(el.textContent)
          }
        }
      }
    }
    return sb.toString()
  }

  private fun readLyricOffsetMs(doc: Document): Long {
    val nodes = doc.getElementsByTagName("*")
    for (i in 0 until nodes.length) {
      val el = nodes.item(i) as? Element ?: continue
      if (el.tagName.substringAfter(':').lowercase(Locale.ROOT) != "audio") continue
      val attrs = el.attributes ?: continue
      for (j in 0 until attrs.length) {
        val attr = attrs.item(j) ?: continue
        if (attr.nodeName.substringAfter(':') == "lyricOffset") {
          val sec = attr.nodeValue?.toDoubleOrNull()
          if (sec != null && sec.isFinite()) return (sec * 1000.0).toLong()
        }
      }
    }
    return 0L
  }

  private fun attrByLocal(el: Element, local: String): String {
    val attrs = el.attributes ?: return ""
    for (i in 0 until attrs.length) {
      val attr = attrs.item(i) ?: continue
      val name = attr.nodeName
      if (name == local || name.endsWith(":$local")) return attr.nodeValue.orEmpty()
    }
    return ""
  }

  private fun attrTimeMs(el: Element, name: String): Long? {
    val raw = el.getAttribute(name).trim().ifEmpty { return null }
    if (raw.endsWith("ms", ignoreCase = true)) return raw.dropLast(2).toDoubleOrNull()?.toLong()
    val stripped = if (raw.endsWith("s", ignoreCase = true) && ":" !in raw) raw.dropLast(1) else raw
    val parts = stripped.split(':')
    val seconds =
      when (parts.size) {
        1 -> parts[0].toDoubleOrNull()
        2 -> parts[0].toDoubleOrNull()?.let { m -> parts[1].toDoubleOrNull()?.let { m * 60 + it } }
        3 ->
          parts[0].toDoubleOrNull()?.let { h ->
            parts[1].toDoubleOrNull()?.let { m ->
              parts[2].toDoubleOrNull()?.let { h * 3600 + m * 60 + it }
            }
          }
        else -> null
      } ?: return null
    return (seconds * 1000.0).toLong()
  }

  fun safePlainText(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val cleaned =
      text
        .replace('\u00A0', ' ')
        .replace('\u200B', ' ')
        .replace('\uFEFF', ' ')
        .lines()
        .filterNot { shouldSuppress(it) }
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
    return cleaned.ifBlank { null }
  }
}
