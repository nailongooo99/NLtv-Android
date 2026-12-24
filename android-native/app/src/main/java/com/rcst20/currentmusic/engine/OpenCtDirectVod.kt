package com.rcst20.currentmusic.engine

import android.util.Xml
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** MacCMS JSON/XML adapter; requests never carry the NLtv or Bilibili credentials. */
internal class CtDirectVod(transport: OkHttpClient = OkHttpClient()) {
    private val client = transport.newBuilder().connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(false).build()

    private suspend fun get(url: HttpUrl): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(Request.Builder().url(url).header("Accept", "application/json, application/xml, text/plain, */*")
            .header("User-Agent", "NLtv Android").build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!it.isSuccessful) throw IOException("接口 HTTP ${it.code}")
                        val body = it.body ?: throw IOException("空响应")
                        val source = body.source()
                        val buffer = okio.Buffer()
                        while (true) {
                            val n = source.read(buffer, 8192)
                            if (n < 0) break
                            if (buffer.size > 8_000_000) throw IOException("采集响应过大")
                        }
                        val raw = buffer.readByteArray()
                        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                        val text = raw.toString(charset)
                        if (continuation.isActive) continuation.resume(text)
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                }
            }
        })
    }
    suspend fun playlist(url: String): String = get(url.toHttpUrlOrNull() ?: throw IOException("直播地址无效"))
    internal suspend fun document(source: JSONObject, params: Map<String, String>): JSONObject {
        val url = source.value("url").toHttpUrlOrNull() ?: throw IOException("采集地址无效")
        require(url.username.isEmpty() && url.password.isEmpty())
        // Some collection endpoints wrap the actual API URL as a query parameter.
        val nested = url.queryParameter("url")?.toHttpUrlOrNull()
        val request = if (nested != null && nested.username.isEmpty() && nested.password.isEmpty()) {
            val target = nested.newBuilder().apply { params.forEach { (k, v) -> setQueryParameter(k, v) } }.build()
            url.newBuilder().setQueryParameter("url", target.toString()).build()
        } else url.newBuilder().apply { params.forEach { (k, v) -> setQueryParameter(k, v) } }.build()
        return decode(get(request))
    }
    internal fun decode(raw: String): JSONObject {
        val text = raw.trim().removePrefix("\uFEFF").trim()
        if (text.startsWith("{")) {
            val obj = JSONObject(text)
            val list = obj.optJSONArray("list") ?: obj.optJSONObject("data")?.optJSONArray("list") ?: obj.optJSONArray("data")
                ?: throw IOException("接口未返回影片列表")
            return JSONObject(obj.toString()).put("list", list)
        }
        if (text.startsWith("[")) return json("list" to JSONArray(text))
        if (!text.startsWith("<") || text.contains("<!DOCTYPE", true) || text.contains("<!ENTITY", true))
            throw IOException("不支持的采集响应格式")
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(text))
        val rows = JSONArray()
        var row: JSONObject? = null
        var playFrom = mutableListOf<String>()
        var playUrl = mutableListOf<String>()
        var event = parser.eventType
        val tags = mapOf("id" to "vod_id", "name" to "vod_name", "pic" to "vod_pic",
            "year" to "vod_year", "type" to "type_name", "note" to "vod_remarks", "des" to "vod_content",
            "area" to "vod_area")
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name
                if (tag == "video") { row = JSONObject(); playFrom = mutableListOf(); playUrl = mutableListOf() }
                else if (row != null && tag == "dd") {
                    playFrom.add(parser.getAttributeValue(null, "flag").orEmpty()); playUrl.add(parser.nextText())
                } else if (row != null && tag in tags) row.put(tags.getValue(tag), parser.nextText())
            } else if (event == XmlPullParser.END_TAG && parser.name == "video" && row != null) {
                row.put("vod_play_from", playFrom.joinToString("$$$")).put("vod_play_url", playUrl.joinToString("$$$"))
                rows.put(row); row = null
            }
            event = parser.next()
        }
        if (rows.length() == 0 && !text.contains("<list")) throw IOException("XML 采集格式无效")
        return json("list" to rows)
    }

    internal fun video(row: JSONObject, src: JSONObject): CtVideo = CtVideo.parse(json(
        "sourceKey" to src.value("key"), "sourceName" to src.value("name"),
        "vodId" to row.value("vod_id").ifBlank { row.value("id") },
        "title" to row.value("vod_name").ifBlank { row.value("name") },
        "cover" to row.value("vod_pic").ifBlank { row.value("pic") },
        "year" to row.value("vod_year"), "typeName" to row.value("type_name"),
        "area" to row.value("vod_area"), "remarks" to row.value("vod_remarks"),
        "vod_douban_id" to row.value("vod_douban_id"), "summary" to row.value("vod_content")))
    private fun adult(row: JSONObject): Boolean = Regex("成人|伦理|情色|色情|AV女优|写真福利", RegexOption.IGNORE_CASE)
        .containsMatchIn(row.value("type_name") + " " + row.value("vod_class"))
    suspend fun browse(src: JSONObject, page: Int, word: String = "", filter: Boolean = false): List<CtVideo> {
        if (filter && src.optBoolean("isAdult")) return emptyList()
        val query = mutableMapOf("ac" to "detail", "pg" to page.toString())
        if (word.isNotBlank()) query["wd"] = word
        val doc = try { document(src, query) } catch (e: CancellationException) { throw e }
            catch (_: Exception) { document(src, query + ("ac" to "videolist")) }
        return doc.optJSONArray("list")?.objects().orEmpty().filter { !filter || !adult(it) }
            .map { video(it, src) }.filter { it.id.isNotBlank() }.distinctBy { it.key }
    }
    suspend fun detail(video: CtVideo, src: JSONObject): CtDetail {
        val params = mapOf("ac" to "detail", "ids" to video.id)
        val doc = try { document(src, params) } catch (e: CancellationException) { throw e }
            catch (_: Exception) { document(src, params + ("ac" to "videolist")) }
        val row = doc.optJSONArray("list")?.objects()?.firstOrNull {
            it.value("vod_id").ifBlank { it.value("id") } == video.id
        } ?: throw IOException("片源没有返回影片详情")
        val groups = row.value("vod_play_url").split("$$$")
        val episodes = groups.map { group ->
            group.split('#').mapNotNull { item ->
                val raw = item.substringAfter('$', item).trim()
                val url = raw.toHttpUrlOrNull() ?: return@mapNotNull null
                if (url.username.isNotEmpty() || url.password.isNotEmpty()) return@mapNotNull null
                val name = item.substringBefore('$', "").ifBlank { "播放" }
                name to url.toString()
            }.distinctBy { it.second }
        }
        // Preserve existing episode-index semantics: pick the first playable line, preferring HLS.
        val chosen = episodes.firstOrNull { line -> line.any { it.second.contains(".m3u8", true) } }
            ?: episodes.firstOrNull { it.isNotEmpty() }.orEmpty()
        val parsed = ctWithDoubanSubject(this.video(row, src), video).copy(total = chosen.size)
        return CtDetail(parsed, chosen.mapIndexed { index, ep -> CtEpisode(index.toString(), ep.first, ep.second) },
            android.text.Html.fromHtml(row.value("vod_content").ifBlank { row.value("vod_blurb") },
                android.text.Html.FROM_HTML_MODE_LEGACY).toString())
    }
    suspend fun search(word: String, sources: List<JSONObject>, filter: Boolean,
                       timing: (Map<String, CtSourceTiming>) -> Unit, progress: (List<CtVideo>) -> Unit): CtSearch = coroutineScope {
        val videos = mutableListOf<CtVideo>()
        val failures = mutableListOf<JSONObject>()
        val timings = linkedMapOf<String, CtSourceTiming>()
        for (batch in sources.chunked(8)) {
            val results = batch.map { src -> async {
                val started = System.nanoTime()
                val result = try { Result.success(withTimeout(25_000) { browse(src, 1, word, filter) }) }
                    catch (e: TimeoutCancellationException) { Result.failure<List<CtVideo>>(e) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { Result.failure<List<CtVideo>>(e) }
                Triple(src, result, (System.nanoTime() - started) / 1_000_000)
            } }.awaitAll()
            for ((src, result, ms) in results) {
                val key = src.value("key")
                val found = result.getOrNull().orEmpty()
                videos.addAll(found)
                if (result.isFailure) failures += json("sourceKey" to key, "error" to (result.exceptionOrNull()?.message ?: "采集失败"))
                timings[key] = CtSourceTiming(ms, ms, result.isSuccess, found.size)
            }
            timing(timings.toMap()); progress(videos.toList())
        }
        CtSearch(videos.distinctBy { it.key }, failures, timings = timings)
    }
}
