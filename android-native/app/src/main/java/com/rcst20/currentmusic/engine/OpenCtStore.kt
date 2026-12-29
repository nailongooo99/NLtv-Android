package com.rcst20.currentmusic.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Viewing data is stored locally, independently of any account. */
internal class OpenCtStore(private val context: Context, private val owner: Long) {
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
    fun setSetting(key: String, value: Boolean) {
        val editor = prefs.edit().putBoolean(key, value)
        if (key in setOf("clearWatchOnExit", "clearSearchOnExit")) check(editor.commit()) else editor.apply()
    }
    fun columns(page: String): Int = CtReleaseRules.columns(prefs.getInt("posterColumns:$page", 3))
    fun setColumns(page: String, count: Int) {
        prefs.edit().putInt("posterColumns:$page", CtReleaseRules.columns(count)).apply()
    }
    fun sourceRoute(key: String): String = prefs.getString("sourceRoute:$key", "").orEmpty()
    fun setSourceRoute(key: String, route: String) {
        prefs.edit().putString("sourceRoute:$key", route).apply()
    }
    // Mark an unlocked session synchronously: after process death the next launch cleans it.
    fun markPrivateOpen() {
        check(owner == NLTV_PRIVATE_OWNER)
        check(prefs.edit().putBoolean("privateSessionPending", true).commit())
    }
    fun finishPrivateSession() {
        check(owner == NLTV_PRIVATE_OWNER)
        if (!prefs.getBoolean("privateSessionPending", false)) return
        if (setting("clearWatchOnExit", false)) {
            state.put("watch", JSONObject()); state.remove("__meta:watch")
        }
        if (setting("clearSearchOnExit", false)) state.put("searchHistory", JSONArray())
        // Single transaction includes the cleanup and removal of the recovery marker.
        check(prefs.edit().putString("state", state.toString())
            .remove("privateSessionPending").commit())
    }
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
    fun sourceSelection(): CtSourceSelection = cachedSourceSelection ?: run {
        val policy = state.optJSONObject("sourcePolicy")
        CtSourceSelection(list("disabledSources").toSet(), list("enabledSources").toSet(),
            policy?.optBoolean("defaultDisabled") == true,
            policy?.let { if (it.has("adultDefault") && !it.isNull("adultDefault")) it.optBoolean("adultDefault") else null })
            .also { cachedSourceSelection = it }
    }
    /** All source overrides and the optional filter change are persisted in one editor transaction. */
    fun setSourceSelection(selection: CtSourceSelection, filterAdult: Boolean? = null) {
        state.put("disabledSources", JSONArray(selection.disabled.sorted()))
        state.put("enabledSources", JSONArray(selection.enabled.sorted()))
        state.put("sourcePolicy", json("defaultDisabled" to selection.defaultDisabled,
            "adultDefault" to selection.adultDefault))
        cachedSourceSelection = selection
        prefs.edit().putString("state", state.toString()).apply {
            if (filterAdult != null) putBoolean("filterAdult", filterAdult)
        }.apply()
    }
    fun setList(kind: String, values: List<String>) {
        require(kind in LISTS)
        state.put(kind, JSONArray(values))
        if (kind == "disabledSources" || kind == "enabledSources") cachedSourceSelection = null
        save()
    }
    /**
     * Move known legacy adult-source records into the separate space before exposing public pages.
     * Commit destination first, then source. A crash/retry is idempotent; timestamps are preserved.
     * Untagged old search strings cannot be reliably classified and are not destructively guessed.
     */
    fun moveMarkedTo(destination: OpenCtStore, knownKeys: Set<String>) {
        require(owner == NLTV_LOCAL_OWNER && destination.owner == NLTV_PRIVATE_OWNER)
        val nextPublic = JSONObject(state.toString())
        val nextPrivate = JSONObject(destination.state.toString())
        var modified = false
        val marked = knownKeys + map("customVod").filter { it.optBoolean("isAdult") }.flatMap(::ctSourceKeys)
        for (kind in listOf("favorites", "watch", "adMarks", "customVod")) {
            val sourceRows = nextPublic.optJSONObject(kind) ?: continue
            val targetRows = nextPrivate.optJSONObject(kind) ?: JSONObject()
            for (key in sourceRows.keys().asSequence().toList()) {
                val row = sourceRows.optJSONObject(key) ?: continue
                val sourceKey = if (kind == "customVod") row.value("key").ifBlank { key } else row.value("sourceKey")
                // Never guess that a mixed public source belongs to the private catalog.
                val isMarked = sourceKey in marked || (kind == "customVod" && row.optBoolean("isAdult"))
                if (!isMarked) continue
                if (kind == "watch") CtWatchHistory.merge(targetRows, key, row, preferExistingIfNewer = true)
                else if (targetRows.optJSONObject(key)?.optLong("at")?.let { it > row.optLong("at") } != true)
                    targetRows.put(key, row)
                sourceRows.remove(key); modified = true
            }
            nextPublic.put(kind, sourceRows); nextPrivate.put(kind, targetRows)
        }
        for (kind in listOf("enabledSources", "disabledSources")) {
            val from = list(kind)
            val moving = from.filter { it in marked }
            if (moving.isNotEmpty()) {
                val opposite = if (kind == "enabledSources") "disabledSources" else "enabledSources"
                val prior = destination.list(kind)
                val conflicts = destination.list(opposite).toSet()
                nextPrivate.put(kind, JSONArray((prior + moving.filterNot { it in conflicts }).distinct()))
                nextPublic.put(kind, JSONArray(from.filterNot { it in marked }))
                modified = true
            }
        }
        if (!modified) return
        check(destination.prefs.edit().putString("state", nextPrivate.toString()).commit()) { "无法保存独立空间记录" }
        destination.state = nextPrivate; destination.cachedSourceSelection = null
        check(prefs.edit().putString("state", nextPublic.toString()).commit()) { "无法保存主空间记录" }
        state = nextPublic; cachedSourceSelection = null
    }

    private fun backupSpace(): String = if (owner == NLTV_PRIVATE_OWNER) "private" else "public"
    fun export(): String = json("app" to "NLtv", "version" to 1, "space" to backupSpace(),
        "at" to System.currentTimeMillis(), "favorites" to (state.optJSONObject("favorites") ?: JSONObject()),
        "watch" to (state.optJSONObject("watch") ?: JSONObject()), "live" to (state.optJSONObject("live") ?: JSONObject()),
        "adMarks" to (state.optJSONObject("adMarks") ?: JSONObject()),
        "customVod" to (state.optJSONObject("customVod") ?: JSONObject()),
        "enabledSources" to JSONArray(list("enabledSources")), "hiddenLivePresets" to JSONArray(list("hiddenLivePresets")),
        "liveSources" to JSONArray(map("live").map { json("name" to it.value("name"), "url" to it.value("url")) }),
        "searchHistory" to JSONArray(list("searchHistory")), "disabledSources" to JSONArray(list("disabledSources")),
        "sourcePolicy" to (state.optJSONObject("sourcePolicy") ?: JSONObject()),
        "settings" to json("filterAdult" to (owner != NLTV_PRIVATE_OWNER), "autoplayNext" to setting("autoplayNext", true),
            "skipAds" to setting("skipAds", true), "danmakuOn" to setting("danmakuOn", true))).toString(2)
    fun import(raw: String): Int {
        require(raw.length <= 4_000_000) { "导入文件过大" }
        val data = JSONObject(raw)
        require(data.value("space").ifBlank { "public" } == backupSpace()) { "不能将其他空间的备份导入当前空间" }
        val markedSources = if (owner == NLTV_LOCAL_OWNER) {
            (CtVodSources.builtIn(context) + map("customVod"))
                .filter { it.optBoolean("isAdult") }.flatMap(::ctSourceKeys).toSet()
        } else emptySet()
        require(MAPS.any(data::has)) { "不是有效的 CurrentTV / OpenCT 备份" }
        var count = 0
        MAPS.forEach { kind ->
            val entries = data.optJSONObject(kind) ?: JSONObject()
            require(entries.length() <= 5000) { "导入条目过多" }
            entries.keys().asSequence().toList().forEach { key ->
                val item = entries.optJSONObject(key) ?: return@forEach
                if (owner == NLTV_LOCAL_OWNER && (item.optBoolean("isAdult") ||
                        item.value("sourceKey") in markedSources || item.value("key") in markedSources ||
                        (kind == "customVod" && CtVodSources.endpoint(item.value("url")) != null &&
                            CtVodSources.key(item.value("url")) in markedSources) ||
                        CtVodClient.isAdultLabel(item.value("typeName") + " " + item.value("sourceName") +
                            (if (kind == "customVod") " " + item.value("name") else "")))) return@forEach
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
                                "localVod" to true, "custom" to true, "isAdult" to item.optBoolean("isAdult"),
                                "defaultEnabled" to !item.optBoolean("isAdult")))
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
        data.optJSONObject("sourcePolicy")?.let { policy ->
            state.put("sourcePolicy", json("defaultDisabled" to policy.optBoolean("defaultDisabled"),
                "adultDefault" to if (policy.has("adultDefault") && !policy.isNull("adultDefault"))
                    policy.optBoolean("adultDefault") else null))
            cachedSourceSelection = null
            save()
        }
        data.optJSONObject("settings")?.let { o ->
            listOf("autoplayNext", "skipAds", "danmakuOn").forEach { k ->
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
