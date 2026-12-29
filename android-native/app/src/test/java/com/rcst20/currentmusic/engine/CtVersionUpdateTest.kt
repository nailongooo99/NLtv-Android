package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtVersionUpdateTest {
    @Test fun versionIsExactAfterWhitespaceAndBom() {
        assertEquals("1.0", CtUpdateProtocol.version("\uFEFF 1.0\n"))
        assertTrue(CtReleaseRules.matches("1.0", "1.0"))
        assertFalse(CtReleaseRules.matches("1.0", "1.0.0"))
        assertFalse(CtReleaseRules.matches("1.0", "0.8.12"))
        for (raw in listOf("", "<html>1.0</html>", "1.0\n1.1")) {
            assertTrue(runCatching { CtUpdateProtocol.version(raw) }.isFailure)
        }
    }

    @Test fun manifestPreservesChannelOrderAndOptionalHash() {
        val hash = "ab".repeat(32)
        val raw = """[{"新版本更新内容":"修复问题，提升稳定性","channels":[
            {"name":"服务器1","url":"https://example.com/nltv.apk"},
            {"name":"网盘1","url":"https://example.org/download","sha256":"$hash"}]}]"""
        val parsed = CtUpdateProtocol.offer(raw)
        assertEquals("修复问题，提升稳定性", parsed.notes)
        assertEquals(listOf("服务器1", "网盘1"), parsed.channels.map { it.name })
        assertNull(parsed.channels[0].sha256)
        assertEquals(hash, parsed.channels[1].sha256)
        val global = CtUpdateProtocol.offer(raw.replace("\"channels\":[", "\"sha256\":\"$hash\",\"channels\":["))
        assertEquals(hash, global.channels[0].sha256)
    }

    @Test fun rejectsBadManifestsAndUnsafeChannelUrls() {
        val good = """[{"新版本更新内容":"更新","channels":[{"name":"服务器","url":"https://example.com/app.apk"}]}]"""
        for (raw in listOf("[]", "{}", good.replace("https://", "http://"),
            good.replace("https://", "file://"), good.replace("example.com", "u:p@example.com"),
            good.replace("\"channels\":[", "\"sha256\":\"bad\",\"channels\":["))) {
            assertTrue(raw, runCatching { CtUpdateProtocol.offer(raw) }.isFailure)
        }
    }
}
