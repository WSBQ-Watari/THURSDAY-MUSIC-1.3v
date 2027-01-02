package echo.music.iad1tya.ui.player

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared LRU palette cache eliminating redundant 100x100 bitmap decodes and Palette passes across
 * Player, MiniPlayer, AmbientGlowBackground, and LivingArtworkEffect.
 */
object ArtworkPaletteCache {
  private val cache = LruCache<String, List<Color>>(128)

  val DefaultPalette =
    listOf(
      Color(0xFF1F2430),
      Color(0xFF312A4A),
      Color(0xFF17272E),
      Color(0xFF282026),
      Color(0xFF141820),
      Color(0xFF3B2F42),
    )

  fun peek(url: String?): List<Color>? = url?.let { cache.get(it) }

  suspend fun extract(context: Context, url: String?): List<Color> {
    if (url.isNullOrBlank()) return DefaultPalette
    cache.get(url)?.let { return it }

    return withContext(Dispatchers.IO) {
      val request =
        ImageRequest.Builder(context).data(url).size(100, 100).allowHardware(false).build()
      val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
      val bitmap = result?.image?.toBitmap() ?: return@withContext DefaultPalette

      val fallback = Color.DarkGray.toArgb()
      val palette =
        Palette.from(bitmap).maximumColorCount(12).resizeBitmapArea(100 * 100).generate()

      val raw =
        listOf(
            palette.getVibrantColor(fallback),
            palette.getLightVibrantColor(fallback),
            palette.getDarkVibrantColor(fallback),
            palette.getMutedColor(fallback),
            palette.getLightMutedColor(fallback),
            palette.getDarkMutedColor(fallback),
          )
          .map { Color(it) }
          .distinct()

      val padded =
        buildList {
          addAll(raw)
          var i = 0
          while (size < 6) {
            add(raw.getOrElse(i % raw.size) { DefaultPalette[i % DefaultPalette.size] })
            i++
          }
        }
          .take(6)

      cache.put(url, padded)
      padded
    }
  }
}
