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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

// Dedicated on-device scope; never reuse a Current user ID.
internal const val NLTV_LOCAL_OWNER = Long.MAX_VALUE
internal const val NLTV_PRIVATE_OWNER = Long.MAX_VALUE - 2

internal data class CtState(
    val owner: Long = NLTV_LOCAL_OWNER, val revision: Long = 0, val sources: List<JSONObject> = emptyList(),
    val videos: List<CtVideo> = emptyList(), val searching: Boolean = false, val searched: Boolean = false,
    val query: String = "", val searchMessage: String? = null, val failures: List<JSONObject> = emptyList(),
    val message: String? = null,
    val biliNotice: String? = null, val sourceHealth: Map<String, String> = emptyMap(),
    val timings: Map<String, CtSourceTiming> = emptyMap(),
    val sourceLatencyMs: Map<String, Long> = emptyMap(),
    val networkEpoch: Long = 0, val vpnActive: Boolean = false,
    val biliLocalConnected: Boolean = false, val biliLocalName: String = "",
    val biliLocalVip: Boolean = false, val biliLocalVipLabel: String = ""
)

internal class OpenCtViewModel(app: Application, val privateSpace: Boolean = false) : AndroidViewModel(app) {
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
    private val network = (app as EngineApplication).sourceNetwork
    private val owner = if (privateSpace) NLTV_PRIVATE_OWNER else NLTV_LOCAL_OWNER
    private val _state = MutableStateFlow(CtState(owner = owner))
    val state = _state.asStateFlow()
    val store: OpenCtStore? = OpenCtStore(app, owner)
    private val generation = 0L
    @Volatile private var searchSequence = 0L
    private var searchJob: Job? = null
    private var healthJob: Job? = null
    private val probeQueue = linkedMapOf<String, JSONObject>()
    private val probing = mutableSetOf<String>()
    private val probeAt = mutableMapOf<String, Long>()
    private val misses = mutableMapOf<String, Int>()
    private val quarantine = mutableMapOf<String, Long>()
    var videoPause: (() -> Unit)? = null
    var videoStop: (() -> Unit)? = null
    var videoAutoplay: ((Boolean) -> Unit)? = null
    // This cache is per ViewModel/space; no search-history write or search-page state change.
    private data class SourceMatch(val at: Long, val videos: List<CtVideo>, val timings: Map<String, CtSourceTiming>)
    private val sourceMatches = object : LinkedHashMap<String, SourceMatch>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SourceMatch>?) = size > 24
    }
    private fun sourceMatchKey(video: CtVideo) = ctTitleKey(video.title) + "|" + video.year
    private var sourceMatchGeneration = 0L
    private fun clearSourceMatches() { sourceMatchGeneration++; sourceMatches.clear() }

    suspend fun alternativeSources(video: CtVideo, force: Boolean = false, progress: (List<CtVideo>) -> Unit): CtSearch {
        requireSpaceAccess()
        sources()
        requireSpaceAccess()
        val before = state.value
        val active = before.sources.filter(::effectiveSource).map { it.value("key") }.toSet()
        fun matches(rows: List<CtVideo>) = rows.filter {
            it.source != video.source && it.source in active && playbackSource(it.source) &&
                visibleVideo(it) && ctSwitchSameWork(video, it)
        }.distinctBy { it.key }.map { restoreSubject(it, video) }
        val existing = matches(before.videos)
        progress(existing)
        val cached = sourceMatches[sourceMatchKey(video)]?.takeIf {
            android.os.SystemClock.elapsedRealtime() - it.at < 600_000L
        }
        val known = matches(cached?.videos.orEmpty() + existing)
        if (!force && known.isNotEmpty()) {
            progress(known)
            return CtSearch(known, emptyList(), timings = cached?.timings.orEmpty() + before.timings)
        }
        if (!force && before.searched && !before.searching &&
            ctTitleKey(before.query) == ctTitleKey(video.title) && before.failures.isEmpty() &&
            before.searchMessage == null) {
            return CtSearch(existing, emptyList(), timings = before.timings)
        }
        val found = catalogSources(video) { rows -> progress(matches(existing + rows)) }
        requireSpaceAccess()
        if (before.networkEpoch != state.value.networkEpoch) throw CancellationException("网络已切换")
        return found.copy(videos = matches(existing + found.videos))
    }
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
        _state.update { it.copy(vpnActive = network.state.value.vpn) }
        viewModelScope.launch {
            var prior = network.state.value
            network.state.collect { current ->
                if (current != prior) {
                    prior = current
                    // Cancel old-network probes; their latency and success are not reusable.
                    healthJob?.cancelAndJoin(); healthJob = null
                    probeQueue.clear(); probing.clear(); probeAt.clear(); misses.clear(); quarantine.clear()
                    sourceSelectionChanged()
                    _state.update { it.copy(networkEpoch = it.networkEpoch + 1, vpnActive = current.vpn,
                        sourceHealth = emptyMap(), sourceLatencyMs = emptyMap()) }
                }
            }
        }
        if (!privateSpace) {
            biliAccountStore = OpenCtBiliAccountStore(app, owner)
            reloadLocalBiliAccountFromVault()
        }
        viewModelScope.launch {
            var previous = CtPrivacySession.state.value
            CtPrivacySession.state.collect { grant ->
                if (privateSpace && !grant.open) {
                    resetSearch(); healthJob?.cancel(); probeQueue.clear(); probing.clear(); probeAt.clear(); videoStop?.invoke(); clearSourceMatches()
                    _state.update { state -> state.copy(sources = emptyList(), sourceHealth = emptyMap(),
                        sourceLatencyMs = emptyMap(), timings = emptyMap(), message = null) }
                } else if (!privateSpace && previous.filterRelaxed != grant.filterRelaxed) {
                    if (!grant.filterRelaxed) videoStop?.invoke()
                    sourceSelectionChanged()
                }
                previous = grant
            }
        }
    }
    fun columns(page: String): Int = store?.columns(page) ?: 3
    fun setColumns(page: String, count: Int) { store?.setColumns(page, count); changed() }
    fun privateOpened() {
        if (privateSpace) {
            store?.finishPrivateSession()
            store?.markPrivateOpen()
        }
    }
    fun privateClosed() {
        if (!privateSpace) return
        // Close grant first; late Media3 checkpoints cannot restore wiped history.
        try { videoStop?.invoke() }
        finally { store?.finishPrivateSession(); changed() }
    }
    fun changed() { _state.update { it.copy(revision = it.revision + 1) } }
    fun message(value: String?) { _state.update { it.copy(message = value) } }
    fun setting(name: String, default: Boolean): Boolean =
        if (name == "filterAdult") !privateSpace && !CtPrivacySession.state.value.filterRelaxed
        else store?.setting(name, default) ?: default
    fun setSetting(name: String, value: Boolean) {
        // Imports and old preferences cannot grant permission to relax the filter.
        if (name == "filterAdult") {
            if (value && !privateSpace) CtPrivacySession.enableFilter()
            return
        }
        try { store?.setSetting(name, value) }
        catch (_: Exception) { message("无法保存设置，请检查设备存储"); return }
        if (name == "autoplayNext") videoAutoplay?.invoke(value)
        changed()
    }
    private fun inSpace(source: JSONObject): Boolean {
        val endpoint = CtVodSources.canonical(source.value("url"))
        val marked = source.optBoolean("isAdult") ||
            CtVodClient.isAdultLabel(source.value("name") + " " + source.value("sourceName") + " " + source.value("contentGroup")) ||
            (endpoint != null && endpoint in bundledAdultEndpoints)
        return marked == privateSpace
    }
    private fun requireSpaceAccess() {
        if (privateSpace && !CtPrivacySession.state.value.open) throw IOException("隐私空间已锁定")
    }
    fun visibleVideo(video: CtVideo): Boolean {
        if (privateSpace && !CtPrivacySession.state.value.open) return false
        if (!privateSpace && setting("filterAdult", true) && CtVodClient.isAdultLabel(video.typeName)) return false
        if (video.source == "__live__" || video.isCatalog) return !privateSpace
        val source = (state.value.sources + builtInVod + remoteSources + store?.map("customVod").orEmpty())
            .firstOrNull { it.value("key") == video.source }
        return source?.let(::inSpace) ?: (!privateSpace && !CtVodClient.isAdultLabel(video.sourceName))
    }
    fun toggleFavorite(video: CtVideo) {
        if (!visibleVideo(video)) return
        val s = store ?: return
        s.put("favorites", video.key, if (s.entry("favorites", video.key) == null) restoreSubject(video).toJson() else null)
        changed()
    }
    fun remove(kind: String, key: String) { store?.put(kind, key, null); changed() }
    fun clear(kind: String) { if (kind == "searchHistory") clearSearchHistory() else { store?.clear(kind); changed() } }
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
        if (video.source == "__live__" || position < 0 || (!privateSpace && !visibleVideo(video)) ||
            (privateSpace && !CtPrivacySession.state.value.open && setting("clearWatchOnExit", false))) return
        store?.put("watch", video.key, restoreSubject(video).toJson().put("index", index)
            .put("position", position / 1000).put("duration", duration.coerceAtLeast(0) / 1000))
        changed()
    }
    val vod = CtVodClient()
    private val builtInVod by lazy { CtVodSources.builtIn(getApplication<Application>()) }
    private val bundledAdultEndpoints by lazy {
        builtInVod.filter { it.optBoolean("isAdult") }.mapNotNull { CtVodSources.canonical(it.value("url")) }.toSet()
    }
    private var legacySpaceMigrated = false

    private fun migrateLegacySpace() {
        if (privateSpace || legacySpaceMigrated) return
        val publicStore = store ?: return
        val marked = (builtInVod + publicStore.map("customVod") + remoteSources)
            .filterNot(::inSpace).flatMap(::ctSourceKeys).toSet()
        try {
            publicStore.moveMarkedTo(OpenCtStore(getApplication<Application>(), NLTV_PRIVATE_OWNER), marked)
            legacySpaceMigrated = true
        } catch (_: Exception) {
            message("旧记录隔离迁移未完成；原数据已保留，下次刷新重试")
        }
    }
    private val builtInLive by lazy { CtVodSources.live(getApplication<Application>()) }
    private val sourceLock = Mutex()
    private var remoteSources = emptyList<JSONObject>()
    private var remoteAttempt = 0L

    /** Merge by canonical endpoint, retaining existing remote keys for saved history and favorites. */
    private fun mergedSources(): List<JSONObject> {
        val local = (builtInVod + store?.map("customVod").orEmpty())
            .distinctBy { CtVodSources.canonical(it.value("url")) }
        val localByUrl = local.associateBy { CtVodSources.canonical(it.value("url")) }
        val remote = remoteSources.map { old ->
            localByUrl[CtVodSources.canonical(old.value("url"))]?.let { bundled ->
                JSONObject(bundled.toString()).put("key", old.value("key"))
                    .put("name", old.value("name").ifBlank { bundled.value("name") })
                    .put("defaultEnabled", old.optBoolean("defaultEnabled", true) && !bundled.optBoolean("isAdult") && !old.optBoolean("isAdult"))
                    .put("isAdult", bundled.optBoolean("isAdult") || old.optBoolean("isAdult"))
                    .put("requiresVpn", bundled.optBoolean("requiresVpn") || old.optBoolean("requiresVpn"))
            } ?: old
        }
        val known = remote.mapNotNull { CtVodSources.canonical(it.value("url")) }.toSet()
        return (remote + local.filter { CtVodSources.canonical(it.value("url")) !in known })
            .distinctBy { it.value("key") }.filter(::inSpace)
    }

    fun refreshLocalSources() {
        if (privateSpace && !CtPrivacySession.state.value.open) return
        migrateLegacySpace()
        _state.update { it.copy(sources = mergedSources(), revision = it.revision + 1) }
    }
    suspend fun sources(): List<JSONObject> = sourceLock.withLock {
        requireSpaceAccess()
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
                    if (privateSpace) return@async false
                    try { withTimeout(8000) { bili.capabilities().optBoolean("catalog", false) } }
                    catch (_: TimeoutCancellationException) { false }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { false }
                }
                val available = catalog.await()
                remoteSources = server.await().filter { it.value("key").isNotBlank() } + if (available) listOf(json("key" to CT_BILI_SOURCE,
                    "name" to "哔哩哔哩", "sourceName" to "哔哩哔哩", "description" to "番剧目录 · 本机直连", "url" to ""))
                    else emptyList()
                _state.update { it.copy(biliNotice = if (privateSpace || available) null else "B 站目录暂不可用，可继续使用本地点播源") }
            }
        }
        requireSpaceAccess()
        mergedSources().also { rows -> _state.update { it.copy(sources = rows) } }
    }
    fun enabled(source: JSONObject): Boolean =
        inSpace(source) && (store?.sourceSelection() ?: CtSourceSelection()).isEnabled(source)

    fun sourceRoute(source: JSONObject): String =
        store?.sourceRoute(source.value("key"))?.takeIf { it in CtRoutePolicy.options }
            ?: if (source.optBoolean("requiresVpn")) "vpn" else "auto"
    fun routeAllowed(source: JSONObject): Boolean = CtRoutePolicy.allowed(sourceRoute(source), network.state.value.vpn)
    fun routeLabel(key: String): String {
        val snapshot = state.value
        val source = snapshot.sources.firstOrNull { it.value("key") == key } ?: return "自动检测"
        return when (sourceRoute(source)) {
            "vpn" -> "需要 VPN"
            "direct" -> "无需 VPN"
            else -> if (key !in snapshot.sourceLatencyMs) "自动检测"
                else if (snapshot.vpnActive) "VPN 下可用"
                else "无 VPN 实测可用"
        }
    }
    fun setSourceRoute(key: String, route: String) {
        if ((privateSpace && !CtPrivacySession.state.value.open) || route !in CtRoutePolicy.options) return
        store?.setSourceRoute(key, route)
        probeAt.remove(key)
        _state.update { it.copy(sourceHealth = it.sourceHealth - key, sourceLatencyMs = it.sourceLatencyMs - key) }
        sourceSelectionChanged()
    }
    // Successful local requests prove reachability on the current path; server-only search
    // success is not proof of local access. Unknown routes are tested, not guessed from domains.
    fun verifiedSearchSource(key: String): Boolean {
        if (!playbackSource(key)) return false
        val snapshot = state.value
        if (snapshot.vpnActive || key == CT_BILI_SOURCE) return true
        val source = snapshot.sources.firstOrNull { it.value("key") == key } ?: return false
        return key in snapshot.sourceLatencyMs ||
            (source.optBoolean("localVod") && snapshot.timings[key]?.ok == true)
    }
    internal fun effectiveSource(source: JSONObject): Boolean = (!privateSpace || CtPrivacySession.state.value.open) && enabled(source) && routeAllowed(source) &&
        !(setting("filterAdult", false) && (source.optBoolean("isAdult") || source.value("key") == CT_BILI_SOURCE))

    fun quarantined(key: String) = (quarantine[key] ?: 0L) > System.currentTimeMillis()

    private fun sourceSelectionChanged() {
        clearSourceMatches()
        // An in-flight search must not republish results from a newly disabled source.
        searchSequence++; searchJob?.cancel(); searchJob = null
        _state.update { it.copy(revision = it.revision + 1, searching = false,
            videos = emptyList(), failures = emptyList(), timings = emptyMap(),
            searchMessage = if (it.query.isNotBlank()) "播放源设置已更新，请重新搜索" else null) }
    }

    fun toggleSource(key: String) {
        val source = _state.value.sources.firstOrNull { it.value("key") == key } ?: return
        setSourceEnabled(key, !enabled(source))
    }
    fun setSourceEnabled(key: String, on: Boolean) {
        if (privateSpace && !CtPrivacySession.state.value.open) return
        val s = store ?: return
        val source = _state.value.sources.firstOrNull { it.value("key") == key && inSpace(it) } ?: return
        if (enabled(source) == on) return
        s.setSourceSelection(s.sourceSelection().withSources(listOf(source), on))
        if (on) { misses.remove(key); quarantine.remove(key) }
        sourceSelectionChanged()
    }

    fun bulkSources(action: CtSourceBulk) {
        if (privateSpace && !CtPrivacySession.state.value.open) return
        val s = store ?: return
        // Include bundled and imported rows even if remote discovery is still running.
        val all = mergedSources()
        if (action !in listOf(CtSourceBulk.ENABLE_ALL, CtSourceBulk.DISABLE_ALL)) return
        val selection = s.sourceSelection().bulk(all, action)
        s.setSourceSelection(selection)
        if (action == CtSourceBulk.ENABLE_ALL) { misses.clear(); quarantine.clear() }
        sourceSelectionChanged()
    }
    fun enableAllSources() = bulkSources(CtSourceBulk.ENABLE_ALL)
    fun importVod(raw: String): Int {
        val s = store ?: return 0
        requireSpaceAccess()
        val imported = CtVodSources.import(raw)
        val rows = if (privateSpace) imported.map { it.put("isAdult", true).put("defaultEnabled", false).put("contentGroup", "成人内容") }
            else imported.filterNot { it.optBoolean("isAdult") }
        val saved = s.map("customVod")
        val existing = (builtInVod + remoteSources + mergedSources()).mapNotNull { CtVodSources.canonical(it.value("url")) }.toSet()
        val fresh = rows.filterNot { CtVodSources.canonical(it.value("url")) in existing }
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
        val local = sources.filter { it.optBoolean("localVod") && !(filter && it.optBoolean("isAdult")) }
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
        val enabled = all.filter { effectiveSource(it) && (only == null || it.value("key") == only) }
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
        val matchGen = sourceMatchGeneration
        val selected = searchSources(sources()).filter { it.value("key") != CT_BILI_SOURCE }
        if (selected.isEmpty()) throw IOException("请先在源管理启用播放来源")
        val result = searchVod(video.title, selected, setting("filterAdult", false)) { found ->
            if (gen == generation) progress(found.filter { row -> ctSameWork(video, row) &&
                selected.any { it.value("key") == row.source && effectiveSource(it) } &&
                !(setting("filterAdult", false) && CtVodClient.isAdultLabel(row.typeName)) })
        }
        ensureCurrent(gen)
        val matched = result.copy(videos = result.videos.filter { row -> ctSameWork(video, row) &&
            selected.any { it.value("key") == row.source && effectiveSource(it) } &&
            !(setting("filterAdult", false) && CtVodClient.isAdultLabel(row.typeName)) })
        if (matchGen == sourceMatchGeneration && matched.videos.isNotEmpty() && (!privateSpace || CtPrivacySession.state.value.open))
            sourceMatches[sourceMatchKey(video)] = SourceMatch(android.os.SystemClock.elapsedRealtime(), matched.videos, matched.timings)
        return matched
    }
    fun search(word: String, only: String? = null) {
        if (privateSpace && !CtPrivacySession.state.value.open) return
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
        requireSpaceAccess()
        if (!visibleVideo(video)) throw IOException("该内容不属于当前空间或已被过滤")
        val gen = generation
        if (video.source == CT_BILI_SOURCE) {
            val source = json("key" to CT_BILI_SOURCE)
            if (!effectiveSource(source)) throw IOException("该来源已禁用或被内容过滤")
            val seasonId = video.id.removePrefix("ss:").toIntOrNull()?.takeIf { it > 0 }
                ?: throw IOException("番剧标识无效")
            val episodes = bili.detailEpisodes(seasonId)
            ensureCurrent(gen)
            if (!effectiveSource(source)) throw IOException("该来源已禁用或被内容过滤")
            return CtDetail(restoreSubject(video).copy(total = episodes.size), episodes, video.summary)
        }
        val src = (sources() + builtInVod + store?.map("customVod").orEmpty()).firstOrNull { it.value("key") == video.source } ?: throw IOException("这个点播源已不可用，可按片名搜索其它来源")
        if (!effectiveSource(src)) throw IOException("该来源已禁用或被内容过滤，请在源管理中调整")
        val detail = if (src.optBoolean("localVod")) vod.detail(restoreSubject(video), src, setting("filterAdult", false)) else api.detail(restoreSubject(video), src)
        if (!effectiveSource(src) || (setting("filterAdult", false) && CtVodClient.isAdultLabel(detail.video.typeName)))
            throw IOException("该来源已禁用或被内容过滤")
        ensureCurrent(gen)
        rememberSubject(detail.video)
        return detail
    }
    suspend fun biliEpisodes(seasonId: Int): List<CtBiliPart> = bili.episodes(seasonId)
    /**
     * Monotonic elapsed time for a real, parsed HTTP(S) API request.
     * HTTP-only catalogs are measured through the existing HTTPS proxy and labeled as such.
     * Bilibili measures its real directory request, not media-CDN latency; unsupported endpoints have no value.
     */
    fun testSources(sources: List<JSONObject>, force: Boolean = true) {
        if (privateSpace && !CtPrivacySession.state.value.open) return
        val now = android.os.SystemClock.elapsedRealtime()
        val current = _state.value.sources.associateBy { it.value("key") }
        val queued = sources.mapNotNull { current[it.value("key")] }.filter { source ->
            val key = source.value("key")
            inSpace(source) && routeAllowed(source) && key !in probing && key !in probeQueue &&
                (force || now - (probeAt[key] ?: -300_001L) >= 300_000L)
        }
        queued.forEach { probeQueue[it.value("key")] = it }
        if (queued.isNotEmpty()) _state.update { state ->
            val keys = queued.map { it.value("key") }.toSet()
            state.copy(sourceHealth = state.sourceHealth + keys.filterNot { it in state.sourceLatencyMs }.associateWith { "等待检测" })
        }
        if (healthJob?.isActive == true || probeQueue.isEmpty()) return
        healthJob = viewModelScope.launch {
            try {
                while (probeQueue.isNotEmpty()) {
                    val group = probeQueue.entries.take(6).map { it.key to it.value }
                    group.forEach { (key, _) -> probeQueue.remove(key); probing.add(key) }
                    group.map { (key, source) -> async {
                        _state.update { if (key in it.sourceLatencyMs) it else it.copy(sourceHealth = it.sourceHealth + (key to "检测中")) }
                        var elapsed: Long? = null
                        val text = try {
                            val endpoint = CtVodSources.endpoint(source.value("url"))
                            if (key == CT_BILI_SOURCE) {
                                val start = android.os.SystemClock.elapsedRealtime()
                                check(withTimeout(15_000) { bili.capabilities().optBoolean("catalog", false) })
                                val duration = (android.os.SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
                                elapsed = duration
                                quarantine.remove(key); misses.remove(key)
                                "目录 · $duration ms"
                            } else if (endpoint == null) "不支持接口直测"
                            else {
                                val start = android.os.SystemClock.elapsedRealtime()
                                withTimeout(15_000) { vod.test(source) }
                                val duration = (android.os.SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
                                elapsed = duration
                                quarantine.remove(key); misses.remove(key)
                                if (endpoint.isHttps && endpoint.queryParameter("url") == null) "可用 · $duration ms" else "代理 · $duration ms"
                            }
                        } catch (_: TimeoutCancellationException) { "检测超时" }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { "检测失败" }
                        finally { probing.remove(key) }
                        probeAt[key] = android.os.SystemClock.elapsedRealtime()
                        if ((!privateSpace || CtPrivacySession.state.value.open) && routeAllowed(source)) _state.update { state ->
                            state.copy(sourceHealth = state.sourceHealth + (key to text),
                                sourceLatencyMs = elapsed?.let { state.sourceLatencyMs + (key to it) }
                                    ?: (state.sourceLatencyMs - key))
                        }
                    } }.awaitAll()
                }
            } finally { probing.clear() }
        }
    }

    fun latencyLabel(sourceKey: String): String =
        state.value.sourceHealth[sourceKey] ?: "尚未检测"

    fun playbackSource(sourceKey: String): Boolean =
        state.value.sources.any { it.value("key") == sourceKey && effectiveSource(it) }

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
