package echo.music.iad1tya.echomusiccanvas

import echo.music.iad1tya.canvas.CanvasArtwork
import kotlinx.serialization.Serializable

@Serializable data class echomusicCanvasManifest(val items: List<echomusicCanvasItem> = emptyList())

@Serializable data class echomusicCanvasItem(val song: String, val artist: String, val url: String)

object echomusicCanvasProvider {
  suspend fun getBySongArtist(
    song: String,
    artist: String,
  ): CanvasArtwork? = null
}
