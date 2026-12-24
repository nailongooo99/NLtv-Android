package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException

@Composable
internal fun CtVodPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit, sources: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val available = state.sources.filter { it.value("url").isNotBlank() && it.value("key") != CT_BILI_SOURCE && tv.enabled(it) && (!tv.setting("filterAdult", false) || !it.optBoolean("isAdult")) }
    var selected by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var rows by remember { mutableStateOf(emptyList<CtVideo>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val src = available.firstOrNull { it.value("key") == selected } ?: available.firstOrNull()
    LaunchedEffect(src?.value("key"), page, retry) {
        rows = emptyList(); error = null
        if (src != null) {
            loading = true
            try { rows = tv.api.browse(src, page, tv.setting("filterAdult", false)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "加载失败" }
            finally { loading = false }
        }
    }
    LazyColumn(Modifier.fillMaxSize(),
        contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 12.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { picker = true }, modifier = Modifier.weight(1f),
                    enabled = available.isNotEmpty()) { Text(src?.value("name") ?: "选择来源", maxLines = 1) }
                TextButton(onClick = sources) { Text("源管理") }
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { item { CtMessage(it, error = true) { retry++ } } }
        if (!loading && error == null && rows.isEmpty()) item {
            CtMessage(if (src == null) "请先启用一个点播源" else "此页暂无影视")
        }
        items(rows, key = { it.key }) { video ->
            CtPosterCard(video, { open(video) }, Modifier.fillMaxWidth(), showSource = true)
        }
        if (src != null) item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { page-- }, enabled = page > 1 && !loading) { Text("上一页") }
                Text("第 $page 页")
                TextButton(onClick = { page++ }, enabled = rows.isNotEmpty() && !loading && page < 10000) { Text("下一页") }
            }
        }
    }
    if (picker) com.itos.coui.dialog.Dialog(onDismissRequest = { picker = false }, title = "选择点播源",
        confirmAction = com.itos.coui.dialog.CouiDialogAction("关闭", { picker = false })) {
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(available, key = { it.value("key") }) { source ->
                TextButton(onClick = { selected = source.value("key"); page = 1; picker = false },
                    modifier = Modifier.fillMaxWidth()) { Text(source.value("name")) }
            }
        }
    }
}
