package com.rcst20.currentmusic.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CtV1SettingsAndCleanupTest {
    @Test fun perSpaceSettingsAndAllCleanupCombinations() {
        // Use instrumentation APK preferences, never the user's installed application data.
        val context = InstrumentationRegistry.getInstrumentation().context
        val publicPrefs = context.getSharedPreferences("openct_data_$NLTV_LOCAL_OWNER", 0)
        val privatePrefs = context.getSharedPreferences("openct_data_$NLTV_PRIVATE_OWNER", 0)
        publicPrefs.edit().clear().commit()
        privatePrefs.edit().clear().commit()
        try {
            val public = OpenCtStore(context, NLTV_LOCAL_OWNER)
            val initial = OpenCtStore(context, NLTV_PRIVATE_OWNER)
            val pages = listOf("home", "discover", "search", "vod", "favorites")
            assertTrue(pages.all { initial.columns(it) == 3 && public.columns(it) == 3 })
            initial.setColumns("home", 5); initial.setColumns("search", 2)
            initial.setSourceRoute("test", "vpn")
            val reopened = OpenCtStore(context, NLTV_PRIVATE_OWNER)
            assertEquals(5, reopened.columns("home")); assertEquals(2, reopened.columns("search"))
            assertEquals(3, reopened.columns("discover")); assertEquals(3, public.columns("home"))
            assertEquals("vpn", reopened.sourceRoute("test")); assertEquals("", public.sourceRoute("test"))
            val film = CtVideo("test", "1", "Test")
            public.put("watch", film.key, film.toJson().put("position", 5))
            public.setList("searchHistory", listOf("public"))
            for (watch in listOf(false, true)) for (search in listOf(false, true)) {
                val store = OpenCtStore(context, NLTV_PRIVATE_OWNER)
                store.setSetting("clearWatchOnExit", watch); store.setSetting("clearSearchOnExit", search)
                store.put("watch", film.key, film.toJson().put("position", 5))
                store.put("favorites", film.key, film.toJson())
                store.setList("searchHistory", listOf("private"))
                store.markPrivateOpen()
                // Simulate process death: reload the interrupted session from persisted preferences.
                OpenCtStore(context, NLTV_PRIVATE_OWNER).finishPrivateSession()
                val after = OpenCtStore(context, NLTV_PRIVATE_OWNER)
                assertEquals(watch, after.map("watch").isEmpty())
                assertEquals(search, after.list("searchHistory").isEmpty())
                assertEquals(1, after.map("favorites").size)
                after.finishPrivateSession() // idempotent
                assertEquals(watch, after.map("watch").isEmpty())
            }
            val afterPublic = OpenCtStore(context, NLTV_LOCAL_OWNER)
            assertEquals(1, afterPublic.map("watch").size)
            assertEquals(listOf("public"), afterPublic.list("searchHistory"))
        } finally {
            publicPrefs.edit().clear().commit()
            privatePrefs.edit().clear().commit()
        }
    }
}
