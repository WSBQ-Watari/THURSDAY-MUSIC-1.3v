package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import echo.music.dsp.core.BiquadFilter
import echo.music.dsp.core.NativeDspBridge
import echo.music.dsp.core.models.FilterType
import echo.music.dsp.core.models.ParametricEQ
import echo.music.dsp.core.models.ParametricEQBand
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import timber.log.Timber

@UnstableApi
@SuppressWarnings("Deprecated")
class CustomEqualizerAudioProcessor : AudioProcessor {

  private var sampleRate = 0
  private var channelCount = 0
  private var encoding = C.ENCODING_INVALID
  private var isActive = false
  private var equalizerEnabled = false

  private var inputBuffer: ByteBuffer = EMPTY_BUFFER
  private var outputBuffer: ByteBuffer = EMPTY_BUFFER
  private var inputEnded = false

  private var filters: List<BiquadFilter> = emptyList()
  private var preampGain: Double = 1.0
  private var pendingProfile: ParametricEQ? = null
  private var nativeHandle: Long = 0L
  private var ditherState: Int = 0x12345678

  private fun tpdfDither(): Double {
    ditherState = ditherState * 1664525 + 1013904223
    val r1 = (ditherState ushr 8).toDouble() / 16777216.0
    ditherState = ditherState * 1664525 + 1013904223
    val r2 = (ditherState ushr 8).toDouble() / 16777216.0
    return r1 - r2
  }

  companion object {
    private const val TAG = "CustomEqualizerAudioProcessor"
    private val EMPTY_BUFFER: ByteBuffer =
      ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
  }

  @Synchronized
  fun applyProfile(parametricEQ: ParametricEQ) {
    if (sampleRate == 0) {
      Timber.tag(TAG)
        .d(
          "Audio processor not configured yet. Storing profile as pending with ${parametricEQ.bands.size} bands",
        )
      pendingProfile = parametricEQ
      return
    }

    preampGain = 10.0.pow(parametricEQ.preamp / 20.0)
    createFilters(parametricEQ.bands, parametricEQ.preamp)
    equalizerEnabled = true
    filters.forEach { it.reset() }

    Timber.tag(TAG)
      .d("Applied EQ profile with ${filters.size} bands and ${parametricEQ.preamp} dB preamp")
  }

  @Synchronized
  fun disable() {
    equalizerEnabled = false
    filters = emptyList()
    preampGain = 1.0
    pendingProfile = null
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeEqReset(nativeHandle)
    }
    Timber.tag(TAG).d("Equalizer disabled")
  }

  fun isEnabled(): Boolean = equalizerEnabled

  private fun createFilters(bands: List<ParametricEQBand>, preampDb: Double = 0.0) {
    if (sampleRate == 0) {
      Timber.tag(TAG).w("Cannot create filters: sample rate not set")
      return
    }

    val activeBands = bands.filter { it.enabled && it.frequency < sampleRate / 2.0 }
    filters =
      activeBands.map { band ->
        BiquadFilter(
          sampleRate = sampleRate,
          frequency = band.frequency,
          gain = band.gain,
          q = band.q,
          filterType = band.filterType,
        )
      }

    if (NativeDspBridge.nativeLoaded) {
      if (nativeHandle == 0L) {
        nativeHandle = NativeDspBridge.nativeEqCreate()
      }
      if (nativeHandle != 0L) {
        val freqs = DoubleArray(activeBands.size) { activeBands[it].frequency }
        val gains = DoubleArray(activeBands.size) { activeBands[it].gain }
        val qs = DoubleArray(activeBands.size) { activeBands[it].q }
        val types =
          IntArray(activeBands.size) {
            when (activeBands[it].filterType) {
              FilterType.LSC -> 1
              FilterType.HSC -> 2
              else -> 0
            }
          }
        NativeDspBridge.nativeEqConfigure(
          nativeHandle,
          sampleRate,
          preampDb,
          freqs,
          gains,
          qs,
          types,
        )
      }
    }

    Timber.tag(TAG)
      .d("Created ${filters.size} biquad filters from ${bands.size} bands (PK/LSC/HSC)")
  }

  override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    sampleRate = inputAudioFormat.sampleRate
    channelCount = inputAudioFormat.channelCount
    encoding = inputAudioFormat.encoding

    Timber.tag(TAG)
      .d("Configured: sampleRate=$sampleRate, channels=$channelCount, encoding=$encoding")

    pendingProfile?.let { profile ->
      preampGain = 10.0.pow(profile.preamp / 20.0)
      createFilters(profile.bands, profile.preamp)
      equalizerEnabled = true
      pendingProfile = null
      Timber.tag(TAG)
        .d("Applied pending profile with ${filters.size} bands and ${profile.preamp} dB preamp")
    }

    val supported =
      encoding == C.ENCODING_PCM_16BIT ||
        encoding == C.ENCODING_PCM_24BIT ||
        encoding == C.ENCODING_PCM_32BIT ||
        encoding == C.ENCODING_PCM_FLOAT
    if (!supported || channelCount !in 1..2) {
      throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
    }

    isActive = true
    return inputAudioFormat
  }

  override fun isActive(): Boolean = isActive

  override fun queueInput(inputBuffer: ByteBuffer) {
    if (!equalizerEnabled || (filters.isEmpty() && preampGain == 1.0)) {
      val remaining = inputBuffer.remaining()
      if (remaining == 0) return

      if (outputBuffer.capacity() < remaining) {
        outputBuffer = ByteBuffer.allocateDirect(remaining).order(ByteOrder.nativeOrder())
      } else {
        outputBuffer.clear()
      }
      outputBuffer.put(inputBuffer)
      outputBuffer.flip()
      return
    }

    val inputSize = inputBuffer.remaining()
    if (inputSize == 0) {
      return
    }

    if (outputBuffer === EMPTY_BUFFER || outputBuffer === inputBuffer) {
      outputBuffer = ByteBuffer.allocateDirect(inputSize).order(ByteOrder.nativeOrder())
    } else if (outputBuffer.capacity() < inputSize) {
      outputBuffer = ByteBuffer.allocateDirect(inputSize).order(ByteOrder.nativeOrder())
    } else {
      outputBuffer.clear()
    }

    // Ensure little-endian reads/writes for multi-byte integer/float PCM.
    inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
    outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

    when (encoding) {
      // Uses double-precision biquads + TPDF dither on 16-bit (avoids quantization hiss
      // and adds full Hi-Res 24-bit, 32-bit, and Float32 support).
      C.ENCODING_PCM_16BIT -> processAudioBuffer16Bit(inputBuffer, outputBuffer)
      C.ENCODING_PCM_24BIT -> processAudioBuffer24Bit(inputBuffer, outputBuffer)
      C.ENCODING_PCM_32BIT -> processAudioBuffer32Bit(inputBuffer, outputBuffer)
      C.ENCODING_PCM_FLOAT -> processAudioBufferFloat(inputBuffer, outputBuffer)
      else -> outputBuffer.put(inputBuffer)
    }

    outputBuffer.flip()
  }

  private fun processAudioBuffer16Bit(input: ByteBuffer, output: ByteBuffer) {
    val frameCount = (input.remaining() / 2) / channelCount

    repeat(frameCount) {
      when (channelCount) {
        1 -> {
          var processed = input.getShort().toDouble() / 32768.0
          for (filter in filters) processed = filter.processSample(processed)
          processed *= preampGain
          val dithered = processed * 32768.0 + tpdfDither()
          val out = if (dithered.isFinite()) Math.rint(dithered).coerceIn(-32768.0, 32767.0).toInt().toShort() else 0
          output.putShort(out)
        }
        2 -> {
          var left = input.getShort().toDouble() / 32768.0
          var right = input.getShort().toDouble() / 32768.0
          for (filter in filters) {
            val pair = filter.processStereo(left, right)
            left = pair.first
            right = pair.second
          }
          left *= preampGain
          right *= preampGain
          val lD = left * 32768.0 + tpdfDither()
          val rD = right * 32768.0 + tpdfDither()
          output.putShort(if (lD.isFinite()) Math.rint(lD).coerceIn(-32768.0, 32767.0).toInt().toShort() else 0)
          output.putShort(if (rD.isFinite()) Math.rint(rD).coerceIn(-32768.0, 32767.0).toInt().toShort() else 0)
        }
        else -> repeat(channelCount) { output.putShort(input.getShort()) }
      }
    }
  }

  private fun readInt24(buf: ByteBuffer): Int {
    val b0 = buf.get().toInt() and 0xFF
    val b1 = buf.get().toInt() and 0xFF
    val b2 = buf.get().toInt() // sign-extended MSB
    return b0 or (b1 shl 8) or (b2 shl 16)
  }

  private fun writeInt24(buf: ByteBuffer, value: Int) {
    val clamped = value.coerceIn(-8388608, 8388607)
    buf.put((clamped and 0xFF).toByte())
    buf.put(((clamped ushr 8) and 0xFF).toByte())
    buf.put(((clamped ushr 16) and 0xFF).toByte())
  }

  private fun processAudioBuffer24Bit(input: ByteBuffer, output: ByteBuffer) {
    val frameCount = (input.remaining() / 3) / channelCount
    repeat(frameCount) {
      if (channelCount == 1) {
        var s = readInt24(input).toDouble() / 8388608.0
        for (filter in filters) s = filter.processSample(s)
        val scaled = s * preampGain * 8388608.0
        writeInt24(output, if (scaled.isFinite()) Math.rint(scaled).coerceIn(-8388608.0, 8388607.0).toInt() else 0)
      } else {
        var left = readInt24(input).toDouble() / 8388608.0
        var right = readInt24(input).toDouble() / 8388608.0
        for (filter in filters) {
          val pair = filter.processStereo(left, right)
          left = pair.first
          right = pair.second
        }
        val ls = left * preampGain * 8388608.0
        val rs = right * preampGain * 8388608.0
        writeInt24(output, if (ls.isFinite()) Math.rint(ls).coerceIn(-8388608.0, 8388607.0).toInt() else 0)
        writeInt24(output, if (rs.isFinite()) Math.rint(rs).coerceIn(-8388608.0, 8388607.0).toInt() else 0)
      }
    }
  }

  private fun processAudioBuffer32Bit(input: ByteBuffer, output: ByteBuffer) {
    val frameCount = (input.remaining() / 4) / channelCount
    repeat(frameCount) {
      if (channelCount == 1) {
        var s = input.getInt().toDouble() / 2147483648.0
        for (filter in filters) s = filter.processSample(s)
        val scaled = s * preampGain * 2147483648.0
        output.putInt(if (scaled.isFinite()) Math.rint(scaled).coerceIn(-2147483648.0, 2147483647.0).toInt() else 0)
      } else {
        var left = input.getInt().toDouble() / 2147483648.0
        var right = input.getInt().toDouble() / 2147483648.0
        for (filter in filters) {
          val pair = filter.processStereo(left, right)
          left = pair.first
          right = pair.second
        }
        val ls = left * preampGain * 2147483648.0
        val rs = right * preampGain * 2147483648.0
        output.putInt(if (ls.isFinite()) Math.rint(ls).coerceIn(-2147483648.0, 2147483647.0).toInt() else 0)
        output.putInt(if (rs.isFinite()) Math.rint(rs).coerceIn(-2147483648.0, 2147483647.0).toInt() else 0)
      }
    }
  }

  private fun processAudioBufferFloat(input: ByteBuffer, output: ByteBuffer) {
    val frameCount = (input.remaining() / 4) / channelCount
    repeat(frameCount) {
      if (channelCount == 1) {
        var s = input.getFloat().toDouble()
        for (filter in filters) s = filter.processSample(s)
        val out = (s * preampGain)
        output.putFloat(if (out.isFinite()) out.coerceIn(-1.0, 1.0).toFloat() else 0f)
      } else {
        var left = input.getFloat().toDouble()
        var right = input.getFloat().toDouble()
        for (filter in filters) {
          val pair = filter.processStereo(left, right)
          left = pair.first
          right = pair.second
        }
        val lo = left * preampGain
        val ro = right * preampGain
        output.putFloat(if (lo.isFinite()) lo.coerceIn(-1.0, 1.0).toFloat() else 0f)
        output.putFloat(if (ro.isFinite()) ro.coerceIn(-1.0, 1.0).toFloat() else 0f)
      }
    }
  }

  override fun getOutput(): ByteBuffer {
    val buffer = outputBuffer
    outputBuffer = EMPTY_BUFFER
    return buffer
  }

  override fun isEnded(): Boolean {
    return inputEnded && outputBuffer.remaining() == 0
  }

  @Deprecated("Deprecated in Java")
  override fun flush() {
    outputBuffer = EMPTY_BUFFER
    inputEnded = false
    filters.forEach { it.reset() }
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeEqReset(nativeHandle)
    }
  }

  override fun reset() {
    @Suppress("DEPRECATION") flush()
    inputBuffer = EMPTY_BUFFER
    sampleRate = 0
    channelCount = 0
    encoding = C.ENCODING_INVALID
    isActive = false
    filters.forEach { it.reset() }
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeEqDestroy(nativeHandle)
      nativeHandle = 0L
    }
  }

  override fun queueEndOfStream() {
    inputEnded = true
  }
}
