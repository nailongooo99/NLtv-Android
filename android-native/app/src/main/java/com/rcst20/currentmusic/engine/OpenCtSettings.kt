package com.rcst20.currentmusic.engine

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtSettingsPage(tv: OpenCtViewModel, appearance: EngineAppearance,
    sources: () -> Unit, history: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var importText by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf("") }
    var showBiliAccount by remember { mutableStateOf(false) }
    var filterAuth by remember { mutableStateOf(false) }
    var changeLock by remember { mutableStateOf(false) }
    var showDanmakuSettings by remember { mutableStateOf(false) }
    var showColumns by rememberSaveable { mutableStateOf(false) }
    var autoCleanup by rememberSaveable { mutableStateOf(false) }
    val danmakuPrefs = remember(context) { OpenCtDanmakuPrefs(context) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val raw = tv.store?.export().orEmpty()
            scope.launch {
                try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(raw.toByteArray(Charsets.UTF_8)) } ?: error("无法写入备份") }; status = "备份已导出" }
                catch (e: CancellationException) { throw e } catch (_: Exception) { status = "无法导出，请重新选择文件位置" }
            }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val owner = state.owner
            try {
                val raw = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (output.size() <= 4_000_000) { val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n) }
                    val bytes = output.toByteArray()
                    require(bytes.size <= 4_000_000) { "备份文件过大" }
                    bytes.toString(Charsets.UTF_8)
                } ?: error("无法读取备份") }
                if (tv.state.value.owner == owner) { status = "已导入 ${tv.store?.import(raw) ?: 0} 条记录"; tv.refreshLocalSources() }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { status = "无法导入，请检查备份格式和文件大小" }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 12.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)) {
        if (!tv.privateSpace) item(key = "bili") {
            CtSettingsGroup("播放服务") {
                val biliDesc = if (state.biliLocalConnected) {
                    val vip = state.biliLocalVipLabel.ifBlank { if (state.biliLocalVip) "大会员" else "普通账号" }
                    val mode = "本机直连"
                    "已绑定 ${state.biliLocalName}（$vip）· $mode"
                } else "扫码或网页登录自己的 B 站账号，用手机本地网络直连播番"
                CtSettingsRow("哔哩哔哩本机直连", biliDesc, R.drawable.ic_qr) { showBiliAccount = true }
            }
        }
        if (state.message != null || status != null) item(key = "status") {
            CtMessage(status ?: state.message.orEmpty())
        }
        item(key = "playback") {
            CtSettingsGroup("播放与内容") {
                CtSettingsToggle("自动连播", "一集结束后继续播放下一集", tv.setting("autoplayNext", true)) { tv.setSetting("autoplayNext", it) }
                CtSettingsDivider()
                CtSettingsToggle("打开即全屏", "进入播放器后横屏观看", tv.setting("startFullscreen", false)) { tv.setSetting("startFullscreen", it) }
                CtSettingsDivider()
                if (!tv.privateSpace) {
                    CtSettingsToggle("过滤成人内容", "", tv.setting("filterAdult", true)) { enabled ->
                        if (enabled) tv.setSetting("filterAdult", true) else filterAuth = true
                    }
                    CtSettingsDivider()
                } else {
                    CtSettingsRow("更改空间锁", "使用设备指纹、面容或 4 / 6 位数字密码", R.drawable.ic_privacy_lock) { changeLock = true }
                    CtSettingsDivider()
                    CtSettingsRow("立即锁定", "返回主空间并结束本空间播放", R.drawable.ic_privacy_lock) { CtPrivacySession.closePrivate() }
                    CtSettingsDivider()
                }
                CtSettingsToggle("自动跳过广告", "播放到手动标记的广告区间时自动跳过", tv.setting("skipAds", true)) { tv.setSetting("skipAds", it) }
                CtSettingsDivider()
                if (!tv.privateSpace) {
                    CtSettingsToggle("B 站弹幕默认开启", "匹配到 B 站视频后自动显示弹幕", tv.setting("danmakuOn", true)) { tv.setSetting("danmakuOn", it) }
                    CtSettingsDivider()
                    CtSettingsRow("弹幕显示设置", "透明度、字号、速度、显示区域与类型屏蔽", R.drawable.ic_messages) { showDanmakuSettings = true }
                    CtSettingsDivider()
                }
                CtSettingsRow("播放源管理", "启用来源、检测连接与恢复搜索", R.drawable.ic_tv, onClick = sources)
                CtSettingsDivider()
                CtSettingsRow("观看历史", "继续观看并管理播放进度", R.drawable.ic_clock, onClick = history)
            }
        }
        if (!tv.privateSpace) item(key = "data") {
            CtSettingsGroup("数据与备份") {
                CtSettingsRow("导出备份", if (tv.privateSpace) "仅本空间数据；导出文件未加密，请妥善保管" else "收藏、进度与设置；不包含登录凭据", R.drawable.ic_download) { export.launch(if (tv.privateSpace) "NLtv-private-backup.json" else "NLtv-backup.json") }
                CtSettingsDivider()
                CtSettingsRow("导入备份文件", "合并 CurrentTV / OpenCT JSON 备份", R.drawable.ic_import) { importFile.launch(arrayOf("application/json", "text/plain")) }
                CtSettingsDivider()
                CtSettingsRow("粘贴备份导入", "从文本恢复本机观影数据", R.drawable.ic_book) { text = ""; importText = true }
            }
        }
        item(key = "appearance") {
            CtSettingsGroup("外观") {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("主题", style = CtTheme.typography.labelLarge, color = CtTheme.colorScheme.onSurfaceVariant)
                    CtCouiSegments(
                        options = ThemeChoice.entries.associate { it.name to it.label },
                        selected = appearance.theme.name,
                        onSelect = { id -> ThemeChoice.entries.firstOrNull { it.name == id }?.let { appearance.theme(it) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                CtSettingsDivider()
                CtSettingsRow("列表显示列数", "分别设置各影片列表，每页 2–5 列", R.drawable.ic_library) { showColumns = true }
            }
        }
        item(key = "cleanup") {
            CtSettingsGroup("记录管理") {
                CtSettingsRow("清空观看进度", "仅删除本机记录", R.drawable.ic_clock, danger = true) { confirm = "watch" }
                CtSettingsDivider()
                CtSettingsRow("清空收藏", "仅删除本机记录", R.drawable.ic_heart, danger = true) { confirm = "favorites" }
                CtSettingsDivider()
                CtSettingsRow("清空广告标记", "删除所有手动标记的广告区间", R.drawable.ic_clock, danger = true) { confirm = "adMarks" }
                CtSettingsDivider()
                CtSettingsRow("清空搜索记录", "仅删除当前空间的搜索记录", R.drawable.ic_search, danger = true) { confirm = "searchHistory" }
                if (tv.privateSpace) {
                    CtSettingsDivider()
                    CtSettingsRow("退出隐私空间时自动清理", "锁定或退出时清理所选记录", R.drawable.ic_privacy_lock) { autoCleanup = true }
                }
            }
        }
        if (!tv.privateSpace) item(key = "notice") {
            Text("B 站目录由流声引擎提供；播放使用已绑定的本机 B 站账号直连（凭据仅加密保存在本机，不上传服务器）。地区、会员或 DRM 限制会提示并提供官方入口。内容由已配置的第三方来源提供，请遵守来源许可与当地法律。",
                style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
    if (showColumns) CtModalSheet(onDismissRequest = { showColumns = false }) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("列表显示列数", style = CtTheme.typography.titleLarge) }
            items(5) { index ->
                val (page, label) = listOf("home" to "首页", "discover" to "发现页", "search" to "搜索结果页",
                    "vod" to "影视点播页", "favorites" to "收藏页")[index]
                val selected = remember(state.revision, page) { tv.columns(page) }
                Text(label, style = CtTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (2..5).forEach { count ->
                        FilterChip(selected = selected == count, onClick = { tv.setColumns(page, count) },
                            label = { Text("${count}列") })
                    }
                }
            }
        }
    }
    if (autoCleanup && tv.privateSpace) CtModalSheet(onDismissRequest = { autoCleanup = false }) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("退出隐私空间时自动清理", style = CtTheme.typography.titleLarge) }
            item { Text("可独立选择；自动锁定、主动退出均适用。清理后无法恢复。") }
            item {
                val cleanupWatch = remember(state.revision) { tv.setting("clearWatchOnExit", false) }
                CtSettingsToggle("观看历史", "删除观看进度", cleanupWatch) { tv.setSetting("clearWatchOnExit", it) }
            }
            item {
                val cleanupSearch = remember(state.revision) { tv.setting("clearSearchOnExit", false) }
                CtSettingsToggle("搜索记录", "删除最近搜索", cleanupSearch) { tv.setSetting("clearSearchOnExit", it) }
            }
            item { Button(onClick = { autoCleanup = false }, modifier = Modifier.fillMaxWidth()) { Text("完成") } }
        }
    }
    if (filterAuth && !tv.privateSpace) CtPrivacyAccessDialog(filterOnly = true,
        onDismiss = { filterAuth = false }, onGranted = { filterAuth = false; CtPrivacySession.relaxFilter() })
    if (changeLock && tv.privateSpace && CtPrivacySession.state.value.open) CtPrivacyAccessDialog(changeLock = true,
        onDismiss = { changeLock = false }, onGranted = { changeLock = false })
    if (showBiliAccount) CtBiliAccountSheet(tv, onDismiss = { showBiliAccount = false })
    if (showDanmakuSettings) CtDanmakuSettingsSheet(danmakuPrefs) { showDanmakuSettings = false }
    if (importText) CtDialog(
        onDismissRequest = { importText = false }, title = "导入 CurrentTV / OpenCT 数据",
        confirmAction = CtDialogAction("合并导入", enabled = text.isNotBlank(), onClick = {
                runCatching { tv.store?.import(text) }.onSuccess { status = "已导入 ${it ?: 0} 条记录"; tv.refreshLocalSources(); importText = false }
                    .onFailure { status = "备份格式无效，请检查 JSON 内容" }
            }),
        dismissAction = CtDialogAction("取消", { importText = false })
    ) {
        Column {
            Text("与本机数据合并，观看历史保留最近播放记录。")
            CtTextField(text, { if (it.length <= 4_000_000) text = it }, title = "备份 JSON", minLines = 4, maxLines = 8)
            status?.let { Text(it) }
        }
    }
    if (confirm.isNotBlank()) CtConfirm(when (confirm) { "watch" -> "清空观看进度？"; "adMarks" -> "清空广告标记？"; "searchHistory" -> "清空搜索记录？"; else -> "清空收藏？" },
        "此操作仅删除本机记录，无法撤销。", { confirm = "" }) {
        tv.clear(confirm); confirm = ""
    }
}
