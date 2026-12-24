package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
    Scaffold(modifier = modifier, containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface, bottomBar = bottomBar, content = content)
}

/** A plain Column does not establish LocalContentColor; the player must provide a surface. */
@Composable
internal fun OpenCtPlayerSurface(immersive: Boolean, cover: String = "", content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (immersive) Dark else MaterialTheme.colorScheme) {
        Surface(modifier = Modifier.fillMaxSize(),
            color = if (immersive) Color.Black else MaterialTheme.colorScheme.background,
            contentColor = if (immersive) Color.White else MaterialTheme.colorScheme.onBackground) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                
                content()
            }
        }
    }
}

/** Video remains black behind controls even when the rest of the app uses the light theme. */
@Composable
internal fun OpenCtVideoOverlay(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Dark) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            content = content
        )
    }
}
