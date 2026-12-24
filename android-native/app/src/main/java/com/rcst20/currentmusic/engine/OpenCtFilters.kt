package com.rcst20.currentmusic.engine

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.itos.coui.shape.CouiCapsuleShape as CircleShape
import androidx.compose.runtime.*
import com.itos.coui.effect.couiButtonFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun CtFilterPill(
    label: String,
    selected: Boolean = false,
    expand: Boolean = false,
    leadingIcon: Int? = null,
    trailingIcon: Int? = null,
    trailingDescription: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val leading: (@Composable () -> Unit)? = if (leadingIcon != null) ({ Icon(painterResource(leadingIcon), null, Modifier.size(FilterChipDefaults.IconSize)) }) else null
    if (onTrailingClick != null && trailingIcon != null) {
        InputChip(selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.widthIn(max = 260.dp), leadingIcon = leading,
            trailingIcon = { IconButton(onClick = onTrailingClick, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(trailingIcon), trailingDescription)
            } })
    } else FilterChip(selected = selected, onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.widthIn(max = 260.dp), leadingIcon = leading,
        trailingIcon = if (expand) ({ Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(FilterChipDefaults.IconSize)) }) else null)

}

@Composable
internal fun CtTabs(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    if (labels.isEmpty()) return
    val index = labels.indexOf(selected).coerceAtLeast(0)
    com.itos.coui.segmentbutton.SegmentedControl(
        modifier = Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page),
        labels = labels, selectedIndex = index, onSelected = { onSelect(labels[it]) }
    )

}

@Composable
internal fun CtRadioOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null
) {
    val interaction = remember { MutableInteractionSource() }
    ListItem(
        modifier = Modifier.couiButtonFeedback(interactionSource = interaction, list = true)
            .selectable(selected = selected, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick),
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) ({ Text(subtitle) }) else null,
        leadingContent = { RadioButton(selected = selected, onClick = null) }
    )

}

@Composable
internal fun CtChoiceMenu(title: String, options: Map<String, String>, value: String, change: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    CtFilterPill(options[value] ?: title, selected = value.isNotBlank(), expand = true) { expanded = true }
    if (expanded) CtModalSheet(onDismissRequest = { expanded = false }) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 520.dp),
            contentPadding = PaddingValues(CtDimens.Page),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    title, style = CtTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            items(options.entries.toList(), key = { it.key }) { option ->
                CtRadioOptionRow(option.value, selected = option.key == value, onClick = {
                    change(option.key); expanded = false
                })
            }
        }
    }
}

@Composable
internal fun CtFilterRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = CtDimens.Page, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content
    )
}
