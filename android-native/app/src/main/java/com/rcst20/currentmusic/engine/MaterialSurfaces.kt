@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalShellPadding = staticCompositionLocalOf { PaddingValues(0.dp) }

@Composable
internal fun shellContentPadding(horizontal: Dp = 0.dp, extraTop: Dp = 0.dp, extraBottom: Dp = 16.dp): PaddingValues {
    val shell = LocalShellPadding.current
    val dir = LocalLayoutDirection.current
    return PaddingValues(start = shell.calculateStartPadding(dir) + horizontal,
        end = shell.calculateEndPadding(dir) + horizontal, top = shell.calculateTopPadding() + extraTop,
        bottom = shell.calculateBottomPadding() + extraBottom)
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
