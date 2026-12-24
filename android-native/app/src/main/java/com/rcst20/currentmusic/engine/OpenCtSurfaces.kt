package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Material 3 surface background and foreground. */
@Composable
internal fun OpenCtScaffold(
    modifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(modifier = modifier, containerColor = CtTheme.colorScheme.background,
        contentColor = CtTheme.colorScheme.onSurface, bottomBar = bottomBar, content = content)
}

/** A plain Column does not establish LocalContentColor; the player must provide a surface. */
@Composable
internal fun OpenCtPlayerSurface(immersive: Boolean, cover: String = "", content: @Composable () -> Unit) {
    CtTheme(colorScheme = if (immersive) Dark else CtTheme.colorScheme) {
        Surface(modifier = Modifier.fillMaxSize(),
            color = if (immersive) Color.Black else CtTheme.colorScheme.background,
            contentColor = if (immersive) Color.White else CtTheme.colorScheme.onBackground) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                
                content()
            }
        }
    }
}

/** Video remains black behind controls even when the rest of the app uses the light theme. */
@Composable
internal fun OpenCtVideoOverlay(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    CtTheme(colorScheme = Dark) {
        Surface(
            modifier = modifier,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            color = CtTheme.colorScheme.surfaceContainerHigh,
            contentColor = CtTheme.colorScheme.onSurface,
            content = content
        )
    }
}
