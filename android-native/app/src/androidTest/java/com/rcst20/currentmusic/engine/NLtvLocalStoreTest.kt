package com.rcst20.currentmusic.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NLtvLocalStoreTest {
    @Test fun localDataPersistsAndBackupRoundTripsWithoutAccount() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = Long.MAX_VALUE - 1
        val prefs = context.getSharedPreferences("openct_data_$scope", 0)
        prefs.edit().clear().commit()
        try {
            val film = CtVideo("sample", "1", "Film")
            val catalog = CtVideo("", "2", "Catalog", subjectId = "2", subjectSite = "douban")
            val store = OpenCtStore(context, scope)
            store.put("favorites", film.key, film.toJson())
            store.put("favorites", catalog.key, catalog.toJson())
            store.setList("searchHistory", listOf("Film"))
            val reopened = OpenCtStore(context, scope)
            assertEquals(2, reopened.map("favorites").size)
            assertEquals(listOf("Film"), reopened.list("searchHistory"))
            val backup = reopened.export()
            assertTrue(backup.contains("NLtv"))
            reopened.clear("favorites")
            assertTrue(reopened.map("favorites").isEmpty())
            assertEquals(2, reopened.import(backup))
            assertNotNull(reopened.entry("favorites", catalog.key))
            reopened.put("favorites", film.key, null)
            assertNull(reopened.entry("favorites", film.key))
        } finally { prefs.edit().clear().commit() }
    }
}
