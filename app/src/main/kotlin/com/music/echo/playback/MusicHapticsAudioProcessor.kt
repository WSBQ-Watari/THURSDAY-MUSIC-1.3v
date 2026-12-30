package echo.music.iad1tya.playback

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import echo.music.iad1tya.constants.HapticIntensity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Lightweight pass-through AudioProcessor that drives real-time music haptics directly from the
 * playing PCM energy envelope (zero extra permissions beyond VIBRATE, no Microphone/Visualizer).
 * Automatically skips when disabled, when screen is off, or on low-RAM Android Go devices.
 */
@UnstableApi
class MusicHapticsAudioProcessor(context: Context) : AudioProcessor {
  @Volatile var enabled: Boolean = false
  @Volatile var intensity: HapticIntensity = HapticIntensity.PRONOUNCED

  private val appContext = context.applicationContext
  private val powerManager by lazy {
    appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
  }
  private val isLowRam by lazy {
    (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
  }
  private val vibrator: Vibrator? by lazy {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
  }

  private var channelCount = 0
  private var encoding = C.ENCODING_INVALID
  private var isActive = false
  private var inputEnded = false
  private var outputBuffer: ByteBuffer = EMPTY_BUFFER

  private var avgEnergy = 0.0
  private var lowPassPrev = 0.0
  private var lastPulseMs = 0L

  override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    channelCount = inputAudioFormat.channelCount
    encoding = inputAudioFormat.encoding
    isActive =
      encoding == C.ENCODING_PCM_16BIT ||
        encoding == C.ENCODING_PCM_24BIT ||
        encoding == C.ENCODING_PCM_32BIT ||
        encoding == C.ENCODING_PCM_FLOAT
    return inputAudioFormat
  }

  override fun isActive(): Boolean = isActive

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    if (enabled && !isLowRam && powerManager?.isInteractive == true && vibrator?.hasVibrator() == true) {
      analyzeAndPulse(inputBuffer)
    }

    if (outputBuffer.capacity() < remaining) {
      outputBuffer = ByteBuffer.allocateDirect(remaining).order(ByteOrder.nativeOrder())
    } else {
      outputBuffer.clear()
    }
    outputBuffer.put(inputBuffer)
    outputBuffer.flip()
  }

  private fun analyzeAndPulse(buf: ByteBuffer) {
    val dup = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    var sumSq = 0.0
    var count = 0
    val stepBytes =
      when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        else -> 4
      }
    val stride = (channelCount.coerceAtLeast(1) * 4) * stepBytes
    val startPos = dup.position()
    val limit = dup.limit()
    var pos = startPos
    while (pos + stepBytes <= limit) {
      val sample =
        when (encoding) {
          C.ENCODING_PCM_16BIT -> dup.getShort(pos).toDouble() / 32768.0
          C.ENCODING_PCM_24BIT -> {
            val b0 = dup.get(pos).toInt() and 0xFF
            val b1 = dup.get(pos + 1).toInt() and 0xFF
            val b2 = dup.get(pos + 2).toInt()
            (b0 or (b1 shl 8) or (b2 shl 16)).toDouble() / 8388608.0
          }
          C.ENCODING_PCM_32BIT -> dup.getInt(pos).toDouble() / 2147483648.0
          C.ENCODING_PCM_FLOAT -> dup.getFloat(pos).toDouble().let { if (it.isFinite()) it else 0.0 }
          else -> 0.0
        }
      // Simple 1-pole low-pass emphasizes kick/bass transients rather than hi-hat hiss.
      val low = lowPassPrev * 0.78 + sample * 0.22
      lowPassPrev = low
      sumSq += low * low
      count++
      pos += stride
    }
    if (count == 0) return

    val rms = sqrt(sumSq / count)
    val now = SystemClock.elapsedRealtime()
    val threshold = maxOf(avgEnergy * 1.48, 0.075)
    avgEnergy = avgEnergy * 0.90 + rms * 0.10

    if (rms > threshold && now - lastPulseMs >= MIN_PULSE_GAP_MS) {
      lastPulseMs = now
      val strength = ((rms / maxOf(threshold, 0.08)) - 0.6).coerceIn(0.35, 1.0)
      val amp = (165.0 * strength * intensity.scaleFactor).toInt().coerceIn(30, 255)
      val durMs = (14L + (10L * strength).toLong()).coerceIn(12L, 28L)
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          vibrator?.vibrate(VibrationEffect.createOneShot(durMs, amp))
        }
      }
    }
  }

  override fun getOutput(): ByteBuffer {
    val out = outputBuffer
    outputBuffer = EMPTY_BUFFER
    return out
  }

  override fun isEnded(): Boolean = inputEnded && !outputBuffer.hasRemaining()

  override fun queueEndOfStream() {
    inputEnded = true
  }

  @Deprecated("Deprecated in Java")
  override fun flush() {
    outputBuffer = EMPTY_BUFFER
    inputEnded = false
  }

  override fun reset() {
    @Suppress("DEPRECATION") flush()
    channelCount = 0
    encoding = C.ENCODING_INVALID
    isActive = false
    avgEnergy = 0.0
    lowPassPrev = 0.0
  }

  companion object {
    private val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private const val MIN_PULSE_GAP_MS = 185L
  }
}
