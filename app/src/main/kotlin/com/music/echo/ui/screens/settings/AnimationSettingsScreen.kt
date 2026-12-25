@file:OptIn(ExperimentalMaterial3Api::class)

package echo.music.iad1tya.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AnimationSpeedScaleKey
import echo.music.iad1tya.constants.AppAnimationStyle
import echo.music.iad1tya.constants.AppAnimationStyleKey
import echo.music.iad1tya.constants.CanvasThumbnailAnimationKey
import echo.music.iad1tya.constants.ReduceMotionKey
import echo.music.iad1tya.constants.RotatingThumbnailKey
import echo.music.iad1tya.constants.WavyPlayPauseKey
import echo.music.iad1tya.ui.component.AppAnimationConfig
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import kotlin.math.roundToInt

@Composable
fun AnimationSettingsScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val scrollState = rememberScrollState()

  val (animationStyle, onAnimationStyleChange) =
    rememberEnumPreference(AppAnimationStyleKey, defaultValue = AppAnimationStyle.DEFAULT)
  val (animationSpeed, onAnimationSpeedChange) =
    rememberPreference(AnimationSpeedScaleKey, defaultValue = 1.0f)
  val (reduceMotion, onReduceMotionChange) =
    rememberPreference(ReduceMotionKey, defaultValue = false)

  val (wavyPlayPause, onWavyPlayPauseChange) =
    rememberPreference(WavyPlayPauseKey, defaultValue = true)
  val (rotatingThumbnail, onRotatingThumbnailChange) =
    rememberPreference(RotatingThumbnailKey, defaultValue = false)
  val (canvasThumbnailAnimation, onCanvasThumbnailAnimationChange) =
    rememberPreference(CanvasThumbnailAnimationKey, defaultValue = false)

  val previewConfig =
    remember(animationStyle, animationSpeed, reduceMotion) {
      AppAnimationConfig(
        style = animationStyle,
        speedScale = animationSpeed,
        reduceMotion = reduceMotion,
      )
    }

  var previewStep by remember { mutableIntStateOf(0) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Animations & Motion") },
        navigationIcon = {
          IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
            Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = null)
          }
        },
        scrollBehavior = scrollBehavior,
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .windowInsetsPadding(
            LocalPlayerAwareWindowInsets.current.only(
              WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
            ),
          )
          .verticalScroll(scrollState)
          .padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Spacer(Modifier.height(4.dp))

      // Interactive Transition Preview Card
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Transition Preview",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text =
                  if (previewConfig.isOff) "Instant (0ms)"
                  else "${animationStyle.displayName()} · ${((animationSpeed * 100f).roundToInt() / 100f)}x",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            FilledTonalButton(onClick = { previewStep++ }) { Text("Preview") }
          }

          Box(
            modifier =
              Modifier.fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
          ) {
            AnimatedContent(
              targetState = previewStep % 2,
              transitionSpec = {
                previewConfig.enterTransition(forward = targetState == 1) togetherWith
                  previewConfig.exitTransition(forward = targetState == 1)
              },
              label = "AnimationPreview",
            ) { state ->
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
              ) {
                Icon(
                  painter =
                    painterResource(if (state == 0) R.drawable.music_note else R.drawable.queue_music),
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(22.dp),
                )
                Text(
                  text = if (state == 0) "Now Playing Motion" else "Library Screen Motion",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }

      // Animation Speed & Reduce Motion
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Animation Speed",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = { onAnimationSpeedChange(1.0f) }) { Text("Reset 1.0x") }
          }
          val speedLabel =
            when {
              animationSpeed >= 1.75f -> "Ultra Fast (${(animationSpeed * 10).roundToInt() / 10f}x)"
              animationSpeed >= 1.25f -> "Fast (${(animationSpeed * 10).roundToInt() / 10f}x)"
              animationSpeed <= 0.65f -> "Relaxed (${(animationSpeed * 10).roundToInt() / 10f}x)"
              else -> "Normal (${(animationSpeed * 10).roundToInt() / 10f}x)"
            }
          Text(
            text = speedLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
          Slider(
            value = animationSpeed,
            onValueChange = { onAnimationSpeedChange((it * 20f).roundToInt() / 20f) },
            valueRange = 0.5f..2.0f,
            steps = 5,
            enabled = animationStyle != AppAnimationStyle.OFF,
          )
        }
      }

      Material3SettingsGroup(
        scrollState = scrollState,
        title = "Transition Style",
        items =
          AppAnimationStyle.entries.map { option ->
            Material3SettingsItem(
              title = { Text(option.displayName()) },
              description = { Text(option.description()) },
              trailingContent = {
                RadioButton(
                  selected = animationStyle == option,
                  onClick = { onAnimationStyleChange(option) },
                )
              },
              onClick = { onAnimationStyleChange(option) },
            )
          },
      )

      Material3SettingsGroup(
        scrollState = scrollState,
        title = "Performance & Player Motion",
        items =
          listOf(
            Material3SettingsItem(
              icon = painterResource(R.drawable.speed),
              title = { Text("Reduce motion") },
              description = {
                Text(
                  "Reduces continuous background glow and transitions for smoother battery life on Android 8+",
                )
              },
              trailingContent = {
                Switch(
                  checked = reduceMotion,
                  onCheckedChange = onReduceMotionChange,
                  thumbContent = {
                    Icon(
                      painter =
                        painterResource(if (reduceMotion) R.drawable.check else R.drawable.close),
                      contentDescription = null,
                      modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                  },
                )
              },
              onClick = { onReduceMotionChange(!reduceMotion) },
            ),
            Material3SettingsItem(
              icon = painterResource(R.drawable.play),
              title = { Text(stringResource(R.string.wavy_play_pause)) },
              description = { Text(stringResource(R.string.wavy_play_pause_desc)) },
              trailingContent = {
                Switch(
                  checked = wavyPlayPause,
                  onCheckedChange = onWavyPlayPauseChange,
                  thumbContent = {
                    Icon(
                      painter =
                        painterResource(if (wavyPlayPause) R.drawable.check else R.drawable.close),
                      contentDescription = null,
                      modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                  },
                )
              },
              onClick = { onWavyPlayPauseChange(!wavyPlayPause) },
            ),
            Material3SettingsItem(
              icon = painterResource(R.drawable.image),
              title = { Text(stringResource(R.string.rotating_thumbnail)) },
              description = { Text(stringResource(R.string.rotating_thumbnail_desc)) },
              trailingContent = {
                Switch(
                  checked = rotatingThumbnail,
                  onCheckedChange = onRotatingThumbnailChange,
                  thumbContent = {
                    Icon(
                      painter =
                        painterResource(
                          if (rotatingThumbnail) R.drawable.check else R.drawable.close,
                        ),
                      contentDescription = null,
                      modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                  },
                )
              },
              onClick = { onRotatingThumbnailChange(!rotatingThumbnail) },
            ),
            Material3SettingsItem(
              icon = painterResource(R.drawable.ic_canvas),
              title = { Text(stringResource(R.string.echomusic_canvas)) },
              description = { Text(stringResource(R.string.echomusic_canvas_desc)) },
              trailingContent = {
                Switch(
                  checked = canvasThumbnailAnimation,
                  onCheckedChange = onCanvasThumbnailAnimationChange,
                  thumbContent = {
                    Icon(
                      painter =
                        painterResource(
                          if (canvasThumbnailAnimation) R.drawable.check else R.drawable.close,
                        ),
                      contentDescription = null,
                      modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                  },
                )
              },
              onClick = { onCanvasThumbnailAnimationChange(!canvasThumbnailAnimation) },
            ),
          ),
      )

      Spacer(Modifier.height(16.dp))
    }
  }
}

private fun AppAnimationStyle.displayName(): String =
  when (this) {
    AppAnimationStyle.DEFAULT -> "Default"
    AppAnimationStyle.SMOOTH -> "Smooth"
    AppAnimationStyle.SNAPPY -> "Snappy"
    AppAnimationStyle.MINIMAL -> "Minimal Fade"
    AppAnimationStyle.OFF -> "Off (Instant)"
  }

private fun AppAnimationStyle.description(): String =
  when (this) {
    AppAnimationStyle.DEFAULT -> "Balanced Thursday slide and fade motion"
    AppAnimationStyle.SMOOTH -> "Soft full glide transitions between screens"
    AppAnimationStyle.SNAPPY -> "Quick responsive transitions with subtle scale"
    AppAnimationStyle.MINIMAL -> "Gentle fade-only transitions"
    AppAnimationStyle.OFF -> "Disable screen transition animations"
  }
