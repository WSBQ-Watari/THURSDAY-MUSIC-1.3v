package echo.music.iad1tya.ui.component

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import echo.music.iad1tya.R
import echo.music.iad1tya.utils.ComposeToImage
import echo.music.iad1tya.utils.SongShareAspectRatio
import echo.music.iad1tya.utils.SongShareTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SongTilePreset(
  val label: String,
  val primary: Color,
  val secondary: Color,
)

private val BaseTilePresets =
  listOf(
    SongTilePreset("Obsidian", Color(0xFF0E0E12), Color(0xFF27272A)),
    SongTilePreset("Crimson", Color(0xFFD62828), Color(0xFF450A0A)),
    SongTilePreset("Paper", Color(0xFFF4EFE6), Color(0xFFE2D6C1)),
    SongTilePreset("Cobalt", Color(0xFF1E3A8A), Color(0xFF0F172A)),
    SongTilePreset("Emerald", Color(0xFF065F46), Color(0xFF022C22)),
    SongTilePreset("Violet", Color(0xFF4C1D95), Color(0xFF1E1B4B)),
  )

@Composable
fun SongShareSheet(
  songTitle: String,
  artistName: String,
  albumName: String? = null,
  thumbnailUrl: String? = null,
  shareUrl: String? = null,
  durationSeconds: Int = 0,
  onShareAudioFile: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var template by remember { mutableStateOf(SongShareTemplate.EDITORIAL_POSTER) }
  var backgroundStyle by remember { mutableStateOf(LyricsBackgroundStyle.BLUR) }
  var aspectRatio by remember { mutableStateOf(SongShareAspectRatio.PORTRAIT) }
  var showCoverArt by remember { mutableStateOf(true) }
  var showProgressBar by remember { mutableStateOf(true) }
  var showBranding by remember { mutableStateOf(true) }
  var customNote by remember { mutableStateOf("") }
  var busyAction by remember { mutableStateOf<String?>(null) }

  var albumPresets by remember { mutableStateOf<List<SongTilePreset>>(emptyList()) }
  var selectedPresetIdx by remember { mutableIntStateOf(0) }

  LaunchedEffect(thumbnailUrl) {
    if (thumbnailUrl.isNullOrBlank()) {
      albumPresets = emptyList()
      return@LaunchedEffect
    }
    val extracted =
      withContext(Dispatchers.IO) {
        runCatching {
          val request =
            ImageRequest.Builder(context)
              .data(thumbnailUrl)
              .size(256)
              .allowHardware(false)
              .build()
          val bmp = context.imageLoader.execute(request).image?.toBitmap() ?: return@runCatching emptyList()
          val palette = Palette.from(bmp).generate()
          buildList {
            palette.vibrantSwatch?.let {
              add(
                SongTilePreset(
                  "Vibrant",
                  Color(it.rgb),
                  Color(palette.getDarkVibrantColor(0xFF121216.toInt())),
                ),
              )
            }
            palette.mutedSwatch?.let {
              add(
                SongTilePreset(
                  "Mood",
                  Color(it.rgb),
                  Color(palette.getDarkMutedColor(0xFF141418.toInt())),
                ),
              )
            }
            palette.dominantSwatch?.let {
              add(SongTilePreset("Cover", Color(it.rgb), Color(0xFF0E0E12)))
            }
          }
        }
          .getOrDefault(emptyList())
      }
    albumPresets = extracted
    selectedPresetIdx = 0
  }

  val allPresets = remember(albumPresets) { albumPresets + BaseTilePresets }
  val activePreset = allPresets.getOrElse(selectedPresetIdx) { BaseTilePresets.first() }
  val isLightBg = remember(activePreset) { activePreset.primary.luminance() > 0.52f }
  val textColor = if (isLightBg) Color(0xFF111114) else Color.White
  val secondaryTextColor = textColor.copy(alpha = 0.72f)

  val previewCardSurface =
    when (template) {
      SongShareTemplate.SPOTIFY_TILE ->
        if (isLightBg) Color(0xEBFFFFFF) else Color(0xD9121216)
      SongShareTemplate.EDITORIAL_POSTER -> Color.Transparent
      SongShareTemplate.MINIMAL_TAG -> if (isLightBg) Color(0xFFF7F4EC) else Color(0xFF141418)
    }
  val cardText =
    when (template) {
      SongShareTemplate.SPOTIFY_TILE,
      SongShareTemplate.MINIMAL_TAG -> if (isLightBg) Color(0xFF111114) else Color.White
      SongShareTemplate.EDITORIAL_POSTER -> textColor
    }
  val cardSubText = cardText.copy(alpha = 0.72f)

  suspend fun renderBitmap() =
    ComposeToImage.createSongShareCardImage(
      context = context,
      coverArtUrl = thumbnailUrl,
      songTitle = songTitle,
      artistName = artistName,
      albumName = albumName,
      durationSec = durationSeconds,
      template = template,
      backgroundStyle = backgroundStyle,
      aspectRatio = aspectRatio,
      primaryColor = activePreset.primary.toArgb(),
      secondaryColor = activePreset.secondary.toArgb(),
      textColor = textColor.toArgb(),
      secondaryTextColor = secondaryTextColor.toArgb(),
      showCoverArt = showCoverArt,
      showProgressBar = showProgressBar,
      showBranding = showBranding,
      customNote = customNote,
    )

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(max = 680.dp)
        .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Share Song Tile",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Customize card style before sharing",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (onShareAudioFile != null) {
        OutlinedButton(
          onClick = {
            onDismiss()
            onShareAudioFile()
          },
        ) {
          Text("Audio File")
        }
      }
    }

    // Live Card Preview
    Box(
      modifier = Modifier.fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      val ratio = aspectRatio.width.toFloat() / aspectRatio.height.toFloat()
      Box(
        modifier =
          Modifier.widthIn(max = if (aspectRatio == SongShareAspectRatio.STORY) 210.dp else 270.dp)
            .fillMaxWidth(if (aspectRatio == SongShareAspectRatio.STORY) 0.62f else 0.78f)
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(22.dp))
            .background(
              when (backgroundStyle) {
                LyricsBackgroundStyle.SOLID -> Brush.linearGradient(listOf(activePreset.primary, activePreset.primary))
                LyricsBackgroundStyle.GRADIENT,
                LyricsBackgroundStyle.BLUR -> Brush.linearGradient(listOf(activePreset.primary, activePreset.secondary))
              },
            ),
      ) {
        if (backgroundStyle == LyricsBackgroundStyle.BLUR && !thumbnailUrl.isNullOrBlank()) {
          AsyncImage(
            model = thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(20.dp),
          )
          Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.34f)))
        }

        val outerPad = if (template == SongShareTemplate.SPOTIFY_TILE) 16.dp else 14.dp
        Box(
          modifier = Modifier.fillMaxSize().padding(outerPad),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            modifier =
              Modifier.fillMaxWidth()
                .then(
                  if (template == SongShareTemplate.SPOTIFY_TILE) Modifier
                  else Modifier.fillMaxSize(),
                )
                .clip(RoundedCornerShape(18.dp))
                .background(previewCardSurface)
                .border(1.dp, cardText.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (showCoverArt) {
              Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
              ) {
                AsyncImage(
                  model = thumbnailUrl,
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier =
                    Modifier.fillMaxWidth(0.74f)
                      .aspectRatio(1f)
                      .clip(RoundedCornerShape(12.dp))
                      .background(activePreset.secondary),
                )
              }
            }
            Text(
              text = songTitle.ifBlank { "Untitled Track" },
              color = cardText,
              fontWeight = FontWeight.Bold,
              fontSize = 15.sp,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = listOfNotNull(artistName.takeIf { it.isNotBlank() }, albumName?.takeIf { it.isNotBlank() })
                .joinToString(" · ")
                .ifBlank { "Thursday Music" },
              color = cardSubText,
              fontSize = 12.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (customNote.isNotBlank()) {
              Text(
                text = "\"${customNote.trim()}\"",
                color = cardText.copy(alpha = 0.85f),
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (template != SongShareTemplate.SPOTIFY_TILE) {
              Spacer(Modifier.weight(1f, fill = true))
            }
            if (showProgressBar) {
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                  modifier =
                    Modifier.fillMaxWidth()
                      .height(3.dp)
                      .clip(CircleShape)
                      .background(cardSubText.copy(alpha = 0.35f)),
                ) {
                  Box(
                    modifier =
                      Modifier.fillMaxWidth(0.42f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(cardText),
                  )
                }
                if (durationSeconds > 0) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = "0:${"%02d".format((durationSeconds * 0.42f).toInt() % 60)}",
                      color = cardSubText,
                      fontSize = 9.sp,
                    )
                    Text(
                      text = "%d:%02d".format(durationSeconds / 60, durationSeconds % 60),
                      color = cardSubText,
                      fontSize = 9.sp,
                    )
                  }
                }
              }
            }
            if (showBranding) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Image(
                  painter = painterResource(R.drawable.ic_launcher_nobg),
                  contentDescription = null,
                  colorFilter = ColorFilter.tint(cardText),
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  text = "Thursday Music",
                  color = cardText,
                  fontWeight = FontWeight.SemiBold,
                  fontSize = 11.sp,
                )
              }
            }
          }
        }
      }
    }

    // Style & Backdrop
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = "Style & Backdrop",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        listOf(
            SongShareTemplate.EDITORIAL_POSTER to "Poster",
            SongShareTemplate.SPOTIFY_TILE to "Spotify Tile",
            SongShareTemplate.MINIMAL_TAG to "Minimal",
          )
          .forEach { (item, label) ->
            FilterChip(
              selected = template == item,
              onClick = { template = item },
              label = { Text(label) },
            )
          }
      }
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        listOf(
            LyricsBackgroundStyle.BLUR to "Blur",
            LyricsBackgroundStyle.GRADIENT to "Gradient",
            LyricsBackgroundStyle.SOLID to "Solid",
          )
          .forEach { (style, label) ->
            FilterChip(
              selected = backgroundStyle == style,
              onClick = { backgroundStyle = style },
              label = { Text(label) },
            )
          }
      }
    }

    // Color Theme Swatches
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = "Color Theme",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        allPresets.forEachIndexed { idx, preset ->
          val selected = idx == selectedPresetIdx
          Box(
            modifier =
              Modifier.size(34.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(preset.primary, preset.secondary)))
                .border(
                  width = if (selected) 2.5.dp else 1.dp,
                  color =
                    if (selected) MaterialTheme.colorScheme.primary
                    else Color.White.copy(alpha = 0.25f),
                  shape = CircleShape,
                )
                .clickable { selectedPresetIdx = idx },
          )
        }
      }
    }

    // Format & Elements
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = "Format & Elements",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SongShareAspectRatio.entries.forEach { r ->
          FilterChip(
            selected = aspectRatio == r,
            onClick = { aspectRatio = r },
            label = { Text(r.label) },
          )
        }
        FilterChip(
          selected = showCoverArt,
          onClick = { showCoverArt = !showCoverArt },
          label = { Text("Cover") },
        )
        FilterChip(
          selected = showProgressBar,
          onClick = { showProgressBar = !showProgressBar },
          label = { Text("Bar") },
        )
        FilterChip(
          selected = showBranding,
          onClick = { showBranding = !showBranding },
          label = { Text("Badge") },
        )
      }
    }

    OutlinedTextField(
      value = customNote,
      onValueChange = { if (it.length <= 80) customNote = it },
      label = { Text("Custom note (optional)") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )

    // Action Buttons
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = {
          if (busyAction != null) return@Button
          busyAction = "share"
          scope.launch {
            try {
              val bmp = renderBitmap()
              val uri =
                withContext(Dispatchers.IO) {
                  ComposeToImage.cacheBitmapUri(
                    context,
                    bmp,
                    "thursday_tile_${System.currentTimeMillis()}",
                  )
                }
              val caption =
                listOfNotNull(
                    "$songTitle — $artistName",
                    shareUrl?.takeIf { it.isNotBlank() },
                  )
                  .joinToString("\n")
              val intent =
                Intent(Intent.ACTION_SEND).apply {
                  type = "image/png"
                  putExtra(Intent.EXTRA_STREAM, uri)
                  putExtra(Intent.EXTRA_TEXT, caption)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
              context.startActivity(Intent.createChooser(intent, "Share Song Tile"))
            } catch (_: Exception) {
              Toast.makeText(context, "Could not render share card", Toast.LENGTH_SHORT).show()
            } finally {
              busyAction = null
            }
          }
        },
        enabled = busyAction == null,
        modifier = Modifier.weight(1f),
      ) {
        if (busyAction == "share") {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
          Icon(painterResource(R.drawable.share), contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Share")
        }
      }

      OutlinedButton(
        onClick = {
          if (busyAction != null) return@OutlinedButton
          busyAction = "story"
          scope.launch {
            try {
              val bmp = renderBitmap()
              val uri =
                withContext(Dispatchers.IO) {
                  ComposeToImage.cacheBitmapUri(
                    context,
                    bmp,
                    "thursday_story_${System.currentTimeMillis()}",
                  )
                }
              val igIntent =
                Intent("com.instagram.share.ADD_TO_STORY").apply {
                  type = "image/png"
                  putExtra("interactive_asset_uri", uri)
                  putExtra(
                    "top_background_color",
                    String.format("#%06X", 0xFFFFFF and activePreset.primary.toArgb()),
                  )
                  putExtra(
                    "bottom_background_color",
                    String.format("#%06X", 0xFFFFFF and activePreset.secondary.toArgb()),
                  )
                  setPackage("com.instagram.android")
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
              context.grantUriPermission(
                "com.instagram.android",
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
              )
              context.startActivity(igIntent)
            } catch (_: ActivityNotFoundException) {
              Toast.makeText(context, "Instagram is not installed", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
              Toast.makeText(context, "Could not share to Instagram Stories", Toast.LENGTH_SHORT).show()
            } finally {
              busyAction = null
            }
          }
        },
        enabled = busyAction == null,
      ) {
        Text("Story")
      }

      OutlinedButton(
        onClick = {
          if (busyAction != null) return@OutlinedButton
          busyAction = "save"
          scope.launch {
            try {
              val bmp = renderBitmap()
              withContext(Dispatchers.IO) {
                ComposeToImage.saveBitmapAsFile(
                  context,
                  bmp,
                  "thursday_tile_${System.currentTimeMillis()}",
                )
              }
              Toast.makeText(context, "Saved to Pictures/Thursday Music", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
              Toast.makeText(context, "Failed to save image", Toast.LENGTH_SHORT).show()
            } finally {
              busyAction = null
            }
          }
        },
        enabled = busyAction == null,
      ) {
        Icon(painterResource(R.drawable.download), contentDescription = "Save", modifier = Modifier.size(18.dp))
      }

      if (!shareUrl.isNullOrBlank()) {
        OutlinedButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Song Link", shareUrl))
            Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
          },
        ) {
          Icon(painterResource(R.drawable.content_copy), contentDescription = "Copy link", modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}
