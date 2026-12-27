package com.acecam.app

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acecam.app.service.RecordingService
import com.acecam.app.storage.RecordingItem
import com.acecam.app.ui.AceCamRoot
import com.acecam.app.ui.AceCamViewModel
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.i18n.stringsFor
import com.acecam.app.ui.theme.AceCamTheme
import com.acecam.app.ui.theme.AceColors
import com.acecam.app.widget.AceCamSosWidgetProvider
import com.acecam.app.widget.AceCamWidgetProvider

class MainActivity : ComponentActivity() {

    private val viewModel: AceCamViewModel by viewModels()
    private val openSosSettingsTrigger = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_OPEN_SOS_SETTINGS) {
            openSosSettingsTrigger.value += 1
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AceColors.Background.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(AceColors.Background.toArgb())
        )

        setContent {
            val language by viewModel.language.collectAsStateWithLifecycle()
            val strings = remember(language) { stringsFor(language) }
            val layoutDirection = if (language == AppLanguage.ARABIC) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(
                LocalAceStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                AceCamTheme {
                    AceCamRoot(
                        viewModel = viewModel,
                        openSosSettingsSignal = openSosSettingsTrigger.value,
                        onRequestBatteryUnrestricted = ::requestBatteryUnrestricted,
                        onOpenAppSettings = ::openAppInfoSettings,
                        onOpenLocationSettings = ::openLocationSourceSettings,
                        onOpenSimSettings = ::openSimSettings,
                        onOpenNotificationSettings = ::openNotificationChannelSettings,
                        onOpenOverlaySettings = ::openOverlayPermissionSettings,
                        onShareItem = ::shareRecording,
                        onOpenExternalVideo = ::openRecordingExternally,
                        onOpenExternalUrl = ::openExternalUrl,
                        onPinWidget = { requestPinWidget(AceCamWidgetProvider::class.java) },
                        onPinSosWidget = { requestPinWidget(AceCamSosWidgetProvider::class.java) },
                        onUpdateRecentsVisibility = ::setExcludeFromRecentsSafely
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_SOS_SETTINGS) {
            openSosSettingsTrigger.value += 1
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemStatus()
        viewModel.syncBatteryAlertOnResume()
    }

    private fun currentStrings() = stringsFor(viewModel.language.value)

    private fun setExcludeFromRecentsSafely(exclude: Boolean) {
        runCatching {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.appTasks.firstOrNull()?.setExcludeFromRecents(exclude)
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryUnrestricted() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = "package:$packageName".toUri()
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            openAppInfoSettings()
        }
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            data = "package:$packageName".toUri()
        }
        val opened = runCatching { startActivity(intent); true }.getOrDefault(false)
        if (!opened) {
            val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            if (!runCatching { startActivity(fallback); true }.getOrDefault(false)) {
                openAppInfoSettings()
            }
        }
    }

    private fun openAppInfoSettings() {
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:$packageName".toUri()
        }
        try {
            startActivity(appDetails)
        } catch (_: Exception) {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    private fun openLocationSourceSettings() {
        try {
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        } catch (_: Exception) {
            openAppInfoSettings()
        }
    }

    private fun openSimSettings() {
        val candidates = listOf(
            Intent("android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS"),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            if (runCatching { startActivity(intent); true }.getOrDefault(false)) {
                return
            }
        }
    }

    private fun openNotificationChannelSettings() {
        RecordingService.ensureNotificationChannel(this)
        val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, RecordingService.CHANNEL_ID)
        }
        val openedChannel = runCatching { startActivity(channelIntent); true }.getOrDefault(false)
        if (!openedChannel) {
            val appNotifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            val openedAppNotif = runCatching { startActivity(appNotifIntent); true }.getOrDefault(false)
            if (!openedAppNotif) {
                openAppInfoSettings()
            }
        }
    }

    private fun shareRecording(item: RecordingItem) {
        val s = currentStrings()
        runCatching {
            val uri = FileProvider.getUriForFile(
                this,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                item.file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, s.shareChooserTitle))
        }.onFailure {
            viewModel.postNotice(s.noticeNoShareApp)
        }
    }

    private fun openRecordingExternally(item: RecordingItem) {
        val s = currentStrings()
        runCatching {
            val uri = FileProvider.getUriForFile(
                this,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                item.file
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(viewIntent, s.openVideoChooserTitle))
        }.onFailure {
            viewModel.postNotice(s.noticeNoExternalPlayer)
        }
    }

    private fun openExternalUrl(url: String) {
        val s = currentStrings()
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        }.onFailure {
            viewModel.postNotice(s.noticeNoBrowser)
        }
    }

    private fun requestPinWidget(providerClass: Class<out AppWidgetProvider>) {
        val s = currentStrings()
        val pinned = runCatching {
            val manager = AppWidgetManager.getInstance(this)
            if (!manager.isRequestPinAppWidgetSupported) {
                false
            } else {
                val provider = ComponentName(this, providerClass)
                manager.requestPinAppWidget(provider, null, null)
            }
        }.getOrDefault(false)

        if (!pinned) {
            viewModel.postNotice(s.noticeWidgetManualHint)
        }
    }

    companion object {
        const val ACTION_OPEN_SOS_SETTINGS = "com.acecam.app.action.OPEN_SOS_SETTINGS"
    }
}
