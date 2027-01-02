package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DjTransitionAudioProcessorTest {

  private fun generateStereoSine(
    sampleRate: Int,
    freqHz: Double,
    frames: Int,
    amplitude: Double = 0.5,
  ): ByteBuffer {
    val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until frames) {
      val s = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude * 32767.0).toInt().toShort()
      buf.putShort(s)
      buf.putShort(s)
    }
    buf.flip()
    return buf
  }

  private fun rmsOfStereo(buf: ByteBuffer): Double {
    val copy = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    var sumSq = 0.0
    var count = 0
    while (copy.remaining() >= 2) {
      val v = copy.short / 32768.0
      sumSq += v * v
      count++
    }
    return if (count == 0) 0.0 else sqrt(sumSq / count)
  }

  @After
  fun tearDown() {
    while (AudioEnergyMonitor.hasConsumers) AudioEnergyMonitor.releaseConsumer()
    AudioEnergyMonitor.reset()
  }

  @Test
  fun testNeutralBypassLeavesSignalIntact() {
    val processor = DjTransitionAudioProcessor()
    processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
    val input = generateStereoSine(48_000, 440.0, 2048)
    val inRms = rmsOfStereo(input)
    processor.queueInput(input)
    val out = processor.getOutput()
    val outRms = rmsOfStereo(out)
    assertEquals(inRms, outRms, 0.001)
  }

  @Test
  fun testBassKillAttenuatesLowFrequencySignificantlyMoreThanHigh() {
    val processor = DjTransitionAudioProcessor()
    processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
    processor.setIsolatorGains(low = 0f, mid = 1f, high = 1f)

    // Warm up smoothing (~200ms) then measure 70 Hz bass vs 6000 Hz treble.
    processor.queueInput(generateStereoSine(48_000, 70.0, 9600))
    processor.getOutput()
    val bassIn = generateStereoSine(48_000, 70.0, 4800)
    val bassInRms = rmsOfStereo(bassIn)
    processor.queueInput(bassIn)
    val bassOutRms = rmsOfStereo(processor.getOutput())

    processor.flush()
    processor.queueInput(generateStereoSine(48_000, 6000.0, 9600))
    processor.getOutput()
    val highIn = generateStereoSine(48_000, 6000.0, 4800)
    val highInRms = rmsOfStereo(highIn)
    processor.queueInput(highIn)
    val highOutRms = rmsOfStereo(processor.getOutput())

    val bassRatio = bassOutRms / bassInRms
    val highRatio = highOutRms / highInRms
    assertTrue("Bass should be strongly attenuated (ratio=$bassRatio)", bassRatio < 0.35)
    assertTrue("Highs should stay mostly intact (ratio=$highRatio)", highRatio > 0.75)
  }

  @Test
  fun testFilterSweepAndEchoRemainBounded() {
    val processor = DjTransitionAudioProcessor()
    processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
    processor.setFilterSweep(DjTransitionAudioProcessor.SweepMode.HPF, 1200f, resonance = 1.4f)
    processor.setEcho(wet = 0.6f, delayMs = 250f, feedback = 0.55f)

    repeat(10) {
      val chunk = generateStereoSine(48_000, 880.0, 2400, amplitude = 0.8)
      processor.queueInput(chunk)
      val out = processor.getOutput().order(ByteOrder.LITTLE_ENDIAN)
      while (out.remaining() >= 2) {
        val sample = abs(out.short.toInt())
        assertTrue("Sample must stay valid PCM16 bounds", sample <= 32768)
      }
    }
  }

  @Test
  fun testEnergyMonitorEmitsOnlyWhenConsumerAttached() {
    val processor = DjTransitionAudioProcessor()
    processor.emitEnergy = true
    processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))

    // Without consumer attached, monitor stays silent.
    processor.queueInput(generateStereoSine(48_000, 80.0, 4800, amplitude = 0.7))
    processor.getOutput()
    assertEquals(0f, AudioEnergyMonitor.latest.rms, 0.0001f)

    // With consumer attached, energy populates.
    AudioEnergyMonitor.acquireConsumer()
    assertTrue(AudioEnergyMonitor.hasConsumers)
    processor.queueInput(generateStereoSine(48_000, 80.0, 4800, amplitude = 0.7))
    processor.getOutput()
    assertTrue("RMS should be > 0 with consumer", AudioEnergyMonitor.latest.rms > 0.05f)
    assertTrue("Bass should be > 0 on 80Hz sine", AudioEnergyMonitor.latest.bass > 0.05f)

    AudioEnergyMonitor.releaseConsumer()
    assertFalse(AudioEnergyMonitor.hasConsumers)
  }
}
