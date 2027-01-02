package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/**
 * Pure-Kotlin DJ transition AudioProcessor inserted per ExoPlayer instance.
 *
 * Provides:
 * 1. Zipper-free resonant Topology-Preserving Transform (TPT) State-Variable Filter (HPF/LPF)
 *    for clean DJ filter sweeps across 20 Hz..20 kHz.
 * 2. Smooth 3-band DJ isolator (Low < 220 Hz, Mid 220..3200 Hz, High > 3200 Hz) enabling true
 *    bass-kill swaps rather than a fixed -10 dB shelf.
 * 3. BPM-synced stereo ping-pong feedback echo tail with warm damping filter and soft-clip safety.
 * 4. Optional zero-permission live RMS/bass/mid/high/beat-pulse energy tap via [AudioEnergyMonitor].
 *
 * When neutral and no energy UI consumer is attached, processing copies PCM straight through.
 */
@UnstableApi
class DjTransitionAudioProcessor : AudioProcessor {

  enum class SweepMode {
    OFF,
    HPF,
    LPF,
  }

  private var sampleRate = 0
  private var channelCount = 0
  private var encoding = C.ENCODING_INVALID
  private var isActive = false

  private var inputBuffer: ByteBuffer = EMPTY_BUFFER
  private var outputBuffer: ByteBuffer = EMPTY_BUFFER
  private var inputEnded = false

  // Lock-free targets driven from the crossfade / automix loop.
  @Volatile var emitEnergy: Boolean = false
  @Volatile private var targetLowGain = 1f
  @Volatile private var targetMidGain = 1f
  @Volatile private var targetHighGain = 1f
  @Volatile private var targetSweepMode = SweepMode.OFF
  @Volatile private var targetSweepCutoffHz = 20f
  @Volatile private var targetSweepResonance = 0.85f
  @Volatile private var targetEchoWet = 0f
  @Volatile private var targetEchoFeedback = 0.52f
  @Volatile private var targetEchoDelayMs = 375f

  // Smoothed audio-thread state.
  private var curLowGain = 1f
  private var curMidGain = 1f
  private var curHighGain = 1f
  private var curSweepCutoffHz = 20f
  private var curEchoWet = 0f
  private var curEchoFeedback = 0.52f

  // 3-band splitter state (one-pole crossovers at ~220 Hz and ~3200 Hz).
  private var lpLowAlpha = 0.03f
  private var lpMidAlpha = 0.35f
  private var lowL = 0f
  private var lowR = 0f
  private var midL = 0f
  private var midR = 0f

  // TPT SVF state (per channel).
  private var ic1eqL = 0f
  private var ic2eqL = 0f
  private var ic1eqR = 0f
  private var ic2eqR = 0f

  // Stereo ping-pong echo delay line (max 1.5s at sample rate).
  private var delayL = FloatArray(0)
  private var delayR = FloatArray(0)
  private var delayWriteIdx = 0
  private var echoDampL = 0f
  private var echoDampR = 0f
  private var echoTailRemainingSamples = 0

  // Energy tap state (only active when emitEnergy && AudioEnergyMonitor.hasConsumers).
  private var energyAccumFrames = 0
  private var sumSqRms = 0.0
  private var sumSqBass = 0.0
  private var sumSqMid = 0.0
  private var sumSqHigh = 0.0
  private var smoothRms = 0f
  private var smoothBass = 0f
  private var smoothMid = 0f
  private var smoothHigh = 0f
  private var bassEnvelopeAvg = 0.01f
  private var beatPulse = 0f

  companion object {
    private val EMPTY_BUFFER: ByteBuffer =
      ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private const val MAX_DELAY_SECONDS = 1.5
    private const val LOW_CROSSOVER_HZ = 220.0
    private const val HIGH_CROSSOVER_HZ = 3200.0
    private const val PARAM_SMOOTH_MS = 18.0
    private const val ECHO_DAMP_ALPHA = 0.42f
    private const val ENERGY_WINDOW_MS = 32.0
    private const val NEUTRAL_EPS = 0.002f
  }

  /** Set 3-band DJ isolator gains (0 = kill, 1 = unity, up to 1.5 = gentle boost). */
  fun setIsolatorGains(low: Float, mid: Float, high: Float) {
    targetLowGain = low.coerceIn(0f, 1.5f)
    targetMidGain = mid.coerceIn(0f, 1.5f)
    targetHighGain = high.coerceIn(0f, 1.5f)
  }

  /** Configure resonant TPT SVF filter sweep ([SweepMode.OFF], [SweepMode.HPF], [SweepMode.LPF]). */
  fun setFilterSweep(mode: SweepMode, cutoffHz: Float, resonance: Float = 0.9f) {
    targetSweepMode = mode
    targetSweepCutoffHz = cutoffHz.coerceIn(20f, 20_000f)
    targetSweepResonance = resonance.coerceIn(0.55f, 3.0f)
  }

  /** Configure stereo ping-pong feedback echo tail synced to track tempo. */
  fun setEcho(wet: Float, delayMs: Float, feedback: Float = 0.52f) {
    targetEchoWet = wet.coerceIn(0f, 0.95f)
    targetEchoDelayMs = delayMs.coerceIn(40f, 1450f)
    targetEchoFeedback = feedback.coerceIn(0f, 0.72f)
    if (targetEchoWet > NEUTRAL_EPS && sampleRate > 0) {
      echoTailRemainingSamples = (sampleRate * 1.4).toInt()
    }
  }

  /** Immediately schedule a smooth return to neutral pass-through. */
  fun resetEffects() {
    targetLowGain = 1f
    targetMidGain = 1f
    targetHighGain = 1f
    targetSweepMode = SweepMode.OFF
    targetSweepCutoffHz = 20f
    targetEchoWet = 0f
    targetEchoFeedback = 0.52f
  }

  private fun isProcessingNeeded(): Boolean {
    val isoActive =
      abs(targetLowGain - 1f) > NEUTRAL_EPS ||
        abs(targetMidGain - 1f) > NEUTRAL_EPS ||
        abs(targetHighGain - 1f) > NEUTRAL_EPS ||
        abs(curLowGain - 1f) > NEUTRAL_EPS ||
        abs(curMidGain - 1f) > NEUTRAL_EPS ||
        abs(curHighGain - 1f) > NEUTRAL_EPS
    val sweepActive = targetSweepMode != SweepMode.OFF
    val echoActive =
      targetEchoWet > NEUTRAL_EPS || curEchoWet > NEUTRAL_EPS || echoTailRemainingSamples > 0
    return isoActive || sweepActive || echoActive
  }

  override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    sampleRate = inputAudioFormat.sampleRate
    channelCount = inputAudioFormat.channelCount
    encoding = inputAudioFormat.encoding

    if (encoding != C.ENCODING_PCM_16BIT || channelCount !in 1..2) {
      throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
    }

    lpLowAlpha = (1.0 - exp(-2.0 * PI * LOW_CROSSOVER_HZ / sampleRate)).toFloat()
    lpMidAlpha = (1.0 - exp(-2.0 * PI * HIGH_CROSSOVER_HZ / sampleRate)).toFloat()

    val maxDelaySamples = (sampleRate * MAX_DELAY_SECONDS).toInt().coerceAtLeast(1024)
    if (delayL.size != maxDelaySamples) {
      delayL = FloatArray(maxDelaySamples)
      delayR = FloatArray(maxDelaySamples)
    }
    resetState()
    isActive = true
    return inputAudioFormat
  }

  override fun isActive(): Boolean = isActive

  override fun queueInput(inputBuf: ByteBuffer) {
    val remaining = inputBuf.remaining()
    if (remaining == 0) return

    if (outputBuffer.capacity() < remaining) {
      outputBuffer = ByteBuffer.allocateDirect(remaining).order(ByteOrder.nativeOrder())
    } else {
      outputBuffer.clear()
    }

    val wantEnergy = emitEnergy && AudioEnergyMonitor.hasConsumers
    val doFx = isProcessingNeeded()

    if (!doFx && !wantEnergy) {
      outputBuffer.put(inputBuf)
      outputBuffer.flip()
      return
    }

    val inOrder = inputBuf.order(ByteOrder.LITTLE_ENDIAN)
    val outOrder = outputBuffer.order(ByteOrder.nativeOrder())
    val frameCount = remaining / (2 * channelCount)

    val smoothAlpha = (1.0 - exp(-1.0 / (sampleRate * (PARAM_SMOOTH_MS / 1000.0)))).toFloat()
    val tLow = targetLowGain
    val tMid = targetMidGain
    val tHigh = targetHighGain
    val tSweepMode = targetSweepMode
    val tSweepCutoff =
      targetSweepCutoffHz.coerceIn(20f, (sampleRate * 0.45f).coerceAtLeast(200f))
    val tRes = targetSweepResonance
    val tEchoWet = targetEchoWet
    val tEchoFb = targetEchoFeedback
    val delaySamples =
      ((targetEchoDelayMs / 1000f) * sampleRate)
        .toInt()
        .coerceIn(1, (delayL.size - 2).coerceAtLeast(1))
    val energyWindowFrames = ((ENERGY_WINDOW_MS / 1000.0) * sampleRate).toInt().coerceAtLeast(256)

    val nyquistCap = (sampleRate * 0.45f).coerceAtLeast(200f)
    val dSize = delayL.size

    for (frame in 0 until frameCount) {
      var l = inOrder.short / 32768f
      var r = if (channelCount == 2) inOrder.short / 32768f else l

      // Always keep crossover followers warm for smooth energy tap & click-free isolator entry.
      lowL += lpLowAlpha * (l - lowL)
      val restL = l - lowL
      midL += lpMidAlpha * (restL - midL)
      val highL = restL - midL

      lowR += lpLowAlpha * (r - lowR)
      val restR = r - lowR
      midR += lpMidAlpha * (restR - midR)
      val highR = restR - midR

      if (doFx) {
        curLowGain += smoothAlpha * (tLow - curLowGain)
        curMidGain += smoothAlpha * (tMid - curMidGain)
        curHighGain += smoothAlpha * (tHigh - curHighGain)
        curSweepCutoffHz += smoothAlpha * (tSweepCutoff - curSweepCutoffHz)
        curEchoWet += smoothAlpha * (tEchoWet - curEchoWet)
        curEchoFeedback += smoothAlpha * (tEchoFb - curEchoFeedback)

        // 1. 3-band DJ Isolator
        l = lowL * curLowGain + midL * curMidGain + highL * curHighGain
        r = lowR * curLowGain + midR * curMidGain + highR * curHighGain

        // 2. Resonant TPT State-Variable Filter (completely zipper-free sweeps)
        if (tSweepMode != SweepMode.OFF) {
          val fc = curSweepCutoffHz.coerceIn(20f, nyquistCap)
          val g = tan(PI.toFloat() * fc / sampleRate)
          val k = 1f / tRes
          val a1 = 1f / (1f + g * (g + k))
          val a2 = g * a1
          val a3 = g * a2

          val v3L = l - ic2eqL
          val v1L = a1 * ic1eqL + a2 * v3L
          val v2L = ic2eqL + a2 * ic1eqL + a3 * v3L
          ic1eqL = 2f * v1L - ic1eqL
          ic2eqL = 2f * v2L - ic2eqL

          val v3R = r - ic2eqR
          val v1R = a1 * ic1eqR + a2 * v3R
          val v2R = ic2eqR + a2 * ic1eqR + a3 * v3R
          ic1eqR = 2f * v1R - ic1eqR
          ic2eqR = 2f * v2R - ic2eqR

          if (tSweepMode == SweepMode.LPF) {
            l = v2L
            r = v2R
          } else {
            l = l - k * v1L - v2L
            r = r - k * v1R - v2R
          }
        }

        // 3. BPM-synced stereo ping-pong feedback echo with warm high-cut damping
        if (dSize > 4 && (curEchoWet > NEUTRAL_EPS || echoTailRemainingSamples > 0)) {
          var readIdx = delayWriteIdx - delaySamples
          if (readIdx < 0) readIdx += dSize
          val tapL = delayL[readIdx]
          val tapR = delayR[readIdx]

          echoDampL += ECHO_DAMP_ALPHA * (tapL - echoDampL)
          echoDampR += ECHO_DAMP_ALPHA * (tapR - echoDampR)

          // Ping-pong cross-feedback with soft saturation safety.
          delayL[delayWriteIdx] = tanh((l + echoDampR * curEchoFeedback).toDouble()).toFloat()
          delayR[delayWriteIdx] = tanh((r + echoDampL * curEchoFeedback).toDouble()).toFloat()
          delayWriteIdx++
          if (delayWriteIdx >= dSize) delayWriteIdx = 0

          val wet = curEchoWet
          l += echoDampL * wet
          r += echoDampR * wet
          if (tEchoWet <= NEUTRAL_EPS && echoTailRemainingSamples > 0) {
            echoTailRemainingSamples--
          }
        }

        // Soft limiter prevents clipping during resonant sweeps or boosted isolator bands.
        l = if (abs(l) > 0.92f) tanh(l.toDouble()).toFloat() else l
        r = if (abs(r) > 0.92f) tanh(r.toDouble()).toFloat() else r
      }

      if (wantEnergy) {
        val mono = 0.5f * (l + r)
        val monoBass = 0.5f * (lowL + lowR)
        val monoMid = 0.5f * (midL + midR)
        val monoHigh = 0.5f * (highL + highR)
        sumSqRms += mono * mono
        sumSqBass += monoBass * monoBass
        sumSqMid += monoMid * monoMid
        sumSqHigh += monoHigh * monoHigh
        energyAccumFrames++

        if (energyAccumFrames >= energyWindowFrames) {
          val n = energyAccumFrames.toDouble()
          val rmsInst = (sqrt(sumSqRms / n) * 2.2).toFloat().coerceIn(0f, 1f)
          val bassInst = (sqrt(sumSqBass / n) * 2.8).toFloat().coerceIn(0f, 1f)
          val midInst = (sqrt(sumSqMid / n) * 3.0).toFloat().coerceIn(0f, 1f)
          val highInst = (sqrt(sumSqHigh / n) * 4.5).toFloat().coerceIn(0f, 1f)

          smoothRms += if (rmsInst > smoothRms) 0.55f * (rmsInst - smoothRms) else 0.16f * (rmsInst - smoothRms)
          smoothBass += if (bassInst > smoothBass) 0.65f * (bassInst - smoothBass) else 0.18f * (bassInst - smoothBass)
          smoothMid += if (midInst > smoothMid) 0.50f * (midInst - smoothMid) else 0.16f * (midInst - smoothMid)
          smoothHigh += if (highInst > smoothHigh) 0.50f * (highInst - smoothHigh) else 0.18f * (highInst - smoothHigh)

          // Simple adaptive onset detector on bass energy for beat-reactive cover pulsing.
          bassEnvelopeAvg = bassEnvelopeAvg * 0.92f + bassInst * 0.08f
          val transient = (bassInst - bassEnvelopeAvg * 1.28f).coerceAtLeast(0f)
          beatPulse = if (transient > 0.04f) min(1f, beatPulse + transient * 4.2f) else beatPulse * 0.76f

          AudioEnergyMonitor.publish(
            rms = smoothRms,
            bass = smoothBass,
            mid = smoothMid,
            high = smoothHigh,
            beatPulse = beatPulse,
          )

          energyAccumFrames = 0
          sumSqRms = 0.0
          sumSqBass = 0.0
          sumSqMid = 0.0
          sumSqHigh = 0.0
        }
      }

      val sL = (l * 32767f).toInt().coerceIn(-32768, 32767).toShort()
      outOrder.putShort(sL)
      if (channelCount == 2) {
        val sR = (r * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        outOrder.putShort(sR)
      }
    }

    outputBuffer.flip()
  }

  override fun queueEndOfStream() {
    inputEnded = true
  }

  override fun getOutput(): ByteBuffer {
    val out = outputBuffer
    outputBuffer = EMPTY_BUFFER
    return out
  }

  override fun isEnded(): Boolean = inputEnded && outputBuffer === EMPTY_BUFFER

  override fun flush() {
    outputBuffer = EMPTY_BUFFER
    inputEnded = false
    resetState()
  }

  override fun reset() {
    flush()
    inputBuffer = EMPTY_BUFFER
    sampleRate = 0
    channelCount = 0
    encoding = C.ENCODING_INVALID
    isActive = false
    resetEffects()
    curLowGain = 1f
    curMidGain = 1f
    curHighGain = 1f
    curSweepCutoffHz = 20f
    curEchoWet = 0f
  }

  private fun resetState() {
    lowL = 0f
    lowR = 0f
    midL = 0f
    midR = 0f
    ic1eqL = 0f
    ic2eqL = 0f
    ic1eqR = 0f
    ic2eqR = 0f
    echoDampL = 0f
    echoDampR = 0f
    delayWriteIdx = 0
    echoTailRemainingSamples = 0
    if (delayL.isNotEmpty()) {
      delayL.fill(0f)
      delayR.fill(0f)
    }
    energyAccumFrames = 0
    sumSqRms = 0.0
    sumSqBass = 0.0
    sumSqMid = 0.0
    sumSqHigh = 0.0
    smoothRms = 0f
    smoothBass = 0f
    smoothMid = 0f
    smoothHigh = 0f
    beatPulse = 0f
  }
}
