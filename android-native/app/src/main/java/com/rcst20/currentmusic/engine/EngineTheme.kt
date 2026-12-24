package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Material 3 semantic roles and dynamic color; fallback palettes also support devices without wallpaper colors. */
internal data class CtColors(val native: ColorScheme, val dark: Boolean) {
    val background get() = native.background
    val onBackground get() = native.onBackground
    val surface get() = native.surface
    val onSurface get() = native.onSurface
    val onSurfaceVariant get() = native.onSurfaceVariant
    val outlineVariant get() = native.outlineVariant
    val primary get() = native.primary
    val primaryContainer get() = native.primaryContainer
    val surfaceContainerLow get() = native.surfaceContainerLow
    val surfaceContainer get() = native.surfaceContainer
    val surfaceContainerHigh get() = native.surfaceContainerHigh
    val surfaceContainerHighest get() = native.surfaceContainerHighest
    val error get() = native.error
    val tertiary get() = native.tertiary
    val onSecondaryContainer get() = native.onSecondaryContainer
    val onTertiaryContainer get() = native.onTertiaryContainer
    val onErrorContainer get() = native.onErrorContainer
    val secondaryContainer get() = native.secondaryContainer
    val tertiaryContainer get() = native.tertiaryContainer
    val errorContainer get() = native.errorContainer
}

internal val Light = CtColors(lightColorScheme(), false)
internal val Dark = CtColors(darkColorScheme(), true)
private val LocalCtColors = staticCompositionLocalOf { Light }

internal fun nltvColors(dark: Boolean, context: Context): CtColors =
    runCatching { CtColors(if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context), dark) }
        .getOrElse { if (dark) Dark else Light }

internal object CtTheme {
    val colorScheme @Composable get() = LocalCtColors.current
    val typography @Composable get() = MaterialTheme.typography
    val shapes @Composable get() = MaterialTheme.shapes
}

@Composable
internal fun CtTheme(colorScheme: CtColors = CtTheme.colorScheme, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCtColors provides colorScheme) {
        MaterialTheme(colorScheme = colorScheme.native, content = content)
    }
}
