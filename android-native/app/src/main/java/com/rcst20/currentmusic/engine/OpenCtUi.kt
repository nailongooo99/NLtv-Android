package com.rcst20.currentmusic.engine

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.itos.coui.shape.CouiCapsuleShape as CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class CtTab(val label: String, val icon: Int) {
    HOME("首页", R.drawable.ic_home),
    DISCOVER("发现", R.drawable.ic_explore),
    FAVORITES("收藏", R.drawable.ic_library),
    MINE("我的", R.drawable.ic_user)
}


@Composable
internal fun OpenCtScreen(tv: OpenCtViewModel, appearance: EngineAppearance) {
    val state by tv.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dark = appearance.theme == ThemeChoice.DARK ||
        (appearance.theme == ThemeChoice.SYSTEM && isSystemInDarkTheme())
    val window = (context as? androidx.activity.ComponentActivity)?.window
    SideEffect {
        window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        } }
    }
    var tab by rememberSaveable { mutableStateOf(CtTab.HOME) }
    var route by rememberSaveable { mutableStateOf("") }
    var searchSubjectRaw by rememberSaveable { mutableStateOf("") }
    val searchSubject = remember(searchSubjectRaw) {
        runCatching { CtVideo.parse(JSONObject(searchSubjectRaw)) }.getOrNull()
    }
    val clearSearchSubject: () -> Unit = { searchSubjectRaw = ""; tv.clearSourceSwitch() }
    var details by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selected = details.lastOrNull()
    val saved = rememberSaveableStateHolder()
    val search: (String) -> Unit = { word ->
        clearSearchSubject(); route = "search"; details = emptyList()
        if (word.isNotBlank()) tv.search(word)
    }
    val open: (CtVideo) -> Unit = { video ->
        val film = tv.restoreSubject(video, searchSubject.takeIf { route == "search" })
        tv.rememberSubject(film)
        val raw = film.toJson().toString()
        if (details.lastOrNull() != raw) details = details + raw
    }
    val back: () -> Unit = { if (selected != null) details = details.dropLast(1) else route = "" }
    LaunchedEffect(tv) {
        try { tv.sources() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { tv.message(e.message) }
    }
    LaunchedEffect(tv.switchQuery) {
        if (tv.switchQuery.isNotBlank()) {
            searchSubjectRaw = tv.switchSubject?.toJson()?.toString().orEmpty()
            route = "search"; details = emptyList()
            tv.search(tv.switchQuery); tv.switchQuery = ""
        }
    }
    BackHandler(selected != null || route.isNotBlank(), back)
    val reduced = rememberReducedMotion()
    CtTheme(colorScheme = nltvColors(dark, context)) {
        Surface(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalReducedMotion provides reduced) {
            if (selected != null) {
                key(selected) {
                    val video = tv.restoreSubject(CtVideo.parse(JSONObject(selected)))
                    if (video.isCatalog) CtCatalogDetailPage(video, tv, open,
                        onSources = { details = emptyList(); route = "sources" }, onSearch = search, onBack = back)
                    else CtDetailPage(video, tv, onBack = back)
                }
            } else {
                val density = LocalDensity.current
                val keyboard = WindowInsets.ime.getBottom(density) > 0
                val showNavigation = route.isBlank() && !keyboard
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val wide = maxWidth >= 840.dp
                    Scaffold(
                        modifier = Modifier.fillMaxSize().imePadding(),
                        topBar = {
                            TopAppBar(
                                title = { Text(when (route) {
                                    "search" -> "搜索"; "sources" -> "播放源"; "live" -> "电视直播"
                                    "history" -> "观看历史"; "settings" -> "设置"; else -> "NLtv"
                                }) },
                                navigationIcon = { if (route.isNotBlank()) IconButton(onClick = back) {
                                    Icon(painterResource(R.drawable.ic_back), "返回")
                                } },
                                actions = {
                                    if (route != "search") IconButton(onClick = { search("") }) {
                                        Icon(painterResource(R.drawable.ic_search), "搜索影视")
                                    }
                                    if (route != "settings") IconButton(onClick = { route = "settings" }) {
                                        Icon(painterResource(R.drawable.ic_settings), "设置")
                                    }
                                }
                            )
                        },
                        bottomBar = {
                            if (showNavigation && !wide) CtBottomNavigation(tab) { tab = it }
                        }
                    ) { padding ->
                        Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                            if (showNavigation && wide) CtWideNavigation(tab) { tab = it }
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                CompositionLocalProvider(LocalShellPadding provides PaddingValues(0.dp)) {
                                    when (route) {
                                        "search" -> CtSearchPage(tv, open, sources = { route = "sources" }, subject = searchSubject, clearSubject = clearSearchSubject)
                                        "sources" -> CtSourcesPage(tv)
                                        "live" -> CtLivePage(tv)
                                        "history" -> CtHistoryPage(tv, open)
                                        "settings" -> CtSettingsPage(tv, appearance, sources = { route = "sources" }, history = { route = "history" })
                                        else -> saved.SaveableStateProvider(tab.name) {
                                            when (tab) {
                                                CtTab.HOME -> CtHomePage(tv, open, live = { route = "live" }, sources = { route = "sources" }, history = { route = "history" }, discover = { tab = CtTab.DISCOVER })
                                                CtTab.DISCOVER -> CtDiscoverPage(tv, open)
                                                CtTab.FAVORITES -> CtFavoritesPage(tv, open)
                                                CtTab.MINE -> CtMinePage(tv, history = { route = "history" }, live = { route = "live" }, sources = { route = "sources" }, settings = { route = "settings" })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
internal fun CtBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(shellContentPadding(horizontal = CtDimens.Page, extraTop = 12.dp, extraBottom = 24.dp)),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content
    )
}

@Composable
internal fun CtMessage(text: String, error: Boolean = false, retry: (() -> Unit)? = null) {
    val colors = CtTheme.colorScheme
    Surface(
        shape = com.itos.coui.shape.CouiShape(18.dp),
        color = if (error) colors.errorContainer else colors.surfaceContainerLow,
        contentColor = if (error) colors.onErrorContainer else colors.onSurface
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                style = CtTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
            )
            retry?.let { TextButton(onClick = it) { Text("重试") } }
        }
    }
}

@Composable
private fun CtQuickShortcutPill(icon: Int, label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label) },
        leadingIcon = { Icon(painterResource(icon), null, Modifier.size(AssistChipDefaults.IconSize)) })
}

@Composable
private fun CtHeroBanner(items: List<JSONObject>?, error: String?, onRetry: () -> Unit, listState: LazyListState, open: (CtVideo) -> Unit) {
    val featured = items.orEmpty().take(5).map { ctChartItem(it, "豆瓣") }
    if (items == null && error == null) {
        Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (featured.isEmpty()) return
    val pager = rememberPagerState(pageCount = { featured.size })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp) { page ->
            val film = featured[page]
            Card(onClick = { open(film) }, modifier = Modifier.fillMaxWidth(), shape = CtTheme.shapes.large) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.widthIn(max = 132.dp).weight(.37f).aspectRatio(2f / 3f).clip(CtTheme.shapes.medium).background(CtTheme.colorScheme.surfaceContainerHigh)) {
                        AsyncImage(OpenCtApi.image(film.cover), film.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Column(Modifier.weight(.63f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("本周热映 #${page + 1}", style = CtTheme.typography.labelMedium, color = CtTheme.colorScheme.primary)
                        Text(film.title, style = CtTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        CtRatingBadge(film)
                        if (film.year.isNotBlank()) Text(film.year, style = CtTheme.typography.bodyMedium)
                        Button(onClick = { open(film) }) { Text("查看详情") }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(featured.size) { index ->
                Box(Modifier.padding(4.dp).size(if (index == pager.currentPage) 10.dp else 8.dp)
                    .clip(CircleShape).background(if (index == pager.currentPage) CtTheme.colorScheme.primary else CtTheme.colorScheme.outlineVariant))
            }
        }
    }
}

@Composable
private fun CtContinueCard(video: CtVideo, progress: JSONObject, onClick: () -> Unit) {
    val duration = progress.optLong("duration")
    val position = progress.optLong("position")
    val ratio = if (duration > 0) (position.toDouble() / duration.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
    val posterShape = com.itos.coui.shape.CouiShape(12.dp)
    CtSurfaceCard(modifier = Modifier.width(248.dp), onClick = onClick, shape = com.itos.coui.shape.CouiShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(62.dp).height(92.dp)

                    .clip(posterShape)
                    .background(CtTheme.colorScheme.surfaceContainerHigh)
            ) {
                Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(22.dp), tint = CtTheme.colorScheme.onSurfaceVariant.copy(alpha = .42f))
                AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = .58f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(13.dp), tint = Color.White)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(video.title, style = CtTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("第 ${progress.optInt("index") + 1} 集", style = CtTheme.typography.labelMedium, color = CtTheme.colorScheme.primary)
                if (duration > 0) {
                    Text(
                        "${ctTime(position)} / ${ctTime(duration)}",
                        style = CtTheme.typography.labelSmall,
                        color = CtTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                        color = CtTheme.colorScheme.primary,
                        trackColor = CtTheme.colorScheme.surfaceContainerHighest
                    )
                } else if (video.sourceName.isNotBlank()) {
                    Text(ctSourceLabel(video.sourceName), style = CtTheme.typography.labelSmall, color = CtTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CtHomePage(
    tv: OpenCtViewModel, open: (CtVideo) -> Unit,
    live: () -> Unit, sources: () -> Unit, history: () -> Unit, discover: () -> Unit
) {
    val state by tv.state.collectAsStateWithLifecycle()
    val store = tv.store
    val recent = remember(state.revision) { store?.map("watch").orEmpty().take(10) }
    val entries = listOf(
        Triple(R.drawable.ic_explore, "发现榜单", discover),
        Triple(R.drawable.ic_tv, "电视直播", live),
        Triple(R.drawable.ic_chart, "点播源", sources),
        Triple(R.drawable.ic_clock, "观看历史", history)
    )
    var hotData by remember { mutableStateOf<List<JSONObject>?>(null) }
    var hotError by remember { mutableStateOf<String?>(null) }
    var hotRetry by remember { mutableIntStateOf(0) }
    LaunchedEffect(hotRetry) {
        hotError = null
        try {
            hotData = tv.api.call("/api/hot-list", mapOf("id" to "douban_movie_weekly"))
                .optJSONArray("items")?.objects().orEmpty().take(12)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { hotError = e.message }
    }
    val shell = LocalShellPadding.current
    val reduced = LocalReducedMotion.current
    val listState = rememberLazyListState()
    val shortcutsStuck by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    val stickyTopPad by animateDpAsState(
        targetValue = if (shortcutsStuck) shell.calculateTopPadding() else 0.dp,
        animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
        label = "ct-home-sticky-top"
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 0.dp, bottom = shell.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "hero") {
            CtHeroBanner(hotData, hotError, { hotRetry++ }, listState, open)
        }
        stickyHeader(key = "shortcuts") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(CtTheme.colorScheme.surface)
                    .padding(top = stickyTopPad)
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = if (shortcutsStuck) 8.dp else 0.dp)
                ) {
                    items(entries, key = { it.second }) { (icon, label, action) ->
                        CtQuickShortcutPill(icon, label, action)
                    }
                }
                if (shortcutsStuck) {
                    HorizontalDivider(color = CtTheme.colorScheme.outlineVariant.copy(alpha = .28f))
                }
            }
        }
        state.message?.let { message ->
            item(key = "message") {
                Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(message) }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "continue") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CtSectionHeader("继续观看", Modifier.padding(horizontal = CtDimens.Page)) {
                        TextButton(onClick = history) { Text("查看全部") }
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                        contentPadding = PaddingValues(horizontal = CtDimens.Page)
                    ) {
                        items(recent, key = { CtVideo.parse(it).key }) { row ->
                            val video = CtVideo.parse(row)
                            CtContinueCard(video, row) { open(video) }
                        }
                    }
                }
            }
        }
        item(key = "hot") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CtSectionHeader("热门电影", Modifier.padding(horizontal = CtDimens.Page)) {
                    TextButton(onClick = discover) { Text("查看全部") }
                }
                hotError?.let {
                    Box(Modifier.padding(horizontal = CtDimens.Page)) { CtMessage(it, error = true) { hotRetry++ } }
                }
                if (hotData == null && hotError == null) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                        contentPadding = PaddingValues(horizontal = CtDimens.Page)
                    ) {
                        items(4) { CtPosterSkeleton(Modifier.width(CtDimens.PosterWidth)) }
                    }
                }
                hotData?.let { rows ->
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
        }
    }
}

@Composable
internal fun CtVideoRow(video: CtVideo, progress: JSONObject? = null, click: () -> Unit, remove: (() -> Unit)? = null) {
    val posterShape = com.itos.coui.shape.CouiShape(10.dp)
    CtSurfaceCard(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.width(64.dp).height(96.dp)

                    .clip(posterShape)
                    .background(CtTheme.colorScheme.surfaceContainerHigh)
            ) {
                Icon(painterResource(R.drawable.ic_tv), null, Modifier.align(Alignment.Center).size(22.dp), tint = CtTheme.colorScheme.onSurfaceVariant.copy(alpha = .42f))
                AsyncImage(OpenCtApi.image(video.cover), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(video.title, style = CtTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (video.sourceName.isNotBlank()) {
                    Text(ctSourceLabel(video.sourceName), style = CtTheme.typography.labelSmall, color = CtTheme.colorScheme.onSurfaceVariant)
                }
                progress?.let { p ->
                    val duration = p.optLong("duration")
                    val position = p.optLong("position")
                    Text(
                        if (duration > 0) "第 ${p.optInt("index") + 1} 集 · ${ctTime(position)} / ${ctTime(duration)}" else "第 ${p.optInt("index") + 1} 集",
                        style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.primary
                    )
                    if (duration > 0) {
                        LinearProgressIndicator(
                            progress = { (position.toDouble() / duration.toDouble()).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = CtTheme.colorScheme.primary,
                            trackColor = CtTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
            remove?.let {
                IconButton(onClick = it, modifier = Modifier.engineFocusRing(CircleShape)) {
                    Icon(painterResource(R.drawable.ic_clear), "删除${video.title}", Modifier.size(18.dp), tint = CtTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun CtPoster(video: CtVideo, click: () -> Unit, qualities: Boolean = false) {
    CtPosterCard(video, click, Modifier.fillMaxWidth(), showSource = !qualities)
}

@Composable
private fun CtFavoritesPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val favorites = remember(state.revision) { tv.store?.map("favorites").orEmpty().map(CtVideo::parse) }
    var managing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<CtVideo?>(null) }
    val shell = LocalShellPadding.current
    LaunchedEffect(favorites.isEmpty()) { if (favorites.isEmpty()) managing = false }
    Column(Modifier.fillMaxSize().padding(top = shell.calculateTopPadding())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("收藏与追剧", style = CtTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    if (managing) "点击海报右上角移除收藏" else "共 ${favorites.size} 部 · 长按海报可快速移出",
                    style = CtTheme.typography.bodySmall,
                    color = CtTheme.colorScheme.onSurfaceVariant
                )
            }
            if (favorites.isNotEmpty()) {
                FilledTonalButton(onClick = { managing = !managing }, shape = CircleShape) {
                    Text(if (managing) "完成" else "管理")
                }
            }
        }
        if (favorites.isEmpty()) {
            Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 8.dp)) {
                CtEmptyState(R.drawable.ic_heart, "还没有收藏影片", "在影片详情或播放页点击收藏，会在这里保留片源与选集入口。")
            }
        } else {
            BoxWithConstraints(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    GridCells.Fixed(ctPosterColumns(maxWidth)),
                    contentPadding = PaddingValues(
                        start = CtDimens.Page, end = CtDimens.Page,
                        top = 8.dp, bottom = shell.calculateBottomPadding() + 20.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(CtDimens.Gap),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(favorites, key = { it.key }) { video ->
                        CtPosterCard(
                            video = video,
                            click = { if (managing) tv.toggleFavorite(video) else open(video) },
                            modifier = Modifier.fillMaxWidth(),
                            onLongClick = { removing = video },
                            topEndOverlay = if (managing) {
                                {
                                    Surface(
                                        onClick = { tv.toggleFavorite(video) },
                                        shape = CircleShape,
                                        color = CtTheme.colorScheme.errorContainer,
                                        contentColor = CtTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(painterResource(R.drawable.ic_clear), "取消收藏 ${video.title}", Modifier.size(14.dp))
                                        }
                                    }
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }
    removing?.let { film ->
        CtConfirm("取消收藏？", "将《${film.title}》移出收藏列表。", { removing = null }) {
            tv.toggleFavorite(film); removing = null
        }
    }
}

@Composable
private fun CtHistoryPage(tv: OpenCtViewModel, open: (CtVideo) -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val rows = remember(state.revision) { tv.store?.map("watch").orEmpty() }
    var clear by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 10.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("观看历史", style = CtTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("共 ${rows.size} 条记录", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                }
                if (rows.isNotEmpty()) TextButton(onClick = { clear = true }) { Text("清空") }
            }
        }
        if (rows.isEmpty()) item(key = "empty") {
            CtEmptyState(R.drawable.ic_clock, "还没有观看记录", "播放影片后，这里会自动保存当前集数与观看进度。")
        }
        items(rows, key = { "${it.value("sourceKey")}/${it.value("vodId")}" }) { row ->
            val video = CtVideo.parse(row)
            CtVideoRow(video, row, { open(video) }) { tv.remove("watch", video.key) }
        }
    }
    if (clear) CtConfirm("清空观看历史？", "本机观看进度将清空，并在连接云同步后同步删除。", { clear = false }) { tv.clear("watch"); clear = false }
}

@Composable
private fun CtMinePage(tv: OpenCtViewModel, history: () -> Unit, live: () -> Unit, sources: () -> Unit, settings: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val favorites = remember(state.revision) { tv.store?.map("favorites").orEmpty().size }
    val watched = remember(state.revision) { tv.store?.map("watch").orEmpty().size }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text("我的", style = CtTheme.typography.headlineMedium)
            CtSurfaceCard(Modifier.padding(top = 12.dp)) {
                ListItem(headlineContent = { Text("本机观影记录") }, supportingContent = { Text("收藏 $favorites 部 · 观看 $watched 部") },
                    leadingContent = { Icon(painterResource(R.drawable.ic_library), null) })
            }
        }
        item {
            CtSettingsGroup("常用功能") {
                CtSettingsRow("观看历史", "继续观看并管理播放进度", R.drawable.ic_clock, onClick = history)
                CtSettingsDivider()
                CtSettingsRow("电视直播", "管理自定义 M3U 源和频道", R.drawable.ic_tv, onClick = live)
                CtSettingsDivider()
                CtSettingsRow("点播源管理", "启用来源、测速与恢复隔离源", R.drawable.ic_chart, onClick = sources)
                CtSettingsDivider()
                CtSettingsRow("设置与数据管理", "外观、播放、备份与记录清理", R.drawable.ic_settings, onClick = settings)
            }
        }
    }
}

@Composable
internal fun CtConfirm(title: String, description: String, dismiss: () -> Unit, confirm: () -> Unit) {
    com.itos.coui.dialog.Dialog(
        onDismissRequest = dismiss, title = title, message = description,
        confirmAction = com.itos.coui.dialog.CouiDialogAction("确认", confirm,
            style = com.itos.coui.button.CouiButtonStyle.Primary),
        dismissAction = com.itos.coui.dialog.CouiDialogAction("取消", dismiss)
    )
}

internal fun ctTime(seconds: Long): String {
    val value = seconds.coerceAtLeast(0)
    return if (value >= 3600) "%d:%02d:%02d".format(value / 3600, value / 60 % 60, value % 60) else "%d:%02d".format(value / 60, value % 60)
}


/** Android 14+ uses the reference floating navigation; API 33 uses its native capsule buttons.
 * The same tab selection and adaptive screen structure are kept on every device. */
@Composable
private fun CtBottomNavigation(tab: CtTab, onSelected: (CtTab) -> Unit) {
    if (android.os.Build.VERSION.SDK_INT >= 34) {
        val items = CtTab.entries.map { destination ->
            com.itos.coui.navigation.CouiNavigationItem(destination.label,
                androidx.compose.ui.graphics.vector.ImageVector.vectorResource(destination.icon))
        }
        com.itos.coui.navigation.NavigationBar(items = items, selectedIndex = tab.ordinal,
            onSelection = { onSelected(CtTab.entries[it]) })
    } else {
        Row(Modifier.fillMaxWidth().background(CtTheme.colorScheme.background)
            .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(com.itos.coui.shape.CouiCapsuleShape).background(CtTheme.colorScheme.surfaceContainerLow)
            .padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            CtTab.entries.forEach { destination ->
                CtNavItem(destination, tab == destination, Modifier.weight(1f)) { onSelected(destination) }
            }
        }
    }
}

@Composable
private fun CtWideNavigation(tab: CtTab, onSelected: (CtTab) -> Unit) {
    Column(Modifier.width(96.dp).fillMaxHeight().background(CtTheme.colorScheme.background)
        .padding(horizontal = 8.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CtTab.entries.forEach { destination ->
            CtNavItem(destination, tab == destination, Modifier.fillMaxWidth()) { onSelected(destination) }
        }
    }
}

@Composable
private fun CtNavItem(destination: CtTab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = if (selected) com.itos.coui.button.CouiButtonDefaults.secondaryColors().copy(
        surface = CtTheme.colorScheme.primaryContainer, content = CtTheme.colorScheme.primary)
        else com.itos.coui.button.CouiButtonDefaults.transparentColors()
    com.itos.coui.button.Button(modifier = modifier, onClick = onClick, colors = colors,
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(painterResource(destination.icon), null)
            Text(destination.label, style = CtTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
