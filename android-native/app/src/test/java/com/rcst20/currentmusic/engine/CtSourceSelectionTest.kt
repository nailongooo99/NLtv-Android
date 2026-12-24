package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtSourceSelectionTest {
    private val regular = setOf("regular", "regular-alias")
    private val adult = setOf("adult", "adult-alias")
    private val all = regular + adult

    @Test fun disableAllIsStickyForLateArrivingSources() {
        val disabled = CtSourceSelection().all(all, false)
        assertFalse(disabled.isEnabled(regular, true, false))
        assertFalse(disabled.isEnabled(adult, true, true))
        assertFalse(disabled.isEnabled(setOf("late"), true, false))
        val manual = disabled.withKeys(regular, true)
        assertTrue(manual.isEnabled(regular, false, false))
        assertFalse(manual.isEnabled(adult, true, true))
        assertTrue(manual.enabled.intersect(manual.disabled).isEmpty())
    }

    @Test fun adultOperationsLeaveRegularOverridesAloneAndAreIdempotent() {
        val initial = CtSourceSelection().withKeys(regular, false)
        val opened = initial.adult(adult, true)
        assertTrue(opened.isEnabled(adult, false, true))
        assertFalse(opened.isEnabled(regular, true, false))
        assertEquals(opened, opened.adult(adult, true))
        val closed = opened.adult(adult, false)
        assertFalse(closed.isEnabled(adult, true, true))
        assertFalse(closed.isEnabled(regular, true, false))
        assertEquals(closed, closed.adult(adult, false))
        assertTrue(closed.enabled.intersect(closed.disabled).isEmpty())
    }

    @Test fun enableAllClearsDisableAllAndIndividualOpposingKeys() {
        val enabled = CtSourceSelection().all(all, false).all(all, true)
        assertTrue(enabled.isEnabled(regular, false, false))
        assertTrue(enabled.isEnabled(adult, false, true))
        assertFalse(enabled.disableUnlisted)
        assertFalse(enabled.isEnabled(setOf("new-adult"), false, true))
    }

    @Test fun enablingAdultsAfterDisableAllDoesNotEnableOrdinarySources() {
        val selection = CtSourceSelection().all(all, false).adult(adult, true)
        assertTrue(selection.isEnabled(adult, false, true))
        assertFalse(selection.isEnabled(regular, true, false))
        assertFalse(selection.isEnabled(setOf("late"), true, false))
    }
}
