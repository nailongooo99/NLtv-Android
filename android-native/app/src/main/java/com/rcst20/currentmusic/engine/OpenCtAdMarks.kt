package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

private fun ctClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
internal fun CtAdMarkSheet(
    marks: List<JSONObject>, positionMs: Long, skipAds: Boolean,
    onSkipAds: (Boolean) -> Unit, onAdd: (Long, Long) -> Unit, onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var start by remember { mutableStateOf<Long?>(null) }
    CtModalSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("广告标记", style = MaterialTheme.typography.titleLarge)
                Text("手动记录当前集的广告起止时间；之后播放到该区间会自动跳过。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                CtSurfaceCard(shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("自动跳过", style = MaterialTheme.typography.titleSmall)
                            Text("广告标记仅保存在本机",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(skipAds, onSkipAds)
                    }
                }
            }
            item {
                CtSurfaceCard(shape = RoundedCornerShape(16.dp), elevated = true) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (start == null) "当前 ${ctClock(positionMs)}" else "起点 ${ctClock(start!!)} · 当前 ${ctClock(positionMs)}",
                            style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val from = start
                                if (from == null) start = positionMs
                                else if (positionMs > from + 1_000) { onAdd(from, positionMs); start = null }
                            }, enabled = start == null || positionMs > start!! + 1_000, shape = RoundedCornerShape(12.dp)) {
                                Text(if (start == null) "记录广告起点" else "记录终点并保存")
                            }
                            if (start != null) TextButton(onClick = { start = null }) { Text("取消") }
                        }
                    }
                }
            }
            if (marks.isEmpty()) item {
                Text("当前集还没有广告标记。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(marks, key = { it.value("key").ifBlank { it.value("id") + it.optLong("startMs") } }) { mark ->
                val key = mark.value("key").ifBlank { mark.value("id") }
                CtSurfaceCard(shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${ctClock(mark.optLong("startMs"))} – ${ctClock(mark.optLong("endMs"))}",
                                style = MaterialTheme.typography.titleSmall)
                            Text("第 ${mark.optInt("index") + 1} 集", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDelete(key) }) {
                            Icon(painterResource(R.drawable.ic_clear), "删除广告标记", Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
