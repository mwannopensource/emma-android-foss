package com.wannlabs.emma.launcher

import com.wannlabs.emma.ui.components.WannlabsAppsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherCatalogTest {

    @Test
    fun allWannlabsAppsResolveVisualsAndKeys() {
        assertTrue(WannlabsAppsCatalog.ALL_APPS.size >= 18)
        WannlabsAppsCatalog.ALL_APPS.forEach { app ->
            assertNotNull(LauncherCatalog.findWannlabsApp(app.key))
            assertNotNull(LauncherCatalog.visualForWannlabs(app.key))
        }
    }

    @Test
    fun togglePinnedKeyAddsRemovesAndCapsProperly() {
        val initial = listOf("wl:mail", "wl:drive")
        val added = LauncherCatalog.togglePinnedKey(initial, "pkg:com.spotify.music")
        assertTrue(added.contains("pkg:com.spotify.music"))

        val removed = LauncherCatalog.togglePinnedKey(added, "wl:mail")
        assertFalse(removed.contains("wl:mail"))
        assertEquals(2, removed.size)
    }

    @Test
    fun filtersWannlabsAndInstalledAppsCaseInsensitively() {
        assertTrue(LauncherCatalog.filterWannlabs("video").any { it.key == "film" })
        val apps = listOf(
            InstalledLauncherApp("com.spotify.music", ".Main", "Spotify"),
            InstalledLauncherApp("com.whatsapp", ".Home", "WhatsApp")
        )
        val filtered = LauncherCatalog.filterInstalledApps(apps, "spot")
        assertEquals(1, filtered.size)
        assertEquals("Spotify", filtered.first().label)
    }

    @Test
    fun resolvesDockLabelsAccentThemesAndIconShapes() {
        assertEquals("Olvie Phone", LauncherCatalog.labelForDockSlot("builtin:phone"))
        assertEquals("Mail", LauncherCatalog.labelForDockSlot("wl:mail"))
        assertEquals(
            "Spotify",
            LauncherCatalog.labelForDockSlot(
                "pkg:com.spotify.music",
                listOf(InstalledLauncherApp("com.spotify.music", ".Main", "Spotify"))
            )
        )
        assertNotNull(LauncherCatalog.accentColorForTheme("teal"))
        assertNotNull(LauncherCatalog.iconShapeForKey("squircle"))
    }
}
