package com.rcst20.currentmusic.engine

import android.graphics.RuntimeShader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.ScrollBehavior
import io.github.suqi8.coui.kmp.basic.rememberTopAppBarState
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.effect.MaterialBackdropSpec

/** Save the actual COUI state together with the destination's saveable list state. */
@Composable
internal fun rememberCtNavigationScrollBehavior(reducedMotion: Boolean): ScrollBehavior {
    val state = rememberTopAppBarState()
    return if (reducedMotion) {
        COUIScrollBehavior(state = state, snapAnimationSpec = null,
            flingAnimationSpec = null, followScroll = false)
    } else {
        COUIScrollBehavior(state = state)
    }
}

/** A page-scoped recording, created only while the window is visible and GPU blur is available. */
@Composable
private fun rememberCtPageBackdrop(background: Color): LayerBackdrop? {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var visible by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            visible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // A small one-time AGSL capability check, not a per-frame shader allocation.
    val shaderAvailable = remember(view) {
        runCatching {
            if (!isRuntimeShaderSupported()) false
            else {
                RuntimeShader("half4 main(float2 p) { return half4(1.0); }")
                true
            }
        }.getOrDefault(false)
    }
    return if (visible && shaderAvailable && view.isHardwareAccelerated) {
        rememberLayerBackdrop(backgroundColor = background)
    } else null
}

/** COUI's own capsule specs choose 25 raw px and the appropriate light/dark blending. */
@Composable
internal fun rememberCtMaterialBackdrop(backdrop: LayerBackdrop?): MaterialBackdropProvider? =
    remember(backdrop) {
        if (backdrop == null) null else object : MaterialBackdropProvider {
            override fun materialBackdrop(spec: MaterialBackdropSpec, shape: Shape): Modifier =
                Modifier.couiViewBlur(backdrop = backdrop, style = spec.toViewBlurStyle(), shape = shape)

            override fun animatedMaterialBackdrop(spec: () -> MaterialBackdropSpec, shape: Shape): Modifier =
                Modifier.couiViewBlur(backdrop = backdrop, style = { spec().toViewBlurStyle() }, shape = shape)
        }
    }

private fun MaterialBackdropSpec.toViewBlurStyle() = ViewBlurStyle(
    blurRadiusPx = blurRadiusPx, layer1 = layer1, mode1 = mode1,
    layer2 = layer2, mode2 = mode2,
)

/**
 * Layout slots for pages whose fixed controls are part of the Large top bar.
 * Both lambdas share the same page-owned state; only [body] is recorded into the backdrop.
 */
internal data class CtPageSlots(
    val header: @Composable () -> Unit,
    val body: @Composable () -> Unit,
)

/**
 * Material 3 scaffold with full-viewport page content. The only backdrop modifier is on
 * the content sibling, never on its consuming navigation bars or separate dialog windows.
 * The real measured top/bottom bar heights are supplied to list contentPadding.
 */
@Composable
internal fun CtNavigationScaffold(
    scrollBehavior: ScrollBehavior,
    topBar: @Composable (LayerBackdrop?) -> Unit,
    bottomBar: (@Composable (LayerBackdrop?) -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val background = CtTheme.colorScheme.background
    val backdrop = rememberCtPageBackdrop(background)
    androidx.compose.material3.Scaffold(
        modifier = Modifier.fillMaxSize().imePadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            // COUI handles systemBars.Top itself; reserve only a cutout's additional height.
            .padding(WindowInsets.displayCutout.only(WindowInsetsSides.Top)
                .exclude(WindowInsets.systemBars.only(WindowInsetsSides.Top)).asPaddingValues())
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { topBar(backdrop) },
        bottomBar = { bottomBar?.invoke(backdrop) },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                    .background(background)
            ) {
                CompositionLocalProvider(LocalShellPadding provides padding, content = content)
            }
            // Existing detail-page playback CTA is also outside the recorded layer.
            overlay()
        }
    }
}
