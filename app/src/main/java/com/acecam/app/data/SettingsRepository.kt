package com.acecam.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.acecam.app.camera.AutoSplitInterval
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.CameraLens
import com.acecam.app.camera.RecordingConfig
import com.acecam.app.camera.VideoCodec
import com.acecam.app.camera.VideoFps
import com.acecam.app.camera.VideoResolution
import com.acecam.app.sos.SosConfig
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.service.PowerButtonTriggerMode
import com.acecam.app.sos.WhatsAppVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "acecam_settings")

class SettingsRepository(private val context: Context) {

    // Fast synchronous mirror solely for RecordingService & SOS widget synchronous checks
    private val syncPrefs = context.getSharedPreferences("acecam_sync_flags", Context.MODE_PRIVATE)

    val configFlow: Flow<RecordingConfig> = context.dataStore.data.map { prefs ->
        RecordingConfig(
            lens = prefs[KEY_LENS]?.let { runCatching { CameraLens.valueOf(it) }.getOrNull() }
                ?: CameraLens.BACK,
            resolution = prefs[KEY_RESOLUTION]?.let { runCatching { VideoResolution.valueOf(it) }.getOrNull() }
                ?: VideoResolution.HD_720P,
            fps = prefs[KEY_FPS]?.let { runCatching { VideoFps.valueOf(it) }.getOrNull() }
                ?: VideoFps.FPS_30,
            codec = prefs[KEY_CODEC]?.let { runCatching { VideoCodec.valueOf(it) }.getOrNull() }
                ?: VideoCodec.H264,
            bitrateTier = prefs[KEY_BITRATE_TIER]?.let { runCatching { BitrateTier.valueOf(it) }.getOrNull() }
                ?: BitrateTier.BALANCED,
            recordAudio = prefs[KEY_RECORD_AUDIO] ?: true,
            torchEnabled = prefs[KEY_TORCH_ENABLED] ?: false,
            autoSplit = prefs[KEY_AUTO_SPLIT]?.let { runCatching { AutoSplitInterval.valueOf(it) }.getOrNull() }
                ?: AutoSplitInterval.MIN_15
        )
    }

    val sosConfigFlow: Flow<SosConfig> = context.dataStore.data.map { prefs ->
        SosConfig(
            emergencyPhone = prefs[KEY_SOS_PHONE] ?: "",
            secondaryEmergencyPhone = prefs[KEY_SOS_SECONDARY_PHONE] ?: "",
            sosMessage = prefs[KEY_SOS_MESSAGE] ?: "",
            whatsAppEnabled = prefs[KEY_SOS_WA_ENABLED] ?: false,
            whatsAppVariant = prefs[KEY_SOS_WA_VARIANT]?.let {
                runCatching { WhatsAppVariant.valueOf(it) }.getOrNull()
            } ?: WhatsAppVariant.STANDARD,
            autoSmsEnabled = prefs[KEY_SOS_AUTO_SMS] ?: true,
            smsIncludeMapLink = prefs[KEY_SOS_SMS_MAP_LINK] ?: false,
            includeGps = prefs[KEY_SOS_INCLUDE_GPS] ?: true,
            autoRecordOnSos = prefs[KEY_SOS_AUTO_RECORD] ?: true,
            countdownEnabled = prefs[KEY_SOS_COUNTDOWN] ?: true,
            countdownSeconds = prefs[KEY_SOS_COUNTDOWN_SEC] ?: 5,
            sosLiveDuration = prefs[KEY_SOS_LIVE_DURATION]?.let {
                runCatching { SosLiveDuration.valueOf(it) }.getOrNull()
            } ?: SosLiveDuration.MIN_15,
            batteryAlertEnabled = prefs[KEY_BATTERY_ALERT_ENABLED] ?: true,
            batteryAlertThresholdPercent = prefs[KEY_BATTERY_ALERT_THRESHOLD] ?: 15,
            batteryAlertSendSms = prefs[KEY_BATTERY_ALERT_SMS] ?: true
        )
    }

    val exportedFileNamesFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[KEY_EXPORTED_FILES] ?: emptySet()
    }

    val initialPermissionsPromptedFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_INITIAL_PERMS_PROMPTED] ?: false
    }

    val widgetHintDismissedFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_WIDGET_HINT_DISMISSED] ?: false
    }

    val onboardingCompletedFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_COMPLETED] ?: false
    }

    val appLanguageCodeFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[KEY_APP_LANGUAGE]
    }

    val powerButtonTriggerModeFlow: Flow<PowerButtonTriggerMode> = context.dataStore.data.map { prefs ->
        prefs[KEY_POWER_BUTTON_TRIGGER_MODE]?.let {
            runCatching { PowerButtonTriggerMode.valueOf(it) }.getOrNull()
        } ?: PowerButtonTriggerMode.OFF
    }

    val updateReminderStateFlow: Flow<UpdateReminderState> = context.dataStore.data.map { prefs ->
        UpdateReminderState(
            lastCheckedAtMs = prefs[KEY_UPDATE_LAST_CHECKED_MS] ?: 0L,
            lastSeenVersionCode = prefs[KEY_UPDATE_LAST_VERSION_CODE] ?: 0
        )
    }

    fun isAudioEnabledSync(): Boolean = syncPrefs.getBoolean("record_audio", true)

    fun getEmergencyPhoneSync(): String = syncPrefs.getString("sos_phone", "") ?: ""

    fun getSecondaryEmergencyPhoneSync(): String = syncPrefs.getString("sos_secondary_phone", "") ?: ""

    fun hasAnyEmergencyPhoneSync(): Boolean =
        com.acecam.app.sos.SosPhoneFormatter.resolveDistinctPhones(
            getEmergencyPhoneSync(),
            getSecondaryEmergencyPhoneSync()
        ).isNotEmpty()

    fun isSosCountdownEnabledSync(): Boolean = syncPrefs.getBoolean("sos_countdown", true)

    fun isAutoRecordOnSosEnabledSync(): Boolean = syncPrefs.getBoolean("sos_auto_record", true)

    fun isWhatsAppEnabledSync(): Boolean = syncPrefs.getBoolean("sos_wa_enabled", false)

    fun isAutoSmsEnabledSync(): Boolean = syncPrefs.getBoolean("sos_auto_sms", true)

    fun hasAnySosChannelEnabledSync(): Boolean = isAutoSmsEnabledSync() || isWhatsAppEnabledSync()

    fun syncSosChannelsMirror(autoSmsEnabled: Boolean, whatsAppEnabled: Boolean) {
        syncPrefs.edit()
            .putBoolean("sos_auto_sms", autoSmsEnabled)
            .putBoolean("sos_wa_enabled", whatsAppEnabled)
            .apply()
    }

    fun isBatteryAlertEnabledSync(): Boolean = syncPrefs.getBoolean("battery_alert_enabled", true)

    fun getBatteryAlertThresholdSync(): Int =
        syncPrefs.getInt("battery_alert_threshold", 15).coerceIn(5, 50)

    fun syncBatteryAlertMirror(enabled: Boolean, thresholdPercent: Int) {
        syncPrefs.edit()
            .putBoolean("battery_alert_enabled", enabled)
            .putInt("battery_alert_threshold", thresholdPercent.coerceIn(5, 50))
            .apply()
    }

    fun getAppLanguageCodeSync(): String? = syncPrefs.getString("app_language", null)

    fun getPowerButtonTriggerModeSync(): PowerButtonTriggerMode =
        syncPrefs.getString("power_button_trigger_mode", null)?.let {
            runCatching { PowerButtonTriggerMode.valueOf(it) }.getOrNull()
        } ?: PowerButtonTriggerMode.OFF

    fun resolveAppLanguageSync(): com.acecam.app.ui.i18n.AppLanguage =
        com.acecam.app.ui.i18n.AppLanguage.fromCode(getAppLanguageCodeSync())
            ?: com.acecam.app.ui.i18n.AppLanguage.defaultForLocale()

    fun isArabicSync(): Boolean =
        resolveAppLanguageSync() == com.acecam.app.ui.i18n.AppLanguage.ARABIC

    suspend fun setLens(lens: CameraLens) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LENS] = lens.name
            if (lens == CameraLens.FRONT) {
                prefs[KEY_TORCH_ENABLED] = false
            }
        }
    }

    suspend fun setResolution(resolution: VideoResolution) {
        context.dataStore.edit { it[KEY_RESOLUTION] = resolution.name }
    }

    suspend fun setFps(fps: VideoFps) {
        context.dataStore.edit { it[KEY_FPS] = fps.name }
    }

    suspend fun setCodec(codec: VideoCodec) {
        context.dataStore.edit { it[KEY_CODEC] = codec.name }
    }

    suspend fun setBitrateTier(tier: BitrateTier) {
        context.dataStore.edit { it[KEY_BITRATE_TIER] = tier.name }
    }

    suspend fun setRecordAudio(enabled: Boolean) {
        syncPrefs.edit().putBoolean("record_audio", enabled).apply()
        context.dataStore.edit { it[KEY_RECORD_AUDIO] = enabled }
    }

    suspend fun setTorchEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_TORCH_ENABLED] = enabled }
    }

    suspend fun setAutoSplit(interval: AutoSplitInterval) {
        context.dataStore.edit { it[KEY_AUTO_SPLIT] = interval.name }
    }

    suspend fun setEmergencyPhone(phone: String) {
        syncPrefs.edit().putString("sos_phone", phone).apply()
        context.dataStore.edit { it[KEY_SOS_PHONE] = phone }
    }

    suspend fun setSecondaryEmergencyPhone(phone: String) {
        syncPrefs.edit().putString("sos_secondary_phone", phone).apply()
        context.dataStore.edit { it[KEY_SOS_SECONDARY_PHONE] = phone }
    }

    suspend fun setSosMessage(message: String) {
        context.dataStore.edit { it[KEY_SOS_MESSAGE] = message }
    }

    suspend fun setWhatsAppEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("sos_wa_enabled", enabled).apply()
        context.dataStore.edit { it[KEY_SOS_WA_ENABLED] = enabled }
    }

    suspend fun setWhatsAppVariant(variant: WhatsAppVariant) {
        context.dataStore.edit { it[KEY_SOS_WA_VARIANT] = variant.name }
    }

    suspend fun setAutoSmsEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("sos_auto_sms", enabled).apply()
        context.dataStore.edit { it[KEY_SOS_AUTO_SMS] = enabled }
    }

    suspend fun setSmsIncludeMapLink(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SOS_SMS_MAP_LINK] = enabled }
    }

    suspend fun setIncludeGps(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SOS_INCLUDE_GPS] = enabled }
    }

    suspend fun setAutoRecordOnSos(enabled: Boolean) {
        syncPrefs.edit().putBoolean("sos_auto_record", enabled).apply()
        context.dataStore.edit { it[KEY_SOS_AUTO_RECORD] = enabled }
    }

    suspend fun setSosCountdownEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("sos_countdown", enabled).apply()
        context.dataStore.edit { it[KEY_SOS_COUNTDOWN] = enabled }
    }

    suspend fun setSosLiveDuration(duration: SosLiveDuration) {
        context.dataStore.edit { it[KEY_SOS_LIVE_DURATION] = duration.name }
    }

    suspend fun setBatteryAlertEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("battery_alert_enabled", enabled).apply()
        context.dataStore.edit { it[KEY_BATTERY_ALERT_ENABLED] = enabled }
    }

    suspend fun setBatteryAlertThreshold(percent: Int) {
        val clamped = percent.coerceIn(5, 50)
        syncPrefs.edit().putInt("battery_alert_threshold", clamped).apply()
        context.dataStore.edit { it[KEY_BATTERY_ALERT_THRESHOLD] = clamped }
    }

    suspend fun setBatteryAlertSendSms(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BATTERY_ALERT_SMS] = enabled }
    }

    suspend fun markExportedToGallery(fileName: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_EXPORTED_FILES] ?: emptySet()
            prefs[KEY_EXPORTED_FILES] = current + fileName
        }
    }

    suspend fun removeExportedRecord(fileName: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_EXPORTED_FILES] ?: emptySet()
            prefs[KEY_EXPORTED_FILES] = current - fileName
        }
    }

    suspend fun markInitialPermissionsPrompted() {
        context.dataStore.edit { it[KEY_INITIAL_PERMS_PROMPTED] = true }
    }

    suspend fun dismissWidgetHint() {
        context.dataStore.edit { it[KEY_WIDGET_HINT_DISMISSED] = true }
    }

    suspend fun markOnboardingCompleted() {
        context.dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = true }
    }

    suspend fun setAppLanguageCode(code: String) {
        syncPrefs.edit().putString("app_language", code).apply()
        context.dataStore.edit { it[KEY_APP_LANGUAGE] = code }
    }

    suspend fun setPowerButtonTriggerMode(mode: PowerButtonTriggerMode) {
        syncPrefs.edit().putString("power_button_trigger_mode", mode.name).apply()
        context.dataStore.edit { it[KEY_POWER_BUTTON_TRIGGER_MODE] = mode.name }
    }

    suspend fun syncUpdateBaselineIfNeeded(currentVersionCode: Int, nowMs: Long) {
        context.dataStore.edit { prefs ->
            val currentState = UpdateReminderState(
                lastCheckedAtMs = prefs[KEY_UPDATE_LAST_CHECKED_MS] ?: 0L,
                lastSeenVersionCode = prefs[KEY_UPDATE_LAST_VERSION_CODE] ?: 0
            )
            if (UpdateReminderPolicy.shouldResetBaseline(currentState, currentVersionCode)) {
                prefs[KEY_UPDATE_LAST_CHECKED_MS] = nowMs
                prefs[KEY_UPDATE_LAST_VERSION_CODE] = currentVersionCode
            }
        }
    }

    suspend fun markUpdateChecked(currentVersionCode: Int, nowMs: Long) {
        context.dataStore.edit { prefs ->
            prefs[KEY_UPDATE_LAST_CHECKED_MS] = nowMs
            prefs[KEY_UPDATE_LAST_VERSION_CODE] = currentVersionCode
        }
    }

    companion object {
        private val KEY_LENS = stringPreferencesKey("lens")
        private val KEY_RESOLUTION = stringPreferencesKey("resolution")
        private val KEY_FPS = stringPreferencesKey("fps")
        private val KEY_CODEC = stringPreferencesKey("codec")
        private val KEY_BITRATE_TIER = stringPreferencesKey("bitrate_tier")
        private val KEY_RECORD_AUDIO = booleanPreferencesKey("record_audio")
        private val KEY_TORCH_ENABLED = booleanPreferencesKey("torch_enabled")
        private val KEY_AUTO_SPLIT = stringPreferencesKey("auto_split")
        private val KEY_EXPORTED_FILES = stringSetPreferencesKey("exported_files")
        private val KEY_INITIAL_PERMS_PROMPTED = booleanPreferencesKey("initial_perms_prompted")
        private val KEY_WIDGET_HINT_DISMISSED = booleanPreferencesKey("widget_hint_dismissed")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_UPDATE_LAST_CHECKED_MS = longPreferencesKey("update_last_checked_ms")
        private val KEY_UPDATE_LAST_VERSION_CODE = intPreferencesKey("update_last_version_code")

        private val KEY_SOS_PHONE = stringPreferencesKey("sos_phone")
        private val KEY_SOS_SECONDARY_PHONE = stringPreferencesKey("sos_secondary_phone")
        private val KEY_SOS_MESSAGE = stringPreferencesKey("sos_message")
        private val KEY_SOS_WA_ENABLED = booleanPreferencesKey("sos_wa_enabled")
        private val KEY_SOS_WA_VARIANT = stringPreferencesKey("sos_wa_variant")
        private val KEY_SOS_AUTO_SMS = booleanPreferencesKey("sos_auto_sms")
        private val KEY_SOS_SMS_MAP_LINK = booleanPreferencesKey("sos_sms_map_link")
        private val KEY_SOS_INCLUDE_GPS = booleanPreferencesKey("sos_include_gps")
        private val KEY_SOS_AUTO_RECORD = booleanPreferencesKey("sos_auto_record")
        private val KEY_SOS_COUNTDOWN = booleanPreferencesKey("sos_countdown")
        private val KEY_SOS_COUNTDOWN_SEC = intPreferencesKey("sos_countdown_sec")
        private val KEY_SOS_LIVE_DURATION = stringPreferencesKey("sos_live_duration")
        private val KEY_BATTERY_ALERT_ENABLED = booleanPreferencesKey("battery_alert_enabled")
        private val KEY_BATTERY_ALERT_THRESHOLD = intPreferencesKey("battery_alert_threshold")
        private val KEY_BATTERY_ALERT_SMS = booleanPreferencesKey("battery_alert_sms")
        private val KEY_POWER_BUTTON_TRIGGER_MODE = stringPreferencesKey("power_button_trigger_mode")
    }
}
