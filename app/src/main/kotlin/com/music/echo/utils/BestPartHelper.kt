package echo.music.iad1tya.utils

import echo.music.iad1tya.lyrics.LyricsTimingUtils

/**
 * Pure chorus / "Best part" cue detector ported from LastWave-native `WrappedPreviewCue.kt`
 * (GPL-3.0). Finds `[Chorus]` / `[Hook]` / `[Refrain]` headings, recurring 2-line refrain pairs,
 * or falls back to ~35% of track duration for tracks <= 15 min.
 */
object BestPartHelper {
  const val SECTION_MS = 18_000L
  const val WORTH_A_JUMP_MS = 20_000L
  const val LEAVES_BEFORE_MS = 3_000L
  private const val LONGEST_GUESS_MS = 15 * 60_000L

  private val chorusHeading =
    Regex(
      """^[\[(]?\s*(?:chorus|hook|refrain)(?:\s*\d+)?(?:\s*[:\-–].*)?\s*[\])]?$""",
      RegexOption.IGNORE_CASE,
    )

  data class TimedLine(val timeMs: Long, val text: String)

  private val lrcLineRegex = Regex("""^\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?](.*)$""")
  private val wordTagRegex = Regex("""<\d{1,3}:\d{2}(?:\.\d{1,3})?>""")

  fun parseSimpleSyncedLines(rawLyrics: String?): List<TimedLine> {
    if (rawLyrics.isNullOrBlank()) return emptyList()
    val out = ArrayList<TimedLine>()
    for (raw in rawLyrics.lineSequence()) {
      val m = lrcLineRegex.matchEntire(raw.trim()) ?: continue
      val min = m.groupValues[1].toLongOrNull() ?: continue
      val sec = m.groupValues[2].toLongOrNull() ?: continue
      val fracStr = m.groupValues[3]
      val ms =
        when (fracStr.length) {
          0 -> 0L
          1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
          2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
          else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
      val text = m.groupValues[4].replace(wordTagRegex, "").trim()
      if (text.isNotEmpty()) {
        out.add(TimedLine(min * 60_000L + sec * 1_000L + ms, text))
      }
    }
    return out
  }

  /** Extracts clean displayable lyric lines (without timestamps) for Share Tile lyrics mode. */
  fun extractShareableLines(rawLyrics: String?, maxLines: Int = 60): List<String> {
    if (rawLyrics.isNullOrBlank()) return emptyList()
    val timed = parseSimpleSyncedLines(rawLyrics)
    val source =
      if (timed.isNotEmpty()) timed.map { it.text }
      else rawLyrics.lineSequence().map { it.trim() }.toList()
    return source
      .filter { line ->
        line.length in 2..140 &&
          !line.startsWith("[") &&
          line.any(Char::isLetterOrDigit) &&
          !LyricsTimingUtils.shouldSuppress(line)
      }
      .take(maxLines)
  }

  /** Returns the Best Part jump position in milliseconds, or null if not worth jumping. */
  fun bestPartJumpMs(
    durationMs: Long,
    rawLyrics: String?,
    lyricsOffsetMs: Long = 0L,
  ): Long? {
    if (durationMs <= WORTH_A_JUMP_MS + 5_000L) return null
    val lines = parseSimpleSyncedLines(rawLyrics)
    val first = findBestPartMs(durationMs, lines, fromMs = 0L)
    val chorus =
      if (first != null && first - lyricsOffsetMs < WORTH_A_JUMP_MS) {
        findBestPartMs(durationMs, lines, fromMs = first + SECTION_MS)
      } else {
        first
      }
    val target =
      chorus?.minus(lyricsOffsetMs)
        ?: ((durationMs * 0.35).toLong().coerceAtLeast(1L)).takeIf {
          durationMs <= LONGEST_GUESS_MS
        }
    return target?.takeIf { it in WORTH_A_JUMP_MS until (durationMs - 5_000L) }
  }

  private fun findBestPartMs(
    durationMs: Long,
    lines: List<TimedLine>,
    fromMs: Long,
  ): Long? {
    if (durationMs <= 1L || lines.isEmpty()) return null
    val earliest = (durationMs / 12).coerceIn(1L, 8_000L)
    val latest = (durationMs - minOf(SECTION_MS, durationMs / 3)).coerceAtMost(durationMs - 1)
    val valid = maxOf(earliest, fromMs)..latest

    lines.firstOrNull { it.timeMs in valid && chorusHeading.matches(it.text.trim()) }?.let {
      return it.timeMs
    }

    val sung =
      lines
        .asSequence()
        .filter {
          it.timeMs in 0L until durationMs &&
            it.text.any(Char::isLetterOrDigit) &&
            !LyricsTimingUtils.shouldSuppress(it.text)
        }
        .sortedBy { it.timeMs }
        .distinctBy { it.timeMs }
        .toList()

    fun keyOf(line: TimedLine) = line.text.filter(Char::isLetterOrDigit).lowercase()
    val phrases =
      sung
        .zipWithNext()
        .filter { (a, b) -> b.timeMs - a.timeMs in 1L..12_000L }
        .groupBy({ (a, b) -> keyOf(a) to keyOf(b) }, { (a, _) -> a.timeMs })

    val repeatGap = minOf(SECTION_MS, durationMs / 4)
    return phrases.values
      .asSequence()
      .filter { it.size > 1 && it.last() - it.first() >= repeatGap }
      .mapNotNull { times -> times.firstOrNull { it in valid } }
      .minOrNull()
  }
}
