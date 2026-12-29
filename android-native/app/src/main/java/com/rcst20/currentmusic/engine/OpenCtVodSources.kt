package com.rcst20.currentmusic.engine

import android.content.Context
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.xml.sax.InputSource
import javax.xml.parsers.DocumentBuilderFactory
import java.io.StringReader

/** Data-only import. No scripts, executable plugins, JARs or WebView evaluation. */
internal object CtVodSources {
    const val MAX_IMPORT = 2_000_000
    const val MAX_SOURCES = 500
    fun endpoint(value: String): HttpUrl? = value.trim().toHttpUrlOrNull()?.takeIf {
        it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
    }
    fun canonical(value: String): String? = endpoint(value)?.let {
        it.newBuilder().encodedPath(it.encodedPath.trimEnd('/').ifEmpty { "/" }).build().toString()
    }
    fun key(value: String): String {
        val canonical = requireNotNull(canonical(value)) { "无效的 HTTP / HTTPS 地址" }
        return "vod_" + MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
            .take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
    fun builtIn(context: Context): List<JSONObject> =
        context.assets.open("vod_sources.json").bufferedReader().use { JSONArray(it.readText()).objects() }
    fun live(context: Context): List<JSONObject> =
        context.assets.open("live_sources.json").bufferedReader().use { JSONArray(it.readText()).objects() }

    fun import(raw: String): List<JSONObject> {
        require(raw.length <= MAX_IMPORT) { "源文件过大（最多 2 MB）" }
        val text = raw.trim().removePrefix("\uFEFF").trim().removePrefix("```json").removeSuffix("```").trim()
        val rows = mutableListOf<Pair<String, JSONObject>>()
        fun collect(obj: Any?, name: String = "", depth: Int = 0) {
            require(depth <= 24) { "源配置嵌套过深" }
            when (obj) {
                is JSONArray -> (0 until obj.length()).forEach { collect(obj.opt(it), depth = depth + 1) }
                is String -> endpoint(obj)?.let { rows += name to json("url" to obj) }
                is JSONObject -> {
                    val child = obj.opt("api_site")
                    val adults = obj.opt("adult_api_site")
                    fun collection(value: Any?, adult: Boolean) {
                        fun item(row: JSONObject, key: String) {
                            collect(JSONObject(row.toString()).apply { if (adult) put("isAdult", true) }, key, depth + 1)
                        }
                        when (value) {
                            is JSONObject -> value.keys().forEach { k -> value.optJSONObject(k)?.let { item(it, k) } }
                            is JSONArray -> (0 until value.length()).forEach { i -> value.optJSONObject(i)?.let { item(it, "") } }
                        }
                    }
                    when {
                        child != null || adults != null -> {
                            collection(child, false); collection(adults, true)
                        }
                        obj.optJSONArray("sources") != null -> collect(obj.optJSONArray("sources"), depth = depth + 1)
                        obj.optJSONArray("sites") != null -> collect(obj.optJSONArray("sites"), depth = depth + 1)
                        else -> rows += name to obj
                    }
                }
            }
        }
        if (text.startsWith("{") || text.startsWith("[")) {
            collect(JSONTokener(text).nextValue())
        } else {
            text.lineSequence().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
                val direct = endpoint(line)
                if (direct != null) rows += "" to json("url" to line)
                else {
                    val split = line.indexOf(',').takeIf { it > 0 } ?: line.indexOf('|')
                    if (split > 0) rows += "" to json("name" to line.substring(0, split), "url" to line.substring(split + 1).trim())
                }
            }
        }
        val output = linkedMapOf<String, JSONObject>()
        for ((fallback, row) in rows) {
            // TVBox type 3 denotes an executable spider, not a MacCMS endpoint.
            if ((row.has("type") && row.optString("type") !in setOf("0", "1")) || row.has("jar") || row.has("spider")) continue
            val addresses = row.optJSONArray("baseUrls")?.let { a -> (0 until a.length()).map(a::optString) }
                ?: listOf(row.value("api").ifBlank { row.value("baseUrl") }.ifBlank { row.value("url") })
            for (address in addresses) {
                val url = endpoint(address) ?: continue
                val id = key(address)
                val name = row.value("name").ifBlank { fallback }.ifBlank { url.host }.take(80)
                val adult = row.optBoolean("isAdult") || row.optBoolean("adult") ||
                    row.value("group").equals("premium", true) || CtVodClient.isAdultLabel(name) ||
                    row.optJSONArray("categories")?.let { a ->
                        (0 until a.length()).any { CtVodClient.isAdultLabel(a.optString(it)) }
                    } == true
                if (id in output) {
                    // An adult classification from any duplicate must not be lost.
                    if (adult) output[id]?.put("isAdult", true)?.put("defaultEnabled", false)?.put("contentGroup", "成人内容")
                    if (row.optBoolean("requiresVpn")) output[id]?.put("requiresVpn", true)
                    continue
                }
                output[id] = json("key" to id, "name" to "$name · ${url.host}", "url" to url.toString(),
                    "localVod" to true, "custom" to true, "isAdult" to adult,
                    "defaultEnabled" to !adult, "requiresVpn" to row.optBoolean("requiresVpn"),
                    "contentGroup" to if (adult) "成人内容" else "综合影视")
                require(output.size <= MAX_SOURCES) { "单次最多导入 $MAX_SOURCES 个有效源" }
            }
        }
        require(output.isNotEmpty()) { "未发现可用的 HTTP / HTTPS 点播接口；不支持爬虫、脚本或加密配置" }
        return output.values.toList()
    }
}

internal data class CtVodCategory(val id: String, val name: String, val parent: String = "")
internal data class CtVodPageData(
    val videos: List<CtVideo>, val pageCount: Int,
    val genresByKey: Map<String, List<String>> = emptyMap()
)

/** MacCMS JSON and legacy XML endpoints, bounded responses and cancellable OkHttp calls. */
internal class CtVodClient(transport: OkHttpClient = OkHttpClient()) {
    private val http = transport.newBuilder().connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(false).build()

    suspend fun fetch(raw: String): String = suspendCancellableCoroutine { next ->
        val url = CtVodSources.endpoint(raw)
        if (url == null) {
            next.resumeWithException(IOException("无效接口地址")); return@suspendCancellableCoroutine
        }
        // Cleartext stays disabled in the manifest. Legacy HTTP endpoints use the existing HTTPS proxy.
        if (!url.isHttps && (url.host.equals("localhost", true) || url.host.endsWith(".local", true) ||
                url.host == "127.0.0.1" || url.host == "::1" || url.host.startsWith("192.168.") ||
                url.host.startsWith("10.") || Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.").containsMatchIn(url.host))) {
            next.resumeWithException(IOException("本地 HTTP 地址不能通过公共代理访问，请使用 HTTPS")); return@suspendCancellableCoroutine
        }
        val request = Request.Builder().url(if (url.isHttps) url.toString() else OpenCtApi.proxy(url.toString()))
            .header("Accept", "application/json, application/xml, text/plain, */*")
            .header("User-Agent", "NLtv Android").header("Cache-Control", "no-cache").build()
        val call = http.newCall(request)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (next.isActive) next.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val source = it.body?.source() ?: throw IOException("接口没有返回内容")
                        if (source.request(4_000_001L)) throw IOException("接口响应过大")
                        val bytes = source.readByteArray()
                        val charset = it.body?.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                        val decoded = runCatching { charset.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
                            .getOrElse { bytes.toString(java.nio.charset.Charset.forName("GB18030")) }
                        val value = decoded.removePrefix("\uFEFF")
                        if (next.isActive) next.resume(value)
                    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
                }
            }
        })
    }

    private fun requestUrl(source: JSONObject, params: Map<String, String>): String {
        val base = CtVodSources.endpoint(source.value("url")) ?: throw IOException("接口地址无效")
        // Some supplied catalogs use a URL-parameter relay; append MacCMS parameters inside that URL.
        val nested = base.queryParameter("url")?.let(CtVodSources::endpoint)
        val target = (nested ?: base).newBuilder().apply { params.forEach { (k, v) -> setQueryParameter(k, v) } }.build()
        return if (nested != null) base.newBuilder().setQueryParameter("url", target.toString()).build().toString()
        else target.toString()
    }

    private suspend fun document(source: JSONObject, params: Map<String, String>): JSONObject {
        try { return parseResponse(fetch(requestUrl(source, params))) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            // Legacy MacCMS XML servers sometimes use videolist rather than detail.
            if (params["ac"] != "detail") throw e
            return parseResponse(fetch(requestUrl(source, params + ("ac" to "videolist"))))
        }
    }

    private val categoryBlocks = LinkedHashMap<String, Set<String>>(32, 0.75f, true)
    private fun knownAdultCategories(source: JSONObject, doc: JSONObject): Set<String> {
        val key = CtVodSources.canonical(source.value("url")) ?: source.value("key")
        return synchronized(categoryBlocks) {
            if (rawCategories(doc).isNotEmpty()) {
                categoryBlocks[key] = adultCategoryIds(doc)
                if (categoryBlocks.size > 64) categoryBlocks.keys.firstOrNull()?.let { categoryBlocks.remove(it) }
            }
            categoryBlocks[key].orEmpty()
        }
    }
    /** Categories are source-specific: their IDs are never shared across endpoints. */
    suspend fun categories(source: JSONObject, filterAdult: Boolean = false): List<CtVodCategory> {
        if (filterAdult && source.optBoolean("isAdult")) return emptyList()
        val doc = document(source, mapOf("ac" to "list", "pg" to "1"))
        knownAdultCategories(source, doc)
        return parseCategories(doc, filterAdult)
    }

    suspend fun browse(source: JSONObject, page: Int, query: String = "", filterAdult: Boolean = false,
                       category: String = ""): CtVodPageData {
        if (filterAdult && source.optBoolean("isAdult")) return CtVodPageData(emptyList(), 1)
        val params = mutableMapOf("ac" to "detail", "pg" to page.coerceAtLeast(1).toString())
        if (query.isNotBlank()) params["wd"] = query
        if (category.isNotBlank()) params["t"] = category
        val doc = document(source, params)
        val adultCategoryIds = knownAdultCategories(source, doc)
        if (filterAdult && category in adultCategoryIds) return CtVodPageData(emptyList(), 1)
        val rows = doc.optJSONArray("list")?.objects()?.filterNot { filterAdult &&
            (isAdultRow(it) || it.value("type_id") in adultCategoryIds || it.value("type_id_1") in adultCategoryIds) }
            ?: throw IOException("接口没有返回影片列表")
        val pairs = rows.mapNotNull { row -> normalize(row, source)?.let { it to genres(row) } }.distinctBy { it.first.key }
        return CtVodPageData(pairs.map { it.first },
            doc.optInt("pagecount", doc.optInt("pageCount", page)).coerceAtLeast(1),
            pairs.associate { it.first.key to it.second })
    }

    suspend fun detail(video: CtVideo, source: JSONObject, filterAdult: Boolean = false): CtDetail {
        if (filterAdult && source.optBoolean("isAdult")) throw IOException("该来源已被内容过滤")
        val doc = document(source, mapOf("ac" to "detail", "ids" to video.id))
        fun match(payload: JSONObject): JSONObject? = payload.optJSONArray("list")?.objects()?.firstOrNull {
            it.value("vod_id").ifBlank { it.value("id") } == video.id
        }
        var row = match(doc)
        var blocked = knownAdultCategories(source, doc)
        fun check(candidate: JSONObject?) {
            if (filterAdult && candidate != null && (isAdultRow(candidate) || candidate.value("type_id") in blocked ||
                        candidate.value("type_id_1") in blocked)) throw IOException("该影片已被内容过滤")
        }
        check(row)
        if (row?.let { episodes(it, source.value("url")) }.orEmpty().isEmpty()) {
            // Some XML collectors return a shallow record for detail but a playable record for videolist.
            val legacy = try { document(source, mapOf("ac" to "videolist", "ids" to video.id)) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { null }
            if (legacy != null) { blocked = blocked + knownAdultCategories(source, legacy); match(legacy)?.let { row = it } }
        }
        val filmRow = row ?: throw IOException("该接口没有返回匹配的影片")
        check(filmRow)
        val episodes = episodes(filmRow, source.value("url"))
        if (episodes.isEmpty()) throw IOException("该来源未提供可直接播放的 HTTP / HTTPS 媒体地址")
        val normalized = normalize(filmRow, source) ?: video
        val film = ctWithDoubanSubject(normalized.copy(total = episodes.size,
            videoQuality = ctKnownLabel(normalized.videoQuality).ifBlank { video.videoQuality },
            audioQuality = ctKnownLabel(normalized.audioQuality).ifBlank { video.audioQuality }), video)
        return CtDetail(film, episodes, android.text.Html.fromHtml(
            filmRow.value("vod_content").ifBlank { filmRow.value("vod_blurb") }, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim())
    }
    suspend fun test(source: JSONObject) { document(source, mapOf("ac" to "list", "pg" to "1")) }

    companion object {
        fun parseResponse(raw: String): JSONObject {
            val text = raw.trim().removePrefix("\uFEFF").trim()
            if (text.startsWith("{")) {
                val data = JSONObject(text)
                if (data.optJSONArray("list") == null && data.optJSONArray("class") == null)
                    throw IOException("不支持的接口响应")
                return data
            }
            if (!text.startsWith("<") || text.contains("<!DOCTYPE", true) || text.contains("<!ENTITY", true))
                throw IOException("接口返回的不是 MacCMS JSON / XML")
            val factory = DocumentBuilderFactory.newInstance().apply {
                isExpandEntityReferences = false
                // Reject declarations above, also disable external entities when the platform supports these features.
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(text)))
            val list = doc.getElementsByTagName("list").item(0) as? org.w3c.dom.Element
            val classNode = doc.getElementsByTagName("class").item(0) as? org.w3c.dom.Element
            if (list == null && classNode == null) throw IOException("XML 没有影片列表或分类")
            val videos = list?.getElementsByTagName("video")
            val classes = JSONArray()
            classNode?.getElementsByTagName("ty")?.let { nodes ->
                for (i in 0 until nodes.length) {
                    val ty = nodes.item(i) as? org.w3c.dom.Element ?: continue
                    classes.put(json("type_id" to ty.getAttribute("id"), "type_name" to ty.textContent.trim(),
                        "type_pid" to ty.getAttribute("pid")))
                }
            }
            val rows = JSONArray()
            val names = mapOf("id" to "vod_id", "name" to "vod_name", "pic" to "vod_pic", "type" to "type_name",
                "class" to "vod_class", "tid" to "type_id", "year" to "vod_year", "note" to "vod_remarks", "area" to "vod_area", "des" to "vod_content", "last" to "vod_time")
            for (i in 0 until (videos?.length ?: 0)) {
                val node = videos!!.item(i) as org.w3c.dom.Element
                val row = JSONObject()
                for ((xml, field) in names) row.put(field, node.getElementsByTagName(xml).item(0)?.textContent.orEmpty())
                val lines = node.getElementsByTagName("dd")
                row.put("vod_play_url", (0 until lines.length).joinToString("\$\$\$") { lines.item(it).textContent })
                row.put("vod_play_from", (0 until lines.length).joinToString("\$\$\$") { (lines.item(it) as org.w3c.dom.Element).getAttribute("flag") })
                rows.put(row)
            }
            return json("list" to rows, "class" to classes, "pagecount" to list?.getAttribute("pagecount")?.toIntOrNull())
        }
        private val adultLabel = Regex("🔞|18\\+|成人|情色|伦理|AV(?:专区|[-_ ])|三级片|福利片|色情|无码|有码|番号", RegexOption.IGNORE_CASE)
        fun isAdultLabel(value: String): Boolean = adultLabel.containsMatchIn(value)
        private fun isAdultRow(row: JSONObject): Boolean =
            row.optBoolean("isAdult") || row.optBoolean("adult") ||
                isAdultLabel(row.value("type_name") + " " + row.value("vod_class"))

        private fun rawCategories(doc: JSONObject): List<CtVodCategory> =
            doc.optJSONArray("class")?.objects().orEmpty().mapNotNull { row ->
                val id = row.value("type_id").ifBlank { row.value("id") }
                val name = row.value("type_name").ifBlank { row.value("name") }.trim()
                if (id.isBlank() || id.length > 80 || name.isBlank()) null
                else CtVodCategory(id, name.take(100), row.value("type_pid").ifBlank { row.value("pid") })
            }.distinctBy { it.id }.take(1000)

        private fun adultCategoryIds(doc: JSONObject): Set<String> {
            val categories = rawCategories(doc)
            val blocked = categories.filter { isAdultLabel(it.name) }.map { it.id }.toMutableSet()
            // A category nested below an adult parent is also blocked.
            while (blocked.addAll(categories.filter { it.parent in blocked }.map { it.id })) {
                // Iterate until descendants at every depth have been considered.
            }
            return blocked
        }
        fun parseCategories(doc: JSONObject, filterAdult: Boolean = false): List<CtVodCategory> {
            val blocked = if (filterAdult) adultCategoryIds(doc) else emptySet()
            return rawCategories(doc).filterNot { it.id in blocked }
        }

        private fun genres(row: JSONObject): List<String> =
            row.value("vod_class").split(Regex("[,，、;/；|\\s]+"))
                .map(String::trim).filter { it.isNotBlank() && it.length <= 40 }.distinct().take(20)
        fun normalize(row: JSONObject, source: JSONObject): CtVideo? {
            val id = row.value("vod_id").ifBlank { row.value("id") }
            val title = row.value("vod_name").ifBlank { row.value("name") }
            if (id.isBlank() || title.isBlank()) return null
            val cover = CtVodSources.endpoint(source.value("url"))?.resolve(row.value("vod_pic"))?.toString().orEmpty()
                .takeIf { row.value("vod_pic").isNotBlank() }.orEmpty()
            return CtVideo.parse(json("sourceKey" to source.value("key"), "sourceName" to source.value("name"),
                "vodId" to id, "title" to title, "cover" to cover, "year" to row.value("vod_year"),
                "typeName" to row.value("type_name"), "area" to row.value("vod_area"),
                "remarks" to row.value("vod_remarks"), "vod_douban_id" to row.value("vod_douban_id"),
                "rating" to row.value("vod_score"), "summary" to row.value("vod_blurb")))
        }
        fun episodes(row: JSONObject, base: String): List<CtEpisode> {
            val lines = row.value("vod_play_url").split("\$\$\$")
            val parsed = lines.map { line ->
                line.split('#').mapNotNull { entry ->
                    val label = entry.substringBefore('$', "").trim()
                    val raw = entry.substringAfter('$', entry).trim()
                    // Only media transports accepted by the existing Media3 player, not web-player scripts.
                    val url = CtVodSources.endpoint(raw) ?: CtVodSources.endpoint(base)?.resolve(raw)
                        ?.takeIf { it.username.isEmpty() && it.password.isEmpty() } ?: return@mapNotNull null
                    val path = url.encodedPath.lowercase()
                    if (!listOf(".m3u8", ".mp4", ".mpd", ".flv", ".ts", ".mkv", ".webm", ".mov", ".m4v").any { path.endsWith(it) }) return@mapNotNull null
                    label to url.toString()
                }.distinctBy { it.second }
            }
            // Prefer complete HLS groups; don't concatenate alternative routes into duplicate episodes.
            val picked = parsed.maxWithOrNull(compareBy<List<Pair<String, String>>> { it.size }
                .thenBy { line -> line.count { it.second.contains(".m3u8", true) } }).orEmpty()
            return picked.mapIndexed { i, (label, url) -> CtEpisode(i.toString(), label.ifBlank { "第 ${i+1} 集" }, url) }
        }
    }
}
