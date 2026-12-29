package com.rcst20.currentmusic.engine

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal sealed interface CtVersionGate {
    data object Checking : CtVersionGate
    data object Current : CtVersionGate
    data class Required(val remote: String, val warning: String? = null) : CtVersionGate
    data class Unavailable(val message: String) : CtVersionGate
}

internal data class CtUpdateChannel(val name: String, val url: String, val sha256: String?)
internal data class CtUpdateOffer(val notes: String, val channels: List<CtUpdateChannel>)
internal data class CtUpdateDownload(val id: Long, val filename: String, val version: String,
    val hash: String?, val status: Int = DownloadManager.STATUS_PENDING,
    val bytes: Long = 0, val total: Long = -1, val reason: Int = 0,
    val verified: Boolean = false, val error: String? = null)

/** Control files are strictly data: never execute Markdown, scripts or arbitrary intents. */
internal object CtUpdateProtocol {
    const val VERSION_URL = "https://www.nailong.link/nltv/banbenhao.md"
    const val OFFER_URL = "https://www.nailong.link/nltv/gengxindizhi.json"
    fun version(raw: String): String = CtReleaseRules.normalizeVersion(raw)
    private fun https(url: String): Boolean = url.toHttpUrlOrNull()?.let {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty()
    } == true
    fun offer(raw: String): CtUpdateOffer {
        val rows = JSONArray(raw.trim().removePrefix("\uFEFF"))
        require(rows.length() == 1) { "更新文件必须只包含当前新版本" }
        val row = rows.getJSONObject(0)
        val notes = row.getString("新版本更新内容").trim()
        val defaultHash = row.optString("sha256", "").trim().takeIf { it.isNotEmpty() && it != "null" }
        val channels = row.getJSONArray("channels")
        require(channels.length() in 1..30 && notes.isNotBlank()) { "缺少更新内容或下载渠道" }
        return CtUpdateOffer(notes.take(30_000), (0 until channels.length()).map { index ->
            val item = channels.getJSONObject(index)
            val name = item.getString("name").trim()
            val url = item.getString("url").trim()
            val hash = item.optString("sha256", "").trim().takeIf { it.isNotEmpty() && it != "null" } ?: defaultHash
            require(name.isNotBlank() && https(url)) { "下载渠道必须为有效 HTTPS 地址" }
            require(CtReleaseRules.validSha256(hash)) { "SHA-256 格式错误" }
            CtUpdateChannel(name.take(120), url, hash?.lowercase())
        })
    }
}

/** Application-wide gate and persistent DownloadManager job, independent of Activity recreation. */
internal class CtVersionUpdate(private val context: Context) {
    private val prefs = context.getSharedPreferences("nltv_version_update", Context.MODE_PRIVATE)
    private val dm get() = context.getSystemService(DownloadManager::class.java)
        ?: error("系统下载服务不可用")
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS).callTimeout(18, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val localVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    private val cachedMismatch = { prefs.getString("lastVersion", null)?.takeIf { it != localVersion } }
    private val mutable = MutableStateFlow<CtVersionGate>(cachedMismatch()?.let { CtVersionGate.Required(it) } ?: CtVersionGate.Checking)
    val gate = mutable.asStateFlow()
    val allowed get() = gate.value is CtVersionGate.Current
    private var checking: Job? = null
    private var periodic: Job? = null

    private suspend fun fetch(url: String, limit: Long): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache, no-store").build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("服务器返回 HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("服务器返回空文件")
            if (source.request(limit + 1)) throw IOException("云端文件过大")
            source.readUtf8()
        }
    }
    fun foreground(active: Boolean) {
        if (!active) { periodic?.cancel(); periodic = null; return }
        if (periodic?.isActive == true) return
        periodic = scope.launch {
            while (isActive) { checkNow(); delay(5 * 60_000L) }
        }
    }
    fun checkNow() {
        if (checking?.isActive == true) return
        checking = scope.launch {
            try {
                val remote = CtUpdateProtocol.version(fetch(CtUpdateProtocol.VERSION_URL, 4096))
                check(prefs.edit().putString("lastVersion", remote).commit()) { "无法保存版本状态" }
                mutable.value = if (CtReleaseRules.matches(localVersion, remote)) CtVersionGate.Current else CtVersionGate.Required(remote)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                val mismatch = cachedMismatch()
                // A known mismatch must never be bypassed by disconnecting the network.
                mutable.value = if (mismatch != null) CtVersionGate.Required(mismatch, "暂时无法重新检测版本")
                else if (prefs.getString("lastVersion", null) == localVersion) CtVersionGate.Current
                else CtVersionGate.Unavailable("无法确认当前版本，请检查网络后重试。")
            }
        }
    }
    suspend fun loadOffer(): CtUpdateOffer = CtUpdateProtocol.offer(fetch(CtUpdateProtocol.OFFER_URL, 256 * 1024L))

    fun savedDownload(version: String): CtUpdateDownload? {
        val id = prefs.getLong("id", -1L)
        val name = prefs.getString("filename", null) ?: return null
        if (id < 0 || prefs.getString("downloadVersion", "") != version) return null
        return CtUpdateDownload(id, name, version, prefs.getString("hash", null))
    }
    fun enqueue(version: String, channel: CtUpdateChannel): CtUpdateDownload {
        require((gate.value as? CtVersionGate.Required)?.remote == version) { "云端版本已变化，请重新检测" }
        val previous = prefs.getLong("id", -1)
        if (previous >= 0) {
            // Remove only previous app-managed pending/failed jobs; keep completed packages.
            runCatching { requireNotNull(dm.query(DownloadManager.Query().setFilterById(previous))).use {
                if (it.moveToFirst() && it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) != DownloadManager.STATUS_SUCCESSFUL)
                    dm.remove(previous)
            } }
        }
        val safe = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = "NLtv-$safe-${System.currentTimeMillis()}.apk"
        val request = DownloadManager.Request(Uri.parse(channel.url))
            .setTitle("NLtv $version").setDescription(channel.name)
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, file)
        val id = dm.enqueue(request)
        if (!prefs.edit().putLong("id", id).putString("filename", file).putString("downloadVersion", version)
                .putString("hash", channel.sha256).remove("openedId").commit()) {
            dm.remove(id); error("无法保存下载任务")
        }
        return CtUpdateDownload(id, file, version, channel.sha256)
    }
    suspend fun inspect(download: CtUpdateDownload): CtUpdateDownload = withContext(Dispatchers.IO) {
        requireNotNull(dm.query(DownloadManager.Query().setFilterById(download.id))).use { cursor ->
            if (!cursor.moveToFirst()) return@withContext download.copy(status = DownloadManager.STATUS_FAILED, error = "下载任务不存在或文件已删除")
            fun number(column: String) = cursor.getLong(cursor.getColumnIndexOrThrow(column))
            download.copy(status = number(DownloadManager.COLUMN_STATUS).toInt(),
                bytes = number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
                total = number(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
                reason = number(DownloadManager.COLUMN_REASON).toInt())
        }
    }
    fun uri(download: CtUpdateDownload): Uri? = dm.getUriForDownloadedFile(download.id)
    suspend fun present(download: CtUpdateDownload): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val value = uri(download) ?: return@runCatching false
            context.contentResolver.openFileDescriptor(value, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }
    fun location(download: CtUpdateDownload): String =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), download.filename).absolutePath
    /** Verify the optional checksum, and confirm this really is the intended NLtv APK. */
    suspend fun verify(download: CtUpdateDownload): CtUpdateDownload = withContext(Dispatchers.IO) {
        var temp: File? = null
        try {
            require(download.status == DownloadManager.STATUS_SUCCESSFUL) { "安装包尚未下载完成" }
            val uri = uri(download) ?: error("文件已删除或系统未提供下载地址")
            val file = File(location(download))
            // Scoped storage implementations differ: fall back to a private temporary APK for parsing.
            val archive = if (file.isFile && file.canRead()) file else
                File.createTempFile("nltv-update-", ".apk", context.cacheDir).also { target ->
                    temp = target
                    context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
                        ?: error("无法读取下载文件")
                }
            if (download.hash != null) {
                val digest = MessageDigest.getInstance("SHA-256")
                archive.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) { ensureActive(); val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                require(actual.equals(download.hash, true)) { "SHA-256 校验失败，请切换渠道重新下载" }
            }
            val info = context.packageManager.getPackageArchiveInfo(archive.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                ?: error("下载文件不是有效 APK（网盘渠道须提供 APK 直链）")
            require(info.packageName == context.packageName && info.versionName == download.version) { "安装包应用或版本号与云端不符" }
            val installed = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            require(info.longVersionCode >= installed.longVersionCode) { "安装包版本代码低于本机版本，无法覆盖安装" }
            val oldSigners = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
            val newSigning = info.signingInfo ?: error("安装包未签名")
            val newSigners = newSigning.apkContentsSigners?.toSet().orEmpty()
            // Android's installer remains authoritative, including supported signing-key rotation.
            val compatible = oldSigners.isNotEmpty() && newSigners.isNotEmpty() &&
                (oldSigners == newSigners || (oldSigners.size == 1 && newSigners.size == 1 &&
                    newSigning.signingCertificateHistory?.contains(oldSigners.first()) == true))
            require(compatible) { "安装包签名与当前 NLtv 不兼容，请联系发布者" }
            download.copy(verified = true, error = null)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { download.copy(verified = false, error = e.message ?: "安装包验证失败") }
        finally { temp?.delete() }
    }
    fun cancel(download: CtUpdateDownload) {
        if (prefs.getLong("id", -1L) != download.id) return
        dm.remove(download.id)
        check(prefs.edit().remove("id").remove("filename").remove("downloadVersion").remove("hash").remove("openedId").commit())
    }
    fun canInstall(): Boolean = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    fun settingsIntent() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
    fun autoAttempted(id: Long): Boolean = prefs.getLong("openedId", -1L) == id
    fun markAutoAttempt(id: Long) { prefs.edit().putLong("openedId", id).apply() }
    fun openIntent(download: CtUpdateDownload, chooser: Boolean): Intent {
        require(download.verified && (gate.value as? CtVersionGate.Required)?.remote == download.version)
        val uri = uri(download) ?: error("文件已删除，请重新下载")
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return if (chooser) Intent.createChooser(view, "选择打开安装包的应用") else view
    }
}
