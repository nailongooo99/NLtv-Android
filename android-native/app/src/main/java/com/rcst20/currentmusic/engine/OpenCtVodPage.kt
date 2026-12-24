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
    var sourceGroup by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf("") }
    var categoryOwner by rememberSaveable { mutableStateOf("") }
    var categories by remember { mutableStateOf(emptyList<CtVodCategory>()) }
    var text by rememberSaveable { mutableStateOf("") }
    var keyword by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<CtVodPageData?>(null) }
    val adultFilter = tv.setting("filterAdult", false)
    val available = state.sources.filter { it.optBoolean("localVod") && tv.enabled(it) &&
        !(adultFilter && CtVodSources.isAdultSource(it)) }
    val groups = linkedMapOf("" to "全部来源")
    available.flatMap(CtVodSources::categories).distinct().sorted().forEach { groups[it] = it }
    val sources = available.filter { sourceGroup.isBlank() || sourceGroup in CtVodSources.categories(it) }
    val source = sources.firstOrNull { it.value("key") == selected }

    LaunchedEffect(Unit) { tv.refreshLocalSources(); tv.sources() }
    LaunchedEffect(groups.keys.toList()) { if (sourceGroup !in groups) sourceGroup = "" }
    LaunchedEffect(sources.map { it.value("key") }) {
        if (source == null) { selected = sources.firstOrNull()?.value("key").orEmpty(); page = 1 }
    }
    LaunchedEffect(selected, adultFilter, source?.value("url"), retry) {
        categories = emptyList()
        if (categoryOwner != selected) { categoryOwner = selected; category = ""; page = 1 }
        if (source != null) {
            try {
                categories = tv.vod.categories(source, adultFilter)
                if (category.isNotBlank() && categories.none { it.id == category }) { category = ""; page = 1 }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* A source without a class list still supports ordinary browse. */ }
        }
    }
    val activeCategory = category.takeIf { categoryOwner == selected }.orEmpty()
    LaunchedEffect(selected, keyword, page, retry, adultFilter, source?.value("url"), activeCategory) {
        data = null; error = null
        if (source == null) { loading = false; return@LaunchedEffect }
        genre = ""
        loading = true
        try { data = tv.vod.browse(source, page, keyword, adultFilter, activeCategory) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "点播接口暂不可用，请切换来源" }
        finally { loading = false }
    }
    val allRows = data?.videos.orEmpty()
    fun genres(video: CtVideo) = video.typeName.split(Regex("[·,，/、|]+")).map(String::trim).filter(String::isNotBlank)
    val availableGenres = allRows.flatMap(::genres).distinct().sorted()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        CtChoiceMenu("来源类别", groups, sourceGroup) { sourceGroup = it; page = 1; category = "" }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                CtChoiceMenu("选择点播源", sources.associate { it.value("key") to it.value("name") }, selected) {
                    selected = it; page = 1; category = ""; categoryOwner = it
                }
            }
            TextButton(onClick = onSources) { Text("源管理") }
        }
        if (categories.isNotEmpty()) {
            val options = linkedMapOf("" to "全部影片").apply { categories.forEach { put(it.id, it.name) } }
            CtChoiceMenu("影片分类 / 题材", options, activeCategory) { category = it; categoryOwner = selected; page = 1 }
        }
        CtSearchBar(text, { text = it.take(200) }, "搜索当前来源", onSubmit = {
            keyword = text.trim(); page = 1; retry++
        }, onClear = { text = ""; keyword = ""; page = 1 })
        if (availableGenres.isNotEmpty()) {
            val options = linkedMapOf("" to "本页全部题材").apply { availableGenres.forEach { put(it, it) } }
            CtChoiceMenu("本页题材", options, genre) { genre = it }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        error?.let { CtMessage(it, error = true) { retry++ } }
        if (sources.isEmpty() && !loading) CtMessage("暂无启用的 MacCMS 点播来源，可在源管理中启用或导入。", retry = onSources)
        LazyVerticalGrid(columns = GridCells.Adaptive(132.dp), modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val rows = allRows.filter { genre.isBlank() || genre in genres(it) }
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
