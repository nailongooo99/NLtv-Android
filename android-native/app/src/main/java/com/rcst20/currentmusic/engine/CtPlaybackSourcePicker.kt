package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject

/** Source selection is distinct from film-result sorting. No disabled source is offered for playback. */
@Composable
internal fun CtPlaybackSourcePicker(
    tv: OpenCtViewModel, title: String, value: String, onSelect: (String) -> Unit,
    allOption: Boolean = false, allowEnable: Boolean = false,
    candidates: List<JSONObject>? = null
) {
    val state by tv.state.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("default") }
    val pool = candidates ?: state.sources
    val rows = pool.filter { allowEnable || tv.effectiveSource(it) }
    val label = rows.firstOrNull { it.value("key") == value }?.value("name")
    CtFilterPill(label ?: if (allOption) "全部来源" else title, selected = value.isNotBlank(), expand = true) {
        query = ""; expanded = true
    }
    if (expanded) {
        val enabled = rows
        LaunchedEffect(enabled.map { it.value("key") }) { tv.testSources(enabled, force = false) }
        val filtered = enabled.filter { state.sourceLatencyMs.containsKey(it.value("key")) && !tv.quarantined(it.value("key")) }.filter {
            query.isBlank() || it.value("name").contains(query, true) ||
                it.value("url").contains(query, true) || it.value("aliases").contains(query, true)
        }
        val ordered = if (sort == "latency") filtered.sortedBy { state.sourceLatencyMs[it.value("key")] ?: Long.MAX_VALUE }
            else filtered
        CtModalSheet(onDismissRequest = { expanded = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = CtTheme.typography.titleLarge)
                CtTextField(query, { query = it.take(200) }, placeholder = "搜索名称或接口地址",
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CtFilterPill("默认顺序", sort == "default") { sort = "default" }
                    CtFilterPill("延迟优先", sort == "latency") { sort = "latency" }
                    TextButton(onClick = { tv.testSources(enabled) }) { Text("重新测速") }
                }
                Text("仅展示连接成功且取得实际延迟的来源；代理接口显示代理链路耗时。",
                    style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (allOption && query.isBlank()) item {
                        CtRadioOptionRow("全部来源", selected = value.isBlank(), onClick = {
                            onSelect(""); expanded = false
                        })
                    }
                    items(ordered, key = { it.value("key") }) { source ->
                        val key = source.value("key")
                        if (tv.effectiveSource(source)) CtRadioOptionRow(
                            "${ctSourceLabel(source.value("name"))} · ${state.sourceHealth[key]}",
                            selected = value == key, onClick = { onSelect(key); expanded = false })
                        else if (allowEnable) CtSurfaceCard {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(ctSourceLabel(source.value("name")), style = CtTheme.typography.bodyLarge)
                                    Text("未启用 · ${state.sourceHealth[key]}", style = CtTheme.typography.bodySmall)
                                }
                                TextButton(onClick = {
                                    tv.setSourceEnabled(key, true)
                                    onSelect(key); expanded = false
                                }) { Text("启用并选择") }
                            }
                        }
                    }
                    if (ordered.isEmpty()) item {
                        val testing = enabled.any { state.sourceHealth[it.value("key")] in listOf(null, "等待检测", "检测中") }
                        CtMessage(if (testing) "正在检测可用来源…" else "没有连接成功且取得延迟的匹配来源")
                    }
                }
            }
        }
    }
}
