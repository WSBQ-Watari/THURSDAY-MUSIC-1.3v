package echo.music.iad1tya.ui.player

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import echo.music.dsp.audio.AudioEnergyMonitor
import echo.music.iad1tya.ui.component.backdrop.isRuntimeShaderSupported
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.isActive

/**
 * AGSL GPU domain-warped fluid mesh + volumetric studio lighting shader (Android 13 / API 33+).
 *
 * Adds:
 * - Organic 6-point liquid color advection driven by extracted cover palette
 * - Subtle ambient hue/temperature breathing so colors stay dynamically alive
 * - Sweeping dual volumetric spotlight / aurora beams reacting live to bass energy & beat pulse
 * - OLED anti-banding micro-grain
 */
private const val LIVING_MESH_AGSL =
  """
uniform float2 uResolution;
uniform float uTime;
uniform float uEnergy;
uniform float uPulse;
uniform half4 uC0;
uniform half4 uC1;
uniform half4 uC2;
uniform half4 uC3;
uniform half4 uC4;
uniform half4 uC5;

float hash21(float2 p) {
  p = fract(p * float2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}

half3 rotateHue(half3 color, float angle) {
  const half3 k = half3(0.57735, 0.57735, 0.57735);
  float c = cos(angle);
  float s = sin(angle);
  return color * half(c) + cross(k, color) * half(s) + k * dot(k, color) * half(1.0 - c);
}

half4 main(float2 fragCoord) {
  float2 uv = fragCoord / max(uResolution, float2(1.0));
  float t = uTime;

  // Domain warp for silky, liquid motion rather than rigid rotating circles.
  float2 warp = float2(
    sin(uv.y * 3.1 + t * 0.44) + cos(uv.x * 2.5 - t * 0.32),
    cos(uv.x * 2.8 - t * 0.38) + sin(uv.y * 2.7 + t * 0.30)
  ) * (0.14 + uEnergy * 0.055);
  float2 p = uv + warp;

  float2 p0 = float2(0.18 + 0.22 * sin(t * 0.31), 0.20 + 0.18 * cos(t * 0.27));
  float2 p1 = float2(0.82 + 0.18 * cos(t * 0.29 + 1.1), 0.22 + 0.20 * sin(t * 0.33 + 0.5));
  float2 p2 = float2(0.24 + 0.24 * sin(t * 0.23 + 2.3), 0.78 + 0.16 * cos(t * 0.37 + 1.7));
  float2 p3 = float2(0.80 + 0.18 * cos(t * 0.25 + 3.4), 0.74 + 0.20 * sin(t * 0.21 + 2.0));
  float2 p4 = float2(0.50 + 0.26 * sin(t * 0.19 + 4.1), 0.48 + 0.24 * cos(t * 0.24 + 3.1));
  float2 p5 = float2(0.52 + 0.20 * cos(t * 0.35 + 5.2), 0.12 + 0.14 * sin(t * 0.28 + 4.4));

  float falloff = 2.55 - uPulse * 0.55;
  float w0 = exp(-dot(p - p0, p - p0) * falloff);
  float w1 = exp(-dot(p - p1, p - p1) * falloff);
  float w2 = exp(-dot(p - p2, p - p2) * falloff);
  float w3 = exp(-dot(p - p3, p - p3) * falloff);
  float w4 = exp(-dot(p - p4, p - p4) * (falloff + 0.35));
  float w5 = exp(-dot(p - p5, p - p5) * (falloff + 0.2));

  float wSum = max(w0 + w1 + w2 + w3 + w4 + w5, 0.001);
  half3 col = (uC0.rgb * w0 + uC1.rgb * w1 + uC2.rgb * w2 + uC3.rgb * w3 + uC4.rgb * w4 + uC5.rgb * w5) / wSum;

  // Subtle ambient hue orbit (±0.18 rad) for living color-temperature shifts.
  col = rotateHue(col, 0.18 * sin(t * 0.22));

  // Sweeping dual volumetric spotlight / aurora beams synchronized to audio energy.
  float2 keyLight = float2(0.22 + 0.36 * sin(t * 0.27), 0.16 + 0.22 * cos(t * 0.21));
  float2 fillLight = float2(0.78 - 0.34 * cos(t * 0.24), 0.72 - 0.26 * sin(t * 0.19));
  float beamKey = exp(-dot(uv - keyLight, uv - keyLight) * (3.6 - uPulse * 0.9));
  float beamFill = exp(-dot(uv - fillLight, uv - fillLight) * (4.1 - uEnergy * 0.8));

  col += uC1.rgb * half(beamKey * (0.18 + uPulse * 0.26));
  col += uC3.rgb * half(beamFill * (0.14 + uEnergy * 0.20));

  // Soft stage-aurora curtain band across the upper half.
  float aurora = exp(-pow((uv.y - 0.30 - 0.10 * sin(uv.x * 3.8 + t * 0.55)) * 4.2, 2.0));
  col += mix(uC0.rgb, uC4.rgb, half(0.5 + 0.5 * sin(uv.x * 2.5 - t * 0.4))) * half(aurora * (0.09 + uPulse * 0.12));

  // Rich saturation boost + living vignette.
  float luma = dot(col, half3(0.299, 0.587, 0.114));
  col = mix(half3(luma), col, half(1.32 + uEnergy * 0.16));
  col *= half(0.74 + uPulse * 0.16);

  float vign = smoothstep(1.28, 0.16, length((uv - 0.5) * float2(1.05, 0.92)));
  col *= half(0.60 + 0.40 * vign);

  // Fine grain eliminates gradient banding on OLED screens.
  float grain = (hash21(fragCoord + fract(t) * 100.0) - 0.5) * 0.018;
  col = clamp(col + half3(grain), half3(0.02), half3(1.0));
  return half4(col, 1.0);
}
"""

@Composable
fun rememberIsLifecycleResumed(): Boolean {
  val lifecycleOwner = LocalLifecycleOwner.current
  var resumed by remember(lifecycleOwner) {
    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
  }
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> resumed = true
        Lifecycle.Event.ON_PAUSE,
        Lifecycle.Event.ON_STOP -> resumed = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  return resumed
}

@Composable
fun rememberAudioEnergy(enabled: Boolean): Pair<Float, Float> {
  var rms by remember { mutableFloatStateOf(0f) }
  var pulse by remember { mutableFloatStateOf(0f) }

  DisposableEffect(enabled) {
    if (enabled) AudioEnergyMonitor.acquireConsumer()
    onDispose { if (enabled) AudioEnergyMonitor.releaseConsumer() }
  }

  LaunchedEffect(enabled) {
    if (!enabled) {
      rms = 0f
      pulse = 0f
      return@LaunchedEffect
    }
    while (isActive) {
      withFrameNanos {
        val snap = AudioEnergyMonitor.latest
        rms += (snap.rms - rms) * 0.22f
        pulse += (snap.beatPulse - pulse) * 0.30f
      }
    }
  }
  return rms to pulse
}

@Composable
fun LivingMeshBackground(
  thumbnailUrl: String?,
  isPlaying: Boolean,
  animate: Boolean,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleResumed = rememberIsLifecycleResumed()
  var colors by remember(thumbnailUrl) {
    mutableStateOf(ArtworkPaletteCache.peek(thumbnailUrl) ?: ArtworkPaletteCache.DefaultPalette)
  }

  LaunchedEffect(thumbnailUrl) {
    colors = ArtworkPaletteCache.extract(context, thumbnailUrl)
  }

  val activeMotion = animate && lifecycleResumed
  val (energy, pulse) = rememberAudioEnergy(enabled = activeMotion && isPlaying)

  AnimatedContent(
    targetState = colors,
    transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(900)) },
    label = "livingMeshPalette",
    modifier = modifier,
  ) { paletteColors ->
    if (isRuntimeShaderSupported()) {
      LivingMeshShaderLayer(
        colors = paletteColors,
        animate = activeMotion,
        isPlaying = isPlaying,
        energy = energy,
        pulse = pulse,
      )
    } else {
      LivingMeshFallbackLayer(
        colors = paletteColors,
        animate = activeMotion,
        energy = energy,
        pulse = pulse,
      )
    }
  }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LivingMeshShaderLayer(
  colors: List<Color>,
  animate: Boolean,
  isPlaying: Boolean,
  energy: Float,
  pulse: Float,
) {
  val shader = remember { RuntimeShader(LIVING_MESH_AGSL) }
  var time by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(animate, isPlaying) {
    if (!animate) return@LaunchedEffect
    var lastNs = 0L
    while (isActive) {
      withFrameNanos { ns ->
        if (lastNs != 0L) {
          val dt = ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
          val speed = if (isPlaying) 1.0f + energy * 0.55f else 0.22f
          time += dt * speed
        }
        lastNs = ns
      }
    }
  }

  Canvas(modifier = Modifier.fillMaxSize()) {
    shader.setFloatUniform("uResolution", size.width, size.height)
    shader.setFloatUniform("uTime", time)
    shader.setFloatUniform("uEnergy", energy)
    shader.setFloatUniform("uPulse", pulse)
    val c = colors.ifEmpty { ArtworkPaletteCache.DefaultPalette }
    for (i in 0..5) {
      val col = c.getOrElse(i) { c.last() }
      shader.setFloatUniform("uC$i", col.red, col.green, col.blue, 1f)
    }
    drawRect(brush = ShaderBrush(shader))
  }
}

@Composable
private fun LivingMeshFallbackLayer(
  colors: List<Color>,
  animate: Boolean,
  energy: Float,
  pulse: Float,
) {
  val progress by
    if (animate) {
      rememberInfiniteTransition(label = "livingMeshFallback")
        .animateFloat(
          initialValue = 0f,
          targetValue = 1f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(20_000, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "meshProgress",
        )
    } else {
      remember { mutableFloatStateOf(0.25f) }
    }

  val safe = colors.ifEmpty { ArtworkPaletteCache.DefaultPalette }
  fun osc(min: Float, max: Float, phase: Float): Float {
    val v = sin(2f * PI.toFloat() * (progress + phase))
    return min + (max - min) * ((v + 1f) * 0.5f)
  }

  Box(
    modifier =
      Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val h = size.height
        val glowBoost = 0.55f + energy * 0.22f + pulse * 0.16f
        val b0 =
          Brush.radialGradient(
            colors = listOf(safe[0].copy(alpha = glowBoost), Color.Transparent),
            center = Offset(w * osc(0.05f, 0.85f, 0.00f), h * osc(0.05f, 0.45f, 0.09f)),
            radius = w * osc(0.85f, 1.45f, 0.12f),
          )
        val b1 =
          Brush.radialGradient(
            colors = listOf(safe[1 % safe.size].copy(alpha = glowBoost * 0.9f), Color.Transparent),
            center = Offset(w * osc(0.95f, 0.15f, 0.21f), h * osc(0.45f, 0.95f, 0.27f)),
            radius = w * osc(0.8f, 1.35f, 0.18f),
          )
        val b2 =
          Brush.radialGradient(
            colors = listOf(safe[2 % safe.size].copy(alpha = glowBoost * 0.85f), Color.Transparent),
            center = Offset(w * osc(0.2f, 0.8f, 0.34f), h * osc(0.8f, 0.2f, 0.39f)),
            radius = w * osc(0.75f, 1.4f, 0.31f),
          )
        // Moving volumetric spotlight beam fallback for API 8-32.
        val spot =
          Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.10f + pulse * 0.14f), Color.Transparent),
            center = Offset(w * osc(0.15f, 0.85f, 0.47f), h * osc(0.10f, 0.55f, 0.62f)),
            radius = w * 0.65f,
          )
        onDrawBehind {
          drawRect(Color(0xFF07070A))
          drawRect(b0)
          drawRect(b1)
          drawRect(b2)
          drawRect(spot, blendMode = BlendMode.Screen)
        }
      },
  )
}

/**
 * Procedural living cover container with:
 * - Ken Burns breathing parallax & beat-reactive swell
 * - Dual orbiting colored studio rim spotlights reacting live to bass/beat energy
 * - Prismatic chromatic glass sheen sweep
 * - Soft ambient bokeh particles tinted from the extracted album palette
 */
@Composable
fun LivingCoverArt(
  thumbnailUrl: String?,
  isPlaying: Boolean,
  animate: Boolean,
  isVideoCanvasActive: Boolean = false,
  accentColor: Color = Color.White,
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val lifecycleResumed = rememberIsLifecycleResumed()
  val active = animate && lifecycleResumed && !isVideoCanvasActive
  val (energy, pulse) = rememberAudioEnergy(enabled = active && isPlaying)

  val driftProgress by
    if (active && isPlaying) {
      rememberInfiniteTransition(label = "livingCoverDrift")
        .animateFloat(
          initialValue = 0f,
          targetValue = 1f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(18_000, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "driftProgress",
        )
    } else {
      remember { mutableFloatStateOf(0f) }
    }

  val sheenProgress by
    if (active && isPlaying) {
      rememberInfiniteTransition(label = "livingCoverSheen")
        .animateFloat(
          initialValue = -0.6f,
          targetValue = 1.6f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(8_500, easing = LinearEasing),
              repeatMode = RepeatMode.Restart,
            ),
          label = "sheenProgress",
        )
    } else {
      remember { mutableFloatStateOf(-0.6f) }
    }

  val palette = ArtworkPaletteCache.peek(thumbnailUrl)
  val keyTint = palette?.getOrNull(0) ?: accentColor
  val fillTint = palette?.getOrNull(1) ?: Color(0xFF8FD6FF)
  val auraTint = palette?.getOrNull(2) ?: Color(0xFFFFB2DC)

  Box(modifier = modifier) {
    Box(
      modifier =
        Modifier.fillMaxSize().graphicsLayer {
          if (active && isPlaying) {
            val angle = driftProgress * 2f * PI.toFloat()
            val baseBreath = 1.055f + 0.025f * sin(angle)
            val beatScale = pulse * 0.032f + energy * 0.014f
            scaleX = baseBreath + beatScale
            scaleY = baseBreath + beatScale
            translationX = sin(angle * 0.7f + 0.8f) * size.width * 0.016f
            translationY = cos(angle * 0.5f + 1.4f) * size.height * 0.018f
          }
        },
      content = content,
    )

    if (active && isPlaying) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val angle = driftProgress * 2f * PI.toFloat()

        // 1. Orbiting dual colored studio spotlights (warm key + cool fill).
        val keyCenter = Offset(w * (0.28f + 0.24f * cos(angle)), h * (0.22f + 0.20f * sin(angle)))
        val fillCenter =
          Offset(w * (0.72f - 0.26f * sin(angle * 0.9f)), h * (0.78f - 0.22f * cos(angle * 0.9f)))

        drawRect(
          brush =
            Brush.radialGradient(
              colors = listOf(keyTint.copy(alpha = 0.16f + pulse * 0.18f), Color.Transparent),
              center = keyCenter,
              radius = maxOf(w, h) * 0.65f,
            ),
          blendMode = BlendMode.Screen,
        )
        drawRect(
          brush =
            Brush.radialGradient(
              colors = listOf(fillTint.copy(alpha = 0.14f + energy * 0.16f), Color.Transparent),
              center = fillCenter,
              radius = maxOf(w, h) * 0.62f,
            ),
          blendMode = BlendMode.Screen,
        )

        // 2. Subtle chromatic prism light sweep.
        val sweepX = w * sheenProgress
        drawRect(
          brush =
            Brush.linearGradient(
              colors =
                listOf(
                  Color.Transparent,
                  fillTint.copy(alpha = 0.05f + energy * 0.03f),
                  Color.White.copy(alpha = 0.07f + pulse * 0.04f),
                  auraTint.copy(alpha = 0.05f + pulse * 0.03f),
                  Color.Transparent,
                ),
              start = Offset(sweepX - w * 0.28f, 0f),
              end = Offset(sweepX + w * 0.28f, h),
            ),
          blendMode = BlendMode.Screen,
        )

        // 3. Softly drifting luminous micro-particles tinted from cover palette.
        val particleCount = 12
        for (i in 0 until particleCount) {
          val seed = (i * 0.6180339f) % 1f
          val px = ((seed + sin(angle + i * 1.7f) * 0.06f) % 1f + 1f) % 1f
          val py = ((1f - ((driftProgress + seed * 1.3f) % 1f)) + 1f) % 1f
          val alpha =
            sin(py * PI.toFloat()).coerceIn(0f, 1f) * (0.14f + energy * 0.14f + pulse * 0.10f)
          val radius = (1.6f + (i % 3) * 1.35f) * (1f + pulse * 0.35f) * density
          val pColor = if (i % 3 == 0) keyTint else if (i % 3 == 1) fillTint else Color.White
          drawCircle(
            color = pColor.copy(alpha = alpha),
            radius = radius,
            center = Offset(px * w, py * h),
            blendMode = BlendMode.Plus,
          )
        }

        // 4. Beat-reactive edge rim bloom.
        if (pulse > 0.03f) {
          drawRect(
            brush =
              Brush.radialGradient(
                colors =
                  listOf(
                    Color.Transparent,
                    keyTint.copy(alpha = (pulse * 0.20f).coerceIn(0f, 0.24f)),
                  ),
                center = Offset(w * 0.5f, h * 0.48f),
                radius = maxOf(w, h) * 0.72f,
              ),
            blendMode = BlendMode.Screen,
          )
        }
      }
    }
  }
}
