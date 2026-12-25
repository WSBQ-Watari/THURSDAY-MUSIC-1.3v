package echo.music.iad1tya.ui.component

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import echo.music.iad1tya.constants.AppAnimationStyle
import kotlin.math.roundToInt

private val EmphasizedMotionEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Immutable
data class AppAnimationConfig(
  val style: AppAnimationStyle = AppAnimationStyle.DEFAULT,
  val speedScale: Float = 1.0f,
  val reduceMotion: Boolean = false,
) {
  val isOff: Boolean
    get() = style == AppAnimationStyle.OFF || speedScale <= 0f

  fun durationMs(baseMs: Int): Int {
    if (isOff) return 0
    val styleMultiplier =
      when (style) {
        AppAnimationStyle.DEFAULT -> 0.85f
        AppAnimationStyle.SMOOTH -> 1.0f
        AppAnimationStyle.SNAPPY -> 0.6f
        AppAnimationStyle.MINIMAL -> 0.55f
        AppAnimationStyle.OFF -> 0f
      }
    val safeSpeed = speedScale.coerceIn(0.25f, 3.0f)
    return ((baseMs * styleMultiplier) / safeSpeed).roundToInt().coerceIn(0, 1200)
  }

  fun enterTransition(forward: Boolean = true): EnterTransition {
    if (isOff) return EnterTransition.None
    if (reduceMotion || style == AppAnimationStyle.MINIMAL) {
      return fadeIn(tween(durationMs(220), easing = LinearOutSlowInEasing))
    }
    return when (style) {
      AppAnimationStyle.DEFAULT -> {
        val dur = durationMs(340)
        slideInHorizontally(animationSpec = tween(dur, easing = EmphasizedMotionEasing)) {
          if (forward) it / 8 else -it / 8
        } + fadeIn(tween(dur, easing = EmphasizedMotionEasing))
      }
      AppAnimationStyle.SMOOTH -> {
        val dur = durationMs(360)
        slideInHorizontally(animationSpec = tween(dur, easing = FastOutSlowInEasing)) {
          if (forward) it / 5 else -it / 5
        } + fadeIn(tween(dur, easing = FastOutSlowInEasing))
      }
      AppAnimationStyle.SNAPPY -> {
        val dur = durationMs(220)
        slideInHorizontally(animationSpec = tween(dur, easing = EmphasizedMotionEasing)) {
          if (forward) it / 10 else -it / 10
        } + scaleIn(initialScale = 0.985f, animationSpec = tween(dur)) + fadeIn(tween(dur))
      }
      AppAnimationStyle.MINIMAL,
      AppAnimationStyle.OFF -> fadeIn(tween(durationMs(180)))
    }
  }

  fun exitTransition(forward: Boolean = true): ExitTransition {
    if (isOff) return ExitTransition.None
    if (reduceMotion || style == AppAnimationStyle.MINIMAL) {
      return fadeOut(tween(durationMs(180), easing = LinearOutSlowInEasing))
    }
    return when (style) {
      AppAnimationStyle.DEFAULT -> {
        val dur = durationMs(340)
        slideOutHorizontally(animationSpec = tween(dur, easing = EmphasizedMotionEasing)) {
          if (forward) -it / 8 else it / 8
        } + fadeOut(tween(dur, easing = EmphasizedMotionEasing))
      }
      AppAnimationStyle.SMOOTH -> {
        val dur = durationMs(320)
        slideOutHorizontally(animationSpec = tween(dur, easing = FastOutSlowInEasing)) {
          if (forward) -it / 5 else it / 5
        } + fadeOut(tween(dur, easing = FastOutSlowInEasing))
      }
      AppAnimationStyle.SNAPPY -> {
        val dur = durationMs(200)
        slideOutHorizontally(animationSpec = tween(dur, easing = EmphasizedMotionEasing)) {
          if (forward) -it / 10 else it / 10
        } + scaleOut(targetScale = 0.985f, animationSpec = tween(dur)) + fadeOut(tween(dur))
      }
      AppAnimationStyle.MINIMAL,
      AppAnimationStyle.OFF -> fadeOut(tween(durationMs(160)))
    }
  }
}

val LocalAppAnimationConfig = staticCompositionLocalOf { AppAnimationConfig() }
