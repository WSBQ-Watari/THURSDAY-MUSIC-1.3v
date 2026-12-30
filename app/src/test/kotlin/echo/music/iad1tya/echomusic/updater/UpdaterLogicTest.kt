package echo.music.iad1tya.echomusic.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterLogicTest {
  @Test
  fun isNewerVersionComparesSemverAndPrefixes() {
    assertTrue(isNewerVersion("v1.4", "1.3"))
    assertTrue(isNewerVersion("v1.3.1", "1.3"))
    assertTrue(isNewerVersion("v2.0.0", "1.9.9"))
    assertFalse(isNewerVersion("v1.3", "1.3"))
    assertFalse(isNewerVersion("v1.2.9", "1.3"))
    assertTrue(isNewerVersion("v1.4", "1.4-beta"))
    assertFalse(isNewerVersion("v1.4-beta", "1.4"))
  }
}
