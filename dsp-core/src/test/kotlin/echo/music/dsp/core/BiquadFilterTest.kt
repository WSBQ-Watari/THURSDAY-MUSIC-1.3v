package echo.music.dsp.core

import echo.music.dsp.core.models.FilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiquadFilterTest {

  @Test
  fun testPeakingFilterZeroGainPreservesSample() {
    val filter =
      BiquadFilter(
        sampleRate = 44100,
        frequency = 1000.0,
        gain = 0.0,
        q = 1.41,
        filterType = FilterType.PK,
      )

    val out = filter.processSample(1.0)
    assertEquals(1.0, out, 0.001)
  }

  @Test
  fun testPeakingFilterGainBoostsSample() {
    val filter =
      BiquadFilter(
        sampleRate = 44100,
        frequency = 1000.0,
        gain = 6.0,
        q = 1.41,
        filterType = FilterType.PK,
      )

    val out = filter.processSample(1.0)
    assertTrue("Boosted sample should be greater than 1.0", out > 1.0)
    assertFalse("Output should not be NaN", out.isNaN())
    assertFalse("Output should not be infinite", out.isInfinite())
  }

  @Test
  fun testStereoProcessingAndReset() {
    val filter =
      BiquadFilter(
        sampleRate = 48000,
        frequency = 500.0,
        gain = -3.0,
        q = 1.0,
        filterType = FilterType.LSC,
      )

    val (left, right) = filter.processStereo(0.5, 0.5)
    assertEquals(left, right, 0.0001)

    filter.reset()
    val (afterResetL, _) = filter.processStereo(0.5, 0.5)
    assertEquals(left, afterResetL, 0.0001)
  }

  @Test
  fun testNyquistFrequencyProtection() {
    // Frequency near or at Nyquist
    val filter =
      BiquadFilter(
        sampleRate = 44100,
        frequency = 22050.0,
        gain = 3.0,
        q = 1.0,
        filterType = FilterType.HSC,
      )

    val out = filter.processSample(0.5)
    assertFalse("Output near Nyquist should not be NaN", out.isNaN())
  }

  @Test
  fun testLowPassAttenuatesHighFrequencies() {
    val sr = 48000
    val lowFilter = BiquadFilter(sr, frequency = 600.0, gain = 0.0, q = 0.707, filterType = FilterType.LPQ)
    val highFilter = BiquadFilter(sr, frequency = 600.0, gain = 0.0, q = 0.707, filterType = FilterType.LPQ)
    var lowEnergy = 0.0
    var highEnergy = 0.0
    for (i in 0 until 2000) {
      val lowOut = lowFilter.processSample(kotlin.math.sin(2.0 * Math.PI * 100.0 * i / sr))
      val highOut = highFilter.processSample(kotlin.math.sin(2.0 * Math.PI * 8000.0 * i / sr))
      if (i > 500) {
        lowEnergy += lowOut * lowOut
        highEnergy += highOut * highOut
      }
    }
    assertTrue("LPQ must pass 100 Hz ($lowEnergy) and attenuate 8 kHz ($highEnergy)", lowEnergy > highEnergy * 50.0)
  }

  @Test
  fun testHighPassAttenuatesLowFrequencies() {
    val sr = 48000
    val lowFilter = BiquadFilter(sr, frequency = 1200.0, gain = 0.0, q = 0.707, filterType = FilterType.HPQ)
    val highFilter = BiquadFilter(sr, frequency = 1200.0, gain = 0.0, q = 0.707, filterType = FilterType.HPQ)
    var lowEnergy = 0.0
    var highEnergy = 0.0
    for (i in 0 until 2000) {
      val lowOut = lowFilter.processSample(kotlin.math.sin(2.0 * Math.PI * 80.0 * i / sr))
      val highOut = highFilter.processSample(kotlin.math.sin(2.0 * Math.PI * 6000.0 * i / sr))
      if (i > 500) {
        lowEnergy += lowOut * lowOut
        highEnergy += highOut * highOut
      }
    }
    assertTrue("HPQ must attenuate 80 Hz ($lowEnergy) and pass 6 kHz ($highEnergy)", highEnergy > lowEnergy * 50.0)
  }
}
