package com.rcst20.currentmusic.engine

import org.json.JSONObject

/** Explicit per-source overrides take priority over bulk defaults. */
internal data class CtSourceSelection(
    val disabled: Set<String> = emptySet(),
    val enabled: Set<String> = emptySet(),
    val defaultDisabled: Boolean = false,
    val adultDefault: Boolean? = null
) {
    fun isEnabled(source: JSONObject): Boolean {
        val keys = ctSourceKeys(source)
        // A canonical endpoint override also applies when a remote legacy alias appears later.
        val canonical = if (source.optBoolean("localVod") && CtVodSources.endpoint(source.value("url")) != null)
            CtVodSources.key(source.value("url")) else null
        if (canonical != null) {
            if (canonical in disabled) return false
            if (canonical in enabled) return true
        }
        if (keys.any { it in disabled }) return false
        if (keys.any { it in enabled }) return true
        if (source.optBoolean("isAdult")) adultDefault?.let { return it }
        // Enable newly encountered sources by default, within the current space.
        // Explicit user overrides and bulk-disable remain authoritative.
        return !defaultDisabled
    }

    fun withSources(sources: List<JSONObject>, value: Boolean): CtSourceSelection {
        val keys = sources.flatMap(::ctSourceKeys).toSet()
        return if (value) copy(disabled = disabled - keys, enabled = enabled + keys)
        else copy(disabled = disabled + keys, enabled = enabled - keys)
    }

    fun bulk(sources: List<JSONObject>, action: CtSourceBulk): CtSourceSelection = when (action) {
        CtSourceBulk.ENABLE_ALL -> CtSourceSelection().withSources(sources, true)
        CtSourceBulk.DISABLE_ALL -> CtSourceSelection(defaultDisabled = true).withSources(sources, false)
        CtSourceBulk.ENABLE_ADULT -> copy(adultDefault = true)
            .withSources(sources.filter { it.optBoolean("isAdult") }, true)
        CtSourceBulk.DISABLE_ADULT -> copy(adultDefault = false)
            .withSources(sources.filter { it.optBoolean("isAdult") }, false)
    }
}

internal enum class CtSourceBulk(val title: String, val description: String, val result: String) {
    ENABLE_ALL("一键启用全部", "会启用当前空间的全部点播源；内容过滤设置保持不变。", "已启用所有点播来源"),
    DISABLE_ALL("一键禁用全部", "关闭全部点播来源，后续发现的来源也默认关闭。直播源不受影响。", "已禁用所有点播来源"),
    ENABLE_ADULT("一键启用成人内容", "仅启用成人标记点播源，并关闭内容过滤；其他来源的开关保持不变。", "已启用成人标记来源"),
    DISABLE_ADULT("一键禁用成人内容", "关闭成人标记点播源并开启内容过滤；其他来源的开关保持不变。过滤依赖接口提供的分类标记。", "已禁用成人标记来源并开启过滤")
}

internal fun ctSourceKeys(source: JSONObject): Set<String> = setOfNotNull(
    source.value("key").takeIf(String::isNotBlank),
    if (source.optBoolean("localVod") && CtVodSources.endpoint(source.value("url")) != null)
        CtVodSources.key(source.value("url")) else null
)

internal fun ctSourceGroup(source: JSONObject): String = when {
    source.optBoolean("isAdult") -> "成人内容"
    source.value("contentGroup").isNotBlank() -> source.value("contentGroup")
    source.value("key") == CT_BILI_SOURCE -> "动漫"
    else -> "综合影视"
}
