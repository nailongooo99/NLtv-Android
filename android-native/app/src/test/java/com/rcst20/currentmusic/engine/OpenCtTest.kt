package com.rcst20.currentmusic.engine

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenCtTest {
    @Test fun resumeAdvancesOnlyCompletedEpisodesAndClampsChangedEpisodeCount() {
        assertEquals(2 to 45_000L, ctResume(json("index" to 2, "position" to 45, "duration" to 100), 8))
        assertEquals(3 to 0L, ctResume(json("index" to 2, "position" to 95, "duration" to 100), 8))
        assertEquals(0 to 0L, ctResume(json("index" to 7, "position" to 100, "duration" to 100), 8))
        assertEquals(1 to 45_000L, ctResume(json("index" to 7, "position" to 45, "duration" to 100), 2))
        assertEquals(0 to 0L, ctResume(null, 0))
    }
    @Test fun m3uParsesGroupsRelativeUrlsAndRejectsOtherSchemes() {
        val channels = OpenCtApi.parseM3u("""
            #EXTM3U
            #EXTINF:-1 tvg-name="Channel A" group-title="News" tvg-logo="https://example.com/logo.png",News A
            /live/a.m3u8
            #EXTINF:-1 group-title="News",News A
            https://example.com/duplicate.m3u8
            #EXTINF:-1 group-title="Kids",Kids
            https://example.com/kids.m3u8
            #EXTINF:-1,Invalid
            javascript:alert(1)
        """.trimIndent(), "https://example.com/playlist/list.m3u")
        assertEquals(2, channels.size)
        assertEquals("https://example.com/live/a.m3u8", channels[0].url)
        assertEquals("News", channels[0].group)
        assertEquals("Kids", channels[1].name)
    }
    @Test fun searchHandlesBothStreamedAndCoalescedResultsWithoutDuplicates() = withServer { server, api ->
        server.enqueue(MockResponse().setBody("""
            {"type":"source","sourceKey":"env_1","ok":true,"list":[{"sourceKey":"env_1","vodId":"42","name":"Movie"}]}
            {"type":"done","list":[{"sourceKey":"env_1","vodId":"42","name":"Movie"},{"sourceKey":"env_2","vodId":"99","name":"Movie"}],"failures":[]}
        """.trimIndent()))
        var first = 0
        val result = api.search("Movie", listOf(json("key" to "env_1", "url" to "https://source.example/api"), json("key" to "env_2", "url" to "https://source2.example/api")), false) { first++ }
        assertEquals(2, first); assertEquals(2, result.videos.size)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/ct/api/search?stream=1", request.path)
        assertNull(request.getHeader("Authorization"))
        assertEquals("identity", request.getHeader("Accept-Encoding"))
        val source = JSONObject(request.body.readUtf8()).getJSONArray("sources").getJSONObject(0)
        assertEquals("https://source.example/api", source.getString("url"))
        server.enqueue(MockResponse().setBody("""{"type":"done","list":[{"sourceKey":"env_3","vodId":"1","name":"Film"}],"failures":[]}"""))
        assertEquals(1, api.search("Film", listOf(json("key" to "env_3")), false) {}.videos.size)
    }
    @Test fun publicRequestsNeverCarryCurrentCredentialsOrFollowRedirects() = withServer { server, api ->
        try { api.call("/sync"); fail("must reject removed sync endpoint") } catch (_: IllegalArgumentException) { }
        server.enqueue(MockResponse().setBody("{}"))
        api.call("/api/status")
        assertNull(server.takeRequest().getHeader("Authorization"))
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/redirect")))
        try { api.call("/api/status"); fail("must reject redirect") } catch (e: ApiError) { assertEquals(302, e.status) }
    }

    private fun withServer(block: suspend (MockWebServer, OpenCtApi) -> Unit) = runBlocking {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverCert = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCert = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCert.sslSocketFactory(), false); server.start()
            val client = OkHttpClient.Builder().sslSocketFactory(clientCert.sslSocketFactory(), clientCert.trustManager).build()
            block(server, OpenCtApi(server.url("/"), client))
        }
    }
}
