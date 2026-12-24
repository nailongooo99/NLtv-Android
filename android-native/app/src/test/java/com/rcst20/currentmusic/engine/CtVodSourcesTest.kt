package com.rcst20.currentmusic.engine

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CtVodSourcesTest {
    @Test fun dedupSlashButPreserveDifferentPathsAndProtocols() {
        val rows = CtVodSources.import("""
            A,https://example.com/api.php/provide/vod/
            A duplicate,https://example.com/api.php/provide/vod
            A second,https://example.com/api.php/provide/vod/from/hls
            A http,http://example.com/api.php/provide/vod
        """.trimIndent())
        assertEquals(3, rows.size)
        assertEquals(3, rows.map { it.value("key") }.distinct().size)
        assertEquals(CtVodSources.key("https://example.com/api.php/provide/vod/"),
            CtVodSources.key("https://example.com/api.php/provide/vod"))
    }

    @Test fun jsonImportSupportsCollectionsAndRejectsExecutableSitesAndUserInfo() {
        val rows = CtVodSources.import("""{"sites":[
            {"name":"JSON","type":1,"api":"https://example.com/api"},
            {"name":"XML","type":0,"api":"https://example.com/xml"},
            {"name":"Spider","type":3,"api":"https://example.com/spider"},
            {"name":"Invalid","api":"https://user:password@example.com/api"}]}""")
        assertEquals(2, rows.size)
        val libretv = CtVodSources.import("""{"api_site":{"a":{"name":"A","api":"https://a.example/api"}},
            "adult_api_site":{"b":{"name":"B","api":"https://b.example/api"}}}""")
        assertEquals(2, libretv.size)
        assertTrue(libretv[1].optBoolean("isAdult"))
        assertFalse(libretv[1].optBoolean("defaultEnabled"))
        assertThrows(IllegalArgumentException::class.java) {
            CtVodSources.import("javascript:alert(1)")
        }
    }

    @Test fun xmlAndJsonNormalizeWithoutExecutingMarkup() {
        val xml = """<?xml version="1.0"?><rss><list pagecount="2"><video>
            <id>7</id><name>Sample</name><pic>https://example.com/a.jpg</pic><year>2024</year>
            <dl><dd flag="hls"><![CDATA[Episode 1${'$'}https://example.com/e1.m3u8]]></dd></dl>
            </video></list></rss>"""
        val doc = CtVodClient.parseResponse(xml)
        assertEquals(2, doc.getInt("pagecount"))
        val row = doc.getJSONArray("list").getJSONObject(0)
        assertEquals("7", row.getString("vod_id"))
        assertEquals("Sample", row.getString("vod_name"))
        assertEquals(1, CtVodClient.episodes(row, "https://example.com/api").size)
        assertThrows(java.io.IOException::class.java) {
            CtVodClient.parseResponse("<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///etc/passwd'>]><rss>&e;</rss>")
        }
        assertThrows(java.io.IOException::class.java) { CtVodClient.parseResponse("<html>error</html>") }
    }

    @Test fun choosesOnePlayableLineAndKeepsOriginalEpisodeLabels() {
        val separator = "\$\$\$"
        val row = json("vod_play_url" to ("EP1\$https://example.com/watch.html" + separator +
            "EP1\$https://example.com/a.m3u8#EP2\$https://example.com/b.m3u8"))
        val episodes = CtVodClient.episodes(row, "https://example.com/api")
        assertEquals(listOf("EP1", "EP2"), episodes.map { it.title })
        assertEquals("https://example.com/a.m3u8", episodes.first().url)
    }

    @Test fun liveTxtAndM3uSupportGroupsAndAlternativeLines() {
        val txt = """News,#genre#
            Channel,https://example.com/a.m3u8#https://example.com/b.m3u8
            Channel,https://example.com/a.m3u8
            Invalid,javascript:alert(1)""".trimIndent()
        val channels = CtLivePlaylist.parse(txt, "https://example.com/list.txt")
        assertEquals(2, channels.size)
        assertTrue(channels.all { it.group == "News" })
        val m3u = """#EXTM3U
            #EXTINF:-1 group-title="News, TV",Channel
            /a.m3u8""".trimIndent()
        assertEquals("News, TV", CtLivePlaylist.parse(m3u, "https://example.com/list.m3u").single().group)
    }

    @Test fun browseUsesQueryEncodingFiltersMarkedRowsAndPreservesSourceIdentity() = runBlocking {
        val held = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverCert = HandshakeCertificates.Builder().heldCertificate(held).build()
        val clientCert = HandshakeCertificates.Builder().addTrustedCertificate(held.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCert.sslSocketFactory(), false)
            server.start()
            server.enqueue(MockResponse().setBody("""{"list":[
                {"vod_id":"10","vod_name":"Sample","type_name":"电影","vod_year":"2025"},
                {"vod_id":"11","vod_name":"Hidden","type_name":"成人"}],"pagecount":4}"""))
            val client = CtVodClient(OkHttpClient.Builder()
                .sslSocketFactory(clientCert.sslSocketFactory(), clientCert.trustManager).build())
            val source = json("key" to "vod_test", "name" to "Test", "url" to server.url("/api").toString())
            val result = client.browse(source, 2, "中文 & test", filterAdult = true)
            assertEquals(4, result.pageCount)
            assertEquals("vod_test/10", result.videos.single().key)
            val request = server.takeRequest()
            assertEquals("中文 & test", request.requestUrl!!.queryParameter("wd"))
            assertEquals("2", request.requestUrl!!.queryParameter("pg"))
            assertNull(request.getHeader("Authorization"))
        }
    }
}
