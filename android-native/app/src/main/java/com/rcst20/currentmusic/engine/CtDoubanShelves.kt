package com.rcst20.currentmusic.engine

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject

/** Public, metadata-only client for the documented shelf queries in the supplied reference.
 * No TMDB key or credentials are needed. Do not mix page offsets from different providers. */
internal object CtDoubanShelves {
    private val http = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    suspend fun page(shelf: CtHomeShelfSpec, offset: Int): JSONObject = suspendCancellableCoroutine { next ->
        val url = "https://movie.douban.com/j/search_subjects".toHttpUrl().newBuilder()
            .addQueryParameter("type", shelf.type).addQueryParameter("tag", shelf.tag)
            .addQueryParameter("sort", if (shelf.id == "movie_top") "rank" else "recommend")
            .addQueryParameter("page_limit", "20").addQueryParameter("page_start", offset.toString()).build()
        val call = http.newCall(Request.Builder().url(url).header("Accept", "application/json")
            .header("Referer", "https://movie.douban.com/").header("User-Agent", "NLtv Android").build())
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (next.isActive) next.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!it.isSuccessful) throw IOException("豆瓣目录暂不可用")
                        val body = it.body?.source() ?: throw IOException("目录没有返回数据")
                        if (body.request(2_000_001)) throw IOException("目录响应过大")
                        val subjects = JSONObject(body.readUtf8()).optJSONArray("subjects") ?: throw IOException("目录格式异常")
                        val items = JSONArray()
                        for (row in subjects.objects()) {
                            if (row.value("id").isNotBlank() && row.value("title").isNotBlank()) items.put(
                                json("id" to row.value("id"), "title" to row.value("title"), "cover" to row.value("cover"),
                                    "rating" to row.value("rate"), "isTv" to (shelf.type == "tv")))
                        }
                        if (next.isActive) next.resume(json("items" to items))
                    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
                }
            }
        })
    }
}
