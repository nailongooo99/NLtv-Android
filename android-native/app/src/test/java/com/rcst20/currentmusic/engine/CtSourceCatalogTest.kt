package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtSourceCatalogTest {
    @Test fun sameEndpointDifferentSlashDeduplicates() {
        val result = CtSourceCatalog.parse("""[{"name":"A","api":"https://example.com/vod/"},{"name":"B","url":"https://example.com/vod"}]""")
        assertEquals(1, result.size)
        assertEquals(CtSourceCatalog.key("https://example.com/vod"), result.first().value("key"))
    }

    @Test fun sameNameDifferentEndpointsRemainSeparate() {
        val result = CtSourceCatalog.parse("""{"api_site":{"a":{"name":"A","api":"https://example.com/vod"},"b":{"name":"A","api":"https://other.example/vod"}}}""")
        assertEquals(2, result.size)
        assertNotEquals(result[0].value("key"), result[1].value("key"))
    }

    @Test fun credentialsAndExecutablePluginsRejected() {
        val result = CtSourceCatalog.parse("""{"sites":[{"name":"invalid","api":"https://user:pass@example.com/vod"},{"name":"plugin","type":3,"api":"https://example.com/a.js"},{"name":"valid","type":1,"api":"https://example.com/vod"}]}""")
        assertEquals(1, result.size)
        assertEquals("valid", result.first().value("name"))
    }

    @Test fun multipleBaseUrlsAndPlainText() {
        assertEquals(2, CtSourceCatalog.parse("""{"sources":[{"name":"A","baseUrls":["https://a.example/vod","https://b.example/vod"]}]}""").size)
        assertEquals(1, CtSourceCatalog.parse("Test,https://example.com/vod").size)
    }

    @Test fun textPlaylistPreservesDifferentStreams() {
        val channels = OpenCtApi.parseM3u("News,#genre#\nChannel,https://example.com/a.m3u8\nChannel,https://example.com/b.m3u8", "https://example.com/list.txt")
        assertEquals(2, channels.size)
        assertEquals("News", channels.first().group)
    }

    @Test fun jsonMacCmsDecodesNestedList() {
        val src = json("key" to "test", "name" to "Test")
        val adapter = CtDirectVod()
        val doc = adapter.decode("""{"data":{"list":[{"vod_id":"42","vod_name":"Example","vod_year":"2024"}]}}""")
        val row = doc.getJSONArray("list").getJSONObject(0)
        assertEquals("42", adapter.video(row, src).id)
        assertEquals("Example", adapter.video(row, src).title)
    }
}
