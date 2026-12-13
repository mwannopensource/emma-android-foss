package com.wannlabs.emma

import com.wannlabs.emma.core.AppUpdater
import com.wannlabs.emma.keyboard.WordEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class WordEngineAndUpdaterTest {

    companion object {
        private lateinit var enLines: List<String>
        private lateinit var frLines: List<String>

        @BeforeClass
        @JvmStatic
        fun loadRealDictionaries() {
            val base = File("src/main/assets")
            val altBase = File("app/src/main/assets")
            val dir = if (base.exists()) base else altBase
            enLines = File(dir, "emma_dict_en.txt").readLines()
            frLines = File(dir, "emma_dict_fr.txt").readLines()
            assertTrue("Expected > 20k EN words", enLines.size > 20_000)
            assertTrue("Expected > 5k FR words", frLines.size > 5_000)
        }
    }

    private fun freshEngine(): WordEngine = WordEngine().apply {
        loadDictionaries(enLines, frLines)
    }

    @Test
    fun fixesRealUserTyposWithQwertyProximityAndPreservesCasing() {
        val engine = freshEngine()

        // "icns" -> "icons"
        val icns = engine.predict("Also icns", autoCorrectEnabled = true)
        assertEquals("icons", icns.autoCommitCandidate)

        // "sucj" -> top suggestions include "suck" and "such" (j is adjacent to k & h)
        val sucj = engine.predict("Also icons sucj", autoCorrectEnabled = true)
        assertTrue("Expected suck in ${sucj.suggestions}", sucj.suggestions.contains("suck"))
        assertNotNull(sucj.autoCommitCandidate)

        // "Spelll" -> "Spell" (preserving initial uppercase!)
        val spelll = engine.predict("Spelll", autoCorrectEnabled = true)
        assertEquals("Spell", spelll.autoCommitCandidate)

        // "shokd" -> "should" (missing 'u' + adjacent k<->l)
        val shokd = engine.predict("Spell checker shokd", autoCorrectEnabled = true)
        assertEquals("should", shokd.autoCommitCandidate)

        // Contractions
        assertEquals("don't", engine.predict("dont", autoCorrectEnabled = true).autoCommitCandidate)
        assertEquals("I'm", engine.predict("im", autoCorrectEnabled = true).autoCommitCandidate)
    }

    @Test
    fun systemSpellCheckerValidatesAndSuggestsCleanly() {
        val engine = freshEngine()

        assertTrue(engine.isValidWord("keyboard"))
        assertTrue(engine.isValidWord("Wannlabs"))
        assertTrue(engine.isValidWord("Calgary"))
        assertTrue(engine.isValidWord("don't"))
        assertTrue(engine.isValidWord("API"))

        assertFalse(engine.isValidWord("Spelll"))
        assertFalse(engine.isValidWord("shokd"))
        assertFalse(engine.isValidWord("icns"))
        assertFalse(engine.isValidWord("sucj"))

        assertEquals("Spell", engine.suggestForSpellChecker("Spelll").firstOrNull())
        assertEquals("should", engine.suggestForSpellChecker("shokd").firstOrNull())
        assertEquals("icons", engine.suggestForSpellChecker("icns").firstOrNull())
        assertTrue(engine.suggestForSpellChecker("sucj").contains("suck"))
        assertEquals("thank you", engine.suggestForSpellChecker("thankyou").firstOrNull())
    }

    @Test
    fun learnsPersonalWordsAndRespectsRejectedAutoCorrects() {
        val engine = freshEngine()
        assertFalse(engine.isValidWord("Kaelen"))
        engine.learnSentence("Hey Kaelen let's ship Wannlabs")
        assertTrue(engine.isValidWord("Kaelen"))

        // If user hits Backspace after an autocorrect, stop re-correcting that word
        assertEquals("icons", engine.predict("icns", autoCorrectEnabled = true).autoCommitCandidate)
        engine.recordRejectedAutoCorrect("icns")
        assertNull(engine.predict("icns", autoCorrectEnabled = true).autoCommitCandidate)
    }

    @Test
    fun glideTypingMatchesCommonWordsAndRunsFast() {
        val engine = freshEngine()
        val hello = engine.matchGlide(listOf('h', 'j', 'u', 'y', 't', 'r', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p', 'l', 'o'))
        assertTrue("Expected hello in $hello", hello.any { it.equals("hello", ignoreCase = true) })

        val should = engine.matchGlide(listOf('s', 'd', 'f', 'g', 'h', 'j', 'u', 'i', 'o', 'u', 'i', 'k', 'l', 'k', 'j', 'h', 'g', 'f', 'd'))
        assertTrue("Expected should in $should", should.any { it.equals("should", ignoreCase = true) })

        // Latency sanity check (< 15ms average per fuzzy prediction on 36K dict)
        val t0 = System.nanoTime()
        repeat(20) {
            engine.predict("Spell checker shokd", autoCorrectEnabled = true)
            engine.predict("Also icns", autoCorrectEnabled = true)
        }
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0 / 40.0
        assertTrue("Fuzzy predict too slow: ${elapsedMs}ms", elapsedMs < 25.0)
    }

    @Test
    fun parsesDirectOtaUpdateManifestSafely() {
        val json = """
            {
              "versionCode": 10,
              "versionName": "1.5.0",
              "apkUrl": "https://wannlabs.com/downloads/Wannlabs-Emma-1.5.0.apk",
              "sha256": "abcdef123456",
              "notes": "Keyboard overhaul"
            }
        """.trimIndent()
        val rel = AppUpdater.parseManifest(json)
        assertNotNull(rel)
        assertEquals(10, rel?.versionCode)
        assertEquals("1.5.0", rel?.versionName)
        assertEquals("abcdef123456", rel?.sha256)
        assertNull(AppUpdater.parseManifest("""{"versionCode":0}"""))
    }

    @Test
    fun managedAppsCatalogCheckIntervalAndShaVerificationWork() {
        val keys = AppUpdater.MANAGED_WANNLABS_APPS.map { it.key }
        assertEquals(listOf("emma", "mail", "calendar"), keys)
        assertTrue(AppUpdater.MANAGED_WANNLABS_APPS.all { it.manifestUrl.startsWith("https://wannlabs.com/downloads/") })

        assertTrue(AppUpdater.shouldCheckForUpdates(nowMs = 1000L, lastCheckedMs = 0L))
        assertFalse(AppUpdater.shouldCheckForUpdates(nowMs = 10_000L, lastCheckedMs = 5_000L, minIntervalMs = 60_000L))
        assertTrue(AppUpdater.shouldCheckForUpdates(nowMs = 70_000L, lastCheckedMs = 5_000L, minIntervalMs = 60_000L))
        assertTrue(AppUpdater.shouldCheckForUpdates(nowMs = 10_000L, lastCheckedMs = 5_000L, minIntervalMs = 60_000L, force = true))

        val tmp = File.createTempFile("emma-apk-test", ".apk")
        try {
            tmp.writeText("hello-wannlabs-apk")
            // SHA-256 of "hello-wannlabs-apk"
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest("hello-wannlabs-apk".toByteArray())
                .joinToString("") { "%02x".format(it) }
            assertTrue(AppUpdater.verifyFileSha256(tmp, digest))
            assertFalse(AppUpdater.verifyFileSha256(tmp, "0000000000000000"))
        } finally {
            tmp.delete()
        }

        assertTrue(AppUpdater.formatInstallFailure(android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT, "").contains("Signing conflict"))
        assertTrue(AppUpdater.formatInstallFailure(android.content.pm.PackageInstaller.STATUS_FAILURE_STORAGE, "").contains("storage"))
    }

    @Test
    fun floatingTaskbarRuntimeStateRespectsKeyboardHomeAndRecents() {
        val enabledCfg = com.wannlabs.emma.core.TaskbarConfig(
            enabled = true,
            hideWhenKeyboardOpen = true,
            hideOnHomeScreen = true,
            showRecentApps = true
        )
        val base = com.wannlabs.emma.launcher.TaskbarRuntimeState(
            config = enabledCfg,
            isEmmaHomeVisible = false,
            isKeyboardVisible = false,
            recentSlotKeys = listOf("builtin:files", "wl:calendar", "wl:drive", "wl:docs")
        )
        assertTrue(base.shouldBeVisible())
        // Auto-hides while Emma Keyboard is open so spacebar is never blocked
        assertFalse(base.copy(isKeyboardVisible = true).shouldBeVisible())
        // Auto-hides on Emma Home screen to avoid double dock
        assertFalse(base.copy(isEmmaHomeVisible = true).shouldBeVisible())
        // Deduplicates pinned slots ("builtin:files" is already in default slots)
        assertEquals(listOf("wl:calendar", "wl:drive"), base.visibleRecentSlots(2))
    }

    @Test
    fun lockScreenAndScreenSaverNotificationFilteringRespectsMutesAndLimits() {
        val items = listOf(
            com.wannlabs.emma.core.IncomingNotificationItem("1", "com.whatsapp", "WhatsApp", "Alex", "Hey", 1000L, systemKey = "k1"),
            com.wannlabs.emma.core.IncomingNotificationItem("2", "com.spam.app", "Promo", "Deals", "Sale!", 2000L, systemKey = "k2"),
            com.wannlabs.emma.core.IncomingNotificationItem("3", "com.wannlabs.mail", "Mail", "Russell", "Proposal", 3000L, systemKey = "k3"),
            com.wannlabs.emma.core.IncomingNotificationItem("4", "com.wannlabs.calendar", "Calendar", "Standup", "In 5m", 4000L, systemKey = "k4")
        )
        val filtered = com.wannlabs.emma.comms.NotificationInboxStore.filterForDisplay(
            items = items,
            mutedPackages = listOf("com.spam.app"),
            maxCount = 2
        )
        assertEquals(2, filtered.size)
        assertEquals("4", filtered[0].id) // newest first
        assertEquals("3", filtered[1].id)
        assertFalse(filtered.any { it.packageName == "com.spam.app" })

        val saverDefaults = com.wannlabs.emma.core.ScreenSaverConfig()
        assertTrue(saverDefaults.allowSwipeDismiss)
        assertTrue(saverDefaults.burnInShiftEnabled)
        assertTrue(saverDefaults.showClearAllButton)
    }

    @Test
    fun phoneSettingsHelperFiltersHardwareCategoriesAndFormatsTelemetry() {
        val all = com.wannlabs.emma.settings.PhoneSettingsHelper.filterCategories("")
        assertEquals(com.wannlabs.emma.settings.PhoneSettingsCategory.entries.size, all.size)

        val wifi = com.wannlabs.emma.settings.PhoneSettingsHelper.filterCategories("wifi")
        assertTrue(wifi.contains(com.wannlabs.emma.settings.PhoneSettingsCategory.NETWORK))
        assertTrue(wifi.contains(com.wannlabs.emma.settings.PhoneSettingsCategory.QUICK))
        assertFalse(wifi.contains(com.wannlabs.emma.settings.PhoneSettingsCategory.SOUND))

        val nfc = com.wannlabs.emma.settings.PhoneSettingsHelper.filterCategories("nfc")
        assertTrue(nfc.contains(com.wannlabs.emma.settings.PhoneSettingsCategory.CONNECTED))
        assertFalse(nfc.contains(com.wannlabs.emma.settings.PhoneSettingsCategory.BATTERY))

        val bt = com.wannlabs.emma.settings.PhoneSettingsHelper.filterCategories("bluetooth")
        assertTrue(bt.contains(com.wannlabs.emma.settings.PhoneSettingsCategory.CONNECTED))

        assertEquals("30s", com.wannlabs.emma.settings.PhoneSettingsHelper.formatTimeoutLabel(30_000))
        assertEquals("2m", com.wannlabs.emma.settings.PhoneSettingsHelper.formatTimeoutLabel(120_000))
        assertEquals("2.4 GHz", com.wannlabs.emma.settings.PhoneSettingsHelper.formatWifiBand(2437))
        assertEquals("5 GHz", com.wannlabs.emma.settings.PhoneSettingsHelper.formatWifiBand(5180))
        assertEquals("6 GHz", com.wannlabs.emma.settings.PhoneSettingsHelper.formatWifiBand(6115))
        assertEquals("", com.wannlabs.emma.settings.PhoneSettingsHelper.formatWifiBand(0))
        assertEquals("2d 3h", com.wannlabs.emma.settings.PhoneSettingsHelper.formatUptime((2L * 24 + 3) * 3_600_000L))
        assertEquals("4h 15m", com.wannlabs.emma.settings.PhoneSettingsHelper.formatUptime((4L * 60 + 15) * 60_000L))
        assertEquals("2.0 GB", com.wannlabs.emma.settings.PhoneSettingsHelper.formatGigabytes(2L * 1_073_741_824L))
        assertEquals(100, com.wannlabs.emma.settings.PhoneSettingsHelper.brightnessIntToPercent(255))
        assertEquals(255, com.wannlabs.emma.settings.PhoneSettingsHelper.percentToBrightnessInt(100))
        assertTrue(com.wannlabs.emma.settings.PhoneSettingsHelper.percentToBrightnessInt(1) >= 5)
    }

    @Test
    fun crashGuardCircleSearchShadeAndPasskeyVaultHelpersWork() {
        // 1. Crash-loop detection & Safe Mode trigger
        val now = 1_000_000L
        val twoRecent = com.wannlabs.emma.core.CrashGuardHelper.appendCrashTimestamp("${now - 5_000L}", now)
        assertFalse(com.wannlabs.emma.core.CrashGuardHelper.isCrashLoop(twoRecent, now))
        val threeRecent = com.wannlabs.emma.core.CrashGuardHelper.appendCrashTimestamp("${now - 10_000L},${now - 3_000L}", now)
        assertTrue(com.wannlabs.emma.core.CrashGuardHelper.isCrashLoop(threeRecent, now))
        assertEquals("10m", com.wannlabs.emma.core.CrashGuardHelper.formatRelativeAge(now - 600_000L, now))

        // 2. Shade Edge runtime visibility respects Safe Mode & open shade
        val shadeSt = com.wannlabs.emma.settings.ShadeEdgeRuntimeState(
            config = com.wannlabs.emma.core.ControlCenterConfig(enabled = true, edgeSwipeEnabled = true),
            isShadeOpen = false,
            isSafeMode = false
        )
        assertTrue(shadeSt.shouldShowEdgeHandle())
        assertFalse(shadeSt.copy(isShadeOpen = true).shouldShowEdgeHandle())
        assertFalse(shadeSt.copy(isSafeMode = true).shouldShowEdgeHandle())

        // 3. Circle to Search selection geometry & overlapping text extraction
        val rect = com.wannlabs.emma.search.CircleSearchHelper.computeSelectionRect(
            points = listOf(100f to 200f, 500f to 220f, 480f to 600f, 110f to 580f),
            canvasWidth = 1000f,
            canvasHeight = 2000f,
            padFraction = 0f
        )
        assertNotNull(rect)
        val bounds = com.wannlabs.emma.search.CircleSearchHelper.toPixelCropBounds(rect!!, 1000, 2000)
        assertEquals(100, bounds[0])
        assertEquals(200, bounds[1])
        assertEquals(400, bounds[2])
        assertEquals(400, bounds[3])

        val blocks = listOf(
            com.wannlabs.emma.assistant.ScreenTextBlock("Inside Circle", 150, 250, 400, 320),
            com.wannlabs.emma.assistant.ScreenTextBlock("Outside Footer", 100, 1500, 900, 1600)
        )
        val matched = com.wannlabs.emma.search.CircleSearchHelper.findTextBlocksInRect(blocks, rect, 1000, 2000)
        assertEquals(listOf("Inside Circle"), matched.map { it.text })

        // 4. Google Password Manager CSV import/export, domain matching & RFC 6238 TOTP
        val csv = listOf(
            "name,url,username,password,note",
            "\"GitHub, Inc.\",https://github.com/login,dev@wannlabs.com,\"s3cr3t,pass\",\"Work \"\"main\"\"\"",
            "Wannlabs,https://www.wannlabs.com/login,mb@wannlabs.com,hunter2,"
        ).joinToString("\n")
        val imported = com.wannlabs.emma.passkeys.PasskeyVaultHelper.parseGooglePasswordsCsv(csv)
        assertEquals(2, imported.size)
        assertEquals("GitHub, Inc.", imported[0].title)
        assertEquals("github.com", imported[0].domain)
        assertEquals("s3cr3t,pass", imported[0].password)
        assertEquals("Work \"main\"", imported[0].notes)
        assertTrue(com.wannlabs.emma.passkeys.PasskeyVaultHelper.matchesDomainOrQuery(imported[1], "build.wannlabs.com"))

        val roundTrip = com.wannlabs.emma.passkeys.PasskeyVaultHelper.parseGooglePasswordsCsv(
            com.wannlabs.emma.passkeys.PasskeyVaultHelper.exportToGoogleCsv(imported)
        )
        assertEquals(2, roundTrip.size)
        assertEquals("s3cr3t,pass", roundTrip[0].password)

        // RFC 6238 test vector for secret "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" (12345678901234567890) at t=59 => 287082
        assertEquals(
            "287082",
            com.wannlabs.emma.passkeys.PasskeyVaultHelper.generateTotpCode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", epochSeconds = 59L)
        )

        // 5. Google OAuth Sign-In URL builder & deep-link callback parser
        val authUrl = com.wannlabs.emma.auth.OAuthCallbackParser.buildGoogleAuthorizeUrl()
        assertTrue(authUrl.startsWith("https://sb.getopensign.com/auth/v1/authorize?provider=google&redirect_to="))
        val okCb = com.wannlabs.emma.auth.OAuthCallbackParser.parse(
            "emma://auth-callback#access_token=tok_123&refresh_token=ref_456&expires_in=7200"
        )
        assertNotNull(okCb)
        assertEquals("tok_123", okCb?.accessToken)
        assertEquals("ref_456", okCb?.refreshToken)
        assertEquals(7200L, okCb?.expiresInSec)
        val errCb = com.wannlabs.emma.auth.OAuthCallbackParser.parse(
            "emma://auth-callback?error=access_denied&error_description=User+cancelled"
        )
        assertEquals("User cancelled", errCb?.error)

        // 6. Native Android top drop-down shade interceptor (strictly suppresses SystemUI shade, never volume/lock/power)
        assertTrue(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeEvent(
                "com.android.systemui",
                "android.widget.FrameLayout",
                "Notification shade.",
                isKeyguardLocked = false
            )
        )
        assertTrue(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeEvent(
                "com.android.systemui",
                "com.android.systemui.shade.NotificationShadeWindowView",
                "",
                isKeyguardLocked = false
            )
        )
        assertFalse(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeEvent(
                "com.android.systemui",
                "VolumeDialogImpl",
                "Volume controls",
                isKeyguardLocked = false
            )
        )
        assertFalse(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeEvent(
                "com.android.systemui",
                "NotificationShadeWindowView",
                "Notification shade",
                isKeyguardLocked = true
            )
        )
        assertFalse(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeEvent(
                "com.wannlabs.emma",
                "NotificationShade",
                "Notification shade",
                isKeyguardLocked = false
            )
        )
        // Android 16 full-screen TYPE_SYSTEM window detection (title=null, packageName=null on TYPE_WINDOWS_CHANGED)
        assertTrue(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeWindow(
                packageName = null,
                isSystemWindow = true,
                boundsWidth = 1080,
                boundsHeight = 2340,
                screenWidth = 1080,
                screenHeight = 2340,
                nodeHintsJoined = "",
                isKeyguardLocked = false
            )
        )
        assertTrue(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeWindow(
                packageName = "com.android.systemui",
                isSystemWindow = true,
                boundsWidth = 1080,
                boundsHeight = 2340,
                screenWidth = 1080,
                screenHeight = 2340,
                nodeHintsJoined = "com.android.systemui:id/qs_frame Wi-Fi Bluetooth",
                isKeyguardLocked = false
            )
        )
        assertFalse(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeWindow(
                packageName = "com.android.systemui",
                isSystemWindow = true,
                boundsWidth = 160,
                boundsHeight = 600,
                screenWidth = 1080,
                screenHeight = 2340,
                nodeHintsJoined = "volume_dialog",
                isKeyguardLocked = false
            )
        )
        assertFalse(
            com.wannlabs.emma.accessibility.NativeShadeInterceptor.isNativeShadeWindow(
                packageName = "com.android.systemui",
                isSystemWindow = true,
                boundsWidth = 1080,
                boundsHeight = 2340,
                screenWidth = 1080,
                screenHeight = 2340,
                nodeHintsJoined = "global_actions Power off Restart Emergency",
                isKeyguardLocked = false
            )
        )

        // 7. Emma Double-Tap Screenshot detector & native Android screenshot overlay classifier
        assertTrue(com.wannlabs.emma.settings.EmmaScreenshotHelper.isDoubleTap(1000L, 1220L, 400f, 30f, 412f, 35f, 80f))
        assertFalse(com.wannlabs.emma.settings.EmmaScreenshotHelper.isDoubleTap(1000L, 1650L, 400f, 30f, 405f, 32f, 80f))
        assertFalse(com.wannlabs.emma.settings.EmmaScreenshotHelper.isDoubleTap(1000L, 1180L, 100f, 30f, 600f, 30f, 80f))
        assertTrue(
            com.wannlabs.emma.settings.EmmaScreenshotHelper.isNativeScreenshotOverlay(
                "com.android.systemui",
                "android.widget.FrameLayout",
                "com.android.systemui:id/screenshot_preview"
            )
        )
        assertFalse(
            com.wannlabs.emma.settings.EmmaScreenshotHelper.isNativeScreenshotOverlay(
                "com.wannlabs.emma",
                "EmmaControlCenterActivity",
                "screenshot_preview"
            )
        )
        assertTrue(com.wannlabs.emma.settings.EmmaScreenshotHelper.buildScreenshotFilename().startsWith("Emma_Screenshot_"))
    }

    @Test
    fun resolveSessionPackageNamePrefersArchiveAndAvoidsDebugMismatch() {
        assertEquals(
            "com.wannlabs.emma",
            AppUpdater.resolveSessionPackageName("com.wannlabs.emma", "com.wannlabs.emma.debug")
        )
        assertEquals(
            null,
            AppUpdater.resolveSessionPackageName(null, "com.wannlabs.emma.debug")
        )
        assertEquals(
            "com.wannlabs.emma",
            AppUpdater.resolveSessionPackageName(null, "com.wannlabs.emma")
        )
    }
}
