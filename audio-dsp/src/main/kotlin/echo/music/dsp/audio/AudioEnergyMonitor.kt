package echo.music.dsp.audio

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * Lightweight audio-energy snapshot produced inside the playback AudioProcessor chain.
 *
 * Requires NO RECORD_AUDIO permission (unlike Android's Visualizer API) and incurs zero analysis
 * overhead when no UI consumer is attached.
 */
data class AudioEnergySnapshot(
  val rms: Float = 0f,
  val bass: Float = 0f,
  val mid: Float = 0f,
  val high: Float = 0f,
  val beatPulse: Float = 0f,
  val timestampMs: Long = 0L,
) {
  companion object {
    val Silent = AudioEnergySnapshot()
  }
}

object AudioEnergyMonitor {
  private val activeConsumers = AtomicInteger(0)
  private val latestRef = AtomicReference(AudioEnergySnapshot.Silent)

  val hasConsumers: Boolean
    get() = activeConsumers.get() > 0

  val latest: AudioEnergySnapshot
    get() = latestRef.get()

  fun acquireConsumer() {
    activeConsumers.incrementAndGet()
  }

  fun releaseConsumer() {
    while (true) {
      val current = activeConsumers.get()
      if (current <= 0) return
      if (activeConsumers.compareAndSet(current, current - 1)) return
    }
  }

  fun publish(
    rms: Float,
    bass: Float,
    mid: Float,
    high: Float,
    beatPulse: Float,
    timestampMs: Long = System.currentTimeMillis(),
  ) {
    val prev = latestRef.get()
    if (
      abs(prev.rms - rms) < 0.004f &&
        abs(prev.bass - bass) < 0.004f &&
        abs(prev.beatPulse - beatPulse) < 0.008f &&
        timestampMs - prev.timestampMs < 60L
    ) {
      return
    }
    latestRef.set(
      AudioEnergySnapshot(
        rms = rms.coerceIn(0f, 1f),
        bass = bass.coerceIn(0f, 1f),
        mid = mid.coerceIn(0f, 1f),
        high = high.coerceIn(0f, 1f),
        beatPulse = beatPulse.coerceIn(0f, 1f),
        timestampMs = timestampMs,
      ),
    )
  }

  fun reset() {
    latestRef.set(AudioEnergySnapshot.Silent)
  }
}
