package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.Colors
import io.github.suqi8.coui.kmp.theme.TextStyles
import io.github.suqi8.coui.kmp.theme.COUIRoundCorner
import io.github.suqi8.coui.kmp.theme.lightColorScheme
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.squircle.SquircleShape

/** App roles map exclusively to the supplied COUI 2.3.0 color tokens. */
internal data class CtColors(val native: Colors, val dark: Boolean) {
    val background get() = native.backgroundWithCard
    val onBackground get() = native.labelPrimary
    val surface get() = native.surface
    val onSurface get() = native.labelPrimary
    val onSurfaceVariant get() = native.labelSecondary
    val outlineVariant get() = native.divider
    val primary get() = native.primary
    val primaryContainer get() = native.containerThemeHalftone
    val surfaceContainerLow get() = native.cardBackground
    val surfaceContainer get() = native.surfaceWithCard
    val surfaceContainerHigh get() = native.backgroundElevated
    val surfaceContainerHighest get() = native.surfaceContainerHighest
    val error get() = native.error
    val tertiary get() = native.green
    val onSecondaryContainer get() = native.labelPrimary
    val onTertiaryContainer get() = native.green
    val onErrorContainer get() = native.error
    val secondaryContainer get() = native.secondaryButton
    val tertiaryContainer get() = native.containerGreen
    val errorContainer get() = native.errorTextBg
}

internal val Light = CtColors(lightColorScheme(), false)
internal val Dark = CtColors(darkColorScheme(), true)
private val LocalCtColors = staticCompositionLocalOf { Light }

@Suppress("UNUSED_PARAMETER")
internal fun nltvColors(dark: Boolean, context: Context): CtColors = if (dark) Dark else Light

/** Retain the app's typography role names without retaining Material typography. */
internal class CtTypography(private val native: TextStyles) {
    val headlineLarge get() = native.headlineL
    val headlineMedium get() = native.headlineM
    val headlineSmall get() = native.headlineS
    val titleLarge get() = native.headlineXS
    val titleMedium get() = native.bodyXL
    val titleSmall get() = native.bodyL
    val bodyMedium get() = native.bodyM
    val bodySmall get() = native.bodyS
    val labelLarge get() = native.buttonM
    val labelMedium get() = native.description
    val labelSmall get() = native.caption
}
internal object CtShapes {
    val small = SquircleShape(COUIRoundCorner.M, COUIRoundCorner.DefaultG2Weight)
    val medium = SquircleShape(COUIRoundCorner.L, COUIRoundCorner.DefaultG2Weight)
    val large = SquircleShape(COUIRoundCorner.Normal.XL, COUIRoundCorner.Normal.Weight)
}
internal object CtTheme {
    val colorScheme @Composable get() = CtColors(COUITheme.colorScheme, LocalCtColors.current.dark)
    val typography @Composable get() = CtTypography(COUITheme.textStyles)
    val shapes get() = CtShapes
}

@Composable
internal fun CtTheme(colorScheme: CtColors = LocalCtColors.current, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCtColors provides colorScheme) {
        COUITheme(colors = colorScheme.native, content = content)
    }
}
