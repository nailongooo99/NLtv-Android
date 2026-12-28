package com.rcst20.currentmusic.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class CtCouiControlsTest {
    @Test
    fun progressIsFiniteAndWithinTrack() {
        val cases = listOf(
            -1f to 0f, -0f to 0f, 0f to 0f, .0001f to .0001f,
            .5f to .5f, .9999f to .9999f, 1f to 1f, 2f to 1f,
            Float.NaN to 0f, Float.POSITIVE_INFINITY to 0f, Float.NEGATIVE_INFINITY to 0f,
        )
        cases.forEach { (input, expected) -> assertEquals(expected, ctSafeProgress(input), 0f) }
    }

    @Test
    fun selectedIndexFollowsStableIdWithoutInventingSelection() {
        assertEquals(1, ctChoiceIndex(listOf("a", "b"), "b"))
        assertEquals(0, ctChoiceIndex(listOf("b", "a"), "b"))
        assertEquals(-1, ctChoiceIndex(listOf("a"), "b"))
        assertEquals(-1, ctChoiceIndex(emptyList(), "b"))
        assertEquals(0, ctChoiceIndex(listOf("", "a"), ""))
    }
}
