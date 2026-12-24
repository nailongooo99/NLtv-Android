package com.rcst20.currentmusic.engine

import android.content.Context
import android.os.Build
import androidx.compose.material3.*

internal val Light = lightColorScheme()
internal val Dark = darkColorScheme()

/** Standard Material 3 tonal schemes, with system wallpaper colors on supported Android 12+ devices. */
internal fun nltvColors(dark: Boolean, context: Context): ColorScheme =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching { if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }.getOrElse { if (dark) Dark else Light }
    } else if (dark) Dark else Light
