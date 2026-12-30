package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal data class CtHomeShelfSpec(val id: String, val label: String, val type: String, val tag: String)
internal val ctHomeShelves = listOf(
    CtHomeShelfSpec("movie_hot", "热门电影", "movie", "热门"),
    CtHomeShelfSpec("tv_hot", "热门剧集", "tv", "热门"),
    CtHomeShelfSpec("movie_top", "高分电影", "movie", "豆瓣高分"),
    CtHomeShelfSpec("tv_cn", "华语剧", "tv", "国产剧"),
    CtHomeShelfSpec("tv_us", "美剧", "tv", "美剧"),
    CtHomeShelfSpec("tv_jp", "日剧", "tv", "日剧"),
    CtHomeShelfSpec("tv_kr", "韩剧", "tv", "韩剧"),
    CtHomeShelfSpec("anime", "动漫", "tv", "日本动画"),
    CtHomeShelfSpec("doc", "纪录片", "tv", "纪录片"),
    CtHomeShelfSpec("variety", "综艺", "tv", "综艺"),
)

internal fun ctDiscoveryKey(row: JSONObject): String =
    row.value("id").ifBlank { row.value("title") + "|" + row.value("year") }

internal fun ctDiscoveryFresh(existing: List<JSONObject>, loaded: List<JSONObject>): List<JSONObject> {
    val known = existing.map(::ctDiscoveryKey).toSet()
    return loaded.filter { it.value("title").isNotBlank() }
        .distinctBy(::ctDiscoveryKey).filter { ctDiscoveryKey(it) !in known }
}

internal class CtHomeShelfState {
    var rows by mutableStateOf(emptyList<JSONObject>())
    var offset by mutableIntStateOf(0)
    var requested by mutableIntStateOf(0)
    var completed by mutableIntStateOf(-1)
    var loading by mutableStateOf(true)
    var more by mutableStateOf(true)
    var direct = true
    var error by mutableStateOf<String?>(null)
}

/** Single row, independent loading and retry, real pagination without a fixed item cap. */
@Composable
internal fun CtHomeShelf(tv: OpenCtViewModel, shelf: CtHomeShelfSpec, state: CtHomeShelfState, open: (CtVideo) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(shelf.id, state.requested) {
        if (state.completed == state.requested) return@LaunchedEffect
        state.loading = true; state.error = null
        try {
            suspend fun serverPage() = tv.api.call("/api/douban", mapOf("type" to shelf.type, "tag" to shelf.tag,
                "pageStart" to state.offset.toString(), "pageSize" to "20",
                "sort" to if (shelf.id == "movie_top") "rank" else "recommend"))
            val data = if (!state.direct) serverPage() else {
                // Use the same paged public catalog tags as the supplied reference first.
                // A blocked/empty first request can fall back to NLtv's existing service.
                val result = try { CtDoubanShelves.page(shelf, state.offset) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { if (state.offset != 0) throw e else null }
                if (result == null || (state.offset == 0 && (result.optJSONArray("items")?.length() ?: 0) == 0)) {
                    val fallback = serverPage()
                    state.direct = false
                    fallback
                } else result
            }
            val loaded = data.optJSONArray("items")?.objects().orEmpty()
            val fresh = ctDiscoveryFresh(state.rows, loaded)
            state.rows = state.rows + fresh
            state.offset += loaded.size
            state.more = fresh.isNotEmpty() && data.optBoolean("hasMore", true)
            state.completed = state.requested
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { state.error = e.message ?: "加载失败"; state.completed = state.requested }
        finally { state.loading = false }
    }
    LaunchedEffect(list, state.rows.size, state.more, state.loading, state.error) {
        if (state.rows.isNotEmpty() && state.more && !state.loading && state.error == null) {
            snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.key == "next-page" } }.first { it }
            if (!state.loading) { state.loading = true; state.requested++ }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CtSectionHeader(shelf.label, Modifier.padding(horizontal = CtDimens.Page))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = ((maxWidth - CtDimens.Page * 2 - 24.dp) / tv.columns("home").toFloat())
                .coerceIn(98.dp, 180.dp)
            if (state.rows.isEmpty() && state.loading) {
                LazyRow(contentPadding = PaddingValues(horizontal = CtDimens.Page),
                    horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap)) {
                    items(4) { CtPosterSkeleton(Modifier.width(width)) }
                }
            } else if (state.rows.isNotEmpty()) {
                LazyRow(state = list, contentPadding = PaddingValues(horizontal = CtDimens.Page),
                    horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap)) {
                    items(state.rows, key = { ctDiscoveryKey(it) }) { row ->
                        val video = ctChartItem(row, "豆瓣").let {
                            if (shelf.type == "tv" && it.meta.isBlank()) it.copy(meta = "剧集") else it
                        }
                        CtPosterCard(video, { open(video) }, Modifier.width(width), showSource = false)
                    }
                    if (state.more && state.error == null) item(key = "next-page") {
                        Box(Modifier.width(width).height(160.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            if (state.loading) androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp))
                            else TextButton(onClick = { if (!state.loading) { state.loading = true; state.requested++ } }) { Text("加载更多") }
                        }
                    }
                }
            }
        }
        if (state.error != null || (!state.loading && state.rows.isEmpty())) {
            Box(Modifier.padding(horizontal = CtDimens.Page)) {
                CtMessage(state.error ?: "当前分区暂无内容", error = state.error != null, retry = {
                    if (!state.loading) { state.loading = true; state.requested++ }
                })
            }
        }
    }
}
