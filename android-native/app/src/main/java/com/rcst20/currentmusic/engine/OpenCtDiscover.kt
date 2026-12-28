package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal val ctHotLists = linkedMapOf(
    "douban_movie_weekly" to "电影周榜", "douban_tv_chinese" to "国产剧周榜",
    "douban_tv_global" to "海外剧周榜", "douban_show_chinese" to "国内综艺",
    "douban_show_global" to "海外综艺", "baidu_teleplay" to "百度热播剧"
)

private val ctDiscoverSections = listOf("热榜", "豆瓣", "番剧")
private val ctDoubanTypes = linkedMapOf("movie" to "电影", "tv" to "剧集", "show" to "综艺")
private val ctDoubanTags = listOf(
    "热门", "最新", "经典", "豆瓣高分", "冷门佳片", "华语", "欧美", "韩国", "日本",
    "动作", "喜剧", "爱情", "科幻", "悬疑"
).associateWith { it }
private val ctWeekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    .mapIndexed { index, label -> index.toString() to label }.toMap()
private val ctBangumiFilters: Map<String, String> = linkedMapOf("all" to "全部", "today" to "今日").apply {
    ctWeekdays.forEach { (id, label) -> put("day:$id", label) }
    put("top", "高分")
}

@Composable
internal fun CtChartPreview(tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    var data by remember { mutableStateOf<List<JSONObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        try {
            data = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly"))
                .optJSONArray("items")?.objects().orEmpty().take(10)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
    }
    error?.let {
        Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(it, error = true) { retry++ } }
    }
    if (data == null && error == null) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
            contentPadding = PaddingValues(horizontal = CtDimens.Page)
        ) {
            items(4) { CtPosterSkeleton(Modifier.width(CtDimens.PosterWidth)) }
        }
    }
    data?.let { rows ->
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
            contentPadding = PaddingValues(horizontal = CtDimens.Page)
        ) {
            itemsIndexed(rows, key = { _, it -> it.value("id") + it.value("title") }) { index, item ->
                val video = ctChartItem(item, "豆瓣")
                CtPosterCard(
                    video, { open(video) },
                    Modifier.width(CtDimens.PosterWidth), showSource = false, rank = index + 1
                )
            }
        }
    }
}

@Composable
internal fun ctDiscoverPageSlots(tv: OpenCtViewModel, open: (CtVideo) -> Unit, onSources: () -> Unit = {}): CtPageSlots {
    // Private Discover is the existing VOD category browser; never fall through to public data.
    if (tv.privateSpace) return ctVodPageSlots(tv, open, onSources)
    var section by rememberSaveable { mutableStateOf("热榜") }
    var chart by rememberSaveable { mutableStateOf(ctHotLists.keys.first()) }
    var type by rememberSaveable { mutableStateOf("movie") }
    var tag by rememberSaveable { mutableStateOf("热门") }
    var bangumi by rememberSaveable { mutableStateOf("today") }
    val dataKey = "$section|$chart|$type|$tag|$bangumi"
    val sectionTabs: @Composable () -> Unit = {
        CtTabs(ctDiscoverSections + "点播分类", section) { section = it }
    }
    val vod = if (section == "点播分类") ctVodPageSlots(tv, open, onSources) else null
    return CtPageSlots(
        header = {
            sectionTabs()
            // Both filter rows occupy one COUI bottomContent slot, not nested opaque headers.
            if (vod != null) {
                vod.header()
            } else when (section) {
                "热榜" -> CtChipStrip(ctHotLists, chart, change = { chart = it })
                "豆瓣" -> CtChipStrip(ctDoubanTypes, type, change = { type = it }, trailing = {
                    CtChoiceMenu("选择标签", ctDoubanTags, tag) { tag = it }
                })
                "番剧" -> CtChipStrip(ctBangumiFilters, bangumi, change = { bangumi = it })
            }
        },
        body = {
            if (vod != null) {
                vod.body()
            } else {
                val reduced = LocalReducedMotion.current
                AnimatedContent(
                    targetState = dataKey,
                    transitionSpec = {
                        EngineMotion.tabTransition(direction = 1, reduced = reduced)
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "ct-discover-section"
                ) { keyTarget ->
                    val activeSection = keyTarget.substringBefore('|')
                    key(keyTarget) {
                        CtDiscoverResults(tv, activeSection, chart, type, tag, bangumi, open)
                    }
                }
            }
        },
    )
}

@Composable
private fun CtDiscoverResults(
    tv: OpenCtViewModel, section: String, chart: String, type: String, tag: String, bangumi: String,
    open: (CtVideo) -> Unit
) {
    var page by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var busy by remember { mutableStateOf(true) }
    var more by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    fun reload() { page = 0; rows = emptyList(); more = true; error = null; attempt++ }
    LaunchedEffect(page, attempt, bangumi) {
        busy = true; error = null
        try {
            val data = when (section) {
                "豆瓣" -> tv.api.call(
                    "/api/douban", mapOf(
                        "type" to type, "tag" to tag,
                        "pageStart" to (page * 20).toString(), "pageSize" to "20"
                    )
                )
                "番剧" -> tv.api.call("/api/bangumi/calendar")
                else -> tv.api.call("/api/hot-list", mapOf("id" to chart))
            }
            val loaded = when (section) {
                "番剧" -> ctBangumiRows(data, bangumi)
                else -> data.optJSONArray("items")?.objects().orEmpty()
            }
            rows = if (page == 0) loaded else rows + loaded
            more = when (section) {
                "豆瓣" -> loaded.size >= 20
                "番剧" -> false
                else -> false
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = e.message ?: "加载失败"
            if (page > 0) more = false
        } finally { busy = false }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = ctPosterColumns(maxWidth)
        val cells = GridCells.Fixed(columns)
        // Do not clamp a restored populated-grid position against the temporary skeletons.
        val gridState = if (rows.isEmpty() && busy) rememberLazyGridState() else rememberLazyGridState()
        LazyVerticalGrid(
            cells,
            state = gridState,
            contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 14.dp, extraBottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (busy && rows.isNotEmpty()) item(key = "loading-more", span = { GridItemSpan(maxLineSpan) }) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            error?.let { message ->
                item(key = "request-error", span = { GridItemSpan(maxLineSpan) }) {
                    CtMessage(message, error = true) { reload() }
                }
            }
            when {
                rows.isEmpty() && busy -> items(columns * 2) { CtPosterSkeleton(Modifier.fillMaxWidth()) }
                rows.isEmpty() && error == null -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    CtEmptyState(R.drawable.ic_explore, "暂无内容", "当前分区暂无可展示影片，可尝试刷新或切换其他分类。", actionLabel = "刷新") { reload() }
                }
                else -> {
                    itemsIndexed(
                        rows.distinctBy { it.value("id") + it.value("title") },
                        key = { _, item -> item.value("id") + item.value("title") }
                    ) { position, item ->
                        val video = ctChartItem(item, if (section == "豆瓣" || section == "热榜" && chart.startsWith("douban_")) "豆瓣" else "评分")
                        CtPosterCard(
                            video, { open(video) }, Modifier.fillMaxWidth(),
                            showSource = false, rank = when {
                                section == "热榜" -> position + 1
                                section == "番剧" && bangumi == "top" -> position + 1
                                else -> null
                            }
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                        ) {
                            if (more && error == null) {
                                FilledTonalButton(
                                    onClick = { page++ }, enabled = !busy,
                                    modifier = Modifier.weight(1f), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                                ) { Text("加载更多") }
                            }
                            OutlinedButton(
                                onClick = { reload() }, enabled = !busy,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                            ) { Text("刷新") }
                        }
                    }
                }
            }
        }
    }
}

/** Calendar rows grouped by Bangumi weekday (1=Monday … 7=Sunday), plus all/today/top views. */
private fun ctBangumiRows(data: JSONObject, filter: String): List<JSONObject> {
    val days = data.optJSONArray("days")?.objects().orEmpty()
    if (filter == "all" || filter == "top") {
        val rows = days.flatMap { day -> day.optJSONArray("items")?.objects().orEmpty() }
            .distinctBy { it.value("id") }
        return if (filter == "top") rows
            .filter { ctRatingValue(it.value("rating")).toDoubleOrNull() != null }
            .sortedByDescending { ctRatingValue(it.value("rating")).toDoubleOrNull() ?: 0.0 }
            .take(30)
        else rows
    }
    val weekday = if (filter == "today") {
        ((java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7) + 1
    } else (filter.removePrefix("day:").toIntOrNull() ?: 0) + 1
    return days.firstOrNull { it.optInt("weekday") == weekday }
        ?.optJSONArray("items")?.objects().orEmpty()
}

@Composable
internal fun CtChips(options: Map<String, String>, value: String, change: (String) -> Unit) {
    CtChipStrip(options, value, change = change)
}

internal fun ctChartItem(o: JSONObject, ratingSource: String) = CtVideo(
    "", o.value("id"), o.value("title"), o.value("cover"),
    meta = if (o.optBoolean("isTv")) "剧集" else "", rating = ctRatingValue(o.value("rating")), ratingSource = ratingSource,
    subjectId = if (ratingSource == "豆瓣") o.value("id") else "",
    subjectSite = if (ratingSource == "豆瓣") "douban" else "catalog", year = o.value("year")
)

