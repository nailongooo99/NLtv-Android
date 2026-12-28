package com.rcst20.currentmusic.engine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.ScrollBehavior
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.basic.TopAppBarDefaults
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.TopAppBarGlow
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController

/** Navigation and explicitly adapted COUI controls share the Material 3 theme and one glow. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CtLargePageBar(
    title: String,
    scrollBehavior: ScrollBehavior? = null,
    defaultWindowInsetsPadding: Boolean = true,
    backdrop: LayerBackdrop? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: (@Composable () -> Unit)? = null,
    minimumBodyHeight: Dp = 64.dp,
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
    // The category controls keep their Material 3 indication, selection and overscroll
    // even though they are drawn in COUI's official pinned bottomContent slot.
    val pageIndication = LocalIndication.current
    val pageOverscroll = LocalOverscrollFactory.current
    val pageSelection = LocalTextSelectionColors.current
    COUITheme(controller = controller) {
        TopAppBar(title = title, largeTitle = title, scrollBehavior = scrollBehavior,
            color = if (glow != null) Color.Transparent else colors.background,
            titleColor = colors.onBackground, largeTitleColor = colors.onBackground,
            showDivider = glow == null,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            glow = glow, navigationIcon = navigationIcon, actions = actions,
            bottomContent = {
                if (bottomContent != null) {
                    CompositionLocalProvider(
                        LocalIndication provides pageIndication,
                        LocalOverscrollFactory provides pageOverscroll,
                        LocalTextSelectionColors provides pageSelection,
                    ) {
                        // COUI measures one continuous glow over the title + this entire slot.
                        // The slot stays transparent; only the foreground controls draw fills.
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            // Limit unusually tall filters on short windows/IME without reserving
                            // another inset or hiding them behind the navigation bar.
                            val titleRoom = (maxHeight - TopAppBarDefaults.ExpandedHeight)
                                .coerceAtLeast(0.dp)
                            val maxHeader = (titleRoom - minimumBodyHeight)
                                .coerceAtLeast(minOf(56.dp, titleRoom))
                            Column(Modifier.fillMaxWidth().heightIn(max = maxHeader)
                                .verticalScroll(rememberScrollState())) {
                                bottomContent()
                            }
                        }
                    }
                }
            })
    }
}
