package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class ThemeChoice(val label: String) {
    SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色")
}

/** Local Material 3 appearance state; values live in the global engine_style preferences. */
internal class EngineAppearance(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    var theme by mutableStateOf(ThemeChoice.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeChoice.SYSTEM)
        private set
    fun theme(value: ThemeChoice) {
        theme = value
        prefs.edit().putString("theme", value.name).apply()
    }

}
