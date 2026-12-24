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
    private val presetVod by lazy { CtSourceCatalog.preset(app, "nltv-vod-sources.json") }
    val presetLive by lazy { CtSourceCatalog.preset(app, "nltv-live-sources.json") }
    private var gatewaySources: List<JSONObject> = emptyList()
    private var gatewayLoadedAt: Long = 0L
    private fun localVod(): List<JSONObject> = presetVod + store?.map("customVod").orEmpty()
    private fun allVod(): List<JSONObject> = CtSourceCatalog.merge(gatewaySources, localVod())
    fun liveSources(): List<JSONObject> = (store?.map("live").orEmpty() + presetLive).distinctBy { it.value("url") }
    fun importVod(raw: String): Int {
        val rows = CtSourceCatalog.parse(raw)
        val s = store ?: return 0
        val known = allVod().mapNotNull { CtSourceCatalog.canonical(it.value("url")) }.toMutableSet()
        var count = 0
        rows.forEach { row ->
            val url = CtSourceCatalog.canonical(row.value("url")) ?: return@forEach
            if (known.add(url)) { s.put("customVod", row.value("key"), row); count++ }
        }
        _state.update { it.copy(sources = allVod()) }; changed()
        return count
    }
    fun removeVod(key: String) {
        store?.put("customVod", key, null)
        _state.update { it.copy(sources = allVod()) }; changed()
    }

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
    fun changed() { _state.update { it.copy(revision = it.revision + 1, sources = allVod()) } }
    fun message(value: String?) { _state.update { it.copy(message = value) } }
    fun setting(name: String, default: Boolean) = store?.setting(name, default) ?: default
    fun setSetting(name: String, value: Boolean) { store?.setSetting(name, value); if (name == "autoplayNext") videoAutoplay?.invoke(value); changed() }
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
    suspend fun sources(): List<JSONObject> {
        if (gatewayLoadedAt > 0 && System.currentTimeMillis() - gatewayLoadedAt < 60_000L) return allVod()
        if (gatewaySources.isNotEmpty()) return allVod()
        val gen = generation
        var biliNotice: String? = null
        val sources = coroutineScope {
            val catalog = async {
                try { withTimeout(15_000) {
                    val caps = bili.capabilities()
                    caps.optBoolean("catalog", false)
                } }
                catch (e: TimeoutCancellationException) { biliNotice = "B 站目录连接超时，请稍后重试"; false }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { biliNotice = "B 站目录暂时不可用"; false }
            }
            val remote = try { api.call("/api/status").optJSONArray("defaultSources")?.objects().orEmpty() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { emptyList() }
            val available = catalog.await()
            if (!available && biliNotice == null) biliNotice = "B 站目录尚未启用"
            (remote + if (available) listOf(json("key" to CT_BILI_SOURCE, "name" to "哔哩哔哩",
                "sourceName" to "哔哩哔哩", "description" to "番剧目录 · 本机直连", "url" to "")) else emptyList())
                .distinctBy { it.value("key") }
        }
        if (gen != generation) throw CancellationException()
        gatewaySources = sources
        gatewayLoadedAt = System.currentTimeMillis()
        val merged = allVod()
        _state.update { it.copy(sources = merged, biliNotice = biliNotice) }
        return merged
    }
    fun enabled(source: JSONObject): Boolean {
        val key = source.value("key")
        if (key in store?.list("disabledSources").orEmpty()) return false
        if (key in store?.list("enabledSources").orEmpty()) return true
        return source.optBoolean("defaultEnabled", true)
    }
    fun quarantined(key: String) = (quarantine[key] ?: 0L) > System.currentTimeMillis()
    fun toggleSource(key: String) {
        val s = store ?: return
        val source = allVod().firstOrNull { it.value("key") == key } ?: return
        val off = s.list("disabledSources").toMutableSet()
        val on = s.list("enabledSources").toMutableSet()
        if (enabled(source)) { off.add(key); on.remove(key) }
        else { off.remove(key); on.add(key) }
        s.setList("disabledSources", off.toList()); s.setList("enabledSources", on.toList()); changed()
    }
    private fun searchSources(all: List<JSONObject>, only: String? = null): List<JSONObject> {
        val enabled = all.filter { enabled(it) && (only == null || it.value("key") == only) }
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
        val result = api.search(video.title, selected, setting("filterAdult", false)) { found ->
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
                            result = api.search(query, remote, filterAdult, progress = { found ->
                                viewModelScope.launch {
                                    if (gen == generation && requestId == searchSequence) { remoteRows = found; publish() }
                                }
                            }, timingProgress = { found ->
                                viewModelScope.launch {
                                    if (gen == generation && requestId == searchSequence) { timings.putAll(found); publish() }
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
                    if (!completed.incomplete) {
                        val remoteKeys = remote.map { it.value("key") }.toSet()
                        completed.failures.distinctBy { it.value("sourceKey") }
                            .filter { it.value("sourceKey") in remoteKeys }
                            .forEach { failure ->
                                val key = failure.value("sourceKey")
                                misses[key] = (misses[key] ?: 0) + 1
                                if ((misses[key] ?: 0) >= 3) quarantine[key] = System.currentTimeMillis() + 600_000
                            }
                        remote.filter { src -> completed.failures.none { it.value("sourceKey") == src.value("key") } }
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
        val src = (sources() + localVod()).firstOrNull { it.value("key") == video.source } ?: throw IOException("这个点播源已不可用，可按片名搜索其它来源")
        val detail = api.detail(restoreSubject(video), src)
        ensureCurrent(gen)
        rememberSubject(detail.video)
        return detail
    }
    suspend fun biliEpisodes(seasonId: Int): List<CtBiliPart> = bili.episodes(seasonId)
    fun testSources(sources: List<JSONObject>) {
        if (healthJob?.isActive == true) return
        val gen = generation
        healthJob = viewModelScope.launch {
            sources.filter { it.value("key") != CT_BILI_SOURCE }.chunked(4).forEach { group ->
                group.map { source -> async {
                    val key = source.value("key")
                    val text = try {
                        val result = api.testSource(source)
                        if (result.optBoolean("ok")) { quarantine.remove(key); misses.remove(key); "可用 · ${result.optLong("ms")} ms" }
                        else "暂不可用"
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { "检测失败" }
                    if (gen == generation) _state.update { it.copy(sourceHealth = it.sourceHealth + (key to text)) }
                } }.awaitAll()
            }
        }
    }
    fun addLive(name: String, url: String) {
        val parsed = url.trim().toHttpUrlOrNull()
        require(parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty()) { "请输入有效的 HTTP 或 HTTPS 地址" }
        val s = store ?: return
        require(s.map("live").none { it.value("url") == url.trim() }) { "该直播源已存在" }
        val id = "ls${System.currentTimeMillis().toString(36)}"
        s.put("live", id, json("id" to id, "name" to name.trim().ifBlank { parsed.host }, "url" to url.trim())); changed()
    }
    private fun ensureCurrent(gen: Long) { if (gen != generation) throw CancellationException() }
}
