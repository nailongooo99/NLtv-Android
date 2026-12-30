package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtDiscoveryPaginationTest {
    private fun page(start: Int, n: Int) = (start until start + n).map { json("id" to "$it", "title" to "影片 $it") }
    @Test fun tenShelvesAndUncappedUniquePages() {
        assertEquals(listOf("热门电影", "热门剧集", "高分电影", "华语剧", "美剧", "日剧", "韩剧", "动漫", "纪录片", "综艺"),
            ctHomeShelves.map { it.label })
        var rows = emptyList<org.json.JSONObject>()
        repeat(5) { index -> rows = rows + ctDiscoveryFresh(rows, page(index * 10, 10)) }
        assertEquals(50, rows.size)
        assertTrue(ctDiscoveryFresh(rows, page(0, 10)).isEmpty())
        assertEquals(5, ctDiscoveryFresh(rows, page(45, 10)).size)
        assertTrue(ctDiscoveryFresh(rows, emptyList()).isEmpty())
    }
}
