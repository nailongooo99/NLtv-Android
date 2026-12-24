package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.*

/** Retain resource IDs as semantic identifiers; render the supplied COUI icon pack. */
@Composable
internal fun ctIconVector(icon: Int): ImageVector = when (icon) {
    R.drawable.ic_add -> COUIIcons.Add
    R.drawable.ic_back -> COUIIcons.Back
    R.drawable.ic_book -> COUIIcons.Notes
    R.drawable.ic_chart -> COUIIcons.Report
    R.drawable.ic_chevron -> COUIIcons.ChevronForward
    R.drawable.ic_chevron_down -> COUIIcons.ExpandMore
    R.drawable.ic_clear -> COUIIcons.Close
    R.drawable.ic_clock -> COUIIcons.Recent
    R.drawable.ic_download -> COUIIcons.Download
    R.drawable.ic_explore -> COUIIcons.All
    R.drawable.ic_heart -> COUIIcons.Favorites
    R.drawable.ic_home -> COUIIcons.Home
    R.drawable.ic_import -> COUIIcons.Import
    R.drawable.ic_library -> COUIIcons.ListView
    R.drawable.ic_login -> COUIIcons.ContactsCircle
    R.drawable.ic_maximize -> COUIIcons.ScreenMirroring
    R.drawable.ic_messages -> COUIIcons.Messages
    R.drawable.ic_minimize -> COUIIcons.ZoomOut
    R.drawable.ic_play -> COUIIcons.Play
    R.drawable.ic_qr -> COUIIcons.Scan
    R.drawable.ic_quality -> COUIIcons.Tune
    R.drawable.ic_refresh -> COUIIcons.Refresh
    R.drawable.ic_search -> COUIIcons.Search
    R.drawable.ic_settings -> COUIIcons.Settings
    R.drawable.ic_tv -> COUIIcons.ScreenMirroring
    R.drawable.ic_user -> COUIIcons.Contacts
    else -> ImageVector.vectorResource(icon)
}
@Composable
internal fun ctIconPainter(icon: Int) = rememberVectorPainter(ctIconVector(icon))

@Composable
internal fun ActionLabel(icon: Int, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(ctIconPainter(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, style = CtTheme.typography.labelLarge)
    }
}
