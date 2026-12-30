package echo.music.iad1tya.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BestPartHelperTest {
  @Test
  fun detectsChorusHeadingAndFallsBackTo35Percent() {
    val lrc =
      """
      [00:10.00]Intro line one
      [00:48.00][Chorus]
      [00:50.00]Hook line here
      """
        .trimIndent()
    assertEquals(48_000L, BestPartHelper.bestPartJumpMs(180_000L, lrc))

    val noLyrics = BestPartHelper.bestPartJumpMs(200_000L, null)
    assertEquals(70_000L, noLyrics)
    assertNull(BestPartHelper.bestPartJumpMs(15_000L, null))
  }

  @Test
  fun detectsRepeatedRefrainAndExtractsShareableLines() {
    val lrc =
      """
      [00:12.00]Verse one line
      [00:36.00]We rise tonight
      [00:39.00]Under neon lights
      [01:20.00]We rise tonight
      [01:23.00]Under neon lights
      """
        .trimIndent()
    val jump = BestPartHelper.bestPartJumpMs(180_000L, lrc)
    assertNotNull(jump)
    assertEquals(36_000L, jump)

    val shareable = BestPartHelper.extractShareableLines(lrc)
    assertTrue(shareable.contains("We rise tonight"))
  }
}
