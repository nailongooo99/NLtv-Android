package com.rcst20.currentmusic.engine

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Shared anonymous catalog client for the CurrentMusic Bilibili service. */
internal const val CT_BILI_SOURCE = "bilibili_pgc"

internal class OpenCtBiliApi {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(70, TimeUnit.SECONDS).build()

    suspend fun post(path: String, body: JSONObject): JSONObject = execute(
        Request.Builder().url("$BASE/v1/$path")
            .header("Accept", "application/json")
            .header("User-Agent", "OpenCT/1 Android")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
    )

    suspend fun capabilities(): JSONObject = execute(
        Request.Builder().url("$BASE/capabilities").header("Accept", "application/json")
            .header("User-Agent", "OpenCT/1 Android").get().build()
    )

    private suspend fun execute(request: Request): JSONObject = suspendCancellableCoroutine { next ->
        val call = http.newCall(request)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (next.isActive) next.resumeWithException(IOException("B 站服务连接失败，请稍后重试"))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!next.isActive) return
                    try {
                        val source = r.body?.source()
                        if (source != null && source.request(6_000_001)) throw IOException("B 站数据过大")
                        val raw = source?.readUtf8().orEmpty()
                        val data = runCatching { JSONObject(raw) }.getOrNull()
                            ?: throw IOException("B 站服务返回了无效数据")
                        if (!r.isSuccessful) throw IOException(data.value("error").ifBlank { "B 站服务暂时不可用" })
                        next.resume(data)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (next.isActive) next.resumeWithException(e)
                    }
                }
            }
        })
    }

    suspend fun searchBangumi(query: String): List<CtBiliVideo> {
        val data = post("catalog.bangumi.search", json("query" to query.take(200), "page" to 1))
        return data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val seasonId = row.optInt("seasonId")
            if (seasonId <= 0) null
            else CtBiliVideo("ss:$seasonId", row.value("title"), "", 0, row.value("cover"),
                row.value("url"), "bangumi", seasonId, row.value("typeName"), row.optInt("epSize"))
        }
    }

    suspend fun detailEpisodes(seasonId: Int): List<CtEpisode> = episodes(seasonId).map {
        CtEpisode(it.id, it.title, biliEpId = it.id.removePrefix("ep:").toLong())
    }

    suspend fun episodes(seasonId: Int): List<CtBiliPart> {
        val data = post("catalog.bangumi.episodes", json("seasonId" to seasonId))
        return data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val epId = row.optInt("epId")
            if (epId <= 0) null
            else CtBiliPart("ep:$epId", row.value("title"), row.optInt("page", 1), 0)
        }
    }

    suspend fun danmaku(id: String): JSONObject = if (id.startsWith("ep:")) {
        val epId = id.removePrefix("ep:").toLongOrNull() ?: throw IOException("番剧剧集标识无效")
        post("catalog.bangumi.danmaku", json("epId" to epId))
    } else {
        post("catalog.danmaku", json("id" to id))
    }

    companion object { val shared by lazy { OpenCtBiliApi() }; private const val BASE = "https://music.20110208.xyz/cm/bilibili" }
}
