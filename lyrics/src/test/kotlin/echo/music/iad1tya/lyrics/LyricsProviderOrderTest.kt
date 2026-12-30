package echo.music.iad1tya.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsProviderOrderTest {
  @Test
  fun orderedProviderNamesBlankUsesDefaultOrder() {
    assertEquals(
      LyricsProviderRegistry.getDefaultProviderOrder(),
      LyricsProviderRegistry.orderedProviderNames(""),
    )
  }

  @Test
  fun orderedProviderNamesPartialOrderKeepsSavedNamesThenAppendsMissing() {
    val order = LyricsProviderRegistry.orderedProviderNames("Kugou,LrcLib")
    val expected =
      listOf("Kugou", "LrcLib") +
        LyricsProviderRegistry.getDefaultProviderOrder().filter { it !in setOf("Kugou", "LrcLib") }
    assertEquals(expected, order)
  }

  @Test
  fun orderedProviderNamesDropsUnknownAndDuplicateNames() {
    val order = LyricsProviderRegistry.orderedProviderNames("LrcLib, Bogus,LrcLib")
    val expected =
      listOf("LrcLib") +
        LyricsProviderRegistry.getDefaultProviderOrder().filter { it != "LrcLib" }
    assertEquals(expected, order)
  }

  @Test
  fun chooseProviderWaitsWhileAnEarlierProviderHasNoOutcome() {
    val choice =
      LyricsProviderRegistry.chooseProvider(
        listOf("Kugou", "LrcLib"),
        mapOf("LrcLib" to ProviderOutcome.SYNCED),
      )
    assertEquals(ProviderChoice.Pending, choice)
  }

  @Test
  fun chooseProviderPrefersWordSyncOverSyncedAndUnsynced() {
    val choice =
      LyricsProviderRegistry.chooseProvider(
        listOf("Kugou", "LrcLib", "BiniLyrics"),
        mapOf(
          "Kugou" to ProviderOutcome.UNSYNCED,
          "LrcLib" to ProviderOutcome.SYNCED,
          "BiniLyrics" to ProviderOutcome.WORD_SYNC,
        ),
      )
    assertEquals(ProviderChoice.Selected("BiniLyrics"), choice)
  }

  @Test
  fun chooseProviderPrefersSyncedOverEarlierUnsyncedWhenSettled() {
    val choice =
      LyricsProviderRegistry.chooseProvider(
        listOf("Kugou", "LrcLib"),
        mapOf(
          "Kugou" to ProviderOutcome.UNSYNCED,
          "LrcLib" to ProviderOutcome.SYNCED,
        ),
      )
    assertEquals(ProviderChoice.Selected("LrcLib"), choice)
  }

  @Test
  fun chooseProviderFallsBackToUnsyncedOnlyWhenNothingSyncedExists() {
    val choice =
      LyricsProviderRegistry.chooseProvider(
        listOf("Kugou", "LrcLib"),
        mapOf(
          "Kugou" to ProviderOutcome.UNSYNCED,
          "LrcLib" to ProviderOutcome.FAILED,
        ),
      )
    assertEquals(ProviderChoice.Selected("Kugou"), choice)
  }

  @Test
  fun chooseProviderReturnsNoneWhenEveryProviderFailed() {
    val choice =
      LyricsProviderRegistry.chooseProvider(
        listOf("Kugou", "LrcLib"),
        mapOf(
          "Kugou" to ProviderOutcome.FAILED,
          "LrcLib" to ProviderOutcome.FAILED,
        ),
      )
    assertEquals(ProviderChoice.None, choice)
  }

  @Test
  fun lrcOffsetAndDurationPlausibilityWork() {
    val shifted =
      """
      [offset:500]
      [00:10.00]Line one
      [00:20.00]Line two
      [00:30.00]Line three
      """.trimIndent()
    val parsed = LyricsTimingUtils.parseLrc(shifted)
    assertEquals(9500L, parsed.first().timeMs)
    assertTrue(LyricsTimingUtils.plausibleDuration(parsed, 35))
    assertFalse(LyricsTimingUtils.plausibleDuration(parsed, 220))
  }
}
