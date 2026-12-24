package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import com.itos.coui.shape.CouiCapsuleShape as CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.topappbar.TopAppBarSurface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun CtDetailPage(video: CtVideo, tv: OpenCtViewModel, onBack: () -> Unit = {}) {
    val state by tv.state.collectAsStateWithLifecycle()
    var detail by remember(video.key) { mutableStateOf<CtDetail?>(null) }
    var error by remember(video.key) { mutableStateOf<String?>(null) }
    var enriched by remember(video.key) { mutableStateOf<CtVideo?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var showAll by remember { mutableStateOf(false) }
    var showBiliAccount by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val wanted = remember(video.key) { tv.switchIndex.also { tv.switchIndex = -1 } }
    LaunchedEffect(video.key, retry) {
        error = null
        try { detail = tv.detail(video) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "影片加载失败" }
    }
    val data = detail
    val base = data?.video ?: video
    val film = enriched?.let { ctWithSubject(base, it) } ?: base
    val count = data?.episodes?.size ?: 0
    val record = tv.store?.watchEntry(film)
    val historyResume = if (record != null && record.optInt("index") !in 0 until count)
        0 to 0L else ctResume(record, count)
    val resume = if (wanted >= 0 && count > 0) {
        val target = wanted.coerceIn(0, count - 1)
        // 同集换源时使用历史进度；不同集或来源集数不兼容时不套用旧时间。
        if (record != null && wanted == record.optInt("index") && target == wanted)
            target to (record.optLong("position").coerceAtLeast(0) * 1000L)
        else target to 0L
    } else historyResume
    val favorite = tv.store?.entry("favorites", video.key) != null
    val canPlayBili = state.biliLocalConnected
    val play: (Int, Long) -> Unit = { index, position ->
        if (film.source == CT_BILI_SOURCE && !canPlayBili) ctOpenBili(context, seasonId = film.id.removePrefix("ss:").toLongOrNull())
        else if (count > 0) OpenCtPlayerActivity.open(context, film, index, position, state.owner)
    }
    val changeSource = { tv.beginSourceSwitch(film, resume.first) }
    val pageSize = 20
    val pageCount = if (count > 0) (count + pageSize - 1) / pageSize else 0
    var episodePage by remember(video.key, count) { mutableIntStateOf((resume.first / pageSize).coerceIn(0, (pageCount - 1).coerceAtLeast(0))) }
    val listState = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    val showFloatingCta by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }
    val showStickyTitle by remember { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    val episodesStuck by remember { derivedStateOf { listState.firstVisibleItemIndex >= 3 } }
    val heroScrollPx by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 1200f
        }
    }
    val posterShape = com.itos.coui.shape.CouiShape(CtDimens.HeroRadius)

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
                        .width(114.dp)
                        .height(171.dp)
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
                    AsyncImage(OpenCtApi.image(film.cover), film.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        film.title,
                        style = CtTheme.typography.headlineSmall.copy(fontSize = 23.sp, lineHeight = 30.sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    val tags = film.meta.split(" · ").map(String::trim).filter(String::isNotBlank).take(3)
                    if (tags.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            tags.forEach { label ->
                                Surface(
                                    color = CtTheme.colorScheme.surfaceContainerHigh.copy(alpha = .85f),
                                    shape = com.itos.coui.shape.CouiShape(8.dp)
                                ) {
                                    Text(
                                        label, style = CtTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        listOf(ctSourceLabel(film.sourceName), if (data != null) "$count 集" else "正在读取选集")
                            .filter(String::isNotBlank).joinToString(" · "),
                        style = CtTheme.typography.bodySmall,
                        color = CtTheme.colorScheme.onSurfaceVariant
                    )
                    if (record != null) {
                        Text(
                            "上次看到第 ${record.optInt("index") + 1} 集 · ${ctTime(record.optLong("position"))}",
                            style = CtTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CtTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    val actionsBlock: @Composable (Modifier) -> Unit = { mod ->
        val favInteraction = remember { MutableInteractionSource() }
        val srcInteraction = remember { MutableInteractionSource() }
        Row(
            mod.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { play(resume.first, resume.second) },
                enabled = count > 0,
                modifier = Modifier.weight(1f).height(52.dp).engineFocusRing(CircleShape),
                shape = CircleShape
            ) {
                Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    buildString {
                        append(
                            if (film.source == CT_BILI_SOURCE && !canPlayBili) "官方打开"
                            else if (record != null) "继续播放" else "开始播放"
                        )
                        if (count > 1) append(" · 第 ${resume.first + 1} 集")
                    },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalIconButton(
                onClick = { tv.toggleFavorite(film) },
                enabled = data != null,
                interactionSource = favInteraction,
                modifier = Modifier.size(52.dp).engineFocusRing(CircleShape),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (favorite) CtTheme.colorScheme.primaryContainer else CtTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (favorite) CtTheme.colorScheme.primary else CtTheme.colorScheme.onSurface
                )
            ) {
                Icon(painterResource(R.drawable.ic_heart), if (favorite) "取消追剧" else "收藏追剧")
            }
            FilledTonalIconButton(
                onClick = changeSource,
                interactionSource = srcInteraction,
                modifier = Modifier.size(52.dp).engineFocusRing(CircleShape),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = CtTheme.colorScheme.surfaceContainerHigh,
                    contentColor = CtTheme.colorScheme.onSurface
                )
            ) {
                Icon(painterResource(R.drawable.ic_refresh), "切换来源")
            }
        }
    }

    val topBackdrop = rememberCouiBackdrop()
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(CtTheme.colorScheme.background)) {
            val wideSplit = maxWidth >= 680.dp
            Box(Modifier.fillMaxSize().couiBackdrop(topBackdrop)) {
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
                        actionsBlock(Modifier.padding(horizontal = CtDimens.Page))
                        Box(Modifier.padding(horizontal = CtDimens.Page)) {
                            CtDetailRatingSection(data?.video ?: video, tv) { enriched = it }
                        }
                    }
                    VerticalDivider(color = CtTheme.colorScheme.outlineVariant.copy(alpha = .24f))
                    LazyColumn(
                        Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = PaddingValues(top = 68.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        if (film.source == CT_BILI_SOURCE) item(key = "bili-official") {
                            val direct = state.biliLocalConnected
                            CtSurfaceCard(Modifier.padding(horizontal = CtDimens.Page)) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CtStatusBadge(if (direct) "本机 B 站直连" else "未绑定本机 B 站", if (direct) CtStatusTone.OK else CtStatusTone.NEUTRAL)
                                        Spacer(Modifier.weight(1f))
                                        TextButton(
                                            onClick = { ctOpenBili(context, seasonId = film.id.removePrefix("ss:").toLongOrNull()) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) { Text("B 站打开 ↗", style = CtTheme.typography.labelMedium) }
                                    }
                                    Text(
                                        if (direct) "当前使用本机已绑定的 B 站账号（${state.biliLocalName}）直连播放；受会员或 DRM 限制时可前往官方页面。"
                                        else "绑定自己的本机 B 站账号后可直连播放，也可前往官方页面。",
                                        style = CtTheme.typography.bodySmall,
                                        color = CtTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = { showBiliAccount = true },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Text(if (state.biliLocalConnected) "管理本机 B 站直连" else "绑定本机 B 站直连", style = CtTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                        if (data == null && error == null) item(key = "loading") {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page))
                        }
                        error?.let { message ->
                            item(key = "error") {
                                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message, error = true) { retry++ } }
                            }
                        }
                        if (data != null && count == 0) item(key = "empty") {
                            Box(Modifier.padding(horizontal = CtDimens.Page)) {
                                CtEmptyState(R.drawable.ic_tv, "暂无可用播放地址", "这个来源暂无播放地址，可以切换来源查找。", actionLabel = "切换来源", onAction = changeSource)
                            }
                        }
                        if (ctKnownLabel(film.videoQuality).isNotBlank() || ctKnownLabel(film.audioQuality).isNotBlank()) item(key = "source-quality") {
                            Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMediaBadges(film.videoQuality, film.audioQuality) }
                        }
                        if (count > 0) item(key = "episodes") {
                            Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CtSectionHeader("选集") {
                                    Text("共 $count 集", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                                    if (count > 12) TextButton(onClick = { showAll = true }) { Text("全部") }
                                }
                                if (pageCount > 1) {
                                    Row(
                                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        (0 until pageCount).forEach { seg ->
                                            val from = seg * pageSize + 1
                                            val to = minOf(count, (seg + 1) * pageSize)
                                            CtFilterPill("$from–$to", selected = episodePage == seg) { episodePage = seg }
                                        }
                                    }
                                }
                                BoxWithConstraints {
                                    val columns = if (maxWidth < 340.dp && LocalDensity.current.fontScale > 1.15f) 3 else if (maxWidth >= 520.dp) 6 else 4
                                    val first = (episodePage * pageSize).coerceIn(0, (count - 1).coerceAtLeast(0))
                                    val indices = (first until minOf(count, first + pageSize)).toList()
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        indices.chunked(columns).forEach { row ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                row.forEach { index ->
                                                    CtEpisodeCell(index, count, index == resume.first, { play(index, 0) }, Modifier.weight(1f))
                                                }
                                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        (data?.description?.takeIf(String::isNotBlank) ?: film.summary.takeIf(String::isNotBlank))?.let { synopsis ->
                            item(key = "synopsis") {
                                Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CtSectionHeader("简介")
                                    CtExpandableText(synopsis, collapsedLines = 5)
                                }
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
                    item(key = "actions") { actionsBlock(Modifier.padding(horizontal = CtDimens.Page)) }
                    item(key = "rating") {
                        Box(Modifier.padding(horizontal = CtDimens.Page)) {
                            CtDetailRatingSection(data?.video ?: video, tv) { enriched = it }
                        }
                    }
                    if (film.source == CT_BILI_SOURCE) item(key = "bili-official") {
                        val direct = state.biliLocalConnected
                        CtSurfaceCard(Modifier.padding(horizontal = CtDimens.Page)) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CtStatusBadge(if (direct) "本机 B 站直连" else "未绑定本机 B 站", if (direct) CtStatusTone.OK else CtStatusTone.NEUTRAL)
                                    Spacer(Modifier.weight(1f))
                                    TextButton(
                                        onClick = { ctOpenBili(context, seasonId = film.id.removePrefix("ss:").toLongOrNull()) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) { Text("B 站打开 ↗", style = CtTheme.typography.labelMedium) }
                                }
                                Text(
                                    if (direct) "当前使用本机已绑定的 B 站账号（${state.biliLocalName}）直连播放；受会员或 DRM 限制时可前往官方页面。"
                                    else "绑定自己的本机 B 站账号后可直连播放，也可前往官方页面。",
                                    style = CtTheme.typography.bodySmall,
                                    color = CtTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(
                                    onClick = { showBiliAccount = true },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(if (state.biliLocalConnected) "管理本机 B 站直连" else "绑定本机 B 站直连", style = CtTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    if (data == null && error == null) item(key = "loading") {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page))
                    }
                    error?.let { message ->
                        item(key = "error") {
                            Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message, error = true) { retry++ } }
                        }
                    }
                    if (data != null && count == 0) item(key = "empty") {
                        Box(Modifier.padding(horizontal = CtDimens.Page)) {
                            CtEmptyState(R.drawable.ic_tv, "暂无可用播放地址", "这个来源暂无播放地址，可以切换来源查找。", actionLabel = "切换来源", onAction = changeSource)
                        }
                    }
                    if (ctKnownLabel(film.videoQuality).isNotBlank() || ctKnownLabel(film.audioQuality).isNotBlank()) item(key = "source-quality") {
                        Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMediaBadges(film.videoQuality, film.audioQuality) }
                    }
                    if (count > 0) {
                        stickyHeader(key = "episodes-sticky") {
                            val topClearance by animateDpAsState(
                                targetValue = if (episodesStuck) 56.dp else 0.dp,
                                animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
                                label = "ep-sticky-pad"
                            )
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(CtTheme.colorScheme.background.copy(alpha = if (episodesStuck) 0.95f else 0f))
                                    .then(if (episodesStuck) Modifier.statusBarsPadding() else Modifier)
                                    .padding(top = topClearance, start = CtDimens.Page, end = CtDimens.Page, bottom = if (episodesStuck) 8.dp else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CtSectionHeader("选集") {
                                    Text("共 $count 集", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                                    if (count > 12) TextButton(onClick = { showAll = true }) { Text("全部") }
                                }
                                if (pageCount > 1) {
                                    Row(
                                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        (0 until pageCount).forEach { seg ->
                                            val from = seg * pageSize + 1
                                            val to = minOf(count, (seg + 1) * pageSize)
                                            CtFilterPill("$from–$to", selected = episodePage == seg) { episodePage = seg }
                                        }
                                    }
                                }
                                if (episodesStuck) HorizontalDivider(color = CtTheme.colorScheme.outlineVariant.copy(alpha = .24f))
                            }
                        }
                        item(key = "episodes-grid") {
                            BoxWithConstraints(Modifier.padding(horizontal = CtDimens.Page)) {
                                val columns = if (maxWidth < 340.dp && LocalDensity.current.fontScale > 1.15f) 3 else if (maxWidth >= 600.dp) 6 else 4
                                val first = (episodePage * pageSize).coerceIn(0, (count - 1).coerceAtLeast(0))
                                val indices = (first until minOf(count, first + pageSize)).toList()
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    indices.chunked(columns).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            row.forEach { index ->
                                                CtEpisodeCell(index, count, index == resume.first, { play(index, 0) }, Modifier.weight(1f))
                                            }
                                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    (data?.description?.takeIf(String::isNotBlank) ?: film.summary.takeIf(String::isNotBlank))?.let { synopsis ->
                        item(key = "synopsis") {
                            Column(Modifier.padding(horizontal = CtDimens.Page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CtSectionHeader("简介")
                                CtExpandableText(synopsis, collapsedLines = 5)
                            }
                        }
                    }
                }
            }

            }
            // Floating translucent back pill + sticky title capsule over full-bleed hero.
            val backInteraction = remember { MutableInteractionSource() }
            TopAppBarSurface(backdrop = topBackdrop, useCouiBlur = false) {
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
                            film.title,
                            style = CtTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            }

            // Quick-play action surface appears only after scrolling past the hero CTA in portrait.
            AnimatedVisibility(
                visible = !wideSplit && showFloatingCta && count > 0,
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
                    CtControlSurface(Modifier.widthIn(max = 520.dp).fillMaxWidth(), shape = CircleShape) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { play(resume.first, resume.second) },
                                modifier = Modifier.weight(1f).height(46.dp),
                                shape = CircleShape
                            ) {
                                Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (record != null) "继续 · 第 ${resume.first + 1} 集" else "立即播放",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { tv.toggleFavorite(film) },
                                enabled = data != null
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_heart),
                                    if (favorite) "取消追剧" else "收藏追剧",
                                    tint = if (favorite) CtTheme.colorScheme.primary else CtTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(onClick = changeSource) {
                                Icon(painterResource(R.drawable.ic_refresh), "切换来源")
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAll && count > 0) CtEpisodeSheet(
        "${film.title} · 选集", count, resume.first,
        onSelect = { showAll = false; play(it, 0) }, onDismiss = { showAll = false }
    )
    if (showBiliAccount) CtBiliAccountSheet(tv, onDismiss = { showBiliAccount = false })
}
