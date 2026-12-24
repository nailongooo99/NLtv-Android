/* Portions of the loading arc in this file are derived from COUI-Kit 17.0.3-alpha2,
 * licensed under the Mozilla Public License, v. 2.0 (see android-native/coui/LICENSE).
 */
package com.rcst20.currentmusic.engine

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.itos.coui.button.Button as NativeButton
import com.itos.coui.button.CouiButtonColors
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.chip.Chip
import com.itos.coui.chip.CouiChipDefaults
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Item
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.progressbar.ProgressBar
import com.itos.coui.progressbar.CouiProgressBarDefaults
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle

/** NLtv content-slot adapters for the native COUI-Kit components.
 * Existing application callback wiring stays unchanged; no Material components are used. */
@Composable
internal fun Text(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalCouiTextStyle.current
) {
    BasicText(text = text, modifier = modifier, style = style.merge(TextStyle(
        color = color.takeOrElse { style.color.takeOrElse { CouiTheme.contentColor } },
        fontSize = fontSize, fontWeight = fontWeight,
        textAlign = textAlign ?: TextAlign.Unspecified, lineHeight = lineHeight
    )), maxLines = maxLines, minLines = minLines, overflow = overflow,
        softWrap = softWrap, onTextLayout = onTextLayout)
}

@Composable
internal fun Icon(painter: Painter, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = CouiTheme.contentColor) {
    Image(painter, contentDescription, modifier.size(24.dp),
        colorFilter = if (tint == Color.Unspecified) null else ColorFilter.tint(tint))
}

@Composable
internal fun Surface(modifier: Modifier = Modifier, shape: Shape = androidx.compose.ui.graphics.RectangleShape,
    color: Color = CtTheme.colorScheme.background, contentColor: Color = CouiTheme.contentColor,
    onClick: (() -> Unit)? = null, interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val feedback = if (onClick != null) Modifier.couiButtonFeedback(interactionSource = source, list = true)
        .clickable(source, null, role = Role.Button, onClick = onClick) else Modifier
    Box(modifier.clip(shape).background(color).then(feedback)) {
        CompositionLocalProvider(LocalCouiContentColor provides contentColor, content = content)
    }
}

internal data class CtCardColors(val container: Color)
internal object CardDefaults {
    @Composable fun cardColors(containerColor: Color = CtTheme.colorScheme.surfaceContainerLow) = CtCardColors(containerColor)
}
@Composable
internal fun Card(modifier: Modifier = Modifier, shape: Shape = CouiPageDefaults.shape,
    colors: CtCardColors = CardDefaults.cardColors(), onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape, colors.container, onClick = onClick) { Column(content = content) }
}

internal object ButtonDefaults {
    @Composable fun outlinedButtonColors(contentColor: Color = CouiTheme.contentColor) =
        CouiButtonDefaults.secondaryColors().copy(content = contentColor)
    @Composable fun textButtonColors(contentColor: Color = CouiTheme.colorScheme.accentOnSurface) =
        CouiButtonDefaults.transparentColors().copy(content = contentColor)
}
@Composable
internal fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CouiCapsuleShape, contentPadding: PaddingValues = CouiButtonDefaults.contentPadding,
    content: @Composable RowScope.() -> Unit) =
    NativeButton(modifier = modifier, onClick = onClick, enabled = enabled, style = CouiButtonStyle.Primary,
        contentPadding = contentPadding, content = content)

@Composable
internal fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CouiCapsuleShape, contentPadding: PaddingValues = CouiButtonDefaults.contentPadding,
    content: @Composable RowScope.() -> Unit) =
    NativeButton(modifier = modifier, onClick = onClick, enabled = enabled, style = CouiButtonStyle.Secondary,
        contentPadding = contentPadding, content = content)

@Composable
internal fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CouiCapsuleShape, colors: CouiButtonColors = ButtonDefaults.outlinedButtonColors(),
    content: @Composable RowScope.() -> Unit) =
    NativeButton(modifier = modifier, onClick = onClick, enabled = enabled, style = CouiButtonStyle.Secondary,
        colors = colors, content = content)

@Composable
internal fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: CouiButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = CouiButtonDefaults.contentPadding, content: @Composable RowScope.() -> Unit) =
    NativeButton(modifier = modifier, onClick = onClick, enabled = enabled, style = CouiButtonStyle.Transparent,
        colors = colors, contentPadding = contentPadding, content = content)

internal object IconButtonDefaults {
    @Composable fun filledTonalIconButtonColors(containerColor: Color = CtTheme.colorScheme.surfaceContainerHigh,
        contentColor: Color = CouiTheme.contentColor) =
        CouiButtonDefaults.secondaryColors().copy(surface = containerColor, content = contentColor)
}

@Composable
internal fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit) =
    NativeButton(modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), onClick = onClick,
        enabled = enabled, style = CouiButtonStyle.Transparent, contentPadding = PaddingValues(0.dp)) { content() }

@Composable
internal fun FilledTonalIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CouiCapsuleShape, colors: CouiButtonColors = CouiButtonDefaults.secondaryColors(),
    interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit) =
    NativeButton(modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), onClick = onClick,
        enabled = enabled, colors = colors, style = CouiButtonStyle.Secondary,
        contentPadding = PaddingValues(0.dp)) { content() }

internal object FilterChipDefaults { val IconSize = 16.dp }
internal object AssistChipDefaults { val IconSize = 16.dp }

@Composable
internal fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null) {
    val colors = CouiChipDefaults.colors().let {
        if (selected) it.copy(container = CtTheme.colorScheme.primaryContainer,
            content = CouiTheme.colorScheme.accentOnSurface) else it
    }
    Chip(modifier = modifier.semantics { this.selected = selected }, onClick = onClick,
        colors = colors, icon = leadingIcon) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            label()
            trailingIcon?.invoke()
        }
    }
}
@Composable
internal fun InputChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null) {
    // Close action is a separate hit target; avoid nesting clickable controls.
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = selected, onClick = onClick, label = label, leadingIcon = leadingIcon,
            modifier = Modifier.weight(1f, fill = false))
        trailingIcon?.invoke()
    }
}
@Composable
internal fun AssistChip(onClick: () -> Unit, label: @Composable () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null) =
    Chip(onClick = onClick, icon = leadingIcon, label = label)

@Composable
internal fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) =
    com.itos.coui.switch.Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)

@Composable
internal fun RadioButton(selected: Boolean, onClick: (() -> Unit)?) =
    com.itos.coui.radiobutton.RadioButton(selected = selected,
        modifier = if (onClick == null) Modifier else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick))

@Composable
internal fun Slider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, enabled: Boolean = true,
    onValueChangeFinished: () -> Unit = {}) =
    com.itos.coui.slider.Slider(modifier = modifier, value = value, onValueChange = onValueChange,
        valueRange = valueRange, enabled = enabled, onValueChangeFinished = onValueChangeFinished)

@Composable
internal fun CtTextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    title: String? = null, placeholder: String? = null, singleLine: Boolean = false,
    minLines: Int = 1, maxLines: Int = minLines, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default) =
    com.itos.coui.textfield.TextField(modifier = modifier, value = value, onValueChange = onValueChange,
        title = title, placeholder = placeholder, minLines = if (singleLine) 1 else minLines,
        maxLines = if (singleLine) 1 else maxLines, leading = leadingIcon, trailing = trailingIcon,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions)

internal data class CtItemColors(val container: Color)
internal object ListItemDefaults {
    @Composable fun colors(containerColor: Color = CtTheme.colorScheme.surfaceContainerLow) = CtItemColors(containerColor)
}
@Composable
internal fun ListItem(modifier: Modifier = Modifier, headlineContent: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null, leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null, colors: CtItemColors = ListItemDefaults.colors()) {
    Item(modifier = modifier.background(colors.container), icon = leadingContent,
        title = {
            CompositionLocalProvider(LocalCouiTextStyle provides rememberCouiTextStyle(CouiTextKind.ItemTitle)) { headlineContent() }
        }, summary = if (supportingContent != null) ({
            CompositionLocalProvider(LocalCouiContentColor provides CouiTheme.colorScheme.onSurfaceVariant,
                LocalCouiTextStyle provides rememberCouiTextStyle(CouiTextKind.ItemSummary)) { supportingContent() }
        }) else null, trailing = { trailingContent?.invoke() })
}

@Composable
internal fun HorizontalDivider(modifier: Modifier = Modifier, color: Color = CouiTheme.colorScheme.outlineVariant) =
    Divider(modifier = modifier, startIndent = 0.dp, endIndent = 0.dp, color = color)
@Composable
internal fun VerticalDivider(modifier: Modifier = Modifier, color: Color = CouiTheme.colorScheme.outlineVariant) {
    Box(modifier.fillMaxHeight().width(CouiPageDefaults.dividerHeight).background(color))
}

@Composable
internal fun LinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier,
    color: Color = CouiTheme.colorScheme.controlAccent,
    trackColor: Color = CouiProgressBarDefaults.trackColor(CouiTheme.isDark)) =
    ProgressBar(modifier = modifier, progress = progress().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f },
        playing = false, color = color, trackColor = trackColor)

@Composable
internal fun LinearProgressIndicator(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "COUI loading")
    val value by transition.animateFloat(.12f, .86f, infiniteRepeatable(tween(840, easing = FastOutSlowInEasing),
        RepeatMode.Reverse), label = "progress")
    ProgressBar(modifier = modifier, progress = value, playing = false)
}

/** COUI inline loading arc. Keyframes adapted from the supplied LoadingDialog.kt (MPL-2.0). */
@Composable
internal fun CircularProgressIndicator(modifier: Modifier = Modifier, color: Color = CouiTheme.colorScheme.onSurface) {
    val frame by rememberInfiniteTransition(label = "COUI loading arc").animateFloat(
        initialValue = 0f, targetValue = 76f,
        animationSpec = infiniteRepeatable(tween(1267, easing = LinearEasing)), label = "Frame")
    val trimFirst = remember { CubicBezierEasing(.167f, .167f, .833f, 1f) }
    val trimSecond = remember { CubicBezierEasing(.167f, 0f, .833f, .833f) }
    Canvas(modifier.size(36.dp)) {
        val current = frame.coerceAtMost(75f)
        val trim: Float
        val offset: Float
        if (current <= 37f) {
            val progress = current / 37f
            trim = lerp(.24f, .86f, trimFirst.transform(progress))
            offset = lerp(-90f, -41f, progress)
        } else {
            val progress = (current - 37f) / 38f
            trim = lerp(.86f, .24f, trimSecond.transform(progress))
            offset = lerp(-41f, 270f, progress)
        }
        val rotation = lerp(90f, 450f, current / 75f)
        val diameter = size.minDimension * (78f / 84f)
        drawArc(color = color, startAngle = rotation + offset + trim * 360f,
            sweepAngle = (1f - trim) * 360f, useCenter = false,
            topLeft = center - Offset(diameter / 2f, diameter / 2f), size = Size(diameter, diameter),
            alpha = 216f / 255f, style = Stroke(width = size.minDimension * (6f / 84f)))
    }
}

@Composable
internal fun Scaffold(modifier: Modifier = Modifier, containerColor: Color = CtTheme.colorScheme.background,
    contentColor: Color = CouiTheme.contentColor, topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    CompositionLocalProvider(LocalCouiContentColor provides contentColor) {
        com.itos.coui.layout.Scaffold(modifier = modifier, containerColor = containerColor,
            topBar = topBar, bottomBar = bottomBar, content = content)
    }
}
@Composable
internal fun TopAppBar(title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}) =
    com.itos.coui.topappbar.TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions, useCouiBlur = false)

