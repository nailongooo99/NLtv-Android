package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtPrivacyAuthorizationTest {
    @Test fun identifierUsesThirtyHexCharactersAndFreshRandomness() {
        val timestamp = 1_735_689_600_000L
        val ids = (1..10_000).map { CtPrivacyIdentifier.generate("a123b456c789d012", timestamp) }
        assertTrue(ids.all { it.matches(Regex("[0-9a-f]{30}")) })
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun authorizationRequiresWholeLineNotSubstring() {
        val id = CtPrivacyIdentifier.generate("sample", 1_735_689_600_000L)
        assertTrue(CtPrivacyAuthorization.matches("\uFEFF$id\r\n0123456789abcdef\n", id))
        assertTrue(CtPrivacyAuthorization.matches("  ${id.uppercase()}  \n", id))
        assertFalse(CtPrivacyAuthorization.matches("prefix$id\n", id))
        assertFalse(CtPrivacyAuthorization.matches("- $id\n", id))
        assertFalse(CtPrivacyAuthorization.matches("https://example.org/$id", id))
        assertFalse(CtPrivacyAuthorization.matches("", id))
        assertFalse(CtPrivacyAuthorization.matches(id, ""))
        assertFalse(CtPrivacyAuthorization.matches("0123456789abcdef", "0123456789abcdef"))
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
