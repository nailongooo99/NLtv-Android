package com.rcst20.currentmusic.engine

/** Two disjoint preference sets; explicit overrides win over defaults. */
internal data class CtSourceSelection(
    val disabled: Set<String> = emptySet(),
    val enabled: Set<String> = emptySet(),
    val disableUnlisted: Boolean = false,
    val adultDefault: Boolean? = null
) {
    fun isEnabled(keys: Set<String>, defaultEnabled: Boolean, adult: Boolean): Boolean = when {
        keys.any { it in disabled } -> false
        keys.any { it in enabled } -> true
        disableUnlisted -> false
        adult && adultDefault != null -> adultDefault
        else -> defaultEnabled
    }
    fun withKeys(keys: Set<String>, enable: Boolean): CtSourceSelection =
        if (enable) copy(disabled = disabled - keys, enabled = enabled + keys)
        else copy(disabled = disabled + keys, enabled = enabled - keys)
    fun all(keys: Set<String>, enable: Boolean): CtSourceSelection =
        if (enable) CtSourceSelection(enabled = keys)
        else CtSourceSelection(disabled = keys, disableUnlisted = true, adultDefault = false)
    fun adult(keys: Set<String>, enable: Boolean): CtSourceSelection =
        withKeys(keys, enable).copy(adultDefault = enable)
}
