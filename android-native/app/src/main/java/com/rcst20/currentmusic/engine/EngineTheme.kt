package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme

/** App roles delegated to the supplied native COUI day/night palette, never wallpaper colors. */
internal data class CtColors(val native: CouiColorScheme, val dark: Boolean) {
    val background get() = native.background
    val onBackground get() = native.onSurface
    val surface get() = native.surface
    val onSurface get() = native.onSurface
    val onSurfaceVariant get() = native.onSurfaceVariant
    val outlineVariant get() = native.outlineVariant
    val primary get() = native.accentOnSurface
    val primaryContainer get() = native.accent.copy(alpha = .14f).compositeOver(native.background)
    val surfaceContainerLow get() = native.card.compositeOver(native.background)
    val surfaceContainer get() = native.container
    val surfaceContainerHigh get() = native.onSurface.copy(alpha = .08f).compositeOver(surfaceContainerLow)
    val surfaceContainerHighest get() = native.onSurface.copy(alpha = .14f).compositeOver(surfaceContainerLow)
    val error get() = if (dark) CouiColor.Night.RED else CouiColor.Day.RED
    val tertiary get() = if (dark) CouiColor.Night.ORANGE else CouiColor.Day.ORANGE
    val onSecondaryContainer get() = if (dark) CouiColor.Night.GREEN else CouiColor.Day.GREEN
    val onTertiaryContainer get() = tertiary
    val onErrorContainer get() = error
    val secondaryContainer get() = onSecondaryContainer.copy(alpha = .12f).compositeOver(surfaceContainerLow)
    val tertiaryContainer get() = tertiary.copy(alpha = .12f).compositeOver(surfaceContainerLow)
    val errorContainer get() = error.copy(alpha = .12f).compositeOver(surfaceContainerLow)
}

internal val Light = CtColors(CouiPresets.Light, false)
internal val Dark = CtColors(CouiPresets.Dark, true)

internal fun nltvColors(dark: Boolean, context: Context): CtColors = if (dark) Dark else Light

internal object CtShapes {
    val extraSmall = CouiShape(8.dp)
    val small = CouiShape(12.dp)
    val medium = CouiShape(16.dp)
    val large = CouiPageDefaults.shape
}

internal object CtTypography {
    val headlineLarge @Composable get() = rememberCouiTextStyle(CouiTextKind.HomeTitle)
    val headlineMedium @Composable get() = rememberCouiTextStyle(CouiTextKind.HomeTitle)
    val headlineSmall @Composable get() = rememberCouiTextStyle(CouiTextKind.TopBar)
    val titleLarge @Composable get() = rememberCouiTextStyle(CouiTextKind.TopBar)
    val titleMedium @Composable get() = rememberCouiTextStyle(CouiTextKind.ItemTitle)
    val titleSmall @Composable get() = rememberCouiTextStyle(CouiTextKind.ItemTitle)
    val bodyMedium @Composable get() = rememberCouiTextStyle(CouiTextKind.ItemTitle)
    val bodySmall @Composable get() = rememberCouiTextStyle(CouiTextKind.ItemSummary)
    val labelLarge @Composable get() = rememberCouiTextStyle(CouiTextKind.Button)
    val labelMedium @Composable get() = rememberCouiTextStyle(CouiTextKind.Chip)
    val labelSmall @Composable get() = rememberCouiTextStyle(CouiTextKind.GroupFooter)
}

internal object CtTheme {
    val colorScheme @Composable get() = CtColors(CouiTheme.colorScheme, CouiTheme.isDark)
    val typography get() = CtTypography
    val shapes get() = CtShapes
}

@Composable
internal fun CtTheme(colorScheme: CtColors = CtTheme.colorScheme, content: @Composable () -> Unit) {
    CouiTheme(darkTheme = colorScheme.dark, colorScheme = colorScheme.native, content = content)
}
