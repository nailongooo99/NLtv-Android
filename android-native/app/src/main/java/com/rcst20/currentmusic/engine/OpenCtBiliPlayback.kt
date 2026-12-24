@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.content.Context
import android.content.Intent
import android.media.MediaCodecList
import android.net.Uri
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class CtBiliQuality(val quality: Int, val label: String)
internal data class CtBiliPlayInfo(
    val levels: List<CtBiliQuality> = emptyList(),
    val actual: Int = 0,
    val label: String = "",
    val error: String? = null,
    val transport: String = "",
    val errorCode: String = ""
)

@Suppress("DEPRECATION")
internal fun ctBiliCapabilities(context: Context): JSONObject {
    val types = mapOf("video/avc" to "avc", "video/hevc" to "hevc", "video/av01" to "av1")
    val codecs = mutableSetOf<String>()
    var maxWidth = 0; var maxHeight = 0
    var dolbyVisionDecoder = false
    runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }.forEach { info ->
            if (info.supportedTypes.any { it.equals("video/dolby-vision", true) }) dolbyVisionDecoder = true
            info.supportedTypes.forEach { type -> types[type]?.let { family ->
                runCatching {
                    val video = info.getCapabilitiesForType(type).videoCapabilities ?: return@runCatching
                    codecs.add(family)
                    maxWidth = maxOf(maxWidth, video.supportedWidths.upper)
                    maxHeight = maxOf(maxHeight, video.supportedHeights.upper)
                }
            } }
        }
    }
    if (codecs.isEmpty()) codecs.add("avc")
    val hdr = runCatching {
        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.hdrCapabilities?.supportedHdrTypes?.toList().orEmpty()
    }.getOrDefault(emptyList())
    return json("codecs" to JSONArray(codecs.toList()), "maxWidth" to maxWidth.coerceIn(1920, 16384),
        "maxHeight" to maxHeight.coerceIn(1080, 16384),
        "supportsHdr" to ("hevc" in codecs && hdr.any { it == Display.HdrCapabilities.HDR_TYPE_HDR10 || it == Display.HdrCapabilities.HDR_TYPE_HLG }),
        "supportsDolbyVision" to (dolbyVisionDecoder && "hevc" in codecs && Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdr))
}

internal fun ctOpenBili(context: Context, seasonId: Long? = null, epId: Long? = null) {
    val ref = epId?.takeIf { it > 0 }?.let { "ep$it" } ?: seasonId?.takeIf { it > 0 }?.let { "ss$it" } ?: return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.bilibili.com/bangumi/play/$ref"))) }
        .onFailure { android.widget.Toast.makeText(context, "没有可打开 B 站链接的应用", android.widget.Toast.LENGTH_SHORT).show() }
}

/**
 * Bridges openct-bili:// (episode resolution) and openct-bili-media:// (direct CDN tracks without cookies).
 * Account credentials stay in the local encrypted vault and are never sent to media CDNs.
 */
internal class CtBiliDataSource(
    private val upstream: DataSource,
    private val biliMediaUpstream: DataSource,
    private val tv: OpenCtViewModel
) : DataSource {
    @Volatile private var resolving: Job? = null
    private var active: DataSource? = null
    private val listeners = mutableListOf<TransferListener>()

    override fun addTransferListener(listener: TransferListener) {
        listeners.add(listener)
        upstream.addTransferListener(listener)
        biliMediaUpstream.addTransferListener(listener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        return when (uri.scheme) {
            "openct-bili" -> {
                val ep = uri.path?.removePrefix("/")?.toLongOrNull()
                val owner = uri.getQueryParameter("owner")?.toLongOrNull()
                val quality = uri.getQueryParameter("quality") ?: "auto"
                if (uri.host != "episode" || ep == null || ep <= 0 || owner == null) throw IOException("番剧播放引用无效")
                val resolved = try {
                    runBlocking(Dispatchers.IO) {
                        resolving = coroutineContext[Job]
                        withTimeout(35_000) { tv.resolveBili(ep, quality, owner) }
                    }
                } catch (e: Exception) {
                    throw IOException(e.message ?: "番剧播放未完成，请查看播放提示", e)
                } finally {
                    resolving = null
                }
                when (resolved) {
                    is CtBiliResolved.DirectManifest -> {
                        val mem = ByteArrayDataSource(resolved.xmlBytes)
                        listeners.forEach(mem::addTransferListener)
                        active = mem
                        mem.open(dataSpec)
                    }
                }
            }
            "openct-bili-media" -> {
                val token = uri.path?.removePrefix("/").orEmpty()
                val track = tv.directTrack(token)
                if (track == null || SystemClock.elapsedRealtime() >= track.expiresAtMs) {
                    throw HttpDataSource.InvalidResponseCodeException(410, "Expired", null, emptyMap(), dataSpec, ByteArray(0))
                }
                var lastError: IOException? = null
                for (candidate in track.urls) {
                    if (!OpenCtBiliDirectResolver.isAllowedBiliMediaUrl(candidate)) continue
                    try {
                        active = biliMediaUpstream
                        return biliMediaUpstream.open(dataSpec.withUri(Uri.parse(candidate)))
                    } catch (e: IOException) {
                        runCatching { biliMediaUpstream.close() }
                        active = null
                        lastError = e
                    }
                }
                throw lastError ?: IOException("B 站媒体流连接失败")
            }
            else -> {
                active = upstream
                upstream.open(dataSpec)
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        (active ?: upstream).read(buffer, offset, length)

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

    override fun close() {
        resolving?.cancel()
        val current = active
        active = null
        current?.close()
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val biliMediaUpstream: DataSource.Factory,
        private val tv: OpenCtViewModel
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            CtBiliDataSource(upstream.createDataSource(), biliMediaUpstream.createDataSource(), tv)
    }
}
