package com.rcst20.currentmusic.engine

import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject

internal fun ctYear(value: String): String = Regex("(?:18|19|20)[0-9]{2}").find(value)?.value.orEmpty()

internal fun ctTitleKey(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT).replace(Regex("[\\s\\p{P}\\p{S}]+"), "")

internal fun ctSameWork(subject: CtVideo, video: CtVideo): Boolean = ctTitleKey(subject.title) == ctTitleKey(video.title) &&
    (subject.year.isBlank() || video.year.isBlank() || subject.year == video.year)

/** Only a chosen catalog identity, or a unique exact title + year, may supply an external score. */
internal fun ctWithSubject(video: CtVideo, subject: CtVideo): CtVideo {
    val scored = ctRatingValue(subject.rating).isNotBlank()
    return video.copy(
        subjectId = subject.subjectId.ifBlank { video.subjectId },
        subjectSite = subject.subjectSite.ifBlank { video.subjectSite },
        rating = if (scored) subject.rating else video.rating,
        ratingSource = if (scored) subject.ratingSource else video.ratingSource,
        ratingCount = if (scored) subject.ratingCount else video.ratingCount,
        summary = video.summary.ifBlank { subject.summary },
        year = if (video.isCatalog) subject.year.ifBlank { video.year } else video.year.ifBlank { subject.year },
        meta = if (video.isCatalog) subject.meta.ifBlank { video.meta } else video.meta)
}

/** Carry an already confirmed Douban identity across an explicit source choice, never across remakes. */
internal fun ctWithDoubanSubject(video: CtVideo, subject: CtVideo?): CtVideo {
    if (subject == null || video.source == "__live__") return video
    val identified = subject.subjectSite == "douban" && subject.subjectId.matches(Regex("[0-9]{1,12}"))
    val scored = subject.ratingSource == "豆瓣" && ctRatingValue(subject.rating).isNotBlank()
    if (!identified && !scored) return video
    if (video.year.isNotBlank() && subject.year.isNotBlank() && video.year != subject.year) return video
    if (video.key != subject.key && video.subjectSite == "douban" && subject.subjectSite == "douban" &&
        video.subjectId.isNotBlank() && subject.subjectId.isNotBlank() && video.subjectId != subject.subjectId) return video
    if (video.key != subject.key && !ctSameWork(subject, video)) return video
    return ctWithSubject(video, if (scored) subject else subject.copy(rating = "", ratingCount = 0))
}

internal class OpenCtMetadata {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(16, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    private data class Cached(val at: Long, val video: CtVideo)
    private val cache = object : LinkedHashMap<String, Cached>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?) = size > 100
    }

    private suspend fun read(url: HttpUrl): String = suspendCancellableCoroutine { next ->
        require(url.isHttps && url.host in setOf("movie.douban.com", "m.douban.com"))
        val req = Request.Builder().url(url).header("User-Agent", "OpenCT/1 Android")
            .header("Accept", "application/json").header("Referer", "https://${url.host}/").build()
        val call = http.newCall(req)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (next.isActive) next.resumeWithException(IOException("豆瓣资料暂时无法连接"))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!next.isActive) return
                    try {
                        if (!r.isSuccessful) throw IOException("豆瓣资料暂时不可用")
                        val body = r.body ?: throw IOException("豆瓣没有返回资料")
                        val text = body.charStream().use { reader ->
                            val output = StringBuilder(); val buffer = CharArray(4096)
                            while (true) {
                                val n = reader.read(buffer); if (n < 0) break
                                if (output.length + n > 1_000_000) throw IOException("豆瓣资料格式异常")
                                output.append(buffer, 0, n)
                            }
                            output.toString()
                        }
                        next.resume(text)
                    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
                }
            }
        })
    }

    suspend fun suggestions(video: CtVideo): List<CtVideo> {
        val url = "https://movie.douban.com/j/subject_suggest".toHttpUrl().newBuilder()
            .addQueryParameter("q", video.title.take(120)).build()
        val array = try { JSONArray(read(url)) } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: org.json.JSONException) { throw IOException("豆瓣资料暂时不可用") }
        return array.objects().mapNotNull { row ->
            val id = row.value("id")
            if (!id.matches(Regex("[0-9]{1,12}"))) return@mapNotNull null
            CtVideo("", id, row.value("title"), row.value("img"),
                meta = row.value("year"), subjectId = id, subjectSite = "douban", year = row.value("year"))
        }.distinctBy { it.subjectId }.take(10)
    }

    suspend fun subject(seed: CtVideo, force: Boolean = false): CtVideo {
        require(seed.subjectSite == "douban" && seed.subjectId.matches(Regex("[0-9]{1,12}")))
        val now = System.currentTimeMillis()
        synchronized(cache) { cache[seed.subjectId]?.takeIf { !force && now - it.at < 86_400_000 } }?.let { return it.video }
        var data: JSONObject? = null
        for (kind in listOf("movie", "tv")) {
            try {
                val info = JSONObject(read("https://m.douban.com/rexxar/api/v2/$kind/${seed.subjectId}".toHttpUrl()))
                if (info.value("title").isNotBlank() && (info.value("id").isBlank() || info.value("id") == seed.subjectId)) { data = info; break }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* A TV subject may be exposed under the other subject route. */ }
        }
        val info = data
        var rating = ""
        var ratingCount = 0
        var doubanRated = false
        var title = seed.title
        var year = seed.year
        var summary = seed.summary
        var cover = seed.cover
        var meta = seed.meta
        if (info != null) {
            val score = info.optJSONObject("rating")
            rating = ctRatingValue(score?.value("value").orEmpty())
            doubanRated = rating.isNotBlank()
            ratingCount = score?.optInt("count")?.coerceAtLeast(0) ?: 0
            title = info.value("title").ifBlank { title }
            year = info.value("year").ifBlank { year }
            summary = info.value("intro").ifBlank { summary }
            cover = info.value("cover_url").ifBlank { cover }
            meta = listOf(info.value("year"), info.value("card_subtitle")).filter(String::isNotBlank)
                .joinToString(" · ").ifBlank { meta }
        }
        if (rating.isBlank()) {
            try {
                val url = "https://movie.douban.com/j/subject_abstract".toHttpUrl().newBuilder()
                    .addQueryParameter("subject_id", seed.subjectId).build()
                val abstract = JSONObject(read(url)).optJSONObject("subject")
                // This endpoint supplies a score but no voter count; never invent one.
                if (abstract != null) {
                    rating = ctRatingValue(abstract.value("rate"))
                    doubanRated = rating.isNotBlank()
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                if (info == null) throw IOException("豆瓣资料暂时不可用")
            }
        }
        if (rating.isBlank()) {
            rating = seed.rating
            if (ratingCount <= 0) ratingCount = seed.ratingCount
        }
        val hasScore = ctRatingValue(rating).isNotBlank()
        val result = seed.copy(title = title, year = year, rating = rating,
            ratingSource = if (doubanRated && hasScore) "豆瓣" else seed.ratingSource,
            ratingCount = if (hasScore) ratingCount else seed.ratingCount,
            summary = summary, cover = cover, meta = meta)
        // A blank response is not a stable fact; do not pin it for a day.
        if (ctRatingValue(result.rating).isNotBlank()) synchronized(cache) { cache[seed.subjectId] = Cached(now, result) }
        return result
    }
}
