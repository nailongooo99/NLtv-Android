package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtSearchPage(
    tv: OpenCtViewModel, open: (CtVideo) -> Unit, sources: () -> Unit,
    subject: CtVideo? = null, clearSubject: () -> Unit = {}
) {
    val state by tv.state.collectAsStateWithLifecycle()
    var word by rememberSaveable { mutableStateOf(state.query) }
    val prefs = LocalContext.current.getSharedPreferences(if (tv.privateSpace) "engine_style_private" else "engine_style", Context.MODE_PRIVATE)
    var sort by rememberSaveable {
        mutableStateOf(
            prefs.getString("openct_search_sort", null)
                ?.takeIf { it in listOf("combined", "quality", "latency") }
                ?: if (prefs.getBoolean("openct_quality_sort", false)) "quality" else "combined"
        )
    }
    var source by rememberSaveable { mutableStateOf("") }
    var merge by rememberSaveable { mutableStateOf(true) }
    var pickedId by rememberSaveable(state.query) { mutableStateOf<String?>(null) }
    var clearHistory by remember { mutableStateOf(false) }
    var hot by remember { mutableStateOf(emptyList<String>()) }
    var candidates by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    val history = remember(state.revision) { tv.store?.list("searchHistory").orEmpty() }
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    // External searches (including same-route navigation) update the controlled field.
    LaunchedEffect(state.query) { word = state.query; source = ""; merge = true; pickedId = null }
    LaunchedEffect(Unit) {
        prefs.edit().putString("openct_search_sort", sort).apply()
        if (tv.privateSpace) return@LaunchedEffect
        try {
            hot = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly"))
                .optJSONArray("items")?.objects().orEmpty().map { it.value("title") }
                .filter(String::isNotBlank).distinct().take(10)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Optional discovery data. */ }
    }
    LaunchedEffect(word, history, hot) {
        candidates = emptyList()
        if (word.isNotBlank()) {
            delay(250)
            val query = word.trim()
            candidates = (history.map { it to "历史" } + hot.map { it to "豆瓣热榜" })
                .filter { it.first.contains(query, ignoreCase = true) }.distinctBy { it.first }.take(8)
        }
    }
    val submit: (String) -> Unit = { query ->
        clearSubject()
        word = query; source = ""; pickedId = null; candidates = emptyList()
        if (query.isNotBlank()) focus.clearFocus()
        tv.search(query)
    }
    LaunchedEffect(state.revision, source) {
        if (source.isNotBlank() && !tv.playbackSource(source)) { source = ""; pickedId = null }
    }
    LaunchedEffect(state.videos.map { it.source }.distinct(), state.networkEpoch) {
        val keys = state.videos.map { it.source }.toSet()
        tv.testSources(state.sources.filter { it.value("key") in keys && tv.playbackSource(it.value("key")) }, force = false)
    }
    val rawResults = remember(state.videos, state.query, source, merge, sort, state.searching, state.timings, state.revision, state.sourceLatencyMs, state.networkEpoch, subject) {
        ctSearchGroups(
            state.videos.filter { tv.visibleVideo(it) && tv.verifiedSearchSource(it.source) }.map { tv.restoreSubject(it, subject) }, state.query, source, merge, sort,
            stableOrder = state.searching, timings = state.timings
        )
    }
    // Append new groups during streaming; response arrivals never reshuffle existing cards.
    val streamingOrder = remember(state.query, source, merge) { linkedMapOf<String, Int>() }
    val results = if (state.searching) {
        rawResults.forEach { if (it.id !in streamingOrder) streamingOrder[it.id] = streamingOrder.size }
        rawResults.sortedBy { streamingOrder[it.id] }
    } else rawResults
    val showCandidates = candidates.isNotEmpty() && (!state.searched || word.trim() != state.query.trim())

    CtPinnedPageHeader(header = {
        CtSearchBar(
            value = word,
            onValueChange = { value ->
                clearSubject(); word = value
                if (value.isBlank()) { tv.resetSearch(); source = ""; pickedId = null }
            },
            placeholder = "搜索影视、番剧或剧集",
            onSubmit = { submit(word) },
            onClear = {
                clearSubject(); word = ""; tv.resetSearch(); source = ""; pickedId = null; focusRequester.requestFocus()
            },
            modifier = Modifier.padding(horizontal = CtDimens.Page, vertical = 6.dp).focusRequester(focusRequester)
        )
        CtFilterRow {
            CtFilterPill("合并同名", merge) { merge = !merge; pickedId = null }
            CtChoiceMenu("排序", linkedMapOf("combined" to "综合排序", "quality" to "画质降序", "latency" to "延时优先"), sort) {
                sort = it; prefs.edit().putString("openct_search_sort", it).putBoolean("openct_quality_sort", it == "quality").apply()
            }
            if (state.searched) CtPlaybackSourcePicker(tv, "播放来源", source,
                onSelect = { source = it; pickedId = null }, allOption = true)
            CtFilterPill("来源管理", leadingIcon = R.drawable.ic_settings, onClick = sources)
        }
    }) {
        val emptyQuery = word.isBlank()
        val reduced = LocalReducedMotion.current
        AnimatedContent(
            targetState = emptyQuery,
            transitionSpec = {
                EngineMotion.tabTransition(direction = if (targetState) -1 else 1, reduced = reduced)
            },
            modifier = Modifier.fillMaxSize(),
            label = "ct-search-stage"
        ) { isIdle ->
        if (isIdle) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 14.dp, extraBottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                item(key = "history") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CtSectionHeader("最近搜索") {
                            if (history.isNotEmpty()) TextButton(onClick = { clearHistory = true }) { Text("清空") }
                        }
                        if (history.isEmpty()) {
                            Text("还没有搜索记录，输入片名或从下方热榜直接开始。", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                history.forEach { q ->
                                    CtFilterPill(
                                        label = q,
                                        trailingIcon = R.drawable.ic_clear,
                                        trailingDescription = "删除搜索记录 $q",
                                        onTrailingClick = { tv.removeSearchHistory(q) },
                                        onClick = { submit(q) }
                                    )
                                }
                            }
                        }
                    }
                }
                if (hot.isNotEmpty()) item(key = "hot") {
                    val dark = CtTheme.colorScheme.background.luminance() < .5f
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CtSectionHeader("豆瓣热榜")
                        CtSurfaceCard {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                hot.chunked(2).forEachIndexed { rowIdx, pair ->
                                    if (rowIdx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = CtTheme.colorScheme.outlineVariant.copy(alpha = .35f))
                                    Row(Modifier.fillMaxWidth()) {
                                        pair.forEachIndexed { colIdx, title ->
                                            val rank = rowIdx * 2 + colIdx + 1
                                            val rankColor = if (rank == 1) CtTheme.colorScheme.tertiary else CtTheme.colorScheme.onSurfaceVariant
                                            Row(
                                                Modifier.weight(1f)
                                                    .engineFocusRing(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                                    .clickable { submit(title) }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    rank.toString(),
                                                    style = CtTheme.typography.titleSmall,
                                                    fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
                                                    color = rankColor
                                                )
                                                Text(
                                                    title,
                                                    style = CtTheme.typography.bodyMedium,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            CtPinnedPageHeader(header = {
                if (showCandidates) {
                    CtSurfaceCard(Modifier.padding(horizontal = CtDimens.Page, vertical = 6.dp)) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            candidates.take(6).forEachIndexed { idx, (title, origin) ->
                                if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = CtTheme.colorScheme.outlineVariant.copy(alpha = .35f))
                                Row(
                                    Modifier.fillMaxWidth()
                                        .engineFocusRing(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                        .clickable { submit(title) }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(painterResource(R.drawable.ic_search), null, Modifier.size(15.dp), tint = CtTheme.colorScheme.onSurfaceVariant)
                                    Text(title, style = CtTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp), color = CtTheme.colorScheme.surfaceContainerHigh) {
                                        Text(origin, style = CtTheme.typography.labelSmall, color = CtTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.searched) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${results.size} 部影片 · ${results.sumOf { it.sources.size }} 条片源${if (state.searching) " · 搜索中" else ""}",
                            style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                        )
                        if (state.searching) TextButton(onClick = tv::cancelSearch) { Text("暂停") }
                    }
                    state.searchMessage?.let {
                        Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 4.dp)) { CtMessage(it) { tv.search(state.query) } }
                    }
                    if (state.failures.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CtStatusBadge("${state.failures.size} 个来源未返回", CtStatusTone.WARN)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = tv::restoreSearchSources, enabled = !state.searching) { Text("恢复并重试") }
                        }
                    }
                }
            }) {
                if (state.searched) {
                    if (!state.searching && results.isEmpty() && state.searchMessage == null) {
                        Box(Modifier.padding(shellTopPadding()).padding(horizontal = CtDimens.Page, vertical = 14.dp)) {
                            CtEmptyState(R.drawable.ic_search, "没有找到相关影片", "请更换关键词，或前往点播源管理启用其他来源。", actionLabel = "管理来源", onAction = sources)
                        }
                    } else {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            LazyVerticalGrid(
                                GridCells.Fixed(tv.columns("search")),
                                contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 12.dp, extraBottom = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(CtReleaseRules.posterGap(tv.columns("search")).dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                items(results, key = { it.id }) { group ->
                                    CtPosterCard(
                                        group.displayVideo, {
                                            if (group.sources.size == 1) open(group.withDoubanSubject(group.video)) else pickedId = group.id
                                        }, Modifier.fillMaxWidth(), showSource = false, sourceCount = group.sourceCount,
                                        showQualities = group.video.source != CT_BILI_SOURCE
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
    if (clearHistory) CtConfirm("清空搜索历史？", "仅删除当前空间的最近搜索记录，无法撤销。", { clearHistory = false }) {
        tv.clearSearchHistory(); clearHistory = false
    }
    results.firstOrNull { it.id == pickedId }?.let { group ->
        CtSearchSourceSheet(group, tv, onSelect = { pickedId = null; open(it) }, onDismiss = { pickedId = null }, quarantined = tv::quarantined)
    }
}

@Composable
internal fun CtSearchSourceSheet(
    group: CtSearchGroup, tv: OpenCtViewModel, onSelect: (CtVideo) -> Unit, onDismiss: () -> Unit,
    quarantined: (String) -> Boolean = { false }
) {
    val state by tv.state.collectAsStateWithLifecycle()
    val candidates = group.sources.filter { tv.playbackSource(it.source) && tv.visibleVideo(it) }
    LaunchedEffect(candidates.map { it.source }, state.networkEpoch) {
        while (true) {
            tv.testSources(state.sources.filter { source -> candidates.any { it.source == source.value("key") } }, force = true)
            delay(30_000)
        }
    }
    val available = candidates.filter { state.sourceLatencyMs.containsKey(it.source) && !quarantined(it.source) }
    val ordered = available.sortedBy { state.sourceLatencyMs[it.source] ?: Long.MAX_VALUE }
    CtModalSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 560.dp),
            contentPadding = PaddingValues(CtDimens.Page),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(group.video.title, style = CtTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("选择播放来源 · ${available.size} 个来源", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                    Text("实时测速 · 延迟从低到高", style = CtTheme.typography.labelMedium)
                }
            }
            if (ordered.isEmpty()) item {
                CtMessage(if (candidates.any { state.sourceHealth[it.source] in listOf(null, "等待检测", "检测中") })
                    "正在检测可用来源…" else "暂无连接成功且取得延迟的播放来源",
                    retry = { tv.testSources(state.sources.filter { source -> candidates.any { it.source == source.value("key") } }) })
            }
            items(ordered.map(group::withDoubanSubject), key = { it.key }) { video ->
                val latency = state.sourceLatencyMs[video.source]
                val (statusText, statusTone) = when {
                    quarantined(video.source) -> "隔离中" to CtStatusTone.ERROR
                    latency != null -> tv.latencyLabel(video.source) to (if (latency < 1200) CtStatusTone.OK else CtStatusTone.WARN)
                    else -> tv.latencyLabel(video.source) to CtStatusTone.NEUTRAL
                }
                CtSurfaceCard(onClick = { onSelect(video) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                ctSourceLabel(video.sourceName),
                                style = CtTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            CtStatusBadge(statusText, statusTone)
                        }
                        Text(tv.routeLabel(video.source), style = CtTheme.typography.labelSmall, color = CtTheme.colorScheme.onSurfaceVariant)
                        if (video.source == CT_BILI_SOURCE) {
                            Text("番剧目录 · 本机直连", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                        } else {
                            CtMediaBadges(video.videoQuality, video.audioQuality)
                            CtRatingBadge(video)
                        }
                        if (video.meta.isNotBlank()) {
                            Text(video.meta, style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
