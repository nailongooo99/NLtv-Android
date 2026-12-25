package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtPrivacyAuthorizationTest {
    @Test fun identifierIsStableScopedAndSixteenHexCharacters() {
        val id = CtPrivacyAuthorization.identifier("a123b456c789d012")
        assertTrue(id.matches(Regex("[0-9a-f]{16}")))
        assertEquals(id, CtPrivacyAuthorization.identifier("a123b456c789d012"))
        assertNotEquals(id, CtPrivacyAuthorization.identifier("a123b456c789d013"))
    }

    @Test fun authorizationRequiresWholeLineNotSubstring() {
        val id = CtPrivacyAuthorization.identifier("sample")
        assertTrue(CtPrivacyAuthorization.matches("\uFEFF$id\r\n0123456789abcdef\n", id))
        assertTrue(CtPrivacyAuthorization.matches("  ${id.uppercase()}  \n", id))
        assertFalse(CtPrivacyAuthorization.matches("prefix$id\n", id))
        assertFalse(CtPrivacyAuthorization.matches("- $id\n", id))
        assertFalse(CtPrivacyAuthorization.matches("https://example.org/$id", id))
        assertFalse(CtPrivacyAuthorization.matches("", id))
        assertFalse(CtPrivacyAuthorization.matches(id, ""))
    }

    @Test fun grantsAreForegroundOnlyAndResetTogether() {
        try {
            CtPrivacySession.closeAll()
            CtPrivacySession.foreground(false)
            CtPrivacySession.grantPrivate(); CtPrivacySession.relaxFilter()
            assertFalse(CtPrivacySession.state.value.open)
            assertFalse(CtPrivacySession.state.value.filterRelaxed)
            CtPrivacySession.foreground(true)
            CtPrivacySession.grantPrivate(); CtPrivacySession.relaxFilter()
            assertTrue(CtPrivacySession.state.value.open)
            assertTrue(CtPrivacySession.state.value.filterRelaxed)
            CtPrivacySession.closePrivate()
            assertFalse(CtPrivacySession.state.value.open)
            assertTrue(CtPrivacySession.state.value.filterRelaxed)
            CtPrivacySession.closeAll()
            assertFalse(CtPrivacySession.state.value.filterRelaxed)
        } finally {
            CtPrivacySession.closeAll()
            CtPrivacySession.foreground(false)
        }
    }
}
