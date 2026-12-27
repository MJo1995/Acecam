package com.acecam.app

import com.acecam.app.sos.CountryDialCodes
import com.acecam.app.sos.SosConfig
import com.acecam.app.sos.SosLocationSnapshot
import com.acecam.app.sos.SosMessageBuilder
import com.acecam.app.sos.SosSmsSender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Unit tests for international country dial codes, single-part anti-filter SMS formatting,
 * and OEM-safe SMS chunk fallback.
 */
class InternationalPhoneAndSmsTest {

    @Test
    fun countryDialCodes_combinesAndSplitsEgyptAndInternationalNumbers() {
        val egypt = CountryDialCodes.EGYPT
        val saudi = CountryDialCodes.findByIso("SA")!!
        val uk = CountryDialCodes.findByIso("GB")!!
        val us = CountryDialCodes.findByIso("US")!!

        // Egypt: strips leading 0 and handles Arabic-Indic digits
        assertEquals("+201012345678", CountryDialCodes.combineToE164(egypt, "01012345678"))
        assertEquals("+201012345678", CountryDialCodes.combineToE164(egypt, "1012345678"))
        assertEquals("+201012345678", CountryDialCodes.combineToE164(egypt, "٠١٠١٢٣٤٥٦٧٨"))
        // Egypt 02 mistake rejected
        assertEquals("", CountryDialCodes.combineToE164(egypt, "021012345678"))

        // Saudi Arabia, UK, US
        assertEquals("+966501234567", CountryDialCodes.combineToE164(saudi, "0501234567"))
        assertEquals("+966501234567", CountryDialCodes.combineToE164(saudi, "501234567"))
        assertEquals("+447911123456", CountryDialCodes.combineToE164(uk, "07911 123456"))
        assertEquals("+14155552671", CountryDialCodes.combineToE164(us, "(415) 555-2671"))

        // Pasting full international number overrides selected country
        assertEquals("+971501234567", CountryDialCodes.combineToE164(egypt, "+971501234567"))
        assertEquals("+4915123456789", CountryDialCodes.combineToE164(egypt, "004915123456789"))

        // Splitting stored E.164 matches longest country code
        val (splitSa, localSa) = CountryDialCodes.splitPhone("+966501234567")
        assertEquals("SA", splitSa.iso)
        assertEquals("501234567", localSa)

        val (splitEg, localEg) = CountryDialCodes.splitPhone("01012345678")
        assertEquals("EG", splitEg.iso)
        assertEquals("1012345678", localEg)
    }

    @Test
    fun countryDialCodes_searchMatchesArabicEnglishIsoAndDialCode() {
        assertTrue(CountryDialCodes.search("السعودية").any { it.iso == "SA" })
        assertTrue(CountryDialCodes.search("germany").any { it.iso == "DE" })
        assertTrue(CountryDialCodes.search("+971").any { it.iso == "AE" })
        assertTrue(CountryDialCodes.search("GB").any { it.iso == "GB" })
    }

    @Test
    fun smsPrimaryMessage_isUserTextOnlyCappedAt70CharsAndUrlFree() {
        assertEquals(70, SosMessageBuilder.MAX_CUSTOM_SOS_CHARS)

        val arDefault = SosMessageBuilder.buildSmsPrimaryMessage("", isArabic = true, locationOffHint = false)
        assertTrue("Arabic SMS #1 default must be <= 70 chars, was ${arDefault.length}", arDefault.length <= 70)
        assertEquals(1, SosSmsSender.fallbackSplitSms(arDefault).size)
        assertFalse(arDefault.contains("http", ignoreCase = true))
        assertFalse(arDefault.contains(".com", ignoreCase = true))

        val enDefault = SosMessageBuilder.buildSmsPrimaryMessage("", isArabic = false, locationOffHint = false)
        assertTrue("English SMS #1 default must be <= 70 chars, was ${enDefault.length}", enDefault.length <= 70)
        assertTrue(enDefault.all { it.code in 0x0A..0x7E })
        assertEquals(1, SosSmsSender.fallbackSplitSms(enDefault).size)
        assertFalse(enDefault.contains("http", ignoreCase = true))
        assertFalse(enDefault.contains(".com", ignoreCase = true))

        // Location-off hint preserves <= 70 chars single-part budget
        val arLocOff = SosMessageBuilder.buildSmsPrimaryMessage("", isArabic = true, locationOffHint = true)
        assertTrue("Arabic SMS #1 with location-off hint must be <= 70 chars, was ${arLocOff.length}", arLocOff.length <= 70)
        assertTrue(arLocOff.contains("(الموقع مغلق)"))
        assertEquals(1, SosSmsSender.fallbackSplitSms(arLocOff).size)

        val enLocOff = SosMessageBuilder.buildSmsPrimaryMessage("", isArabic = false, locationOffHint = true)
        assertTrue("English SMS #1 with location-off hint must be <= 70 chars, was ${enLocOff.length}", enLocOff.length <= 70)
        assertTrue(enLocOff.contains("(GPS off)"))
        assertEquals(1, SosSmsSender.fallbackSplitSms(enLocOff).size)

        // Custom text > 70 chars is strictly capped to 70 chars
        val longCustomAr = "أ".repeat(120)
        val cappedAr = SosMessageBuilder.buildSmsPrimaryMessage(longCustomAr, isArabic = true, locationOffHint = false)
        assertEquals(70, cappedAr.length)
        assertEquals(1, SosSmsSender.fallbackSplitSms(cappedAr).size)

        val cappedWithLocOff = SosMessageBuilder.buildSmsPrimaryMessage(longCustomAr, isArabic = true, locationOffHint = true)
        assertEquals(70, cappedWithLocOff.length)
        assertEquals(1, SosSmsSender.fallbackSplitSms(cappedWithLocOff).size)
    }

    @Test
    fun smsLocationFollowUpLiveAndBatteryMessages_areSinglePartUnderWorstCaseCoordsAndStrictlyUrlFree() {
        val worstFresh = SosLocationSnapshot(-179.99999, -179.99999, 10f, 3_000L)
        val worstStaleMins = SosLocationSnapshot(-179.99999, -179.99999, 40f, 59L * 60_000L)
        val worstStaleHours = SosLocationSnapshot(-179.99999, -179.99999, 40f, 23L * 60L * 60_000L)
        val expectedCoords = "-179.99999,-179.99999"

        val arMessages = listOf(
            SosMessageBuilder.buildSmsLocationInstructionMessage(worstFresh, isArabic = true),
            SosMessageBuilder.buildSmsLocationInstructionMessage(worstStaleMins, isArabic = true),
            SosMessageBuilder.buildSmsLocationInstructionMessage(worstStaleHours, isArabic = true),
            SosMessageBuilder.buildSmsFollowUpGpsMessage(-179.99999, -179.99999, isArabic = true),
            SosMessageBuilder.buildSmsLiveUpdateMessage(-179.99999, -179.99999, updateNumber = 99, isArabic = true),
            SosMessageBuilder.buildSmsBatteryAlertMessage(100, worstFresh, isArabic = true),
            SosMessageBuilder.buildSmsBatterySafeMessage(100, worstFresh, isArabic = true),
            SosMessageBuilder.buildSmsBatteryAlertMessage(15, null, isArabic = true),
            SosMessageBuilder.buildSmsBatterySafeMessage(22, null, isArabic = true),
            SosMessageBuilder.buildRealSmsTestMessage(isArabic = true)
        )

        for (msg in arMessages) {
            assertTrue("Arabic SMS must be <= 70 chars (was ${msg.length}): $msg", msg.length <= 70)
            assertEquals("Arabic SMS must be single-part: $msg", 1, SosSmsSender.fallbackSplitSms(msg).size)
            assertFalse("Arabic SMS must contain zero http: $msg", msg.contains("http", ignoreCase = true))
            assertFalse("Arabic SMS must contain zero .com: $msg", msg.contains(".com", ignoreCase = true))
            assertFalse("Arabic SMS must contain zero brand keyword (جوجل): $msg", msg.contains("جوجل"))
            assertFalse("Arabic SMS must contain zero brand keyword (Google): $msg", msg.contains("google", ignoreCase = true))
        }
        // Coordinate-bearing Arabic messages include exact worst-case coords and carrier-safe Maps hint
        for (msg in arMessages.take(7)) {
            assertTrue("Expected coordinates in: $msg", msg.contains(expectedCoords))
            assertTrue("Expected map phrasing in: $msg", msg.contains("على الخريطة"))
        }

        val enMessages = listOf(
            SosMessageBuilder.buildSmsLocationInstructionMessage(worstFresh, isArabic = false),
            SosMessageBuilder.buildSmsLocationInstructionMessage(worstStaleMins, isArabic = false),
            SosMessageBuilder.buildSmsLocationInstructionMessage(worstStaleHours, isArabic = false),
            SosMessageBuilder.buildSmsFollowUpGpsMessage(-179.99999, -179.99999, isArabic = false),
            SosMessageBuilder.buildSmsLiveUpdateMessage(-179.99999, -179.99999, updateNumber = 99, isArabic = false),
            SosMessageBuilder.buildSmsBatteryAlertMessage(100, worstFresh, isArabic = false),
            SosMessageBuilder.buildSmsBatterySafeMessage(100, worstFresh, isArabic = false),
            SosMessageBuilder.buildSmsBatteryAlertMessage(15, null, isArabic = false),
            SosMessageBuilder.buildSmsBatterySafeMessage(22, null, isArabic = false),
            SosMessageBuilder.buildRealSmsTestMessage(isArabic = false)
        )

        for (msg in enMessages) {
            assertTrue("English SMS must be <= 70 chars (was ${msg.length}): $msg", msg.length <= 70)
            assertTrue("English SMS must be pure ASCII GSM-7: $msg", msg.all { it.code in 0x0A..0x7E })
            assertEquals("English SMS must be single-part: $msg", 1, SosSmsSender.fallbackSplitSms(msg).size)
            assertFalse("English SMS must contain zero http: $msg", msg.contains("http", ignoreCase = true))
            assertFalse("English SMS must contain zero .com: $msg", msg.contains(".com", ignoreCase = true))
            assertFalse("English SMS must contain zero brand keyword (Google): $msg", msg.contains("google", ignoreCase = true))
        }
        for (msg in enMessages.take(7)) {
            assertTrue("Expected coordinates in: $msg", msg.contains(expectedCoords))
            assertTrue("Expected Maps phrasing in: $msg", msg.contains("Maps"))
        }
    }

    @Test
    fun smsMapLinkMessage_isOptionalByDefaultAndPureAsciiUnderArabicLocale() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            val linkSms = SosMessageBuilder.buildSmsMapLinkMessage(30.044420, 31.235712)
            assertEquals("https://maps.google.com/?q=30.04442,31.23571", linkSms)
            assertTrue(linkSms.length <= 160)
            assertTrue(linkSms.all { it.code in 0x20..0x7E })
            // Default is false so strict mobile carriers don't drop or waste credit on URL SMS
            assertFalse(SosConfig().smsIncludeMapLink)
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun smsFallbackChunker_respectsGsm7AndUcs2Limits() {
        val shortArabic = "استغاثة عاجلة! موقعي: 30.04442,31.23571"
        assertEquals(1, SosSmsSender.fallbackSplitSms(shortArabic).size)

        val longArabic = "أ".repeat(140)
        val arabicParts = SosSmsSender.fallbackSplitSms(longArabic)
        assertEquals(3, arabicParts.size)
        assertEquals(67, arabicParts[0].length)
        assertEquals(67, arabicParts[1].length)
        assertEquals(6, arabicParts[2].length)

        val shortAscii = "A".repeat(160)
        assertEquals(1, SosSmsSender.fallbackSplitSms(shortAscii).size)

        val longAscii = "A".repeat(200)
        val asciiParts = SosSmsSender.fallbackSplitSms(longAscii)
        assertEquals(2, asciiParts.size)
        assertEquals(153, asciiParts[0].length)
        assertEquals(47, asciiParts[1].length)
    }
}
