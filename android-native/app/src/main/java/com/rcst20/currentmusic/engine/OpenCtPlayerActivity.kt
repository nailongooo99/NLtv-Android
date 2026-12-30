@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OpenCtPlayerActivity : ComponentActivity() {
    private var controller: MediaController? = null
    private var pip by mutableStateOf(false)
    private lateinit var tv: OpenCtViewModel
    private var privateSpace = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EngineApplication
        if (!app.versionUpdate.allowed) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish(); return
        }
        privateSpace = intent.getLongExtra("owner", NLTV_LOCAL_OWNER) == NLTV_PRIVATE_OWNER
        if (privateSpace && !CtPrivacySession.state.value.open) { finish(); return }
        if (privateSpace) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        tv = engineModel(app, privateSpace)
        setContent {
            val privacy by CtPrivacySession.state.collectAsStateWithLifecycle()
            LaunchedEffect(privacy.open) { if (privateSpace && !privacy.open) { controller?.pause(); finish() } }
            if (privateSpace && !privacy.open) return@setContent
            val appearance = remember { EngineAppearance(this) }
            val dark = appearance.theme == ThemeChoice.DARK ||
                (appearance.theme != ThemeChoice.LIGHT && androidx.compose.foundation.isSystemInDarkTheme())
            val reduced = rememberReducedMotion()
            CtTheme(colorScheme = nltvColors(dark, this)) {
                CompositionLocalProvider(
                    LocalReducedMotion provides reduced
                ) {
                    CtPlayerPage(tv, intent, pip, playerReady = { controller = it }, finish = { controller?.pause(); finish() },
                        pictureInPicture = ::enterPip, activity = this)
                }
            }
        }
    }
    private fun enterPip() {
        if (privateSpace || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        if (controller?.currentMediaItem == null) return
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }
    }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (controller?.isPlaying == true) enterPip() }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
    }
    override fun onStop() {
        super.onStop()
        if (pip && !isInPictureInPictureMode) controller?.pause()
    }
    override fun onDestroy() { if (isFinishing && ::tv.isInitialized) tv.pauseVideo(); controller = null; super.onDestroy() }
    companion object {
        internal fun open(context: Context, video: CtVideo, index: Int, position: Long, owner: Long) {
            context.startActivity(Intent(context, OpenCtPlayerActivity::class.java).putExtra("video", video.toJson().toString())
                .putExtra("index", index).putExtra("position", position).putExtra("owner", owner))
        }
        internal fun openLive(context: Context, channel: CtChannel, owner: Long) {
            context.startActivity(Intent(context, OpenCtPlayerActivity::class.java)
                .putExtra("video", CtVideo("__live__", channel.url, channel.name, channel.logo, channel.group).toJson().toString())
                .putExtra("live", channel.url).putExtra("owner", owner))
        }
    }
}

@Composable
private fun CtPlayerPage(tv: OpenCtViewModel, launch: Intent, pip: Boolean, playerReady: (MediaController?) -> Unit,
    finish: () -> Unit, pictureInPicture: () -> Unit, activity: ComponentActivity) {
    val state by tv.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var player by remember { mutableStateOf<MediaController?>(null) }
    var detail by remember { mutableStateOf<CtDetail?>(null) }
    var current by remember { mutableStateOf<CtVideo?>(null) }
    var index by remember { mutableIntStateOf(launch.getIntExtra("index", 0).coerceAtLeast(0)) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf(CtPlaybackFormat()) }
    var fullscreen by rememberSaveable { mutableStateOf(tv.setting("startFullscreen", false)) }
    var episodes by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var switching by remember { mutableStateOf(false) }
    var sourceFailure by remember { mutableIntStateOf(0) }
    // Never send private-space URLs or titles to an external renderer.
    val cast = remember(context, tv.privateSpace) { if (tv.privateSpace) null else CtCastState(CtDlnaClient(context)) }
    var castSheet by remember { mutableStateOf(false) }
    DisposableEffect(cast) { onDispose { cast?.close() } }
    LaunchedEffect(current?.key, index) { cast?.mediaChanged() }

    var owner by remember { mutableLongStateOf(launch.getLongExtra("owner", state.owner)) }
    var favorite by remember(current?.key) {
        mutableStateOf(current?.let { tv.store?.entry("favorites", it.key) != null } == true)
    }
    val danmakuClient = remember { OpenCtDanmakuClient() }
    val danmakuStore = remember(state.owner) { OpenCtDanmakuStore(context, state.owner) }
    val danmakuPrefs = remember(context) { OpenCtDanmakuPrefs(context) }
    var danmakuMatch by remember(current?.key, index, state.owner) {
        mutableStateOf(current?.let { film -> danmakuStore.get(film.key, index) })
    }
    var danmakuOn by remember { mutableStateOf(tv.setting("danmakuOn", true)) }
    var danmakuComments by remember { mutableStateOf(emptyList<CtDanmakuItem>()) }
    var danmakuLoading by remember { mutableStateOf(false) }
    var danmakuRetry by remember { mutableIntStateOf(0) }
    var danmakuError by remember { mutableStateOf<String?>(null) }
    var danmakuSheet by remember { mutableStateOf(false) }
    var danmakuSheetTab by remember { mutableIntStateOf(0) }
    var adMarks by remember(current?.key, index, state.revision) {
        mutableStateOf(current?.let { tv.adMarks(it, index) }.orEmpty())
    }
    var adSheet by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    val skipAds = tv.setting("skipAds", true)
    val adSkipped = remember(current?.key, index) { mutableSetOf<String>() }
    val isLive = current?.source == "__live__"
    val isBili = current?.source == CT_BILI_SOURCE
    val biliRows by tv.biliPlayback.collectAsStateWithLifecycle()
    val epId = detail?.episodes?.getOrNull(index)?.biliEpId ?: 0
    val biliInfo = biliRows[epId]
    var chooseQuality by remember { mutableStateOf(false) }
    var showBiliAccount by remember { mutableStateOf(false) }
    var directBeforeSheet by remember { mutableStateOf(state.biliLocalConnected) }
    var selectedQuality by remember(current?.key) { mutableStateOf(tv.biliQuality) }
    LaunchedEffect(chooseQuality) { if (chooseQuality) selectedQuality = tv.biliQuality }
    val reloadBiliStream = {
        error = null
        val currentPlayer = player
        if (currentPlayer?.isConnected == true && currentPlayer.currentMediaItem != null) {
            tv.selectBiliQuality(tv.biliQuality)
        } else retry++
    }
    val close = { if (fullscreen && !pip) fullscreen = false else finish() }
    BackHandler(onBack = close)
    LaunchedEffect(state.owner) { if (state.owner != owner || state.owner <= 0) finish() }
    LaunchedEffect(player, current?.key, index) {
        while (true) {
            positionMs = player?.currentPosition ?: 0L
            delay(500)
        }
    }
    LaunchedEffect(epId, isBili, current?.key, index, state.owner) {
        if (isBili && epId > 0) {
            val saved = current?.let { danmakuStore.get(it.key, index) }
            if (saved == null) {
                danmakuMatch = CtDanmakuMatch(
                    "ep:$epId",
                    current?.title.orEmpty(),
                    detail?.episodes?.getOrNull(index)?.title.orEmpty(),
                    index + 1
                )
            }
        }
    }
    LaunchedEffect(danmakuMatch?.id, danmakuOn, current?.key, index, danmakuRetry) {
        val match = danmakuMatch
        if (!danmakuOn || match == null) {
            danmakuComments = emptyList()
            danmakuError = null
            danmakuLoading = false
            return@LaunchedEffect
        }
        danmakuLoading = true
        danmakuError = null
        danmakuComments = emptyList()
        try {
            danmakuComments = danmakuClient.comments(match.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            danmakuError = e.message ?: "弹幕加载失败"
        } finally {
            danmakuLoading = false
        }
    }
    LaunchedEffect(player, adMarks, skipAds, isLive, index, current?.key) {
        if (isLive || !skipAds) return@LaunchedEffect
        while (true) {
            val p = player
            if (p != null && p.isConnected && p.isPlaying) {
                val position = p.currentPosition
                for (mark in adMarks) {
                    val start = mark.optLong("startMs")
                    val end = mark.optLong("endMs")
                    if (end > start && position >= start && position < end - 250) {
                        val key = mark.value("key").ifBlank { mark.value("id") }
                        if (adSkipped.add(key)) {
                            val duration = p.duration.takeIf { it > 0 } ?: end
                            p.seekTo(minOf(end, duration))
                            android.widget.Toast.makeText(context, "已跳过广告", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            delay(500)
        }
    }
    LaunchedEffect(sourceFailure) {
        if (sourceFailure > 0 && !pip && current?.source?.let { it != "__live__" } == true) {
            castSheet = false; switching = true
        }
    }
    LaunchedEffect(epId, biliInfo?.error) {
        if (epId > 0 && !biliInfo?.error.isNullOrBlank() && !pip) {
            castSheet = false; switching = true
        }
    }
    LaunchedEffect(retry) {
        loading = true; error = null
        try {
            val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, if (tv.privateSpace) OpenCtPrivatePlaybackService::class.java else OpenCtPlaybackService::class.java))).buildAsync()
            val connected = suspendCancellableCoroutine<MediaController> { next ->
                next.invokeOnCancellation { MediaController.releaseFuture(future) }
                future.addListener({ try { if (next.isActive) next.resume(future.get()) } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) } }, ContextCompat.getMainExecutor(context))
            }
            player = connected; playerReady(connected)
            val requested = launch.getStringExtra("video")?.let { CtVideo.parse(JSONObject(it)) }
            val existing = connected.currentMediaItem?.mediaMetadata?.extras
            if (requested == null && existing == null) throw IllegalStateException("播放会话已结束，请重新选择影片")
            val video = requested ?: CtVideo.parse(JSONObject(existing!!.getString("video").orEmpty()))
            current = video
            val selected = launch.getIntExtra("index", -1)
            val currentVideo = existing?.getString("video")?.let { CtVideo.parse(JSONObject(it)) }
            if (currentVideo?.key != video.key || (selected >= 0 && connected.currentMediaItemIndex != selected) || retry > 0) {
                val data = if (video.source == "__live__") CtDetail(video, listOf(CtEpisode("live", video.title, launch.getStringExtra("live") ?: video.id)), "") else tv.detail(video)
                detail = data; current = data.video
                require(data.episodes.isNotEmpty()) { "该影片没有播放地址，请更换来源" }
                val start = selected.coerceIn(0, data.episodes.lastIndex)
                if (currentVideo?.key != video.key) tv.resetBiliQuality()
                val items = data.episodes.mapIndexed { i, episode -> ctMediaItem(data.video, episode, i, owner, tv.biliQuality, forceProxy = retry % 2 == 1) }
                connected.setMediaItems(items, start, launch.getLongExtra("position", 0).coerceAtLeast(0)); connected.prepare(); connected.play()
            } else {
                if (video.source != "__live__") {
                    val data = tv.detail(video)
                    detail = data; current = data.video
                }
                connected.play()
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { loading = false; error = e.message ?: "播放器连接失败，请重试"; sourceFailure++ }
    }
    DisposableEffect(player) {
        val p = player
        var failedOver = ""
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                index = player.currentMediaItemIndex.coerceAtLeast(0); playing = player.isPlaying
                loading = player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE && player.playerError == null
                player.currentMediaItem?.mediaMetadata?.extras?.getString("video")?.let { raw -> current = runCatching { tv.restoreSubject(CtVideo.parse(JSONObject(raw))) }.getOrNull() }
                if (player.playbackState == Player.STATE_READY) error = null
                info = ctPlaybackInfo(player)
            }
            override fun onPlayerError(failure: PlaybackException) {
                val item = p?.currentMediaItem
                val raw = item?.mediaMetadata?.extras?.getString("raw")?.toHttpUrlOrNull()
                if (item?.mediaMetadata?.extras?.getLong("biliEpId", 0)?.let { it > 0 } == true) {
                    error = "番剧播放未完成，可重试或在哔哩哔哩打开"; loading = false; sourceFailure++
                    return
                }
                if (p != null && item != null && failedOver != item.mediaId && raw?.isHttps == true &&
                    p.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
                    failedOver = item.mediaId
                    val pos = p.currentPosition
                    val alternate = if (item.localConfiguration?.uri?.toString() == raw.toString())
                        OpenCtApi.proxy(raw.toString()) else raw.toString()
                    error = "当前线路播放失败，正在尝试备用线路…"
                    try {
                        p.replaceMediaItem(p.currentMediaItemIndex, item.buildUpon().setUri(alternate).build())
                        p.seekTo(pos); p.prepare(); p.play()
                        return
                    } catch (_: Exception) { /* Fall through to the explicit source chooser. */ }
                }
                error = "播放失败，请重试或更换来源"; loading = false; sourceFailure++
            }
        }
        p?.addListener(listener)
        onDispose { p?.removeListener(listener); p?.release() }
    }
    val originalOrientation = remember(activity) { activity.requestedOrientation }
    LaunchedEffect(fullscreen, pip) {
        activity.requestedOrientation = when {
            pip -> originalOrientation
            fullscreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            originalOrientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> originalOrientation
        }
    }
    val lightSystemBars = !fullscreen && !pip && CtTheme.colorScheme.background.luminance() > .5f
    SideEffect {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.isAppearanceLightStatusBars = lightSystemBars
        bars.isAppearanceLightNavigationBars = lightSystemBars
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullscreen || pip) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
        if (playing) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    DisposableEffect(activity) { onDispose {
        activity.requestedOrientation = originalOrientation
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).show(WindowInsetsCompat.Type.systemBars())
    } }
    OpenCtPlayerSurface(immersive = fullscreen || pip, cover = current?.cover.orEmpty()) {
        Column(Modifier.fillMaxSize()
            .then(if (pip || fullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing))) {
            OpenCtVideoStage(player = player, pip = pip, fullscreen = fullscreen, isLive = isLive,
                loading = loading, error = biliInfo?.error ?: error, mediaInfo = info.summary,
                episodeLabel = if (isLive) "直播" else "第 ${index + 1} / ${detail?.episodes?.size ?: player?.mediaItemCount ?: 0} 集",
                canChooseEpisode = detail?.episodes?.isNotEmpty() == true,
                title = current?.title ?: "NLtv 播放", onBack = close,
                modifier = Modifier.fillMaxWidth().then(if (fullscreen || pip) Modifier.weight(1f) else Modifier.aspectRatio(16f / 9)),
                onFullscreen = { fullscreen = !fullscreen }, onPip = pictureInPicture, onEpisodes = { episodes = true },
                onSwitchSource = { switching = true },
                onCast = if (cast != null) ({ castSheet = true }) else null,
                onRetry = {
                    val currentPlayer = player
                    if (currentPlayer?.isConnected == true && currentPlayer.currentMediaItem != null) {
                        val data = detail
                        val active = data?.episodes?.getOrNull(currentPlayer.currentMediaItemIndex)
                        if (data != null && active != null && active.url.toHttpUrlOrNull()?.isHttps == true &&
                            (data.video.source.startsWith("vod_") || data.video.source == "__live__") &&
                            currentPlayer.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
                            val forceProxy = currentPlayer.currentMediaItem?.localConfiguration?.uri?.toString() == active.url
                            val position = currentPlayer.currentPosition.coerceAtLeast(0L)
                            val currentIndex = currentPlayer.currentMediaItemIndex.coerceIn(0, data.episodes.lastIndex)
                            currentPlayer.setMediaItems(data.episodes.mapIndexed { i, item ->
                                ctMediaItem(data.video, item, i, owner, tv.biliQuality, forceProxy)
                            }, currentIndex, position)
                        }
                        currentPlayer.prepare(); currentPlayer.play()
                    } else retry++
                },
                danmaku = danmakuComments, danmakuEnabled = danmakuOn && danmakuMatch != null,
                danmakuOffsetMs = danmakuMatch?.offsetMs ?: 0, danmakuError = danmakuError,
                danmakuConfig = danmakuPrefs.config,
                onDanmaku = {
                    if (danmakuMatch == null) {
                        danmakuSheetTab = 0
                        danmakuSheet = true
                    } else {
                        danmakuOn = !danmakuOn
                        tv.setSetting("danmakuOn", danmakuOn)
                    }
                },
                onDanmakuSettings = {
                    danmakuSheetTab = 1
                    danmakuSheet = true
                },
                onAdMarks = { adSheet = true },
                qualityLabel = if (isBili) biliInfo?.label?.ifBlank { "清晰度" } ?: "清晰度" else null,
                onQuality = { chooseQuality = true },
                onOfficial = if (isBili) ({ ctOpenBili(context, epId = epId.takeIf { it > 0 },
                    seasonId = current?.id?.removePrefix("ss:")?.toLongOrNull()) }) else null,
                biliAccountLabel = if (isBili) {
                    if (!state.biliLocalConnected || biliInfo?.errorCode == "bilibili_session_expired") "本机 B 站登录" else "管理 B 站账号"
                } else null,
                onBiliAccount = if (isBili) ({
                    directBeforeSheet = state.biliLocalConnected
                    showBiliAccount = true
                }) else null)
            if (!pip && !fullscreen) Column(Modifier.fillMaxWidth().weight(1f)) {
                CtWatchInfo(
                    video = current, detail = detail, index = index, isLive = isLive, info = info,
                    favorite = favorite, connected = player?.isConnected == true,
                    onFavorite = { current?.let { favorite = !favorite; tv.toggleFavorite(it) } },
                    onSource = { switching = true },
                    onCast = if (cast != null) ({ castSheet = true }) else null,
                    onEpisodes = { episodes = true },
                    onEpisode = { selected ->
                        player?.takeIf { it.isConnected }?.let { controller ->
                            if (controller.currentMediaItemIndex != selected) controller.seekTo(selected, 0)
                            controller.play()
                        }
                    },
                    danmakuEnabled = danmakuOn && danmakuMatch != null,
                    adMarkCount = adMarks.size,
                    onDanmaku = { danmakuSheetTab = 0; danmakuSheet = true },
                    onAdMarks = { adSheet = true },
                    qualityLabel = if (isBili) biliInfo?.label?.ifBlank { "自动最高" } ?: "自动最高" else null,
                    onQuality = { chooseQuality = true },
                    onOfficial = if (isBili) ({
                        ctOpenBili(context, epId = epId.takeIf { it > 0 }, seasonId = current?.id?.removePrefix("ss:")?.toLongOrNull())
                    }) else null
                )
            }
        }
        if (castSheet && !pip && cast != null) {
            val item = player?.currentMediaItem
            val raw = item?.localConfiguration?.uri?.toString()?.toHttpUrlOrNull()
            val url = raw?.takeIf { it.username.isEmpty() && it.password.isEmpty() && !isBili }?.toString()
            val castMediaId = item?.mediaId
            val sourcePath = item?.mediaMetadata?.extras?.getString("raw").orEmpty()
            val mime = when {
                sourcePath.contains(".m3u8", true) -> "application/vnd.apple.mpegurl"
                sourcePath.contains(".mpd", true) -> "application/dash+xml"
                else -> "video/mp4"
            }
            CtCastSheet(cast, url, listOf(current?.title.orEmpty(), detail?.episodes?.getOrNull(index)?.title.orEmpty())
                .filter(String::isNotBlank).distinct().joinToString(" · "),
                if (isLive) 0 else positionMs, mime, onStarted = { if (player?.currentMediaItem?.mediaId == castMediaId) player?.pause() else cast.mediaChanged() }, onDismiss = { castSheet = false })
        }
        if (switching && !pip) current?.takeIf { it.source != "__live__" }?.let { film ->
            CtSourceSwitchSheet(tv, film, detail, index, player?.currentPosition ?: positionMs,
                onDismiss = { switching = false },
                onSelected = { next, target, position ->
                    val controller = player?.takeIf { it.isConnected && it.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) }
                    if (controller == null) {
                        // No usable session: open the selected source as a fresh playback request.
                        OpenCtPlayerActivity.open(context, next.video, target, position, owner)
                        switching = false; finish()
                    } else {
                        tv.resetBiliQuality()
                        val items = next.episodes.mapIndexed { i, episode ->
                            ctMediaItem(next.video, episode, i, owner, tv.biliQuality)
                        }
                        controller.setMediaItems(items, target, position)
                        detail = next; current = next.video; index = target
                        error = null; loading = true; switching = false
                        // Retrying now uses the newly selected source, not the original launch intent.
                        launch.putExtra("video", next.video.toJson().toString()).putExtra("index", target)
                            .putExtra("position", position)
                        controller.prepare(); controller.play()
                    }
                })
        }
        detail?.let { data ->
            if (episodes) {
                CtEpisodeSheet(
                    title = "${current?.title ?: "选集"} · 选集", count = data.episodes.size,
                    selected = index,
                    onSelect = { i ->
                        player?.takeIf { it.isConnected }?.let { controller ->
                            if (controller.currentMediaItemIndex != i) controller.seekTo(i, 0)
                            controller.play()
                        }
                        episodes = false
                    },
                    onDismiss = { episodes = false }
                )
            }
        }
        if (chooseQuality) CtModalSheet(onDismissRequest = { chooseQuality = false }) {
            val channelLabel = when (biliInfo?.transport) {
                "direct" -> "本机直连"
                                else -> if (state.biliLocalConnected) "本机直连" else "未绑定本机 B 站"
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(CtDimens.Page),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("选择清晰度", style = CtTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    val detailLine = listOfNotNull(
                        "通道：$channelLabel",
                        biliInfo?.label?.takeIf(String::isNotBlank)?.let { "当前：$it" }
                    ).joinToString(" · ")
                    Text(detailLine, style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                }
                CtRadioOptionRow(
                    title = "自动 · 最高可播",
                    subtitle = if (selectedQuality == "auto" && !biliInfo?.label.isNullOrBlank()) "当前自动匹配：${biliInfo?.label}" else "按设备解码能力自动选择最高档",
                    selected = selectedQuality == "auto",
                    onClick = { selectedQuality = "auto"; tv.selectBiliQuality("auto"); chooseQuality = false }
                )
                biliInfo?.levels.orEmpty().forEach { level ->
                    val key = level.quality.toString()
                    CtRadioOptionRow(
                        title = level.label,
                        subtitle = if (biliInfo?.actual == level.quality && selectedQuality != "auto") "当前生效" else null,
                        selected = selectedQuality == key,
                        onClick = { selectedQuality = key; tv.selectBiliQuality(key); chooseQuality = false }
                    )
                }
                if (biliInfo?.levels.isNullOrEmpty()) {
                    CtMessage(biliInfo?.error ?: "读取播放信息后会显示可用清晰度。")
                }
                FilledTonalButton(
                    onClick = {
                        chooseQuality = false
                        directBeforeSheet = state.biliLocalConnected
                        showBiliAccount = true
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                ) {
                    Text(if (state.biliLocalConnected) "管理本机 B 站直连" else "绑定本机 B 站直连")
                }
            }
        }
        if (showBiliAccount) CtBiliAccountSheet(
            tv = tv,
            onDismiss = {
                showBiliAccount = false
                val directAfter = tv.state.value.biliLocalConnected
                if (directAfter != directBeforeSheet) reloadBiliStream()
            },
            onConnected = {
                showBiliAccount = false
                reloadBiliStream()
            }
        )
        if (danmakuSheet) CtDanmakuSheet(
            title = current?.title ?: "NLtv",
            current = danmakuMatch,
            enabled = danmakuOn,
            client = danmakuClient,
            prefs = danmakuPrefs,
            initialTab = danmakuSheetTab,
            loadedCount = danmakuComments.size,
            loadingComments = danmakuLoading,
            commentsError = danmakuError,
            onRetryComments = { danmakuRetry++ },
            onEnabled = { danmakuOn = it; tv.setSetting("danmakuOn", it) },
            onSave = { match ->
                current?.let { danmakuStore.put(it.key, index, match) }
                danmakuMatch = match
                danmakuOn = true
                tv.setSetting("danmakuOn", true)
                danmakuSheet = false
            },
            onDismiss = { danmakuSheet = false }
        )
        if (adSheet) CtAdMarkSheet(
            marks = adMarks,
            positionMs = positionMs,
            skipAds = skipAds,
            onSkipAds = { tv.setSetting("skipAds", it) },
            onAdd = { start, end ->
                current?.let { tv.addAdMark(it, index, start, end, detail?.episodes?.size ?: 0) }
            },
            onDelete = { key -> tv.removeAdMark(key) },
            onDismiss = { adSheet = false }
        )
    }
}

private fun ctMediaItem(video: CtVideo, episode: CtEpisode, index: Int, owner: Long, quality: String = "auto", forceProxy: Boolean = false): MediaItem {
    val extras = Bundle().apply {
        putString("video", video.toJson().toString()); putInt("index", index); putLong("owner", owner)
        putString("raw", episode.url); putLong("biliEpId", episode.biliEpId)
    }
    val uri = if (episode.biliEpId > 0) android.net.Uri.Builder().scheme("openct-bili").authority("episode")
        .path("/${episode.biliEpId}").appendQueryParameter("owner", owner.toString())
        .appendQueryParameter("quality", quality).build().toString()
    else if (!forceProxy && (video.source.startsWith("vod_") || video.source == "__live__") &&
        episode.url.toHttpUrlOrNull()?.isHttps == true) episode.url
    else OpenCtApi.proxy(episode.url)
    return MediaItem.Builder().setMediaId("${video.key}/$index").setUri(uri)
        .apply {
            if (episode.biliEpId > 0) setMimeType(MimeTypes.APPLICATION_MPD)
            else if (episode.url.contains(".m3u8", true)) setMimeType(MimeTypes.APPLICATION_M3U8)
            else if (episode.url.contains(".mpd", true)) setMimeType(MimeTypes.APPLICATION_MPD)
        }
        .setMediaMetadata(MediaMetadata.Builder().apply {
            // Android media notifications and lock-screen surfaces must not reveal private titles/art.
            if (owner == NLTV_PRIVATE_OWNER) setTitle("NLtv").setArtist("本机播放")
            else setTitle(if (video.source == "__live__") video.title else "${video.title} · ${episode.title}")
                .setArtist(ctSourceLabel(video.sourceName)).setArtworkUri(OpenCtApi.image(video.cover).takeIf(String::isNotBlank)?.let(android.net.Uri::parse))
            setExtras(extras)
        }.build()).build()
}
