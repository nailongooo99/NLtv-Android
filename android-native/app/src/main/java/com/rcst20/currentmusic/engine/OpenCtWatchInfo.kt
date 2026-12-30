@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks

/** Read labels from the selected tracks; no quality is inferred from a title or total bitrate. */
internal data class CtPlaybackFormat(val video: String = "", val audio: String = "") {
    val summary get() = listOf(video, audio).filter(String::isNotBlank).joinToString(" · ")
}

/** Read only the selected audio track of the video player; never infer audio metadata from unselected tracks. */
internal fun Tracks.selectedAudio(): Format? {
    for (group in groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (index in 0 until group.length) {
            if (group.isTrackSelected(index)) return group.getTrackFormat(index)
        }
    }
    return null
}

internal fun ctPlaybackInfo(player: Player): CtPlaybackFormat {
    val size = player.videoSize
    val audio: Format? = player.currentTracks.selectedAudio()
    val codec = when (audio?.sampleMimeType) {
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_E_AC3_JOC -> "杜比全景声"
        MimeTypes.AUDIO_E_AC3 -> "E-AC-3"
        MimeTypes.AUDIO_AC3 -> "AC-3"
        MimeTypes.AUDIO_AC4 -> "杜比 AC-4"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        else -> audio?.codecs?.takeIf(String::isNotBlank).orEmpty()
    }
    val sample = audio?.sampleRate?.takeIf { it > 0 }?.let {
        if (it % 1000 == 0) "${it / 1000} kHz" else "${it / 1000.0} kHz"
    }
    val channels = audio?.channelCount?.takeIf { it > 0 }?.let { when (it) {
        1 -> "单声道"; 2 -> "双声道"; else -> "$it 声道"
    } }
    val pixels = if (size.width > 0 && size.height > 0) "${size.width} × ${size.height}" else ""
    return CtPlaybackFormat(pixels, listOfNotNull(codec.takeIf(String::isNotBlank), sample, channels).joinToString(" · "))
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CtWatchInfo(
    video: CtVideo?, detail: CtDetail?, index: Int, isLive: Boolean,
    info: CtPlaybackFormat, favorite: Boolean, connected: Boolean, onFavorite: () -> Unit,
    onSource: () -> Unit, onEpisodes: () -> Unit, onEpisode: (Int) -> Unit,
    danmakuEnabled: Boolean = false, adMarkCount: Int = 0,
    onDanmaku: () -> Unit = {}, onAdMarks: () -> Unit = {},
    qualityLabel: String? = null, onQuality: () -> Unit = {}, onOfficial: (() -> Unit)? = null,
    onCast: (() -> Unit)? = null
) {
    val count = detail?.episodes?.size ?: 0
    val film = detail?.video ?: video
    Box(Modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "title") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            film?.title ?: "OpenCT 播放",
                            style = CtTheme.typography.headlineSmall.copy(fontSize = 23.sp, lineHeight = 31.sp),
                            fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (isLive) "电视直播" else if (count > 0) "第 ${index + 1} 集 / 共 $count 集" else "正在读取影片资料",
                            style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant
                        )
                        film?.let { CtRatingBadge(it) }
                    }
                    if (!isLive && video != null) {
                        FilledTonalIconButton(
                            onClick = onFavorite,
                            modifier = Modifier.size(48.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (favorite) CtTheme.colorScheme.primaryContainer else CtTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (favorite) CtTheme.colorScheme.primary else CtTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Icon(painterResource(R.drawable.ic_heart), if (favorite) "取消追剧" else "收藏追剧")
                        }
                    }
                }
            }
            if (onCast != null && video != null) item(key = "cast") {
                FilledTonalButton(onClick = onCast) {
                    Icon(painterResource(R.drawable.ic_tv), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("投屏到电视")
                }
            }
            if (!isLive && video != null) item(key = "tools") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (qualityLabel != null) {
                        CtFilterPill(
                            label = "清晰度 · $qualityLabel",
                            selected = true,
                            expand = true,
                            leadingIcon = R.drawable.ic_quality,
                            onClick = onQuality
                        )
                    }
                    CtFilterPill(
                        label = if (danmakuEnabled) "弹幕已开" else "B 站弹幕",
                        selected = danmakuEnabled,
                        leadingIcon = R.drawable.ic_messages,
                        onClick = onDanmaku
                    )
                    CtFilterPill(
                        label = if (adMarkCount > 0) "广告标记 $adMarkCount" else "广告标记",
                        selected = adMarkCount > 0,
                        leadingIcon = R.drawable.ic_clock,
                        onClick = onAdMarks
                    )
                    onOfficial?.let { action ->
                        CtFilterPill(label = "B 站打开 ↗", onClick = action)
                    }
                }
            }
            if (info.summary.isNotBlank()) item(key = "format") {
                CtMediaBadges(info.video, info.audio, actual = true)
            }
            if (!isLive && video != null) item(key = "source") {
                CtSurfaceCard(onClick = onSource, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_tv), null, Modifier.size(22.dp), tint = CtTheme.colorScheme.primary)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("播放来源", style = CtTheme.typography.labelSmall, color = CtTheme.colorScheme.onSurfaceVariant)
                            Text(ctSourceLabel(video.sourceName), style = CtTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        }
                        Text("切换", style = CtTheme.typography.labelLarge, color = CtTheme.colorScheme.primary)
                        Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(17.dp), tint = CtTheme.colorScheme.primary)
                    }
                }
            }
            if (!isLive && count > 1) item(key = "episodes") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CtSectionHeader("选集") {
                        Text("$count 集", style = CtTheme.typography.bodySmall, color = CtTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = onEpisodes, enabled = connected) { Text("全部") }
                    }
                    val list = rememberLazyListState(initialFirstVisibleItemIndex = (index - 1).coerceIn(0, count - 1))
                    LaunchedEffect(index, count) { list.animateScrollToItem((index - 1).coerceIn(0, count - 1)) }
                    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items((0 until count).toList(), key = { it }) { item ->
                            CtEpisodeCell(item, count, item == index, { if (connected) onEpisode(item) }, Modifier.width(64.dp))
                        }
                    }
                }
            }
            detail?.description?.takeIf(String::isNotBlank)?.let { synopsis ->
                item(key = "synopsis") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CtSectionHeader("简介")
                        CtExpandableText(synopsis, collapsedLines = 4)
                    }
                }
            }
        }
    }
}
