package echo.music.iad1tya.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CamelotWheelTest {

  @Test
  fun mapsClassicKeysAccurately() {
    // C major = 8B, A minor = 8A (relative minor)
    assertEquals("8B", CamelotWheel.toCamelot(0, isMinor = false).code)
    assertEquals("8A", CamelotWheel.toCamelot(9, isMinor = true).code)
    // G major = 9B, F major = 7B
    assertEquals("9B", CamelotWheel.toCamelot(7, isMinor = false).code)
    assertEquals("7B", CamelotWheel.toCamelot(5, isMinor = false).code)
  }

  @Test
  fun scoresHarmonicCompatibilityProperly() {
    // Exact same key (8B <-> 8B)
    assertEquals(1.0f, CamelotWheel.compatibilityScore(0, false, 0, false), 0.001f)
    // Relative major/minor (8B <-> 8A)
    assertEquals(0.92f, CamelotWheel.compatibilityScore(0, false, 9, true), 0.001f)
    // Adjacent wheel step (8B <-> 9B)
    assertEquals(0.88f, CamelotWheel.compatibilityScore(0, false, 7, false), 0.001f)
    // Distant clash (C major 8B <-> F# major 2B)
    assertEquals(0.15f, CamelotWheel.compatibilityScore(0, false, 6, false), 0.001f)
  }

  @Test
  fun minimalHarmonicShiftStaysNaturalAndWithinCap() {
    // Already compatible (8B -> 9B): no shift needed
    assertEquals(0, CamelotWheel.minimalHarmonicShiftSemitones(0, false, 7, false))
    // Db major (1) -> C major (0): -1 semitone aligns cleanly
    assertEquals(-1, CamelotWheel.minimalHarmonicShiftSemitones(0, false, 1, false, maxAbsSemitones = 2))
    // F# major (6, 2B) -> C major (0, 8B): ±1 semitone lands on F (7B) or G (9B) — seamless blend!
    val tritoneShift = CamelotWheel.minimalHarmonicShiftSemitones(0, false, 6, false, maxAbsSemitones = 2)
    assertEquals(1, kotlin.math.abs(tritoneShift))
    assertTrue(CamelotWheel.compatibilityScore(0, false, 6 + tritoneShift, false) >= 0.88f)
    // With maxAbsSemitones = 0, no shift is permitted.
    assertEquals(0, CamelotWheel.minimalHarmonicShiftSemitones(0, false, 6, false, maxAbsSemitones = 0))
    assertTrue(CamelotWheel.pitchRatioForSemitones(1) > 1.05f)
    assertTrue(CamelotWheel.pitchRatioForSemitones(-1) < 0.95f)
  }
}
