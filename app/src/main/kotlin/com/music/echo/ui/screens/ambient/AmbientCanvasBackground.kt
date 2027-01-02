package echo.music.iad1tya.ui.screens.ambient

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.music.innertube.models.PODCAST_BROWSE_PREFIX
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.canvas.CanvasArtwork
import echo.music.iad1tya.constants.CanvasThumbnailAnimationKey
import echo.music.iad1tya.constants.DataSaverEnabledKey
import echo.music.iad1tya.ui.component.LocalAppAnimationConfig
import echo.music.iad1tya.ui.player.ArtworkMotionPolicy
import echo.music.iad1tya.ui.player.CanvasArtworkPlayer
import echo.music.iad1tya.ui.player.CanvasArtworkResolver
import echo.music.iad1tya.utils.PodcastProgress
import echo.music.iad1tya.utils.rememberPreference

@Composable
fun AmbientCanvasBackground(
  modifier: Modifier = Modifier,
  enabledOverride: Boolean? = null,
) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
  val isPlaying by playerConnection.isPlaying.collectAsState()
  val metadata = mediaMetadata ?: return
  val context = LocalContext.current
  val animConfig = LocalAppAnimationConfig.current

  val dataSaverEnabled by rememberPreference(key = DataSaverEnabledKey, defaultValue = false)
  val enableCanvasPref by rememberPreference(CanvasThumbnailAnimationKey, defaultValue = false)
  val requested = enabledOverride ?: enableCanvasPref

  val policy =
    ArtworkMotionPolicy.evaluate(
      context = context,
      userCanvasEnabled = requested,
      dataSaverEnabled = dataSaverEnabled,
      reduceMotion = animConfig.reduceMotion,
      animationsOff = animConfig.isOff,
    )

  var canvasArtwork by remember(metadata.id) { mutableStateOf<CanvasArtwork?>(null) }

  val isEpisode =
    metadata.let { meta ->
      val durationMs = meta.duration * 1000L
      PodcastProgress.get(meta.id) != null ||
        PodcastProgress.isEpisode(meta, durationMs) ||
        meta.musicVideoType == MUSIC_VIDEO_TYPE_PODCAST_EPISODE ||
        meta.artists.any { it.id?.startsWith(PODCAST_BROWSE_PREFIX) == true }
    }

  LaunchedEffect(metadata.id, policy.allowVideoCanvas, isEpisode) {
    if (isEpisode || !policy.allowVideoCanvas) {
      canvasArtwork = null
      return@LaunchedEffect
    }
    val itemMetadata = playerConnection.player.currentMediaItem?.mediaMetadata
    canvasArtwork =
      CanvasArtworkResolver.resolve(
        context = context,
        mediaId = metadata.id,
        songTitleRaw = itemMetadata?.title?.toString().orEmpty().ifBlank { metadata.title },
        artistNameRaw =
          itemMetadata?.artist?.toString().orEmpty().ifBlank {
            metadata.artists.joinToString(", ") { it.name }
          },
        albumNameRaw = itemMetadata?.albumTitle?.toString().orEmpty().ifBlank {
          metadata.album?.title.orEmpty()
        },
      )
  }

  if (policy.allowVideoCanvas && !isEpisode) {
    canvasArtwork?.let { artwork ->
      CanvasArtworkPlayer(
        primaryUrl = artwork.animated,
        fallbackUrl = artwork.videoUrl,
        isPlaying = isPlaying,
        clipStartMs = artwork.clipStartMs,
        clipEndMs = artwork.clipEndMs,
        modifier = modifier,
      )
    }
  }
}
