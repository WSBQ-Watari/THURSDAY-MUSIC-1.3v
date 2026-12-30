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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
    SongTilePreset("Sunset", Color(0xFFFF5E62), Color(0xFF833AB4)),
    SongTilePreset("Aurora", Color(0xFF00C9A7), Color(0xFF1A2980)),
    SongTilePreset("Midnight", Color(0xFF0F2027), Color(0xFF2C5364)),
    SongTilePreset("Sakura", Color(0xFFFAD0C4), Color(0xFFFF9A9E)),
    SongTilePreset("Neon", Color(0xFF7F00FF), Color(0xFFE100FF)),
    SongTilePreset("Crimson", Color(0xFFD62828), Color(0xFF450A0A)),
    SongTilePreset("Paper", Color(0xFFF4EFE6), Color(0xFFE2D6C1)),
    SongTilePreset("Cobalt", Color(0xFF1E3A8A), Color(0xFF0F172A)),
    SongTilePreset("Emerald", Color(0xFF065F46), Color(0xFF022C22)),
    SongTilePreset("Violet", Color(0xFF4C1D95), Color(0xFF1E1B4B)),
    SongTilePreset("Mono", Color(0xFF18181B), Color(0xFF52525B)),
  )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongShareSheet(
  songTitle: String,
  artistName: String,
  albumName: String? = null,
  thumbnailUrl: String? = null,
  shareUrl: String? = null,
  durationSeconds: Int = 0,
  lyricsLines: List<String> = emptyList(),
  onShareAudioFile: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var shareLyricsMode by remember { mutableStateOf(false) }
  val selectedLyricIndices = remember(lyricsLines) { mutableStateListOf<Int>() }
  var customLyricQuote by remember { mutableStateOf("") }

  var template by remember { mutableStateOf(SongShareTemplate.GLASS) }
  var backgroundStyle by remember { mutableStateOf(LyricsBackgroundStyle.BLUR) }
  var aspectRatio by remember { mutableStateOf(SongShareAspectRatio.STORY) }
  var cornerRadiusDp by remember { mutableFloatStateOf(22f) }
  var showCoverArt by remember { mutableStateOf(true) }
  var showProgressBar by remember { mutableStateOf(true) }
  var showBranding by remember { mutableStateOf(true) }
  var customNote by remember { mutableStateOf("") }
  var busyAction by remember { mutableStateOf<String?>(null) }

  val activeLyricSnippet =
    if (!shareLyricsMode) ""
    else if (customLyricQuote.isNotBlank()) customLyricQuote.trim()
    else {
      val chosen =
        selectedLyricIndices.sorted().mapNotNull { lyricsLines.getOrNull(it) }
      if (chosen.isNotEmpty()) chosen.joinToString("\n")
      else lyricsLines.take(3).joinToString("\n")
    }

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
      SongShareTemplate.GLASS ->
        if (isLightBg) Color(0x66FFFFFF) else Color(0x4DFFFFFF)
      SongShareTemplate.POLAROID -> Color(0xFFFAF7F0)
      SongShareTemplate.VINYL ->
        if (isLightBg) Color(0xD9FFFFFF) else Color(0xC8101014)
      SongShareTemplate.EDITORIAL_POSTER -> Color.Transparent
      SongShareTemplate.MINIMAL_TAG -> if (isLightBg) Color(0xFFF7F4EC) else Color(0xFF141418)
    }
  val cardText =
    when (template) {
      SongShareTemplate.POLAROID -> Color(0xFF141416)
      SongShareTemplate.SPOTIFY_TILE,
      SongShareTemplate.MINIMAL_TAG -> if (isLightBg) Color(0xFF111114) else Color.White
      SongShareTemplate.GLASS,
      SongShareTemplate.VINYL -> Color.White
      SongShareTemplate.EDITORIAL_POSTER -> textColor
    }
  val cardSubText = cardText.copy(alpha = 0.74f)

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
      showProgressBar = showProgressBar && !shareLyricsMode,
      showBranding = showBranding,
      customNote = customNote,
      lyricSnippet = activeLyricSnippet,
      cornerRadiusDp = cornerRadiusDp,
    )

  val sheetGlassShape = RoundedCornerShape(24.dp)
  val glassBorderBrush =
    Brush.linearGradient(
      colors =
        listOf(
          Color.White.copy(alpha = 0.34f),
          Color.White.copy(alpha = 0.08f),
          activePreset.primary.copy(alpha = 0.30f),
        ),
    )
  val glassCardFill =
    Brush.linearGradient(
      colors =
        listOf(
          MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
          activePreset.primary.copy(alpha = 0.14f),
          MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.68f),
        ),
    )

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(max = 700.dp)
        .clip(sheetGlassShape)
        .background(glassCardFill)
        .border(1.dp, glassBorderBrush, sheetGlassShape)
        .verticalScroll(rememberScrollState())
        .padding(14.dp),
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

        val outerPad =
          when (template) {
            SongShareTemplate.SPOTIFY_TILE,
            SongShareTemplate.GLASS,
            SongShareTemplate.POLAROID -> 16.dp
            else -> 13.dp
          }
        val cardShape = RoundedCornerShape(cornerRadiusDp.dp)
        Box(
          modifier = Modifier.fillMaxSize().padding(outerPad),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            modifier =
              Modifier.fillMaxWidth()
                .then(
                  if (
                    template == SongShareTemplate.SPOTIFY_TILE ||
                      template == SongShareTemplate.GLASS ||
                      template == SongShareTemplate.POLAROID
                  ) Modifier
                  else Modifier.fillMaxSize(),
                )
                .clip(cardShape)
                .background(previewCardSurface)
                .border(
                  width = if (template == SongShareTemplate.GLASS) 1.5.dp else 1.dp,
                  color =
                    if (template == SongShareTemplate.GLASS) Color.White.copy(alpha = 0.42f)
                    else cardText.copy(alpha = 0.14f),
                  shape = cardShape,
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (activeLyricSnippet.isNotBlank()) {
              Text(
                text = "\u201C",
                color = cardText.copy(alpha = 0.45f),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 26.sp,
              )
              Text(
                text = activeLyricSnippet,
                color = cardText,
                fontWeight = FontWeight.Bold,
                fontSize = if (activeLyricSnippet.length > 90) 13.sp else 16.sp,
                lineHeight = 20.sp,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 4.dp),
              )
              Spacer(Modifier.height(4.dp))
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (showCoverArt) {
                  AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                      Modifier.size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(activePreset.secondary),
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = songTitle.ifBlank { "Untitled Track" },
                    color = cardText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = artistName.ifBlank { "Thursday Music" },
                    color = cardSubText,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            } else {
              if (showCoverArt) {
                Box(
                  modifier = Modifier.fillMaxWidth(),
                  contentAlignment = Alignment.Center,
                ) {
                  if (template == SongShareTemplate.VINYL) {
                    Box(
                      modifier = Modifier.fillMaxWidth(0.9f).aspectRatio(1.32f),
                      contentAlignment = Alignment.CenterStart,
                    ) {
                      Box(
                        modifier =
                          Modifier.fillMaxWidth(0.66f)
                            .aspectRatio(1f)
                            .align(Alignment.CenterEnd)
                            .clip(CircleShape)
                            .background(Color(0xFF141418))
                            .border(2.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.Center,
                      ) {
                        Box(
                          modifier =
                            Modifier.size(28.dp)
                              .clip(CircleShape)
                              .background(activePreset.primary),
                          contentAlignment = Alignment.Center,
                        ) {
                          Box(
                            modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF141418)),
                          )
                        }
                      }
                      AsyncImage(
                        model = thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                          Modifier.fillMaxWidth(0.72f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape((cornerRadiusDp * 0.55f).dp))
                            .background(activePreset.secondary),
                      )
                    }
                  } else {
                    AsyncImage(
                      model = thumbnailUrl,
                      contentDescription = null,
                      contentScale = ContentScale.Crop,
                      modifier =
                        Modifier.fillMaxWidth(0.74f)
                          .aspectRatio(1f)
                          .clip(
                            RoundedCornerShape(
                              if (template == SongShareTemplate.POLAROID) 6.dp
                              else (cornerRadiusDp * 0.65f).dp,
                            ),
                          )
                          .background(activePreset.secondary),
                    )
                  }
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
            }
            if (customNote.isNotBlank() && !shareLyricsMode) {
              Text(
                text = "\"${customNote.trim()}\"",
                color = cardText.copy(alpha = 0.85f),
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (
              template != SongShareTemplate.SPOTIFY_TILE &&
                template != SongShareTemplate.GLASS &&
                template != SongShareTemplate.POLAROID
            ) {
              Spacer(Modifier.weight(1f, fill = true))
            }
            if (showProgressBar && !shareLyricsMode) {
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

    // Content mode: Cover vs Lyrics
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = "What to Share",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = !shareLyricsMode,
          onClick = { shareLyricsMode = false },
          label = { Text("Cover") },
        )
        FilterChip(
          selected = shareLyricsMode,
          onClick = { shareLyricsMode = true },
          label = { Text("Lyrics") },
        )
      }
      if (shareLyricsMode) {
        if (lyricsLines.isNotEmpty()) {
          Text(
            text = "Tap up to 4 lyric lines (or type your own below):",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Column(
            modifier =
              Modifier.fillMaxWidth()
                .heightIn(max = 120.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            lyricsLines.forEachIndexed { idx, line ->
              val picked = idx in selectedLyricIndices
              Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                color =
                  if (picked) MaterialTheme.colorScheme.onPrimaryContainer
                  else MaterialTheme.colorScheme.onSurface,
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                      if (picked) MaterialTheme.colorScheme.primaryContainer
                      else MaterialTheme.colorScheme.surfaceContainerLow,
                    )
                    .clickable {
                      if (picked) selectedLyricIndices.remove(idx)
                      else if (selectedLyricIndices.size < 4) selectedLyricIndices.add(idx)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }
        OutlinedTextField(
          value = customLyricQuote,
          onValueChange = { if (it.length <= 220) customLyricQuote = it },
          label = { Text("Custom lyric quote (optional)") },
          maxLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )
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
            SongShareTemplate.GLASS to "Glass",
            SongShareTemplate.VINYL to "Vinyl",
            SongShareTemplate.POLAROID to "Polaroid",
            SongShareTemplate.SPOTIFY_TILE to "Spotify Tile",
            SongShareTemplate.EDITORIAL_POSTER to "Poster",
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
        listOf(8f to "Sharp", 22f to "Soft", 34f to "Round").forEach { (rad, label) ->
          FilterChip(
            selected = cornerRadiusDp == rad,
            onClick = { cornerRadiusDp = rad },
            label = { Text(label) },
          )
        }
      }
    }

    OutlinedTextField(
      value = customNote,
      onValueChange = { if (it.length <= 80) customNote = it },
      label = { Text("Custom note (optional)") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )

    // Action Buttons in a frosted Liquid Glass tray
    FlowRow(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(20.dp))
          .background(
            Brush.linearGradient(
              colors =
                listOf(
                  Color.White.copy(alpha = 0.16f),
                  activePreset.primary.copy(alpha = 0.12f),
                  Color.White.copy(alpha = 0.06f),
                ),
            ),
          )
          .border(1.dp, glassBorderBrush, RoundedCornerShape(20.dp))
          .padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = {
          if (busyAction != null) return@Button
          busyAction = "snap"
          scope.launch {
            try {
              val bmp = renderBitmap()
              val uri =
                withContext(Dispatchers.IO) {
                  ComposeToImage.cacheBitmapJpegUri(
                    context,
                    bmp,
                    "thursday_snap_${System.currentTimeMillis()}",
                  )
                }
              context.grantUriPermission(
                "com.snapchat.android",
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
              )
              // Omit EXTRA_TEXT intentionally: Snapchat routes image+text to Chat, whereas
              // image-only EXTRA_STREAM with JPEG opens the Snap camera/editor directly!
              val snapIntent =
                Intent(Intent.ACTION_SEND).apply {
                  type = "image/jpeg"
                  putExtra(Intent.EXTRA_STREAM, uri)
                  clipData = ClipData.newRawUri("Snap", uri)
                  setPackage("com.snapchat.android")
                  component =
                    android.content.ComponentName(
                      "com.snapchat.android",
                      "com.snapchat.android.LandingPageActivity",
                    )
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
              try {
                context.startActivity(snapIntent)
              } catch (_: ActivityNotFoundException) {
                val fallbackSnap =
                  Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Snap", uri)
                    setPackage("com.snapchat.android")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                  }
                context.startActivity(fallbackSnap)
              }
            } catch (_: ActivityNotFoundException) {
              Toast.makeText(context, "Snapchat is not installed", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
              Toast.makeText(context, "Could not open Snapchat", Toast.LENGTH_SHORT).show()
            } finally {
              busyAction = null
            }
          }
        },
        enabled = busyAction == null,
      ) {
        if (busyAction == "snap") {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
          Text("Snap")
        }
      }

      OutlinedButton(
        onClick = {
          if (busyAction != null) return@OutlinedButton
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
