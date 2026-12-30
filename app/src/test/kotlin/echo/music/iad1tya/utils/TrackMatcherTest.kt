package echo.music.iad1tya.utils

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMatcherTest {
  @Test
  fun audioMatcherRejectsWrongTakeAndLanguageConflict() {
    assertNull(
      TrackMatcher.scoreAudioCandidate(
        wantedTitle = "Blinding Lights",
        wantedArtist = "The Weeknd",
        expectedDurationSec = 200,
        candidateTitle = "Blinding Lights (Slowed + Reverb)",
        candidateArtist = "The Weeknd",
        candidateDurationSec = 200,
      ),
    )
    assertNull(
      TrackMatcher.scoreAudioCandidate(
        wantedTitle = "Ayudha Pooja (Hindi)",
        wantedArtist = "Kaala Bhairava",
        expectedDurationSec = 210,
        candidateTitle = "Ayudha Pooja (Telugu)",
        candidateArtist = "Kaala Bhairava",
        candidateDurationSec = 210,
      ),
    )
    assertNull(
      TrackMatcher.scoreAudioCandidate(
        wantedTitle = "Shape of You",
        wantedArtist = "Ed Sheeran",
        expectedDurationSec = 233,
        candidateTitle = "Shape of You",
        candidateArtist = "Ed Sheeran",
        candidateDurationSec = 280,
      ),
    )
    assertNotNull(
      TrackMatcher.scoreAudioCandidate(
        wantedTitle = "Shape of You (Official Video)",
        wantedArtist = "Ed Sheeran - Topic",
        expectedDurationSec = 233,
        candidateTitle = "Shape of You",
        candidateArtist = "Ed Sheeran",
        candidateDurationSec = 235,
      ),
    )
  }

  @Test
  fun videoMatcherBlocksDifferentArtistAndAllowsWordBoundaryCredits() {
    // Copied "Official Video" title from a random uploader must never match.
    assertNull(
      TrackMatcher.scoreVideoCandidate(
        candidateTitle = "Believer (Official Music Video)",
        candidateChannel = "Random Guy",
        candidateDurationSec = 204,
        wantedTitle = "Believer",
        wantedArtist = "Imagine Dragons",
        expectedDurationSec = 204,
      ),
    )
    // Official label / artist match with exact song passes cleanly.
    assertNotNull(
      TrackMatcher.scoreVideoCandidate(
        candidateTitle = "Kesariya (Official Video) | Arijit Singh",
        candidateChannel = "Sony Music India",
        candidateDurationSec = 268,
        wantedTitle = "Kesariya",
        wantedArtist = "Arijit Singh",
        expectedDurationSec = 268,
      ),
    )
    // Word-boundary negative filter: "credits" must NOT trip "edit".
    assertNotNull(
      TrackMatcher.scoreVideoCandidate(
        candidateTitle = "Credits (Official Music Video)",
        candidateChannel = "ImagineDragonsVEVO",
        candidateDurationSec = 190,
        wantedTitle = "Credits",
        wantedArtist = "Imagine Dragons",
        expectedDurationSec = 190,
      ),
    )
  }
}
