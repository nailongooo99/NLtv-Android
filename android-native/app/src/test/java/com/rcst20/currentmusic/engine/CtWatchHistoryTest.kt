package com.rcst20.currentmusic.engine

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CtWatchHistoryTest {
    private fun record(source: String, id: String, title: String, year: String = "", at: Long = 1L,
        index: Int = 0, position: Long = 12L): JSONObject =
        CtVideo(source, id, title, year = year).toJson().put("at", at).put("index", index)
            .put("position", position).put("duration", 100L)

    @Test fun recentSourceReplacesPreviousAndCanResumeFromEitherSource() {
        val map = JSONObject().put("a/1", record("a", "1", "  Ｆilm ", "2024", 10))
        CtWatchHistory.merge(map, "b/3", record("b", "3", "film", "2024", 20, 2, 48), false)
        assertEquals(1, map.length())
        assertFalse(map.has("a/1"))
        val recent = CtWatchHistory.find(map, CtVideo("c", "9", "Film", year = "2024"))
        assertEquals("b", recent?.optString("sourceKey"))
        assertEquals(2 to 48000L, ctResume(recent, 5))
    }

    @Test fun migrationKeepsNewestAndDoesNotRewindOnOlderImport() {
        val map = CtWatchHistory.migrate(JSONObject()
            .put("a/1", record("a", "1", "同名影片", at = 100))
            .put("b/2", record("b", "2", "同名影片", at = 200, position = 67)))
        assertEquals(1, map.length())
        CtWatchHistory.merge(map, "c/3", record("c", "3", "同名影片", at = 50), true)
        assertEquals(1, map.length())
        assertEquals(67L, map.getJSONObject("b/2").getLong("position"))
    }

    @Test fun differentReleaseYearsAndAmbiguousUnknownYearsRemainSeparate() {
        val old = JSONObject()
            .put("a/1", record("a", "1", "同名", "1999", 10))
            .put("b/2", record("b", "2", "同名", "2024", 20))
            .put("c/3", record("c", "3", "同名", at = 30))
        val map = CtWatchHistory.migrate(old)
        assertEquals(3, map.length())
        assertEquals("a", CtWatchHistory.find(map, CtVideo("other", "x", "同名", year = "1999"))?.optString("sourceKey"))
    }

    @Test fun distinctTitlesAndBlankTitlesRemainIndependent() {
        val map = CtWatchHistory.migrate(JSONObject()
            .put("a/1", record("a", "1", "未命名"))
            .put("b/2", record("b", "2", "未命名"))
            .put("c/3", record("c", "3", "另一部")))
        assertEquals(3, map.length())
    }
}
