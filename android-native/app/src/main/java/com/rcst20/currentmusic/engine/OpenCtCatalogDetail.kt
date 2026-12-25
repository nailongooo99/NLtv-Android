package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A catalog item owns its metadata before any playback source has returned. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CtCatalogDetailPage(
    seed: CtVideo, tv: OpenCtViewModel, open: (CtVideo) -> Unit,
    onSources: () -> Unit, onSearch: (String) -> Unit, onBack: () -> Unit = {}
) {
    var subject by remember(seed.key) { mutableStateOf(seed) }
    var timings by remember(seed.key) { mutableStateOf(emptyMap<String, CtSourceTiming>()) }
    var rows by remember(seed.key) { mutableStateOf(emptyList<CtVideo>()) }
    var loading by remember(seed.key) { mutableStateOf(true) }
    var error by remember(seed.key) { mutableStateOf<String?>(null) }
    var attempt by remember(seed.key) { mutableIntStateOf(0) }
    var showSources by remember(seed.key) { mutableStateOf(false) }
    LaunchedEffect(seed.key, attempt) {
        loading = true; error = null; rows = emptyList(); timings = emptyMap()
        val loadScope = this
        try {
            val result = tv.catalogSources(seed) { found -> loadScope.launch { rows = found } }
            rows = result.videos; timings = result.timings
            if (result.incomplete) error = "部分来源尚未返回，已保留可用条目"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "暂时无法匹配播放来源" }
        finally { loading = false }
    }
    val state by tv.state.collectAsStateWithLifecycle()
    var sourceSort by remember(seed.key) { mutableStateOf("default") }
    val enabledRows = rows.filter { ctSameWork(subject, it) && tv.playbackSource(it.source) && tv.visibleVideo(it) }
        .distinctBy { it.key }.sortedByDescending { ctQualityRank(it.videoQuality) }
    LaunchedEffect(enabledRows.map { it.source }.distinct()) {
        tv.testSources(state.sources.filter { source -> enabledRows.any { it.source == source.value("key") } }, force = false)
    }
    val available = if (sourceSort == "latency") enabledRows.sortedBy { state.sourceLatencyMs[it.source] ?: Long.MAX_VALUE } else enabledRows
    val select: (CtVideo) -> Unit = { video ->
        showSources = false
        open(if (subject.subjectSite == "douban") ctWithSubject(video, subject) else video)
    }
    val listState = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    val showFloatingCta by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }
    val showStickyTitle by remember { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    val sourcesStuck by remember { derivedStateOf { listState.firstVisibleItemIndex >= 3 } }
    val heroScrollPx by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 1200f
        }
    }
    val posterShape = androidx.compose.foundation.shape.RoundedCornerShape(CtDimens.HeroRadius)

    val heroBlock: @Composable (Boolean) -> Unit = { applyParallax ->
        Box(Modifier.fillMaxWidth().clipToBounds()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 60.dp, start = CtDimens.Page, end = CtDimens.Page, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(
                    Modifier
                        .size(114.dp, 171.dp)
                        .graphicsLayer {
                            if (applyParallax && !reduced) {
                                val s = (1f - heroScrollPx / 2400f).coerceIn(0.94f, 1f)
                                scaleX = s
                                scaleY = s
                                translationY = heroScrollPx * 0.12f
                            }
                        }

                        .clip(posterShape)
                        .background(CtTheme.colorScheme.surfaceContainerLow)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_tv), null,
                        Modifier.align(Alignment.Center).size(30.dp),
                        tint = CtTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f)
                    )
                    AsyncImage(OpenCtApi.image(subject.cover), subject.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(subject.title, style = CtTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (subject.meta.isNotBlank()) {
                        Text(subject.meta, style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    val ctaButton: @Composable (Modifier) -> Unit = { mod ->
        Button(
            onClick = { if (available.size == 1) select(available.single()) else showSources = true },
            enabled = available.isNotEmpty(),
            shape = CircleShape,
            modifier = mod.fillMaxWidth().height(52.dp).engineFocusRing(CircleShape)
        ) {
            Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (available.isEmpty() && loading) "正在匹配播放来源…" else "选择来源并播放",
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(CtTheme.colorScheme.background)) {
            val wideSplit = maxWidth >= 680.dp
            if (wideSplit) {
                val leftWidth = minOf(maxWidth * 0.42f, 380.dp)
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .width(leftWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        heroBlock(false)
                        ctaButton(Modifier.padding(horizontal = CtDimens.Page))
                        Box(Modifier.padding(horizontal = CtDimens.Page)) { CtDetailRatingSection(seed, tv) { subject = it } }
                    }
                    VerticalDivider(color = CtTheme.colorScheme.outlineVariant.copy(alpha = .24f))
                    LazyColumn(
                        Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = PaddingValues(top = 68.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(key = "sources-title") {
                            Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                CtSectionHeader("播放来源") {
                                    Text(if (loading) "正在匹配…" else "${available.size} 个条目", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                                }
                                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text("选择来源后查看选集并播放。", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                                CtChoiceMenu("来源排序", linkedMapOf("default" to "默认顺序", "latency" to "延迟优先"), sourceSort) { sourceSort = it }
                            }
                        }
                        error?.let { message ->
                            item(key = "error") {
                                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message, error = available.isEmpty()) { attempt++ } }
                            }
                        }
                        items(available, key = { it.key }) { video ->
                            Box(Modifier.padding(horizontal = CtDimens.Page)) { CtSourceResultRow(video, tv.latencyLabel(video.source)) { select(video) } }
                        }
                        if (!loading && available.isEmpty()) item(key = "empty") {
                            Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CtEmptyState(R.drawable.ic_search, "暂无匹配来源", "未找到这个版本的播放来源，可以重新匹配、调整源或手动搜索。", actionLabel = "重新匹配") { attempt++ }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                                    OutlinedButton(onClick = onSources, shape = CircleShape) { Text("源管理") }
                                    OutlinedButton(onClick = { onSearch(subject.title) }, shape = CircleShape) { Text("手动搜索") }
                                }
                            }
                        }
                        if (subject.summary.isNotBlank()) item(key = "summary") {
                            Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CtSectionHeader("简介")
                                CtExpandableText(subject.summary, 5)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item(key = "hero") { heroBlock(true) }
                    item(key = "actions") { ctaButton(Modifier.padding(horizontal = CtDimens.Page)) }
                    item(key = "rating") {
                        Box(Modifier.padding(horizontal = CtDimens.Page)) { CtDetailRatingSection(seed, tv) { subject = it } }
                    }
                    stickyHeader(key = "sources-title") {
                        val topClearance by animateDpAsState(
                            targetValue = if (sourcesStuck) 56.dp else 0.dp,
                            animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
                            label = "src-sticky-pad"
                        )
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(CtTheme.colorScheme.background.copy(alpha = if (sourcesStuck) 0.95f else 0f))
                                .then(if (sourcesStuck) Modifier.statusBarsPadding() else Modifier)
                                .padding(top = topClearance, start = CtDimens.Page, end = CtDimens.Page, bottom = if (sourcesStuck) 8.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CtSectionHeader("播放来源") {
                                Text(if (loading) "正在匹配…" else "${available.size} 个条目", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                            }
                            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("选择来源后查看选集并播放", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                                CtChoiceMenu("来源排序", linkedMapOf("default" to "默认顺序", "latency" to "延迟优先"), sourceSort) { sourceSort = it }
                            if (sourcesStuck) HorizontalDivider(color = CtTheme.colorScheme.outlineVariant.copy(alpha = .24f))
                        }
                    }
                    error?.let { message ->
                        item(key = "error") {
                            Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message, error = available.isEmpty()) { attempt++ } }
                        }
                    }
                    items(available, key = { it.key }) { video ->
                        Box(Modifier.padding(horizontal = CtDimens.Page)) { CtSourceResultRow(video, tv.latencyLabel(video.source)) { select(video) } }
                    }
                    if (!loading && available.isEmpty()) item(key = "empty") {
                        Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CtEmptyState(R.drawable.ic_search, "暂无匹配来源", "未找到这个版本的播放来源，可以重新匹配、调整源或手动搜索。", actionLabel = "重新匹配") { attempt++ }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                                OutlinedButton(onClick = onSources, shape = CircleShape) { Text("源管理") }
                                OutlinedButton(onClick = { onSearch(subject.title) }, shape = CircleShape) { Text("手动搜索") }
                            }
                        }
                    }
                    if (subject.summary.isNotBlank()) item(key = "summary") {
                        Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CtSectionHeader("简介")
                            CtExpandableText(subject.summary, 5)
                        }
                    }
                }
            }

            val backInteraction = remember { MutableInteractionSource() }
            val searchInteraction = remember { MutableInteractionSource() }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_back), "返回")
                }
                AnimatedVisibility(
                    visible = !wideSplit && showStickyTitle,
                    enter = EngineMotion.overlayEnter(reduced),
                    exit = EngineMotion.overlayExit(reduced),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    CtControlSurface(shape = CircleShape) {
                        Text(
                            subject.title,
                            style = CtTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                CtControlSurface(
                    Modifier
                        .size(48.dp)
                        .engineFocusRing(CircleShape)
                        
                        .clip(CircleShape)
                        
                        .clickable(interactionSource = searchInteraction, indication = androidx.compose.material3.ripple(), role = Role.Button, onClickLabel = "手动搜索", onClick = { onSearch(subject.title) }),
                    shape = CircleShape
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_search), "手动搜索", Modifier.size(19.dp))
                    }
                }
            }

            AnimatedVisibility(
                visible = !wideSplit && showFloatingCta && available.isNotEmpty(),
                enter = EngineMotion.floatingBarEnter(reduced),
                exit = EngineMotion.floatingBarExit(reduced),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CtControlSurface(Modifier.widthIn(max = 460.dp).fillMaxWidth(), shape = CircleShape) {
                        Button(
                            onClick = { if (available.size == 1) select(available.single()) else showSources = true },
                            shape = CircleShape,
                            modifier = Modifier.padding(8.dp).fillMaxWidth().height(46.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("选择来源并播放")
                        }
                    }
                }
            }
        }
    }
    if (showSources && available.isNotEmpty()) CtSearchSourceSheet(CtSearchGroup(subject.key, available, timings), tv, select, { showSources = false }, tv::quarantined)
}

@Composable
internal fun CtSourceResultRow(video: CtVideo, latency: String, onClick: () -> Unit) {
    CtSurfaceCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(ctSourceLabel(video.sourceName), style = CtTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(latency, style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                CtMediaBadges(video.videoQuality, video.audioQuality)
                CtRatingBadge(video)
                if (video.meta.isNotBlank()) {
                    Text(video.meta, style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(painterResource(R.drawable.ic_chevron), "查看选集", Modifier.size(20.dp), tint = CtTheme.colorScheme.onSurfaceVariant)
        }
    }
}
