package com.rcst20.currentmusic.engine

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal data class CtVideo(
    val source: String, val id: String, val title: String, val cover: String = "",
    val sourceName: String = "", val meta: String = "", val total: Int = 0,
    val videoQuality: String = "未知", val audioQuality: String = "未知",
    val rating: String = "", val ratingSource: String = "评分",
    val subjectId: String = "", val subjectSite: String = "", val year: String = "",
    val typeName: String = "", val ratingCount: Int = 0, val summary: String = ""
) {
    val isCatalog get() = source.isBlank()
    val key get() = if (isCatalog) "subject/$subjectSite/${subjectId.ifBlank { id }}" else "$source/$id"
    fun toJson(): JSONObject = json("sourceKey" to source, "vodId" to id, "title" to title,
        "cover" to cover, "sourceName" to sourceName, "meta" to meta, "total" to total,
        "videoQuality" to videoQuality, "audioQuality" to audioQuality, "rating" to rating, "ratingSource" to ratingSource,
        "subjectId" to subjectId, "subjectSite" to subjectSite, "year" to year, "typeName" to typeName,
        "ratingCount" to ratingCount, "summary" to summary)
    companion object {
        fun parse(o: JSONObject): CtVideo {
            val rating = ctRating(o)
            val subject = o.value("subjectId").ifBlank { o.value("vod_douban_id") }.ifBlank { o.value("doubanId") }
            val site = o.value("subjectSite").ifBlank {
                if (rating.second == "豆瓣" && subject.matches(Regex("[0-9]{1,12}"))) "douban" else ""
            }
            return CtVideo(o.value("sourceKey"), o.value("vodId"),
                o.value("title").ifBlank { o.value("name") }.ifBlank { "未命名" },
                o.value("cover").ifBlank { o.value("pic") }, ctSourceLabel(o.value("sourceName")),
                o.value("meta").ifBlank { listOf("year", "typeName", "area", "remarks").map(o::value).filter(String::isNotBlank).joinToString(" · ") },
                o.optInt("total"),
                ctQuality(o, false), ctQuality(o, true), rating.first, rating.second,
                subject, site, ctYear(o.value("year")).ifBlank { ctYear(o.value("meta")) }, o.value("typeName"),
                o.optInt("ratingCount").coerceAtLeast(0), o.value("summary"))
        }
    }
}

// These are source labels, never a claim about the stream actually decoded by the player.
private fun ctQuality(o: JSONObject, audio: Boolean): String {
    if (o.value("sourceKey") == CT_BILI_SOURCE) return "未知"
    val fields = if (audio) listOf("audioQuality", "audio", "audioCodec") else listOf("videoQuality", "quality", "resolution")
    fields.map(o::value).firstOrNull { it.isNotBlank() }?.let { return it.take(60) }
    val label = listOf("name", "title", "remarks").joinToString(" ") { o.value(it) }.uppercase()
    return (if (audio) listOf("TRUEHD", "DTS-HD", "ATMOS", "DTS", "FLAC", "AAC", "AC3")
        else listOf("4320P", "8K", "2160P", "4K", "1440P", "2K", "1080P", "720P", "576P", "480P", "蓝光", "超清", "高清", "标清")).firstOrNull(label::contains) ?: "未知"
}

internal data class CtEpisode(val id: String, val title: String, val url: String = "", val biliEpId: Long = 0)
internal data class CtDetail(val video: CtVideo, val episodes: List<CtEpisode>, val description: String)
internal data class CtChannel(val name: String, val url: String, val group: String, val logo: String)
internal data class CtSourceTiming(val firstMs: Long = 0, val doneMs: Long = 0, val ok: Boolean = true, val rows: Int = 0)
internal data class CtSearch(val videos: List<CtVideo>, val failures: List<JSONObject>, val incomplete: Boolean = false,
                             val timings: Map<String, CtSourceTiming> = emptyMap())

internal class OpenCtApi(private val root: HttpUrl = ROOT, transport: OkHttpClient = OkHttpClient()) {
    init { require(root.isHttps && root.username.isEmpty() && root.password.isEmpty() && root.query == null && root.fragment == null) }
    private val http = transport.newBuilder().followRedirects(false).followSslRedirects(false)
        .callTimeout(95, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()

    private fun request(path: String, query: Map<String, String>, body: JSONObject?): Request {
        require(path.startsWith('/') && !path.startsWith("//") && !path.contains(".."))
        require(path.startsWith("/api/")) { "Only public content endpoints are supported" }
        val url = root.newBuilder().encodedPath("/ct$path").apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        return Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "OpenCT/1 Android").apply {
                if (body != null) post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            }.build()
    }

    suspend fun call(path: String, query: Map<String, String> = emptyMap(), body: JSONObject? = null): JSONObject {
        val raw = execute(request(path, query, body))
        return try { JSONObject(raw) } catch (_: Exception) { throw IOException("影视服务返回了无效数据，请稍后重试") }
    }

    private suspend fun execute(request: Request): String = suspendCancellableCoroutine { next ->
        val call = http.newCall(request)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (next.isActive) next.resumeWithException(IOException("影视服务连接失败，请重试")) }
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!next.isActive) return
                    try {
                        val raw = r.body?.string().orEmpty()
                        if (!r.isSuccessful) throw ApiError(r.code, "openct", null, when (r.code) {
                            401 -> "影视服务需要授权，请使用其他来源"
                            403 -> "影视服务拒绝访问（403），请稍后重试"
                            else -> "影视服务暂时不可用（${r.code}）"
                        })
                        next.resume(raw)
                    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
                }
            }
        })
    }

    private suspend fun gatewaySearch(word: String, sources: List<JSONObject>, filter: Boolean, timingProgress: (Map<String, CtSourceTiming>) -> Unit = {}, progress: (List<CtVideo>) -> Unit): CtSearch = suspendCancellableCoroutine { next ->
        val started = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
        val req = request("/api/search", mapOf("stream" to "1"), json("wd" to word,
            "sources" to JSONArray(sources), "filterAdult" to filter)).newBuilder()
            .header("Accept", "application/x-ndjson, application/json").header("Accept-Encoding", "identity").build()
        val call = http.newCall(req)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (next.isActive) next.resumeWithException(IOException("搜索连接失败，请重试")) }
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    val results = linkedMapOf<String, CtVideo>()
                    val failures = linkedMapOf<String, JSONObject>()
                    val timings = linkedMapOf<String, CtSourceTiming>()
                    var recognized = false
                    var complete = false
                    var lastPublish = 0L
                    val names = sources.associate { it.value("key") to it.value("name") }
                    fun feed(msg: JSONObject) {
                        val type = msg.value("type")
                        if (type !in listOf("source", "done") && !msg.has("list")) return
                        recognized = true
                        val el = TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) - started
                        val fallback = msg.value("sourceKey")
                        val loaded = msg.optJSONArray("list")?.objects().orEmpty().mapNotNull { row ->
                            val key = row.value("sourceKey").ifBlank { fallback }
                            if (key !in names) return@mapNotNull null
                            val normalized = JSONObject(row.toString()).put("sourceKey", key)
                                .put("sourceName", names[key]).apply {
                                    if (value("vodId").isBlank()) put("vodId", value("vod_id").ifBlank { value("id") })
                                }
                            CtVideo.parse(normalized).takeIf { it.id.isNotBlank() }
                        }
                        // A complete final snapshot supersedes progressive rows; never erase received rows with an empty truncated footer.
                        if (type == "done" && msg.has("list") && loaded.size >= results.size) results.clear()
                        loaded.forEach { results[it.key] = it }
                        if (type == "source" && !msg.optBoolean("ok", true)) failures[fallback] = msg
                        msg.optJSONArray("failures")?.objects().orEmpty().forEach { failures[it.value("sourceKey")] = it }
                        if (fallback in names) {
                            val prev = timings[fallback]
                            timings[fallback] = CtSourceTiming(
                                firstMs = prev?.firstMs?.takeIf { it > 0 } ?: el,
                                doneMs = el,
                                ok = (prev?.ok ?: true) && msg.optBoolean("ok", true),
                                rows = results.values.count { it.source == fallback })
                        }
                        failures.keys.forEach { key ->
                            if (key in names) {
                                val prev = timings[key]
                                timings[key] = CtSourceTiming(prev?.firstMs ?: el, prev?.doneMs?.takeIf { it > 0 } ?: el, false, prev?.rows ?: 0)
                            }
                        }
                        if (type == "done" || type.isBlank() && msg.has("list")) {
                            names.keys.forEach { key ->
                                val previous = timings[key]
                                val count = results.values.count { it.source == key }
                                timings[key] = (previous ?: CtSourceTiming(firstMs = el, ok = key !in failures))
                                    .copy(doneMs = previous?.doneMs?.takeIf { it > 0 } ?: el, rows = count)
                            }
                        }
                        timingProgress(timings.toMap())
                        complete = complete || type == "done" || type.isBlank() && msg.has("list")
                        val now = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
                        if (next.isActive && (lastPublish == 0L || now - lastPublish >= 120 || complete)) {
                            lastPublish = now; progress(results.values.toList())
                        }
                    }
                    try {
                        if (!r.isSuccessful) throw IOException("搜索请求失败（${r.code}）")
                        val document = StringBuilder()
                        r.body?.charStream()?.buffered()?.use { reader ->
                            while (next.isActive) {
                                val line = reader.readLine() ?: break
                                if (document.length + line.length > 12_000_000) throw IOException("搜索结果过大，请缩小关键词范围")
                                document.append(line).append('\n')
                                runCatching { JSONObject(line.trim().removePrefix("\uFEFF")) }.getOrNull()?.let(::feed)
                                if (complete) break
                            }
                        }
                        // Some gateways return pretty-printed JSON instead of NDJSON.
                        if (!recognized) runCatching { JSONObject(document.toString().trim().removePrefix("\uFEFF")) }.getOrNull()?.let(::feed)
                        if (!recognized) throw IOException("搜索返回格式无效，请稍后重试")
                        if (next.isActive) next.resume(CtSearch(results.values.toList(), failures.values.toList(),
                            incomplete = !complete, timings = timings))
                    } catch (e: Exception) {
                        if (next.isActive) {
                            if (results.isNotEmpty()) next.resume(CtSearch(results.values.toList(), failures.values.toList(),
                                incomplete = true, timings = timings))
                            else next.resumeWithException(e)
                        }
                    }
                }
            }
        })
    }

    private val direct = CtDirectVod(transport)

    suspend fun search(word: String, sources: List<JSONObject>, filter: Boolean,
        timingProgress: (Map<String, CtSourceTiming>) -> Unit = {},
        progress: (List<CtVideo>) -> Unit): CtSearch = kotlinx.coroutines.coroutineScope {
        val local = sources.filter { it.optBoolean("direct") }
        val remote = sources.filterNot { it.optBoolean("direct") }
        if (local.isEmpty()) return@coroutineScope gatewaySearch(word, remote, filter, timingProgress, progress)
        val lock = Any()
        val rows = linkedMapOf<String, List<CtVideo>>()
        val times = linkedMapOf<String, CtSourceTiming>()
        fun report(kind: String, found: List<CtVideo>) = synchronized(lock) {
            rows[kind] = found; progress(rows.values.flatten().distinctBy { it.key })
        }
        fun reportTime(found: Map<String, CtSourceTiming>) = synchronized(lock) {
            times.putAll(found); timingProgress(times.toMap())
        }
        val gateway = if (remote.isNotEmpty()) async {
            try { gatewaySearch(word, remote, filter, ::reportTime) { report("gateway", it) } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { CtSearch(emptyList(), remote.map { json("sourceKey" to it.value("key"), "error" to "网关连接失败") }, incomplete = true) }
        } else null
        val result = direct.search(word, local, filter, ::reportTime) { report("direct", it) }
        val old = gateway?.await()
        CtSearch((old?.videos.orEmpty() + result.videos).distinctBy { it.key }, old?.failures.orEmpty() + result.failures,
            old?.incomplete == true, old?.timings.orEmpty() + result.timings)
    }

    suspend fun browse(source: JSONObject, page: Int, filter: Boolean): List<CtVideo> =
        direct.browse(source, page, filter = filter)

    suspend fun testSource(source: JSONObject): JSONObject {
        if (!source.optBoolean("direct")) return call("/api/source/test", body = json("url" to source.value("url")))
        val started = System.nanoTime()
        direct.browse(source, 1)
        return json("ok" to true, "ms" to (System.nanoTime() - started) / 1_000_000)
    }

    suspend fun detail(video: CtVideo, source: JSONObject): CtDetail {
        if (source.optBoolean("direct")) return direct.detail(video, source)
        val d = call("/api/detail", mapOf("id" to video.id, "source" to source.toString()))
        val info = d.optJSONObject("videoInfo") ?: throw IOException("片源没有返回影片详情，请尝试换源")
        val array = d.optJSONArray("episodes") ?: JSONArray()
        val episodes = (0 until array.length()).map { array.optString(it) }.filter { it.toHttpUrlOrNull()?.let { u -> u.username.isEmpty() && u.password.isEmpty() } == true }
        val parsed = CtVideo.parse(info.put("sourceKey", video.source).put("vodId", video.id)
            .put("sourceName", source.value("name")).put("total", episodes.size))
        val compatible = (video.year.isBlank() || parsed.year.isBlank() || video.year == parsed.year)
        val fallbackScore = parsed.rating.isBlank() && video.ratingSource != "豆瓣" && compatible
        val inherited = ctWithDoubanSubject(parsed.copy(
            rating = if (fallbackScore) video.rating else parsed.rating,
            ratingSource = if (fallbackScore) video.ratingSource else parsed.ratingSource,
            ratingCount = if (fallbackScore) video.ratingCount else parsed.ratingCount), video)
        val film = inherited.copy(
            videoQuality = ctKnownLabel(parsed.videoQuality).ifBlank { video.videoQuality },
            audioQuality = ctKnownLabel(parsed.audioQuality).ifBlank { video.audioQuality },
            year = inherited.year.ifBlank { video.year }, typeName = parsed.typeName.ifBlank { video.typeName },
            summary = inherited.summary.ifBlank { video.summary })
        return CtDetail(film, episodes.mapIndexed { index, url -> CtEpisode("$index", "第 ${index + 1} 集", url) },
            android.text.Html.fromHtml(info.value("desc"), android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim())
    }

    suspend fun playlist(url: String): List<CtChannel> {
        require(url.toHttpUrlOrNull()?.let { it.username.isEmpty() && it.password.isEmpty() } == true) { "请输入 HTTP 或 HTTPS 播放列表地址" }
        val raw = try { execute(request("/api/live/playlist", mapOf("url" to url, "format" to "m3u"), null)) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { "" }
        val fromGateway = parseM3u(raw, url)
        if (fromGateway.isNotEmpty()) return fromGateway
        return parseM3u(direct.playlist(url), url).ifEmpty { throw IOException("没有解析到频道，请检查 M3U / TXT 地址") }
    }

    companion object {
        val ROOT = "https://tv.20110208.xyz".toHttpUrl()
        fun proxy(raw: String): String = ROOT.newBuilder().encodedPath("/ct/api/proxy").addQueryParameter("url", raw).build().toString()
        fun image(raw: String): String = if (raw.toHttpUrlOrNull() == null) "" else proxy(raw)
        fun parseM3u(text: String, base: String): List<CtChannel> {
            var name = ""; var group = "未分组"; var logo = ""
            val channels = mutableListOf<CtChannel>()
            for (row in text.lineSequence()) {
                val line = row.trim().removePrefix("\uFEFF")
                if (line.startsWith("#EXTINF:")) {
                    val attributes = Regex("([\\w-]+)=\"([^\"]*)\"").findAll(line.substringBefore(',')).associate { it.groupValues[1] to it.groupValues[2] }
                    name = line.substringAfter(',', "").ifBlank { attributes["tvg-name"].orEmpty() }
                    group = attributes["group-title"] ?: "未分组"; logo = attributes["tvg-logo"].orEmpty()
                } else if (line.isNotBlank() && !line.startsWith('#')) {
                    val url = base.toHttpUrlOrNull()?.resolve(line)
                    if (url != null && url.username.isEmpty() && url.password.isEmpty()) channels += CtChannel(name.ifBlank { "未命名频道" }, url.toString(), group, logo)
                    name = ""; group = "未分组"; logo = ""
                }
            }
            // Keep the original M3U channel identity (group + name).
            // TXT subscriptions may contain multiple URLs for the same channel.
            if (!channels.isEmpty() && text.contains("#EXTINF", true)) {
                return channels.distinctBy { it.group to it.name }.take(5000)
            }
            if (channels.isEmpty() || !text.contains("#EXTINF", true)) {
                channels.clear()
                var category = "未分组"
                for (row in text.lineSequence()) {
                    val line = row.trim().removePrefix("\uFEFF")
                    if (',' !in line || line.startsWith('#')) continue
                    val label = line.substringBefore(',').trim()
                    val raw = line.substringAfter(',').trim()
                    if (raw.equals("#genre#", true)) { category = label; continue }
                    val url = raw.toHttpUrlOrNull() ?: continue
                    if (url.username.isEmpty() && url.password.isEmpty() && label.isNotBlank())
                        channels += CtChannel(label, url.toString(), category, "")
                }
            }
            return channels.distinctBy { Triple(it.group, it.name, it.url) }.take(5000)
        }
    }
}
