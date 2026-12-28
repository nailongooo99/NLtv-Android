@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.rcst20.currentmusic.engine

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle

/** Thin Material 3 adapters preserve the app's callback contracts and use actual M3 widgets. */
@Composable
internal fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {}, style: TextStyle = LocalTextStyle.current) =
    androidx.compose.material3.Text(text, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign,
        lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
        onTextLayout = onTextLayout, style = style)

@Composable
internal fun Icon(painter: Painter, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current) = androidx.compose.material3.Icon(painter, contentDescription, modifier, tint)

@Composable
internal fun Surface(modifier: Modifier = Modifier, shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.background, contentColor: Color = androidx.compose.material3.contentColorFor(color),
    onClick: (() -> Unit)? = null, interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit) {
    if (onClick == null) androidx.compose.material3.Surface(modifier, shape, color, contentColor, content = content)
    else androidx.compose.material3.Surface(onClick, modifier, shape = shape, color = color, contentColor = contentColor,
        interactionSource = interactionSource, content = content)
}
internal object CardDefaults {
    @Composable fun cardColors(containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow) =
        androidx.compose.material3.CardDefaults.cardColors(containerColor = containerColor)
}
@Composable
internal fun Card(modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.large,
    colors: androidx.compose.material3.CardColors = CardDefaults.cardColors(), onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    if (onClick == null) androidx.compose.material3.Card(modifier, shape, colors, content = content)
    else androidx.compose.material3.Card(onClick, modifier, shape = shape, colors = colors, content = content)
}
internal object ButtonDefaults {
    @Composable fun outlinedButtonColors(contentColor: Color = MaterialTheme.colorScheme.primary) =
        androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = contentColor)
    @Composable fun textButtonColors(contentColor: Color = MaterialTheme.colorScheme.primary) =
        androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = contentColor)
}
@Composable
internal fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = androidx.compose.material3.ButtonDefaults.shape, contentPadding: PaddingValues = androidx.compose.material3.ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(onClick, modifier, enabled, shape, contentPadding = contentPadding, content = content)
@Composable
internal fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = androidx.compose.material3.ButtonDefaults.shape, contentPadding: PaddingValues = androidx.compose.material3.ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.FilledTonalButton(onClick, modifier, enabled, shape, contentPadding = contentPadding, content = content)
@Composable
internal fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = androidx.compose.material3.ButtonDefaults.shape, colors: androidx.compose.material3.ButtonColors = ButtonDefaults.outlinedButtonColors(),
    content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape, colors, content = content)
@Composable
internal fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = androidx.compose.material3.ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(onClick, modifier, enabled, colors = colors, contentPadding = contentPadding, content = content)
internal object IconButtonDefaults {
    @Composable fun filledTonalIconButtonColors(containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer) =
        androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(containerColor = containerColor, contentColor = contentColor)
}
@Composable
internal fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit) = androidx.compose.material3.IconButton(onClick, modifier, enabled, content = content)
@Composable
internal fun FilledTonalIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = androidx.compose.foundation.shape.CircleShape,
    colors: androidx.compose.material3.IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
    interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit) =
    androidx.compose.material3.FilledTonalIconButton(onClick = onClick, modifier = modifier, enabled = enabled,
        shape = shape, colors = colors, interactionSource = interactionSource, content = content)
internal object FilterChipDefaults { val IconSize = 18.dp }
internal object AssistChipDefaults { val IconSize = 18.dp }
@Composable
internal fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null) =
    androidx.compose.material3.FilterChip(selected, onClick, label, modifier, leadingIcon = leadingIcon, trailingIcon = trailingIcon)
@Composable
internal fun InputChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null) {
    // Keep a separate accessible close-button rather than nesting two click targets.
    Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.InputChip(selected, onClick, label, Modifier.weight(1f, fill = false), leadingIcon = leadingIcon)
        trailingIcon?.invoke()
    }
}
@Composable
internal fun AssistChip(onClick: () -> Unit, label: @Composable () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null) = androidx.compose.material3.AssistChip(onClick, label, leadingIcon = leadingIcon)
@Composable
internal fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) =
    androidx.compose.material3.Switch(checked, onCheckedChange, enabled = enabled)
@Composable
internal fun RadioButton(selected: Boolean, onClick: (() -> Unit)?) = androidx.compose.material3.RadioButton(selected, onClick)
@Composable
internal fun Slider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, enabled: Boolean = true,
    onValueChangeFinished: () -> Unit = {}) =
    androidx.compose.material3.Slider(value, onValueChange, modifier, enabled = enabled, valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished)
@Composable
internal fun CtTextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    title: String? = null, placeholder: String? = null, singleLine: Boolean = false,
    minLines: Int = 1, maxLines: Int = minLines, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default) =
    androidx.compose.material3.OutlinedTextField(value, onValueChange, modifier,
        label = if (title != null) ({ Text(title) }) else null,
        placeholder = if (placeholder != null) ({ Text(placeholder) }) else null,
        leadingIcon = leadingIcon, trailingIcon = trailingIcon, singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines, maxLines = if (singleLine) 1 else maxLines,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions)
internal object ListItemDefaults {
    @Composable fun colors(containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow) =
        androidx.compose.material3.ListItemDefaults.colors(containerColor = containerColor)
}
@Composable
internal fun ListItem(modifier: Modifier = Modifier, headlineContent: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null, leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null, colors: androidx.compose.material3.ListItemColors = ListItemDefaults.colors()) =
    androidx.compose.material3.ListItem(headlineContent, modifier, supportingContent = supportingContent,
        leadingContent = leadingContent, trailingContent = trailingContent, colors = colors)
@Composable
internal fun HorizontalDivider(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.outlineVariant) =
    androidx.compose.material3.HorizontalDivider(modifier, color = color)
@Composable
internal fun VerticalDivider(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.outlineVariant) =
    androidx.compose.material3.VerticalDivider(modifier, color = color)
@Composable
internal fun LinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary, trackColor: Color = MaterialTheme.colorScheme.secondaryContainer) =
    CtCouiLinearProgress(progress = progress(), modifier = modifier, color = color, trackColor = trackColor)
@Composable
internal fun LinearProgressIndicator(modifier: Modifier = Modifier) = CtCouiLinearProgress(progress = null, modifier = modifier)
@Composable
internal fun CircularProgressIndicator(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary,
    size: androidx.compose.ui.unit.Dp = io.github.suqi8.coui.kmp.basic.ProgressIndicatorDefaults.DefaultLoadingViewSize) =
    CtCouiCircularLoading(modifier = modifier, color = color, size = size)
@Composable
internal fun Scaffold(modifier: Modifier = Modifier, containerColor: Color = MaterialTheme.colorScheme.background,
    contentColor: Color = androidx.compose.material3.contentColorFor(containerColor), topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) =
    androidx.compose.material3.Scaffold(modifier, topBar = topBar, bottomBar = bottomBar, containerColor = containerColor,
        contentColor = contentColor, content = content)
@Composable
internal fun TopAppBar(title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}) =
    androidx.compose.material3.TopAppBar(title, navigationIcon = navigationIcon, actions = actions)

internal data class CtDialogAction(val label: String, val onClick: () -> Unit, val enabled: Boolean = true)
@Composable
internal fun CtDialog(onDismissRequest: () -> Unit, title: String, message: String? = null,
    confirmAction: CtDialogAction, dismissAction: CtDialogAction, content: (@Composable () -> Unit)? = null) =
    androidx.compose.material3.AlertDialog(onDismissRequest = onDismissRequest, title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (message != null) Text(message)
            content?.invoke()
        } },
        confirmButton = { androidx.compose.material3.TextButton(onClick = confirmAction.onClick, enabled = confirmAction.enabled) { Text(confirmAction.label) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = dismissAction.onClick, enabled = dismissAction.enabled) { Text(dismissAction.label) } })
