package com.rcst20.currentmusic.engine

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

internal data class CtBiliVideo(
    val id: String, val title: String, val uploader: String, val durationMs: Long,
    val artwork: String = "", val url: String = "", val kind: String = "video",
    val seasonId: Int = 0, val typeName: String = "", val epSize: Int = 0
)

internal data class CtBiliPart(val id: String, val title: String, val page: Int, val durationMs: Long)

internal data class CtDanmakuItem(
    val timeMs: Long, val mode: Int, val fontSize: Int, val color: String, val text: String
)

internal data class CtDanmakuConfig(
    val opacity: Float = 0.88f,
    val fontScale: Float = 1.0f,
    val speed: Float = 1.0f,
    val displayArea: Float = 0.80f,
    val maxOnScreen: Int = 60,
    val allowScroll: Boolean = true,
    val allowTop: Boolean = true,
    val allowBottom: Boolean = true,
    val allowColor: Boolean = true,
    val stroke: Boolean = true
)

internal class OpenCtDanmakuPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("openct_danmaku_prefs", Context.MODE_PRIVATE)
    var config by mutableStateOf(load())
        private set

    private fun load(): CtDanmakuConfig = CtDanmakuConfig(
        opacity = prefs.getFloat("opacity", 0.88f).coerceIn(0.25f, 1.0f),
        fontScale = prefs.getFloat("fontScale", 1.0f).coerceIn(0.65f, 1.50f),
        speed = prefs.getFloat("speed", 1.0f).coerceIn(0.60f, 1.80f),
        displayArea = prefs.getFloat("displayArea", 0.80f).coerceIn(0.25f, 1.0f),
        maxOnScreen = prefs.getInt("maxOnScreen", 60).coerceIn(15, 120),
        allowScroll = prefs.getBoolean("allowScroll", true),
        allowTop = prefs.getBoolean("allowTop", true),
        allowBottom = prefs.getBoolean("allowBottom", true),
        allowColor = prefs.getBoolean("allowColor", true),
        stroke = prefs.getBoolean("stroke", true)
    )

    fun update(transform: (CtDanmakuConfig) -> CtDanmakuConfig) {
        val next = transform(config).let {
            it.copy(
                opacity = it.opacity.coerceIn(0.25f, 1.0f),
                fontScale = it.fontScale.coerceIn(0.65f, 1.50f),
                speed = it.speed.coerceIn(0.60f, 1.80f),
                displayArea = it.displayArea.coerceIn(0.25f, 1.0f),
                maxOnScreen = it.maxOnScreen.coerceIn(15, 120)
            )
        }
        config = next
        prefs.edit()
            .putFloat("opacity", next.opacity)
            .putFloat("fontScale", next.fontScale)
            .putFloat("speed", next.speed)
            .putFloat("displayArea", next.displayArea)
            .putInt("maxOnScreen", next.maxOnScreen)
            .putBoolean("allowScroll", next.allowScroll)
            .putBoolean("allowTop", next.allowTop)
            .putBoolean("allowBottom", next.allowBottom)
            .putBoolean("allowColor", next.allowColor)
            .putBoolean("stroke", next.stroke)
            .apply()
    }

    fun reset() {
        update { CtDanmakuConfig() }
    }
}

internal data class CtDanmakuMatch(
    val id: String, val title: String, val part: String, val page: Int, val offsetMs: Long = 0
) {
    fun toJson(): JSONObject = json("id" to id, "title" to title, "part" to part, "page" to page, "offsetMs" to offsetMs)
    companion object {
        private val PART = Regex("(?:BV[0-9A-Za-z]{10}:[1-9][0-9]{0,17}|ep:[1-9][0-9]{0,17})")
        fun parse(raw: String): CtDanmakuMatch? = runCatching {
            val o = JSONObject(raw)
            val id = o.value("id")
            if (!PART.matches(id)) null
            else CtDanmakuMatch(id, o.value("title"), o.value("part"), o.optInt("page", 1),
                o.optLong("offsetMs").coerceIn(-60_000L, 60_000L))
        }.getOrNull()
    }
}

/** Per-account local match between an OpenCT episode and a Bilibili BV/part. Not uploaded. */
internal class OpenCtDanmakuStore(context: Context, owner: Long) {
    private val prefs = context.getSharedPreferences("openct_danmaku_$owner", Context.MODE_PRIVATE)
    private fun key(videoKey: String, index: Int) = "$videoKey#$index"
    fun get(videoKey: String, index: Int): CtDanmakuMatch? =
        prefs.getString(key(videoKey, index), null)?.let(CtDanmakuMatch::parse)
    fun put(videoKey: String, index: Int, match: CtDanmakuMatch) =
        prefs.edit().putString(key(videoKey, index), match.toJson().toString()).apply()
    fun remove(videoKey: String, index: Int) = prefs.edit().remove(key(videoKey, index)).apply()
}

internal class OpenCtDanmakuClient {
    private val bili = OpenCtBiliApi.shared
    private val cache = object : LinkedHashMap<String, List<CtDanmakuItem>>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CtDanmakuItem>>?) = size > 12
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun search(title: String): List<CtBiliVideo> = coroutineScope {
        val videos = async { attempt { searchVideos(title) } }
        val bangumi = async { attempt { searchBangumi(title) } }
        val v = videos.await()
        val b = bangumi.await()
        if (v == null && b == null) throw IOException("B 站搜索失败，请稍后重试")
        b.orEmpty() + v.orEmpty()
    }

    private suspend fun searchVideos(title: String): List<CtBiliVideo> {
        val data = bili.post("catalog.search", json("query" to title.take(100), "kind" to "mv", "limit" to 10))
        return data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val id = row.value("id")
            if (!id.matches(Regex("BV[0-9A-Za-z]{10}:[1-9][0-9]{0,17}"))) null
            else CtBiliVideo(id, row.value("name").ifBlank { row.value("title") }, row.value("uploader"),
                row.optLong("durationMs"), row.value("artwork"), row.value("originalUrl"))
        }
    }

    private suspend fun searchBangumi(title: String): List<CtBiliVideo> = bili.searchBangumi(title)

    suspend fun parts(video: CtBiliVideo): List<CtBiliPart> =
        if (video.kind == "bangumi") episodes(video.seasonId) else parts(video.id)

    private suspend fun parts(id: String): List<CtBiliPart> {
        val data = bili.post("catalog.video", json("id" to id))
        return data.optJSONArray("parts")?.objects().orEmpty().mapNotNull { row ->
            val partId = row.value("id")
            if (!partId.matches(Regex("BV[0-9A-Za-z]{10}:[1-9][0-9]{0,17}"))) null
            else CtBiliPart(partId, row.value("partTitle").ifBlank { row.value("name") },
                row.optInt("page", 1), row.optLong("durationMs"))
        }
    }

    private suspend fun episodes(seasonId: Int): List<CtBiliPart> = bili.episodes(seasonId)

    suspend fun comments(id: String): List<CtDanmakuItem> {
        synchronized(cache) { cache[id] }?.let { return it }
        val data = bili.danmaku(id)
        if (data.optBoolean("closed")) return emptyList()
        val items = data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val time = row.optLong("timeMs").coerceAtLeast(0L)
            val mode = row.optInt("mode", 1)
            val text = row.value("text").replace('\n', ' ').replace('\r', ' ').trim().take(80)
            val rawColor = row.value("color").trim().removePrefix("#").lowercase()
            val color = if (rawColor.matches(Regex("[0-9a-f]{6}"))) rawColor else "ffffff"
            if (text.isBlank() || mode !in listOf(1, 4, 5, 6)) null
            else CtDanmakuItem(time, mode, row.optInt("fontSize", 25).coerceIn(12, 64), color, text)
        }.sortedBy { it.timeMs }
        if (items.isNotEmpty()) {
            synchronized(cache) { cache[id] = items }
        }
        return items
    }
}

private data class ScrollLaneState(
    var startMs: Long = Long.MIN_VALUE / 4,
    var widthPx: Float = 0f
)

/**
 * Collision-free, speed-synced 60fps Bilibili danmaku renderer supporting RTL/LTR scrolling,
 * fixed top/bottom comments, density capping, opacity, scale, and crisp stroke outlines.
 */
@Composable
internal fun CtDanmakuOverlay(
    comments: List<CtDanmakuItem>,
    player: Player?,
    enabled: Boolean,
    offsetMs: Long,
    config: CtDanmakuConfig = CtDanmakuConfig(),
    fullscreen: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (!enabled || player == null || comments.isEmpty()) return

    var anchorPositionMs by remember(player) { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var anchorElapsedMs by remember(player) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    var playbackSpeed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed.coerceIn(0.25f, 4f)) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                anchorPositionMs = p.currentPosition.coerceAtLeast(0L)
                anchorElapsedMs = SystemClock.elapsedRealtime()
                playing = p.isPlaying
                playbackSpeed = p.playbackParameters.speed.coerceIn(0.25f, 4f)
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    var frameClockMs by remember(player) { mutableLongStateOf(anchorPositionMs) }
    LaunchedEffect(player, enabled, anchorPositionMs, anchorElapsedMs, playing, playbackSpeed) {
        if (!playing) {
            frameClockMs = anchorPositionMs
            return@LaunchedEffect
        }
        while (isActive) {
            withFrameNanos {
                val elapsed = (SystemClock.elapsedRealtime() - anchorElapsedMs).coerceAtLeast(0L)
                frameClockMs = anchorPositionMs + (elapsed * playbackSpeed).toLong()
            }
        }
    }

    val density = LocalDensity.current
    val fillPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }
    val strokePaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }
    val parsedColors = remember { mutableMapOf<String, Int>() }

    Canvas(modifier.fillMaxSize().clipToBounds().clearAndSetSemantics {}) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val now = frameClockMs + offsetMs
        val scrollDurationMs = (9_000f / config.speed.coerceIn(0.5f, 2.0f)).toLong().coerceAtLeast(3_000L)
        val staticDurationMs = 4_000L
        val maxWindowMs = max(scrollDurationMs, staticDurationMs)
        // Extra lookback prevents edge-case lane swaps during single-frame boundary exits
        val lookbackStart = now - maxWindowMs - 2_500L

        val baseSp = if (fullscreen) 17.5f else 13.5f
        val basePx = with(density) { (baseSp * config.fontScale).sp.toPx() }
        val topPad = with(density) { 4.dp.toPx() }
        val bottomPad = with(density) { 4.dp.toPx() }
        val usableHeight = ((h - topPad - bottomPad) * config.displayArea).coerceAtLeast(basePx * 1.4f)
        val laneHeight = basePx * 1.28f
        val lanes = max(1, (usableHeight / laneHeight).toInt())

        val rtlLanes = Array(lanes) { ScrollLaneState() }
        val ltrLanes = Array(lanes) { ScrollLaneState() }
        val topLaneUntil = LongArray(lanes) { Long.MIN_VALUE / 4 }
        val bottomLaneUntil = LongArray(lanes) { Long.MIN_VALUE / 4 }

        val alphaInt = (config.opacity * 255f).roundToInt().coerceIn(32, 255)
        val gapPx = with(density) { 26.dp.toPx() }
        strokePaint.color = android.graphics.Color.argb(alphaInt, 0, 0, 0)
        strokePaint.strokeWidth = with(density) { 2.6.dp.toPx() }
        fillPaint.clearShadowLayer()
        if (!config.stroke) {
            fillPaint.setShadowLayer(2.5f, 0f, 1f, android.graphics.Color.argb(alphaInt, 0, 0, 0))
        }

        // Binary search first comment >= lookbackStart
        var lo = 0
        var hi = comments.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (comments[mid].timeMs < lookbackStart) lo = mid + 1 else hi = mid
        }

        var drawn = 0
        for (i in lo until comments.size) {
            val comment = comments[i]
            if (comment.timeMs > now) break

            val mode = comment.mode
            if (mode in listOf(1, 6) && !config.allowScroll) continue
            if (mode == 5 && !config.allowTop) continue
            if (mode == 4 && !config.allowBottom) continue

            val delta = now - comment.timeMs
            val scaleFactor = (comment.fontSize / 25f).coerceIn(0.75f, 1.45f)
            val textPx = (basePx * scaleFactor).coerceAtMost(laneHeight * 0.92f)
            fillPaint.textSize = textPx
            strokePaint.textSize = textPx
            val textWidth = fillPaint.measureText(comment.text)

            val assignedLane: Int
            var drawX = 0f
            var drawY = 0f
            var visible = false

            when (mode) {
                5 -> {
                    val active = delta in 0L..staticDurationMs
                    assignedLane = topLaneUntil.indexOfFirst { comment.timeMs >= it + 120L }
                    if (assignedLane >= 0) {
                        topLaneUntil[assignedLane] = comment.timeMs + staticDurationMs
                        if (active) {
                            drawX = (w - textWidth) / 2f
                            drawY = topPad + assignedLane * laneHeight + textPx
                            visible = true
                        }
                    }
                }
                4 -> {
                    val active = delta in 0L..staticDurationMs
                    assignedLane = bottomLaneUntil.indexOfFirst { comment.timeMs >= it + 120L }
                    if (assignedLane >= 0) {
                        bottomLaneUntil[assignedLane] = comment.timeMs + staticDurationMs
                        if (active) {
                            drawX = (w - textWidth) / 2f
                            val baselineBottom = h - bottomPad - assignedLane * laneHeight
                            if (baselineBottom - textPx >= topPad) {
                                drawY = baselineBottom
                                visible = true
                            }
                        }
                    }
                }
                6 -> {
                    val active = delta in 0L..scrollDurationMs
                    assignedLane = findScrollLane(
                        states = ltrLanes,
                        startMs = comment.timeMs,
                        widthPx = textWidth,
                        stageWidth = w,
                        durationMs = scrollDurationMs,
                        gapPx = gapPx
                    )
                    if (assignedLane >= 0) {
                        ltrLanes[assignedLane].startMs = comment.timeMs
                        ltrLanes[assignedLane].widthPx = textWidth
                        if (active) {
                            drawX = -textWidth + (delta.toFloat() / scrollDurationMs.toFloat()) * (w + textWidth)
                            drawY = topPad + assignedLane * laneHeight + textPx
                            visible = true
                        }
                    }
                }
                else -> {
                    val active = delta in 0L..scrollDurationMs
                    assignedLane = findScrollLane(
                        states = rtlLanes,
                        startMs = comment.timeMs,
                        widthPx = textWidth,
                        stageWidth = w,
                        durationMs = scrollDurationMs,
                        gapPx = gapPx
                    )
                    if (assignedLane >= 0) {
                        rtlLanes[assignedLane].startMs = comment.timeMs
                        rtlLanes[assignedLane].widthPx = textWidth
                        if (active) {
                            drawX = w - (delta.toFloat() / scrollDurationMs.toFloat()) * (w + textWidth)
                            drawY = topPad + assignedLane * laneHeight + textPx
                            visible = true
                        }
                    }
                }
            }

            if (!visible || drawn >= config.maxOnScreen) continue

            val rgb = if (config.allowColor) {
                parsedColors.getOrPut(comment.color) {
                    runCatching { android.graphics.Color.parseColor("#${comment.color}") }
                        .getOrDefault(android.graphics.Color.WHITE)
                }
            } else {
                android.graphics.Color.WHITE
            }
            fillPaint.color = (rgb and 0x00FFFFFF) or (alphaInt shl 24)

            val nativeCanvas = drawContext.canvas.nativeCanvas
            if (config.stroke) {
                nativeCanvas.drawText(comment.text, drawX, drawY, strokePaint)
            }
            nativeCanvas.drawText(comment.text, drawX, drawY, fillPaint)
            drawn++
        }
    }
}

private fun findScrollLane(
    states: Array<ScrollLaneState>,
    startMs: Long,
    widthPx: Float,
    stageWidth: Float,
    durationMs: Long,
    gapPx: Float
): Int {
    val dur = durationMs.toFloat()
    val speedNew = (stageWidth + widthPx) / dur
    for (lane in states.indices) {
        val prev = states[lane]
        if (prev.startMs < 0 || startMs - prev.startMs >= durationMs) {
            return lane
        }
        val speedPrev = (stageWidth + prev.widthPx) / dur
        val elapsedPrev = (startMs - prev.startMs).toFloat()
        // Prev comment's traveled distance at the instant new comment enters edge
        val prevMovedAtEntry = elapsedPrev * speedPrev
        val entryClear = prevMovedAtEntry >= prev.widthPx + gapPx
        if (!entryClear) continue
        // Catch-up check when prev finishes crossing the screen
        val timeToExitPrev = (durationMs - elapsedPrev).coerceAtLeast(0f)
        val newMovedAtExit = timeToExitPrev * speedNew
        val noCatchUp = stageWidth - newMovedAtExit >= gapPx
        if (noCatchUp) return lane
    }
    return -1
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtDanmakuSettingsControls(prefs: OpenCtDanmakuPrefs) {
    val config = prefs.config
    val areaLabel = when {
        config.displayArea <= 0.30f -> "1/4 屏"
        config.displayArea <= 0.55f -> "1/2 屏"
        config.displayArea <= 0.85f -> "3/4 屏"
        else -> "全屏"
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CtSurfaceCard(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("不透明度", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("${(config.opacity * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = config.opacity,
                    onValueChange = { v -> prefs.update { it.copy(opacity = v) } },
                    valueRange = 0.25f..1.0f
                )

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("弹幕字号", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("${(config.fontScale * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = config.fontScale,
                    onValueChange = { v -> prefs.update { it.copy(fontScale = v) } },
                    valueRange = 0.65f..1.50f
                )

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("滚动速度", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("${"%.1f".format(config.speed)}×", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = config.speed,
                    onValueChange = { v -> prefs.update { it.copy(speed = v) } },
                    valueRange = 0.60f..1.80f
                )

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("显示区域", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text(areaLabel, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = config.displayArea,
                    onValueChange = { v -> prefs.update { it.copy(displayArea = v) } },
                    valueRange = 0.25f..1.0f
                )

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("同屏上限", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("${config.maxOnScreen} 条", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = config.maxOnScreen.toFloat(),
                    onValueChange = { v -> prefs.update { it.copy(maxOnScreen = v.roundToInt()) } },
                    valueRange = 15f..120f
                )
            }
        }

        CtSurfaceCard(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("弹幕类型与样式", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = config.allowScroll,
                        onClick = { prefs.update { it.copy(allowScroll = !it.allowScroll) } },
                        label = { Text("滚动弹幕") }
                    )
                    FilterChip(
                        selected = config.allowTop,
                        onClick = { prefs.update { it.copy(allowTop = !it.allowTop) } },
                        label = { Text("顶部弹幕") }
                    )
                    FilterChip(
                        selected = config.allowBottom,
                        onClick = { prefs.update { it.copy(allowBottom = !it.allowBottom) } },
                        label = { Text("底部弹幕") }
                    )
                    FilterChip(
                        selected = config.allowColor,
                        onClick = { prefs.update { it.copy(allowColor = !it.allowColor) } },
                        label = { Text("彩色弹幕") }
                    )
                    FilterChip(
                        selected = config.stroke,
                        onClick = { prefs.update { it.copy(stroke = !it.stroke) } },
                        label = { Text("描边轮廓") }
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = prefs::reset) {
                Text("恢复默认设置")
            }
        }
    }
}

@Composable
internal fun CtDanmakuSettingsSheet(
    prefs: OpenCtDanmakuPrefs,
    onDismiss: () -> Unit
) {
    CtModalSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("弹幕显示设置", style = MaterialTheme.typography.titleLarge)
                    Text("调整透明度、字号、速度、区域与屏蔽类型", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onDismiss) { Text("完成") }
            }
            CtDanmakuSettingsControls(prefs)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CtDanmakuSheet(
    title: String,
    current: CtDanmakuMatch?,
    enabled: Boolean,
    client: OpenCtDanmakuClient,
    prefs: OpenCtDanmakuPrefs = OpenCtDanmakuPrefs(androidx.compose.ui.platform.LocalContext.current),
    initialTab: Int = 0,
    loadedCount: Int = 0,
    loadingComments: Boolean = false,
    commentsError: String? = null,
    onRetryComments: () -> Unit = {},
    onEnabled: (Boolean) -> Unit,
    onSave: (CtDanmakuMatch) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var matching by remember { mutableStateOf(current == null) }
    var query by remember { mutableStateOf(title) }
    var results by remember { mutableStateOf(emptyList<CtBiliVideo>()) }
    var selected by remember { mutableStateOf<CtBiliVideo?>(null) }
    var parts by remember { mutableStateOf(emptyList<CtBiliPart>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var offset by remember(current?.id, current?.offsetMs) { mutableFloatStateOf((current?.offsetMs ?: 0L) / 1000f) }

    fun search() {
        loading = true; error = null; selected = null; parts = emptyList()
        scope.launch {
            try { results = client.search(query) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "搜索失败" }
            finally { loading = false }
        }
    }

    LaunchedEffect(Unit) { if (current == null && activeTab == 0) search() }

    CtModalSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 580.dp),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("B 站弹幕", style = MaterialTheme.typography.titleLarge)
                            Text("匹配视频或番剧弹幕，并在本机微调同步与显示效果。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = enabled, onCheckedChange = onEnabled)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtFilterPill("匹配来源", selected = activeTab == 0) {
                            activeTab = 0
                            if (current == null && results.isEmpty() && !loading) search()
                        }
                        CtFilterPill("弹幕设置", selected = activeTab == 1) { activeTab = 1 }
                    }
                }
            }

            if (activeTab == 1) {
                item {
                    CtDanmakuSettingsControls(prefs)
                }
            } else if (current != null && !matching) {
                item {
                    CtSurfaceCard(shape = RoundedCornerShape(16.dp), elevated = true) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(current.title.ifBlank { title }, style = MaterialTheme.typography.titleSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${current.part.ifBlank { "第 ${current.page} 集" }} · ${current.id}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            when {
                                !enabled -> Text("弹幕当前已关闭", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                loadingComments -> Text("正在获取弹幕数据…", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary)
                                commentsError != null -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(commentsError, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                                    TextButton(onClick = onRetryComments) { Text("重试") }
                                }
                                else -> Text("已载入 $loadedCount 条弹幕", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                item {
                    CtSurfaceCard(shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("时间偏移 · ${"%+.1f".format(offset)} 秒", style = MaterialTheme.typography.labelLarge)
                            Slider(offset, { offset = it }, valueRange = -60f..60f, modifier = Modifier.fillMaxWidth())
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { offset = (offset - 1f).coerceIn(-60f, 60f) }) { Text("−1s") }
                                OutlinedButton(onClick = { offset = (offset - 0.5f).coerceIn(-60f, 60f) }) { Text("−0.5s") }
                                TextButton(onClick = { offset = 0f }) { Text("重置") }
                                OutlinedButton(onClick = { offset = (offset + 0.5f).coerceIn(-60f, 60f) }) { Text("+0.5s") }
                                OutlinedButton(onClick = { offset = (offset + 1f).coerceIn(-60f, 60f) }) { Text("+1s") }
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { onSave(current.copy(offsetMs = (offset * 1000).roundToInt().toLong())) },
                            shape = RoundedCornerShape(12.dp)) { Text("保存偏移") }
                        OutlinedButton(onClick = { matching = true; results = emptyList() },
                            shape = RoundedCornerShape(12.dp)) { Text("重新匹配") }
                    }
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(query, { if (it.length <= 100) query = it }, label = { Text("搜索 B 站视频 / 番剧") },
                            singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                        Button(onClick = { search() }, enabled = !loading && query.isNotBlank(),
                            shape = RoundedCornerShape(12.dp)) { Text("搜索") }
                    }
                }
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                error?.let { message -> item { CtMessage(message, error = true) { search() } } }
                if (selected == null) {
                    items(results, key = { it.kind + ":" + it.id }) { row ->
                        CtSurfaceCard(onClick = {
                            selected = row; loading = true; error = null
                            scope.launch {
                                try { parts = client.parts(row) }
                                catch (e: CancellationException) { throw e }
                                catch (e: Exception) { error = e.message ?: "读取分 P 失败" }
                                finally { loading = false }
                            }
                        }, shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val info = if (row.kind == "bangumi") listOf(row.typeName.ifBlank { "番剧" },
                                    if (row.epSize > 0) "${row.epSize} 集" else "番剧").distinct()
                                else listOf(row.uploader, ctTime(row.durationMs / 1000))
                                Text(info.filter(String::isNotBlank).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { selected = null; parts = emptyList() }) {
                                Icon(painterResource(R.drawable.ic_back), "返回搜索结果")
                            }
                            Text(selected?.title.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                    items(parts, key = { it.id }) { part ->
                        CtSurfaceCard(onClick = {
                            val row = selected
                            if (row != null) onSave(CtDanmakuMatch(part.id, row.title, part.title, part.page, (offset * 1000).roundToInt().toLong()))
                        }, shape = RoundedCornerShape(14.dp)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("P${part.page} · ${part.title}", style = MaterialTheme.typography.titleSmall)
                                    Text(ctTime(part.durationMs / 1000), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
