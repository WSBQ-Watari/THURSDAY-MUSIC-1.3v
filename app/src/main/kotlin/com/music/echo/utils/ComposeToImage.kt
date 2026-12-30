package echo.music.iad1tya.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.component.LyricsBackgroundStyle
import echo.music.iad1tya.ui.component.LyricsImageAspectRatio
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class SongShareTemplate {
  SPOTIFY_TILE,
  EDITORIAL_POSTER,
  GLASS,
  POLAROID,
  VINYL,
  MINIMAL_TAG,
}

enum class SongShareAspectRatio(val label: String, val width: Int, val height: Int) {
  SQUARE("1:1", 1080, 1080),
  PORTRAIT("4:5", 1080, 1350),
  STORY("9:16", 1080, 1920),
}

object ComposeToImage {

  suspend fun createLyricsImage(
    context: Context,
    coverArtUrl: String?,
    songTitle: String,
    artistName: String,
    lyrics: String,
    width: Int,
    height: Int,
    backgroundColor: Int? = null,
    backgroundStyle: LyricsBackgroundStyle = LyricsBackgroundStyle.SOLID,
    textColor: Int? = null,
    secondaryTextColor: Int? = null,
    lyricsAlignment: Layout.Alignment = Layout.Alignment.ALIGN_CENTER,
    aspectRatio: LyricsImageAspectRatio = LyricsImageAspectRatio.SQUARE,
    fontScale: Float = 1f,
    isExtraBold: Boolean = true,
    showCoverArt: Boolean = true,
    showBranding: Boolean = true,
    cornerRadiusDp: Float = 20f,
  ): Bitmap =
    withContext(Dispatchers.Default) {
      val imageWidth = aspectRatio.exportWidth
      val imageHeight = aspectRatio.exportHeight

      val bitmap = createBitmap(imageWidth, imageHeight)
      val canvas = Canvas(bitmap)

      val defaultBackgroundColor = 0xFF121212.toInt()
      val defaultTextColor = 0xFFFFFFFF.toInt()
      val defaultSecondaryTextColor = 0xB3FFFFFF.toInt()

      val bgColor = backgroundColor ?: defaultBackgroundColor
      val mainTextColor = textColor ?: defaultTextColor
      val secondaryTxtColor = secondaryTextColor ?: defaultSecondaryTextColor

      var coverArtBitmap: Bitmap? = null
      if (coverArtUrl != null) {
        try {
          val imageLoader = context.imageLoader
          val request =
            ImageRequest.Builder(context).data(coverArtUrl).size(1024).allowHardware(false).build()
          val result = imageLoader.execute(request)
          coverArtBitmap = result.image?.toBitmap()
        } catch (_: Exception) {}
      }

      val backgroundRect = RectF(0f, 0f, imageWidth.toFloat(), imageHeight.toFloat())
      val backgroundPaint = Paint().apply { isAntiAlias = true }

      when (backgroundStyle) {
        LyricsBackgroundStyle.SOLID -> {
          backgroundPaint.color = bgColor
          canvas.drawRect(backgroundRect, backgroundPaint)
        }
        LyricsBackgroundStyle.BLUR -> {

          backgroundPaint.color = 0xFF000000.toInt()
          canvas.drawRect(backgroundRect, backgroundPaint)

          if (coverArtBitmap != null) {
            try {

              val scaledBitmap =
                Bitmap.createScaledBitmap(coverArtBitmap, imageWidth / 10, imageHeight / 10, true)
              val blurredBitmap = fastBlur(scaledBitmap, 1f, 20)

              if (blurredBitmap != null) {
                val blurRect = RectF(0f, 0f, imageWidth.toFloat(), imageHeight.toFloat())
                canvas.drawBitmap(blurredBitmap, null, blurRect, null)

                val overlayPaint = Paint().apply { color = 0x4D000000.toInt() }
                canvas.drawRect(blurRect, overlayPaint)
              }
            } catch (e: Exception) {

              backgroundPaint.color = bgColor
              canvas.drawRect(backgroundRect, backgroundPaint)
            }
          } else {
            backgroundPaint.color = bgColor
            canvas.drawRect(backgroundRect, backgroundPaint)
          }
        }
        LyricsBackgroundStyle.GRADIENT -> {
          val (c1, c2) =
            if (backgroundColor != null) {
              val r = (android.graphics.Color.red(bgColor) * 0.45f).toInt().coerceIn(0, 255)
              val g = (android.graphics.Color.green(bgColor) * 0.45f).toInt().coerceIn(0, 255)
              val b = (android.graphics.Color.blue(bgColor) * 0.45f).toInt().coerceIn(0, 255)
              bgColor to android.graphics.Color.argb(android.graphics.Color.alpha(bgColor), r, g, b)
            } else if (coverArtBitmap != null) {
              val palette = Palette.from(coverArtBitmap).generate()
              palette.getVibrantColor(bgColor) to palette.getDarkVibrantColor(bgColor)
            } else {
              bgColor to bgColor
            }
          val gradient =
            LinearGradient(
              0f,
              0f,
              imageWidth.toFloat(),
              imageHeight.toFloat(),
              intArrayOf(c1, c2),
              null,
              Shader.TileMode.CLAMP,
            )
          backgroundPaint.shader = gradient
          canvas.drawRect(backgroundRect, backgroundPaint)
        }
      }

      val scale = imageWidth / 340f

      val cornerRadius = cornerRadiusDp * scale

      val borderPaint =
        Paint().apply {
          color = mainTextColor
          alpha = (255 * 0.12).toInt()
          style = Paint.Style.STROKE
          strokeWidth = 1f * scale
          isAntiAlias = true
        }
      canvas.drawRoundRect(backgroundRect, cornerRadius, cornerRadius, borderPaint)

      val padding = 28f * scale

      val coverArtSize = 64f * scale
      val headerBottomPadding = 12f * scale

      val coverCornerRadius = 6f * scale
      if (showCoverArt) {
        coverArtBitmap?.let {
          val rect = RectF(padding, padding, padding + coverArtSize, padding + coverArtSize)
          val path =
            Path().apply {
              addRoundRect(rect, coverCornerRadius, coverCornerRadius, Path.Direction.CW)
            }

          val coverBorderPaint =
            Paint().apply {
              color = mainTextColor
              alpha = (255 * 0.16).toInt()
              style = Paint.Style.STROKE
              strokeWidth = 1f * scale
              isAntiAlias = true
            }

          canvas.save()
          canvas.clipPath(path)
          canvas.drawBitmap(it, null, rect, null)
          canvas.restore()
          canvas.drawRoundRect(rect, coverCornerRadius, coverCornerRadius, coverBorderPaint)
        }
      }

      val textStartX = if (showCoverArt) padding + coverArtSize + (16f * scale) else padding
      val textMaxWidth = imageWidth - textStartX - padding

      val titlePaint =
        TextPaint().apply {
          color = mainTextColor
          textSize = 20f * scale
          typeface = Typeface.DEFAULT_BOLD
          isAntiAlias = true
        }

      val artistPaint =
        TextPaint().apply {
          color = secondaryTxtColor
          textSize = 16f * scale
          typeface = Typeface.DEFAULT
          isAntiAlias = true
        }

      val titleLayout =
        StaticLayout.Builder.obtain(
            songTitle,
            0,
            songTitle.length,
            titlePaint,
            textMaxWidth.toInt(),
          )
          .setAlignment(Layout.Alignment.ALIGN_NORMAL)
          .setMaxLines(1)
          .setEllipsize(android.text.TextUtils.TruncateAt.END)
          .build()

      val artistLayout =
        StaticLayout.Builder.obtain(
            artistName,
            0,
            artistName.length,
            artistPaint,
            textMaxWidth.toInt(),
          )
          .setAlignment(Layout.Alignment.ALIGN_NORMAL)
          .setMaxLines(1)
          .setEllipsize(android.text.TextUtils.TruncateAt.END)
          .build()

      val headerTextHeight = titleLayout.height + artistLayout.height + (2f * scale)
      val headerCenterY = padding + coverArtSize / 2f
      val titleY = headerCenterY - headerTextHeight / 2f

      canvas.save()
      canvas.translate(textStartX, titleY)
      titleLayout.draw(canvas)
      canvas.translate(0f, titleLayout.height.toFloat() + (2f * scale))
      artistLayout.draw(canvas)
      canvas.restore()

      val logoBoxSize = 22f * scale
      val logoIconSize = 16f * scale
      val footerY = imageHeight - padding - logoBoxSize

      if (showBranding) {
        val logoBgPaint =
          Paint().apply {
            color = secondaryTxtColor
            isAntiAlias = true
          }
        val logoBoxRect = RectF(padding, footerY, padding + logoBoxSize, footerY + logoBoxSize)

        canvas.drawOval(logoBoxRect, logoBgPaint)

        val rawLogo = context.getDrawable(R.mipmap.ic_launcher)?.toBitmap()
        rawLogo?.let {
          val logoPaint = Paint().apply { isAntiAlias = true }

          val logoOffset = (logoBoxSize - logoIconSize) / 2f
          val logoRect =
            RectF(
              padding + logoOffset,
              footerY + logoOffset,
              padding + logoBoxSize - logoOffset,
              footerY + logoBoxSize - logoOffset,
            )
          canvas.drawBitmap(it, null, logoRect, logoPaint)
        }

        val appName = context.getString(R.string.app_name)
        val appNamePaint =
          TextPaint().apply {
            color = secondaryTxtColor
            textSize = 14f * scale
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
          }

        val appNameX = padding + logoBoxSize + (8f * scale)

        val appNameY =
          footerY + logoBoxSize / 2f - (appNamePaint.descent() + appNamePaint.ascent()) / 2f
        canvas.drawText(appName, appNameX, appNameY, appNamePaint)
      }

      val lyricsTop = padding + coverArtSize + headerBottomPadding
      val lyricsBottom = if (showBranding) footerY - (12f * scale) else imageHeight - padding
      val lyricsHeight = lyricsBottom - lyricsTop
      val lyricsWidth = imageWidth - (padding * 2)

      val lyricsTypeface =
        if (isExtraBold && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          Typeface.create(Typeface.DEFAULT, 800, false)
        } else {
          Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

      val lyricsPaint =
        TextPaint().apply {
          color = mainTextColor
          typeface = lyricsTypeface
          isAntiAlias = true
          letterSpacing = 0.005f
        }

      var lyricsTextSize = 50f * scale * fontScale
      val minLyricsSize = 13f * scale * fontScale
      var lyricsLayout: StaticLayout

      while (lyricsTextSize > minLyricsSize) {
        lyricsPaint.textSize = lyricsTextSize
        lyricsLayout =
          StaticLayout.Builder.obtain(lyrics, 0, lyrics.length, lyricsPaint, lyricsWidth.toInt())
            .setAlignment(lyricsAlignment)
            .setLineSpacing(0f, 1.2f)
            .setIncludePad(false)
            .build()

        if (lyricsLayout.height <= lyricsHeight) {
          break
        }

        lyricsTextSize -= 1f * scale
      }

      lyricsPaint.textSize = lyricsTextSize
      lyricsLayout =
        StaticLayout.Builder.obtain(lyrics, 0, lyrics.length, lyricsPaint, lyricsWidth.toInt())
          .setAlignment(lyricsAlignment)
          .setLineSpacing(0f, 1.2f)
          .setIncludePad(false)
          .build()

      val lyricsContentHeight = lyricsLayout.height
      val lyricsY =
        if (lyricsContentHeight < lyricsHeight) {
          lyricsTop + (lyricsHeight - lyricsContentHeight) / 2f
        } else {
          lyricsTop
        }

      canvas.save()
      canvas.translate(padding, lyricsY)
      lyricsLayout.draw(canvas)
      canvas.restore()

      return@withContext bitmap
    }

  private fun fastBlur(sentBitmap: Bitmap, scale: Float, radius: Int): Bitmap? {
    val width = (sentBitmap.width * scale).roundToInt()
    val height = (sentBitmap.height * scale).roundToInt()

    if (width <= 0 || height <= 0) return null

    val bitmap = Bitmap.createScaledBitmap(sentBitmap, width, height, false)
    val w = bitmap.width
    val h = bitmap.height
    val pix = IntArray(w * h)
    bitmap.getPixels(pix, 0, w, 0, 0, w, h)
    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = radius + radius + 1
    val r = IntArray(wh)
    val g = IntArray(wh)
    val b = IntArray(wh)
    var rsum: Int
    var gsum: Int
    var bsum: Int
    var x: Int
    var y: Int
    var i: Int
    var p: Int
    var yp: Int
    var yi: Int
    var yw: Int
    val vmin = IntArray(Math.max(w, h))
    var divsum = div + 1 shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    i = 0
    while (i < 256 * divsum) {
      dv[i] = i / divsum
      i++
    }
    yw = 0
    yi = 0
    val stack = Array(div) { IntArray(3) }
    var stackpointer: Int
    var stackstart: Int
    var sir: IntArray
    var rbs: Int
    var r1 = radius + 1
    var routsum: Int
    var goutsum: Int
    var boutsum: Int
    var rinsum: Int
    var ginsum: Int
    var binsum: Int
    y = 0
    while (y < h) {
      bsum = 0
      gsum = 0
      rsum = 0
      boutsum = 0
      goutsum = 0
      routsum = 0
      binsum = 0
      ginsum = 0
      rinsum = 0
      i = -radius
      while (i <= radius) {
        p = pix[yi + Math.min(wm, Math.max(i, 0))]
        sir = stack[i + radius]
        sir[0] = p and 0xff0000 shr 16
        sir[1] = p and 0x00ff00 shr 8
        sir[2] = p and 0x0000ff
        rbs = r1 - Math.abs(i)
        rsum += sir[0] * rbs
        gsum += sir[1] * rbs
        bsum += sir[2] * rbs
        if (i > 0) {
          rinsum += sir[0]
          ginsum += sir[1]
          binsum += sir[2]
        } else {
          routsum += sir[0]
          goutsum += sir[1]
          boutsum += sir[2]
        }
        i++
      }
      stackpointer = radius
      x = 0
      while (x < w) {
        r[yi] = dv[rsum]
        g[yi] = dv[gsum]
        b[yi] = dv[bsum]
        rsum -= routsum
        gsum -= goutsum
        bsum -= boutsum
        stackstart = stackpointer - radius + div
        sir = stack[stackstart % div]
        routsum -= sir[0]
        goutsum -= sir[1]
        boutsum -= sir[2]
        if (y == 0) {
          vmin[x] = Math.min(x + radius + 1, wm)
        }
        p = pix[yw + vmin[x]]
        sir[0] = p and 0xff0000 shr 16
        sir[1] = p and 0x00ff00 shr 8
        sir[2] = p and 0x0000ff
        rinsum += sir[0]
        ginsum += sir[1]
        binsum += sir[2]
        rsum += rinsum
        gsum += ginsum
        bsum += binsum
        stackpointer = (stackpointer + 1) % div
        sir = stack[stackpointer % div]
        routsum += sir[0]
        goutsum += sir[1]
        boutsum += sir[2]
        rinsum -= sir[0]
        ginsum -= sir[1]
        binsum -= sir[2]
        yi++
        x++
      }
      yw += w
      y++
    }
    x = 0
    while (x < w) {
      bsum = 0
      gsum = 0
      rsum = 0
      boutsum = 0
      goutsum = 0
      routsum = 0
      binsum = 0
      ginsum = 0
      rinsum = 0
      yp = -radius * w
      i = -radius
      while (i <= radius) {
        yi = Math.max(0, yp) + x
        sir = stack[i + radius]
        sir[0] = r[yi]
        sir[1] = g[yi]
        sir[2] = b[yi]
        rbs = r1 - Math.abs(i)
        rsum += sir[0] * rbs
        gsum += sir[1] * rbs
        bsum += sir[2] * rbs
        if (i > 0) {
          rinsum += sir[0]
          ginsum += sir[1]
          binsum += sir[2]
        } else {
          routsum += sir[0]
          goutsum += sir[1]
          boutsum += sir[2]
        }
        if (i < hm) {
          yp += w
        }
        i++
      }
      yi = x
      stackpointer = radius
      y = 0
      while (y < h) {
        pix[yi] = -0x1000000 or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
        rsum -= routsum
        gsum -= goutsum
        bsum -= boutsum
        stackstart = stackpointer - radius + div
        sir = stack[stackstart % div]
        routsum -= sir[0]
        goutsum -= sir[1]
        boutsum -= sir[2]
        if (x == 0) {
          vmin[y] = Math.min(y + r1, hm) * w
        }
        p = x + vmin[y]
        sir[0] = r[p]
        sir[1] = g[p]
        sir[2] = b[p]
        rinsum += sir[0]
        ginsum += sir[1]
        binsum += sir[2]
        rsum += rinsum
        gsum += ginsum
        bsum += binsum
        stackpointer = (stackpointer + 1) % div
        sir = stack[stackpointer % div]
        routsum += sir[0]
        goutsum += sir[1]
        boutsum += sir[2]
        rinsum -= sir[0]
        ginsum -= sir[1]
        binsum -= sir[2]
        yi += w
        y++
      }
      x++
    }
    bitmap.setPixels(pix, 0, w, 0, 0, w, h)
    return bitmap
  }

  fun saveBitmapAsFile(context: Context, bitmap: Bitmap, fileName: String): Uri {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val contentValues =
        ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, "$fileName.png")
          put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
          put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Thursday Music")
        }
      val uri =
        context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
          ?: throw IllegalStateException("Failed to create new MediaStore record")

      context.contentResolver.openOutputStream(uri)?.use { outputStream ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
      }
      uri
    } else {
      val cachePath = File(context.cacheDir, "images")
      cachePath.mkdirs()
      val imageFile = File(cachePath, "$fileName.png")
      FileOutputStream(imageFile).use { outputStream ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
      }
      FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", imageFile)
    }
  }

  fun cacheBitmapUri(context: Context, bitmap: Bitmap, fileName: String): Uri {
    val cachePath = File(context.cacheDir, "images").apply { mkdirs() }
    val imageFile = File(cachePath, "$fileName.png")
    FileOutputStream(imageFile).use { outputStream ->
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
    }
    return FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", imageFile)
  }

  /** Caches a JPEG share image so Snapchat accepts it directly into the Snap camera composer. */
  fun cacheBitmapJpegUri(context: Context, bitmap: Bitmap, fileName: String): Uri {
    val cachePath = File(context.cacheDir, "images").apply { mkdirs() }
    val imageFile = File(cachePath, "$fileName.jpg")
    FileOutputStream(imageFile).use { outputStream ->
      bitmap.compress(Bitmap.CompressFormat.JPEG, 94, outputStream)
    }
    return FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", imageFile)
  }

  suspend fun createSongShareCardImage(
    context: Context,
    coverArtUrl: String?,
    songTitle: String,
    artistName: String,
    albumName: String?,
    durationSec: Int,
    template: SongShareTemplate,
    backgroundStyle: LyricsBackgroundStyle,
    aspectRatio: SongShareAspectRatio,
    primaryColor: Int,
    secondaryColor: Int,
    textColor: Int,
    secondaryTextColor: Int,
    showCoverArt: Boolean = true,
    showProgressBar: Boolean = true,
    showBranding: Boolean = true,
    customNote: String = "",
    lyricSnippet: String = "",
    cornerRadiusDp: Float = 22f,
  ): Bitmap =
    withContext(Dispatchers.Default) {
      val width = aspectRatio.width
      val height = aspectRatio.height
      val bitmap = createBitmap(width, height)
      val canvas = Canvas(bitmap)
      val scale = width / 360f

      var coverArtBitmap: Bitmap? = null
      if (!coverArtUrl.isNullOrBlank()) {
        try {
          val request =
            ImageRequest.Builder(context)
              .data(coverArtUrl)
              .size(1024)
              .allowHardware(false)
              .build()
          coverArtBitmap = context.imageLoader.execute(request).image?.toBitmap()
        } catch (_: Exception) {}
      }

      val bgRect = RectF(0f, 0f, width.toFloat(), height.toFloat())
      val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
      when (backgroundStyle) {
        LyricsBackgroundStyle.SOLID -> {
          bgPaint.color = primaryColor
          canvas.drawRect(bgRect, bgPaint)
        }
        LyricsBackgroundStyle.GRADIENT -> {
          bgPaint.shader =
            LinearGradient(
              0f,
              0f,
              width.toFloat(),
              height.toFloat(),
              intArrayOf(primaryColor, secondaryColor),
              null,
              Shader.TileMode.CLAMP,
            )
          canvas.drawRect(bgRect, bgPaint)
        }
        LyricsBackgroundStyle.BLUR -> {
          bgPaint.color = primaryColor
          canvas.drawRect(bgRect, bgPaint)
          if (coverArtBitmap != null) {
            try {
              val scaled = Bitmap.createScaledBitmap(coverArtBitmap, width / 12, height / 12, true)
              val blurred = fastBlur(scaled, 1f, 22)
              if (blurred != null) {
                canvas.drawBitmap(blurred, null, bgRect, null)
                val scrim = Paint().apply { color = 0x55000000 }
                canvas.drawRect(bgRect, scrim)
              }
            } catch (_: Exception) {}
          }
        }
      }

      val isLightBg =
        androidx.core.graphics.ColorUtils.calculateLuminance(textColor) < 0.5
      val cardSurfaceColor =
        when (template) {
          SongShareTemplate.SPOTIFY_TILE ->
            if (isLightBg) 0xEBFFFFFF.toInt() else 0xD9121216.toInt()
          SongShareTemplate.GLASS ->
            if (isLightBg) 0x66FFFFFF.toInt() else 0x4DFFFFFF.toInt()
          SongShareTemplate.POLAROID ->
            if (isLightBg) 0xFFFBF8F1.toInt() else 0xFFFAF7F0.toInt()
          SongShareTemplate.VINYL ->
            if (isLightBg) 0xD9FFFFFF.toInt() else 0xC8101014.toInt()
          SongShareTemplate.EDITORIAL_POSTER -> 0x00000000
          SongShareTemplate.MINIMAL_TAG ->
            if (isLightBg) 0xFFF7F4EC.toInt() else 0xFF141418.toInt()
        }
      val cardMainText =
        when (template) {
          SongShareTemplate.POLAROID -> 0xFF141416.toInt()
          SongShareTemplate.SPOTIFY_TILE,
          SongShareTemplate.MINIMAL_TAG -> if (isLightBg) 0xFF111114.toInt() else 0xFFFFFFFF.toInt()
          SongShareTemplate.GLASS,
          SongShareTemplate.VINYL -> 0xFFFFFFFF.toInt()
          SongShareTemplate.EDITORIAL_POSTER -> textColor
        }
      val cardSubText =
        when (template) {
          SongShareTemplate.POLAROID -> 0xB3141416.toInt()
          SongShareTemplate.SPOTIFY_TILE,
          SongShareTemplate.MINIMAL_TAG -> if (isLightBg) 0xB3111114.toInt() else 0xB3FFFFFF.toInt()
          SongShareTemplate.GLASS,
          SongShareTemplate.VINYL -> 0xCCFFFFFF.toInt()
          SongShareTemplate.EDITORIAL_POSTER -> secondaryTextColor
        }

      val outerMargin =
        when (template) {
          SongShareTemplate.SPOTIFY_TILE,
          SongShareTemplate.GLASS -> 28f * scale
          SongShareTemplate.POLAROID -> 30f * scale
          else -> 24f * scale
        }
      val innerPad = if (template == SongShareTemplate.POLAROID) 18f * scale else 20f * scale
      val cardRadius = cornerRadiusDp * scale

      val cardRect =
        when (template) {
          SongShareTemplate.SPOTIFY_TILE,
          SongShareTemplate.GLASS -> {
            val cardH =
              when (aspectRatio) {
                SongShareAspectRatio.STORY -> if (lyricSnippet.isNotBlank()) height * 0.62f else height * 0.56f
                SongShareAspectRatio.PORTRAIT -> if (lyricSnippet.isNotBlank()) height * 0.78f else height * 0.72f
                SongShareAspectRatio.SQUARE -> height * 0.84f
              }
            val top = (height - cardH) / 2f
            RectF(outerMargin, top, width - outerMargin, top + cardH)
          }
          SongShareTemplate.POLAROID -> {
            val cardH =
              when (aspectRatio) {
                SongShareAspectRatio.STORY -> height * 0.62f
                SongShareAspectRatio.PORTRAIT -> height * 0.78f
                SongShareAspectRatio.SQUARE -> height * 0.84f
              }
            val top = (height - cardH) / 2f
            RectF(outerMargin, top, width - outerMargin, top + cardH)
          }
          else -> RectF(outerMargin, outerMargin, width - outerMargin, height - outerMargin)
        }

      if (cardSurfaceColor != 0) {
        val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardSurfaceColor }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, surfacePaint)
        val strokePaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (template == SongShareTemplate.GLASS) 0xFFFFFFFF.toInt() else cardMainText
            alpha = if (template == SongShareTemplate.GLASS) 95 else 34
            style = Paint.Style.STROKE
            strokeWidth = (if (template == SongShareTemplate.GLASS) 1.8f else 1.2f) * scale
          }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, strokePaint)
      } else {
        val strokePaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardMainText
            alpha = 45
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * scale
          }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, strokePaint)
      }

      val contentLeft = cardRect.left + innerPad
      val contentRight = cardRect.right - innerPad
      val contentW = contentRight - contentLeft
      var cursorY = cardRect.top + innerPad

      if (lyricSnippet.isNotBlank()) {
        // Lyrics Tile Mode: quote mark + bold wrapped lyric snippet + compact track footer
        val quotePaint =
          TextPaint().apply {
            color = cardMainText
            alpha = 90
            textSize = 54f * scale
            typeface = Typeface.SERIF
            isAntiAlias = true
          }
        canvas.drawText("\u201C", contentLeft - 2f * scale, cursorY + 34f * scale, quotePaint)
        cursorY += 46f * scale

        val lyricLen = lyricSnippet.trim().length
        val lyricTextSize =
          when {
            lyricLen < 45 -> 28f * scale
            lyricLen < 100 -> 23f * scale
            lyricLen < 180 -> 19f * scale
            else -> 16f * scale
          }
        val lyricPaint =
          TextPaint().apply {
            color = cardMainText
            textSize = lyricTextSize
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
          }
        val lyricLayout =
          StaticLayout.Builder.obtain(
              lyricSnippet.trim(),
              0,
              lyricSnippet.trim().length,
              lyricPaint,
              contentW.toInt().coerceAtLeast(10),
            )
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f * scale, 1.15f)
            .setMaxLines(10)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        val maxLyricsBottom = cardRect.bottom - innerPad - (if (showBranding) 96f else 74f) * scale
        val availableH = (maxLyricsBottom - cursorY).coerceAtLeast(40f)
        val drawY = cursorY + ((availableH - lyricLayout.height) / 2f).coerceAtLeast(0f)
        canvas.save()
        canvas.translate(contentLeft, drawY)
        lyricLayout.draw(canvas)
        canvas.restore()

        val footerY = cardRect.bottom - innerPad - (if (showBranding) 76f else 48f) * scale
        val thumbSize = 44f * scale
        if (showCoverArt) {
          val thumbRect = RectF(contentLeft, footerY, contentLeft + thumbSize, footerY + thumbSize)
          val clipPath = Path().apply { addRoundRect(thumbRect, 10f * scale, 10f * scale, Path.Direction.CW) }
          canvas.save()
          canvas.clipPath(clipPath)
          if (coverArtBitmap != null) {
            canvas.drawBitmap(coverArtBitmap, null, thumbRect, null)
          } else {
            canvas.drawRect(thumbRect, Paint().apply { color = secondaryColor })
          }
          canvas.restore()
        }
        val textLeft = if (showCoverArt) contentLeft + thumbSize + 12f * scale else contentLeft
        val textW = (contentRight - textLeft).toInt().coerceAtLeast(10)
        val tPaint =
          TextPaint().apply {
            color = cardMainText
            textSize = 14.5f * scale
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
          }
        val tLayout =
          StaticLayout.Builder.obtain(songTitle.ifBlank { "Untitled Track" }, 0, songTitle.ifBlank { "Untitled Track" }.length, tPaint, textW)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(textLeft, footerY + 4f * scale)
        tLayout.draw(canvas)
        canvas.restore()
        val aText = artistName.ifBlank { "Thursday Music" }
        val aPaint =
          TextPaint().apply {
            color = cardSubText
            textSize = 12f * scale
            isAntiAlias = true
          }
        val aLayout =
          StaticLayout.Builder.obtain(aText, 0, aText.length, aPaint, textW)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(textLeft, footerY + 24f * scale)
        aLayout.draw(canvas)
        canvas.restore()
        cursorY = footerY + thumbSize + 10f * scale
      } else {
        if (showCoverArt) {
          val artSize =
            if (template == SongShareTemplate.VINYL) (cardRect.height() * 0.44f).coerceAtMost(contentW * 0.70f)
            else (cardRect.height() * 0.52f).coerceAtMost(contentW)
          val artLeft =
            if (template == SongShareTemplate.VINYL) contentLeft + (contentW - artSize * 1.30f) / 2f
            else contentLeft + (contentW - artSize) / 2f
          val artRect = RectF(artLeft, cursorY, artLeft + artSize, cursorY + artSize)

          if (template == SongShareTemplate.VINYL) {
            val discRadius = artSize * 0.47f
            val discCx = artRect.right + artSize * 0.02f
            val discCy = artRect.centerY()
            canvas.drawCircle(discCx, discCy, discRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141418.toInt() })
            val groovePaint =
              Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x33FFFFFF
                style = Paint.Style.STROKE
                strokeWidth = 1f * scale
              }
            for (g in 1..4) {
              canvas.drawCircle(discCx, discCy, discRadius * (0.48f + g * 0.11f), groovePaint)
            }
            canvas.drawCircle(discCx, discCy, discRadius * 0.30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColor })
            canvas.drawCircle(discCx, discCy, discRadius * 0.07f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141418.toInt() })
          }

          val artRadius =
            when (template) {
              SongShareTemplate.MINIMAL_TAG,
              SongShareTemplate.POLAROID -> 6f * scale
              else -> (cornerRadiusDp * 0.65f).coerceIn(6f, 22f) * scale
            }
          val clipPath =
            Path().apply { addRoundRect(artRect, artRadius, artRadius, Path.Direction.CW) }
          canvas.save()
          canvas.clipPath(clipPath)
          if (coverArtBitmap != null) {
            canvas.drawBitmap(coverArtBitmap, null, artRect, null)
          } else {
            val fallbackPaint = Paint().apply { color = secondaryColor }
            canvas.drawRect(artRect, fallbackPaint)
          }
          canvas.restore()
          cursorY = artRect.bottom + 18f * scale
        } else {
          cursorY += 16f * scale
        }

        val titlePaint =
          TextPaint().apply {
            color = cardMainText
            textSize = 21f * scale
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
          }
        val titleLayout =
          StaticLayout.Builder.obtain(
              songTitle.ifBlank { "Untitled Track" },
              0,
              songTitle.ifBlank { "Untitled Track" }.length,
              titlePaint,
              contentW.toInt().coerceAtLeast(10),
            )
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(contentLeft, cursorY)
        titleLayout.draw(canvas)
        canvas.restore()
        cursorY += titleLayout.height + 6f * scale

        val artistText =
          listOfNotNull(
              artistName.takeIf { it.isNotBlank() },
              albumName?.takeIf { it.isNotBlank() },
            )
            .joinToString(" · ")
            .ifBlank { "Thursday Music" }
        val artistPaint =
          TextPaint().apply {
            color = cardSubText
            textSize = 14f * scale
            isAntiAlias = true
          }
        val artistLayout =
          StaticLayout.Builder.obtain(
              artistText,
              0,
              artistText.length,
              artistPaint,
              contentW.toInt().coerceAtLeast(10),
            )
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(contentLeft, cursorY)
        artistLayout.draw(canvas)
        canvas.restore()
        cursorY += artistLayout.height + 12f * scale
      }

      if (customNote.isNotBlank()) {
        val notePaint =
          TextPaint().apply {
            color = cardMainText
            alpha = 215
            textSize = 12.5f * scale
            isAntiAlias = true
          }
        val noteLayout =
          StaticLayout.Builder.obtain(
              "\"${customNote.trim()}\"",
              0,
              customNote.trim().length + 2,
              notePaint,
              contentW.toInt().coerceAtLeast(10),
            )
            .setMaxLines(2)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(contentLeft, cursorY)
        noteLayout.draw(canvas)
        canvas.restore()
        cursorY += noteLayout.height + 10f * scale
      }

      if (showProgressBar) {
        val barY = (cardRect.bottom - innerPad - 44f * scale).coerceAtLeast(cursorY + 6f * scale)
        val trackPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardSubText
            alpha = 70
          }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardMainText }
        val barH = 3.5f * scale
        canvas.drawRoundRect(
          RectF(contentLeft, barY, contentRight, barY + barH),
          barH / 2f,
          barH / 2f,
          trackPaint,
        )
        val activeW = contentW * 0.42f
        canvas.drawRoundRect(
          RectF(contentLeft, barY, contentLeft + activeW, barY + barH),
          barH / 2f,
          barH / 2f,
          fillPaint,
        )
        canvas.drawCircle(contentLeft + activeW, barY + barH / 2f, 4.5f * scale, fillPaint)
        if (durationSec > 0) {
          val durStr = "%d:%02d".format(durationSec / 60, durationSec % 60)
          val timePaint =
            TextPaint().apply {
              color = cardSubText
              textSize = 10.5f * scale
              isAntiAlias = true
            }
          canvas.drawText("0:${"%02d".format((durationSec * 0.42f).toInt() % 60)}", contentLeft, barY + 16f * scale, timePaint)
          val durW = timePaint.measureText(durStr)
          canvas.drawText(durStr, contentRight - durW, barY + 16f * scale, timePaint)
        }
      }

      if (showBranding) {
        val brandSize = 18f * scale
        val brandY = cardRect.bottom - innerPad - brandSize
        val rawLogo = context.getDrawable(R.drawable.ic_launcher_nobg)?.toBitmap()
        if (rawLogo != null) {
          val tintedPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
              colorFilter =
                android.graphics.PorterDuffColorFilter(
                  cardMainText,
                  android.graphics.PorterDuff.Mode.SRC_IN,
                )
            }
          canvas.drawBitmap(
            rawLogo,
            null,
            RectF(contentLeft, brandY, contentLeft + brandSize, brandY + brandSize),
            tintedPaint,
          )
        }
        val brandPaint =
          TextPaint().apply {
            color = cardMainText
            textSize = 12f * scale
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
          }
        val brandTextY =
          brandY + brandSize / 2f - (brandPaint.descent() + brandPaint.ascent()) / 2f
        canvas.drawText("Thursday Music", contentLeft + brandSize + 8f * scale, brandTextY, brandPaint)
      }

      bitmap
    }
}
