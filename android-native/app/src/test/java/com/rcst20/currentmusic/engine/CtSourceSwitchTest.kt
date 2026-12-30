package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtSourceSwitchTest {
    private val film = CtVideo("a", "1", " 示例影片 ", year = "2024")
    private fun detail(source: String, vararg titles: String) = CtDetail(film.copy(source = source),
        titles.mapIndexed { i, title -> CtEpisode(i.toString(), title, "https://example.com/video.mp4") }, "")
    @Test fun onlySameTitleAndCompatibleIdentity() {
        assertTrue(ctSwitchSameWork(film, film.copy(source = "b", title = "示例影片")))
        assertFalse(ctSwitchSameWork(film, film.copy(title = "示例影片2")))
        assertFalse(ctSwitchSameWork(film, film.copy(year = "2023")))
        assertTrue(ctSwitchSameWork(film, film.copy(year = "")))
        assertFalse(ctSwitchSameWork(film.copy(subjectSite = "douban", subjectId = "1"),
            film.copy(subjectSite = "douban", subjectId = "2")))
    }
    @Test fun episodeMatchPreservesOnlyConfirmedPosition() {
        val old = detail("a", "第01集", "第02集", "第03集")
        assertEquals(1, ctSwitchEpisode(old, detail("b", "第1集", "EP2", "第3集"), 1))
        assertEquals(0, ctSwitchEpisode(old, detail("b", "第2集", "第1集"), 1))
        assertNull(ctSwitchEpisode(old, detail("b", "第1集"), 2))
        assertNull(ctSwitchEpisode(old, detail("b", "第2集", "第2集"), 1))
        assertNull(ctSwitchEpisode(null, detail("b", "正片"), 0))
        assertEquals(0, ctSwitchEpisode(detail("a", "正片"), detail("b", "HD"), 0))
    }
}
