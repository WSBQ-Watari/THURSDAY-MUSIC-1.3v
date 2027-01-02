/** vivimusic Project (C) 2026 Licensed under GPL-3.0 | See git history for contributors */
package echo.music.iad1tya.ui.component

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.ui.component.backdrop.Backdrop
import echo.music.iad1tya.ui.component.backdrop.drawBackdrop
import echo.music.iad1tya.ui.component.backdrop.effects.blur
import echo.music.iad1tya.ui.component.backdrop.effects.colorControls
import echo.music.iad1tya.ui.component.backdrop.effects.lens
import echo.music.iad1tya.ui.component.backdrop.highlight.Highlight
import echo.music.iad1tya.ui.component.backdrop.shadow.Shadow

/**
 * User-configurable parameters of the liquid glass effect, sourced from DataStore preferences in
 * [echo.music.iad1tya.MainActivity] and distributed through [LocalGlassEffectConfig].
 */
@Stable
data class GlassEffectConfig(
  val globalEnabled: Boolean = false,
  val vibrancy: Float = 1.25f,
  /** Blur in dp applied to glass pills. Slightly clearer than frosted plastic so motion bends through. */
  val blurRadius: Float = 10f,
  /** 0..1, mapped to 0..[LENS_MAX_DP] dp of lens refraction height. */
  val lensHeight: Float = 0.56f,
  /** 0..1, mapped to 0..[LENS_MAX_DP] dp of lens refraction amount. */
  val lensAmount: Float = 0.62f,
  val chromaticAberration: Boolean = true,
  val depthEffect: Boolean = true,
  /** [Color.Unspecified] means adaptive: light glass on light theme, dark on dark. */
  val surfaceTintColor: Color = Color.Unspecified,
  /** Kept translucent so live colored lighting behind the glass visibly refracts. */
  val surfaceOpacity: Float = 0.18f,
  val textColor: Color = Color.Unspecified,
  val playerEnabled: Boolean = true,
  val miniPlayerEnabled: Boolean = true,
  val navBarEnabled: Boolean = true,
) {
  fun isEnabledFor(component: GlassComponent): Boolean =
    globalEnabled &&
      when (component) {
        GlassComponent.PLAYER -> playerEnabled
        GlassComponent.MINI_PLAYER -> miniPlayerEnabled
        GlassComponent.NAV_BAR -> navBarEnabled
      }
}

enum class GlassComponent {
  PLAYER,
  MINI_PLAYER,
  NAV_BAR,
}

internal const val LENS_MAX_DP = 56f
internal const val PLAYER_BLUR_MULTIPLIER = 4f
internal const val MIN_GLASS_RESOLUTION_SCALE = 0.35f
internal const val MAX_GLASS_RESOLUTION_SCALE = 0.55f
internal const val FULL_QUALITY_BLUR_DP = 8f

fun glassResolutionScale(blurRadiusDp: Float): Float {
  val t = (blurRadiusDp / FULL_QUALITY_BLUR_DP).coerceIn(0f, 1f)
  return MAX_GLASS_RESOLUTION_SCALE - t * (MAX_GLASS_RESOLUTION_SCALE - MIN_GLASS_RESOLUTION_SCALE)
}

fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

fun glassSaturation(vibrancy: Float): Float = 1f + 0.55f * vibrancy.coerceIn(0f, 2f)

private val LiquidHighlight =
  Highlight(
    width = 1.25.dp,
    blurRadius = 0.75.dp,
    alpha = 0.95f,
  )

private val LiquidShadow =
  Shadow(
    radius = 28.dp,
    color = Color.Black.copy(alpha = 0.24f),
    alpha = 1f,
  )

val LocalGlassEffectConfig = staticCompositionLocalOf { GlassEffectConfig() }
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/**
 * Renders this composable as a realistic liquid glass surface sampling [LocalAppBackdrop].
 *
 * Combines:
 * - Adaptive vibrancy boosting so colors underneath stay rich instead of washed out
 * - Downscaled RenderEffect blur (API 31+)
 * - Real AGSL SDF lens refraction + chromatic dispersion (API 33+)
 * - Directional bevel Highlight + deeper ambient floating Shadow
 * - Translucent crystalline tint + diagonal Fresnel specular sheen + subtle chromatic edge rim
 *   (enhancing realism even on API 31–32 devices without RuntimeShader lens refraction).
 */
@Composable
fun Modifier.liquidGlass(
  config: GlassEffectConfig,
  shape: CornerBasedShape = RoundedCornerShape(0.dp),
  applyEdgeEffects: Boolean = true,
  blurRadiusDp: Float = config.blurRadius,
): Modifier {
  if (!isGlassSupported()) return this
  val backdrop = LocalAppBackdrop.current
  val density = LocalDensity.current
  val resolutionScale = glassResolutionScale(blurRadiusDp)
  val blurPx = with(density) { blurRadiusDp.dp.toPx() } * resolutionScale
  val saturation = glassSaturation(config.vibrancy)
  val lensHeightPx = with(density) { (config.lensHeight * LENS_MAX_DP).dp.toPx() } * resolutionScale
  val lensAmountPx = with(density) { (config.lensAmount * LENS_MAX_DP).dp.toPx() } * resolutionScale
  val isLightTheme = MaterialTheme.colorScheme.surface.luminance() > 0.5f

  val surfaceTintColor =
    if (config.surfaceTintColor.isSpecified) {
      config.surfaceTintColor
    } else if (isLightTheme) {
      Color(0xFFFFFFFF)
    } else {
      Color(0xFF0E1016)
    }

  // Keep pill glass clearer/less milky so refracted light & artwork show crisply inside.
  val effectiveOpacity =
    if (applyEdgeEffects) config.surfaceOpacity.coerceIn(0f, 0.28f) else config.surfaceOpacity

  val rimModifier =
    if (applyEdgeEffects) {
      Modifier.drawWithContent {
        drawContent()
        val maxR = size.minDimension / 2f
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val cornerPx =
          (if (isLtr) shape.topStart.toPx(size, this) else shape.topEnd.toPx(size, this))
            .coerceAtMost(maxR)
        val radius = CornerRadius(cornerPx, cornerPx)

        // Subtle inner top-edge optical specular crescent.
        val glossAlpha = if (isLightTheme) 0.26f else 0.16f
        drawRoundRect(
          brush =
            Brush.linearGradient(
              colors =
                listOf(
                  Color.White.copy(alpha = glossAlpha),
                  Color.White.copy(alpha = glossAlpha * 0.15f),
                  Color.Transparent,
                  Color.White.copy(alpha = if (isLightTheme) 0.08f else 0.05f),
                ),
              start = Offset.Zero,
              end = Offset(size.width * 0.7f, size.height),
            ),
          cornerRadius = radius,
          blendMode = BlendMode.Screen,
        )

        // Directional Fresnel glass bevel border (bright lit top-left -> soft chromatic bottom-right).
        val borderWidthPx = 1.dp.toPx()
        val borderBrush =
          Brush.linearGradient(
            colors =
              listOf(
                Color.White.copy(alpha = if (isLightTheme) 0.78f else 0.46f),
                Color.White.copy(alpha = if (isLightTheme) 0.18f else 0.10f),
                if (config.chromaticAberration) {
                  Color(0xFF9EE8FF).copy(alpha = if (isLightTheme) 0.22f else 0.16f)
                } else {
                  Color.White.copy(alpha = 0.08f)
                },
                if (config.chromaticAberration) {
                  Color(0xFFFFB5D8).copy(alpha = if (isLightTheme) 0.20f else 0.14f)
                } else {
                  Color.White.copy(alpha = 0.12f)
                },
                Color.White.copy(alpha = if (isLightTheme) 0.42f else 0.26f),
              ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
          )
        drawRoundRect(
          brush = borderBrush,
          cornerRadius = radius,
          style = Stroke(width = borderWidthPx),
        )
      }
    } else {
      Modifier
    }

  return drawBackdrop(
      backdrop = backdrop,
      shape = { shape },
      effects = {
        if (saturation != 1f) {
          colorControls(saturation = saturation)
        }
        if (blurPx > 0f) {
          blur(blurPx)
        }
        if (
          applyEdgeEffects &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (lensHeightPx > 0f || lensAmountPx > 0f)
        ) {
          lens(
            refractionHeight = lensHeightPx,
            refractionAmount = lensAmountPx,
            depthEffect = config.depthEffect,
            chromaticAberration = config.chromaticAberration,
          )
        }
      },
      highlight = if (applyEdgeEffects) ({ LiquidHighlight }) else null,
      shadow = if (applyEdgeEffects) ({ LiquidShadow }) else null,
      onDrawSurface = {
        if (effectiveOpacity > 0f) {
          drawRect(
            color = surfaceTintColor.copy(alpha = effectiveOpacity),
            size = size,
          )
        }
        if (applyEdgeEffects) {
          // Ultra-soft top-down depth gradient giving the surface a curved glass thickness.
          drawRect(
            brush =
              Brush.verticalGradient(
                colors =
                  listOf(
                    Color.White.copy(alpha = if (isLightTheme) 0.18f else 0.08f),
                    Color.Transparent,
                    Color.Black.copy(alpha = if (isLightTheme) 0.04f else 0.12f),
                  ),
              ),
            size = size,
          )
        }
      },
      backdropScale = resolutionScale,
    )
    .then(rimModifier)
}
