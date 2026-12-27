package com.acecam.app.ui

import android.Manifest
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.acecam.app.service.RecordingService
import com.acecam.app.sos.SosLocationProvider
import com.acecam.app.sos.SosSmsSender
import com.acecam.app.storage.PrivateStorageManager
import com.acecam.app.widget.AceCamSosWidgetProvider
import com.acecam.app.widget.AceCamWidgetProvider

data class SystemStatusState(
    val freeBytes: Long = 0L,
    val isBatteryUnrestricted: Boolean = false,
    val hasPinnedWidget: Boolean = false,
    val hasSosPinnedWidget: Boolean = false,
    val canPinWidget: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasSmsPermission: Boolean = false,
    val isDualSimWithoutDefaultSmsSim: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val isLocationServiceEnabled: Boolean = false,
    val isNotificationVisible: Boolean = true,
    val hasOverlayPermission: Boolean = false
)

/**
 * Queries Android system state, runtime permissions, widgets, and notification channel visibility
 * for [AceCamViewModel], keeping platform checks decoupled and unit-testable.
 */
class SystemStatusChecker(
    private val context: Context,
    private val storage: PrivateStorageManager,
    private val locationProvider: SosLocationProvider
) {

    fun readStatus(): SystemStatusState = SystemStatusState(
        freeBytes = storage.availableBytes(),
        isBatteryUnrestricted = checkBatteryUnrestricted(),
        hasPinnedWidget = checkHasPinnedWidget(AceCamWidgetProvider::class.java),
        hasSosPinnedWidget = checkHasPinnedWidget(AceCamSosWidgetProvider::class.java),
        canPinWidget = checkCanPinWidget(),
        hasCameraPermission = checkPermission(Manifest.permission.CAMERA),
        hasAudioPermission = checkPermission(Manifest.permission.RECORD_AUDIO),
        hasNotificationPermission = checkNotificationPermission(),
        hasSmsPermission = SosSmsSender.hasSmsPermission(context),
        isDualSimWithoutDefaultSmsSim = SosSmsSender.isDualSimWithoutDefaultSmsSim(context),
        hasLocationPermission = locationProvider.hasLocationPermission(),
        isLocationServiceEnabled = locationProvider.isLocationEnabled(),
        isNotificationVisible = checkNotificationVisible(),
        hasOverlayPermission = checkOverlayPermission()
    )

    private fun checkBatteryUnrestricted(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    private fun checkHasPinnedWidget(providerClass: Class<out AppWidgetProvider>): Boolean {
        return runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, providerClass)
            manager.getAppWidgetIds(component).isNotEmpty()
        }.getOrDefault(false)
    }

    private fun checkCanPinWidget(): Boolean {
        return runCatching {
            AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
        }.getOrDefault(false)
    }

    private fun checkPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkNotificationPermission(): Boolean {
        if (!requiresRuntimeNotificationPermission(Build.VERSION.SDK_INT)) {
            return true
        }
        return checkPermission(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun checkOverlayPermission(): Boolean {
        return runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
    }

    private fun checkNotificationVisible(): Boolean {
        return runCatching {
            val appEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = nm.getNotificationChannel(RecordingService.CHANNEL_ID)
            isNotificationChannelVisible(
                areNotificationsEnabled = appEnabled,
                channelImportance = channel?.importance
            )
        }.getOrDefault(true)
    }

    companion object {
        internal const val API_TIRAMISU = 33
        internal const val IMPORTANCE_NONE = 0

        internal fun requiresRuntimeNotificationPermission(sdkInt: Int): Boolean {
            return sdkInt >= API_TIRAMISU
        }

        internal fun isNotificationChannelVisible(
            areNotificationsEnabled: Boolean,
            channelImportance: Int?
        ): Boolean {
            if (!areNotificationsEnabled) return false
            return channelImportance == null || channelImportance != IMPORTANCE_NONE
        }
    }
}
