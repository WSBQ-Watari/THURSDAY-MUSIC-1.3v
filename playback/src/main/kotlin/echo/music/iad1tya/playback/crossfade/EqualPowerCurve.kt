package echo.music.iad1tya.playback.crossfade

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Computes constant acoustic power volume curves using equal-power sine/cosine plus DJ mix shapes
 * adapted from LastWave-native `MixCurve.kt` (GPL-3.0):
 * - EQUAL_POWER: classic smooth blend with midpoint headroom trim (no +3 dB clipping).
 * - HOLD_OUTGOING: Apple Music–style groove hold while the incoming track eases in.
 * - BASS_SWAP: keeps both decks full through the handoff while ducking swaps the low end cleanly.
 */
object EqualPowerCurve {

  const val MAX_SUM = 1.2f
  const val MAX_SUM_BASS_SWAP = 1.4f

  enum class MixShape {
    EQUAL_POWER,
    HOLD_OUTGOING,
    BASS_SWAP,
  }

  data class Gains(val outgoingGain: Float, val incomingGain: Float)

  /** Pure untrimmed equal-power curve (cos^2 + sin^2 == 1.0). */
  fun calculateGains(progress: Float): Gains {
    val safeProgress = if (progress.isFinite()) progress else 0.0f
    val clamped = safeProgress.coerceIn(0.0f, 1.0f)
    val angle = clamped * (PI.toFloat() / 2.0f)
    return Gains(outgoingGain = cos(angle), incomingGain = sin(angle))
  }

  /** Headroom-trimmed DJ mix curves adapted from LastWave-native `MixCurve.kt` (GPL-3.0). */
  fun calculateMixGains(progress: Float, shape: MixShape = MixShape.EQUAL_POWER): Gains {
    val safeProgress = if (progress.isFinite()) progress else 0.0f
    val t = safeProgress.coerceIn(0.0f, 1.0f)
    val (outgoing, incoming) =
      when (shape) {
        MixShape.EQUAL_POWER -> {
          val angle = t * (PI.toFloat() / 2.0f)
          cos(angle) to sin(angle)
        }
        MixShape.HOLD_OUTGOING -> {
          val hold = 1f - t * t * t * t
          hold to sin(t * (PI.toFloat() / 2.0f))
        }
        MixShape.BASS_SWAP -> {
          if (t < 0.5f) {
            1f to sin(t * PI.toFloat())
          } else {
            cos((t - 0.5f) * PI.toFloat()) to 1f
          }
        }
      }
    val cap = if (shape == MixShape.BASS_SWAP) MAX_SUM_BASS_SWAP else MAX_SUM
    val sum = outgoing + incoming
    val trim = if (sum > cap) cap / sum else 1f
    return Gains(outgoingGain = outgoing * trim, incomingGain = incoming * trim)
  }
}
