package echo.music.iad1tya.ui.screens.settings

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.*
import echo.music.iad1tya.ui.component.ColorPickerDialog
import echo.music.iad1tya.ui.component.DefaultDialog
import echo.music.iad1tya.ui.component.GlassEffectConfig
import echo.music.iad1tya.ui.component.IconButton as AppIconButton
import echo.music.iad1tya.ui.component.LocalAppBackdrop
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.component.backdrop.backdrops.layerBackdrop
import echo.music.iad1tya.ui.component.backdrop.backdrops.rememberLayerBackdrop
import echo.music.iad1tya.ui.component.isGlassSupported
import echo.music.iad1tya.ui.component.liquidGlass
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassEffectSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val (globalEnabled, onGlobalEnabledChange) =
    rememberPreference(LiquidGlassGlobalEnabledKey, defaultValue = true)
  val (vibrancy, onVibrancyChange) = rememberPreference(LiquidGlassVibrancyKey, defaultValue = 1.35f)
  val (blurRadius, onBlurRadiusChange) =
    rememberPreference(LiquidGlassBlurRadiusKey, defaultValue = 20f)
  val (lensHeight, onLensHeightChange) =
    rememberPreference(LiquidGlassLensHeightKey, defaultValue = 0.55f)
  val (lensAmount, onLensAmountChange) =
    rememberPreference(LiquidGlassLensAmountKey, defaultValue = 0.50f)
  val (chromaticAberration, onChromaticAberrationChange) =
    rememberPreference(LiquidGlassChromaticAberrationKey, defaultValue = true)
  val (depthEffect, onDepthEffectChange) =
    rememberPreference(LiquidGlassDepthEffectKey, defaultValue = true)
  // 0 marks the theme-adaptive default tint (see MainActivity); the picker then
  // shows the color the current theme resolves to.
  val (surfaceTintColorInt, onSurfaceTintColorChange) =
    rememberPreference(LiquidGlassSurfaceTintColorKey, defaultValue = 0)
  val adaptiveTintColor =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
      Color(0xFFFAFAFA)
    } else {
      Color(0xFF121212)
    }
  val surfaceTintColor =
    if (surfaceTintColorInt == 0) {
      adaptiveTintColor
    } else {
      Color(surfaceTintColorInt)
    }
  val (surfaceOpacity, onSurfaceOpacityChange) =
    rememberPreference(LiquidGlassSurfaceOpacityKey, defaultValue = 0.28f)
  val (textColorInt, onTextColorChange) =
    rememberPreference(LiquidGlassTextColorKey, defaultValue = 0)
  val adaptiveTextColor =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
      Color.Black
    } else {
      Color.White
    }
  val textColor = if (textColorInt == 0) adaptiveTextColor else Color(textColorInt)
  val (playerEnabled, onPlayerEnabledChange) =
    rememberPreference(LiquidGlassPlayerEnabledKey, defaultValue = true)
  val (miniPlayerEnabled, onMiniPlayerEnabledChange) =
    rememberPreference(LiquidGlassMiniPlayerEnabledKey, defaultValue = true)
  val (navBarEnabled, onNavBarEnabledChange) =
    rememberPreference(LiquidGlassNavBarEnabledKey, defaultValue = true)
  val (useFloatingNavBar, onUseFloatingNavBarChange) =
    rememberPreference(UseFloatingNavBarKey, defaultValue = true)
  val (collapseNavBarOnScroll, onCollapseNavBarOnScrollChange) =
    rememberPreference(CollapseNavBarOnScrollKey, defaultValue = true)

  var showVibrancyDialog by rememberSaveable { mutableStateOf(false) }
  var showBlurRadiusDialog by rememberSaveable { mutableStateOf(false) }
  var showLensHeightDialog by rememberSaveable { mutableStateOf(false) }
  var showLensAmountDialog by rememberSaveable { mutableStateOf(false) }
  var showSurfaceOpacityDialog by rememberSaveable { mutableStateOf(false) }
  var showSurfaceTintDialog by rememberSaveable { mutableStateOf(false) }
  var showTextColorDialog by rememberSaveable { mutableStateOf(false) }

  val basePreviewConfig =
    GlassEffectConfig(
      globalEnabled = true,
      vibrancy = vibrancy,
      blurRadius = blurRadius,
      lensHeight = lensHeight,
      lensAmount = lensAmount,
      chromaticAberration = chromaticAberration,
      depthEffect = depthEffect,
      surfaceTintColor = if (surfaceTintColorInt == 0) Color.Unspecified else Color(surfaceTintColorInt),
      surfaceOpacity = surfaceOpacity,
      textColor = if (textColorInt == 0) Color.Unspecified else Color(textColorInt),
      playerEnabled = playerEnabled,
      miniPlayerEnabled = miniPlayerEnabled,
      navBarEnabled = navBarEnabled,
    )

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    LiquidGlassPreviewCard(
      config = basePreviewConfig,
      fallbackTint = surfaceTintColor,
      fallbackText = textColor,
      modifier = Modifier.fillMaxWidth(),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.liquid_glass),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.check),
            title = { Text(stringResource(R.string.liquid_glass_global_enabled)) },
            description = { Text(stringResource(R.string.liquid_glass_performance_warning)) },
            trailingContent = {
              Switch(
                checked = globalEnabled,
                onCheckedChange = onGlobalEnabledChange,
                enabled = true,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (globalEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onGlobalEnabledChange(!globalEnabled) },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.nav_bar_style),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.nav_bar),
            title = { Text(stringResource(R.string.floating_nav_bar)) },
            description = { Text(stringResource(R.string.floating_nav_bar_desc)) },
            trailingContent = {
              Switch(
                checked = useFloatingNavBar,
                onCheckedChange = onUseFloatingNavBarChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (useFloatingNavBar) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onUseFloatingNavBarChange(!useFloatingNavBar) },
          ),
          // Only the default bar collapses this way; the floating bar has its own shrink.
          Material3SettingsItem(
            icon = painterResource(R.drawable.nav_bar),
            title = { Text(stringResource(R.string.collapse_nav_bar_on_scroll)) },
            description = { Text(stringResource(R.string.collapse_nav_bar_on_scroll_desc)) },
            trailingContent = {
              Switch(
                checked = collapseNavBarOnScroll,
                onCheckedChange = onCollapseNavBarOnScrollChange,
                enabled = !useFloatingNavBar,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (collapseNavBarOnScroll) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = {
              if (!useFloatingNavBar) onCollapseNavBarOnScrollChange(!collapseNavBarOnScroll)
            },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.liquid_glass_effects),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_vibrancy)) },
            description = { Text(stringResource(R.string.liquid_glass_vibrancy_desc)) },
            onClick = { showVibrancyDialog = true },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_blur_radius)) },
            description = { Text(stringResource(R.string.liquid_glass_blur_radius_desc)) },
            onClick = { showBlurRadiusDialog = true },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_lens_height)) },
            description = { Text(stringResource(R.string.liquid_glass_lens_height_desc)) },
            onClick = { showLensHeightDialog = true },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_lens_amount)) },
            description = { Text(stringResource(R.string.liquid_glass_lens_amount_desc)) },
            onClick = { showLensAmountDialog = true },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_chromatic_aberration)) },
            description = { Text(stringResource(R.string.liquid_glass_chromatic_aberration_desc)) },
            trailingContent = {
              Switch(
                checked = chromaticAberration,
                onCheckedChange = onChromaticAberrationChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (chromaticAberration) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onChromaticAberrationChange(!chromaticAberration) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_depth_effect)) },
            description = { Text(stringResource(R.string.liquid_glass_depth_effect_desc)) },
            trailingContent = {
              Switch(
                checked = depthEffect,
                onCheckedChange = onDepthEffectChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(id = if (depthEffect) R.drawable.check else R.drawable.close),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onDepthEffectChange(!depthEffect) },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.liquid_glass_appearance),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.contrast),
            title = { Text(stringResource(R.string.liquid_glass_surface_tint)) },
            description = { Text(stringResource(R.string.liquid_glass_surface_tint_desc)) },
            onClick = { showSurfaceTintDialog = true },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_surface_opacity)) },
            description = { Text(stringResource(R.string.liquid_glass_surface_opacity_desc)) },
            onClick = { showSurfaceOpacityDialog = true },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.ic_text_color),
            title = { Text(stringResource(R.string.liquid_glass_text_color)) },
            description = { Text(stringResource(R.string.liquid_glass_text_color_desc)) },
            onClick = { showTextColorDialog = true },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.liquid_glass_per_component),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.drag_handle),
            title = { Text(stringResource(R.string.liquid_glass_player)) },
            description = { Text(stringResource(R.string.liquid_glass_player_desc)) },
            trailingContent = {
              Switch(
                checked = playerEnabled,
                onCheckedChange = onPlayerEnabledChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (playerEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onPlayerEnabledChange(!playerEnabled) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.drag_handle),
            title = { Text(stringResource(R.string.liquid_glass_mini_player)) },
            description = { Text(stringResource(R.string.liquid_glass_mini_player_desc)) },
            trailingContent = {
              Switch(
                checked = miniPlayerEnabled,
                onCheckedChange = onMiniPlayerEnabledChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (miniPlayerEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onMiniPlayerEnabledChange(!miniPlayerEnabled) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.nav_bar),
            title = { Text(stringResource(R.string.liquid_glass_nav_bar)) },
            description = { Text(stringResource(R.string.liquid_glass_nav_bar_desc)) },
            trailingContent = {
              Switch(
                checked = navBarEnabled,
                onCheckedChange = onNavBarEnabledChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (navBarEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onNavBarEnabledChange(!navBarEnabled) },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  if (showVibrancyDialog) {
    var tempValue by remember { mutableFloatStateOf(vibrancy) }
    DefaultDialog(
      onDismiss = {
        tempValue = vibrancy
        showVibrancyDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 1f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = vibrancy
            showVibrancyDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onVibrancyChange(tempValue)
            showVibrancyDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_vibrancy),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        LiquidGlassPreviewCard(
          config = basePreviewConfig.copy(vibrancy = tempValue),
          fallbackTint = surfaceTintColor,
          fallbackText = textColor,
          compact = true,
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        Slider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..2f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showBlurRadiusDialog) {
    var tempValue by remember { mutableFloatStateOf(blurRadius) }
    DefaultDialog(
      onDismiss = {
        tempValue = blurRadius
        showBlurRadiusDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 8f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = blurRadius
            showBlurRadiusDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onBlurRadiusChange(tempValue)
            showBlurRadiusDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_blur_radius),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        LiquidGlassPreviewCard(
          config = basePreviewConfig.copy(blurRadius = tempValue),
          fallbackTint = surfaceTintColor,
          fallbackText = textColor,
          compact = true,
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        Text(
          text = "%.0f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        Slider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..100f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showLensHeightDialog) {
    var tempValue by remember { mutableFloatStateOf(lensHeight) }
    DefaultDialog(
      onDismiss = {
        tempValue = lensHeight
        showLensHeightDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 0.5f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = lensHeight
            showLensHeightDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onLensHeightChange(tempValue)
            showLensHeightDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_lens_height),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        LiquidGlassPreviewCard(
          config = basePreviewConfig.copy(lensHeight = tempValue),
          fallbackTint = surfaceTintColor,
          fallbackText = textColor,
          compact = true,
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        Slider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..1f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showLensAmountDialog) {
    var tempValue by remember { mutableFloatStateOf(lensAmount) }
    DefaultDialog(
      onDismiss = {
        tempValue = lensAmount
        showLensAmountDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 0.5f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = lensAmount
            showLensAmountDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onLensAmountChange(tempValue)
            showLensAmountDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_lens_amount),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        LiquidGlassPreviewCard(
          config = basePreviewConfig.copy(lensAmount = tempValue),
          fallbackTint = surfaceTintColor,
          fallbackText = textColor,
          compact = true,
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        Slider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..1f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showSurfaceOpacityDialog) {
    var tempValue by remember { mutableFloatStateOf(surfaceOpacity) }
    DefaultDialog(
      onDismiss = {
        tempValue = surfaceOpacity
        showSurfaceOpacityDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 0.4f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = surfaceOpacity
            showSurfaceOpacityDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onSurfaceOpacityChange(tempValue)
            showSurfaceOpacityDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_surface_opacity),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        LiquidGlassPreviewCard(
          config = basePreviewConfig.copy(surfaceOpacity = tempValue),
          fallbackTint = surfaceTintColor,
          fallbackText = textColor,
          compact = true,
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 12.dp),
        )
        Slider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..1f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showSurfaceTintDialog) {
    ColorPickerDialog(
      initialColor = surfaceTintColor,
      title = stringResource(R.string.liquid_glass_surface_tint),
      onDismiss = { showSurfaceTintDialog = false },
      onConfirm = { color ->
        onSurfaceTintColorChange(color.toArgb())
        showSurfaceTintDialog = false
      },
      // Reset restores the theme-adaptive default rather than a fixed color.
      onReset = {
        onSurfaceTintColorChange(0)
        showSurfaceTintDialog = false
      },
    )
  }

  if (showTextColorDialog) {
    ColorPickerDialog(
      initialColor = textColor,
      title = stringResource(R.string.liquid_glass_text_color),
      onDismiss = { showTextColorDialog = false },
      onConfirm = { color ->
        onTextColorChange(color.toArgb())
        showTextColorDialog = false
      },
      onReset = {
        onTextColorChange(0)
        showTextColorDialog = false
      },
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.liquid_glass_settings)) },
    navigationIcon = {
      AppIconButton(
        onClick = navController::navigateUp,
        onLongClick = navController::backToMain,
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )
}

@Composable
private fun LiquidGlassPreviewCard(
  config: GlassEffectConfig,
  fallbackTint: Color,
  fallbackText: Color,
  compact: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val cardHeight = if (compact) 118.dp else 164.dp
  val pillShape = RoundedCornerShape(28.dp)
  val cardShape = RoundedCornerShape(24.dp)
  val previewBackdrop = rememberLayerBackdrop()
  val glassSupported = isGlassSupported()

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(
      modifier = Modifier.fillMaxWidth().height(cardHeight).clip(cardShape),
      contentAlignment = Alignment.Center,
    ) {
      // Colorful backdrop layer sampled directly by the Liquid Glass pill.
      Box(
        modifier =
          Modifier.fillMaxSize()
            .layerBackdrop(previewBackdrop)
            .background(
              Brush.linearGradient(
                colors =
                  listOf(
                    Color(0xFFFF5F6D),
                    Color(0xFF845EC2),
                    Color(0xFF00C9A7),
                    Color(0xFFFFC75F),
                  ),
              ),
            ),
      ) {
        Box(
          modifier =
            Modifier.size(if (compact) 84.dp else 120.dp)
              .align(Alignment.TopStart)
              .offset(x = (-18).dp, y = (-18).dp)
              .clip(CircleShape)
              .background(Color(0xFFFFE66D).copy(alpha = 0.85f)),
        )
        Box(
          modifier =
            Modifier.size(if (compact) 76.dp else 110.dp)
              .align(Alignment.BottomEnd)
              .offset(x = 16.dp, y = 20.dp)
              .clip(CircleShape)
              .background(Color(0xFF4ECDC4).copy(alpha = 0.9f)),
        )
        Text(
          text = "THURSDAY  •  MUSIC",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.ExtraBold,
          color = Color.White.copy(alpha = 0.65f),
          modifier = Modifier.align(Alignment.TopCenter).padding(top = if (compact) 8.dp else 14.dp),
        )
      }

      CompositionLocalProvider(LocalAppBackdrop provides previewBackdrop) {
        val glassModifier =
          if (glassSupported) {
            Modifier.liquidGlass(
              config = config,
              shape = pillShape,
              applyEdgeEffects = true,
            )
          } else {
            Modifier.clip(pillShape).background(fallbackTint.copy(alpha = config.surfaceOpacity))
          }

        Row(
          modifier =
            Modifier.padding(horizontal = 18.dp)
              .fillMaxWidth()
              .then(glassModifier)
              .padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(if (compact) 34.dp else 42.dp)
                .clip(CircleShape)
                .background(fallbackText.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              painter = painterResource(R.drawable.music_note),
              contentDescription = null,
              tint = fallbackText,
              modifier = Modifier.size(if (compact) 18.dp else 22.dp),
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Live Glass Preview",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = fallbackText,
              maxLines = 1,
            )
            Text(
              text =
                "Vib ${"%.1f".format(config.vibrancy)} · Blur ${"%.0f".format(config.blurRadius)} · Op ${"%.2f".format(config.surfaceOpacity)}",
              style = MaterialTheme.typography.bodySmall,
              color = fallbackText.copy(alpha = 0.8f),
              maxLines = 1,
            )
          }
          Icon(
            painter = painterResource(R.drawable.play),
            contentDescription = null,
            tint = fallbackText,
            modifier = Modifier.size(22.dp),
          )
        }
      }
    }

    if (!compact && !glassSupported) {
      Text(
        text = "Blur & lens refraction require Android 12+ (API 31); showing tint/opacity preview.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
      )
    }
  }
}
