package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun ctSwitchSameWork(a: CtVideo, b: CtVideo): Boolean =
    ctTitleKey(a.title).isNotBlank() && ctSameWork(a, b) &&
        !(a.subjectSite == "douban" && b.subjectSite == "douban" &&
            a.subjectId.isNotBlank() && b.subjectId.isNotBlank() && a.subjectId != b.subjectId)

private fun ctEpisodeKey(title: String): String {
    val key = ctTitleKey(title)
    val numeric = Regex("^(?:第|episode|ep)?0*([0-9]{1,4})(?:集|话|期)?$").matchEntire(key)
    return numeric?.groupValues?.get(1)?.toIntOrNull()?.let { "episode:$it" } ?: key
}

/** Match an episode by an actual title (or a single-film pair), never blindly clamp to another episode. */
internal fun ctSwitchEpisode(previous: CtDetail?, next: CtDetail, oldIndex: Int): Int? {
    if (previous == null) return null
    if (previous.episodes.size == 1 && next.episodes.size == 1 && oldIndex == 0) return 0
    val title = previous.episodes.getOrNull(oldIndex)?.title?.let(::ctEpisodeKey)?.takeIf { it.isNotBlank() } ?: return null
    val matched = next.episodes.indices.filter { ctEpisodeKey(next.episodes[it].title) == title }
    return matched.singleOrNull()
}

@Composable
internal fun CtSourceSwitchSheet(
    tv: OpenCtViewModel, film: CtVideo, previous: CtDetail?, index: Int, positionMs: Long,
    onDismiss: () -> Unit, onSelected: (CtDetail, Int, Long) -> Unit
) {
    val state by tv.state.collectAsStateWithLifecycle()
    var rows by remember(film.key) { mutableStateOf(emptyList<CtVideo>()) }
    var timings by remember(film.key) { mutableStateOf(emptyMap<String, CtSourceTiming>()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var opening by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<CtDetail?>(null) }
    val scope = rememberCoroutineScope()
    val active = state.sources.filter(tv::effectiveSource).map { it.value("key") }
    LaunchedEffect(film.key, attempt, state.networkEpoch, active) {
        busy = true; error = null; rows = emptyList(); timings = emptyMap(); pending = null
        val jobScope = this
        try {
            val matched = tv.alternativeSources(film, force = attempt > 0) { found ->
                jobScope.launch { rows = found }
            }
            rows = matched.videos; timings = matched.timings
            if (matched.incomplete || matched.failures.isNotEmpty()) error = "部分来源未返回，可选择已匹配的来源或重新匹配"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "未能匹配其他来源" }
        finally { busy = false }
    }
    val candidates = rows.filter { tv.visibleVideo(it) && tv.playbackSource(it.source) && ctSwitchSameWork(film, it) }
    LaunchedEffect(candidates.map { it.source }.distinct(), state.networkEpoch) {
        while (true) {
            tv.testSources(state.sources.filter { source -> candidates.any { it.source == source.value("key") } }, force = true)
            kotlinx.coroutines.delay(30_000)
        }
    }
    fun latency(video: CtVideo): Long? = state.sourceLatencyMs[video.source]
        ?: timings[video.source]?.takeIf { it.ok && it.rows > 0 &&
            state.sourceHealth[video.source] !in listOf("检测失败", "检测超时") }?.doneMs
    val available = candidates.filter { latency(it) != null && !tv.quarantined(it.source) }
        .sortedBy { latency(it) ?: Long.MAX_VALUE }
    CtModalSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp),
            contentPadding = PaddingValues(CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("切换播放来源", style = CtTheme.typography.titleLarge)
                Text(film.title, style = CtTheme.typography.bodyMedium)
                Text("仅匹配同名影片；已知年份不一致时排除。", style = CtTheme.typography.bodySmall)
                if (busy || opening != null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { CtMessage(it, error = available.isEmpty()) }
            }
            val target = pending
            if (target != null) {
                item {
                    Text("未能确认相同集数，请选择要播放的集数（从头播放）。")
                    TextButton(onClick = { pending = null }) { Text("返回来源列表") }
                }
                items(target.episodes.indices.toList()) { i ->
                    CtSurfaceCard(onClick = {
                        if (tv.playbackSource(target.video.source) && tv.visibleVideo(target.video)) {
                            try { onSelected(target, i, 0) }
                            catch (e: Exception) { error = e.message ?: "切换失败，请重试" }
                        } else { pending = null; error = "来源状态已变化，请重新匹配" }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(target.episodes[i].title.ifBlank { "第 ${i + 1} 集" }, Modifier.padding(14.dp))
                    }
                }
            } else {
                if (available.isEmpty()) item {
                    CtMessage(if (busy || candidates.any { state.sourceHealth[it.source] in listOf(null, "等待检测", "检测中") })
                        "正在自动匹配或检测可用来源…" else "暂无其他同名且可用的来源")
                }
                items(available, key = { it.key }) { video ->
                    CtSurfaceCard(onClick = {
                        if (opening == null && tv.playbackSource(video.source)) {
                            opening = video.key
                            val epoch = tv.state.value.networkEpoch
                            scope.launch {
                                try {
                                    val next = tv.detail(video)
                                    check(tv.state.value.networkEpoch == epoch && tv.playbackSource(next.video.source) && ctSwitchSameWork(film, next.video)) { "影片或来源状态已变化" }
                                    require(next.episodes.isNotEmpty()) { "该来源暂无可播放集数" }
                                    val selected = ctSwitchEpisode(previous, next, index)
                                    if (selected == null) pending = next
                                    else onSelected(next, selected, positionMs.coerceAtLeast(0))
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { error = e.message ?: "该来源暂不可播放" }
                                finally { opening = null }
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(ctSourceLabel(video.sourceName).ifBlank { video.source }, style = CtTheme.typography.titleMedium)
                            Text(listOf(video.year, video.meta, "${latency(video)} ms").filter(String::isNotBlank).joinToString(" · "),
                                style = CtTheme.typography.bodySmall)
                            CtMediaBadges(video.videoQuality, video.audioQuality)
                        }
                    }
                }
                item { TextButton(onClick = { attempt++ }, enabled = !busy && opening == null) { Text("重新匹配") } }
            }
        }
    }
}
