package com.acecam.app

import com.acecam.app.battery.BatteryAlertGuard
import com.acecam.app.battery.BatteryAlertState
import com.acecam.app.sos.SosConfig
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.sos.SosLocationEvaluator
import com.acecam.app.sos.SosLocationSnapshot
import com.acecam.app.sos.SosMessageBuilder
import com.acecam.app.sos.SosPhoneFormatter
import com.acecam.app.sos.SosStateHolder
import com.acecam.app.sos.SosTapGuard
import com.acecam.app.sos.SosVibrationPatterns
import com.acecam.app.sos.TapGuardOutcome
import com.acecam.app.sos.TapGuardState
import com.acecam.app.sos.WhatsAppVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Spec-driven black-box unit tests for AceCam SOS, Accurate 2-Stage GPS,
 * SOS Live, 3-Tap Accidental-Press Guard, and Local + SMS Low-Battery Alert.
 *
 * Written strictly from public contracts BEFORE production implementation.
 */
class SosFeatureBlackBoxSpecTest {

    // =========================================================================
    // 1. SOS Configuration Defaults & Phone Formatting
    // =========================================================================

    @Test
    fun sosConfig_defaultsMatchSafetyAndUsabilitySpec() {
        val cfg = SosConfig()
        assertEquals("", cfg.emergencyPhone)
        assertTrue(cfg.whatsAppEnabled)
        assertEquals(WhatsAppVariant.STANDARD, cfg.whatsAppVariant)
        assertTrue(cfg.autoSmsEnabled)
        assertFalse(cfg.smsIncludeMapLink)
        assertTrue(cfg.includeGps)
        assertTrue(cfg.autoRecordOnSos)
        assertTrue(cfg.countdownEnabled)
        assertEquals(5, cfg.countdownSeconds)
        assertEquals(SosLiveDuration.MIN_15, cfg.sosLiveDuration)
        assertTrue(cfg.batteryAlertEnabled)
        assertEquals(15, cfg.batteryAlertThresholdPercent)
        assertTrue(cfg.batteryAlertSendSms)
    }

    @Test
    fun phoneFormatter_normalizesValidNumbersHandlesEgyptAutoPrefixAndFlagsZeroTwoMistake() {
        assertEquals("+201012345678", SosPhoneFormatter.normalizePhone(" +20 101-234 (5678) "))
        assertEquals("201012345678", SosPhoneFormatter.toWhatsAppDigits("+20 101-234-5678"))
        assertEquals("+201012345678", SosPhoneFormatter.normalizePhone("00201012345678"))
        // Local 11-digit Egyptian mobile automatically gets +20 for WhatsApp & SMS readiness
        assertEquals("+201012345678", SosPhoneFormatter.normalizePhone("01012345678"))
        assertEquals("+201112345678", SosPhoneFormatter.normalizePhone("01112345678"))
        assertEquals("+201212345678", SosPhoneFormatter.normalizePhone("01212345678"))
        assertEquals("+201512345678", SosPhoneFormatter.normalizePhone("01512345678"))
        assertEquals("201012345678", SosPhoneFormatter.toWhatsAppDigits("01012345678"))
        assertTrue(SosPhoneFormatter.isValidPhone("+201012345678"))
        assertTrue(SosPhoneFormatter.isValidPhone("01012345678"))

        // Detects accidental "02" prefix instead of "+20"
        assertTrue(SosPhoneFormatter.looksLikeEgyptZeroTwoMistake("0201012345678"))
        assertTrue(SosPhoneFormatter.looksLikeEgyptZeroTwoMistake("021012345678"))
        assertFalse(SosPhoneFormatter.looksLikeEgyptZeroTwoMistake("+201012345678"))
        assertFalse(SosPhoneFormatter.looksLikeEgyptZeroTwoMistake("01012345678"))

        assertFalse(SosPhoneFormatter.isValidPhone(""))
        assertFalse(SosPhoneFormatter.isValidPhone("   "))
        assertFalse(SosPhoneFormatter.isValidPhone("12345"))
        assertFalse(SosPhoneFormatter.isValidPhone("abc-def"))
    }

    // =========================================================================
    // 2. Message & Google Maps URL Formatting (Locale-Safe)
    // =========================================================================

    @Test
    fun messageBuilder_mapsUrlAlwaysUsesAsciiDigitsUnderArabicLocale() {
        withLocale(Locale.forLanguageTag("ar-EG")) {
            val url = SosMessageBuilder.buildGoogleMapsUrl(30.044420, 31.235712)
            assertEquals("https://maps.google.com/?q=30.044420,31.235712", url)
            assertTrue("Maps URL must contain ASCII characters only", url.all { it.code in 0x20..0x7E })
        }
    }

    @Test
    fun messageBuilder_primarySosHandlesFreshStaleAndMissingLocation() {
        val fresh = SosLocationSnapshot(30.044420, 31.235712, 12f, 5_000L)
        val stale = SosLocationSnapshot(30.044420, 31.235712, 35f, 15L * 60_000L)

        val msgWithFresh = SosMessageBuilder.buildPrimaryMessage(
            customText = "",
            location = fresh,
            isArabic = true,
            locationOffHint = false
        )
        assertTrue(msgWithFresh.contains("https://maps.google.com/?q=30.044420,31.235712"))

        val msgWithStale = SosMessageBuilder.buildPrimaryMessage(
            customText = "Emergency help!",
            location = stale,
            isArabic = false,
            locationOffHint = false
        )
        assertTrue(msgWithStale.contains("Emergency help!"))
        assertTrue(msgWithStale.contains("https://maps.google.com/?q=30.044420,31.235712"))
        assertTrue(msgWithStale.contains("15"))

        val msgLocationOff = SosMessageBuilder.buildPrimaryMessage(
            customText = "",
            location = null,
            isArabic = true,
            locationOffHint = true
        )
        assertTrue(msgLocationOff.isNotBlank())
        assertFalse(msgLocationOff.contains("maps.google.com"))
    }

    @Test
    fun messageBuilder_followUpLiveAndBatteryMessagesContainKeyFields() {
        val followUp = SosMessageBuilder.buildFollowUpGpsMessage(30.05, 31.24, 14f, isArabic = true)
        assertTrue(followUp.contains("https://maps.google.com/?q=30.050000,31.240000"))
        assertTrue(followUp.contains("14"))

        val live = SosMessageBuilder.buildLiveUpdateMessage(30.06, 31.25, 10f, updateNumber = 2, isArabic = false)
        assertTrue(live.contains("https://maps.google.com/?q=30.060000,31.250000"))
        assertTrue(live.contains("2"))

        val loc = SosLocationSnapshot(30.04, 31.23, 20f, 10_000L)
        val batteryWithLoc = SosMessageBuilder.buildBatteryAlertMessage(15, loc, isArabic = true)
        assertTrue(batteryWithLoc.contains("15%"))
        assertTrue(batteryWithLoc.contains("https://maps.google.com/?q=30.040000,31.230000"))

        val batteryNoLoc = SosMessageBuilder.buildBatteryAlertMessage(10, null, isArabic = false)
        assertTrue(batteryNoLoc.contains("10%"))
        assertFalse(batteryNoLoc.contains("maps.google.com"))
    }

    // =========================================================================
    // 3. 3-Tap Accidental-Press Guard & 60s Cooldown State Machine
    // =========================================================================

    @Test
    fun tapGuard_requiresThreeTapsWithinWindowAndEnforcesCooldown() {
        var state = TapGuardState()
        val t0 = 100_000L

        // Tap 1 -> Armed 1/3
        val (s1, out1) = SosTapGuard.onTap(state, t0)
        assertEquals(TapGuardOutcome.Armed(1, SosTapGuard.REQUIRED_TAPS), out1)
        assertTrue(SosTapGuard.isArmedAndValid(s1, t0 + 1_000L))
        state = s1

        // Tap 2 within window -> Armed 2/3
        val (s2, out2) = SosTapGuard.onTap(state, t0 + 800L)
        assertEquals(TapGuardOutcome.Armed(2, SosTapGuard.REQUIRED_TAPS), out2)
        state = s2

        // Tap 3 within window -> Triggered!
        val (s3, out3) = SosTapGuard.onTap(state, t0 + 1_600L)
        assertEquals(TapGuardOutcome.Triggered, out3)
        assertEquals(0, s3.tapCount)
        assertTrue(SosTapGuard.isInCooldown(s3, t0 + 2_000L))
        state = s3

        // Panic taps 4, 5, 6 during 60s cooldown -> Blocked
        val (s4, out4) = SosTapGuard.onTap(state, t0 + 2_100L)
        assertTrue(out4 is TapGuardOutcome.CooldownBlocked)
        assertTrue((out4 as TapGuardOutcome.CooldownBlocked).remainingSeconds > 0L)

        // After 60s cooldown expires -> fresh Tap 1 accepted
        val afterCooldown = t0 + 1_600L + SosTapGuard.COOLDOWN_MS + 1L
        assertFalse(SosTapGuard.isInCooldown(s4, afterCooldown))
        val (_, outFresh) = SosTapGuard.onTap(s4, afterCooldown)
        assertEquals(TapGuardOutcome.Armed(1, SosTapGuard.REQUIRED_TAPS), outFresh)
    }

    @Test
    fun tapGuard_expiredWindowResetsCountSoAccidentalSingleOrDoubleTapNeverFires() {
        val t0 = 50_000L
        val (s1, _) = SosTapGuard.onTap(TapGuardState(), t0)
        val (s2, out2) = SosTapGuard.onTap(s1, t0 + 500L)
        assertEquals(TapGuardOutcome.Armed(2, 3), out2)

        // Wait past TAP_WINDOW_MS (3.5s) -> must reset to 1/3, NEVER trigger!
        val expiredTime = t0 + 500L + SosTapGuard.TAP_WINDOW_MS + 100L
        assertFalse(SosTapGuard.isArmedAndValid(s2, expiredTime))
        val (_, out3) = SosTapGuard.onTap(s2, expiredTime)
        assertEquals(TapGuardOutcome.Armed(1, 3), out3)
    }

    @Test
    fun tapGuard_handlesDeviceRebootElapsedRealtimeResetSafely() {
        // Saved timestamps from before reboot are higher than current elapsedRealtime
        val preRebootState = TapGuardState(
            tapCount = 2,
            lastTapElapsedMs = 900_000L,
            lastDispatchedElapsedMs = 890_000L
        )
        val postRebootNow = 12_000L

        assertFalse(SosTapGuard.isInCooldown(preRebootState, postRebootNow))
        assertFalse(SosTapGuard.isArmedAndValid(preRebootState, postRebootNow))

        val (nextState, outcome) = SosTapGuard.onTap(preRebootState, postRebootNow)
        assertEquals(TapGuardOutcome.Armed(1, 3), outcome)
        assertEquals(1, nextState.tapCount)
        assertEquals(0L, nextState.lastDispatchedElapsedMs)
    }

    @Test
    fun tapGuard_explicitStopOrCancelClearsCooldownAndAllowsImmediateRetry() {
        val t0 = 200_000L
        val dispatched = SosTapGuard.markDispatched(TapGuardState(), t0)
        assertTrue(SosTapGuard.isInCooldown(dispatched, t0 + 5_000L))

        val (_, blocked) = SosTapGuard.onTap(dispatched, t0 + 5_000L)
        assertTrue(blocked is TapGuardOutcome.CooldownBlocked)
        assertEquals(55L, (blocked as TapGuardOutcome.CooldownBlocked).remainingSeconds)

        // Explicit Stop / Cancel clears cooldown immediately
        val cleared = SosTapGuard.clearCooldownState()
        assertFalse(SosTapGuard.isInCooldown(cleared, t0 + 5_100L))
        val (reArmed, outcome) = SosTapGuard.onTap(cleared, t0 + 5_100L)
        assertEquals(TapGuardOutcome.Armed(1, SosTapGuard.REQUIRED_TAPS), outcome)
        assertEquals(1, reArmed.tapCount)
    }

    // =========================================================================
    // 4. GPS Accuracy & Freshness Evaluator (Moving-Vehicle Safe)
    // =========================================================================

    @Test
    fun locationEvaluator_acceptsOnlyFreshAndAccurateForImmediateSkipOfFollowUp() {
        val freshAccurate = SosLocationSnapshot(30.0, 31.2, 18f, 15_000L)
        val staleAccurate = SosLocationSnapshot(30.0, 31.2, 10f, 120_000L) // 2 min old -> unsafe in car
        val freshCoarse = SosLocationSnapshot(30.0, 31.2, 180f, 5_000L)    // 180m -> too coarse
        val zeroAccuracy = SosLocationSnapshot(30.0, 31.2, 0f, 5_000L)

        assertTrue(SosLocationEvaluator.isImmediatelyUsable(freshAccurate))
        assertFalse(SosLocationEvaluator.isImmediatelyUsable(staleAccurate))
        assertFalse(SosLocationEvaluator.isImmediatelyUsable(freshCoarse))
        assertFalse(SosLocationEvaluator.isImmediatelyUsable(zeroAccuracy))
    }

    @Test
    fun locationEvaluator_recognizesImprovedFollowUpFix() {
        val staleBaseline = SosLocationSnapshot(30.0, 31.2, 80f, 600_000L)
        val accurateFix = SosLocationSnapshot(30.01, 31.21, 12f, 2_000L)
        val worseFix = SosLocationSnapshot(30.0, 31.2, 250f, 650_000L)

        assertTrue(SosLocationEvaluator.isBetterFollowUp(null, accurateFix))
        assertTrue(SosLocationEvaluator.isBetterFollowUp(staleBaseline, accurateFix))
        assertFalse(SosLocationEvaluator.isBetterFollowUp(accurateFix, worseFix))
    }

    // =========================================================================
    // 5. Low-Battery Alert Hysteresis (Once Per Charge Cycle)
    // =========================================================================

    @Test
    fun batteryAlertGuard_firesOnceBelowThresholdWhenDischargingAndRearmsAfterCharge() {
        var state = BatteryAlertState()

        // Normal battery -> no alert
        val (s1, trig1) = BatteryAlertGuard.evaluate(40, isCharging = false, thresholdPercent = 15, state)
        assertFalse(trig1)
        state = s1

        // Below threshold while charging -> no alert
        val (s2, trig2) = BatteryAlertGuard.evaluate(14, isCharging = true, thresholdPercent = 15, state)
        assertFalse(trig2)
        state = s2

        // Hits 15% while NOT charging -> triggers ONCE!
        val (s3, trig3) = BatteryAlertGuard.evaluate(15, isCharging = false, thresholdPercent = 15, state)
        assertTrue(trig3)
        assertTrue(s3.alertedInCurrentCycle)
        state = s3

        // Subsequent checks at 14%, 12%, 18% -> must NOT spam!
        val (s4, trig4) = BatteryAlertGuard.evaluate(14, isCharging = false, thresholdPercent = 15, state)
        assertFalse(trig4)
        val (s5, trig5) = BatteryAlertGuard.evaluate(18, isCharging = true, thresholdPercent = 15, s4)
        assertFalse(trig5)
        assertTrue(s5.alertedInCurrentCycle)
        state = s5

        // Charged past threshold + REARM_MARGIN (15 + 10 = 25%) -> re-arms!
        val (s6, trig6) = BatteryAlertGuard.evaluate(25, isCharging = true, thresholdPercent = 15, state)
        assertFalse(trig6)
        assertFalse(s6.alertedInCurrentCycle)
        state = s6

        // Next discharge to 15% -> triggers again!
        val (_, trig7) = BatteryAlertGuard.evaluate(15, isCharging = false, thresholdPercent = 15, state)
        assertTrue(trig7)
    }

    @Test
    fun batteryAlertGuard_ignoresInvalidPercentages() {
        val (_, neg) = BatteryAlertGuard.evaluate(-1, false, 15, BatteryAlertState())
        val (_, zero) = BatteryAlertGuard.evaluate(0, false, 15, BatteryAlertState())
        val (_, over) = BatteryAlertGuard.evaluate(101, false, 15, BatteryAlertState())
        assertFalse(neg)
        assertFalse(zero)
        assertFalse(over)
    }

    // =========================================================================
    // 6. Distinct Vibration Patterns (SOS vs Low Battery)
    // =========================================================================

    @Test
    fun vibrationPatterns_batteryAlertIsClearlyDistinctFromSosPatterns() {
        val tap1 = SosVibrationPatterns.SOS_TAP_1_MS
        val tap2 = SosVibrationPatterns.SOS_TAP_2_MS
        val sosTrigger = SosVibrationPatterns.SOS_TRIGGERED_MS
        val cooldownBlocked = SosVibrationPatterns.SOS_COOLDOWN_BLOCKED_MS
        val batteryLow = SosVibrationPatterns.BATTERY_LOW_ALERT_MS

        for (pattern in listOf(tap1, tap2, sosTrigger, cooldownBlocked, batteryLow)) {
            assertTrue("Vibration pattern must have at least 2 entries", pattern.size >= 2)
            assertTrue("All timings must be non-negative", pattern.all { it >= 0L })
            assertTrue("Total vibration duration must be positive", pattern.sum() > 0L)
        }

        assertFalse(
            "Battery low vibration must differ from SOS triggered vibration",
            batteryLow.contentEquals(sosTrigger)
        )
        assertFalse(
            "Battery low vibration must differ from SOS tap 1",
            batteryLow.contentEquals(tap1)
        )
        assertNotEquals(
            "Battery low vibration pulse count should be distinct from SOS trigger",
            batteryLow.size,
            sosTrigger.size
        )
        assertTrue(
            "Battery low vibration should be noticeably longer than quick SOS taps",
            batteryLow.sum() > sosTrigger.sum()
        )
    }

    // =========================================================================
    // 7. SOS Runtime State Holder
    // =========================================================================

    @Test
    fun sosStateHolder_resetIdleAndClearMessageBehavePredictably() {
        try {
            SosStateHolder.update {
                it.copy(
                    isCountdownActive = true,
                    countdownRemainingSec = 4,
                    isDispatching = true,
                    isLiveTrackingActive = true,
                    liveUpdatesSent = 2,
                    lastStatusMessage = "SOS active"
                )
            }

            SosStateHolder.clearMessage()
            assertTrue(SosStateHolder.state.value.isLiveTrackingActive)
            assertNull(SosStateHolder.state.value.lastStatusMessage)

            SosStateHolder.resetIdle("Stopped")
            val idle = SosStateHolder.state.value
            assertFalse(idle.isCountdownActive)
            assertEquals(0, idle.countdownRemainingSec)
            assertFalse(idle.isDispatching)
            assertFalse(idle.isLiveTrackingActive)
            assertEquals(0, idle.liveUpdatesSent)
            assertEquals("Stopped", idle.lastStatusMessage)
        } finally {
            SosStateHolder.resetIdle()
        }
    }

    // =========================================================================
    // 8. Static Manifest & SOS Widget XML Security Invariants
    // =========================================================================

    @Test
    fun manifest_remainsStrictlyOfflineAndIsolatesSosComponentsSafely() {
        val doc = parseXml(resolveAppMainFile("AndroidManifest.xml"))

        // Offline guarantee preserved
        val perms = doc.elementsByTag("uses-permission")
        assertTrue(
            "Manifest must NEVER grant INTERNET",
            perms.none { it.androidAttr("name") == "android.permission.INTERNET" && it.toolsAttr("node") != "remove" }
        )
        assertTrue(
            "ACCESS_NETWORK_STATE must remain removed",
            perms.any { it.androidAttr("name") == "android.permission.ACCESS_NETWORK_STATE" && it.toolsAttr("node") == "remove" }
        )

        // WhatsApp package visibility queries declared
        val queryPackages = doc.elementsByTag("queries")
            .flatMap { it.elementsByTag("package") }
            .mapNotNull { it.androidAttr("name") }
            .toSet()
        assertTrue("Manifest must query com.whatsapp", queryPackages.contains("com.whatsapp"))
        assertTrue("Manifest must query com.whatsapp.w4b", queryPackages.contains("com.whatsapp.w4b"))

        // SosDispatchService isolated from RecordingService with location|shortService support
        val sosService = doc.elementsByTag("service").single {
            it.androidAttr("name").orEmpty().endsWith(".SosDispatchService")
        }
        assertEquals("false", sosService.androidAttr("exported"))
        assertEquals("false", sosService.androidAttr("stopWithTask"))
        val sosFgTypes = sosService.androidAttr("foregroundServiceType")
            .orEmpty()
            .split('|')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        assertEquals(setOf("location", "shortService"), sosFgTypes)

        // BatteryMonitorJobService protected by BIND_JOB_SERVICE
        val batteryJobService = doc.elementsByTag("service").single {
            it.androidAttr("name").orEmpty().endsWith(".BatteryMonitorJobService")
        }
        assertEquals("false", batteryJobService.androidAttr("exported"))
        assertEquals("android.permission.BIND_JOB_SERVICE", batteryJobService.androidAttr("permission"))

        // SosCountdownActivity & SosTrampolineActivity must never enter Recents or be exported
        for (suffix in listOf(".SosCountdownActivity", ".SosTrampolineActivity")) {
            val act = doc.elementsByTag("activity").single {
                it.androidAttr("name").orEmpty().endsWith(suffix)
            }
            assertEquals("false", act.androidAttr("exported"))
            assertEquals("true", act.androidAttr("excludeFromRecents"))
            assertEquals("", act.androidAttr("taskAffinity"))
        }
    }

    @Test
    fun sosWidgetXml_disablesPollingAndCentersIcon() {
        val infoDoc = parseXml(resolveAppMainFile("res/xml/acecam_sos_widget_info.xml"))
        assertEquals("0", infoDoc.documentElement.androidAttr("updatePeriodMillis"))

        val layoutDoc = parseXml(resolveAppMainFile("res/layout/widget_acecam_sos_1x1.xml"))
        val gravities = layoutDoc.elementsByTag("*").mapNotNull { it.androidAttr("layout_gravity") }
        assertTrue(
            "widget_acecam_sos_1x1.xml must center its icon (found: $gravities)",
            gravities.any { it.trim() == "center" }
        )
    }

    @Test
    fun proguardRules_keepsSosEnumsAndComponentsForReleaseBuilds() {
        val direct = File("proguard-rules.pro")
        val file = if (direct.exists()) direct else File("app/proguard-rules.pro")
        assertTrue("proguard-rules.pro must exist", file.exists())
        val text = file.readText()
        assertTrue(
            "proguard-rules.pro must keep com.acecam.app.sos enums",
            text.contains("enum com.acecam.app.sos.**")
        )
        assertTrue(
            "proguard-rules.pro must keep com.acecam.app.sos components",
            text.contains("com.acecam.app.sos.**")
        )
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private fun withLocale(locale: Locale, block: () -> Unit) {
        val prev = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            block()
        } finally {
            Locale.setDefault(prev)
        }
    }

    private fun resolveAppMainFile(relativePath: String): File {
        val direct = File("src/main/$relativePath")
        if (direct.exists()) return direct
        val fromRoot = File("app/src/main/$relativePath")
        if (fromRoot.exists()) return fromRoot
        throw AssertionError("Unable to locate $relativePath")
    }

    private fun parseXml(file: File): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun Document.elementsByTag(tagName: String): List<Element> {
        val nodes = getElementsByTagName(tagName)
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun Element.elementsByTag(tagName: String): List<Element> {
        val nodes = getElementsByTagName(tagName)
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun Element.androidAttr(name: String): String? =
        if (hasAttributeNS(ANDROID_NS, name)) getAttributeNS(ANDROID_NS, name) else null

    private fun Element.toolsAttr(name: String): String? =
        if (hasAttributeNS(TOOLS_NS, name)) getAttributeNS(TOOLS_NS, name) else null

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private const val TOOLS_NS = "http://schemas.android.com/tools"
    }
}
