package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import io.github.suqi8.coui.kmp.basic.ScrollBehavior
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.TopAppBarGlow
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController

/** Only the two navigation surfaces use COUI; page content stays Material 3. */
@Composable
internal fun CtLargePageBar(
    title: String,
    scrollBehavior: ScrollBehavior? = null,
    defaultWindowInsetsPadding: Boolean = true,
    backdrop: LayerBackdrop? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = CtTheme.colorScheme
    val dark = colors.dark
    val controller = remember(dark) {
        ThemeController(colorSchemeMode = if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
    }
    val glow: (@Composable BoxScope.() -> Unit)? =
        if (backdrop != null && scrollBehavior != null) {
            {
                TopAppBarGlow(
                    backdrop = backdrop,
                    // COUI reads this during drawing; no separate scroll animation or state.
                    scrollOffsetPx = { scrollBehavior.state.glowScrollOffsetPx },
                    isDark = dark,
                    baseColor = colors.background,
                    darkGradientColor = colors.background,
                    enabled = true,
                )
            }
        } else null
    COUITheme(controller = controller) {
        TopAppBar(title = title, largeTitle = title, scrollBehavior = scrollBehavior,
            color = if (glow != null) Color.Transparent else colors.background,
            titleColor = colors.onBackground, largeTitleColor = colors.onBackground,
            showDivider = glow == null,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            glow = glow, navigationIcon = navigationIcon, actions = actions)
    }
}
