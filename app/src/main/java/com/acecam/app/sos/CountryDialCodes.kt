package com.acecam.app.sos

import java.util.Locale

data class CountryDialCode(
    val iso: String,
    val flag: String,
    val dialCode: String,
    val nameEn: String,
    val nameAr: String,
    val exampleLocal: String = "1012345678",
    val stripLeadingZero: Boolean = true
)

/**
 * 100% offline international country dial code catalog & E.164 helpers (zero external libraries).
 * Arab/MENA countries are pinned at the top for fast access, followed by worldwide countries.
 */
object CountryDialCodes {

    val EGYPT = CountryDialCode("EG", "🇪🇬", "20", "Egypt", "مصر", "1012345678")

    val ALL: List<CountryDialCode> = listOf(
        // Egypt & Arab / MENA countries pinned at top
        EGYPT,
        CountryDialCode("SA", "🇸🇦", "966", "Saudi Arabia", "السعودية", "501234567"),
        CountryDialCode("AE", "🇦🇪", "971", "United Arab Emirates", "الإمارات", "501234567"),
        CountryDialCode("KW", "🇰🇼", "965", "Kuwait", "الكويت", "50012345", stripLeadingZero = false),
        CountryDialCode("QA", "🇶🇦", "974", "Qatar", "قطر", "50123456", stripLeadingZero = false),
        CountryDialCode("BH", "🇧🇭", "973", "Bahrain", "البحرين", "36001234", stripLeadingZero = false),
        CountryDialCode("OM", "🇴🇲", "968", "Oman", "عُمان", "92123456", stripLeadingZero = false),
        CountryDialCode("JO", "🇯🇴", "962", "Jordan", "الأردن", "790123456"),
        CountryDialCode("PS", "🇵🇸", "970", "Palestine", "فلسطين", "599123456"),
        CountryDialCode("LB", "🇱🇧", "961", "Lebanon", "لبنان", "71123456"),
        CountryDialCode("IQ", "🇮🇶", "964", "Iraq", "العراق", "7701234567"),
        CountryDialCode("SY", "🇸🇾", "963", "Syria", "سوريا", "944123456"),
        CountryDialCode("YE", "🇾🇪", "967", "Yemen", "اليمن", "712345678"),
        CountryDialCode("SD", "🇸🇩", "249", "Sudan", "السودان", "911234567"),
        CountryDialCode("LY", "🇱🇾", "218", "Libya", "ليبيا", "912345678"),
        CountryDialCode("TN", "🇹🇳", "216", "Tunisia", "تونس", "20123456", stripLeadingZero = false),
        CountryDialCode("DZ", "🇩🇿", "213", "Algeria", "الجزائر", "551234567"),
        CountryDialCode("MA", "🇲🇦", "212", "Morocco", "المغرب", "612345678"),
        CountryDialCode("MR", "🇲🇷", "222", "Mauritania", "موريتانيا", "22123456", stripLeadingZero = false),
        CountryDialCode("SO", "🇸🇴", "252", "Somalia", "الصومال", "615123456"),
        CountryDialCode("DJ", "🇩🇯", "253", "Djibouti", "جيبوتي", "77123456", stripLeadingZero = false),
        CountryDialCode("KM", "🇰🇲", "269", "Comoros", "جزر القمر", "3212345", stripLeadingZero = false),

        // Global countries
        CountryDialCode("US", "🇺🇸", "1", "United States", "الولايات المتحدة", "4155552671", stripLeadingZero = false),
        CountryDialCode("CA", "🇨🇦", "1", "Canada", "كندا", "4165550199", stripLeadingZero = false),
        CountryDialCode("GB", "🇬🇧", "44", "United Kingdom", "المملكة المتحدة", "7911123456"),
        CountryDialCode("DE", "🇩🇪", "49", "Germany", "ألمانيا", "15123456789"),
        CountryDialCode("FR", "🇫🇷", "33", "France", "فرنسا", "612345678"),
        CountryDialCode("IT", "🇮🇹", "39", "Italy", "إيطاليا", "3123456789", stripLeadingZero = false),
        CountryDialCode("ES", "🇪🇸", "34", "Spain", "إسبانيا", "612345678", stripLeadingZero = false),
        CountryDialCode("NL", "🇳🇱", "31", "Netherlands", "هولندا", "612345678"),
        CountryDialCode("BE", "🇧🇪", "32", "Belgium", "بلجيكا", "470123456"),
        CountryDialCode("CH", "🇨🇭", "41", "Switzerland", "سويسرا", "781234567"),
        CountryDialCode("AT", "🇦🇹", "43", "Austria", "النمسا", "6641234567"),
        CountryDialCode("SE", "🇸🇪", "46", "Sweden", "السويد", "701234567"),
        CountryDialCode("NO", "🇳🇴", "47", "Norway", "النرويج", "40612345", stripLeadingZero = false),
        CountryDialCode("DK", "🇩🇰", "45", "Denmark", "الدنمارك", "32123456", stripLeadingZero = false),
        CountryDialCode("FI", "🇫🇮", "358", "Finland", "فنلندا", "412345678"),
        CountryDialCode("IE", "🇮🇪", "353", "Ireland", "أيرلندا", "851234567"),
        CountryDialCode("PT", "🇵🇹", "351", "Portugal", "البرتغال", "912345678", stripLeadingZero = false),
        CountryDialCode("GR", "🇬🇷", "30", "Greece", "اليونان", "6912345678", stripLeadingZero = false),
        CountryDialCode("PL", "🇵🇱", "48", "Poland", "بولندا", "512345678", stripLeadingZero = false),
        CountryDialCode("CZ", "🇨🇿", "420", "Czech Republic", "التشيك", "601123456", stripLeadingZero = false),
        CountryDialCode("RO", "🇷🇴", "40", "Romania", "رومانيا", "712034567"),
        CountryDialCode("HU", "🇭🇺", "36", "Hungary", "المجر", "201234567"),
        CountryDialCode("UA", "🇺🇦", "380", "Ukraine", "أوكرانيا", "501234567"),
        CountryDialCode("RU", "🇷🇺", "7", "Russia", "روسيا", "9123456789"),
        CountryDialCode("TR", "🇹🇷", "90", "Turkey", "تركيا", "5012345678"),
        CountryDialCode("AU", "🇦🇺", "61", "Australia", "أستراليا", "412345678"),
        CountryDialCode("NZ", "🇳🇿", "64", "New Zealand", "نيوزيلندا", "211234567"),
        CountryDialCode("IN", "🇮🇳", "91", "India", "الهند", "9876543210"),
        CountryDialCode("PK", "🇵🇰", "92", "Pakistan", "باكستان", "3012345678"),
        CountryDialCode("BD", "🇧🇩", "880", "Bangladesh", "بنغلاديش", "1812345678"),
        CountryDialCode("ID", "🇮🇩", "62", "Indonesia", "إندونيسيا", "8123456789"),
        CountryDialCode("MY", "🇲🇾", "60", "Malaysia", "ماليزيا", "123456789"),
        CountryDialCode("SG", "🇸🇬", "65", "Singapore", "سنغافورة", "81234567", stripLeadingZero = false),
        CountryDialCode("PH", "🇵🇭", "63", "Philippines", "الفلبين", "9171234567"),
        CountryDialCode("TH", "🇹🇭", "66", "Thailand", "تايلاند", "812345678"),
        CountryDialCode("VN", "🇻🇳", "84", "Vietnam", "فيتنام", "912345678"),
        CountryDialCode("JP", "🇯🇵", "81", "Japan", "اليابان", "9012345678"),
        CountryDialCode("KR", "🇰🇷", "82", "South Korea", "كوريا الجنوبية", "1012345678"),
        CountryDialCode("CN", "🇨🇳", "86", "China", "الصين", "13123456789"),
        CountryDialCode("HK", "🇭🇰", "852", "Hong Kong", "هونغ كونغ", "51234567", stripLeadingZero = false),
        CountryDialCode("TW", "🇹🇼", "886", "Taiwan", "تايوان", "912345678"),
        CountryDialCode("BR", "🇧🇷", "55", "Brazil", "البرازيل", "11961234567"),
        CountryDialCode("MX", "🇲🇽", "52", "Mexico", "المكسيك", "5512345678", stripLeadingZero = false),
        CountryDialCode("AR", "🇦🇷", "54", "Argentina", "الأرجنتين", "91123456789"),
        CountryDialCode("CO", "🇨🇴", "57", "Colombia", "كولومبيا", "3211234567", stripLeadingZero = false),
        CountryDialCode("CL", "🇨🇱", "56", "Chile", "تشيلي", "961234567", stripLeadingZero = false),
        CountryDialCode("ZA", "🇿🇦", "27", "South Africa", "جنوب أفريقيا", "711234567"),
        CountryDialCode("NG", "🇳🇬", "234", "Nigeria", "نيجيريا", "8021234567"),
        CountryDialCode("KE", "🇰🇪", "254", "Kenya", "كينيا", "712123456"),
        CountryDialCode("ET", "🇪🇹", "251", "Ethiopia", "إثيوبيا", "911234567"),
        CountryDialCode("GH", "🇬🇭", "233", "Ghana", "غانا", "231234567"),
        CountryDialCode("TZ", "🇹🇿", "255", "Tanzania", "تنزانيا", "621234567"),
        CountryDialCode("UG", "🇺🇬", "256", "Uganda", "أوغندا", "712345678"),
        CountryDialCode("SN", "🇸🇳", "221", "Senegal", "السنغال", "701234567", stripLeadingZero = false)
    )

    private val byDialCodeDesc: List<CountryDialCode> =
        ALL.sortedByDescending { it.dialCode.length }

    fun findByIso(iso: String?): CountryDialCode? {
        if (iso.isNullOrBlank()) return null
        return ALL.firstOrNull { it.iso.equals(iso.trim(), ignoreCase = true) }
    }

    fun defaultCountry(
        locale: Locale = Locale.getDefault(),
        networkCountryIso: String? = null
    ): CountryDialCode {
        return findByIso(networkCountryIso)
            ?: findByIso(locale.country)
            ?: EGYPT
    }

    /**
     * Splits a stored or pasted phone number into (CountryDialCode, localDigits).
     * Falls back to [fallbackCountry] when no international prefix is recognized.
     */
    fun splitPhone(
        rawPhone: String,
        fallbackCountry: CountryDialCode = EGYPT
    ): Pair<CountryDialCode, String> {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) return fallbackCountry to ""

        val cleaned = buildString {
            for (ch in trimmed) {
                val mapped = SosPhoneFormatter.mapDigitChar(ch)
                when {
                    mapped == '+' && isEmpty() -> append('+')
                    mapped in '0'..'9' -> append(mapped)
                }
            }
        }

        val withPlus = when {
            cleaned.startsWith("+") -> cleaned
            cleaned.startsWith("00") && cleaned.length > 2 -> "+${cleaned.substring(2)}"
            cleaned.length == 11 &&
                (cleaned.startsWith("010") ||
                    cleaned.startsWith("011") ||
                    cleaned.startsWith("012") ||
                    cleaned.startsWith("015")) -> "+20${cleaned.substring(1)}"
            else -> ""
        }

        if (withPlus.startsWith("+")) {
            val digits = withPlus.substring(1)
            val matched = byDialCodeDesc.firstOrNull { digits.startsWith(it.dialCode) }
            if (matched != null) {
                return matched to digits.substring(matched.dialCode.length)
            }
            return fallbackCountry to withPlus
        }

        return fallbackCountry to cleaned
    }

    /**
     * Combines a chosen [country] and a user-entered local/national number into E.164 format.
     * If the user pasted a full international number starting with `+` or `00`, respects it directly.
     */
    fun combineToE164(country: CountryDialCode, rawLocalInput: String): String {
        val trimmed = rawLocalInput.trim()
        if (trimmed.isEmpty()) return ""

        val cleaned = buildString {
            for (ch in trimmed) {
                val mapped = SosPhoneFormatter.mapDigitChar(ch)
                when {
                    mapped == '+' && isEmpty() -> append('+')
                    mapped in '0'..'9' -> append(mapped)
                }
            }
        }

        if (cleaned.startsWith("+") || (cleaned.startsWith("00") && cleaned.length > 4)) {
            return SosPhoneFormatter.normalizePhone(cleaned)
        }

        var localDigits = cleaned.filter { it in '0'..'9' }
        if (localDigits.isEmpty()) return ""

        // Guard common Egypt "02..." mistake before stripping leading zero
        if (country.iso == "EG" && SosPhoneFormatter.looksLikeEgyptZeroTwoMistake(localDigits)) {
            return ""
        }

        if (country.stripLeadingZero) {
            localDigits = localDigits.trimStart('0')
        }
        if (localDigits.isEmpty()) return ""

        return SosPhoneFormatter.normalizePhone("+${country.dialCode}$localDigits")
    }

    fun search(query: String): List<CountryDialCode> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return ALL
        val qNoPlus = q.removePrefix("+")
        return ALL.filter { c ->
            c.nameEn.lowercase(Locale.US).contains(q) ||
                c.nameAr.contains(q) ||
                c.iso.lowercase(Locale.US) == q ||
                c.dialCode.startsWith(qNoPlus) ||
                "+${c.dialCode}".startsWith(q)
        }
    }
}
