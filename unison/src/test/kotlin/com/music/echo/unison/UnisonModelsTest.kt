package com.music.echo.unison

import com.music.echo.unison.models.UnisonResponse
import com.music.echo.unison.models.UnisonSearchResponse
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnisonModelsTest {

  private val json = Json {
    isLenient = true
    ignoreUnknownKeys = true
    coerceInputValues = true
  }

  @Test
  fun decodeUnisonResponse_ignoresUnknownFieldsAndAppliesDefaults() {
    val payload =
      """
      {
        "success": true,
        "extraField": "ignored",
        "data": {
          "id": 42,
          "videoId": "abc123",
          "song": "Test Song",
          "artist": "Test Artist",
          "lyrics": "[00:01.00] Hello world",
          "format": "lrc",
          "syncType": "line"
        }
      }
      """
        .trimIndent()

    val decoded = json.decodeFromString<UnisonResponse>(payload)
    assertTrue(decoded.success)
    val entry = decoded.data!!
    assertEquals(42L, entry.id)
    assertEquals("abc123", entry.videoId)
    assertEquals("low", entry.confidence)
    assertEquals(0, entry.voteCount)
    assertNull(entry.language)
  }

  @Test
  fun decodeUnisonSearchResponse_handlesFailureAndNullData() {
    val payload = """{"success": false, "data": null}"""
    val decoded = json.decodeFromString<UnisonSearchResponse>(payload)
    assertFalse(decoded.success)
    assertNull(decoded.data)
  }

  @Test
  fun getLyrics_rejectsBlankTitleOrArtistWithoutNetworkCall() = runBlocking {
    val blankTitle = Unison.getLyrics(title = "   ", artist = "Artist")
    assertTrue(blankTitle.isFailure)
    assertTrue(blankTitle.exceptionOrNull() is IllegalArgumentException)

    val blankArtist = Unison.getLyrics(title = "Song", artist = "")
    assertTrue(blankArtist.isFailure)
    assertTrue(blankArtist.exceptionOrNull() is IllegalArgumentException)
  }
}
