package com.rcst20.currentmusic.engine

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** M3U channel lists and TVBox name,url / group,#genre# lists. Multiple distinct lines stay selectable. */
internal object CtLivePlaylist {
    fun parse(text: String, address: String): List<CtChannel> {
        val base = address.toHttpUrlOrNull() ?: return emptyList()
        val result = mutableListOf<CtChannel>()
        var group = "未分组"
        var pendingName = ""
        var pendingLogo = ""
        var pendingGroup = ""
        fun add(name: String, raw: String, category: String, logo: String = "") {
            if (result.size >= 5000 || raw.isBlank()) return
            val candidate = base.resolve(raw.trim()) ?: return
            if (candidate.username.isNotEmpty() || candidate.password.isNotEmpty()) return
            result += CtChannel(name.trim().ifBlank { "未命名频道" }, candidate.toString(),
                category.ifBlank { "未分组" }, logo)
        }
        // A media manifest is not an IPTV subscription; don't treat media segments as channels.
        if (text.lineSequence().any { it.trim().startsWith("#EXT-X-TARGETDURATION:") || it.trim().startsWith("#EXT-X-STREAM-INF:") }) {
            return listOf(CtChannel("直播频道", base.toString(), group, ""))
        }
        for (raw in text.lineSequence()) {
            if (result.size >= 5000) break
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.startsWith("#EXTINF:", true)) {
                // A quoted attribute can contain commas; find the first unquoted separator.
                var quoted = false
                val separator = line.indexOfFirst { ch -> if (ch == '"') { quoted = !quoted; false } else ch == ',' && !quoted }
                val attributes = Regex("([\\w-]+)=\"([^\"]*)\"").findAll(
                    if (separator < 0) line else line.substring(0, separator)).associate { it.groupValues[1] to it.groupValues[2] }
                pendingName = if (separator < 0) attributes["tvg-name"].orEmpty() else line.substring(separator + 1).trim()
                pendingGroup = attributes["group-title"].orEmpty()
                pendingLogo = attributes["tvg-logo"].orEmpty()
            } else if (line.startsWith("#EXTGRP:", true)) {
                pendingGroup = line.substringAfter(':').trim()
            } else if (line.isNotBlank() && !line.startsWith('#')) {
                if (pendingName.isNotBlank()) {
                    add(pendingName, line, pendingGroup.ifBlank { group }, pendingLogo)
                    pendingName = ""; pendingGroup = ""; pendingLogo = ""
                } else if (line.contains(',')) {
                    val name = line.substringBefore(',').trim()
                    val urls = line.substringAfter(',').trim()
                    if (urls.equals("#genre#", true)) group = name
                    else urls.split('#').forEach { url ->
                        if (url.startsWith("http://", true) || url.startsWith("https://", true)) add(name, url, group)
                    }
                } else if (line.startsWith("https://", true) || line.startsWith("http://", true)) {
                    add("直播频道", line, group)
                }
            }
        }
        return result.distinctBy { Triple(it.group, it.name, it.url) }
    }
}
