package com.rcst20.currentmusic.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Viewing data is stored locally, independently of any account. */
internal class OpenCtStore(context: Context, owner: Long) {
    private val prefs = context.getSharedPreferences("openct_data_$owner", Context.MODE_PRIVATE)
    private var state = runCatching { JSONObject(prefs.getString("state", "{}").orEmpty()) }.getOrDefault(JSONObject())
    init {
        // One-way migration of historical per-source entries; other maps are untouched.
        state.optJSONObject("watch")?.let { old ->
            val merged = CtWatchHistory.migrate(old)
            if (merged.toString() != old.toString()) {
                state.put("watch", merged)
                save()
            }
        }
    }
    fun watchEntry(video: CtVideo): JSONObject? =
        CtWatchHistory.find(state.optJSONObject("watch") ?: JSONObject(), video)
    fun snapshot(): JSONObject = JSONObject(state.toString())
    fun map(kind: String): List<JSONObject> = (state.optJSONObject(kind) ?: JSONObject()).let { o ->
        o.keys().asSequence().mapNotNull(o::optJSONObject).sortedByDescending { it.optLong("at") }.toList()
    }
    fun entry(kind: String, key: String): JSONObject? = state.optJSONObject(kind)?.optJSONObject(key)?.let { JSONObject(it.toString()) }
    fun list(kind: String): List<String> = (state.optJSONArray(kind) ?: JSONArray()).let { a -> (0 until a.length()).map(a::optString) }
    // Parse once per preference change, rather than once for every streaming result or player event.
    private var doubanCacheRaw: String? = null
    private var doubanCache = JSONObject()
    private fun doubanSubjects(): JSONObject {
        val raw = prefs.getString("doubanSubjects", "{}").orEmpty()
        if (raw != doubanCacheRaw) {
            doubanCache = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
            doubanCacheRaw = raw
        }
        return doubanCache
    }
    // Local metadata cache; backup record formats remain compatible.
    @Synchronized
    fun doubanSubject(key: String): CtVideo? = runCatching {
        doubanSubjects().optJSONObject(key)?.let(CtVideo::parse)
    }.getOrNull()
    @Synchronized
    fun rememberDoubanSubject(video: CtVideo): Boolean {
        if (video.source == "__live__") return false
        if (!(video.subjectSite == "douban" && video.subjectId.matches(Regex("[0-9]{1,12}"))) &&
            !(video.ratingSource == "豆瓣" && ctRatingValue(video.rating).isNotBlank())) return false
        val cache = doubanSubjects()
        val previous = cache.optJSONObject(video.key)?.let { JSONObject(it.toString()).apply { remove("at") } }
        val data = video.toJson()
        if (previous?.toString() == data.toString()) return false
        cache.put(video.key, data.put("at", System.currentTimeMillis()))
        cache.keys().asSequence().toList().sortedByDescending { cache.optJSONObject(it)?.optLong("at") ?: 0 }
            .drop(100).forEach(cache::remove)
        val raw = cache.toString()
        prefs.edit().putString("doubanSubjects", raw).apply()
        doubanCacheRaw = raw
        return true
    }
    fun setting(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    fun setSetting(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    fun put(kind: String, key: String, data: JSONObject?) {
        require(kind in MAPS)
        val values = state.optJSONObject(kind) ?: JSONObject()
        if (data == null) values.remove(key)
        else {
            val record = JSONObject(data.toString()).put("at", System.currentTimeMillis())
            if (kind == "watch") CtWatchHistory.merge(values, key, record, preferExistingIfNewer = false)
            else values.put(key, record)
        }
        state.put(kind, values)
        save()
    }
    fun clear(kind: String) {
        require(kind in MAPS)
        state.put(kind, JSONObject())
        state.remove("__meta:$kind")
        save()
    }
    private var cachedSourceSelection: CtSourceSelection? = null
    fun sourceSelection(): CtSourceSelection = cachedSourceSelection ?: CtSourceSelection(
        disabled = list("disabledSources").toSet(), enabled = list("enabledSources").toSet(),
        disableUnlisted = state.optBoolean("disableUnlistedSources"),
        adultDefault = when (state.optString("adultSourceDefault")) { "on" -> true; "off" -> false; else -> null }
    ).also { cachedSourceSelection = it }

    /** Persist both sets and the policy in one SharedPreferences transaction. */
    fun setSourceSelection(selection: CtSourceSelection, adultFilter: Boolean? = null) {
        state.put("disabledSources", JSONArray(selection.disabled.toList()))
        state.put("enabledSources", JSONArray(selection.enabled.toList()))
        state.put("disableUnlistedSources", selection.disableUnlisted)
        state.put("adultSourceDefault", when (selection.adultDefault) { true -> "on"; false -> "off"; null -> "" })
        cachedSourceSelection = selection
        val edit = prefs.edit().putString("state", state.toString())
        if (adultFilter != null) edit.putBoolean("filterAdult", adultFilter)
        edit.apply()
    }
    fun setList(kind: String, values: List<String>) {
        require(kind in LISTS)
        state.put(kind, JSONArray(values))
        if (kind == "disabledSources" || kind == "enabledSources") cachedSourceSelection = null
        save()
    }
    fun export(): String = json("app" to "NLtv", "version" to 1,
        "at" to System.currentTimeMillis(), "favorites" to (state.optJSONObject("favorites") ?: JSONObject()),
        "watch" to (state.optJSONObject("watch") ?: JSONObject()), "live" to (state.optJSONObject("live") ?: JSONObject()),
        "adMarks" to (state.optJSONObject("adMarks") ?: JSONObject()),
        "customVod" to (state.optJSONObject("customVod") ?: JSONObject()),
        "enabledSources" to JSONArray(list("enabledSources")), "hiddenLivePresets" to JSONArray(list("hiddenLivePresets")),
        "disableUnlistedSources" to sourceSelection().disableUnlisted,
        "adultSourceDefault" to state.optString("adultSourceDefault"),
        "liveSources" to JSONArray(map("live").map { json("name" to it.value("name"), "url" to it.value("url")) }),
        "searchHistory" to JSONArray(list("searchHistory")), "disabledSources" to JSONArray(list("disabledSources")),
        "settings" to json("filterAdult" to setting("filterAdult", false), "autoplayNext" to setting("autoplayNext", true),
            "skipAds" to setting("skipAds", true), "danmakuOn" to setting("danmakuOn", true))).toString(2)
    fun import(raw: String): Int {
        require(raw.length <= 4_000_000) { "导入文件过大" }
        val data = JSONObject(raw)
        require(MAPS.any(data::has)) { "不是有效的 CurrentTV / OpenCT 备份" }
        var count = 0
        MAPS.forEach { kind ->
            val entries = data.optJSONObject(kind) ?: JSONObject()
            require(entries.length() <= 5000) { "导入条目过多" }
            entries.keys().asSequence().toList().forEach { key ->
                val item = entries.optJSONObject(key) ?: return@forEach
                val valid = when (kind) {
                    "live" -> item.value("url").startsWith("http") && item.value("id").isNotBlank()
                    "customVod" -> CtVodSources.endpoint(item.value("url")) != null
                    "adMarks" -> item.value("sourceKey").isNotBlank() && item.value("vodId").isNotBlank() &&
                        item.optLong("endMs") > item.optLong("startMs")
                    else -> item.value("vodId").isNotBlank() && (item.value("sourceKey").isNotBlank() || item.value("subjectSite").isNotBlank())
                }
                if (valid) {
                    val target = when (kind) {
                        "live" -> item.value("id")
                        "customVod" -> CtVodSources.key(item.value("url"))
                        "adMarks" -> item.value("key").ifBlank {
                            "${item.value("sourceKey")}/${item.value("vodId")}#${item.optInt("index")}#${item.value("id")}"
                        }
                        else -> CtVideo.parse(item).key
                    }
                    if (kind == "watch") {
                        val values = state.optJSONObject(kind) ?: JSONObject()
                        val record = JSONObject(item.toString())
                        // Preserve backup timestamps so an old backup cannot overwrite newer progress.
                        if (!record.has("at")) record.put("at", 0L)
                        CtWatchHistory.merge(values, target, record, preferExistingIfNewer = true)
                        state.put(kind, values)
                        save()
                    } else if (kind == "customVod") {
                        if (map("customVod").size < CtVodSources.MAX_SOURCES || entry("customVod", target) != null)
                            put(kind, target, json("key" to target, "name" to item.value("name").take(200), "url" to item.value("url"),
                                "localVod" to true, "custom" to true, "isAdult" to CtVodSources.isAdultSource(item),
                                "defaultEnabled" to !CtVodSources.isAdultSource(item), "protocol" to "maccms",
                                "categories" to JSONArray(CtVodSources.categories(item))))
                    } else put(kind, target, item)
                    count++
                }
            }
        }
        data.optJSONArray("liveSources")?.objects().orEmpty().take(5000).forEach { source ->
            val url = source.value("url")
            if (url.startsWith("http") && map("live").none { it.value("url") == url }) {
                val id = "ls" + java.util.UUID.randomUUID().toString().replace("-", "")
                put("live", id, json("id" to id, "name" to source.value("name"), "url" to url)); count++
            }
        }
        LISTS.forEach { kind -> data.optJSONArray(kind)?.let { a -> setList(kind, (0 until a.length()).map(a::optString).take(if (kind == "searchHistory") 100 else 2000)) } }
        if (data.has("disableUnlistedSources") || data.has("adultSourceDefault")) {
            setSourceSelection(sourceSelection().copy(
                disableUnlisted = data.optBoolean("disableUnlistedSources", false),
                adultDefault = when (data.optString("adultSourceDefault")) { "on" -> true; "off" -> false; else -> null }))
        }
        data.optJSONObject("settings")?.let { o ->
            listOf("filterAdult", "autoplayNext", "skipAds", "danmakuOn").forEach { k ->
                if (o.has(k)) prefs.edit().putBoolean(k, o.optBoolean(k)).apply()
            }
        }
        return count
    }
    private fun save() { prefs.edit().putString("state", state.toString()).apply() }
    companion object {
        val MAPS = listOf("favorites", "watch", "live", "adMarks", "customVod")
        val LISTS = listOf("searchHistory", "disabledSources", "enabledSources", "hiddenLivePresets")
    }
}

internal fun ctResume(record: JSONObject?, count: Int): Pair<Int, Long> {
    if (count <= 0 || record == null) return 0 to 0L
    val index = record.optInt("index").coerceIn(0, count - 1)
    val position = record.optLong("position").coerceAtLeast(0)
    val duration = record.optLong("duration")
    return if (duration > 0 && position.toDouble() / duration >= .95) ((index + 1).takeIf { it < count } ?: 0) to 0L
        else index to position * 1000
}
