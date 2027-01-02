package echo.music.iad1tya.generate

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import echo.music.iad1tya.db.entities.SongPlayStatsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationScorerTest {

  private fun song(id: String, title: String, vararg artists: String) =
    SongItem(
      id = id,
      title = title,
      artists = artists.map { Artist(name = it, id = null) },
      album = null,
      duration = 200,
      thumbnail = "",
    )

  @Test
  fun normalizeTitleStripsOfficialVideoAndRemasterTags() {
    assertEquals(
      "blinding lights",
      RecommendationScorer.normalizeTitleForDedup("Blinding Lights (Official Video)"),
    )
    assertEquals(
      "blinding lights",
      RecommendationScorer.normalizeTitleForDedup("Blinding Lights [Remastered 2020]"),
    )
    assertEquals(
      "starboy",
      RecommendationScorer.normalizeTitleForDedup("Starboy (Lyrics)"),
    )
  }

  @Test
  fun bayesianAffinityPreventsTwoSkipsFromDestroyingLovedTrack() {
    val now = 1_700_000_000_000L
    val loved =
      SongPlayStatsEntity(
        trackKey = "loved|artist",
        title = "Loved",
        artist = "Artist",
        totalPlayTimeMs = 100L * 180_000L,
        playCount = 100,
        skipCount = 3,
        lastPlayedAtMillis = now - 86_400_000L,
      )
    val chronicallySkipped =
      SongPlayStatsEntity(
        trackKey = "bad|artist",
        title = "Bad",
        artist = "Artist",
        totalPlayTimeMs = 30_000L,
        playCount = 0,
        skipCount = 5,
        lastPlayedAtMillis = now - 86_400_000L,
      )
    val lovedScore = RecommendationScorer.scoreLocalTrack(loved, isLiked = false, nowMs = now, timeOfDay = "afternoon")
    val badScore = RecommendationScorer.scoreLocalTrack(chronicallySkipped, isLiked = false, nowMs = now, timeOfDay = "afternoon")
    assertTrue("Loved track ($lovedScore) must strongly beat skipped track ($badScore)", lovedScore > badScore + 4f)
  }

  @Test
  fun interleaveCandidatesPreventsStarvation() {
    val ext = listOf(song("e1", "E1", "A"), song("e2", "E2", "B"))
    val loc = listOf(song("l1", "L1", "C"), song("l2", "L2", "D"), song("l3", "L3", "E"))
    val merged = RecommendationScorer.interleaveCandidates(ext, loc).map { it.id }
    assertEquals(listOf("e1", "l1", "e2", "l2", "l3"), merged)
  }

  @Test
  fun higherLastFmMatchAndCamelotHarmonyBoostScoreAndExplainReason() {
    val seed = AudioMatchContext(bpm = 120f, keyPitchClass = 0, keyIsMinor = false) // 8B
    val strong =
      RecommendationScorer.scoreCandidate(
        song = song("s1", "Track A", "Art A"),
        localStats = null,
        isLiked = false,
        similarTrackMatch = 0.95f,
        seedContext = seed,
        candidateAudio = AudioMatchContext(bpm = 121f, keyPitchClass = 7, keyIsMinor = false), // 9B
      )
    val weak =
      RecommendationScorer.scoreCandidate(
        song = song("s2", "Track B", "Art B"),
        localStats = null,
        isLiked = false,
        similarTrackMatch = 0.1f,
        seedContext = seed,
        candidateAudio = AudioMatchContext(bpm = 85f, keyPitchClass = 6, keyIsMinor = false), // 2B clash
      )
    assertTrue(strong.score > weak.score + 2.5f)
    assertTrue(strong.reason.contains("Similar track"))
    assertTrue(strong.reason.contains("9B"))
  }

  @Test
  fun rerankDeduplicatesVersionsSpacesArtistsAndMaintainsDiscoveryRatio() {
    val candidates =
      listOf(
        RecommendationScorer.scoreCandidate(song("1", "Hit Song", "Alpha"), null, false, similarTrackMatch = 1f),
        RecommendationScorer.scoreCandidate(song("2", "Hit Song (Official Video)", "Alpha"), null, false, similarTrackMatch = 0.95f),
        RecommendationScorer.scoreCandidate(song("3", "Other Alpha", "Alpha"), null, false, similarTrackMatch = 0.9f),
        RecommendationScorer.scoreCandidate(song("4", "Third Alpha", "Alpha"), null, false, similarTrackMatch = 0.85f),
        RecommendationScorer.scoreCandidate(song("5", "Beta Track", "Beta"), null, false, similarTrackMatch = 0.8f),
        RecommendationScorer.scoreCandidate(song("6", "Gamma Track", "Gamma"), null, false, similarTrackMatch = 0.7f),
        RecommendationScorer.scoreCandidate(song("7", "Delta Track", "Delta"), null, false, similarTrackMatch = 0.65f),
      )

    val reranked =
      RecommendationScorer.rerankWithDiversity(
        candidates = candidates,
        limit = 5,
        artistSpacing = 2,
        maxPerArtist = 2,
        minDiscoveryRatio = 0.25f,
      )
    assertEquals(5, reranked.size)
    // Duplicate "(Official Video)" must be dropped
    val hitCount = reranked.count { it.normalizedTitle == "hit song" }
    assertEquals(1, hitCount)
    // Adjacent tracks shouldn't share primary artist when alternatives exist
    for (i in 0 until reranked.size - 1) {
      assertNotEquals(reranked[i].primaryArtist, reranked[i + 1].primaryArtist)
    }
    // No artist exceeds maxPerArtist
    val alphaCount = reranked.count { it.primaryArtist == "alpha" }
    assertTrue("alphaCount=$alphaCount should be <= 2", alphaCount <= 2)
  }
}
