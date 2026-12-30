package echo.music.iad1tya.betterlyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class TTMLParserOffsetTest {
  @Test
  fun appliesGlobalAudioLyricOffsetToLinesAndWords() {
    val ttml =
      """
      <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
        <head><metadata><audio lyricOffset="1.5"/></metadata></head>
        <body><div>
          <p begin="10.0" end="12.0"><span begin="10.0" end="11.0">Hello</span> <span begin="11.0" end="12.0">world</span></p>
        </div></body>
      </tt>
      """.trimIndent()
    val lines = TTMLParser.parseTTML(ttml)
    assertEquals(1, lines.size)
    assertEquals(11.5, lines[0].startTime, 0.001)
    assertEquals(11.5, lines[0].words[0].startTime, 0.001)
    assertEquals(13.5, lines[0].words[1].endTime, 0.001)
  }
}
