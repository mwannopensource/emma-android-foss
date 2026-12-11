package com.wannlabs.emma.core

import com.wannlabs.emma.auth.WannlabsMailSetupClient
import com.wannlabs.emma.launcher.LauncherCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WannamiaOsRuntimeTest {

    @Test
    fun formatsWannamiaOsAndStockAndroidLabelsCorrectly() {
        val wannamia = WannamiaOsInfo(
            isWannamiaOs = true,
            version = "1.0.0-Ember",
            codename = "Ember",
            hasWriteSecureSettings = true,
            hasPrivilegedInstaller = true,
            nativeShadeEnabled = true
        )
        assertEquals(
            "Wannamia OS 1.0.0-Ember · Android 15 (API 35)",
            WannamiaOsRuntime.formatOsVersionLabel(wannamia, "15", 35)
        )

        val stock = WannamiaOsInfo(
            isWannamiaOs = false,
            version = "",
            codename = "Ember",
            hasWriteSecureSettings = false,
            hasPrivilegedInstaller = false,
            nativeShadeEnabled = false
        )
        assertEquals(
            "Android 15 (API 35)",
            WannamiaOsRuntime.formatOsVersionLabel(stock, "15", 35)
        )
    }

    @Test
    fun wannamiaStoreIsAvailableInLauncherCatalog() {
        assertTrue(LauncherCatalog.DEFAULT_PINNED_SHORTCUTS.contains("builtin:store"))
        assertEquals("Wannamia Store", LauncherCatalog.findBuiltinApp("builtin:store")?.label)
        assertTrue(LauncherCatalog.filterBuiltinApps("wannamia").any { it.key == "builtin:store" })
        assertTrue(LauncherCatalog.filterBuiltinApps("store").any { it.key == "builtin:store" })
    }

    @Test
    fun validatesWannlabsEmailHandlesForFreeSetupWizard() {
        assertEquals("alex", WannlabsMailSetupClient.normalizeHandle(" Alex@wannlabs.com "))
        assertNull(WannlabsMailSetupClient.validateHandle("alex.dev"))
        assertNull(WannlabsMailSetupClient.validateHandle("dev-2026"))
        assertNotNull(WannlabsMailSetupClient.validateHandle("ab"))
        assertNotNull(WannlabsMailSetupClient.validateHandle("bad..handle"))
        assertNotNull(WannlabsMailSetupClient.validateHandle("-starts-with-dash"))
    }
}
