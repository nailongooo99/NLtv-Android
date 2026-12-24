package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun CtSourcesPage(tv: OpenCtViewModel) {
    val state by tv.state.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        try { tv.sources() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
    }
    val enabledCount = state.sources.count { tv.enabled(it) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 10.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("点播源管理", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text("已启用 $enabledCount / ${state.sources.size} 个来源", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalButton(
                    onClick = { tv.testSources(state.sources) },
                    enabled = state.sources.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("检测全部") }
            }
        }
        item(key = "tip") {
            CtSurfaceCard {
                Text(
                    "连续失败 3 次会暂停搜索该源 10 分钟，测速成功后立即恢复；手动停用的来源会参与云同步。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
        state.biliNotice?.let { notice -> item(key = "bili-notice") { CtMessage(notice) } }
        if (error != null) item(key = "error") { CtMessage(error!!, error = true) { retry++ } }
        items(state.sources, key = { it.value("key") }) { source ->
            val key = source.value("key")
            val health = state.sourceHealth[key]
            val quarantined = tv.quarantined(key)
            val (badgeText, badgeTone) = when {
                key == CT_BILI_SOURCE -> "在线目录 · 流声引擎" to CtStatusTone.OK
                quarantined -> "自动隔离中" to CtStatusTone.ERROR
                health == null -> "尚未检测" to CtStatusTone.NEUTRAL
                health.contains("失败") || health.contains("超时") || health.contains("异常") || health.contains("不可用") -> health to CtStatusTone.ERROR
                health.contains("检测中") -> health to CtStatusTone.WARN
                else -> health to CtStatusTone.OK
            }
            CtSurfaceCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            ctSourceLabel(source.value("name")),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Switch(tv.enabled(source), { tv.toggleSource(key) })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtStatusBadge(badgeText, badgeTone, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.weight(1f))
                        if (key != CT_BILI_SOURCE) {
                            TextButton(
                                onClick = { tv.testSources(listOf(source)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("测速恢复") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CtLivePage(tv: OpenCtViewModel) {
    val state by tv.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var add by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<CtChannel>()) }
    var busy by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(emptyMap<String, JSONObject>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var removal by remember { mutableStateOf<JSONObject?>(null) }
    val sources = remember(state.revision) { tv.store?.map("live").orEmpty() }
    val source = sources.firstOrNull { it.value("id") == selected }
    LaunchedEffect(selected, retry) {
        channels = emptyList(); group = ""; status = emptyMap(); error = null
        if (source != null) {
            busy = true
            try { channels = tv.api.playlist(source.value("url")) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
            finally { busy = false }
        }
    }
    val filtered = channels.filter { (group.isEmpty() || it.group == group) && (query.isBlank() || it.name.contains(query, true)) }
    val shell = LocalShellPadding.current
    Column(Modifier.fillMaxSize().padding(top = shell.calculateTopPadding())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("电视直播", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (sources.isEmpty()) "自定义 M3U / M3U8 直播源" else "共 ${sources.size} 个直播源",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(onClick = { add = true }, shape = RoundedCornerShape(12.dp)) {
                Icon(painterResource(R.drawable.ic_add), null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("添加源")
            }
        }
        if (sources.isEmpty()) {
            Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 10.dp)) {
                CtEmptyState(
                    R.drawable.ic_tv, "还没有直播源",
                    "当前站点没有默认直播源。添加你自己的 M3U 播放列表后即可分组浏览和播放。",
                    actionLabel = "添加 M3U 源"
                ) { add = true }
            }
        } else {
            CtChips(sources.associate { it.value("id") to ctSourceLabel(it.value("name")) }, selected) { selected = it }
            if (source == null) {
                Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 10.dp)) {
                    CtEmptyState(R.drawable.ic_tv, "请选择直播源", "点击上方任意直播源胶囊加载频道列表。")
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let {
            Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 6.dp)) { CtMessage(it, error = true) { retry++ } }
        }
        if (channels.isNotEmpty()) {
            CtSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索频道名称",
                onSubmit = { focus.clearFocus() },
                onClear = { query = "" },
                modifier = Modifier.padding(horizontal = CtDimens.Page, vertical = 4.dp)
            )
            CtChips(mapOf("" to "全部分组") + channels.map { it.group }.distinct().associateWith { it }, group) { group = it }
        }
        source?.let { src ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (channels.isNotEmpty()) {
                    FilledTonalButton(
                        enabled = !probing && filtered.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            val urls = filtered.take(100).map { it.url }
                            scope.launch {
                                probing = true
                                try {
                                    val result = tv.api.call("/api/live/probe", body = json("urls" to JSONArray(urls)))
                                    status = status + result.optJSONArray("results")?.objects().orEmpty().associateBy { it.value("url") }
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { error = e.message }
                                finally { probing = false }
                            }
                        }
                    ) { Text(if (probing) "检测中…" else "检测频道 (${filtered.size.coerceAtMost(100)})") }
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { removal = src },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("删除此源") }
            }
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = CtDimens.Page, end = CtDimens.Page,
                top = 8.dp, bottom = shell.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.group + "|" + it.name }) { channel ->
                val result = status[channel.url]
                CtSurfaceCard(onClick = { OpenCtPlayerActivity.openLive(context, channel, state.owner) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .75f)) {
                            Icon(
                                painterResource(R.drawable.ic_tv), null,
                                Modifier.padding(10.dp).size(18.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(channel.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (channel.group.isNotBlank()) {
                                    Text(channel.group, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                if (result != null) {
                                    val ok = result.optBoolean("ok")
                                    val ms = result.optLong("ms")
                                    CtStatusBadge(
                                        if (ok) "$ms ms" else "不可用",
                                        if (!ok) CtStatusTone.ERROR else if (ms < 1200) CtStatusTone.OK else CtStatusTone.WARN
                                    )
                                }
                            }
                        }
                        Icon(painterResource(R.drawable.ic_play), "播放", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
    if (add) AlertDialog(
        onDismissRequest = { add = false }, title = { Text("添加直播源") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("名称") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(url, { url = it }, label = { Text("M3U / M3U8 地址") }, maxLines = 4, shape = RoundedCornerShape(14.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = url.isNotBlank(), onClick = {
                runCatching { tv.addLive(name, url) }.onSuccess { add = false; name = ""; url = ""; error = null }.onFailure { error = it.message }
            }) { Text("添加") }
        },
        dismissButton = { TextButton(onClick = { add = false }) { Text("取消") } }
    )
    removal?.let { src ->
        CtConfirm("删除直播源？", ctSourceLabel(src.value("name")), { removal = null }) {
            tv.remove("live", src.value("id")); selected = ""; removal = null
        }
    }
}
