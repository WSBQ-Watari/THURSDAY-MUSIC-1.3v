package echo.music.iad1tya.playback.audio

import kotlin.math.log10
import kotlin.math.pow

/**
 * Pure ReplayGain / LUFS loudness-normalization gain arithmetic ported from LastWave-native
 * (GPL-3.0). Aims for -14 LUFS while applying peak-guard clamping so loud masters are balanced
 * without clipping quiet ones.
 */
object LoudnessNormalizer {
  const val TARGET_LUFS = -14.0f
  const val REPLAYGAIN_REFERENCE_LUFS = -18.0f
  const val MAX_GAIN_CLAMP_DB = 15.0f
  const val MAX_PREAMP_DB = 12.0f

  fun parseDbString(value: String?): Float? {
    if (value.isNullOrBlank()) return null
    var text = value.trim().lowercase()
    if (text.endsWith("db")) text = text.removeSuffix("db").trim()
    val parsed = text.toFloatOrNull() ?: return null
    if (!parsed.isFinite() || parsed !in -51f..51f) return null
    return parsed
  }

  /** Computes safe linear gain multiplier from a YouTube `loudnessDb` value or ReplayGain tag. */
  fun linearGainForLoudnessDb(
    loudnessDb: Double?,
    preampDb: Float = 0f,
    peak: Float? = null,
    isReplayGain2: Boolean = false,
  ): Float {
    if (loudnessDb == null || !loudnessDb.isFinite()) return 1f
    val refOffset = if (isReplayGain2) TARGET_LUFS - REPLAYGAIN_REFERENCE_LUFS else 0f
    val safePreamp = preampDb.coerceIn(-MAX_PREAMP_DB, MAX_PREAMP_DB)
    var correctionDb = (-loudnessDb.toFloat() + refOffset + safePreamp)
      .coerceIn(-MAX_GAIN_CLAMP_DB, MAX_GAIN_CLAMP_DB)
    if (peak != null && peak.isFinite() && peak > 0f) {
      val maxSafeDb = -20f * log10(peak)
      if (correctionDb > maxSafeDb) correctionDb = maxSafeDb
    }
    return 10.0.pow(correctionDb / 20.0).toFloat().coerceIn(0.05f, 4.0f)
  }
}
