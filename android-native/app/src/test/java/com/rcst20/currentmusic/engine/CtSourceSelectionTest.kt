package com.rcst20.currentmusic.engine

import org.junit.Assert.*
import org.junit.Test

class CtSourceSelectionTest {
    private val normal = json("key" to "normal", "defaultEnabled" to true)
    private val adult = json("key" to "adult", "isAdult" to true, "defaultEnabled" to false)
    private val later = json("key" to "later", "defaultEnabled" to true)
    private val laterAdult = json("key" to "later-adult", "isAdult" to true, "defaultEnabled" to false)
    private val sources = listOf(normal, adult)

    @Test fun firstUseEnablesEachSpacesEligibleSourcesButExplicitOffSurvives() {
        val fresh = CtSourceSelection()
        assertTrue(fresh.isEnabled(normal))
        assertTrue(fresh.isEnabled(adult))
        assertTrue(fresh.isEnabled(laterAdult))
        val off = fresh.withSources(listOf(adult), false)
        assertFalse(off.isEnabled(adult))
        assertTrue(off.isEnabled(normal))
        assertTrue(CtSourceSelection().bulk(sources, CtSourceBulk.ENABLE_ALL).isEnabled(laterAdult))
    }

    @Test fun disableAllCoversLateDiscoveryAndExplicitToggle() {
        val off = CtSourceSelection().bulk(sources, CtSourceBulk.DISABLE_ALL)
        assertFalse(off.isEnabled(normal))
        assertFalse(off.isEnabled(adult))
        assertFalse(off.isEnabled(later))
        assertFalse(off.isEnabled(laterAdult))
        assertTrue(off.withSources(listOf(normal), true).isEnabled(normal))
        assertFalse(off.withSources(listOf(normal), true).isEnabled(adult))
    }

    @Test fun adultOperationsPreserveOrdinaryPreferenceAndLastActionWins() {
        val off = CtSourceSelection().bulk(sources, CtSourceBulk.DISABLE_ALL)
        val adultOnly = off.bulk(sources, CtSourceBulk.ENABLE_ADULT)
        assertTrue(adultOnly.isEnabled(adult))
        assertTrue(adultOnly.isEnabled(laterAdult))
        assertFalse(adultOnly.isEnabled(normal))
        assertFalse(adultOnly.isEnabled(later))
        val all = adultOnly.bulk(sources, CtSourceBulk.ENABLE_ALL)
        assertTrue(all.isEnabled(normal)); assertTrue(all.isEnabled(adult))
        val filtered = all.bulk(sources, CtSourceBulk.DISABLE_ADULT)
        assertTrue(filtered.isEnabled(normal)); assertFalse(filtered.isEnabled(adult))
        assertFalse(filtered.isEnabled(laterAdult))
        assertTrue(filtered.withSources(listOf(adult), true).isEnabled(adult))
    }

    @Test fun canonicalKeySurvivesRemoteIdentityAndOverrideIsUnambiguous() {
        val url = "https://example.com/api/"
        val local = json("key" to CtVodSources.key(url), "url" to url, "localVod" to true)
        val remote = json("key" to "legacy", "url" to url, "localVod" to true)
        val off = CtSourceSelection().withSources(listOf(remote), false)
        assertFalse(off.isEnabled(local))
        val on = off.withSources(listOf(remote), true)
        assertTrue(on.isEnabled(local)); assertTrue(on.isEnabled(remote))
        assertTrue(on.enabled.intersect(on.disabled).isEmpty())
    }
}
