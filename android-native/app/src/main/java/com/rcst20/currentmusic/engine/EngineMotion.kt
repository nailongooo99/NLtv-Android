package com.rcst20.currentmusic.engine

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Global reduced-motion flag synchronized with system animation scale. */
internal val LocalReducedMotion = staticCompositionLocalOf { false }

internal object EngineMotion {
    const val MotionRate = 0.8f
    const val DurationTab = 380
    const val DurationStandard = 420
    const val DurationSpatial = 460
    const val DurationLong = 500

    /** Smooth deceleration curve matching cubic-bezier(0.16, 1, 0.3, 1). */
    val SmoothDecelEasing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    fun <T> decelTween(
        durationMs: Int = DurationStandard,
        reduced: Boolean = false
    ): FiniteAnimationSpec<T> = if (reduced) snap() else tween(durationMillis = (durationMs / MotionRate).toInt(), easing = SmoothDecelEasing)

    fun <T> microSpring(
        reduced: Boolean = false,
        stiffness: Float = 420f,
        dampingRatio: Float = 0.84f
    ): FiniteAnimationSpec<T> = if (reduced) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness * MotionRate * MotionRate)

    fun <T> tactileSpring(reduced: Boolean = false): FiniteAnimationSpec<T> =
        microSpring(reduced = reduced, stiffness = 480f, dampingRatio = 0.82f)

    fun modeTransition(forward: Boolean, reduced: Boolean): ContentTransform {
        if (reduced) return EnterTransition.None togetherWith ExitTransition.None
        val dir = if (forward) 1 else -1
        return (slideInHorizontally(decelTween(DurationStandard)) { dir * (it / 14) } +
            scaleIn(initialScale = 0.97f, animationSpec = decelTween(DurationStandard)) +
            fadeIn(decelTween(DurationStandard))) togetherWith
            (slideOutHorizontally(decelTween(DurationTab)) { -dir * (it / 18) } +
                scaleOut(targetScale = 0.985f, animationSpec = decelTween(DurationTab)) +
                fadeOut(decelTween(DurationTab)))
    }

    fun tabTransition(direction: Int, reduced: Boolean): ContentTransform {
        if (reduced) return EnterTransition.None togetherWith ExitTransition.None
        val sign = if (direction >= 0) 1 else -1
        return (slideInHorizontally(decelTween(DurationTab)) { sign * (it / 18) } +
            fadeIn(decelTween(DurationTab))) togetherWith
            (slideOutHorizontally(decelTween(DurationTab)) { -sign * (it / 22) } +
                fadeOut(decelTween(DurationTab)))
    }

    fun pageTransition(enteringSubpage: Boolean, reduced: Boolean): ContentTransform {
        if (reduced) return EnterTransition.None togetherWith ExitTransition.None
        return if (enteringSubpage) {
            (slideInHorizontally(decelTween(DurationStandard)) { it / 10 } +
                scaleIn(initialScale = 0.975f, animationSpec = decelTween(DurationStandard)) +
                fadeIn(decelTween(DurationStandard))) togetherWith
                (slideOutHorizontally(decelTween(DurationTab)) { -it / 16 } +
                    scaleOut(targetScale = 0.975f, animationSpec = decelTween(DurationTab)) +
                    fadeOut(decelTween(DurationTab)))
        } else {
            (slideInHorizontally(decelTween(DurationStandard)) { -it / 14 } +
                scaleIn(initialScale = 0.975f, animationSpec = decelTween(DurationStandard)) +
                fadeIn(decelTween(DurationStandard))) togetherWith
                (slideOutHorizontally(decelTween(DurationTab)) { it / 10 } +
                    scaleOut(targetScale = 0.98f, animationSpec = decelTween(DurationTab)) +
                    fadeOut(decelTween(DurationTab)))
        }
    }

    fun floatingBarEnter(reduced: Boolean): EnterTransition =
        if (reduced) EnterTransition.None
        else slideInVertically(decelTween(400)) { it / 2 } +
            scaleIn(initialScale = 0.95f, animationSpec = decelTween(400)) +
            fadeIn(decelTween(400))

    fun floatingBarExit(reduced: Boolean): ExitTransition =
        if (reduced) ExitTransition.None
        else slideOutVertically(decelTween(DurationTab)) { it / 2 } +
            scaleOut(targetScale = 0.96f, animationSpec = decelTween(DurationTab)) +
            fadeOut(decelTween(DurationTab))

    fun overlayEnter(reduced: Boolean): EnterTransition =
        if (reduced) EnterTransition.None else fadeIn(decelTween(DurationTab))

    fun overlayExit(reduced: Boolean): ExitTransition =
        if (reduced) ExitTransition.None else fadeOut(decelTween(DurationTab))
}

internal fun isSystemReducedMotion(context: Context): Boolean {
    if (!ValueAnimator.areAnimatorsEnabled()) return true
    return runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)
}

@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduced by remember(context) { mutableStateOf(isSystemReducedMotion(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reduced = isSystemReducedMotion(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reduced
}

/** Visible two-layer keyboard/D-pad focus ring that does not alter touch layout or focus order. */
@Composable
internal fun Modifier.engineFocusRing(
    shape: Shape = RoundedCornerShape(14.dp),
    focused: Boolean? = null,
    ringColor: Color = MaterialTheme.colorScheme.primary
): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    val contrastColor = MaterialTheme.colorScheme.background.copy(alpha = 0.85f)
    var trackedFocus by remember { mutableStateOf(false) }
    val active = focused ?: trackedFocus
    val focusTracker = if (focused == null) Modifier.onFocusChanged { trackedFocus = it.isFocused } else Modifier
    return this.then(focusTracker).drawWithContent {
        drawContent()
        if (active) {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(outline = outline, color = contrastColor, style = Stroke(width = 3.5.dp.toPx()))
            drawOutline(outline = outline, color = ringColor, style = Stroke(width = 2.dp.toPx()))
        }
    }
}
