@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalShellPadding = staticCompositionLocalOf { PaddingValues(0.dp) }

@Composable
internal fun shellContentPadding(horizontal: Dp = 0.dp, extraTop: Dp = 0.dp, extraBottom: Dp = 16.dp): PaddingValues {
    val shell = LocalShellPadding.current
    return remember(shell, horizontal, extraTop, extraBottom) {
        ShellContentPadding(shell, horizontal, extraTop, extraBottom)
    }
}

/** Delegate reads to layout; Scaffold updates its measured padding without recomposing the page. */
@Stable
private class ShellContentPadding(
    private val shell: PaddingValues,
    private val horizontal: Dp,
    private val extraTop: Dp,
    private val extraBottom: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) =
        shell.calculateLeftPadding(layoutDirection) + horizontal
    override fun calculateRightPadding(layoutDirection: LayoutDirection) =
        shell.calculateRightPadding(layoutDirection) + horizontal
    override fun calculateTopPadding() = shell.calculateTopPadding() + extraTop
    override fun calculateBottomPadding() = shell.calculateBottomPadding() + extraBottom
}

/** Fixed controls remain reachable below the collapsing toolbar; their lists handle the tail. */
@Composable
internal fun shellTopPadding(): PaddingValues {
    val shell = LocalShellPadding.current
    return remember(shell) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateTopPadding() = shell.calculateTopPadding()
            override fun calculateBottomPadding() = 0.dp
        }
    }
}

@Composable
internal fun CtControlSurface(modifier: Modifier = Modifier, shape: Shape = CircleShape,
    content: @Composable BoxScope.() -> Unit) {
    Surface(modifier = modifier, shape = shape, color = CtTheme.colorScheme.surfaceContainerHigh) {
        Box(content = content)
    }
}

@Composable
internal fun CtPanel(modifier: Modifier = Modifier, shape: Shape = CtTheme.shapes.large,
    content: @Composable BoxScope.() -> Unit) {
    Surface(modifier = modifier, shape = shape, color = CtTheme.colorScheme.surfaceContainerLow) {
        Box(content = content)
    }
}

@Composable
internal fun CtModalSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismissRequest,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * The filter controls stay pinned under the toolbar without constraining the list viewport.
 * Subcompose measures the controls first, so the first list item starts at the right position
 * even when font scale or screen width changes. The page remains one recorded backdrop.
 */
@Composable
internal fun CtPinnedPageHeader(
    header: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val shell = LocalShellPadding.current
    val background = CtTheme.colorScheme.background
    androidx.compose.ui.layout.SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val availableHeight = (constraints.maxHeight - shell.calculateTopPadding().roundToPx() -
            shell.calculateBottomPadding().roundToPx()).coerceAtLeast(0)
        val headerPlaceable = subcompose("header") {
            Column(Modifier.fillMaxWidth().background(background).verticalScroll(rememberScrollState())) { header() }
        }.single().measure(constraints.copy(minHeight = 0, maxHeight = availableHeight))
        val headerHeight = headerPlaceable.height.toDp()
        val page = subcompose("page") {
            val padded = remember(shell, headerHeight) {
                ShellContentPadding(shell, 0.dp, headerHeight, 0.dp)
            }
            CompositionLocalProvider(LocalShellPadding provides padded) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }.single().measure(constraints)
        layout(page.width, page.height) {
            page.placeRelative(0, 0)
            headerPlaceable.placeRelative(0, shell.calculateTopPadding().roundToPx())
        }
    }
}
