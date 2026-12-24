package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtSourcesPage(tv: OpenCtViewModel) {
    val state by tv.state.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var paste by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var bulkConfirm by rememberSaveable { mutableStateOf("") }
    var removeVod by remember { mutableStateOf<JSONObject?>(null) }
    var filter by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            require(out.size() <= CtVodSources.MAX_IMPORT) { "源文件过大" }
                        }
                        out.toString("UTF-8")
                    } ?: error("无法读取源文件")
                }
                notice = "已新增 ${tv.importVod(raw)} 个点播源（重复地址自动跳过）"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = e.message ?: "导入失败" }
        }
    }
    LaunchedEffect(retry) {
        tv.refreshLocalSources()
        error = null
        try { tv.sources() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message }
    }
    val enabledCount = state.sources.count { tv.enabled(it) }
    val adultCount = state.sources.count(CtVodSources::isAdultSource)
    val filteringAdult = tv.setting("filterAdult", false)
    val categoryOptions = linkedMapOf("" to "全部类别", "regular" to "非成人来源", "adult" to "成人内容")
    state.sources.filterNot(CtVodSources::isAdultSource).flatMap(CtVodSources::categories).distinct().sorted()
        .forEach { categoryOptions[it] = it }
    val visibleSources = state.sources.filter { source ->
        val matchCategory = when (category) {
            "" -> true
            "regular" -> !CtVodSources.isAdultSource(source)
            "adult" -> CtVodSources.isAdultSource(source)
            else -> category in CtVodSources.categories(source)
        }
        matchCategory && (filter.isBlank() || listOf("name", "url", "aliases", "categories").any { source.value(it).contains(filter, true) })
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 10.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("已启用 $enabledCount / ${state.sources.size} 个来源", style = CtTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { bulkConfirm = "enableAll" }, enabled = state.sources.isNotEmpty()) { Text("一键启用全部") }
                    FilledTonalButton(onClick = { bulkConfirm = "disableAll" }, enabled = state.sources.isNotEmpty()) { Text("一键禁用全部") }
                    OutlinedButton(onClick = { bulkConfirm = "enableAdult" }, enabled = adultCount > 0) { Text("一键启用成人内容") }
                    OutlinedButton(onClick = { bulkConfirm = "disableAdult" }) { Text("一键禁用成人内容") }
                    FilledTonalButton(onClick = { tv.testSources(state.sources) }, enabled = state.sources.isNotEmpty()) { Text("检测全部") }
                    OutlinedButton(onClick = { text = ""; notice = null; paste = true }) { Text("粘贴点播源") }
                    OutlinedButton(onClick = { importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("导入文件") }
                }
                CtTextField(filter, { filter = it.take(200) }, modifier = Modifier.fillMaxWidth(), placeholder = "筛选名称或接口地址", singleLine = true)
                CtChoiceMenu("来源类别", categoryOptions, category) { category = it }
                Text("显示 ${visibleSources.size} 个 · 内容过滤${if (filteringAdult) "已开启" else "已关闭"}",
                    style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                notice?.let { CtMessage(it) }
            }
        }
        item(key = "tip") {
            CtSurfaceCard {
                Text(
                    "连续失败 3 次会暂停搜索该源 10 分钟。新增接口默认关闭；成人标记来源默认关闭。一键禁用全部会停止后续搜索；成人内容操作同步内容过滤，普通源开关不变。",
                    style = CtTheme.typography.bodySmall,
                    color = CtTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
        state.biliNotice?.let { notice -> item(key = "bili-notice") { CtMessage(notice) } }
        if (error != null) item(key = "error") { CtMessage(error!!, error = true) { retry++ } }
        items(visibleSources, key = { it.value("key") }) { source ->
            val key = source.value("key")
            val health = state.sourceHealth[key]
            val quarantined = tv.quarantined(key)
            val (badgeText, badgeTone) = when {
                key == CT_BILI_SOURCE -> "在线目录 · 流声引擎" to CtStatusTone.OK
                quarantined -> "自动隔离中" to CtStatusTone.ERROR
                health == null -> "尚未检测" to CtStatusTone.NEUTRAL
                health.contains("失败") || health.contains("超时") || health.contains("异常") || health.contains("不可用") -> health to CtStatusTone.ERROR
                health.contains("检测中") || health.contains("等待检测") -> health to CtStatusTone.WARN
                else -> health to CtStatusTone.OK
            }
            CtSurfaceCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            ctSourceLabel(source.value("name")),
                            modifier = Modifier.weight(1f),
                            style = CtTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Switch(tv.enabled(source), { tv.toggleSource(key) })
                    }
                    if (source.value("url").isNotBlank()) Text(source.value("url"), style = CtTheme.typography.bodySmall,
                        color = CtTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val adult = CtVodSources.isAdultSource(source)
                    Text(CtVodSources.categories(source).joinToString(" · ") +
                        if (adult && filteringAdult) " · 已被内容过滤" else if (source.optBoolean("needsVerification")) " · 协议待实测" else if (source.optBoolean("mixedCatalog")) " · 混合目录，按影片过滤" else "",
                        color = if (adult) CtTheme.colorScheme.error else CtTheme.colorScheme.onSurfaceVariant,
                        style = CtTheme.typography.labelSmall)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtStatusBadge(badgeText, badgeTone, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.weight(1f))
                        if (key != CT_BILI_SOURCE) {
                            TextButton(
                                onClick = { tv.testSources(listOf(source)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("测速恢复") }
                            if (source.optBoolean("custom")) TextButton(onClick = { removeVod = source }) { Text("删除") }
                        }
                    }
                }
            }
        }
    }
    if (paste) CtDialog(onDismissRequest = { paste = false }, title = "导入自定义点播源",
        confirmAction = CtDialogAction("导入", enabled = text.isNotBlank(), onClick = {
            runCatching { tv.importVod(text) }
                .onSuccess { notice = "已新增 $it 个点播源（重复地址自动跳过）"; paste = false }
                .onFailure { notice = it.message }
        }), dismissAction = CtDialogAction("取消", { paste = false })) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("支持 HTTP / HTTPS 接口、每行名称,地址、MacCMS / LibreTV JSON 与 TVBox 普通接口配置；不执行爬虫或脚本。HTTP 接口经现有 OpenCT HTTPS 代理访问。")
            CtTextField(text, { if (it.length <= CtVodSources.MAX_IMPORT) text = it }, title = "接口地址或配置", minLines = 3, maxLines = 8)
            notice?.let { Text(it, color = CtTheme.colorScheme.error) }
        }
    }
    if (bulkConfirm.isNotBlank()) {
        val action = bulkConfirm
        val (title, description) = when (action) {
            "enableAll" -> "启用全部点播来源？" to "会启用所有来源；全局内容过滤保持原设置。"
            "disableAll" -> "禁用全部点播来源？" to "停止来源搜索和点播浏览，收藏及观看记录不受影响。"
            "enableAdult" -> "启用成人内容来源？" to "仅适用于成年人。此操作开启已标记的成人来源并关闭全局成人内容过滤；普通来源的开关不变。"
            else -> "禁用成人内容来源？" to "关闭已标记的成人来源并开启内容过滤；普通来源的开关不变。来源未标记内容无法保证完全过滤。"
        }
        CtConfirm(title, description, { bulkConfirm = "" }) {
            when (action) {
                "enableAll" -> { tv.enableAllSources(); notice = "已启用全部来源" }
                "disableAll" -> { tv.disableAllSources(); notice = "已禁用全部来源" }
                "enableAdult" -> { tv.setAdultSources(true); notice = "已启用成人来源，内容过滤已关闭" }
                else -> { tv.setAdultSources(false); notice = "已禁用成人来源，内容过滤已开启" }
            }
            bulkConfirm = ""
        }
    }
    removeVod?.let { source -> CtConfirm("删除自定义点播源？", source.value("name"), { removeVod = null }) {
        tv.removeVod(source.value("key")); removeVod = null
    } }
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
    val sources = remember(state.revision) { tv.liveSources() }
    val source = sources.firstOrNull { it.value("id") == selected }
    LaunchedEffect(sources) {
        if (selected.isBlank() || sources.none { it.value("id") == selected }) selected = (sources.firstOrNull { it.value("url").startsWith("https://") } ?: sources.firstOrNull())?.value("id").orEmpty()
    }
    LaunchedEffect(selected, retry) {
        channels = emptyList(); group = ""; status = emptyMap(); error = null
        if (source != null) {
            busy = true
            try { channels = tv.loadLive(source.value("url")) }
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
                Text("电视直播", style = CtTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (sources.isEmpty()) "自定义 M3U / M3U8 直播源" else "共 ${sources.size} 个直播源",
                    style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = { tv.restoreLivePresets() }) { Text("恢复预设") }
            FilledTonalButton(onClick = { add = true }) {
                Icon(ctIconPainter(R.drawable.ic_add), null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("添加源")
            }
        }
        if (sources.isEmpty()) {
            Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 10.dp)) {
                CtEmptyState(
                    R.drawable.ic_tv, "还没有直播源",
                    "添加自己的 M3U 或 TXT 播放列表，或恢复预设。",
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
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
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
                    colors = ButtonDefaults.textButtonColors(contentColor = CtTheme.colorScheme.error)
                ) { Text(if (src.optBoolean("preset")) "隐藏预设" else "删除此源") }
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
            items(filtered, key = { it.group + "|" + it.name + "|" + it.url }) { channel ->
                val result = status[channel.url]
                CtSurfaceCard(onClick = { OpenCtPlayerActivity.openLive(context, channel, state.owner) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = CtTheme.colorScheme.secondaryContainer.copy(alpha = .75f)) {
                            Icon(
                                ctIconPainter(R.drawable.ic_tv), null,
                                Modifier.padding(10.dp).size(18.dp),
                                tint = CtTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(channel.name, style = CtTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (channel.group.isNotBlank()) {
                                    Text(channel.group, style = CtTheme.typography.labelSmall, color = CtTheme.colorScheme.onSurfaceVariant, maxLines = 1)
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
                        Icon(ctIconPainter(R.drawable.ic_play), "播放", Modifier.size(18.dp), tint = CtTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
    if (add) CtDialog(
        onDismissRequest = { add = false }, title = "添加直播源",
        confirmAction = CtDialogAction("添加", enabled = url.isNotBlank(), onClick = {
                runCatching { tv.addLive(name, url) }.onSuccess { add = false; name = ""; url = ""; error = null }.onFailure { error = it.message }
            }),
        dismissAction = CtDialogAction("取消", { add = false })
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CtTextField(name, { name = it }, title = "名称", singleLine = true)
            CtTextField(url, { url = it }, title = "M3U / M3U8 / TXT 地址", maxLines = 4)
            error?.let { Text(it, color = CtTheme.colorScheme.error) }
        }
    }
    removal?.let { src ->
        CtConfirm("删除直播源？", ctSourceLabel(src.value("name")), { removal = null }) {
            tv.removeLive(src); selected = ""; removal = null
        }
    }
}
