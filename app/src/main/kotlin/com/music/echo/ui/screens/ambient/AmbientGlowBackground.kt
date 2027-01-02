package echo.music.iad1tya.ui.screens.ambient

import android.os.PowerManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.ui.component.LocalAppAnimationConfig
import echo.music.iad1tya.ui.player.LivingMeshBackground

@Composable
fun AmbientGlowBackground(
  mediaMetadata: MediaMetadata?,
  modifier: Modifier = Modifier,
  isPlaying: Boolean = true,
) {
  val context = LocalContext.current
  val animConfig = LocalAppAnimationConfig.current
  val powerSave =
    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
  val animate = !animConfig.reduceMotion && !animConfig.isOff && !powerSave

  LivingMeshBackground(
    thumbnailUrl = mediaMetadata?.thumbnailUrl,
    isPlaying = isPlaying,
    animate = animate,
    modifier = modifier,
  )
}
