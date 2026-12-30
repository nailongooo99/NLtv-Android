@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.media3.common.util.ExperimentalApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)
package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.state.rememberPlaybackSpeedState
import kotlinx.coroutines.delay

/** OpenCT video surface driven by the Media3 content frame with Material 3 controls. */
@Composable
internal fun OpenCtVideoStage(
    player: MediaController?, pip: Boolean, fullscreen: Boolean, isLive: Boolean,
    loading: Boolean, error: String?, mediaInfo: String, episodeLabel: String, canChooseEpisode: Boolean,
    title: String, onBack: () -> Unit,
    modifier: Modifier = Modifier, onFullscreen: () -> Unit, onPip: () -> Unit,
    onEpisodes: () -> Unit, onSwitchSource: () -> Unit, onRetry: () -> Unit,
    danmaku: List<CtDanmakuItem> = emptyList(), danmakuEnabled: Boolean = false,
    danmakuOffsetMs: Long = 0, danmakuError: String? = null,
    danmakuConfig: CtDanmakuConfig = CtDanmakuConfig(),
    onDanmaku: () -> Unit = {}, onDanmakuSettings: () -> Unit = {}, onAdMarks: () -> Unit = {},
    qualityLabel: String? = null, onQuality: () -> Unit = {}, onOfficial: (() -> Unit)? = null,
    biliAccountLabel: String? = null, onBiliAccount: (() -> Unit)? = null, onCast: (() -> Unit)? = null
) {
    var controls by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    var playing by remember(player) { mutableStateOf(player?.isPlaying == true) }
    var boosting by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val speedState = rememberPlaybackSpeedState(player)
    val pressed by interaction.collectIsPressedAsState()
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { playing = player.isPlaying }
        }
        player?.addListener(listener)
        onDispose {
            player?.removeListener(listener)
            if (boosting) speedState.restoreOverriddenSpeed()
        }
    }
    LaunchedEffect(pressed) {
        if (!pressed && boosting) {
            speedState.restoreOverriddenSpeed()
            boosting = false
        }
    }
    LaunchedEffect(controls, activity, playing, pip, error, boosting) {
        if (controls && playing && !pip && error == null && !boosting) {
            delay(3_500)
            controls = false
        }
    }
    val reduced = LocalReducedMotion.current
    val topBar: (@Composable BoxScope.(Player?, Boolean) -> Unit)? = if (pip) null else {
        { _, visible ->
            AnimatedVisibility(
                visible = visible && controls && !pip && error == null,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced)
            ) {
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                    Color.Black.copy(alpha = .62f), Color.Transparent)))
                    .then(if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)) else Modifier)
                    .padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.engineFocusRing(CircleShape)) {
                        Icon(painterResource(R.drawable.ic_back), "返回", tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Color.White, style = CtTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (episodeLabel.isNotBlank()) Text(episodeLabel, color = Color.White.copy(alpha = .72f),
                            style = CtTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
    CtTheme(colorScheme = Dark) {
        BoxWithConstraints(modifier.background(Color.Black)) {
            val stageHeight = maxHeight
            ContentFrame(player = player, surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                modifier = Modifier.fillMaxSize().combinedClickable(
                    interactionSource = interaction, indication = null,
                    onClick = { controls = !controls },
                    onLongClick = {
                        val p = player
                        if (!pip && !isLive && error == null && p != null &&
                            p.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) {
                            speedState.temporarilyOverrideSpeedWith(2f)
                            boosting = true
                        }
                    }
                ).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press) activity++
                        }
                    }
                }
            )
            topBar?.invoke(this, player, controls && !pip && error == null)
            AnimatedVisibility(
                visible = controls && !pip && error == null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = EngineMotion.overlayEnter(reduced), exit = EngineMotion.overlayExit(reduced)
            ) {
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = .75f))))
                    .then(if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)) else Modifier)) {
                    if (fullscreen && stageHeight >= 240.dp && mediaInfo.isNotBlank())
                        Text(mediaInfo, color = Color.White.copy(alpha = .8f), style = CtTheme.typography.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    CtPlaybackTransport(player, isLive, onInteraction = { activity++ })
                            Row(
                                Modifier.fillMaxWidth().background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .62f)))
                                ).padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (fullscreen) {
                                    Row(
                                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        onCast?.let { CtStageActionPill("投屏", onClick = it) }
                                        if (canChooseEpisode && !isLive) CtStageActionPill("选集", onClick = onEpisodes)
                                        if (!isLive) {
                                            if (qualityLabel != null) CtStageActionPill(qualityLabel, active = true, onClick = onQuality)
                                            CtStageActionPill("换源", onClick = onSwitchSource)
                                            CtStageActionPill(if (danmakuEnabled) "弹幕开" else "弹幕", active = danmakuEnabled, onClick = onDanmaku)
                                            CtStageActionPill("弹幕设置", onClick = onDanmakuSettings)
                                            CtStageActionPill("广告", onClick = onAdMarks)
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                                CtPlaybackSpeedButton(player)
                                CtStageActionPill("小窗", onClick = onPip)
                                IconButton(onClick = onFullscreen, modifier = Modifier.engineFocusRing(CircleShape)) {
                                    Icon(
                                        painterResource(if (fullscreen) R.drawable.ic_minimize else R.drawable.ic_maximize),
                                        if (fullscreen) "退出全屏" else "全屏", tint = Color.White
                                    )
                                }
                            }

                }
            }
                    if (error != null) OpenCtVideoOverlay(Modifier.align(Alignment.Center).padding(16.dp)) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error, color = Color.White)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                                TextButton(onClick = onRetry) { Text("重试") }
                                if (!isLive) TextButton(onClick = onSwitchSource) { Text("换源") }
                                if (biliAccountLabel != null && onBiliAccount != null) {
                                    TextButton(onClick = onBiliAccount) { Text(biliAccountLabel) }
                                }
                                onOfficial?.let { action -> TextButton(onClick = action) { Text("官方打开") } }
                            }
                        }
                    }
            if (!pip) CtDanmakuOverlay(
                comments = danmaku,
                player = player,
                enabled = danmakuEnabled,
                offsetMs = danmakuOffsetMs,
                config = danmakuConfig,
                fullscreen = fullscreen,
                modifier = Modifier.fillMaxSize().padding(
                    top = if (fullscreen) 24.dp else 6.dp,
                    bottom = if (fullscreen) 32.dp else 8.dp
                )
            )
            danmakuError?.let { message ->
                Text(message, color = Color.White, style = CtTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                        .background(Color.Black.copy(alpha = .55f), androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp))
            }
            AnimatedVisibility(
                visible = boosting && !pip,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 64.dp else 14.dp)
            ) {
                Surface(color = Color.Black.copy(alpha = .68f), contentColor = Color.White,
                    shape = androidx.compose.foundation.shape.CircleShape) {
                    Text("2× 快进中", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = CtTheme.typography.labelLarge)
                }
            }
            if (loading && error == null) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White, size = 26.dp)
                }
            }
        }
    }
}

@Composable
private fun CtStageActionPill(label: String, active: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier.engineFocusRing(CircleShape),
        shape = androidx.compose.foundation.shape.CircleShape,
        color = if (active) Color.White.copy(alpha = .26f) else Color.White.copy(alpha = .13f),
        contentColor = Color.White
    ) {
        Text(
            label,
            style = CtTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}


/** Media3 supplies player state and commands; Material 3 supplies seek and action visuals. */
@Composable
private fun CtPlaybackTransport(player: Player?, isLive: Boolean, onInteraction: () -> Unit) {
    var revision by remember(player) { mutableIntStateOf(0) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var buffered by remember(player) { mutableLongStateOf(0L) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { revision++ }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player?.currentPosition?.coerceAtLeast(0) ?: 0L
            duration = player?.duration?.coerceAtLeast(0) ?: 0L
            buffered = player?.bufferedPosition?.coerceAtLeast(0) ?: 0L
            delay(250)
        }
    }
    val ready = revision.let { player?.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) == true }
    val playing = player?.playWhenReady == true && player.playbackState != Player.STATE_ENDED
    val canSeek = !isLive && duration > 0 && player?.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) == true
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.FilledIconButton(onClick = {
            onInteraction()
            player?.let { if (playing) it.pause() else {
                if (it.playbackState == Player.STATE_ENDED && it.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) it.seekTo(0L)
                it.play()
            } }
        }, enabled = ready, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                if (playing) "暂停" else "播放", Modifier.size(26.dp))
        }
        if (canSeek) {
            val total = duration
            val percent = (position.toDouble() / total).toFloat().coerceIn(0f, 1f)
            var pending by remember(player) { mutableStateOf<Float?>(null) }
            Column(Modifier.weight(1f)) {
                Slider(value = pending ?: percent, onValueChange = { pending = it; onInteraction() },
                    onValueChangeFinished = {
                        pending?.let { player?.seekTo((it * total).toLong().coerceIn(0L, total)) }
                        pending = null
                    })
                if (buffered > position) LinearProgressIndicator(
                    progress = { (buffered.toDouble() / total).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(ctTime(((pending ?: percent) * total / 1000).toLong()), style = CtTheme.typography.labelSmall)
                    Text(ctTime(total / 1000), style = CtTheme.typography.labelSmall)
                }
            }
        } else {
            Text(if (isLive) "直播" else ctTime(position / 1000), style = CtTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun CtPlaybackSpeedButton(player: Player?) {
    var speed by remember(player) { mutableFloatStateOf(player?.playbackParameters?.speed ?: 1f) }
    var show by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { speed = player.playbackParameters.speed }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    val enabled = player?.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH) == true
    TextButton(onClick = { show = true }, enabled = enabled) { Text("${speed}×") }
    if (show) androidx.compose.material3.AlertDialog(
        onDismissRequest = { show = false },
        title = { Text("播放速度") },
        text = {
            FlowRow(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp), maxItemsInEachRow = 4) {
                listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f).forEach { value ->
                    FilterChip(selected = speed == value, onClick = {
                        if (player?.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH) == true) player.setPlaybackSpeed(value)
                        show = false
                    }, label = { Text("${value}×", maxLines = 1) })
                }
            }
        },
        confirmButton = { TextButton(onClick = { show = false }) { Text("取消") } }
    )
}
