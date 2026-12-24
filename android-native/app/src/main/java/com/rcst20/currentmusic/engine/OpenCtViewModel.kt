package com.rcst20.currentmusic.engine

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

// Dedicated on-device scope; never reuse a Current user ID.
internal const val NLTV_LOCAL_OWNER = Long.MAX_VALUE

internal data class CtState(
    val owner: Long = NLTV_LOCAL_OWNER, val revision: Long = 0, val sources: List<JSONObject> = emptyList(),
    val videos: List<CtVideo> = emptyList(), val searching: Boolean = false, val searched: Boolean = false,
    val query: String = "", val searchMessage: String? = null, val failures: List<JSONObject> = emptyList(),
    val message: String? = null,
    val biliNotice: String? = null, val sourceHealth: Map<String, String> = emptyMap(),
    val timings: Map<String, CtSourceTiming> = emptyMap(),
    val biliLocalConnected: Boolean = false, val biliLocalName: String = "",
    val biliLocalVip: Boolean = false, val biliLocalVipLabel: String = ""
)

internal class OpenCtViewModel(app: Application) : AndroidViewModel(app) {
    val api = OpenCtApi()
    val bili = OpenCtBiliApi.shared
    val metadata = OpenCtMetadata()
    private val _biliPlayback = MutableStateFlow<Map<Long, CtBiliPlayInfo>>(emptyMap())
    val biliPlayback = _biliPlayback.asStateFlow()
    @Volatile var biliQuality = "auto"; private set
    private val biliFailed = java.util.concurrent.ConcurrentHashMap<Long, Set<Int>>()
    private val directTracks = java.util.concurrent.ConcurrentHashMap<String, CtBiliDirectTrack>()
    private var biliAccountStore: OpenCtBiliAccountStore? = null
    @Volatile private var biliAccount: CtBiliLocalAccount? = null
    var videoQuality: ((String) -> Unit)? = null
    fun resetBiliQuality() { biliQuality = "auto"; biliFailed.clear() }
    fun selectBiliQuality(value: String) {
        if (value != "auto" && value.toIntOrNull()?.takeIf { it > 0 } == null) return
        biliQuality = value; biliFailed.clear(); videoQuality?.invoke(value)
    }
    fun registerDirectTrack(token: String, track: CtBiliDirectTrack) {
        val now = android.os.SystemClock.elapsedRealtime()
        directTracks.entries.removeIf { it.value.expiresAtMs <= now }
        if (directTracks.size > 48) directTracks.clear()
        directTracks[token] = track
    }
    fun directTrack(token: String): CtBiliDirectTrack? = directTracks[token]
    fun shouldUseLocalBiliDirect(): Boolean = biliAccount != null
    fun canPlayBiliInApp(): Boolean = shouldUseLocalBiliDirect()
    fun saveLocalBiliAccount(account: CtBiliLocalAccount) {
        if (biliAccountStore?.save(account) != true) throw IOException("无法安全保存本机 B 站凭据")
        biliAccount = account
        _biliPlayback.value = emptyMap()
        _state.update {
            it.copy(
                biliLocalConnected = true,
                biliLocalName = account.nickname,
                biliLocalVip = account.isVip,
                biliLocalVipLabel = account.vipLabel
            )
        }
    }
    fun reloadLocalBiliAccountFromVault() {
        val loaded = biliAccountStore?.read()
        biliAccount = loaded
        _biliPlayback.value = emptyMap()
        _state.update {
            it.copy(
                biliLocalConnected = loaded != null,
                biliLocalName = loaded?.nickname.orEmpty(),
                biliLocalVip = loaded?.isVip == true,
                biliLocalVipLabel = loaded?.vipLabel.orEmpty()
            )
        }
    }
    suspend fun refreshLocalBiliAccount(): CtBiliLocalAccount {
        val current = biliAccount ?: throw IOException("尚未绑定本机 B 站账号")
        val refreshed = OpenCtBiliPassportClient.shared.refreshAccount(current)
        saveLocalBiliAccount(refreshed)
        return refreshed
    }
    fun clearLocalBiliAccount() {
        biliAccountStore?.clear()
        biliAccount = null
        directTracks.clear()
        _biliPlayback.value = emptyMap()
        _state.update {
            it.copy(biliLocalConnected = false, biliLocalName = "", biliLocalVip = false, biliLocalVipLabel = "")
        }
    }
    fun failBiliQuality(epId: Long): Boolean {
        if (biliQuality != "auto") return false
        val current = _biliPlayback.value[epId] ?: return false
        val failed = biliFailed[epId].orEmpty() + current.actual
        biliFailed[epId] = failed
        return current.levels.any { it.quality !in failed }
    }
    suspend fun resolveBili(epId: Long, requested: String, expectedOwner: Long): CtBiliResolved {
        if (expectedOwner <= 0 || owner != expectedOwner) throw IOException("本机播放会话已变化，请重新打开影片")
        val gen = generation
        val local = biliAccount
        if (local != null) {
            try {
                val out = OpenCtBiliDirectResolver.shared.resolve(
                    context = getApplication(),
                    account = local,
                    epId = epId,
                    requested = requested,
                    failedQualities = biliFailed[epId].orEmpty(),
                    registerTrack = ::registerDirectTrack
                )
                ensureCurrent(gen)
                _biliPlayback.update {
                    it + (epId to CtBiliPlayInfo(out.levels, out.actualQuality, out.qualityLabel, transport = "direct"))
                }
                return CtBiliResolved.DirectManifest(out.xmlBytes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errCode = (e as? CtBiliDirectException)?.code.orEmpty()
                if (gen == generation) {
                    _biliPlayback.update { rows ->
                        rows + (epId to (rows[epId] ?: CtBiliPlayInfo()).copy(
                            error = e.message ?: "本机直连 B 站播放暂不可用",
                            transport = "direct",
                            errorCode = errCode
                        ))
                    }
                }
                throw e
            }
        }
        throw IOException("请先绑定本机 B 站账号，或使用官方页面观看")
    }
    private val _state = MutableStateFlow(CtState())
    val state = _state.asStateFlow()
    val store: OpenCtStore? = OpenCtStore(app, NLTV_LOCAL_OWNER)
    private val owner = NLTV_LOCAL_OWNER
    private val generation = 0L
    @Volatile private var searchSequence = 0L
    private var searchJob: Job? = null
    private var healthJob: Job? = null
    private val misses = mutableMapOf<String, Int>()
    private val quarantine = mutableMapOf<String, Long>()
    var videoPause: (() -> Unit)? = null
    var videoStop: (() -> Unit)? = null
    var videoAutoplay: ((Boolean) -> Unit)? = null
    var switchQuery by androidx.compose.runtime.mutableStateOf("")
    var switchIndex = -1
    var switchSubject: CtVideo? = null; private set
    fun beginSourceSwitch(video: CtVideo, index: Int) {
        val film = restoreSubject(video)
        rememberSubject(film)
        switchSubject = film; switchIndex = index; switchQuery = film.title
    }
    fun clearSourceSwitch() { switchSubject = null; switchIndex = -1; switchQuery = "" }
    fun restoreSubject(video: CtVideo, selected: CtVideo? = null): CtVideo =
        ctWithDoubanSubject(ctWithDoubanSubject(video, store?.doubanSubject(video.key)), selected)
    fun rememberSubject(video: CtVideo) {
        val s = store ?: return
        val film = video
        if (!(film.subjectSite == "douban" && film.subjectId.matches(Regex("[0-9]{1,12}"))) &&
            !(film.ratingSource == "豆瓣" && ctRatingValue(film.rating).isNotBlank())) return
        val cached = s.rememberDoubanSubject(film)
        var updated = false
        for (kind in listOf("favorites", "watch")) {
            val row = s.entry(kind, film.key) ?: continue
            val enriched = ctWithDoubanSubject(CtVideo.parse(row), film).toJson()
            if (enriched.keys().asSequence().any { row.opt(it) != enriched.opt(it) }) {
                enriched.keys().forEach { key -> row.put(key, enriched.opt(key)) }
                s.put(kind, film.key, row); updated = true
            }
        }
        if (updated) changed() else if (cached) _state.update { it.copy(revision = it.revision + 1) }
    }
    fun pauseVideo() { videoPause?.invoke() }
    init {
        biliAccountStore = OpenCtBiliAccountStore(app, owner)
        reloadLocalBiliAccountFromVault()
    }
    fun changed() { _state.update { it.copy(revision = it.revision + 1) } }
    fun message(value: String?) { _state.update { it.copy(message = value) } }
    fun setting(name: String, default: Boolean) = store?.setting(name, default) ?: default
    fun setSetting(name: String, value: Boolean) { store?.setSetting(name, value); if (name == "autoplayNext") videoAutoplay?.invoke(value); if (name == "filterAdult") selectionChanged() else changed() }
    fun toggleFavorite(video: CtVideo) {
        val s = store ?: return
        s.put("favorites", video.key, if (s.entry("favorites", video.key) == null) restoreSubject(video).toJson() else null)
        changed()
    }
    fun remove(kind: String, key: String) { store?.put(kind, key, null); changed() }
    fun clear(kind: String) { store?.clear(kind); changed() }
    fun adMarks(video: CtVideo, index: Int): List<JSONObject> = store?.map("adMarks").orEmpty()
        .filter { it.value("sourceKey") == video.source && it.value("vodId") == video.id && it.optInt("index") == index }
        .sortedBy { it.optLong("startMs") }
    fun addAdMark(video: CtVideo, index: Int, startMs: Long, endMs: Long, total: Int = 0) {
        val s = store ?: return
        if (video.source == "__live__" || endMs <= startMs + 1000) return
        val id = "ad" + java.util.UUID.randomUUID().toString().replace("-", "")
        val key = "${video.key}#$index#$id"
        s.put("adMarks", key, json("key" to key, "id" to id, "sourceKey" to video.source,
            "vodId" to video.id, "index" to index, "startMs" to startMs.coerceAtLeast(0),
            "endMs" to endMs, "total" to total))
        changed()
    }
    fun removeAdMark(key: String) { if (key.isNotBlank()) remove("adMarks", key) }
    fun record(video: CtVideo, index: Int, position: Long, duration: Long) {
        if (video.source == "__live__" || position < 0) return
        store?.put("watch", video.key, restoreSubject(video).toJson().put("index", index)
            .put("position", position / 1000).put("duration", duration.coerceAtLeast(0) / 1000))
        changed()
    }
    val vod = CtVodClient()
    private val builtInVod by lazy { CtVodSources.builtIn(getApplication<Application>()) }
    private val builtInLive by lazy { CtVodSources.live(getApplication<Application>()) }
    private val sourceLock = Mutex()
    private var remoteSources = emptyList<JSONObject>()
    private var remoteAttempt = 0L

    /** Merge by canonical endpoint, retaining existing remote keys for saved history and favorites. */
    private fun mergedSources(): List<JSONObject> {
        val local = (builtInVod + store?.map("customVod").orEmpty())
            .distinctBy { CtVodSources.dedupKey(it.value("url")) }
        val localByUrl = local.associateBy { CtVodSources.dedupKey(it.value("url")) }
        val remote = remoteSources.map { old ->
            localByUrl[CtVodSources.dedupKey(old.value("url"))]?.let { bundled ->
                JSONObject(bundled.toString()).put("key", old.value("key"))
                    .put("bundleKey", bundled.value("key"))
                    .put("name", old.value("name").ifBlank { bundled.value("name") })
                    .put("isAdult", bundled.optBoolean("isAdult") || old.optBoolean("isAdult"))
                    .put("defaultEnabled", bundled.optBoolean("defaultEnabled") && !old.optBoolean("isAdult"))
            } ?: old
        }
        val known = remote.mapNotNull { CtVodSources.dedupKey(it.value("url")) }.toSet()
        return (remote + local.filter { CtVodSources.dedupKey(it.value("url")) !in known }).distinctBy { it.value("key") }
    }

    fun refreshLocalSources() {
        _state.update { it.copy(sources = mergedSources(), revision = it.revision + 1) }
    }
    suspend fun sources(): List<JSONObject> = sourceLock.withLock {
        if (remoteAttempt == 0L || (remoteSources.isEmpty() && System.currentTimeMillis() - remoteAttempt > 60_000L)) {
            remoteAttempt = System.currentTimeMillis()
            coroutineScope {
                val server = async {
                    try { withTimeout(8000) { api.call("/api/status").optJSONArray("defaultSources")?.objects().orEmpty() } }
                    catch (_: TimeoutCancellationException) { emptyList() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { emptyList() }
                }
                val catalog = async {
                    try { withTimeout(8000) { bili.capabilities().optBoolean("catalog", false) } }
                    catch (_: TimeoutCancellationException) { false }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { false }
                }
                val available = catalog.await()
                remoteSources = server.await().filter { it.value("key").isNotBlank() } + if (available) listOf(json("key" to CT_BILI_SOURCE,
                    "name" to "哔哩哔哩", "sourceName" to "哔哩哔哩", "description" to "番剧目录 · 本机直连", "url" to ""))
                    else emptyList()
                _state.update { it.copy(biliNotice = if (available) null else "B 站目录暂不可用，可继续使用本地点播源") }
            }
        }
        mergedSources().also { rows -> _state.update { it.copy(sources = rows) } }
    }
    private fun sourcePreferenceKeys(source: JSONObject): Set<String> = setOfNotNull(source.value("key").takeIf(String::isNotBlank), source.value("bundleKey").takeIf(String::isNotBlank),
        if (source.optBoolean("localVod") && CtVodSources.endpoint(source.value("url")) != null)
            CtVodSources.key(source.value("url")) else null)
    fun enabled(source: JSONObject): Boolean {
        val adult = CtVodSources.isAdultSource(source)
        return (store?.sourceSelection() ?: CtSourceSelection()).isEnabled(
            sourcePreferenceKeys(source), source.optBoolean("defaultEnabled", !adult), adult)
    }
    fun quarantined(key: String) = (quarantine[key] ?: 0L) > System.currentTimeMillis()
    private fun selectionChanged() {
        // Cancel outstanding queries so disabled results cannot reappear after a bulk operation.
        searchSequence++; searchJob?.cancel(); searchJob = null
        val permitted = _state.value.sources.filter { enabled(it) &&
            !(setting("filterAdult", false) && (CtVodSources.isAdultSource(it) || it.value("key") == CT_BILI_SOURCE)) }.map { it.value("key") }.toSet()
        _state.update { current -> current.copy(revision = current.revision + 1, searching = false,
            videos = current.videos.filter { it.source in permitted &&
                !(setting("filterAdult", false) && CtVodSources.isAdultText(it.typeName)) },
            failures = emptyList(), timings = emptyMap(), searchMessage = "播放源已更新，可重新搜索") }
    }
    fun toggleSource(key: String) {
        val s = store ?: return
        val source = _state.value.sources.firstOrNull { it.value("key") == key } ?: return
        val keys = sourcePreferenceKeys(source)
        val enable = !enabled(source)
        s.setSourceSelection(s.sourceSelection().withKeys(keys, enable))
        if (enable) { keys.forEach { misses.remove(it); quarantine.remove(it) } }
        selectionChanged()
    }
    fun enableAllSources() = setAllSources(true)
    fun disableAllSources() = setAllSources(false)
    private fun setAllSources(enable: Boolean) {
        val s = store ?: return
        val keys = mergedSources().flatMap { sourcePreferenceKeys(it) }.toSet()
        s.setSourceSelection(s.sourceSelection().all(keys, enable))
        if (enable) { misses.clear(); quarantine.clear() }
        selectionChanged()
    }
    fun setAdultSources(enable: Boolean) {
        val s = store ?: return
        val keys = mergedSources().filter(CtVodSources::isAdultSource).flatMap { sourcePreferenceKeys(it) }.toSet()
        // Enabling adult sources explicitly also releases the global content filter; disabling
        // activates row-level filtering for mixed sources. No ordinary source switch is changed.
        s.setSourceSelection(s.sourceSelection().adult(keys, enable), adultFilter = !enable)
        if (enable) keys.forEach { misses.remove(it); quarantine.remove(it) }
        selectionChanged()
    }
    fun importVod(raw: String): Int {
        val s = store ?: return 0
        val rows = CtVodSources.import(raw)
        val saved = s.map("customVod")
        val existing = mergedSources().mapNotNull { CtVodSources.dedupKey(it.value("url")) }.toSet()
        val fresh = rows.filterNot { CtVodSources.dedupKey(it.value("url")) in existing }
        require(saved.size + fresh.size <= CtVodSources.MAX_SOURCES) { "自定义点播源最多保存 500 个" }
        fresh.forEach { s.put("customVod", it.value("key"), it) }
        refreshLocalSources()
        return fresh.size
    }
    fun removeVod(key: String) {
        store?.put("customVod", key, null)
        store?.let { s ->
            s.setList("disabledSources", s.list("disabledSources").filterNot { it == key })
            s.setList("enabledSources", s.list("enabledSources").filterNot { it == key })
        }
        misses.remove(key); quarantine.remove(key); refreshLocalSources()
    }
    fun liveSources(): List<JSONObject> = (builtInLive.filterNot {
        it.value("id") in store?.list("hiddenLivePresets").orEmpty()
    } + store?.map("live").orEmpty()).distinctBy { it.value("url") }
    suspend fun loadLive(url: String): List<CtChannel> {
        try {
            val raw = vod.fetch(url)
            CtLivePlaylist.parse(raw, url).takeIf { it.isNotEmpty() }?.let { return it }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Fall back to the existing OpenCT playlist converter. */ }
        return try { withTimeout(20_000L) { api.playlist(url) } }
            catch (_: TimeoutCancellationException) { throw IOException("直播源加载超时，请切换来源") }
    }
    fun removeLive(source: JSONObject) {
        if (source.optBoolean("preset")) {
            store?.let { s -> s.setList("hiddenLivePresets", (s.list("hiddenLivePresets") + source.value("id")).distinct()) }
            changed()
        } else remove("live", source.value("id"))
    }
    fun restoreLivePresets() { store?.setList("hiddenLivePresets", emptyList()); changed() }

    /** Both direct and existing OpenCT sources publish independently; one failure never wipes another's results. */
    private suspend fun searchVod(word: String, sources: List<JSONObject>, filter: Boolean,
        timingProgress: (Map<String, CtSourceTiming>) -> Unit = {}, progress: (List<CtVideo>) -> Unit): CtSearch = coroutineScope {
        val lock = Any()
        val localRows = linkedMapOf<String, List<CtVideo>>()
        var remoteRows = emptyList<CtVideo>()
        val timings = linkedMapOf<String, CtSourceTiming>()
        val failures = mutableListOf<JSONObject>()
        var incomplete = false
        val local = sources.filter { it.optBoolean("localVod") && !(filter && CtVodSources.isAdultSource(it)) }
        val remote = sources.filterNot { it.optBoolean("localVod") }
        fun publish() {
            timingProgress(timings.toMap())
            progress((remoteRows + localRows.values.flatten()).distinctBy { it.key })
        }
        val remoteJob = if (remote.isNotEmpty()) launch {
            try {
                val result = api.search(word, remote, filter,
                    timingProgress = { rows -> synchronized(lock) { timings.putAll(rows); publish() } },
                    progress = { rows -> synchronized(lock) { remoteRows = rows; publish() } })
                synchronized(lock) {
                    remoteRows = result.videos; timings.putAll(result.timings)
                    failures.addAll(result.failures); incomplete = result.incomplete; publish()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                synchronized(lock) {
                    incomplete = true
                    failures.addAll(remote.map { json("sourceKey" to it.value("key"), "error" to "OpenCT 连接失败") })
                    publish()
                }
            }
        } else null
        // Shared concurrency cap and per-call timeout. Each endpoint fails in isolation.
        local.chunked(8).forEach { batch ->
            batch.map { source -> async {
                val start = android.os.SystemClock.elapsedRealtime()
                val key = source.value("key")
                try {
                    val rows = withTimeout(15_000L) { vod.browse(source, 1, word, filter).videos }
                    val elapsed = android.os.SystemClock.elapsedRealtime() - start
                    synchronized(lock) {
                        localRows[key] = rows; timings[key] = CtSourceTiming(elapsed, elapsed, true, rows.size); publish()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException && e !is TimeoutCancellationException) throw e
                    val elapsed = android.os.SystemClock.elapsedRealtime() - start
                    synchronized(lock) {
                        failures.add(json("sourceKey" to key, "error" to "接口暂不可用"))
                        timings[key] = CtSourceTiming(elapsed, elapsed, false, 0); publish()
                    }
                }
            } }.awaitAll()
        }
        remoteJob?.join()
        synchronized(lock) { CtSearch((remoteRows + localRows.values.flatten()).distinctBy { it.key }, failures.toList(), incomplete, timings.toMap()) }
    }
    private fun searchSources(all: List<JSONObject>, only: String? = null): List<JSONObject> {
        val filterAdult = setting("filterAdult", false)
        val enabled = all.filter { enabled(it) && (only == null || it.value("key") == only) &&
            !(filterAdult && CtVodSources.isAdultSource(it)) }
        // A temporary quarantine must never turn every future search into a permanent empty page.
        val mac = enabled.filter { it.value("key") != CT_BILI_SOURCE }
        val available = mac.filter { !quarantined(it.value("key")) }.ifEmpty { mac }
        return available + enabled.filter { it.value("key") == CT_BILI_SOURCE }
    }
    fun cancelSearch() {
        searchSequence++; searchJob?.cancel(); searchJob = null
        _state.update { it.copy(searching = false, searchMessage = if (it.videos.isEmpty()) "搜索已暂停" else "搜索已暂停，已返回的结果保留") }
    }
    fun restoreSearchSources() { misses.clear(); quarantine.clear(); search(_state.value.query) }
    suspend fun catalogSources(video: CtVideo, progress: (List<CtVideo>) -> Unit): CtSearch {
        val gen = generation
        val selected = searchSources(sources()).filter { it.value("key") != CT_BILI_SOURCE }
        if (selected.isEmpty()) throw IOException("请先在源管理启用播放来源")
        val result = searchVod(video.title, selected, setting("filterAdult", false)) { found ->
            if (gen == generation) progress(found.filter { ctSameWork(video, it) })
        }
        ensureCurrent(gen)
        return result.copy(videos = result.videos.filter { ctSameWork(video, it) })
    }
    fun search(word: String, only: String? = null) {
        val query = word.trim().take(200)
        if (query.isEmpty()) { resetSearch(); return }
        val s = store ?: return
        if (_state.value.searching && _state.value.query == query && only == null) return
        val requestId = ++searchSequence
        searchJob?.cancel()
        val gen = generation
        s.setList("searchHistory", (listOf(query) + s.list("searchHistory")).distinct().take(20)); changed()
        _state.update { it.copy(query = query, searching = true, searched = true, videos = emptyList(),
            failures = emptyList(), searchMessage = null, timings = emptyMap()) }
        searchJob = viewModelScope.launch {
            try {
                val selected = searchSources(sources(), only)
                if (selected.isEmpty()) throw IOException("暂无已启用来源，请在源管理中开启")
                val remote = selected.filter { it.value("key") != CT_BILI_SOURCE }
                val biliSelected = selected.any { it.value("key") == CT_BILI_SOURCE }
                val filterAdult = setting("filterAdult", false)
                if (remote.isEmpty() && (!biliSelected || filterAdult)) {
                    throw IOException(if (filterAdult) "B 站目录不参与成人内容过滤，请启用其他来源或关闭过滤" else "暂无已启用来源，请在源管理中开启")
                }
                val timings = java.util.concurrent.ConcurrentHashMap<String, CtSourceTiming>()
                var remoteRows = emptyList<CtVideo>()
                var biliRows = emptyList<CtVideo>()
                var biliFailure: JSONObject? = null
                val publish = {
                    _state.update { current ->
                        if (gen == generation && requestId == searchSequence)
                            current.copy(videos = (remoteRows + biliRows).distinctBy { it.key }, timings = timings.toMap())
                        else current
                    }
                }
                val biliJob = if (biliSelected && !filterAdult) launch {
                    val started = android.os.SystemClock.elapsedRealtime()
                    try {
                        biliRows = withTimeout(35_000) { bili.searchBangumi(query) }
                            .distinctBy { it.seasonId }
                            .map { row ->
                                CtVideo(source = CT_BILI_SOURCE, id = "ss:${row.seasonId}", title = row.title,
                                    cover = row.artwork, sourceName = "哔哩哔哩",
                                    meta = listOf(row.typeName, if (row.epSize > 0) "${row.epSize} 集" else "")
                                        .filter(String::isNotBlank).joinToString(" · "),
                                    total = row.epSize, typeName = row.typeName)
                            }
                        timings[CT_BILI_SOURCE] = CtSourceTiming(
                            firstMs = android.os.SystemClock.elapsedRealtime() - started,
                            doneMs = android.os.SystemClock.elapsedRealtime() - started,
                            ok = true, rows = biliRows.size)
                        publish()
                    } catch (e: Exception) {
                        if (e is CancellationException && e !is TimeoutCancellationException) throw e
                        val elapsed = android.os.SystemClock.elapsedRealtime() - started
                        biliFailure = json("sourceKey" to CT_BILI_SOURCE, "error" to
                            (if (e is TimeoutCancellationException) "B 站目录搜索超时" else e.message ?: "B 站目录搜索失败"))
                        timings[CT_BILI_SOURCE] = CtSourceTiming(elapsed, elapsed, false, 0)
                        publish()
                    }
                } else null
                var result: CtSearch? = null
                var remoteError: Exception? = null
                if (remote.isNotEmpty()) {
                    for (attempt in 0..1) {
                        try {
                            result = searchVod(query, remote, filterAdult, progress = { found ->
                                viewModelScope.launch {
                                    if (gen == generation && requestId == searchSequence && _state.value.searching) { remoteRows = found; publish() }
                                }
                            }, timingProgress = { found ->
                                viewModelScope.launch {
                                    if (gen == generation && requestId == searchSequence && _state.value.searching) { timings.putAll(found); publish() }
                                }
                            })
                            break
                        } catch (e: CancellationException) { throw e }
                        catch (e: IOException) {
                            if (attempt == 1) remoteError = e else delay(600)
                        }
                    }
                }
                biliJob?.join()
                ensureCurrent(gen)
                if (requestId != searchSequence) return@launch
                val completed = result
                if (completed != null) {
                    completed.timings.forEach { (key, value) -> timings[key] = value }
                    run {
                        val remoteKeys = remote.filter { !completed.incomplete || it.optBoolean("localVod") }
                            .map { it.value("key") }.toSet()
                        completed.failures.distinctBy { it.value("sourceKey") }
                            .filter { it.value("sourceKey") in remoteKeys }
                            .forEach { failure ->
                                val key = failure.value("sourceKey")
                                misses[key] = (misses[key] ?: 0) + 1
                                if ((misses[key] ?: 0) >= 3) quarantine[key] = System.currentTimeMillis() + 600_000
                            }
                        remote.filter { src -> src.value("key") in remoteKeys && completed.failures.none { it.value("sourceKey") == src.value("key") } }
                            .forEach { misses.remove(it.value("key")); quarantine.remove(it.value("key")) }
                    }
                }
                if (completed != null) remoteRows = completed.videos
                val transportFailures = if (remoteError != null) remote.map { src ->
                    val key = src.value("key")
                    timings[key] = (timings[key] ?: CtSourceTiming()).copy(ok = false)
                    json("sourceKey" to key, "error" to "来源连接失败")
                } else emptyList()
                val failures = (completed?.failures.orEmpty() + transportFailures + listOfNotNull(biliFailure))
                    .distinctBy { it.value("sourceKey") }
                val message = when {
                    completed?.incomplete == true -> "部分来源连接中断，已保留返回结果，可重试补全"
                    remoteError != null -> "部分来源连接失败，已保留返回结果，可重试补全"
                    biliSelected && filterAdult -> "已跳过 B 站目录：成人内容过滤不覆盖 B 站目录"
                    remote.isEmpty() && biliRows.isEmpty() && biliFailure != null -> biliFailure?.value("error") ?: "B 站目录搜索失败"
                    else -> null
                }
                _state.update { current -> if (gen == generation && requestId == searchSequence) current.copy(
                    videos = (remoteRows + biliRows).distinctBy { it.key }, failures = failures,
                    timings = timings.toMap(), searchMessage = message) else current }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _state.update { current -> if (gen == generation && requestId == searchSequence) current.copy(searchMessage = e.message ?: "搜索失败，请重试") else current }
            } finally {
                _state.update { current -> if (gen == generation && requestId == searchSequence) current.copy(searching = false) else current }
            }
        }
    }

    fun resetSearch() {
        searchSequence++; searchJob?.cancel(); searchJob = null
        _state.update { it.copy(query = "", searching = false, searched = false, videos = emptyList(),
            failures = emptyList(), searchMessage = null, timings = emptyMap()) }
    }

    fun removeSearchHistory(query: String) {
        val s = store ?: return
        s.setList("searchHistory", s.list("searchHistory").filter { it != query }); changed()
    }

    fun clearSearchHistory() { store?.setList("searchHistory", emptyList()); changed() }
    suspend fun detail(video: CtVideo): CtDetail {
        val gen = generation
        if (video.source == CT_BILI_SOURCE) {
            val seasonId = video.id.removePrefix("ss:").toIntOrNull()?.takeIf { it > 0 }
                ?: throw IOException("番剧标识无效")
            val episodes = bili.detailEpisodes(seasonId)
            ensureCurrent(gen)
            return CtDetail(restoreSubject(video).copy(total = episodes.size), episodes, video.summary)
        }
        val src = (sources() + builtInVod + store?.map("customVod").orEmpty()).firstOrNull { it.value("key") == video.source } ?: throw IOException("这个点播源已不可用，可按片名搜索其它来源")
        if (setting("filterAdult", false) && (CtVodSources.isAdultSource(src) || CtVodSources.isAdultText(video.typeName)))
            throw IOException("该内容已被成人内容过滤")
        val detail = if (src.optBoolean("localVod")) vod.detail(restoreSubject(video), src, setting("filterAdult", false)) else api.detail(restoreSubject(video), src)
        ensureCurrent(gen)
        rememberSubject(detail.video)
        return detail
    }
    suspend fun biliEpisodes(seasonId: Int): List<CtBiliPart> = bili.episodes(seasonId)
    fun testSources(sources: List<JSONObject>) {
        if (healthJob?.isActive == true) return
        val gen = generation
        val testable = sources.filter { it.value("key") != CT_BILI_SOURCE }
        _state.update { it.copy(sourceHealth = it.sourceHealth + testable.associate { src -> src.value("key") to "等待检测" }) }
        healthJob = viewModelScope.launch {
            testable.chunked(4).forEach { group ->
                group.map { source -> async {
                    val key = source.value("key")
                    _state.update { it.copy(sourceHealth = it.sourceHealth + (key to "检测中")) }
                    val text = try {
                        val start = android.os.SystemClock.elapsedRealtime()
                        val ok = if (source.optBoolean("localVod")) { vod.test(source); true }
                            else withTimeout(15_000) { api.call("/api/source/test", body = json("url" to source.value("url"))).optBoolean("ok") }
                        if (ok) { quarantine.remove(key); misses.remove(key); "可用 · ${android.os.SystemClock.elapsedRealtime() - start} ms" }
                        else "暂不可用"
                    } catch (_: TimeoutCancellationException) { "检测超时" } catch (e: CancellationException) { throw e } catch (_: Exception) { "检测失败" }
                    if (gen == generation) _state.update { it.copy(sourceHealth = it.sourceHealth + (key to text)) }
                } }.awaitAll()
            }
        }
    }
    fun addLive(name: String, url: String) {
        val parsed = url.trim().toHttpUrlOrNull()
        require(parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty()) { "请输入有效的 HTTP 或 HTTPS 地址" }
        val s = store ?: return
        require(liveSources().none { it.value("url") == url.trim() }) { "该直播源已存在" }
        val id = "ls${System.currentTimeMillis().toString(36)}"
        s.put("live", id, json("id" to id, "name" to name.trim().ifBlank { parsed.host }, "url" to url.trim())); changed()
    }
    private fun ensureCurrent(gen: Long) { if (gen != generation) throw CancellationException() }
}
