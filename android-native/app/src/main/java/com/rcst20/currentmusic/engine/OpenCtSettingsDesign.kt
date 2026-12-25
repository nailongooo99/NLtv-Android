package com.rcst20.currentmusic.engine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun CtSettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = CtTheme.typography.titleSmall, color = CtTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp))
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = CtTheme.colorScheme.surfaceContainerLow)) {
            content()
        }
    }
}

@Composable
internal fun CtSettingsDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
}

@Composable
internal fun CtSettingsRow(title: String, description: String, icon: Int, danger: Boolean = false, onClick: () -> Unit) {
    val colors = CtTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    ListItem(
        modifier = Modifier
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick),
        headlineContent = { Text(title, color = if (danger) colors.error else colors.onSurface) },
        supportingContent = if (description.isNotBlank()) ({ Text(description) }) else null,
        leadingContent = { Icon(painterResource(icon), null, tint = if (danger) colors.error else colors.onSurfaceVariant) },
        trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) },
        colors = ListItemDefaults.colors(containerColor = colors.surfaceContainerLow)
    )
}
@Composable
internal fun CtSettingsToggle(title: String, description: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    ListItem(
        modifier = Modifier
            .toggleable(value = checked, interactionSource = interaction, indication = androidx.compose.material3.ripple(), enabled = enabled, role = Role.Switch, onValueChange = change),
        headlineContent = { Text(title) }, supportingContent = if (description.isNotBlank()) ({ Text(description) }) else null,
        trailingContent = { Switch(checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = CtTheme.colorScheme.surfaceContainerLow)
    )
}
