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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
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
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.material3.PlayerDefaults
import androidx.media3.ui.compose.material3.buttons.PlaybackSpeedToggleButton
import androidx.media3.ui.compose.state.rememberPlaybackSpeedState
import kotlinx.coroutines.delay

/** OpenCT video surface driven by the official Media3 Material3 Compose player. */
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
    biliAccountLabel: String? = null, onBiliAccount: (() -> Unit)? = null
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
                        Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (episodeLabel.isNotBlank()) Text(episodeLabel, color = Color.White.copy(alpha = .72f),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
    MaterialTheme(colorScheme = Dark) {
        BoxWithConstraints(modifier.background(Color.Black)) {
            val stageHeight = maxHeight
            androidx.media3.ui.compose.material3.Player(
                player = player,
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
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
                },
                showControls = controls && !pip && error == null,
                topControls = topBar,
                bottomControls = { playerArg, visible ->
                    PlayerDefaults.BottomControls(
                        player = playerArg,
                        visible = visible,
                        modifier = if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)) else Modifier,
                        above = { _ ->
                            if (fullscreen && stageHeight >= 240.dp && mediaInfo.isNotBlank())
                                Text(mediaInfo, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        },
                        below = { _ ->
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
                                PlaybackSpeedToggleButton(
                                    playerArg,
                                    speedSelection = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f)
                                )
                                CtStageActionPill("小窗", onClick = onPip)
                                IconButton(onClick = onFullscreen, modifier = Modifier.engineFocusRing(CircleShape)) {
                                    Icon(
                                        painterResource(if (fullscreen) R.drawable.ic_minimize else R.drawable.ic_maximize),
                                        if (fullscreen) "退出全屏" else "全屏", tint = Color.White
                                    )
                                }
                            }
                        })
                },
                errorOverlay = { _ ->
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
                }
            )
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
                Text(message, color = Color.White, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                        .background(Color.Black.copy(alpha = .55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp))
            }
            AnimatedVisibility(
                visible = boosting && !pip,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 64.dp else 14.dp)
            ) {
                Surface(color = Color.Black.copy(alpha = .68f), contentColor = Color.White,
                    shape = RoundedCornerShape(50)) {
                    Text("2× 快进中", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            if (loading && error == null) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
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
        shape = RoundedCornerShape(50),
        color = if (active) Color.White.copy(alpha = .26f) else Color.White.copy(alpha = .13f),
        contentColor = Color.White
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}
