package echo.music.iad1tya.generate

import com.music.innertube.models.SongItem
import echo.music.iad1tya.db.entities.SongPlayStatsEntity
import echo.music.iad1tya.playback.audio.CamelotWheel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/** Transparent explanation attached to every ranked recommendation ("Why this track?"). */
data class RecommendationReason(
  val songId: String,
  val summary: String,
  val isDiscovery: Boolean,
)

/** Harmonic / tempo context from the active or top seed track. */
data class AudioMatchContext(
  val bpm: Float? = null,
  val keyPitchClass: Int? = null,
  val keyIsMinor: Boolean? = null,
)

/** Calibrated candidate input to [RecommendationScorer]. */
data class ScoredCandidate(
  val song: SongItem,
  val score: Float,
  val isDiscovery: Boolean,
  val normalizedTitle: String,
  val artists: List<String>,
  val primaryArtist: String,
  val reason: String,
)

/**
 * Pure, deterministic recommendation scoring and MMR-inspired diversity reranker.
 *
 * Replaces ad-hoc cliffs, hardcoded discovery constants, and regex title false positives with:
 * - Exponential recency decay (half-life ~21 days)
 * - Bayesian-smoothed completion affinity `(plays + α) / (plays + skips + α + β)`
 * - Continuous Last.fm `match` weighting & normalized genre overlap (no double-counting)
 * - Optional Camelot harmonic + BPM tempo continuity
 * - Artist-spacing, max-per-artist, normalized-title dedup, and exploration ratio control
 */
object RecommendationScorer {

  private const val RECENCY_HALF_LIFE_DAYS = 21.0
  private const val PRIOR_ALPHA = 1.5
  private const val PRIOR_BETA = 1.0
  private const val PLAY_TIME_WEIGHT = 1.8f
  private const val LIKED_BOOST = 3.2f
  private const val RECENCY_WEIGHT = 1.8f
  private const val SIMILAR_TRACK_MAX_WEIGHT = 3.6f
  private const val SIMILAR_ARTIST_MAX_WEIGHT = 2.0f
  private const val GENRE_OVERLAP_MAX_WEIGHT = 2.4f
  private const val HARMONIC_MAX_WEIGHT = 1.2f
  private const val BPM_MAX_WEIGHT = 0.9f
  private const val DISCOVERY_PRIOR_BASE = 2.6f

  private val NOISE_SUFFIX_REGEX =
    Regex(
      """\s*[\(\[](?:official\s*(?:music\s*)?(?:video|audio|visualizer|lyric\s*video)|lyrics?|hd|4k|remaster(?:ed)?(?:\s*\d{4})?|audio|mv|music\s*video)[\)\]]""",
      RegexOption.IGNORE_CASE,
    )

  fun normalizeTitleForDedup(title: String): String =
    title
      .replace(NOISE_SUFFIX_REGEX, "")
      .replace(Regex("""\s+"""), " ")
      .trim()
      .lowercase()

  /**
   * Scores a locally observed track using smooth exponential decay and Bayesian completion ratio
   * so one or two skips never permanently erase an old favorite.
   */
  fun scoreLocalTrack(
    stats: SongPlayStatsEntity,
    isLiked: Boolean,
    nowMs: Long = System.currentTimeMillis(),
    timeOfDay: String = currentTimeOfDay(),
  ): Float {
    val playMinutes = stats.totalPlayTimeMs.coerceAtLeast(0L) / 60_000.0
    val playAffinity = ln(1.0 + playMinutes).toFloat() * PLAY_TIME_WEIGHT

    val plays = stats.playCount.coerceAtLeast(0).toDouble()
    val skips = stats.skipCount.coerceAtLeast(0).toDouble()
    val completionRate = ((plays + PRIOR_ALPHA) / (plays + skips + PRIOR_ALPHA + PRIOR_BETA)).toFloat()

    val ageDays = ((nowMs - stats.lastPlayedAtMillis).coerceAtLeast(0L) / 86_400_000.0)
    val recencyDecay = exp(-ln(2.0) * ageDays / RECENCY_HALF_LIFE_DAYS).toFloat()

    var score = playAffinity * (0.45f + 0.55f * completionRate)
    score += recencyDecay * RECENCY_WEIGHT
    if (isLiked) score += LIKED_BOOST

    val timeMultiplier =
      when (timeOfDay) {
        "morning" -> 0.95f + 0.18f * recencyDecay
        "night" -> if (isLiked) 1.15f else 1.0f
        "evening" -> 1.05f
        else -> 1.0f
      }
    return (score * timeMultiplier).coerceAtLeast(0f)
  }

  /**
   * Computes final score + human-readable reason for a played or discovery candidate.
   */
  fun scoreCandidate(
    song: SongItem,
    localStats: SongPlayStatsEntity?,
    isLiked: Boolean,
    similarTrackMatch: Float = 0f,
    similarArtistMatch: Float = 0f,
    genreOverlapScore: Float = 0f,
    isFromYouTubeRelated: Boolean = false,
    seedContext: AudioMatchContext? = null,
    candidateAudio: AudioMatchContext? = null,
    nowMs: Long = System.currentTimeMillis(),
    timeOfDay: String = currentTimeOfDay(),
  ): ScoredCandidate {
    val isDiscovery = localStats == null || localStats.playCount == 0
    val rawArtist = song.artists.joinToString(", ") { it.name }.trim()
    val artists = splitArtistNames(rawArtist).ifEmpty { listOf(rawArtist.lowercase()) }
    val reasons = mutableListOf<String>()

    var score =
      if (localStats != null) {
        scoreLocalTrack(localStats, isLiked, nowMs, timeOfDay)
      } else {
        DISCOVERY_PRIOR_BASE
      }

    if (isLiked) reasons.add("Liked")
    if (similarTrackMatch > 0f) {
      val m = similarTrackMatch.coerceIn(0f, 1f)
      score += SIMILAR_TRACK_MAX_WEIGHT * (0.4f + 0.6f * m)
      reasons.add("Similar track")
    }
    if (similarArtistMatch > 0f) {
      val m = similarArtistMatch.coerceIn(0f, 1f)
      score += SIMILAR_ARTIST_MAX_WEIGHT * (0.35f + 0.65f * m)
      reasons.add("Similar artist")
    }
    if (genreOverlapScore > 0f) {
      val g = genreOverlapScore.coerceIn(0f, 1f)
      score += GENRE_OVERLAP_MAX_WEIGHT * g
      reasons.add("Matches your genres")
    }
    if (isFromYouTubeRelated && similarTrackMatch <= 0f) {
      score += 0.85f
      if (reasons.isEmpty()) reasons.add("Related to your recent listening")
    }

    // Gentle tempo & Camelot harmonic compatibility bonus when both tracks have beat metadata.
    if (seedContext != null && candidateAudio != null) {
      if (
        seedContext.keyPitchClass != null &&
          seedContext.keyIsMinor != null &&
          candidateAudio.keyPitchClass != null &&
          candidateAudio.keyIsMinor != null
      ) {
        val compat =
          CamelotWheel.compatibilityScore(
            seedContext.keyPitchClass,
            seedContext.keyIsMinor,
            candidateAudio.keyPitchClass,
            candidateAudio.keyIsMinor,
          )
        score += compat * HARMONIC_MAX_WEIGHT
        if (compat >= 0.88f) {
          reasons.add(
            "Harmonic ${CamelotWheel.toCamelot(candidateAudio.keyPitchClass, candidateAudio.keyIsMinor).code}",
          )
        }
      }
      if (seedContext.bpm != null && candidateAudio.bpm != null && seedContext.bpm > 0f && candidateAudio.bpm > 0f) {
        var ratio = candidateAudio.bpm / seedContext.bpm
        while (ratio > 1.5f) ratio /= 2f
        while (ratio < 0.667f) ratio *= 2f
        val delta = abs(1f - ratio)
        val bpmScore = (1f - (delta / 0.12f)).coerceIn(0f, 1f)
        score += bpmScore * BPM_MAX_WEIGHT
        if (bpmScore >= 0.7f) {
          reasons.add("${candidateAudio.bpm.toInt()} BPM flow")
        }
      }
    }

    if (reasons.isEmpty()) {
      reasons.add(if (isDiscovery) "Fresh pick" else "From your rotation")
    }

    return ScoredCandidate(
      song = song,
      score = score.coerceAtLeast(0f),
      isDiscovery = isDiscovery,
      normalizedTitle = normalizeTitleForDedup(song.title),
      artists = artists,
      primaryArtist = artists.firstOrNull().orEmpty(),
      reason = reasons.take(2).joinToString(" · "),
    )
  }

  /**
   * Interleaves two lists evenly so external Last.fm candidates never starve local YouTube related
   * candidates (or vice versa) before candidate capping.
   */
  fun interleaveCandidates(first: List<SongItem>, second: List<SongItem>): List<SongItem> {
    if (first.isEmpty()) return second
    if (second.isEmpty()) return first
    val out = ArrayList<SongItem>(first.size + second.size)
    val maxLen = maxOf(first.size, second.size)
    for (i in 0 until maxLen) {
      if (i < first.size) out.add(first[i])
      if (i < second.size) out.add(second[i])
    }
    return out
  }

  /**
   * Greedy MMR-style reranker enforcing:
   * - Normalized-title dedup (no duplicate Official Video / Lyric Video / Remaster clones)
   * - Hard cap per primary artist ([maxPerArtist])
   * - Minimum artist spacing window ([artistSpacing]) across primary and featured artists
   * - Optional minimum discovery ratio ([minDiscoveryRatio]) so mixes stay fresh
   */
  fun rerankWithDiversity(
    candidates: List<ScoredCandidate>,
    limit: Int,
    artistSpacing: Int = 2,
    maxPerArtist: Int = 2,
    minDiscoveryRatio: Float = 0.25f,
  ): List<ScoredCandidate> {
    if (candidates.isEmpty() || limit <= 0) return emptyList()

    val pool = candidates.sortedByDescending { it.score }.toMutableList()
    val chosen = mutableListOf<ScoredCandidate>()
    val seenTitles = mutableSetOf<String>()
    val artistCounts = mutableMapOf<String, Int>()
    val targetDiscovery = (limit * minDiscoveryRatio).toInt()
    var chosenDiscovery = 0

    while (chosen.size < limit && pool.isNotEmpty()) {
      val recentArtists =
        chosen.takeLast(artistSpacing).flatMap { it.artists }.toSet()
      val remainingSlots = limit - chosen.size
      val needDiscovery = chosenDiscovery < targetDiscovery && remainingSlots <= (targetDiscovery - chosenDiscovery + 1)

      var bestIdx = -1
      var bestAdjusted = Float.NEGATIVE_INFINITY

      for (i in pool.indices) {
        val c = pool[i]
        val dedupKey = "${c.normalizedTitle}|${c.primaryArtist}"
        if (dedupKey in seenTitles) continue
        if ((artistCounts[c.primaryArtist] ?: 0) >= maxPerArtist) continue

        val collidesRecent = c.artists.any { it in recentArtists }
        var adjusted = c.score
        if (collidesRecent) adjusted -= 2.5f
        if (needDiscovery && c.isDiscovery) adjusted += 2.2f
        if (!c.isDiscovery) adjusted -= (artistCounts[c.primaryArtist] ?: 0) * 0.4f

        if (adjusted > bestAdjusted) {
          bestAdjusted = adjusted
          bestIdx = i
        }
      }

      if (bestIdx == -1) {
        // Relax artist cap/spacing only if we still need tracks to fill the mix.
        val fallbackIdx = pool.indexOfFirst { "${it.normalizedTitle}|${it.primaryArtist}" !in seenTitles }
        if (fallbackIdx == -1) break
        bestIdx = fallbackIdx
      }

      val pick = pool.removeAt(bestIdx)
      seenTitles.add("${pick.normalizedTitle}|${pick.primaryArtist}")
      artistCounts[pick.primaryArtist] = (artistCounts[pick.primaryArtist] ?: 0) + 1
      if (pick.isDiscovery) chosenDiscovery++
      chosen.add(pick)
    }

    return chosen
  }
}
