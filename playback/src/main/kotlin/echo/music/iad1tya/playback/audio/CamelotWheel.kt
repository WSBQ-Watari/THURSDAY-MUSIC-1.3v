package echo.music.iad1tya.playback.audio

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow

/**
 * Camelot harmonic mixing wheel helper.
 *
 * Maps Krumhansl-Schmuckler pitch classes (`0 = C .. 11 = B`) + mode (`isMinor`) onto Camelot
 * codes (`1A..12A` minor, `1B..12B` major) so Automix and RecommendationEngine can score harmonic
 * compatibility and pick subtle, natural pitch shifts.
 */
object CamelotWheel {

  // Index = pitch class (0=C, 1=C#, ..., 11=B).
  private val MAJOR_WHEEL = intArrayOf(8, 3, 10, 5, 12, 7, 2, 9, 4, 11, 6, 1)
  private val MINOR_WHEEL = intArrayOf(5, 12, 7, 2, 9, 4, 11, 6, 1, 8, 3, 10)
  private val PITCH_NAMES =
    arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

  data class CamelotKey(val number: Int, val isMinor: Boolean) {
    val letter: Char
      get() = if (isMinor) 'A' else 'B'

    val code: String
      get() = "$number$letter"
  }

  fun toCamelot(pitchClass: Int, isMinor: Boolean): CamelotKey {
    val pc = ((pitchClass % 12) + 12) % 12
    val number = if (isMinor) MINOR_WHEEL[pc] else MAJOR_WHEEL[pc]
    return CamelotKey(number = number, isMinor = isMinor)
  }

  fun formatKey(pitchClass: Int, isMinor: Boolean): String {
    val pc = ((pitchClass % 12) + 12) % 12
    val name = PITCH_NAMES[pc] + if (isMinor) "m" else ""
    return "${toCamelot(pc, isMinor).code} ($name)"
  }

  /** Circular distance around the 12-position Camelot wheel (`0..6`). */
  fun wheelDistance(a: CamelotKey, b: CamelotKey): Int {
    val diff = abs(a.number - b.number)
    return min(diff, 12 - diff)
  }

  /**
   * Returns harmonic compatibility score in `[0f, 1f]`:
   * - `1.0f`: exact same key
   * - `0.92f`: relative major/minor (e.g. 8A ↔ 8B)
   * - `0.88f`: ±1 Camelot step same mode (classic DJ blend)
   * - `0.72f`: ±2 Camelot step (energy boost / lift)
   * - `0.45f`: diagonal ±1 + mode switch
   * - `0.15f`: clash / distant key
   */
  fun compatibilityScore(
    fromPitchClass: Int,
    fromMinor: Boolean,
    toPitchClass: Int,
    toMinor: Boolean,
  ): Float {
    val a = toCamelot(fromPitchClass, fromMinor)
    val b = toCamelot(toPitchClass, toMinor)
    val dist = wheelDistance(a, b)
    val sameMode = a.isMinor == b.isMinor
    return when {
      dist == 0 && sameMode -> 1.0f
      dist == 0 && !sameMode -> 0.92f
      dist == 1 && sameMode -> 0.88f
      dist == 2 && sameMode -> 0.72f
      dist == 1 && !sameMode -> 0.45f
      else -> 0.15f
    }
  }

  /**
   * Computes the minimal semitone shift to align incoming key to outgoing track's relative major,
   * clamped to `[-maxAbsSemitones, maxAbsSemitones]` so vocals remain natural.
   * Returns `0` if shifting wouldn't bring keys into compatibility.
   */
  fun minimalHarmonicShiftSemitones(
    fromPitchClass: Int,
    fromMinor: Boolean,
    toPitchClass: Int,
    toMinor: Boolean,
    maxAbsSemitones: Int = 2,
  ): Int {
    val fromKey = toCamelot(fromPitchClass, fromMinor)
    val toKey = toCamelot(toPitchClass, toMinor)
    // Already harmonically smooth — no pitch shifting needed.
    if (wheelDistance(fromKey, toKey) <= 1 && (fromKey.isMinor == toKey.isMinor || wheelDistance(fromKey, toKey) == 0)) {
      return 0
    }
    var bestShift = 0
    var bestScore = compatibilityScore(fromPitchClass, fromMinor, toPitchClass, toMinor)
    for (shift in -maxAbsSemitones..maxAbsSemitones) {
      if (shift == 0) continue
      val score = compatibilityScore(fromPitchClass, fromMinor, toPitchClass + shift, toMinor)
      if (score > bestScore + 0.05f || (abs(score - bestScore) <= 0.05f && abs(shift) < abs(bestShift))) {
        bestScore = score
        bestShift = shift
      }
    }
    return if (bestScore >= 0.85f) bestShift else 0
  }

  fun pitchRatioForSemitones(semitones: Int): Float = 2.0.pow(semitones / 12.0).toFloat()
}
