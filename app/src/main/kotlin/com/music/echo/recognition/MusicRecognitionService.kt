package echo.music.iad1tya.recognition

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.music.shazamkit.Shazam
import com.music.shazamkit.models.RecognitionStatus
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

object MusicRecognitionService {

  private val CANDIDATE_SAMPLE_RATES = intArrayOf(16000, 44100, 48000)
  private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
  private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

  private const val RECORDING_DURATION_MS = 10000L
  private const val MIN_AUDIO_DURATION_MS = 2000L

  private val _recognitionStatus = MutableStateFlow<RecognitionStatus>(RecognitionStatus.Ready)
  val recognitionStatus: StateFlow<RecognitionStatus> = _recognitionStatus.asStateFlow()

  fun hasRecordPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
  }

  @SuppressLint("MissingPermission")
  suspend fun recognize(context: Context): RecognitionStatus =
    withContext(Dispatchers.IO) {
      if (!hasRecordPermission(context)) {
        return@withContext RecognitionStatus.Error("Microphone permission not granted")
      }

      _recognitionStatus.value = RecognitionStatus.Listening

      try {

        val (audioData, recordedRate) = recordAudio()
        if (audioData.size < 4) {
          _recognitionStatus.value = RecognitionStatus.Error("Microphone captured no audio. Please check mic access.")
          return@withContext _recognitionStatus.value
        }

        _recognitionStatus.value = RecognitionStatus.Processing

        val decodedAudio =
          DecodedAudio(
            data = audioData,
            channelCount = 1,
            sampleRate = recordedRate,
            pcmEncoding = AUDIO_FORMAT,
          )

        val resampledAudio =
          AudioResampler.resample(decodedAudio, VibraSignature.REQUIRED_SAMPLE_RATE).getOrElse {
            error ->
            _recognitionStatus.value =
              RecognitionStatus.Error("Failed to resample audio: ${error.message}")
            return@withContext _recognitionStatus.value
          }

        val sampleDurationMs =
          (resampledAudio.data.size / 2) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE
        if (sampleDurationMs < MIN_AUDIO_DURATION_MS) {
          _recognitionStatus.value =
            RecognitionStatus.Error("Captured clip was too short. Please try again.")
          return@withContext _recognitionStatus.value
        }

        val signature =
          try {
            VibraSignature.fromI16(resampledAudio.data)
          } catch (e: Exception) {
            _recognitionStatus.value =
              RecognitionStatus.Error("Failed to generate fingerprint: ${e.message}")
            return@withContext _recognitionStatus.value
          }

        val result = Shazam.recognize(signature, sampleDurationMs)

        result.fold(
          onSuccess = { recognitionResult ->
            _recognitionStatus.value = RecognitionStatus.Success(recognitionResult)
          },
          onFailure = { error ->
            val message = error.message ?: "Unknown error"
            _recognitionStatus.value =
              if (message.contains("No match", ignoreCase = true)) {
                RecognitionStatus.NoMatch("No matches found. Try again with clearer audio.")
              } else {
                RecognitionStatus.Error(message)
              }
          },
        )

        _recognitionStatus.value
      } catch (e: Exception) {
        _recognitionStatus.value = RecognitionStatus.Error(e.message ?: "Recognition failed")
        _recognitionStatus.value
      }
    }

  @SuppressLint("MissingPermission")
  private suspend fun recordAudio(): Pair<ByteArray, Int> =
    withContext(Dispatchers.IO) {
      val audioSources =
        intArrayOf(MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION)
      var chosenRecord: AudioRecord? = null
      var chosenRate = 16000
      var chosenBufSize = 0

      outer@ for (rate in CANDIDATE_SAMPLE_RATES) {
        val minBuf = AudioRecord.getMinBufferSize(rate, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBuf <= 0) continue
        // ~400 ms ring buffer prevents dropouts during UI/GC pauses.
        val bufSize = maxOf(minBuf * 4, rate * 2 * 2 / 5)
        for (source in audioSources) {
          val candidate =
            runCatching { AudioRecord(source, rate, CHANNEL_CONFIG, AUDIO_FORMAT, bufSize) }
              .getOrNull()
          if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
            chosenRecord = candidate
            chosenRate = rate
            chosenBufSize = bufSize
            break@outer
          } else {
            runCatching { candidate?.release() }
          }
        }
      }

      val audioRecord =
        chosenRecord ?: throw IllegalStateException("Could not initialize device microphone")

      val outputStream = ByteArrayOutputStream()
      val buffer = ByteArray(chosenBufSize)
      val startTime = System.currentTimeMillis()

      try {
        audioRecord.startRecording()
        if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
          throw IllegalStateException("Microphone is unavailable or in use by another app")
        }

        while (System.currentTimeMillis() - startTime < RECORDING_DURATION_MS && isActive) {
          val bytesRead = audioRecord.read(buffer, 0, chosenBufSize)
          if (bytesRead > 0) {
            outputStream.write(buffer, 0, bytesRead)
          } else if (bytesRead < 0) {
            break
          }
        }
      } finally {
        runCatching {
          if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            audioRecord.stop()
          }
        }
        runCatching { audioRecord.release() }
      }

      outputStream.toByteArray() to chosenRate
    }

  fun reset() {
    _recognitionStatus.value = RecognitionStatus.Ready
  }
}
