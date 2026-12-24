package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.basic.ButtonColors
import io.github.suqi8.coui.kmp.basic.Card as CouiCard
import io.github.suqi8.coui.kmp.basic.CardDefaults as CouiCardDefaults
import io.github.suqi8.coui.kmp.basic.CardColors
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.basic.Surface as CouiSurface
import io.github.suqi8.coui.kmp.basic.Chip as CouiChip
import io.github.suqi8.coui.kmp.basic.SuggestionChip
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.basic.Switch as CouiSwitch
import io.github.suqi8.coui.kmp.basic.RadioButton as CouiRadioButton
import io.github.suqi8.coui.kmp.basic.Slider as CouiSlider
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.HorizontalDivider as CouiHorizontalDivider
import io.github.suqi8.coui.kmp.basic.VerticalDivider as CouiVerticalDivider
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator as CouiLinearProgress
import io.github.suqi8.coui.kmp.basic.CircularProgressIndicator as CouiCircularProgress
import io.github.suqi8.coui.kmp.basic.ProgressIndicatorDefaults
import io.github.suqi8.coui.kmp.basic.Scaffold as CouiScaffold
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.LocalContentColor
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction

/** Compatibility facade: all widgets delegate to the actual COUI-Kit 2.3.0 API. */
@Composable
internal fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {}, style: TextStyle = COUITheme.textStyles.bodyM) =
    CouiText(text, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign,
        lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
        onTextLayout = onTextLayout, style = style)

@Composable
internal fun Icon(painter: Painter, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current) = CouiIcon(painter, contentDescription, modifier, tint)

@Composable
internal fun Surface(modifier: Modifier = Modifier, shape: Shape = RectangleShape,
    color: Color = CtTheme.colorScheme.background, contentColor: Color = CtTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null, interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit) {
    if (onClick == null) CouiSurface(modifier, shape, color, contentColor, content = content)
    else CouiSurface(onClick, modifier, shape = shape, color = color, contentColor = contentColor,
        interactionSource = interactionSource, content = content)
}
internal object CardDefaults {
    @Composable fun cardColors(containerColor: Color = CtTheme.colorScheme.surfaceContainerLow) =
        CouiCardDefaults.defaultColors(color = containerColor)
}
@Composable
internal fun Card(modifier: Modifier = Modifier, shape: Shape = CtTheme.shapes.large,
    colors: CardColors = CardDefaults.cardColors(), onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    if (shape == CtTheme.shapes.large) CouiCard(modifier = modifier,
        insideMargin = PaddingValues(0.dp), colors = colors, onClick = onClick, content = content)
    else Surface(modifier, shape, colors.color, colors.contentColor, onClick = onClick) {
        Column(content = content)
    }
}
internal object ButtonDefaults {
    @Composable fun outlinedButtonColors(contentColor: Color = CtTheme.colorScheme.primary) =
        CouiButtonDefaults.buttonColors(contentColor = contentColor)
    @Composable fun textButtonColors(contentColor: Color = CtTheme.colorScheme.primary) =
        CouiButtonDefaults.buttonColors(color = Color.Transparent, disabledColor = Color.Transparent, contentColor = contentColor)
}
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CircleShape, contentPadding: PaddingValues = CouiButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit) =
    CouiButton(onClick, modifier, enabled, colors = CouiButtonDefaults.buttonColorsPrimary(),
        insideMargin = contentPadding, minHeight = 48.dp, content = content)
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CircleShape, contentPadding: PaddingValues = CouiButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit) =
    CouiButton(onClick, modifier, enabled, colors = CouiButtonDefaults.buttonColors(),
        insideMargin = contentPadding, minHeight = 48.dp, content = content)
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CircleShape, colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    content: @Composable RowScope.() -> Unit) =
    CouiButton(onClick, modifier, enabled, colors = colors, minHeight = 48.dp, content = content)
@Composable
internal fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = CouiButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit) =
    CouiButton(onClick, modifier, enabled, colors = colors, insideMargin = contentPadding, minHeight = 48.dp, content = content)

internal data class CtIconColors(val containerColor: Color, val contentColor: Color)
internal object IconButtonDefaults {
    @Composable fun filledTonalIconButtonColors(containerColor: Color = CtTheme.colorScheme.secondaryContainer,
        contentColor: Color = CtTheme.colorScheme.onSecondaryContainer) = CtIconColors(containerColor, contentColor)
}
@Composable
internal fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit) = CouiIconButton(onClick, modifier, enabled, minHeight = 48.dp, minWidth = 48.dp, content = content)
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun FilledTonalIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CircleShape,
    colors: CtIconColors = IconButtonDefaults.filledTonalIconButtonColors(),
    interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit) =
    CouiIconButton(onClick = onClick, modifier = modifier, enabled = enabled,
        backgroundColor = colors.containerColor, minHeight = 48.dp, minWidth = 48.dp) {
        CompositionLocalProvider(LocalContentColor provides colors.contentColor, content = content)
    }
internal object FilterChipDefaults { val IconSize = 18.dp }
internal object AssistChipDefaults { val IconSize = 18.dp }
@Composable
internal fun FilterChip(selected: Boolean, onClick: () -> Unit, label: String,
    modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null) {
    val icons: (@Composable () -> Unit)? = if (trailingIcon != null) ({
        Row(verticalAlignment = Alignment.CenterVertically) { leadingIcon?.invoke(); trailingIcon() }
    }) else leadingIcon
    CouiChip(selected, onClick, label, modifier, icon = icons)
}
@Composable
internal fun InputChip(selected: Boolean, onClick: () -> Unit, label: String,
    modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CouiChip(selected, onClick, label, Modifier.weight(1f, fill = false), icon = leadingIcon)
        trailingIcon?.invoke()
    }
}
@Composable
internal fun AssistChip(onClick: () -> Unit, label: String,
    leadingIcon: (@Composable () -> Unit)? = null) = SuggestionChip(onClick, label, icon = leadingIcon)
@Composable
internal fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) =
    CouiSwitch(checked, onCheckedChange, enabled = enabled)
@Composable
internal fun RadioButton(selected: Boolean, onClick: (() -> Unit)?) = CouiRadioButton(selected, onClick)
@Composable
internal fun Slider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, enabled: Boolean = true,
    onValueChangeFinished: () -> Unit = {}) =
    CouiSlider(value, onValueChange, modifier, enabled = enabled, valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished, material = false)
@Composable
internal fun CtTextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    title: String? = null, placeholder: String? = null, singleLine: Boolean = false,
    minLines: Int = 1, maxLines: Int = minLines, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default) =
    CouiTextField(value, onValueChange, modifier, backgroundMode = TextFieldMode.Rectangle,
        label = title ?: placeholder.orEmpty(), leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        singleLine = singleLine, minLines = if (singleLine) 1 else minLines, maxLines = if (singleLine) 1 else maxLines,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions)
internal object ListItemDefaults {
    @Composable fun colors(containerColor: Color = CtTheme.colorScheme.surfaceContainerLow) = containerColor
}
@Composable
internal fun ListItem(modifier: Modifier = Modifier, headlineContent: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null, leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null, colors: Color = ListItemDefaults.colors()) =
    BasicComponent(modifier = modifier.background(colors), startAction = leadingContent,
        endActions = { trailingContent?.invoke() }) {
        headlineContent()
        supportingContent?.invoke()
    }
@Composable
internal fun HorizontalDivider(modifier: Modifier = Modifier, color: Color = CtTheme.colorScheme.outlineVariant) =
    CouiHorizontalDivider(modifier, color = color)
@Composable
internal fun VerticalDivider(modifier: Modifier = Modifier, color: Color = CtTheme.colorScheme.outlineVariant) =
    CouiVerticalDivider(modifier, color = color)
@Composable
internal fun LinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier,
    color: Color = CtTheme.colorScheme.primary, trackColor: Color = CtTheme.colorScheme.secondaryContainer) =
    CouiLinearProgress(modifier, progress = progress().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f },
        colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = color, backgroundColor = trackColor))
@Composable
internal fun LinearProgressIndicator(modifier: Modifier = Modifier) = CouiLinearProgress(modifier)
@Composable
internal fun CircularProgressIndicator(modifier: Modifier = Modifier, color: Color = CtTheme.colorScheme.primary) =
    CouiCircularProgress(modifier, colors = ProgressIndicatorDefaults.loadingViewColors(foregroundColor = color))
@Composable
internal fun Scaffold(modifier: Modifier = Modifier, containerColor: Color = CtTheme.colorScheme.background,
    contentColor: Color = CtTheme.colorScheme.onBackground, topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) =
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        CouiScaffold(modifier, topBar = topBar, bottomBar = bottomBar, containerColor = containerColor, content = content)
    }
@Composable
internal fun TopAppBar(title: String, navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}) =
    SmallTopAppBar(title = title, navigationIcon = navigationIcon, actions = actions)

internal data class CtDialogAction(val label: String, val onClick: () -> Unit, val enabled: Boolean = true)
@Composable
internal fun CtDialog(onDismissRequest: () -> Unit, title: String, message: String? = null,
    confirmAction: CtDialogAction, dismissAction: CtDialogAction, content: (@Composable () -> Unit)? = null) {
    val body: (@Composable () -> Unit)? = if (content != null) ({
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }) else null
    OverlayDialog(show = true, title = title, summary = message, onDismissRequest = onDismissRequest,
        renderInRootScaffold = false, materialBlur = false, customContent = body) {
        DialogButtonBar(
            negative = DialogButtonBarAction(dismissAction.label, dismissAction.enabled, onClick = dismissAction.onClick),
            positive = DialogButtonBarAction(confirmAction.label, confirmAction.enabled, recommended = true, onClick = confirmAction.onClick))
    }
}
