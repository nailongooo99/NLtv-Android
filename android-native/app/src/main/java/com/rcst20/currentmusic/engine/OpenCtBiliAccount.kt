package com.rcst20.currentmusic.engine

import android.content.Context
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val CT_BILI_WEB_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

internal data class CtBiliLocalAccount(
    val sessdata: String,
    val biliJct: String = "",
    val dedeUserId: String = "",
    val buvid3: String = "",
    val buvid4: String = "",
    val mid: Long = 0,
    val nickname: String = "",
    val vipStatus: Int = 0,
    val vipLabel: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isVip: Boolean get() = vipStatus == 1

    fun cookieHeader(): String = listOf(
        "SESSDATA" to sessdata,
        "bili_jct" to biliJct,
        "DedeUserID" to dedeUserId,
        "buvid3" to buvid3,
        "buvid4" to buvid4
    ).filter { (_, v) -> v.isNotBlank() && v.none { it == '\r' || it == '\n' || it == ';' } }
        .joinToString("; ") { (k, v) -> "$k=$v" }

    fun toJson(): JSONObject = json(
        "sessdata" to sessdata,
        "biliJct" to biliJct,
        "dedeUserId" to dedeUserId,
        "buvid3" to buvid3,
        "buvid4" to buvid4,
        "mid" to mid,
        "nickname" to nickname,
        "vipStatus" to vipStatus,
        "vipLabel" to vipLabel,
        "updatedAt" to updatedAt
    )

    companion object {
        fun parse(raw: String): CtBiliLocalAccount? = runCatching {
            val o = JSONObject(raw)
            val sessdata = o.value("sessdata")
            if (sessdata.isBlank()) return null
            CtBiliLocalAccount(
                sessdata = sessdata,
                biliJct = o.value("biliJct"),
                dedeUserId = o.value("dedeUserId"),
                buvid3 = o.value("buvid3"),
                buvid4 = o.value("buvid4"),
                mid = o.optLong("mid", 0),
                nickname = o.value("nickname"),
                vipStatus = o.optInt("vipStatus", 0),
                vipLabel = o.value("vipLabel"),
                updatedAt = o.optLong("updatedAt", 0)
            )
        }.getOrNull()
    }
}

/** Local-only encrypted storage for the user's own Bilibili session. Never synced or exported. */
internal class OpenCtBiliAccountStore(context: Context, owner: Long) {
    private val vault = BiliCredentialVault(context, "openct_bili_session_$owner")

    fun read(): CtBiliLocalAccount? = vault.read()?.let(CtBiliLocalAccount::parse)

    fun save(account: CtBiliLocalAccount): Boolean = vault.save(account.toJson().toString())

    fun clear() = vault.clear()
}

internal data class CtBiliQrSession(val url: String, val qrcodeKey: String)

internal sealed class CtBiliQrPollResult {
    data object Waiting : CtBiliQrPollResult()
    data object Scanned : CtBiliQrPollResult()
    data object Expired : CtBiliQrPollResult()
    data class Confirmed(val account: CtBiliLocalAccount) : CtBiliQrPollResult()
}

/** Direct first-party Bilibili passport/nav client for local-only user login. */
internal class OpenCtBiliPassportClient {
    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()

    private data class RawResponse(val code: Int, val body: JSONObject, val setCookies: List<String>)

    private suspend fun getJson(url: HttpUrl, cookie: String = ""): RawResponse = suspendCancellableCoroutine { next ->
        require(url.isHttps && url.host in setOf("passport.bilibili.com", "api.bilibili.com"))
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Referer", "https://www.bilibili.com/")
            .header("Origin", "https://www.bilibili.com")
            .header("User-Agent", CT_BILI_WEB_UA)
            .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
            .get()
            .build()
        val call = http.newCall(req)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (next.isActive) next.resumeWithException(IOException("无法连接哔哩哔哩，请检查当前网络"))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!next.isActive) return
                    try {
                        val source = r.body?.source()
                        if (source != null && source.request(2_000_001)) throw IOException("哔哩哔哩返回数据过大")
                        val raw = source?.readUtf8().orEmpty()
                        val data = runCatching { JSONObject(raw) }.getOrNull()
                            ?: throw IOException("哔哩哔哩返回了无效数据")
                        next.resume(RawResponse(r.code, data, r.headers("Set-Cookie")))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (next.isActive) next.resumeWithException(e)
                    }
                }
            }
        })
    }

    suspend fun generateQr(): CtBiliQrSession {
        val url = "https://passport.bilibili.com/x/passport-login/web/qrcode/generate".toHttpUrl()
        val res = getJson(url)
        if (res.code !in 200..299 || res.body.optInt("code", -1) != 0) {
            throw IOException(res.body.value("message").ifBlank { "获取 B 站登录二维码失败" })
        }
        val data = res.body.optJSONObject("data") ?: throw IOException("二维码响应缺少数据")
        val qrUrl = data.value("url")
        val key = data.value("qrcode_key")
        if (qrUrl.isBlank() || key.isBlank()) throw IOException("二维码数据不完整")
        return CtBiliQrSession(qrUrl, key)
    }

    suspend fun pollQr(qrcodeKey: String): CtBiliQrPollResult {
        val url = "https://passport.bilibili.com/x/passport-login/web/qrcode/poll".toHttpUrl()
            .newBuilder().addQueryParameter("qrcode_key", qrcodeKey).build()
        val res = getJson(url)
        if (res.code !in 200..299 || res.body.optInt("code", -1) != 0) {
            throw IOException(res.body.value("message").ifBlank { "查询扫码状态失败" })
        }
        val data = res.body.optJSONObject("data") ?: throw IOException("扫码状态响应无效")
        return when (data.optInt("code", -1)) {
            86101 -> CtBiliQrPollResult.Waiting
            86090 -> CtBiliQrPollResult.Scanned
            86038 -> CtBiliQrPollResult.Expired
            0 -> {
                val cookies = parseSetCookies(res.setCookies)
                val crossUrl = data.value("url").toHttpUrlOrNull()
                val sessdata = cookies["SESSDATA"].orEmpty().ifBlank { crossUrl?.queryParameter("SESSDATA").orEmpty() }
                val biliJct = cookies["bili_jct"].orEmpty().ifBlank { crossUrl?.queryParameter("bili_jct").orEmpty() }
                val dedeUserId = cookies["DedeUserID"].orEmpty().ifBlank { crossUrl?.queryParameter("DedeUserID").orEmpty() }
                val buvid3 = cookies["buvid3"].orEmpty()
                val buvid4 = cookies["buvid4"].orEmpty()
                if (sessdata.isBlank()) throw IOException("扫码已完成但未取得登录会话，请重试")
                CtBiliQrPollResult.Confirmed(verifyAndComplete(sessdata, biliJct, dedeUserId, buvid3, buvid4))
            }
            else -> throw IOException(data.value("message").ifBlank { "扫码登录失败，请刷新二维码重试" })
        }
    }

    suspend fun verifyCookieString(rawCookie: String): CtBiliLocalAccount {
        val pairs = parseCookiePairs(rawCookie)
        val sessdata = pairs["SESSDATA"].orEmpty()
        if (sessdata.isBlank()) throw IOException("尚未检测到有效的 B 站登录会话")
        return verifyAndComplete(
            sessdata = sessdata,
            biliJct = pairs["bili_jct"].orEmpty(),
            dedeUserId = pairs["DedeUserID"].orEmpty(),
            buvid3 = pairs["buvid3"].orEmpty(),
            buvid4 = pairs["buvid4"].orEmpty()
        )
    }

    suspend fun refreshAccount(existing: CtBiliLocalAccount): CtBiliLocalAccount = verifyAndComplete(
        sessdata = existing.sessdata,
        biliJct = existing.biliJct,
        dedeUserId = existing.dedeUserId,
        buvid3 = existing.buvid3,
        buvid4 = existing.buvid4
    )

    private suspend fun verifyAndComplete(
        sessdata: String,
        biliJct: String,
        dedeUserId: String,
        buvid3: String,
        buvid4: String
    ): CtBiliLocalAccount {
        var b3 = buvid3
        var b4 = buvid4
        val draftCookie = CtBiliLocalAccount(sessdata, biliJct, dedeUserId, b3, b4).cookieHeader()
        if (b3.isBlank() || b4.isBlank()) {
            val spi = runCatching {
                getJson("https://api.bilibili.com/x/frontend/finger/spi".toHttpUrl(), draftCookie)
            }.getOrNull()
            val spiData = spi?.body?.optJSONObject("data")
            if (b3.isBlank()) b3 = spiData?.value("b_3").orEmpty()
            if (b4.isBlank()) b4 = spiData?.value("b_4").orEmpty()
        }
        val cookie = CtBiliLocalAccount(sessdata, biliJct, dedeUserId, b3, b4).cookieHeader()
        val nav = getJson("https://api.bilibili.com/x/web-interface/nav".toHttpUrl(), cookie)
        if (nav.code !in 200..299) throw IOException("验证 B 站账号失败（HTTP ${nav.code}）")
        val code = nav.body.optInt("code", -1)
        val data = nav.body.optJSONObject("data")
        if (code != 0 || data == null || !data.optBoolean("isLogin", false)) {
            throw IOException("B 站登录会话无效或已过期，请重新登录")
        }
        val vip = data.optJSONObject("vip")
        val vipStatus = data.optInt("vipStatus", vip?.optInt("status", 0) ?: 0)
        val vipLabel = vip?.optJSONObject("label")?.value("text").orEmpty()
            .ifBlank { data.optJSONObject("vip_label")?.value("text").orEmpty() }
            .ifBlank { if (vipStatus == 1) "大会员" else "普通账号" }
        val mid = data.optLong("mid", dedeUserId.toLongOrNull() ?: 0L)
        return CtBiliLocalAccount(
            sessdata = sessdata,
            biliJct = biliJct,
            dedeUserId = dedeUserId.ifBlank { if (mid > 0) mid.toString() else "" },
            buvid3 = b3,
            buvid4 = b4,
            mid = mid,
            nickname = data.value("uname").ifBlank { "B 站用户" },
            vipStatus = vipStatus,
            vipLabel = vipLabel,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun parseSetCookies(headers: List<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        headers.forEach { line ->
            val first = line.substringBefore(';').trim()
            val idx = first.indexOf('=')
            if (idx > 0) {
                val k = first.substring(0, idx).trim()
                val v = first.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) result[k] = v
            }
        }
        return result
    }

    private fun parseCookiePairs(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        raw.split(';').forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = part.substring(0, idx).trim()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) result[k] = v
            }
        }
        return result
    }

    companion object {
        val shared by lazy { OpenCtBiliPassportClient() }
    }
}
