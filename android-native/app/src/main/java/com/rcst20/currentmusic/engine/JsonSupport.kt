package com.rcst20.currentmusic.engine

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

internal fun json(vararg entries: Pair<String, Any?>) = JSONObject().apply { entries.forEach { (key, value) -> put(key, value) } }
internal fun JSONObject.value(key: String): String = if (isNull(key)) "" else optString(key)
internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)
internal class ApiError(val status: Int, val code: String, val retryAfter: Long?, message: String) : IOException(message)
