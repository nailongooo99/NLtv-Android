package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ctVodPageSlots(tv: OpenCtViewModel, open: (CtVideo) -> Unit, onSources: () -> Unit, columnPage: String = "vod"): CtPageSlots {
    val state by tv.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf("") }
    var sourceGroup by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable(selected) { mutableStateOf("") }
    var categories by remember(selected) { mutableStateOf(emptyList<CtVodCategory>()) }
    var categoryUnavailable by remember(selected) { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var keyword by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<CtVodPageData?>(null) }
    val adultFilter = tv.setting("filterAdult", false)
    val availableSources = state.sources.filter { it.optBoolean("localVod") }
    val eligibleSources = availableSources.filter(tv::effectiveSource)
    LaunchedEffect(eligibleSources.map { it.value("key") }, state.networkEpoch) {
        tv.testSources(eligibleSources, force = false)
    }
    val enabledSources = eligibleSources.filter { it.value("key") in state.sourceLatencyMs }
        .sortedBy { state.sourceLatencyMs[it.value("key")] }
    val sources = enabledSources.filter { sourceGroup.isBlank() || ctSourceGroup(it) == sourceGroup }
    var genre by remember(selected, keyword, page, category) { mutableStateOf("") }
    val source = sources.firstOrNull { it.value("key") == selected }

    LaunchedEffect(Unit) { tv.refreshLocalSources(); tv.sources() }
    LaunchedEffect(enabledSources.map(::ctSourceGroup).distinct()) {
        if (sourceGroup.isNotBlank() && enabledSources.none { ctSourceGroup(it) == sourceGroup }) sourceGroup = ""
    }
    LaunchedEffect(sources.map { it.value("key") }) {
        if (source == null) { selected = sources.firstOrNull()?.value("key").orEmpty(); page = 1 }
    }
    LaunchedEffect(source?.value("key"), source?.value("url"), adultFilter, retry) {
        categories = emptyList(); categoryUnavailable = false
        if (source == null) return@LaunchedEffect
        try {
            categories = tv.vod.categories(source, adultFilter)
            if (category.isNotBlank() && categories.none { it.id == category }) { category = ""; page = 1 }
            categoryUnavailable = categories.isEmpty()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { categoryUnavailable = true }
    }
    LaunchedEffect(selected, keyword, page, category, retry, adultFilter, source?.value("url")) {
        data = null; error = null
        if (source == null) { loading = false; return@LaunchedEffect }
        loading = true
        try { data = tv.vod.browse(source, page, keyword, adultFilter, category) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "点播接口暂不可用，请切换来源" }
        finally { loading = false }
    }
    return CtPageSlots(header = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    CtPlaybackSourcePicker(tv, "选择点播源", selected, onSelect = { key ->
                        sourceGroup = ""
                        selected = key; category = ""; page = 1
                    }, allowEnable = true, candidates = availableSources, couiHeader = true)
                }
                TextButton(onClick = onSources) { Text("源管理") }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CtChoiceMenu("来源类型", linkedMapOf("" to "全部来源") +
                    enabledSources.map(::ctSourceGroup).distinct().sorted().associateWith { it }, sourceGroup, couiHeader = true) {
                    sourceGroup = it; page = 1
                }
                if (categories.isNotEmpty()) {
                    val names = categories.associate { it.id to it.name }
                    CtChoiceMenu("影片分类", linkedMapOf("" to "全部分类") + categories.associate {
                        it.id to (names[it.parent]?.let { parent -> "$parent · " }.orEmpty() + it.name)
                    }, category, couiHeader = true) { category = it; page = 1 }
                }
                val genres = data?.genresByKey?.values.orEmpty().flatten().distinct().sorted()
                if (genres.isNotEmpty()) CtChoiceMenu("本页题材", linkedMapOf("" to "全部题材（本页）") +
                    genres.associateWith { it }, genre, couiHeader = true) { genre = it }
            }
            if (categoryUnavailable && source != null)
                Text("当前来源未提供可用的分类目录，可继续搜索或按页浏览。", style = CtTheme.typography.bodySmall,
                    color = CtTheme.colorScheme.onSurfaceVariant)
            CtCouiSearchBar(text, { text = it.take(200) }, "搜索当前来源", onSubmit = {
                keyword = text.trim(); page = 1; retry++
            }, onClear = { text = ""; keyword = ""; page = 1 })
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            error?.let { CtMessage(it, error = true) { retry++ } }
            if (sources.isEmpty() && !loading) {
                val checking = eligibleSources.any { state.sourceHealth[it.value("key")] in listOf(null, "等待检测", "检测中") }
                CtMessage(if (checking) "正在检测可用点播源…" else "暂无连接成功的点播源，可调整网络线路或启用其他来源。", retry = onSources)
            }
        }
    }, body = {
        LazyVerticalGrid(columns = GridCells.Fixed(tv.columns(columnPage)), modifier = Modifier.fillMaxSize(),
            contentPadding = shellContentPadding(horizontal = 16.dp, extraTop = 12.dp, extraBottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(CtReleaseRules.posterGap(tv.columns(columnPage)).dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val rows = data?.videos.orEmpty().filter { genre.isBlank() || genre in data?.genresByKey?.get(it.key).orEmpty() }
            if (data != null && rows.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { CtMessage(if (genre.isBlank()) "此页暂无影片" else "此页没有匹配题材的影片") }
            items(rows, key = { it.key }) { video -> CtPosterCard(video, click = { open(video) }, showSource = false) }
            if (data != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { page-- }, enabled = page > 1) { Text("上一页") }
                    Text("$page / ${maxOf(page, data?.pageCount ?: 1)}")
                    OutlinedButton(onClick = { page++ }, enabled = page < (data?.pageCount ?: 1)) { Text("下一页") }
                }
            }
        }
    })
}
