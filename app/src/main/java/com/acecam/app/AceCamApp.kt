package com.acecam.app

import android.app.Application
import com.acecam.app.battery.BatteryAlertMonitor
import com.acecam.app.data.SettingsRepository
import com.acecam.app.service.PowerButtonTriggerMode
import com.acecam.app.service.PowerButtonTriggerService
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.sos.SosDispatchService
import com.acecam.app.sos.SosStateHolder
import com.acecam.app.sos.SosTapGuard
import com.acecam.app.storage.GalleryExporter
import com.acecam.app.storage.PrivateStorageManager
import com.acecam.app.util.runCatchingCancellable
import com.acecam.app.widget.AceCamSosWidgetProvider
import com.acecam.app.widget.AceCamTileService
import com.acecam.app.widget.AceCamWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AceCamApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var storageManager: PrivateStorageManager
        private set
    lateinit var galleryExporter: GalleryExporter
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        storageManager = PrivateStorageManager(this)
        galleryExporter = GalleryExporter(this)
        RecordingService.ensureNotificationChannel(this)
        SosDispatchService.ensureNotificationChannel(this)
        BatteryAlertMonitor.ensureNotificationChannel(this)
        PowerButtonTriggerService.ensureNotificationChannel(this)
        // One-time mirror sync for users upgrading from v1.5.0 before opening Settings UI
        appScope.launch {
            runCatchingCancellable {
                val cfg = settingsRepository.sosConfigFlow.first()
                settingsRepository.syncSosChannelsMirror(
                    autoSmsEnabled = cfg.autoSmsEnabled,
                    whatsAppEnabled = cfg.whatsAppEnabled
                )
            }
        }
        val powerTriggerMode = settingsRepository.getPowerButtonTriggerModeSync()
        if (powerTriggerMode != PowerButtonTriggerMode.OFF && !PowerButtonTriggerService.isServiceAlive) {
            runCatching { PowerButtonTriggerService.start(this) }
        }
        if (settingsRepository.isBatteryAlertEnabledSync()) {
            BatteryAlertMonitor.startMonitoring(this)
            appScope.launch {
                runCatchingCancellable { BatteryAlertMonitor.checkAndAlert(this@AceCamApp) }
            }
        } else {
            BatteryAlertMonitor.stopMonitoring(this)
        }

        // Self-heal widgets & QS tile whenever process starts fresh (e.g. after ColorOS SIGKILL)
        if (!RecordingService.isServiceAlive) {
            RecordingStateHolder.resetIdle()
            AceCamWidgetProvider.updateAllWidgets(this)
            AceCamTileService.requestTileSync(this)
        }
        if (!SosDispatchService.isServiceAlive) {
            SosTapGuard.clearArmedTaps(this)
            SosStateHolder.resetIdle()
            AceCamSosWidgetProvider.updateAllWidgets(this)
        }
    }

    companion object {
        fun settingsRepository(context: android.content.Context): SettingsRepository {
            return (context.applicationContext as? AceCamApp)?.settingsRepository
                ?: SettingsRepository(context.applicationContext)
        }

        fun storageManager(context: android.content.Context): PrivateStorageManager {
            return (context.applicationContext as? AceCamApp)?.storageManager
                ?: PrivateStorageManager(context.applicationContext)
        }
    }
}
