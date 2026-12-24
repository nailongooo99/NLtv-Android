package com.rcst20.currentmusic.engine

import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

/**
 * 观看记录以影片名称归并，而不是以播放源 ID 归并。
 * 保留最近一次播放的完整记录（含来源、集数和时长）；同名但明确不同年份的作品分开。
 * 缺少年份且同时匹配多个不同年份时，不推断具体是哪一部。
 */
internal object CtWatchHistory {
    private val spaces = Regex("[\\s\\p{Z}]+")
    private fun title(value: JSONObject): String = Normalizer.normalize(
        value.value("title").ifBlank { value.value("name") }, Normalizer.Form.NFKC
    ).replace(spaces, " ").trim().lowercase(Locale.ROOT).takeUnless { it == "未命名" }.orEmpty()

    private fun year(value: JSONObject): String = ctYear(value.value("year")).ifBlank { ctYear(value.value("meta")) }.ifBlank { value.value("watchYear") }

    private fun sameSubject(a: JSONObject, b: JSONObject): Boolean =
        a.value("subjectSite").isNotBlank() && a.value("subjectId").isNotBlank() &&
            a.value("subjectSite") == b.value("subjectSite") && a.value("subjectId") == b.value("subjectId")

    /** Keys refer to actual source IDs, keeping old backup format and deletion behavior. */
    fun matching(values: JSONObject, key: String, candidate: JSONObject): List<String> {
        val name = title(candidate)
        val release = year(candidate)
        val exact = mutableListOf<String>()
        val byTitle = mutableListOf<Pair<String, String>>()
        values.keys().forEach { otherKey ->
            val other = values.optJSONObject(otherKey) ?: return@forEach
            if (otherKey == key || sameSubject(candidate, other)) exact += otherKey
            if (name.isNotBlank() && name == title(other)) byTitle += otherKey to year(other)
        }
        val knownYears = (byTitle.map { it.second } + release).filter(String::isNotBlank).distinct()
        val safe = when {
            knownYears.size <= 1 -> byTitle
            release.isBlank() -> byTitle.filter { it.second.isBlank() }
            else -> byTitle.filter { it.second == release }
        }
        return (exact + safe.map { it.first }).distinct()
    }

    /** Existing records from migrations or backup may be newer than the candidate. */
    fun merge(values: JSONObject, key: String, record: JSONObject, preferExistingIfNewer: Boolean) {
        val matches = matching(values, key, record)
        val winnerKey = if (preferExistingIfNewer) matches.maxWithOrNull(
            compareBy<String> { values.optJSONObject(it)?.optLong("at") ?: 0L }.thenBy { it }
        ) else null
        val winner = winnerKey?.let(values::optJSONObject)
        if (winner != null && winner.optLong("at") > record.optLong("at")) {
            matches.filter { it != winnerKey }.forEach(values::remove)
        } else {
            // Do not lose a known release year when the latest provider omits metadata.
            val inheritedYears = matches.mapNotNull(values::optJSONObject).map(::year)
                .filter(String::isNotBlank).distinct()
            val next = JSONObject(record.toString())
            if (year(next).isBlank() && inheritedYears.size == 1) next.put("watchYear", inheritedYears.single())
            matches.forEach(values::remove)
            values.put(key, next)
        }
    }

    /** Deterministic migration: process known-year records first to avoid ambiguous bridges. */
    fun migrate(old: JSONObject): JSONObject {
        val output = JSONObject()
        val entries = old.keys().asSequence().mapNotNull { key ->
            old.optJSONObject(key)?.let { key to it }
        }.sortedWith(compareBy<Pair<String, JSONObject>> { year(it.second).isBlank() }
            .thenBy { it.second.optLong("at") }.thenBy { it.first }).toList()
        entries.forEach { (key, record) -> merge(output, key, record, preferExistingIfNewer = true) }
        return output
    }

    fun find(values: JSONObject, video: CtVideo): JSONObject? {
        val key = matching(values, video.key, video.toJson()).maxByOrNull {
            values.optJSONObject(it)?.optLong("at") ?: 0L
        } ?: return null
        return values.optJSONObject(key)?.let { JSONObject(it.toString()) }
    }
}
