package com.rcst20.currentmusic.engine

import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

/** Source endpoints belong to transport configuration, never to a visible source label. */
internal fun ctSourceLabel(name: String): String = name
    .replace(Regex("(?i)(?:[a-z][a-z0-9+.-]*://|www[.])[^\\s<>]+"), "")
    .replace(Regex("(?i)(?<![\\p{L}\\p{N}])[a-z0-9][a-z0-9.-]*[.][a-z]{2,}(?::[0-9]+)?(?:/[^\\s<>]*)?"), "")
    .replace(Regex("(?<![0-9])(?:[0-9]{1,3}[.]){3}[0-9]{1,3}(?::[0-9]+)?(?:/[^\\s<>]*)?"), "")
    .trim(' ', '·', '-', '|', '(', ')', '（', '）').take(80).ifBlank { "未命名来源" }

internal fun ctKnownLabel(value: String): String = value.trim().takeUnless {
    it.isBlank() || it.equals("未知", true) || it.equals("unknown", true) || it.contains("://")
}.orEmpty()

internal fun ctRatingValue(raw: String): String = raw.trim().toDoubleOrNull()
    ?.takeIf { it > 0 && it <= 10 }?.let { String.format(Locale.ROOT, "%.1f", it) }.orEmpty()

internal fun ctRating(o: JSONObject): Pair<String, String> {
    for (key in listOf("doubanRating", "doubanScore", "douban_score", "vod_douban_score")) {
        ctRatingValue(o.value(key)).takeIf(String::isNotBlank)?.let { return it to "豆瓣" }
    }
    val meta = Regex("(豆瓣|评分)[ ]*([0-9]+(?:[.][0-9]+)?)").find(o.value("meta"))
    val value = ctRatingValue(o.value("rating")).ifBlank { ctRatingValue(meta?.groupValues?.get(2).orEmpty()) }
    val origin = o.value("ratingSource").ifBlank { meta?.groupValues?.get(1).orEmpty() }
    return value to if (origin.equals("douban", true) || origin == "豆瓣") "豆瓣" else "评分"
}

internal fun ctQualityRank(label: String): Int {
    val text = label.uppercase(Locale.ROOT)
    if (Regex("抢先|搶先|枪版|槍版|\\b(CAM|HDCAM|HDTS|HDTC|TS|TC)\\b").containsMatchIn(text)) return 100
    Regex("(?<![0-9])(4320|2160|1440|1080|720|576|480|360)\\s*[PI](?![A-Z])").find(text)?.let { return it.groupValues[1].toInt() }
    Regex("([0-9]{3,4})\\s*[X×]\\s*([0-9]{3,4})").find(text)?.let {
        val w = it.groupValues[1].toInt(); val h = it.groupValues[2].toInt()
        if (maxOf(w, h) <= 8192) return minOf(w, h)
    }
    return when {
        Regex("\\b8\\s*K\\b").containsMatchIn(text) -> 4320
        Regex("\\b4\\s*K\\b|\\bUHD\\b").containsMatchIn(text) -> 2160
        Regex("\\b2\\s*K\\b|\\bQHD\\b").containsMatchIn(text) -> 1440
        text.contains("FHD") -> 1080
        Regex("蓝光|藍光|BLU[ -]?RAY|\\bBD\\b").containsMatchIn(text) -> 800
        text.contains("超清") -> 650
        Regex("高清|\\bHD\\b").containsMatchIn(text) -> 600
        Regex("标清|標清|\\bSD\\b").containsMatchIn(text) -> 400
        else -> 0
    }
}

internal data class CtSearchGroup(val id: String, val sources: List<CtVideo>, val timings: Map<String, CtSourceTiming> = emptyMap()) {
    val latencyMs get() = sources.mapNotNull { timings[it.source]?.takeIf { t -> t.ok }?.firstMs?.takeIf { ms -> ms > 0 } }.minOrNull()
    val video get() = sources.first()
    val sourceCount get() = sources.map { it.source }.distinct().size
    fun withDoubanSubject(selected: CtVideo): CtVideo {
        val matches = sources.map { ctWithDoubanSubject(selected, it) }.filter { it != selected }
        // An exact-title group can contain different editions; require one unambiguous identity.
        if (matches.map { it.subjectId }.filter(String::isNotBlank).distinct().size > 1) return selected
        return matches.firstOrNull { it.ratingSource == "豆瓣" && ctRatingValue(it.rating).isNotBlank() }
            ?: matches.firstOrNull() ?: selected
    }
    // Selection and presentation carry the same confirmed identity, score and voter count.
    val displayVideo get(): CtVideo {
        val enriched = withDoubanSubject(video)
        if (enriched != video || video.source == CT_BILI_SOURCE) return enriched
        return sources.firstOrNull { it.rating.isNotBlank() && it.ratingSource != "豆瓣" }
            ?.takeIf { video.rating.isBlank() }
            ?.let { rated -> video.copy(rating = rated.rating, ratingSource = rated.ratingSource, ratingCount = rated.ratingCount) }
            ?: video
    }
}

/** Match the Web view: filter first, merge only identical trimmed titles, select one real source. */
internal fun ctSearchGroups(videos: List<CtVideo>, query: String, source: String, merge: Boolean, sort: String, stableOrder: Boolean = false, timings: Map<String, CtSourceTiming> = emptyMap()): List<CtSearchGroup> {
    val filtered = videos.filter { source.isEmpty() || it.source == source }.distinctBy { it.key }
    val groups = filtered.groupBy { if (merge) it.title.trim() else it.key }.map { (key, entries) ->
        CtSearchGroup(key, entries.sortedByDescending { ctQualityRank(it.videoQuality) }, timings)
    }
    fun titleKey(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        .replace(Regex("[\\s\\p{P}\\p{S}]+"), "")
    fun score(group: CtSearchGroup): Double {
        val name = titleKey(group.video.title); val keyword = titleKey(query)
        val words = query.trim().split(Regex("\\s+")).map(::titleKey).filter(String::isNotBlank)
        val relevance = when {
            keyword.isEmpty() -> 0.0
            name == keyword -> 1.0
            name.startsWith(keyword) -> .85
            name.contains(keyword) -> .7
            words.isNotEmpty() -> .55 * words.count(name::contains) / words.size
            else -> 0.0
        }
        return relevance * 80 + (ctQualityRank(group.video.videoQuality) / 2160.0).coerceAtMost(1.0) * 15 +
            group.sourceCount.coerceAtMost(5) / 5.0 * 3 + if (ctKnownLabel(group.video.audioQuality).isNotEmpty()) 2 else 0
    }
    if (stableOrder) return groups
    val combined = compareByDescending<CtSearchGroup>(::score).thenByDescending { ctQualityRank(it.video.videoQuality) }
    return when (sort) {
        "quality" -> groups.sortedByDescending { ctQualityRank(it.video.videoQuality) }
        "latency" -> groups.sortedWith(compareBy<CtSearchGroup> { it.latencyMs ?: Long.MAX_VALUE }.then(combined))
        else -> groups.sortedWith(combined)
    }
}

internal fun ctSearchGroups(videos: List<CtVideo>, query: String, source: String, merge: Boolean,
    qualitySort: Boolean, stableOrder: Boolean = false): List<CtSearchGroup> =
    ctSearchGroups(videos, query, source, merge, if (qualitySort) "quality" else "combined", stableOrder)
