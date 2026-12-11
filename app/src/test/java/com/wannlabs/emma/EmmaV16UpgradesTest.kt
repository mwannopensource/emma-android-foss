package com.wannlabs.emma

import com.wannlabs.emma.api.WannlabsBillingHelper
import com.wannlabs.emma.background.ForegroundServiceLaunchGuard
import com.wannlabs.emma.keyboard.KeyPopupAnimator
import com.wannlabs.emma.keyboard.KeyboardLayouts
import com.wannlabs.emma.keyboard.SplitKeyboardPolicy
import com.wannlabs.emma.messaging.MessagesStateHelper
import com.wannlabs.emma.settings.BatteryInfoReader
import com.wannlabs.emma.settings.BatteryReading
import com.wannlabs.emma.ui.screens.EmmaIntroSlides
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmmaV16UpgradesTest {

    @Test
    fun batteryReaderHandlesUnknownFuelGaugeGracefully() {
        // Pixel Fold / Android "?" battery sensor scenario: manager returns Int.MIN_VALUE and intent level is -1
        val unknown = BatteryInfoReader.resolveBatteryPercent(
            intentLevel = -1,
            intentScale = -1,
            intentPresent = true,
            managerCapacity = Int.MIN_VALUE
        )
        assertEquals(-1, unknown)
        assertEquals("--%", BatteryReading(unknown, charging = false, temperatureC = 0f, present = false).shortLabel())

        // Absent battery flag returns -1
        val absent = BatteryInfoReader.resolveBatteryPercent(50, 100, intentPresent = false, managerCapacity = 50)
        assertEquals(-1, absent)

        // Sticky intent preferred over bogus manager capacity
        val fromIntent = BatteryInfoReader.resolveBatteryPercent(78, 100, intentPresent = true, managerCapacity = Int.MIN_VALUE)
        assertEquals(78, fromIntent)

        // Valid manager fallback when intent missing
        val fromManager = BatteryInfoReader.resolveBatteryPercent(-1, -1, intentPresent = true, managerCapacity = 64)
        assertEquals(64, fromManager)
    }

    @Test
    fun foregroundServiceGuardBlocksColdBackgroundLaunchOnAndroid12Plus() {
        assertFalse(
            ForegroundServiceLaunchGuard.canStartForegroundService(
                sdkInt = 35,
                isAppInForeground = false,
                isServiceAlreadyRunning = false,
                processIsForeground = false,
                isSafeMode = false
            )
        )
        assertTrue(
            ForegroundServiceLaunchGuard.canStartForegroundService(
                sdkInt = 35,
                isAppInForeground = true,
                isServiceAlreadyRunning = false,
                processIsForeground = false,
                isSafeMode = false
            )
        )
        assertFalse(
            ForegroundServiceLaunchGuard.canStartForegroundService(
                sdkInt = 35,
                isAppInForeground = true,
                isServiceAlreadyRunning = true,
                processIsForeground = true,
                isSafeMode = true
            )
        )
        assertTrue(
            ForegroundServiceLaunchGuard.canStartForegroundService(
                sdkInt = 30,
                isAppInForeground = false,
                isServiceAlreadyRunning = false,
                processIsForeground = false,
                isSafeMode = false
            )
        )
    }

    @Test
    fun splitKeyboardPolicyAndPixelFoldLayoutMatchSpec() {
        assertTrue(SplitKeyboardPolicy.shouldUseSplitLayout("auto", 840))
        assertFalse(SplitKeyboardPolicy.shouldUseSplitLayout("auto", 412))
        assertTrue(SplitKeyboardPolicy.shouldUseSplitLayout("split", 412))
        assertFalse(SplitKeyboardPolicy.shouldUseSplitLayout("full", 840))

        val rows = KeyboardLayouts.alphaRows(
            shifted = false,
            capsLock = false,
            enterLabel = "↵",
            splitMode = true
        )
        // 4 rows in split mode (no cramped separate number row; superscripts 1..0 on top row)
        assertEquals(4, rows.size)
        val row1Keys = rows[0].filterNot { it.isSpacer }
        assertEquals(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"), row1Keys.map { it.label })
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), row1Keys.map { it.hint })
        assertTrue(rows[0].any { it.isSpacer })

        // Row 2 has duplicated 'g' on both halves (a s d f g | g h j k l)
        val row2Keys = rows[1].filterNot { it.isSpacer }.map { it.label }
        assertEquals(listOf("a", "s", "d", "f", "g", "g", "h", "j", "k", "l"), row2Keys)

        // Row 3 has duplicated 'v' on both halves
        val row3Letters = rows[2].filter { !it.isSpacer && it.special == null }.map { it.label }
        assertEquals(listOf("z", "x", "c", "v", "v", "b", "n", "m"), row3Letters)
    }

    @Test
    fun keyPopupAnimatorLingersVisiblyAfterFastRelease() {
        val held = KeyPopupAnimator.evaluate(nowMs = 1050L, startedAtMs = 1000L, releasedAtMs = 0L)
        assertEquals(1f, held.alpha, 0.001f)
        assertFalse(held.finished)

        // 40ms after release is still at full visibility so quick taps pop cleanly!
        val lingering = KeyPopupAnimator.evaluate(nowMs = 1090L, startedAtMs = 1000L, releasedAtMs = 1050L)
        assertEquals(1f, lingering.alpha, 0.001f)
        assertFalse(lingering.finished)

        // 200ms after release finishes cleanly
        val done = KeyPopupAnimator.evaluate(nowMs = 1250L, startedAtMs = 1000L, releasedAtMs = 1050L)
        assertTrue(done.finished)
    }

    @Test
    fun introScreenHasExactlyFourPrivacyAndOverviewSlides() {
        assertEquals(4, EmmaIntroSlides.ALL.size)
        assertTrue(EmmaIntroSlides.ALL.all { it.title.isNotBlank() && it.bullets.size >= 3 })
        assertTrue(EmmaIntroSlides.ALL.any { it.title.contains("Zero Trackers", ignoreCase = true) })
        assertTrue(EmmaIntroSlides.ALL.any { it.title.contains("Encrypted", ignoreCase = true) })
        assertTrue(EmmaIntroSlides.ALL.any { it.title.contains("Crypto", ignoreCase = true) })
    }

    @Test
    fun messagesStateHelperNormalizesBlockedNumbersAndDraftKeys() {
        assertTrue(MessagesStateHelper.isAddressBlocked("+1 (403) 555-0199", listOf("4035550199")))
        assertFalse(MessagesStateHelper.isAddressBlocked("403-555-0100", listOf("4035550199")))
        assertEquals("thread:42", MessagesStateHelper.threadDraftKey(42L, listOf("+14035550199")))
        assertEquals("addr:4035550100,4035550199", MessagesStateHelper.threadDraftKey(-1L, listOf("+1 403-555-0199", "4035550100")))
    }

    @Test
    fun billingHelperHandlesNowPaymentsMinBtcThresholdAndParsing() {
        // Starter monthly ($19) is below NOWPayments ~$20.34 BTC minimum -> omit payCurrency for multi-coin invoice
        assertNull(WannlabsBillingHelper.resolvePayCurrencyForCheckout("BTC", priceUsd = 19, minBtcStandard = 20.34))
        // Pro monthly ($49) meets BTC minimum -> keep "btc"
        assertEquals("btc", WannlabsBillingHelper.resolvePayCurrencyForCheckout("BTC", priceUsd = 49, minBtcStandard = 20.34))
        // USDT works at $19 cleanly
        assertEquals("usdt", WannlabsBillingHelper.resolvePayCurrencyForCheckout("USDT", priceUsd = 19, minBtcStandard = 20.34))

        val cfg = WannlabsBillingHelper.parseCryptoConfig(
            """{"enabled":true,"currencies":["BTC","ETH","USDT","USDC","SOL","DAI"],"minBtcStandard":20.34}"""
        )
        assertTrue(cfg.enabled)
        assertEquals(6, cfg.currencies.size)
        assertEquals(20.34, cfg.minBtcStandard, 0.001)

        val est = WannlabsBillingHelper.parseCryptoEstimate(
            """{"usd":59,"btc":0.00062,"rate":95000,"validHours":24,"belowBtcMin":false}""",
            59.0
        )
        assertEquals(0.00062, est.btc ?: 0.0, 0.00001)
        assertFalse(est.belowBtcMin)
    }
}
