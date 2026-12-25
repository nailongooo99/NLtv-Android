package com.rcst20.currentmusic.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CtPrivacyIsolationTest {
    @Test fun markedLegacyRecordsMoveWithoutSharingOtherRecords() {
        // Test APK context, not the installed user's main application preferences.
        val context = InstrumentationRegistry.getInstrumentation().context
        val publicPrefs = context.getSharedPreferences("openct_data_$NLTV_LOCAL_OWNER", 0)
        val privatePrefs = context.getSharedPreferences("openct_data_$NLTV_PRIVATE_OWNER", 0)
        publicPrefs.edit().clear().commit(); privatePrefs.edit().clear().commit()
        try {
            val publicStore = OpenCtStore(context, NLTV_LOCAL_OWNER)
            val privateStore = OpenCtStore(context, NLTV_PRIVATE_OWNER)
            val ordinary = CtVideo("ordinary", "1", "Public sample")
            val marked = CtVideo("marked", "2", "Private sample")
            publicStore.put("favorites", ordinary.key, ordinary.toJson())
            publicStore.put("favorites", marked.key, marked.toJson())
            publicStore.put("watch", marked.key, marked.toJson().put("position", 42))
            publicStore.setList("searchHistory", listOf("public query"))
            privateStore.setList("searchHistory", listOf("private query"))
            publicStore.moveMarkedTo(privateStore, setOf("marked"))
            assertNotNull(publicStore.entry("favorites", ordinary.key))
            assertNull(publicStore.entry("favorites", marked.key))
            assertNotNull(privateStore.entry("favorites", marked.key))
            assertNull(privateStore.entry("favorites", ordinary.key))
            assertEquals(42, privateStore.entry("watch", marked.key)?.optInt("position"))
            assertEquals(listOf("public query"), publicStore.list("searchHistory"))
            assertEquals(listOf("private query"), privateStore.list("searchHistory"))
            assertTrue(runCatching { publicStore.import(privateStore.export()) }.isFailure)
            assertTrue(runCatching { privateStore.import(publicStore.export()) }.isFailure)
        } finally {
            publicPrefs.edit().clear().commit(); privatePrefs.edit().clear().commit()
        }
    }
}
