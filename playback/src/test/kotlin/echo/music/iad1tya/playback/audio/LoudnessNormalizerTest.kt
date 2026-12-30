package echo.music.iad1tya.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoudnessNormalizerTest {
  @Test
  fun parsesValidDbStringsAndRejectsInvalid() {
    assertEquals(-7.5f, LoudnessNormalizer.parseDbString("-7.5 dB")!!, 0.001f)
    assertEquals(2.0f, LoudnessNormalizer.parseDbString("2.0")!!, 0.001f)
    assertNull(LoudnessNormalizer.parseDbString("NaN"))
    assertNull(LoudnessNormalizer.parseDbString("99 dB"))
  }

  @Test
  fun appliesReplayGainOffsetAndPeakGuard() {
    // At loudnessDb = 0.0 with ReplayGain 2.0 (+4 dB to reach -14 LUFS from -18 LUFS).
    val gain = LoudnessNormalizer.linearGainForLoudnessDb(0.0, isReplayGain2 = true)
    assertTrue(gain > 1.5f && gain < 1.65f)
    // Peak = 1.0 prevents positive boost above 0 dBFS.
    val guarded = LoudnessNormalizer.linearGainForLoudnessDb(-6.0, peak = 1.0f)
    assertEquals(1.0f, guarded, 0.001f)
  }
}
