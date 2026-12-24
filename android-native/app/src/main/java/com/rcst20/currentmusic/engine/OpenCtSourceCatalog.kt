package com.rcst20.currentmusic.engine

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.security.MessageDigest

internal object CtSourceCatalog {
    fun canonical(raw: String): String? {
        val url = raw.trim().toHttpUrlOrNull() ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null) return null
        val path = url.encodedPath.trimEnd('/').ifEmpty { "/" }
        return url.newBuilder().encodedPath(path).build().toString()
    }
    fun key(url: String): String = "local-vod-" + MessageDigest.getInstance("SHA-256")
        .digest((canonical(url) ?: url).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }.take(24)
    fun preset(context: Context, file: String): List<JSONObject> =
        context.assets.open(file).bufferedReader().use { JSONArray(it.readText()).objects() }
    fun parse(raw: String): List<JSONObject> {
        require(raw.length <= 4_000_000) { "配置文件过大" }
        val text = raw.trim().removePrefix("\uFEFF").trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val rows = mutableListOf<JSONObject>()
        fun read(value: Any?) {
            when (value) {
                is JSONArray -> { require(value.length() <= 5000); value.objects().forEach { read(it) } }
                is JSONObject -> {
                    val url = value.value("api").ifBlank { value.value("url") }
                    if (url.isNotBlank()) {
                        if (value.has("type") && value.optInt("type", -1) !in listOf(-1, 0, 1)) return
                        val normalized = canonical(url) ?: return
                        val name = value.value("name").ifBlank { value.value("title") }.ifBlank { url.toHttpUrlOrNull()?.host.orEmpty() }
                        rows += json("key" to key(normalized), "name" to name.take(120), "url" to url.trim(),
                            "direct" to true, "custom" to true,
                            "defaultEnabled" to !(value.optBoolean("isAdult") || name.startsWith("AV-", true)),
                            "isAdult" to (value.optBoolean("isAdult") || name.startsWith("AV-", true)))
                    } else if (value.optJSONArray("baseUrls") != null) {
                        val urls = value.optJSONArray("baseUrls")!!
                        require(urls.length() <= 100)
                        for (i in 0 until urls.length()) read(json("name" to value.value("name"), "url" to urls.optString(i)))
                    } else {
                        val nested = value.opt("api_site") ?: value.opt("sources") ?: value.opt("sites")
                        if (nested is JSONObject) {
                            require(nested.length() <= 5000)
                            nested.keys().asSequence().forEach { read(nested.opt(it)) }
                        } else if (nested is JSONArray) read(nested)
                        else if (value.optJSONObject("customVod") != null) {
                            val map = value.optJSONObject("customVod")!!
                            require(map.length() <= 5000)
                            map.keys().asSequence().forEach { read(map.opt(it)) }
                        }
                    }
                }
            }
        }
        if (text.startsWith("{") || text.startsWith("[")) read(JSONTokener(text).nextValue())
        else text.lineSequence().filter { it.isNotBlank() }.take(5001).forEach { line ->
            val url = line.substringAfter(',', line).trim()
            read(json("name" to line.substringBefore(',', ""), "url" to url))
        }
        require(rows.size <= 5000) { "导入条目过多" }
        return rows.distinctBy { canonical(it.value("url")) }.also { require(it.isNotEmpty()) { "未识别到有效采集接口" } }
    }
    fun merge(remote: List<JSONObject>, local: List<JSONObject>): List<JSONObject> {
        val urls = remote.mapNotNull { canonical(it.value("url")) }.toMutableSet()
        return (remote + local.filter { row -> canonical(row.value("url"))?.let(urls::add) == true })
            .distinctBy { it.value("key") }
    }
}
