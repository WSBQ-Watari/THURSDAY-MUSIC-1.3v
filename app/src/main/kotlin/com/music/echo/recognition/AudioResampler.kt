package echo.music.iad1tya.recognition

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class DecodedAudio(
  val data: ByteArray,
  val channelCount: Int,
  val sampleRate: Int,
  val pcmEncoding: Int,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (javaClass != other?.javaClass) return false
    other as DecodedAudio
    return data.contentEquals(other.data) &&
      channelCount == other.channelCount &&
      sampleRate == other.sampleRate &&
      pcmEncoding == other.pcmEncoding
  }

  override fun hashCode(): Int {
    var result = data.contentHashCode()
    result = 31 * result + channelCount
    result = 31 * result + sampleRate
    result = 31 * result + pcmEncoding
    return result
  }
}

@OptIn(UnstableApi::class)
object AudioResampler {

  suspend fun resample(decodedAudio: DecodedAudio, outputSampleRate: Int): Result<DecodedAudio> =
    withContext(Dispatchers.Default) {
      if (decodedAudio.sampleRate == outputSampleRate) {
        return@withContext Result.success(decodedAudio)
      }

      var sonicRef: AudioProcessor? = null
      try {
        val pcmToResample =
          if (
            decodedAudio.sampleRate > outputSampleRate &&
              decodedAudio.channelCount == 1 &&
              decodedAudio.pcmEncoding == android.media.AudioFormat.ENCODING_PCM_16BIT &&
              decodedAudio.data.size >= 4
          ) {
            bandlimitDownsampleInput(decodedAudio.data, decodedAudio.sampleRate, outputSampleRate)
          } else {
            decodedAudio.data
          }

        // Fast path: windowed-sinc resampling for mono PCM16 downsampling avoids aliasing noise
        // in Shazam's 250–5500 Hz peak bands (SonicAudioProcessor does not low-pass filter).
        if (
          decodedAudio.sampleRate > outputSampleRate &&
            decodedAudio.channelCount == 1 &&
            decodedAudio.pcmEncoding == android.media.AudioFormat.ENCODING_PCM_16BIT
        ) {
          return@withContext Result.success(
            DecodedAudio(
              data = pcmToResample,
              channelCount = 1,
              sampleRate = outputSampleRate,
              pcmEncoding = decodedAudio.pcmEncoding,
            ),
          )
        }

        val sonic: AudioProcessor =
          SonicAudioProcessor().apply { setOutputSampleRateHz(outputSampleRate) }
        sonicRef = sonic

        val inputFormat =
          AudioProcessor.AudioFormat(
            decodedAudio.sampleRate,
            decodedAudio.channelCount,
            decodedAudio.pcmEncoding,
          )
        val outputFormat = sonic.configure(inputFormat)
        sonic.flush()

        val inputBuf = ByteBuffer.wrap(decodedAudio.data).order(ByteOrder.nativeOrder())
        sonic.queueInput(inputBuf)
        sonic.queueEndOfStream()

        val outputChunks = mutableListOf<ByteArray>()
        var outputChunksByteSize = 0

        while (!sonic.isEnded) {
          ensureActive()
          val outputBuffer = sonic.output
          if (!outputBuffer.hasRemaining()) continue
          val chunk = ByteArray(outputBuffer.remaining())
          outputBuffer.get(chunk)
          outputChunks.add(chunk)
          outputChunksByteSize += chunk.size
        }
        sonic.reset()

        val resampledData =
          if (outputChunks.size == 1) {
            outputChunks[0]
          } else {
            ByteArray(outputChunksByteSize).also {
              var dest = 0
              for (chunk in outputChunks) {
                System.arraycopy(chunk, 0, it, dest, chunk.size)
                dest += chunk.size
              }
            }
          }

        Result.success(
          DecodedAudio(
            data = resampledData,
            channelCount = outputFormat.channelCount,
            sampleRate = outputFormat.sampleRate,
            pcmEncoding = outputFormat.encoding,
          ),
        )
      } catch (e: Exception) {
        ensureActive()
        Result.failure(e)
      } finally {
        sonicRef?.reset()
      }
    }

  /**
   * Windowed-sinc (Blackman) anti-aliased resampler for mono little-endian PCM16.
   */
  private fun bandlimitDownsampleInput(data: ByteArray, inRate: Int, outRate: Int): ByteArray {
    val inSamples = data.size / 2
    if (inSamples <= 1 || outRate <= 0 || inRate <= 0) return data
    val input = ShortArray(inSamples)
    ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(input)

    val ratio = outRate.toDouble() / inRate.toDouble()
    val cutoff = 0.45 * ratio
    val halfTaps = 16
    val outSamples = (inSamples * ratio).toInt().coerceAtLeast(1)
    val output = ShortArray(outSamples)

    for (o in 0 until outSamples) {
      val center = o / ratio
      val cIdx = center.toInt()
      var sum = 0.0
      var weightSum = 0.0
      for (k in -halfTaps..halfTaps) {
        val idx = cIdx + k
        if (idx !in 0 until inSamples) continue
        val dx = idx - center
        val x = 2.0 * cutoff * dx
        val sinc = if (kotlin.math.abs(x) < 1e-8) 1.0 else kotlin.math.sin(Math.PI * x) / (Math.PI * x)
        val u = (k + halfTaps).toDouble() / (2.0 * halfTaps)
        val window = 0.42 - 0.5 * kotlin.math.cos(2.0 * Math.PI * u) + 0.08 * kotlin.math.cos(4.0 * Math.PI * u)
        val w = sinc * window
        sum += input[idx] * w
        weightSum += w
      }
      val v = if (weightSum > 1e-9) sum / weightSum else 0.0
      output[o] = v.coerceIn(-32768.0, 32767.0).toInt().toShort()
    }

    val outBytes = ByteArray(outSamples * 2)
    ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(output)
    return outBytes
  }
}
