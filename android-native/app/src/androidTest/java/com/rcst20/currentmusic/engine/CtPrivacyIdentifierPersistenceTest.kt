package com.rcst20.currentmusic.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CtPrivacyIdentifierPersistenceTest {
    @Test fun identifierIsPersistedBeforeReturning() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = CtPrivacyAuthorization.id(context)
        assertTrue(id.matches(Regex("[0-9a-f]{30}")))
        assertEquals(id, CtPrivacyAuthorization.id(context))
        val file = android.util.AtomicFile(java.io.File(context.noBackupFilesDir, "nltv_privacy_id_v2"))
        assertEquals(id, file.readFully().toString(Charsets.UTF_8))
    }
}
