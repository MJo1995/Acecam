package com.acecam.app.data

import android.os.Build
import java.util.Locale

enum class OemFamily {
    ONEPLUS_OPPO_REALME,
    XIAOMI,
    SAMSUNG,
    VIVO,
    HUAWEI_HONOR,
    GENERIC
}

data class OemGuide(
    val family: OemFamily,
    val title: String,
    val steps: List<String>
)

object OemBatteryGuide {

    fun currentDevice(): OemGuide = resolve(Build.MANUFACTURER, Build.BRAND)

    fun resolve(manufacturer: String?, brand: String?): OemGuide {
        val m = manufacturer?.trim()?.lowercase(Locale.US).orEmpty()
        val b = brand?.trim()?.lowercase(Locale.US).orEmpty()
        val combined = "$m $b"

        return when {
            combined.contains("oneplus") ||
                combined.contains("oppo") ||
                combined.contains("realme") -> OemGuide(
                family = OemFamily.ONEPLUS_OPPO_REALME,
                title = "Background Stability (OnePlus / OPPO / Realme)",
                steps = listOf(
                    "Open App Settings → Battery usage → Allow background activity.",
                    "Lock AceCam in the Recent Apps switcher so ColorOS/OxygenOS does not kill it on swipe.",
                    "Disable Face Unlock if recording with the Front camera while turning the screen on."
                )
            )

            combined.contains("xiaomi") ||
                combined.contains("redmi") ||
                combined.contains("poco") -> OemGuide(
                family = OemFamily.XIAOMI,
                title = "Background Stability (Xiaomi / Redmi / POCO)",
                steps = listOf(
                    "Open App Settings → Battery saver → select No restrictions.",
                    "Enable Autostart (Background autostart) for AceCam in App Permissions.",
                    "Lock AceCam in the Recent Apps switcher so HyperOS/MIUI keeps recording alive."
                )
            )

            combined.contains("samsung") -> OemGuide(
                family = OemFamily.SAMSUNG,
                title = "Background Stability (Samsung One UI)",
                steps = listOf(
                    "Open App Settings → Battery → select Unrestricted.",
                    "Add AceCam to Settings → Battery → Background usage limits → Never sleeping apps.",
                    "Keep AceCam unlocked from camera conflicts while recording with screen off."
                )
            )

            combined.contains("vivo") || combined.contains("iqoo") -> OemGuide(
                family = OemFamily.VIVO,
                title = "Background Stability (Vivo / iQOO)",
                steps = listOf(
                    "Open App Settings → Battery → enable High background power consumption.",
                    "Enable Autostart for AceCam and allow background activity.",
                    "Lock AceCam in the Recent Apps switcher to prevent aggressive cleanup."
                )
            )

            combined.contains("huawei") || combined.contains("honor") -> OemGuide(
                family = OemFamily.HUAWEI_HONOR,
                title = "Background Stability (Huawei / Honor)",
                steps = listOf(
                    "Open Settings → Battery → App launch → disable Manage automatically for AceCam.",
                    "Manually enable Auto-launch and Run in background.",
                    "Lock AceCam in Recent Apps to prevent background termination."
                )
            )

            else -> OemGuide(
                family = OemFamily.GENERIC,
                title = "Background Stability",
                steps = listOf(
                    "Set Battery usage to Unrestricted so Android Doze does not pause screen-off capture.",
                    "Keep notifications enabled so Android maintains the active camera foreground service."
                )
            )
        }
    }

    fun localized(guide: OemGuide, isArabic: Boolean): OemGuide {
        if (!isArabic) return guide
        return when (guide.family) {
            OemFamily.ONEPLUS_OPPO_REALME -> OemGuide(
                family = guide.family,
                title = "ثبات التسجيل (OnePlus / OPPO / Realme)",
                steps = listOf(
                    "افتح إعدادات التطبيق ← استخدام البطارية ← السماح بالنشاط في الخلفية.",
                    "يمكنك قفل AceCam في التطبيقات المفتوحة لزيادة الثبات على ColorOS / OxygenOS.",
                    "أوقف فتح القفل بالوجه إذا كنت تسجّل بالكاميرا الأمامية أثناء فتح الشاشة."
                )
            )

            OemFamily.XIAOMI -> OemGuide(
                family = guide.family,
                title = "ثبات التسجيل (Xiaomi / Redmi / POCO)",
                steps = listOf(
                    "افتح إعدادات التطبيق ← موفّر البطارية ← بلا قيود.",
                    "فعّل التشغيل التلقائي في الخلفية (Autostart) من أذونات التطبيق.",
                    "قُم بقفل AceCam في التطبيقات المفتوحة لضمان استمرار التسجيل على HyperOS / MIUI."
                )
            )

            OemFamily.SAMSUNG -> OemGuide(
                family = guide.family,
                title = "ثبات التسجيل (Samsung One UI)",
                steps = listOf(
                    "افتح إعدادات التطبيق ← البطارية ← غير مقيّد.",
                    "أضف AceCam إلى الإعدادات ← البطارية ← التطبيقات التي لا تدخل وضع السكون أبداً."
                )
            )

            OemFamily.VIVO -> OemGuide(
                family = guide.family,
                title = "ثبات التسجيل (Vivo / iQOO)",
                steps = listOf(
                    "افتح إعدادات التطبيق ← البطارية ← فعّل استهلاك الطاقة العالي في الخلفية.",
                    "فعّل التشغيل التلقائي والسماح بالنشاط في الخلفية."
                )
            )

            OemFamily.HUAWEI_HONOR -> OemGuide(
                family = guide.family,
                title = "ثبات التسجيل (Huawei / Honor)",
                steps = listOf(
                    "افتح الإعدادات ← البطارية ← تشغيل التطبيقات ← أوقف الإدارة التلقائية لـ AceCam.",
                    "فعّل التشغيل التلقائي والتشغيل في الخلفية يدوياً."
                )
            )

            OemFamily.GENERIC -> OemGuide(
                family = guide.family,
                title = "ثبات التسجيل في الخلفية",
                steps = listOf(
                    "اجعل استخدام البطارية (غير مقيّد) حتى لا يوقف النظام التسجيل والشاشة مغلقة.",
                    "تأكد من السماح بالنشاط في الخلفية من إعدادات التطبيق."
                )
            )
        }
    }
}
