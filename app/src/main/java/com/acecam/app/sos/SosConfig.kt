package com.acecam.app.sos

import java.util.Locale
import kotlin.math.roundToInt

enum class WhatsAppVariant(val packageName: String, val label: String) {
    STANDARD("com.whatsapp", "WhatsApp"),
    BUSINESS("com.whatsapp.w4b", "WhatsApp Business")
}

enum class SosLiveDuration(val minutes: Int, val intervalMinutes: Int) {
    OFF(0, 0),
    MIN_15(15, 3),
    MIN_30(30, 5),
    HOUR_1(60, 10),
    HOURS_8(480, 60)
}

data class SosConfig(
    val emergencyPhone: String = "",
    val secondaryEmergencyPhone: String = "",
    val sosMessage: String = "",
    val whatsAppEnabled: Boolean = false,
    val whatsAppVariant: WhatsAppVariant = WhatsAppVariant.STANDARD,
    val autoSmsEnabled: Boolean = true,
    val smsIncludeMapLink: Boolean = false,
    val includeGps: Boolean = true,
    val autoRecordOnSos: Boolean = true,
    val countdownEnabled: Boolean = true,
    val countdownSeconds: Int = 5,
    val sosLiveDuration: SosLiveDuration = SosLiveDuration.MIN_15,
    val batteryAlertEnabled: Boolean = true,
    val batteryAlertThresholdPercent: Int = 15,
    val batteryAlertSendSms: Boolean = true
) {
    /**
     * Returns 0, 1, or 2 distinct normalized E.164 emergency phone numbers (Primary first, then Secondary).
     */
    fun resolvedEmergencyPhones(): List<String> =
        SosPhoneFormatter.resolveDistinctPhones(emergencyPhone, secondaryEmergencyPhone)
}

object SosPhoneFormatter {
    private const val MIN_DIGITS = 7
    private const val MAX_DIGITS = 15

    /**
     * Normalizes user-entered phone numbers:
     * - Maps Arabic-Indic digits to ASCII
     * - Strips spaces/dashes/parens
     * - Converts leading "00" to "+"
     * - Automatically prefixes "+20" to local 11-digit Egyptian mobiles (010/011/012/015)
     *   so both WhatsApp and international SMS work cleanly out of the box.
     */
    fun normalizePhone(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        val cleaned = buildString {
            for (ch in trimmed) {
                val mapped = mapDigitChar(ch)
                when {
                    mapped == '+' && isEmpty() -> append('+')
                    mapped in '0'..'9' -> append(mapped)
                }
            }
        }

        val normalized = when {
            cleaned.startsWith("00") && cleaned.length > 2 -> "+${cleaned.substring(2)}"
            // Egyptian local 11-digit mobile (010 / 011 / 012 / 015) -> +201...
            cleaned.length == 11 &&
                (cleaned.startsWith("010") ||
                    cleaned.startsWith("011") ||
                    cleaned.startsWith("012") ||
                    cleaned.startsWith("015")) -> "+20${cleaned.substring(1)}"
            else -> cleaned
        }

        val digitCount = normalized.count { it in '0'..'9' }
        return if (digitCount in MIN_DIGITS..MAX_DIGITS) normalized else ""
    }

    /**
     * Detects the common mistake in Egypt of typing "02" instead of "+20" before a mobile number.
     */
    fun looksLikeEgyptZeroTwoMistake(raw: String): Boolean {
        val digitsOnly = buildString {
            for (ch in raw.trim()) {
                val mapped = mapDigitChar(ch)
                if (mapped == '+' && isEmpty()) append('+')
                else if (mapped in '0'..'9') append(mapped)
            }
        }
        if (digitsOnly.startsWith("+")) return false
        return (digitsOnly.startsWith("0201") && digitsOnly.length in 12..14) ||
            (digitsOnly.startsWith("0210") ||
                digitsOnly.startsWith("0211") ||
                digitsOnly.startsWith("0212") ||
                digitsOnly.startsWith("0215"))
    }

    /**
     * Extracts digits-only representation for WhatsApp `wa.me/<digits>` and `jid`.
     */
    fun toWhatsAppDigits(rawOrNormalized: String): String {
        val normalized = normalizePhone(rawOrNormalized)
        if (normalized.isEmpty()) return ""
        return normalized.filter { it in '0'..'9' }
    }

    fun isValidPhone(raw: String): Boolean = normalizePhone(raw).isNotEmpty()

    /**
     * Normalizes, validates, and deduplicates multiple emergency phone candidates while preserving order.
     */
    fun resolveDistinctPhones(vararg rawPhones: String): List<String> =
        rawPhones.map { normalizePhone(it) }.filter { it.isNotEmpty() }.distinct()

    internal fun mapDigitChar(ch: Char): Char = when (ch) {
        in '\u0660'..'\u0669' -> ('0'.code + (ch.code - 0x0660)).toChar()
        in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - 0x06F0)).toChar()
        else -> ch
    }
}

object SosMessageBuilder {

    const val MAX_CUSTOM_SOS_CHARS = 70

    const val DEFAULT_SOS_EN = "Emergency! I need urgent help. Please contact me immediately."
    const val DEFAULT_SOS_AR = "استغاثة عاجلة! أحتاج مساعدة فوراً، يرجى التواصل معي الآن."

    fun buildGoogleMapsUrl(latitude: Double, longitude: Double): String {
        return String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", latitude, longitude)
    }

    /**
     * Formats coordinates with 5 decimal places (~1.1 m precision) using ASCII digits under any locale.
     */
    fun formatCoordinates(latitude: Double, longitude: Double): String {
        return String.format(Locale.US, "%.5f,%.5f", latitude, longitude)
    }

    /**
     * SMS #1 — User's SOS text ONLY (strictly URL-free, single-part <= 70 chars in Arabic).
     * Coordinates are sent separately in SMS #2 via [buildSmsLocationInstructionMessage].
     * Appends a short location-off hint only when GPS is turned off (no SMS #2 will follow),
     * while preserving the <= 70-char single-part budget.
     */
    fun buildSmsPrimaryMessage(
        customText: String,
        isArabic: Boolean,
        locationOffHint: Boolean = false
    ): String {
        val base = customText.trim()
            .take(MAX_CUSTOM_SOS_CHARS)
            .ifEmpty { if (isArabic) DEFAULT_SOS_AR else DEFAULT_SOS_EN }
        if (!locationOffHint) return base

        val suffix = if (isArabic) "\n(الموقع مغلق)" else "\n(GPS off)"
        return when {
            base.length + suffix.length <= MAX_CUSTOM_SOS_CHARS -> "$base$suffix"
            base.trimEnd('.').length + suffix.length <= MAX_CUSTOM_SOS_CHARS ->
                "${base.trimEnd('.')}$suffix"
            else -> base
        }
    }

    /**
     * SMS #2 — Self-explanatory, strictly URL-free AND brand-name-free GPS coordinates
     * (never uses "Google" / "جوجل" because carrier anti-phishing firewalls silently drop SMS
     * containing major brand names). Always <= 57 chars even with worst-case global coordinates.
     */
    fun buildSmsLocationInstructionMessage(
        location: SosLocationSnapshot,
        isArabic: Boolean
    ): String {
        val coords = formatCoordinates(location.latitude, location.longitude)
        if (SosLocationEvaluator.isImmediatelyUsable(location) ||
            location.ageMs in 0L..SosLocationEvaluator.FRESH_LOCATION_MAX_AGE_MS
        ) {
            return if (isArabic) {
                "انسخ موقعي على الخريطة:\n$coords"
            } else {
                "Copy my location on Maps:\n$coords"
            }
        }
        val mins = (location.ageMs / 60_000L).coerceAtLeast(1L)
        val compactAge = if (mins < 60L) {
            if (isArabic) "${mins}د" else "${mins}m"
        } else {
            val hrs = (mins / 60L).coerceAtLeast(1L)
            if (isArabic) "${hrs}س" else "${hrs}h"
        }
        return if (isArabic) {
            "آخر موقع ($compactAge) - انسخه على الخريطة:\n$coords"
        } else {
            "Last GPS ($compactAge) - copy on Maps:\n$coords"
        }
    }

    /**
     * Optional separate compact pure-ASCII GSM-7 single-part SMS containing only the clickable
     * Google Maps link. Disabled by default so strict mobile carriers never waste credit on
     * silently filtered URLs.
     */
    fun buildSmsMapLinkMessage(latitude: Double, longitude: Double): String {
        return "https://maps.google.com/?q=${formatCoordinates(latitude, longitude)}"
    }

    fun buildSmsFollowUpGpsMessage(
        latitude: Double,
        longitude: Double,
        isArabic: Boolean
    ): String {
        val coords = formatCoordinates(latitude, longitude)
        return if (isArabic) {
            "موقعي الدقيق على الخريطة:\n$coords"
        } else {
            "Exact location on Maps:\n$coords"
        }
    }

    fun buildSmsLiveUpdateMessage(
        latitude: Double,
        longitude: Double,
        updateNumber: Int,
        isArabic: Boolean
    ): String {
        val coords = formatCoordinates(latitude, longitude)
        return if (isArabic) {
            "تحديث موقع #$updateNumber على الخريطة:\n$coords"
        } else {
            "SOS Live #$updateNumber on Maps:\n$coords"
        }
    }

    fun buildSmsBatteryAlertMessage(
        batteryPercent: Int,
        location: SosLocationSnapshot?,
        isArabic: Boolean
    ): String {
        if (location == null) {
            return if (isArabic) {
                "تنبيه بطارية: بطاريتي وصلت $batteryPercent%"
            } else {
                "Low battery: my phone is at $batteryPercent%"
            }
        }
        val coords = formatCoordinates(location.latitude, location.longitude)
        return if (isArabic) {
            "بطاريتي $batteryPercent% - موقعي على الخريطة:\n$coords"
        } else {
            "Low battery $batteryPercent% - location on Maps:\n$coords"
        }
    }

    /**
     * Reassuring single-part, URL-free SMS sent once when the charger is connected (or battery
     * recovers) after a low-battery alert was previously sent.
     */
    fun buildSmsBatterySafeMessage(
        batteryPercent: Int,
        location: SosLocationSnapshot?,
        isArabic: Boolean
    ): String {
        if (location == null) {
            return if (isArabic) {
                "تم توصيل الشاحن — البطارية الآن $batteryPercent%."
            } else {
                "Charger plugged in - battery is now $batteryPercent%."
            }
        }
        val coords = formatCoordinates(location.latitude, location.longitude)
        return if (isArabic) {
            "تم توصيل الشاحن ($batteryPercent%) - موقعي على الخريطة:\n$coords"
        } else {
            "Charger plugged in ($batteryPercent%) - Maps:\n$coords"
        }
    }

    fun buildRealSmsTestMessage(isArabic: Boolean): String {
        return if (isArabic) {
            "تجربة AceCam: رسائل الطوارئ SMS تعمل بنجاح."
        } else {
            "AceCam Test: Offline SOS SMS delivery is working."
        }
    }

    fun buildPrimaryMessage(
        customText: String,
        location: SosLocationSnapshot?,
        isArabic: Boolean,
        locationOffHint: Boolean
    ): String {
        val base = customText.trim().ifEmpty {
            if (isArabic) DEFAULT_SOS_AR else DEFAULT_SOS_EN
        }
        return when {
            location != null && SosLocationEvaluator.isImmediatelyUsable(location) -> {
                val url = buildGoogleMapsUrl(location.latitude, location.longitude)
                if (isArabic) "$base\nموقعي الآن: $url" else "$base\nMy location: $url"
            }
            location != null -> {
                val url = buildGoogleMapsUrl(location.latitude, location.longitude)
                val ageText = SosLocationEvaluator.formatAgeMinutes(location.ageMs, isArabic)
                if (isArabic) {
                    "$base\nآخر موقع محفوظ ($ageText): $url"
                } else {
                    "$base\nLast known location ($ageText): $url"
                }
            }
            locationOffHint -> {
                if (isArabic) {
                    "$base\n(الموقع مغلق على الهاتف)"
                } else {
                    "$base\n(Location is turned off on phone)"
                }
            }
            else -> base
        }
    }

    fun buildFollowUpGpsMessage(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float,
        isArabic: Boolean
    ): String {
        val url = buildGoogleMapsUrl(latitude, longitude)
        val acc = accuracyMeters.roundToInt().coerceAtLeast(1)
        return if (isArabic) {
            "موقعي الدقيق الآن (دقة ~${acc}م): $url"
        } else {
            "Exact live location (~${acc}m): $url"
        }
    }

    fun buildLiveUpdateMessage(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float,
        updateNumber: Int,
        isArabic: Boolean
    ): String {
        val url = buildGoogleMapsUrl(latitude, longitude)
        val acc = accuracyMeters.roundToInt().coerceAtLeast(1)
        return if (isArabic) {
            "تحديث موقع الطوارئ #$updateNumber (دقة ~${acc}م): $url"
        } else {
            "SOS Live location #$updateNumber (~${acc}m): $url"
        }
    }

    fun buildBatteryAlertMessage(
        batteryPercent: Int,
        location: SosLocationSnapshot?,
        isArabic: Boolean
    ): String {
        val header = if (isArabic) {
            "تنبيه بطارية: بطاريتي وصلت $batteryPercent%"
        } else {
            "Low battery alert: my phone is at $batteryPercent%"
        }
        if (location == null) return header
        val url = buildGoogleMapsUrl(location.latitude, location.longitude)
        return if (isArabic) {
            "$header\nآخر موقع: $url"
        } else {
            "$header\nLast location: $url"
        }
    }
}
