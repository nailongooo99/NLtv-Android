package com.rcst20.currentmusic.engine

import android.content.Context
import android.os.SystemClock
import java.io.IOException
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class CtBiliDirectException(val code: String, message: String) : IOException(message)

internal data class CtBiliDirectTrack(
    val urls: List<String>,
    val expiresAtMs: Long,
    val epId: Long
)

internal sealed class CtBiliResolved {
    data class DirectManifest(val xmlBytes: ByteArray) : CtBiliResolved()
}

internal data class CtBiliDirectOutput(
    val xmlBytes: ByteArray,
    val levels: List<CtBiliQuality>,
    val actualQuality: Int,
    val qualityLabel: String
)

/** Direct first-party Bilibili PGC playurl resolver and in-memory static DASH MPD builder. */
internal class OpenCtBiliDirectResolver {
    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val random = SecureRandom()

    suspend fun resolve(
        context: Context,
        account: CtBiliLocalAccount,
        epId: Long,
        requested: String,
        failedQualities: Set<Int>,
        registerTrack: (String, CtBiliDirectTrack) -> Unit
    ): CtBiliDirectOutput {
        val raw = fetchPlayUrl(account, epId)
        if (raw.optInt("is_preview", 0) == 1 || raw.optBoolean("is_preview", false) || raw.optBoolean("isPreview", false)) {
            throw CtBiliDirectException("bilibili_preview_only", "此番剧当前仅提供试看（可能需要大会员），无法播放完整内容")
        }
        if (raw.optInt("is_drm", 0) == 1 || raw.optBoolean("is_drm", false) || raw.optBoolean("isDrm", false) || raw.optInt("drm_tech_type", 0) != 0) {
            throw CtBiliDirectException("bilibili_drm_unsupported", "此番剧需要 DRM 播放，请在哔哩哔哩官方页面打开")
        }
        val dash = raw.optJSONObject("dash")
            ?: throw CtBiliDirectException("bilibili_format_unavailable", "此番剧未返回可用的完整 DASH 播放信息")

        val caps = ctBiliCapabilities(context)
        val allowedCodecs = caps.optJSONArray("codecs")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.toSet()
        }.orEmpty().ifEmpty { setOf("avc") }
        val maxWidth = caps.optInt("maxWidth", 8192).coerceIn(1, 16384)
        val maxHeight = caps.optInt("maxHeight", 8192).coerceIn(1, 16384)
        val supportsHdr = caps.optBoolean("supportsHdr", false)
        val supportsDolbyVision = caps.optBoolean("supportsDolbyVision", false)

        val candidates = selectVideos(dash.optJSONArray("video"), allowedCodecs, maxWidth, maxHeight, supportsHdr, supportsDolbyVision)
        val sound = selectAudio(dash.optJSONArray("audio"))
        if (candidates.isEmpty() || sound == null) {
            throw CtBiliDirectException("bilibili_codec_unavailable", "当前设备没有可用的番剧音视频编码，请在官方页面打开")
        }

        val descriptions = qualityDescriptions(raw)
        val levelsMap = linkedMapOf<Int, CtBiliQuality>()
        for (track in candidates) {
            if (track.quality !in levelsMap) {
                val label = descriptions[track.quality]?.takeIf(String::isNotBlank) ?: "${track.height}P"
                levelsMap[track.quality] = CtBiliQuality(track.quality, label)
            }
        }
        val levels = levelsMap.values.toList()
        val chosenQuality = if (requested == "auto") {
            levels.firstOrNull { it.quality !in failedQualities }?.quality
        } else {
            requested.toIntOrNull()?.takeIf { q -> levels.any { it.quality == q } }
        } ?: throw CtBiliDirectException("bilibili_quality_unavailable", "当前剧集没有可用的所选清晰度，请重新选择或在官方页面打开")

        val selectedVideo = candidates.first { it.quality == chosenQuality }
        val durationSec = dash.optDouble("duration", 0.0).takeIf { it.isFinite() && it > 0.0 }
            ?: (raw.optDouble("timelength", 0.0) / 1000.0)
        if (!durationSec.isFinite() || durationSec <= 0.0 || durationSec > 86400.0) {
            throw CtBiliDirectException("bilibili_upstream_error", "番剧时长信息无效")
        }

        val ttlSec = computeTtlSeconds(listOf(sound.urls.first(), selectedVideo.urls.first()))
        val expiresAtMs = SystemClock.elapsedRealtime() + ttlSec * 1000L
        val audioToken = newToken()
        val videoToken = newToken()
        registerTrack(audioToken, CtBiliDirectTrack(sound.urls, expiresAtMs, epId))
        registerTrack(videoToken, CtBiliDirectTrack(selectedVideo.urls, expiresAtMs, epId))

        val xml = buildMpd(durationSec, sound, audioToken, selectedVideo, videoToken)
        val label = levels.first { it.quality == chosenQuality }.label
        return CtBiliDirectOutput(xml.toByteArray(Charsets.UTF_8), levels, chosenQuality, label)
    }

    private suspend fun fetchPlayUrl(account: CtBiliLocalAccount, epId: Long): JSONObject = suspendCancellableCoroutine { next ->
        val url = "https://api.bilibili.com/pgc/player/web/playurl".toHttpUrl().newBuilder()
            .addQueryParameter("ep_id", epId.toString())
            .addQueryParameter("qn", "127")
            .addQueryParameter("fnval", "4048")
            .addQueryParameter("fourk", "1")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Referer", "https://www.bilibili.com/")
            .header("Origin", "https://www.bilibili.com")
            .header("User-Agent", CT_BILI_WEB_UA)
            .header("Cookie", account.cookieHeader())
            .get()
            .build()
        val call = http.newCall(req)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (next.isActive) next.resumeWithException(CtBiliDirectException("network_error", "本机直连 B 站失败，请检查网络或管理 B 站账号"))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!next.isActive) return
                    try {
                        val source = r.body?.source()
                        if (source != null && source.request(4_000_001)) {
                            throw CtBiliDirectException("bilibili_upstream_error", "B 站播放信息过大")
                        }
                        val raw = source?.readUtf8().orEmpty()
                        val body = runCatching { JSONObject(raw) }.getOrNull()
                            ?: throw CtBiliDirectException("bilibili_upstream_error", "B 站返回了无效播放数据")
                        val code = body.optInt("code", -1)
                        val msg = body.value("message").ifBlank { body.value("msg") }
                        when {
                            code == 0 -> {
                                val result = body.optJSONObject("result")?.let { it.optJSONObject("video_info") ?: it }
                                    ?: throw CtBiliDirectException("bilibili_format_unavailable", "B 站未返回有效的番剧播放信息")
                                next.resume(result)
                            }
                            code == -10403 -> {
                                if (msg.contains("地区")) {
                                    throw CtBiliDirectException("bilibili_region_restricted", "当前手机网络所在地区无法观看这部番剧，可在哔哩哔哩官方页面打开")
                                }
                                throw CtBiliDirectException("bilibili_membership_required", "当前本机 B 站账号暂无此番剧的观看权限（可能需要大会员或付费）")
                            }
                            code in setOf(-101, -111) -> {
                                throw CtBiliDirectException("bilibili_session_expired", "本机 B 站登录已失效，请重新登录本机 B 站账号")
                            }
                            code in setOf(-404, 62002, 62004) -> {
                                throw CtBiliDirectException("not_found", "未找到对应的 B 站番剧剧集")
                            }
                            else -> {
                                throw CtBiliDirectException("bilibili_upstream_error", msg.ifBlank { "B 站播放请求失败（$code）" })
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (next.isActive) next.resumeWithException(e)
                    }
                }
            }
        })
    }

    private data class DashTrack(
        val quality: Int,
        val codecs: String,
        val bandwidth: Long,
        val width: Int,
        val height: Int,
        val frameRate: Double,
        val urls: List<String>,
        val indexRange: String,
        val initRange: String
    )

    private fun selectVideos(
        array: JSONArray?,
        allowedCodecs: Set<String>,
        maxWidth: Int,
        maxHeight: Int,
        supportsHdr: Boolean,
        supportsDolbyVision: Boolean
    ): List<DashTrack> {
        val result = mutableListOf<DashTrack>()
        for (row in array?.objects().orEmpty()) {
            val codecStr = row.value("codecs")
            val family = codecFamily(codecStr)
            if (family !in allowedCodecs || !CODEC_PATTERN.matches(codecStr)) continue
            if (row.optInt("drm_type", 0) != 0 || row.optJSONObject("drm_info") != null) continue
            val qn = row.optInt("id", 0)
            if (qn < 1) continue
            if (qn == 126 && !supportsDolbyVision) continue
            if (qn == 125 && !supportsHdr) continue
            val width = row.optInt("width", 0)
            val height = row.optInt("height", 0)
            if (width !in 1..maxWidth || height !in 1..maxHeight) continue
            val urls = extractTrackUrls(row)
            val seg = extractSegmentBase(row)
            if (urls.isEmpty() || seg == null) continue
            result.add(
                DashTrack(
                    quality = qn,
                    codecs = codecStr,
                    bandwidth = row.optLong("bandwidth", 1).coerceAtLeast(1),
                    width = width,
                    height = height,
                    frameRate = parseFrameRate(row.value("frame_rate").ifBlank { row.value("frameRate") }),
                    urls = urls,
                    indexRange = seg.first,
                    initRange = seg.second
                )
            )
        }
        return result.sortedWith(
            compareByDescending<DashTrack> { it.width.toLong() * it.height.toLong() }
                .thenByDescending { it.frameRate }
                .thenByDescending { it.bandwidth }
        )
    }

    private fun selectAudio(array: JSONArray?): DashTrack? {
        var best: DashTrack? = null
        for (row in array?.objects().orEmpty()) {
            val codecStr = row.value("codecs")
            if (!codecStr.startsWith("mp4a.") || !CODEC_PATTERN.matches(codecStr)) continue
            if (row.optInt("drm_type", 0) != 0 || row.optJSONObject("drm_info") != null) continue
            val urls = extractTrackUrls(row)
            val seg = extractSegmentBase(row)
            if (urls.isEmpty() || seg == null) continue
            val track = DashTrack(
                quality = row.optInt("id", 30280),
                codecs = codecStr,
                bandwidth = row.optLong("bandwidth", 1).coerceAtLeast(1),
                width = 0,
                height = 0,
                frameRate = 0.0,
                urls = urls,
                indexRange = seg.first,
                initRange = seg.second
            )
            if (best == null || track.bandwidth > best.bandwidth) best = track
        }
        return best
    }

    private fun extractTrackUrls(row: JSONObject): List<String> {
        val raw = mutableListOf<String>()
        row.value("baseUrl").ifBlank { row.value("base_url") }.takeIf(String::isNotBlank)?.let(raw::add)
        val backups = row.optJSONArray("backupUrl") ?: row.optJSONArray("backup_url")
        if (backups != null) {
            for (i in 0 until backups.length()) {
                backups.optString(i).takeIf(String::isNotBlank)?.let(raw::add)
            }
        }
        return raw.distinct()
            .filter(::isAllowedBiliMediaUrl)
            .sortedBy { mediaHostPriority(it) }
            .take(4)
    }

    private fun mediaHostPriority(url: String): Int {
        val parsed = url.toHttpUrlOrNull() ?: return 9
        val host = parsed.host.lowercase(Locale.ROOT)
        return when {
            host.startsWith("upos-") && parsed.port == 443 -> 0
            !host.contains("mcdn") && parsed.port == 443 -> 1
            parsed.port == 443 -> 2
            else -> 3
        }
    }

    private fun extractSegmentBase(row: JSONObject): Pair<String, String>? {
        val source = row.optJSONObject("segment_base")
            ?: row.optJSONObject("SegmentBase")
            ?: row.optJSONObject("segmentBase")
            ?: return null
        val index = source.value("index_range").ifBlank { source.value("indexRange") }
        val init = source.value("initialization").ifBlank { source.value("Initialization") }
        return if (RANGE_PATTERN.matches(index) && RANGE_PATTERN.matches(init)) index to init else null
    }

    private fun qualityDescriptions(raw: JSONObject): Map<Int, String> {
        val map = mutableMapOf<Int, String>()
        for (row in raw.optJSONArray("support_formats")?.objects().orEmpty()) {
            val q = row.optInt("quality", 0)
            val label = row.value("new_description").ifBlank { row.value("display_desc") }.take(60)
            if (q > 0 && label.isNotBlank()) map[q] = label
        }
        val aq = raw.optJSONArray("accept_quality")
        val ad = raw.optJSONArray("accept_description")
        if (aq != null && ad != null) {
            val n = minOf(aq.length(), ad.length())
            for (i in 0 until n) {
                val q = aq.optInt(i, 0)
                val label = ad.optString(i).take(60)
                if (q > 0 && label.isNotBlank() && q !in map) map[q] = label
            }
        }
        return map
    }

    private fun codecFamily(codecs: String): String = when {
        codecs.startsWith("avc1.") -> "avc"
        codecs.startsWith("hev1.") || codecs.startsWith("hvc1.") ||
            codecs.startsWith("dvh1.") || codecs.startsWith("dvhe.") -> "hevc"
        codecs.startsWith("av01.") -> "av1"
        else -> ""
    }

    private fun parseFrameRate(value: String): Double = runCatching {
        val parts = value.trim().split('/')
        val v = if (parts.size == 2) parts[0].toDouble() / parts[1].toDouble() else parts[0].toDouble()
        if (v.isFinite() && v in 0.0..240.0) v else 0.0
    }.getOrDefault(0.0)

    private fun computeTtlSeconds(urls: List<String>): Long {
        val nowSec = System.currentTimeMillis() / 1000L
        var minRemain = 1800L
        for (u in urls) {
            val deadline = u.toHttpUrlOrNull()?.queryParameter("deadline")?.toLongOrNull()
            if (deadline != null && deadline > nowSec) {
                minRemain = minOf(minRemain, deadline - nowSec - 30L)
            }
        }
        return minRemain.coerceIn(120L, 3600L)
    }

    private fun newToken(): String {
        val bytes = ByteArray(18)
        random.nextBytes(bytes)
        return android.util.Base64.encodeToString(bytes, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
    }

    private fun buildMpd(
        durationSec: Double,
        audio: DashTrack,
        audioToken: String,
        video: DashTrack,
        videoToken: String
    ): String {
        val dur = String.format(Locale.US, "PT%.3fS", durationSec)
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            append("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\" ")
            append("profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\" ")
            append("mediaPresentationDuration=\"").append(dur).append("\" minBufferTime=\"PT1.5S\">")
            append("<Period id=\"0\" start=\"PT0S\">")
            append("<AdaptationSet mimeType=\"audio/mp4\" contentType=\"audio\" segmentAlignment=\"true\">")
            append("<Representation id=\"").append(audio.quality).append("\" codecs=\"").append(xmlAttr(audio.codecs))
            append("\" bandwidth=\"").append(audio.bandwidth).append("\">")
            append("<BaseURL>openct-bili-media://track/").append(audioToken).append("</BaseURL>")
            append("<SegmentBase indexRange=\"").append(audio.indexRange).append("\">")
            append("<Initialization range=\"").append(audio.initRange).append("\"/>")
            append("</SegmentBase></Representation></AdaptationSet>")
            append("<AdaptationSet mimeType=\"video/mp4\" contentType=\"video\" segmentAlignment=\"true\">")
            append("<Representation id=\"").append(video.quality).append("\" codecs=\"").append(xmlAttr(video.codecs))
            append("\" bandwidth=\"").append(video.bandwidth)
            append("\" width=\"").append(video.width).append("\" height=\"").append(video.height).append("\">")
            append("<BaseURL>openct-bili-media://track/").append(videoToken).append("</BaseURL>")
            append("<SegmentBase indexRange=\"").append(video.indexRange).append("\">")
            append("<Initialization range=\"").append(video.initRange).append("\"/>")
            append("</SegmentBase></Representation></AdaptationSet>")
            append("</Period></MPD>")
        }
    }

    private fun xmlAttr(value: String): String =
        value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    companion object {
        private val CODEC_PATTERN = Regex("[A-Za-z0-9._-]{1,40}")
        private val RANGE_PATTERN = Regex("[0-9]{1,12}-[0-9]{1,12}")
        val shared by lazy { OpenCtBiliDirectResolver() }

        internal fun isAllowedBiliMediaUrl(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            if (!parsed.isHttps || parsed.username.isNotBlank() || parsed.password.isNotBlank() || parsed.fragment != null) {
                return false
            }
            val host = parsed.host.lowercase(Locale.ROOT)
            return host.endsWith(".bilivideo.com") ||
                host.endsWith(".bilivideo.cn") ||
                host.endsWith(".bilivideo.net") ||
                host == "upos-hz-mirrorakam.akamaized.net"
        }
    }
}
