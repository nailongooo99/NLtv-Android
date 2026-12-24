package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException

/** Browse one endpoint at a time, independent of the existing Discover and global search pages. */
@Composable
internal fun CtVodPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit, onSources: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var keyword by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<CtVodPageData?>(null) }
    val adultFilter = tv.setting("filterAdult", false)
    val sources = state.sources.filter { it.optBoolean("localVod") && tv.enabled(it) &&
        !(adultFilter && it.optBoolean("isAdult")) }
    val source = sources.firstOrNull { it.value("key") == selected }

    LaunchedEffect(Unit) { tv.refreshLocalSources(); tv.sources() }
    LaunchedEffect(sources.map { it.value("key") }) {
        if (source == null) { selected = sources.firstOrNull()?.value("key").orEmpty(); page = 1 }
    }
    LaunchedEffect(selected, keyword, page, retry, adultFilter, source?.value("url")) {
        data = null; error = null
        if (source == null) return@LaunchedEffect
        loading = true
        try { data = tv.vod.browse(source, page, keyword, adultFilter) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "点播接口暂不可用，请切换来源" }
        finally { loading = false }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                CtChoiceMenu("选择点播源", sources.associate { it.value("key") to it.value("name") }, selected) {
                    selected = it; page = 1
                }
            }
            TextButton(onClick = onSources) { Text("源管理") }
        }
        CtSearchBar(text, { text = it.take(200) }, "搜索当前来源", onSubmit = {
            keyword = text.trim(); page = 1; retry++
        }, onClear = { text = ""; keyword = ""; page = 1 })
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        error?.let { CtMessage(it, error = true) { retry++ } }
        if (sources.isEmpty() && !loading) CtMessage("暂无启用的 MacCMS 点播来源，可在源管理中启用或导入。", retry = onSources)
        LazyVerticalGrid(columns = GridCells.Adaptive(132.dp), modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val rows = data?.videos.orEmpty()
            if (data != null && rows.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { CtMessage("此页暂无影片") }
            items(rows, key = { it.key }) { video -> CtPosterCard(video, click = { open(video) }, showSource = false) }
            if (data != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { page-- }, enabled = page > 1) { Text("上一页") }
                    Text("$page / ${maxOf(page, data?.pageCount ?: 1)}")
                    OutlinedButton(onClick = { page++ }, enabled = page < (data?.pageCount ?: 1)) { Text("下一页") }
                }
            }
        }
    }
}
