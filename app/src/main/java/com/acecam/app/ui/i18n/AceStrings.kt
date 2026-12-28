package com.acecam.app.ui.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.acecam.app.camera.AutoSplitInterval
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.CameraLens
import java.util.Locale

enum class AppLanguage(val code: String, val nativeLabel: String) {
    ENGLISH("en", "English"),
    ARABIC("ar", "العربية");

    companion object {
        fun fromCode(code: String?): AppLanguage? =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) }

        fun defaultForLocale(locale: Locale = Locale.getDefault()): AppLanguage =
            if (locale.language.equals("ar", ignoreCase = true)) ARABIC else ENGLISH
    }
}

@Immutable
interface AceStrings {
    // Tabs
    val tabRecord: String
    val tabLibrary: String
    val tabSettings: String

    // Record screen
    val statusIdle: String
    val statusStarting: String
    val statusRec: String
    val statusRecPartPrefix: String
    val hintStartingCamera: String
    val hintSafeToLock: String
    val hintHeadless: String
    val freeSuffix: String
    val widgetBannerText: String
    val widgetBannerAdd: String
    val widgetBannerDismissDesc: String
    val backCamera: String
    val frontCamera: String
    val audioOn: String
    val muted: String
    val flashOn: String
    val flashOff: String
    val noFlash: String

    // Library screen
    val recordingsTitle: String
    val privateVaultSubtitle: String
    val clipsCountLabel: (Int, String) -> String
    val refreshDesc: String
    val noRecordingsTitle: String
    val noRecordingsSubtitle: String
    val lensBackTag: String
    val lensFrontTag: String
    val inGalleryBadge: String
    val saveToGalleryDesc: String
    val shareDesc: String
    val deleteDesc: String
    val playDesc: String
    val deleteDialogTitle: String
    val deleteDialogBody: (String) -> String
    val deleteConfirm: String
    val cancel: String

    // Player screen
    val backDesc: String
    val openExternalDesc: String
    val playbackErrorTitle: String
    val playbackErrorFallback: String
    val openInExternalPlayer: String

    // Settings screen
    val settingsTitle: String
    val languageSectionTitle: String
    val languageLabel: String
    val languageSubtitle: String
    val videoQualitySectionTitle: String
    val frameRateLabel: String
    val fps60Unavailable: String
    val codecLabel: String
    val hevcSavingsSubtitle: String
    val hevcUnavailableSubtitle: String
    val bitrateLabel: String
    val currentTargetLabel: (String) -> String
    val autoSplitSectionTitle: String
    val segmentDurationLabel: String
    val segmentDurationSubtitle: String
    val widgetSectionTitle: String
    val widgetQuickToggleLabel: String
    val widgetAdded: String
    val widgetNotAdded: String
    val widgetSectionSubtitle: String
    val widgetAddButton: String
    val widgetAddAnotherButton: String
    val notificationSectionTitle: String
    val notificationLabel: String
    val notificationVisible: String
    val notificationHidden: String
    val notificationSubtitle: String
    val notificationOpenSettings: String
    val batteryOptimizationLabel: String
    val batteryUnrestricted: String
    val batteryRestricted: String
    val allowUnrestrictedBattery: String
    val openAppSettings: String
    val recommendedSetupHeader: String
    val setupGuideTitle: String
    val setupGuideSubtitle: String
    val aboutTitle: String
    val aboutSubtitle: (String) -> String

    // About screen
    val aboutDesc: String
    val offlineBadge: String
    val aboutHighlightsHeader: String
    val aboutHighlightsBody: String
    val developerHeader: String
    val developerBio: String
    val githubProfileTitle: String
    val sourceCodeTitle: String
    val reportIssueTitle: String
    val reportIssueSubtitle: String
    val privacySectionHeader: String
    val privacySectionBody: String

    // Onboarding screen
    val onboardingTitle: String
    val onboardingPurpose: String
    val onboardingStepsHeader: String
    val onboardingStep1Title: String
    val onboardingStep1Desc: String
    val onboardingStep1Action: String
    val onboardingStep2Title: String
    val onboardingStep2Desc: String
    val onboardingStep2Action: String
    val onboardingStep3Title: String
    val onboardingStep3Desc: String
    val onboardingStep3Action: String
    val onboardingStep4Title: String
    val onboardingStep4Desc: String
    val onboardingStep4Action: String
    val onboardingStep5Title: String
    val onboardingStep5Desc: String
    val onboardingStep5Action: String
    val onboardingDoneBadge: String
    val onboardingOptionalBadge: String
    val onboardingRecentsNote: String
    val onboardingStartButton: String

    // Notices / Snackbars
    val noticeCameraPermRequired: String
    val noticeWidgetManualHint: String
    val noticeNoShareApp: String
    val noticeNoExternalPlayer: String
    val noticeNoBrowser: String
    val noticeSavedToGallery: String
    val noticeSavedFreshCopy: String
    val noticeExportFailed: (String) -> String
    val noticeRecordingDeleted: String
    val noticeDeleteFailed: String
    val shareChooserTitle: String
    val openVideoChooserTitle: String

    // Enum labels
    val bitrateBalanced: String
    val bitrateHigh: String
    val splitOff: String
    val splitMinutes: (Int) -> String

    // SOS & Emergency
    val sosCountdownTitle: String
    val sosCountdownSubtitle: String
    val sosCountdownCancel: String
    val sosCountdownSendNow: String
    val sosLiveBannerText: (Int) -> String
    val sosLiveStopButton: String
    val sosSectionTitle: String
    val sosPhoneLabel: String
    val sosPhonePlaceholder: String
    val sosPhoneInvalidHint: String
    val sosMessageLabel: String
    val sosMessagePlaceholder: String
    val sosWhatsAppLabel: String
    val sosAutoSmsLabel: String
    val sosAutoSmsSubtitle: String
    val sosSmsPermGranted: String
    val sosSmsPermNeeded: String
    val sosSmsAllowButton: String
    val sosSmsRestrictedHint: String
    val sosIncludeGpsLabel: String
    val sosIncludeGpsSubtitle: String
    val sosGpsPermNeeded: String
    val sosGpsAllowButton: String
    val sosGpsOffWarning: String
    val sosAutoRecordLabel: String
    val sosAutoRecordSubtitle: String
    val sosCountdownToggleLabel: String
    val sosCountdownToggleSubtitle: String
    val sosLiveLabel: String
    val sosLiveSubtitle: String
    val sosLiveOptionOff: String
    val sosLiveOption15: String
    val sosLiveOption30: String
    val sosLiveOption60: String
    val sosLiveOption480: String
    val sosWidgetLabel: String
    val sosWidgetSubtitle: String
    val sosWidgetAddButton: String
    val sosWidgetAddAnotherButton: String
    val sosTestSafeButton: String
    val noticeSosTestDone: String
    val noticeSosNeedPhone: String
    val sosCooldownWaitToast: (Long) -> String

    // Low-Battery Alert (Local phone vibration/notification + optional SMS)
    val batteryAlertSectionTitle: String
    val batteryAlertToggleLabel: String
    val batteryAlertToggleSubtitle: String
    val batteryAlertThresholdLabel: String
    val batteryAlertSmsLabel: String
    val batteryAlertSmsSubtitle: String
    val batteryAlertTestButton: String
    val noticeBatteryTestDone: String

    // Library Emergency WhatsApp send
    val sendSosWhatsAppDesc: String

    val toggleOn: String
    val toggleOff: String

    // v1.2.1 Categorized Settings Hub, Permissions Center & SOS Controls
    val sosDispatchingStatus: String
    val sosWhatsAppEnableLabel: String
    val sosWhatsAppEnableSubtitle: String
    val sosNoChannelWarning: String
    val sosPhoneEgyptHelper: String
    val sosPhoneZeroTwoWarning: String
    val sosPhoneReadyPreview: (String) -> String
    val sosSaveContactButton: String
    val noticeSosContactSaved: String
    val settingsHubRecordingTitle: String
    val settingsHubSosTitle: String
    val settingsHubSosNotSet: String
    val settingsHubSosReady: (String) -> String
    val settingsHubBatteryTitle: String
    val settingsHubBatterySummary: (Boolean, Int) -> String
    val settingsHubPermissionsTitle: String
    val settingsHubPermissionsSummary: (Int, Int) -> String
    val permCameraMicTitle: String
    val permCameraMicSubtitle: String
    val permNotificationsTitle: String
    val permNotificationsSubtitle: String
    val permSmsTitle: String
    val permSmsSubtitle: String
    val permGpsTitle: String
    val permGpsSubtitle: String
    val permOpenLocationToggle: String
    val permOpenRestrictedSettings: String
    val permEnableButton: String
    val permGrantedBadge: String
    val permMissingBadge: String
    val widgetsHubSectionTitle: String
    val playProtectNoteHeader: String
    val playProtectNoteBody: String

    // v1.2.3–v1.2.4 Mandatory Offline 30-Day Update Check, Country Picker & Verified SMS Diagnostics
    val updatePopupTitle: String
    val updatePopupBody: (String) -> String
    val updatePopupOpenButton: String
    val updatesSectionTitle: String
    val checkUpdatesButton: (String) -> String
    val checkUpdatesSubtitle: String
    val aboutCheckUpdatesTitle: String
    val aboutCheckUpdatesSubtitle: (String) -> String
    val sosCountryPickerTitle: String
    val sosCountrySearchPlaceholder: String
    val sosSmsMapLinkLabel: String
    val sosSmsMapLinkSubtitle: String
    val sosSmsModeTwoStep: String
    val sosSmsModeCoordsOnly: String
    val sosDualSimWarning: String
    val sosOpenSimSettingsButton: String
    val sosTestRealSmsButton: String
    val sosTestRealSmsSending: String
    val sosTestRealSmsSuccess: String
    val sosTestRealSmsTimedOut: String
    val sosTestRealSmsNoDefaultSim: String
    val sosTestRealSmsNoService: String
    val sosTestRealSmsFailed: (String) -> String
    val sosTestRealSmsNeedPerm: String

    // v1.2.5 2-Message Link-Free SMS, 70-Char Counter, Live Preview & Recipient Maps Guide
    val sosMessageCounterOk: (Int, Int) -> String
    val sosMessageCounterLimit: (Int, Int) -> String
    val sosPreviewHeader: String
    val sosPreviewSms1Label: String
    val sosPreviewSms2Label: String
    val sosPreviewSms3Label: String
    val sosMapsGuideTitle: String
    val sosMapsGuideStep1: String
    val sosMapsGuideStep2: String
    val sosMapsGuideStep3: String
    val sosMapsGuideTip: String

    // v1.2.9 Dual Emergency Contacts, Save Button State, SMS-First Priority & Progressive GPS
    val sosContactsCardTitle: String
    val sosSecondaryPhoneLabel: String
    val sosSecondaryPhoneSubtitle: String
    val sosSecondaryPhoneDuplicateHint: String
    val sosSavedContactButton: String
    val settingsHubSosReadyMultiple: (String, Int) -> String

    // v1.3.0–v1.4.0 Settings Hub, SOS Tabs & Developer Signature
    val languageAndUpdatesTitle: String
    val developerSignature: String
    val developerBadgeName: String
    val sosTabContacts: String
    val sosTabChannels: String
    val sosTabTest: String

    // v1.4.0 Power Button 4-Press Shortcut
    val settingsHubPowerTriggerTitle: String
    val powerTriggerBadgeOff: String
    val powerTriggerBadgeSos: String
    val powerTriggerBadgeRecord: String
    val powerTriggerSummaryOff: String
    val powerTriggerSummarySos: String
    val powerTriggerSummaryRecord: String
    val powerTriggerSectionTitle: String
    val powerTriggerModeLabel: String
    val powerTriggerModeSubtitle: String
    val powerTriggerOptionOff: String
    val powerTriggerOptionSos: String
    val powerTriggerOptionRecord: String
    val powerTriggerOverlayTitle: String
    val powerTriggerOverlayBody: String
    val powerTriggerOverlayButton: String
    val powerTriggerSosMissingTitle: String
    val powerTriggerSosMissingBody: String
    val powerTriggerOpenSosButton: String
    val powerTriggerSosAutoRecordTitle: String
    val powerTriggerSosAutoRecordBodyGranted: String
    val powerTriggerSosAutoRecordBodyNeedsOverlay: String
    val powerTriggerSosLiveOverlayTitle: String
    val powerTriggerSosLiveOverlayBody: String
    val powerTriggerNoteTitle: String
    val powerTriggerNoteBody: String

    fun lensButtonLabel(lens: CameraLens): String =
        if (lens == CameraLens.BACK) backCamera else frontCamera

    fun bitrateLabelFor(tier: BitrateTier): String =
        if (tier == BitrateTier.HIGH) bitrateHigh else bitrateBalanced

    fun autoSplitLabelFor(interval: AutoSplitInterval): String =
        if (interval == AutoSplitInterval.OFF) splitOff else splitMinutes(interval.minutes)
}

object EnglishStrings : AceStrings {
    override val tabRecord = "Record"
    override val tabLibrary = "Library"
    override val tabSettings = "Settings"

    override val statusIdle = "IDLE"
    override val statusStarting = "STARTING"
    override val statusRec = "REC"
    override val statusRecPartPrefix = "REC • P"
    override val hintStartingCamera = "Starting camera..."
    override val hintSafeToLock = "Safe to lock screen or switch apps"
    override val hintHeadless = "Headless background recording"
    override val freeSuffix = "free"
    override val widgetBannerText = "Add 1×1 Home Screen Widget"
    override val widgetBannerAdd = "Add"
    override val widgetBannerDismissDesc = "Dismiss widget suggestion"
    override val backCamera = "Back Camera"
    override val frontCamera = "Front Camera"
    override val audioOn = "Audio On"
    override val muted = "Muted"
    override val flashOn = "Flash On"
    override val flashOff = "Flash Off"
    override val noFlash = "No Flash"

    override val recordingsTitle = "Recordings"
    override val privateVaultSubtitle = "Private in-app vault"
    override val clipsCountLabel: (Int, String) -> String = { count, size -> "$count clips • $size" }
    override val refreshDesc = "Refresh"
    override val noRecordingsTitle = "No recordings yet"
    override val noRecordingsSubtitle = "Videos stay private here until you save them to Gallery."
    override val lensBackTag = "Back • "
    override val lensFrontTag = "Front • "
    override val inGalleryBadge = "In Gallery"
    override val saveToGalleryDesc = "Save to Gallery"
    override val shareDesc = "Share"
    override val deleteDesc = "Delete"
    override val playDesc = "Play"
    override val deleteDialogTitle = "Delete recording?"
    override val deleteDialogBody: (String) -> String = { name -> "Remove $name from AceCam? Any copy already saved to Gallery will remain." }
    override val deleteConfirm = "Delete"
    override val cancel = "Cancel"

    override val backDesc = "Back"
    override val openExternalDesc = "Open in external player"
    override val playbackErrorTitle = "Playback error"
    override val playbackErrorFallback = "Unable to play this video."
    override val openInExternalPlayer = "Open in External Player"

    override val settingsTitle = "Settings"
    override val languageSectionTitle = "Language"
    override val languageLabel = "App Language"
    override val languageSubtitle = "Switch instantly between English and Arabic"
    override val videoQualitySectionTitle = "Video Quality"
    override val frameRateLabel = "Frame Rate"
    override val fps60Unavailable = "60 fps unavailable for current camera/resolution"
    override val codecLabel = "Codec"
    override val hevcSavingsSubtitle = "H.265 saves ~30% space with same clarity"
    override val hevcUnavailableSubtitle = "H.265 hardware encoder unavailable on this device"
    override val bitrateLabel = "Bitrate"
    override val currentTargetLabel: (String) -> String = { mbps -> "Current target: $mbps Mbps" }
    override val autoSplitSectionTitle = "Auto-Split"
    override val segmentDurationLabel = "Segment Duration"
    override val segmentDurationSubtitle = "Splits long sessions so clips stay playable if interrupted."
    override val widgetSectionTitle = "Home Screen Widget"
    override val widgetQuickToggleLabel = "1×1 Quick Toggle"
    override val widgetAdded = "Added"
    override val widgetNotAdded = "Not added"
    override val widgetSectionSubtitle = "Start or stop recording directly from your home screen with a single tap."
    override val widgetAddButton = "Add 1×1 Widget to Home Screen"
    override val widgetAddAnotherButton = "Add Another 1×1 Widget"
    override val notificationSectionTitle = "Recording Notification"
    override val notificationLabel = "Status Bar Notice"
    override val notificationVisible = "Visible"
    override val notificationHidden = "Hidden"
    override val notificationSubtitle = "Hide or customize the recording notice in Android Settings."
    override val notificationOpenSettings = "Notification Settings"
    override val batteryOptimizationLabel = "Battery Optimization"
    override val batteryUnrestricted = "Unrestricted"
    override val batteryRestricted = "Restricted"
    override val allowUnrestrictedBattery = "Allow Unrestricted Battery"
    override val openAppSettings = "Open App Settings"
    override val recommendedSetupHeader = "Recommended one-time setup:"
    override val setupGuideTitle = "Quick Setup Guide"
    override val setupGuideSubtitle = "Permissions, widgets, battery & notice steps"
    override val aboutTitle = "About AceCam"
    override val aboutSubtitle: (String) -> String = { version -> "v$version • Developer, Privacy & Open Source" }

    override val aboutDesc = "Your calm, 100% offline personal safety companion — records video privately with your screen off, protects you with offline SOS & accurate GPS, and alerts you before your battery runs out. Zero ads, zero internet, and minimal battery impact."
    override val offlineBadge = "100% Offline  •  Zero Ads  •  Battery Friendly"
    override val aboutHighlightsHeader = "WHY ACECAM"
    override val aboutHighlightsBody = "• Screen-off video recording with no camera preview to save battery.\n" +
        "• Dedicated 1×1 Record widget + separate 1×1 SOS widget with 3-tap protection & optional cancel countdown.\n" +
        "• Carrier-safe 2-message link-free offline SMS (SMS #1 alert + SMS #2 GPS coordinates to paste in Google Maps) & optional WhatsApp with clickable Maps link — never sends video — plus optional local-only auto-recording.\n" +
        "• Low-Battery Alert: unmistakable 3-long-pulse phone vibration + notification (and optional last-location SMS) at 15%.\n" +
        "• Private in-app video vault until you choose to save to Gallery."
    override val developerHeader = "DEVELOPER"
    override val developerBio = "Independent developer focused on lightweight, reliable, and privacy-respecting Android tools with zero telemetry or cloud dependencies."
    override val githubProfileTitle = "GitHub Profile"
    override val sourceCodeTitle = "Source Code & Releases"
    override val reportIssueTitle = "Report an Issue"
    override val reportIssueSubtitle = "Open a bug report or feature request"
    override val privacySectionHeader = "PRIVACY & SECURITY"
    override val privacySectionBody = "AceCam is 100% offline — it has zero internet access, zero ads, and zero cloud tracking. Your videos stay private on your phone, and GPS only runs for a few seconds when you trigger an SOS alert.\n\n" +
        "License: MIT License (© 2026 Mohammed Youssuf)"

    override val onboardingTitle = "Welcome to AceCam"
    override val onboardingPurpose = "Built for your peace of mind and personal safety. Record video quietly with your screen off, send offline SOS alerts with your exact location, and get alerted before your battery dies — 100% offline, battery-friendly, and completely ad-free."
    override val onboardingStepsHeader = "QUICK SETUP (1 MINUTE)"
    override val onboardingStep1Title = "1. Allow Camera & Microphone"
    override val onboardingStep1Desc = "Needed so recording starts immediately when you tap the button or widget."
    override val onboardingStep1Action = "Allow"
    override val onboardingStep2Title = "2. Add the 1×1 Record Widget"
    override val onboardingStep2Desc = "One calm tap from your home screen starts or stops recording without opening the app."
    override val onboardingStep2Action = "Add Widget"
    override val onboardingStep3Title = "3. Allow Unrestricted Battery"
    override val onboardingStep3Desc = "Keeps screen-off recording running smoothly without being paused by your phone."
    override val onboardingStep3Action = "Allow"
    override val onboardingStep4Title = "4. Hide Notification (Optional)"
    override val onboardingStep4Desc = "Prefer a cleaner status bar? Turn off the recording notification in Android Settings."
    override val onboardingStep4Action = "Open"
    override val onboardingStep5Title = "5. Add SOS 1×1 Widget (Optional)"
    override val onboardingStep5Desc = "3 quick taps trigger offline SOS via SMS & WhatsApp with GPS — safe against accidental presses. Configure your emergency number in Settings."
    override val onboardingStep5Action = "Add SOS"
    override val onboardingDoneBadge = "Done"
    override val onboardingOptionalBadge = "Optional"
    override val onboardingRecentsNote = "Tip: AceCam automatically hides from Recent Apps while recording or during SOS, uses zero background battery when idle, and vibrates with a distinct pattern when your battery drops below 15%."
    override val onboardingStartButton = "Start Using AceCam"

    override val noticeCameraPermRequired = "Camera permission is required — enable it in App Settings."
    override val noticeWidgetManualHint = "Long-press your Home screen → Widgets → AceCam"
    override val noticeNoShareApp = "No app available to share this video."
    override val noticeNoExternalPlayer = "No external video player found."
    override val noticeNoBrowser = "No browser available to open link."
    override val noticeSavedToGallery = "Saved to Gallery (Movies/AceCam)"
    override val noticeSavedFreshCopy = "Saved a fresh copy to Gallery (Movies/AceCam)"
    override val noticeExportFailed: (String) -> String = { err -> "Export failed: $err" }
    override val noticeRecordingDeleted = "Recording deleted"
    override val noticeDeleteFailed = "Could not delete file"
    override val shareChooserTitle = "Share video"
    override val openVideoChooserTitle = "Open video with"

    override val bitrateBalanced = "Balanced"
    override val bitrateHigh = "High"
    override val splitOff = "Off"
    override val splitMinutes: (Int) -> String = { mins -> "$mins min" }

    override val sosCountdownTitle = "Sending SOS"
    override val sosCountdownSubtitle = "Tap Cancel if this was accidental. Locking the screen will continue sending."
    override val sosCountdownCancel = "Cancel SOS"
    override val sosCountdownSendNow = "Send Now"
    override val sosLiveBannerText: (Int) -> String = { count -> "SOS Live Active • $count GPS updates sent" }
    override val sosLiveStopButton = "Stop"
    override val sosSectionTitle = "Emergency & SOS (Offline)"
    override val sosPhoneLabel = "Primary Emergency Number"
    override val sosPhonePlaceholder = "+201012345678"
    override val sosPhoneInvalidHint = "Include country code (e.g. +20...) for SMS & WhatsApp"
    override val sosMessageLabel = "SOS Message"
    override val sosMessagePlaceholder = "Emergency! I need urgent help. Please contact me immediately."
    override val sosWhatsAppLabel = "WhatsApp App"
    override val sosAutoSmsLabel = "Automatic Background SMS (Primary)"
    override val sosAutoSmsSubtitle = "Sends silent offline SMS to saved contacts while recording continues."
    override val sosSmsPermGranted = "Allowed"
    override val sosSmsPermNeeded = "Permission needed"
    override val sosSmsAllowButton = "Allow SMS Permission"
    override val sosSmsRestrictedHint = "Android 13–16 sideload: if greyed out, open App Settings → ⋮ → Allow restricted settings."
    override val sosIncludeGpsLabel = "High-Accuracy Offline GPS (≤ 20m)"
    override val sosIncludeGpsSubtitle = "Pre-warms GPS for ≤ 20m accuracy and refines location while SOS is active."
    override val sosGpsPermNeeded = "Location needed"
    override val sosGpsAllowButton = "Allow Location Permission"
    override val sosGpsOffWarning = "Phone Location toggle is currently OFF."
    override val sosAutoRecordLabel = "Auto-Record Local Video on SOS"
    override val sosAutoRecordSubtitle = "Starts private local recording on SOS (never sent in messages)."
    override val sosCountdownToggleLabel = "5-Second Cancel Countdown"
    override val sosCountdownToggleSubtitle = "Shows a 5s cancel screen after 3 taps on the SOS widget or 4 power presses."
    override val sosLiveLabel = "SOS Live GPS Updates (SMS)"
    override val sosLiveSubtitle = "Sends periodic GPS SMS updates up to 8h until you tap Stop."
    override val sosLiveOptionOff = "Off"
    override val sosLiveOption15 = "15m / 3m"
    override val sosLiveOption30 = "30m / 5m"
    override val sosLiveOption60 = "1h / 10m"
    override val sosLiveOption480 = "8h / 1h"
    override val sosWidgetLabel = "SOS 1×1 Widget (3-Tap Guard)"
    override val sosWidgetSubtitle = "3 rapid taps trigger offline text + GPS SOS from your home screen."
    override val sosWidgetAddButton = "Add SOS 1×1 Widget"
    override val sosWidgetAddAnotherButton = "Add Another SOS Widget"
    override val sosTestSafeButton = "Safe Test (Vibration Only)"
    override val noticeSosTestDone = "Safe SOS test complete (no SMS or WhatsApp sent)"
    override val noticeSosNeedPhone = "Add an emergency number in Settings first"
    override val sosCooldownWaitToast: (Long) -> String = { sec -> "SOS cooldown active — wait ${sec}s" }

    override val batteryAlertSectionTitle = "Low Battery Alert"
    override val batteryAlertToggleLabel = "Local Phone Alert & Vibration"
    override val batteryAlertToggleSubtitle = "Notifies with 3 long pulses every 5 min (max 4) until plugged in."
    override val batteryAlertThresholdLabel = "Alert Threshold"
    override val batteryAlertSmsLabel = "Also Send Low-Battery SMS + GPS"
    override val batteryAlertSmsSubtitle = "Sends low-battery GPS SMS every 5 min (max 4) plus a plugged-in SMS."
    override val batteryAlertTestButton = "Test Battery Vibration & Notice"
    override val noticeBatteryTestDone = "Battery alert vibration & notification triggered"

    override val sendSosWhatsAppDesc = "Send to Emergency WhatsApp"

    override val toggleOn = "On"
    override val toggleOff = "Off"

    override val sosDispatchingStatus = "Getting GPS location & dispatching SOS..."
    override val sosWhatsAppEnableLabel = "WhatsApp SOS (Optional — Off by Default)"
    override val sosWhatsAppEnableSubtitle = "Optional. Opens WhatsApp ready to send text + map link to primary contact."
    override val sosNoChannelWarning = "Enable at least one channel (SMS or WhatsApp) for SOS to send alerts."
    override val sosPhoneEgyptHelper = "Pick a country code and enter the local number, or paste +international."
    override val sosPhoneZeroTwoWarning = "Egypt country code is +20 (not 02). Example: +201012345678"
    override val sosPhoneReadyPreview: (String) -> String = { formatted -> "Ready for SMS & WhatsApp: $formatted" }
    override val sosSaveContactButton = "Save Emergency Contacts & Message"
    override val noticeSosContactSaved = "Emergency contacts & message saved"
    override val settingsHubRecordingTitle = "Recording & Quality"
    override val settingsHubSosTitle = "Emergency & SOS"
    override val settingsHubSosNotSet = "Not configured yet"
    override val settingsHubSosReady: (String) -> String = { phone -> "Ready • $phone" }
    override val settingsHubBatteryTitle = "Low Battery Alert"
    override val settingsHubBatterySummary: (Boolean, Int) -> String = { on, pct -> if (on) "Active • Alert at $pct%" else "Off" }
    override val settingsHubPermissionsTitle = "Permissions, Widgets & Battery"
    override val settingsHubPermissionsSummary: (Int, Int) -> String = { granted, total -> "$granted/$total permissions ready" }
    override val permCameraMicTitle = "Camera & Microphone"
    override val permCameraMicSubtitle = "Required for background screen-off video recording."
    override val permNotificationsTitle = "Notifications"
    override val permNotificationsSubtitle = "Needed for low-battery alerts and active SOS status."
    override val permSmsTitle = "Automatic SMS (SEND_SMS)"
    override val permSmsSubtitle = "Needed for silent offline SOS & low-battery SMS."
    override val permGpsTitle = "Accurate Location (GPS)"
    override val permGpsSubtitle = "Used only for a few seconds during SOS or low-battery alerts."
    override val permOpenLocationToggle = "Turn On Phone Location"
    override val permOpenRestrictedSettings = "App Settings (Restricted Settings)"
    override val permEnableButton = "Allow"
    override val permGrantedBadge = "Allowed"
    override val permMissingBadge = "Needs setup"
    override val widgetsHubSectionTitle = "Home Screen Widgets (1×1)"
    override val playProtectNoteHeader = "GOOGLE PLAY PROTECT NOTE"
    override val playProtectNoteBody = "Because AceCam is installed directly from GitHub (outside Google Play) and requests SEND_SMS + GPS for offline emergency alerts, Google Play Protect may prompt a routine scan on first install. AceCam has ZERO INTERNET permissions — it cannot connect to any server — and the entire source code is open on GitHub."

    override val updatePopupTitle = "Time to Check for Updates"
    override val updatePopupBody: (String) -> String = { version -> "30 days have passed on AceCam v$version. Because AceCam is 100% offline, please open GitHub now to make sure you have the latest safety fixes and version." }
    override val updatePopupOpenButton = "Open GitHub to Check Updates"
    override val updatesSectionTitle = "Updates (100% Offline)"
    override val checkUpdatesButton: (String) -> String = { version -> "Check GitHub for Updates (v$version)" }
    override val checkUpdatesSubtitle = "Reminds you every 30 days on GitHub (0% internet, 0% background battery)."
    override val aboutCheckUpdatesTitle = "Check for Updates"
    override val aboutCheckUpdatesSubtitle: (String) -> String = { version -> "Current: v$version • Opens latest GitHub Release" }
    override val sosCountryPickerTitle = "Select Country Code"
    override val sosCountrySearchPlaceholder = "Search country or +code..."
    override val sosSmsMapLinkLabel = "SMS Location Format"
    override val sosSmsMapLinkSubtitle = "Link-free coordinates avoid silent carrier SMS link filtering."
    override val sosSmsModeTwoStep = "+ Extra Map Link SMS"
    override val sosSmsModeCoordsOnly = "Coordinates Only (Most Reliable)"
    override val sosDualSimWarning = "No default SMS SIM set. Pick one in SIM Settings so SOS SMS never fails."
    override val sosOpenSimSettingsButton = "Open SIM Settings"
    override val sosTestRealSmsButton = "Test Real SMS Delivery"
    override val sosTestRealSmsSending = "Sending test SMS..."
    override val sosTestRealSmsSuccess = "✓ Accepted by carrier network — verify it arrived on the other phone."
    override val sosTestRealSmsTimedOut = "⏳ Test SMS submitted — modem confirmation timed out; check the other phone."
    override val sosTestRealSmsNoDefaultSim = "✗ Failed: Dual-SIM has no default SMS SIM — open SIM Settings and pick one."
    override val sosTestRealSmsNoService = "✗ Failed: No cellular signal or Airplane Mode is on."
    override val sosTestRealSmsFailed: (String) -> String = { reason -> "✗ Carrier rejected SMS ($reason) — check balance & default SMS SIM." }
    override val sosTestRealSmsNeedPerm = "Allow SMS permission first to test real SMS delivery."

    override val sosMessageCounterOk: (Int, Int) -> String = { count, max -> "$count / $max chars • ✓ 1 SMS" }
    override val sosMessageCounterLimit: (Int, Int) -> String = { count, max -> "$count / $max chars • 1 SMS limit reached" }
    override val sosPreviewHeader = "LIVE SMS PREVIEW (RECIPIENT VIEW)"
    override val sosPreviewSms1Label = "SMS #1"
    override val sosPreviewSms2Label = "SMS #2 (after 3s)"
    override val sosPreviewSms3Label = "SMS #3 (optional link, +3s)"
    override val sosMapsGuideTitle = "How the Recipient Opens Your SMS Location"
    override val sosMapsGuideStep1 = "1. Copy the coordinates from SMS #2 (e.g. 30.04442,31.23571)."
    override val sosMapsGuideStep2 = "2. Open Google Maps or Apple Maps and paste them into the search bar."
    override val sosMapsGuideStep3 = "3. Tap Search → your exact location (~1m precision) appears with Directions (works on offline maps too)."
    override val sosMapsGuideTip = "Tip: Share this quick step with your emergency contact ahead of time. We send coordinates without links over SMS so mobile carriers never silently block https:// URLs (while WhatsApp still sends clickable links normally)."

    override val sosContactsCardTitle = "Emergency Contacts & Message"
    override val sosSecondaryPhoneLabel = "Secondary Emergency Number (Optional)"
    override val sosSecondaryPhoneSubtitle = "Also receives SOS and low-battery SMS alerts."
    override val sosSecondaryPhoneDuplicateHint = "Same as primary number — will only be texted once."
    override val sosSavedContactButton = "✓ Saved"
    override val settingsHubSosReadyMultiple: (String, Int) -> String = { phone, extra -> "Ready • $phone (+$extra)" }

    override val languageAndUpdatesTitle = "Language & Updates"
    override val developerSignature = "by Mohammed Youssuf"
    override val developerBadgeName = "Mohammed Youssuf"
    override val sosTabContacts = "Contacts"
    override val sosTabChannels = "Channels"
    override val sosTabTest = "Test"

    override val settingsHubPowerTriggerTitle = "Power Button Shortcut (4×)"
    override val powerTriggerBadgeOff = "Off"
    override val powerTriggerBadgeSos = "SOS"
    override val powerTriggerBadgeRecord = "Record"
    override val powerTriggerSummaryOff = "Off • Zero background activity"
    override val powerTriggerSummarySos = "4 rapid presses trigger offline SOS"
    override val powerTriggerSummaryRecord = "4 rapid presses start or stop recording"
    override val powerTriggerSectionTitle = "Power Button (4 Presses)"
    override val powerTriggerModeLabel = "Shortcut Action"
    override val powerTriggerModeSubtitle = "Press the power button 4 times at a steady pace within 5s (let the screen toggle off/on each press) — works with screen on or locked."
    override val powerTriggerOptionOff = "Off"
    override val powerTriggerOptionSos = "SOS Alert"
    override val powerTriggerOptionRecord = "Record"
    override val powerTriggerOverlayTitle = "Display Over Other Apps Required"
    override val powerTriggerOverlayBody = "Android 14–16 requires this permission to start the camera from the background via the power button."
    override val powerTriggerOverlayButton = "Allow Display Over Other Apps"
    override val powerTriggerSosMissingTitle = "Emergency Number Not Set"
    override val powerTriggerSosMissingBody = "Add at least one emergency contact in SOS settings so 4 power presses can send alerts."
    override val powerTriggerOpenSosButton = "Open SOS Settings"
    override val powerTriggerSosAutoRecordTitle = "Auto-Record with SOS is Active"
    override val powerTriggerSosAutoRecordBodyGranted = "4 power presses will trigger SOS and start local video recording automatically. Stopping SOS never stops recording — stop recording from the Record widget or notification to protect evidence."
    override val powerTriggerSosAutoRecordBodyNeedsOverlay = "4 power presses will send the initial SOS SMS. Allow 'Display over other apps' so auto-recording and full SOS Live tracking can also start while the screen is locked."
    override val powerTriggerSosLiveOverlayTitle = "Display Over Other Apps Recommended for SOS Live"
    override val powerTriggerSosLiveOverlayBody = "4 power presses will send the initial SOS SMS. Allow 'Display over other apps' so full SOS Live tracking can also run while the screen is locked."
    override val powerTriggerNoteTitle = "Quick Note"
    override val powerTriggerNoteBody = "Press at a steady rhythm (about 1 press per second) rather than ultra-fast clicks so the screen completes each off/on toggle. Disable your phone's 'Double-press power for camera' shortcut if enabled so it doesn't interrupt 4 presses. Uses a lightweight listener that does not run when Off."
}

object ArabicStrings : AceStrings {
    override val tabRecord = "التسجيل"
    override val tabLibrary = "المكتبة"
    override val tabSettings = "الإعدادات"

    override val statusIdle = "جاهز"
    override val statusStarting = "جاري البدء"
    override val statusRec = "يسجّل"
    override val statusRecPartPrefix = "يسجّل • جزء "
    override val hintStartingCamera = "جاري تشغيل الكاميرا..."
    override val hintSafeToLock = "يمكنك قفل الشاشة أو فتح تطبيق آخر بأمان"
    override val hintHeadless = "تسجيل خلفي بدون معاينة"
    override val freeSuffix = "متاح"
    override val widgetBannerText = "إضافة ويدجت ${ltrIso("1×1")} للشاشة الرئيسية"
    override val widgetBannerAdd = "إضافة"
    override val widgetBannerDismissDesc = "إخفاء الاقتراح"
    override val backCamera = "الكاميرا الخلفية"
    override val frontCamera = "الكاميرا الأمامية"
    override val audioOn = "الصوت مفعل"
    override val muted = "بدون صوت"
    override val flashOn = "الفلاش يعمل"
    override val flashOff = "الفلاش مغلق"
    override val noFlash = "لا يوجد فلاش"

    override val recordingsTitle = "التسجيلات"
    override val privateVaultSubtitle = "حفظ خاص داخل التطبيق"
    override val clipsCountLabel: (Int, String) -> String = { count, size -> "$count مقاطع • $size" }
    override val refreshDesc = "تحديث"
    override val noRecordingsTitle = "لا توجد تسجيلات بعد"
    override val noRecordingsSubtitle = "تُحفظ الفيديوهات هنا بشكل خاص حتى تختار إضافتها للمعرض."
    override val lensBackTag = "خلفية • "
    override val lensFrontTag = "أمامية • "
    override val inGalleryBadge = "في المعرض"
    override val saveToGalleryDesc = "حفظ في المعرض"
    override val shareDesc = "مشاركة"
    override val deleteDesc = "حذف"
    override val playDesc = "تشغيل"
    override val deleteDialogTitle = "حذف التسجيل؟"
    override val deleteDialogBody: (String) -> String = { name -> "هل تريد حذف $name من التطبيق؟ أي نسخة حفظتها في المعرض ستبقى كما هي." }
    override val deleteConfirm = "حذف"
    override val cancel = "إلغاء"

    override val backDesc = "رجوع"
    override val openExternalDesc = "فتح بمشغّل خارجي"
    override val playbackErrorTitle = "تعذّر التشغيل"
    override val playbackErrorFallback = "لا يمكن تشغيل هذا الفيديو."
    override val openInExternalPlayer = "فتح بمشغّل خارجي"

    override val settingsTitle = "الإعدادات"
    override val languageSectionTitle = "اللغة"
    override val languageLabel = "لغة التطبيق"
    override val languageSubtitle = "التبديل الفوري بين العربية والإنجليزية"
    override val videoQualitySectionTitle = "جودة الفيديو"
    override val frameRateLabel = "معدل الإطارات"
    override val fps60Unavailable = "60 إطار غير متاحة للكاميرا أو الدقة الحالية"
    override val codecLabel = "الترميز (Codec)"
    override val hevcSavingsSubtitle = "${ltrIso("H.265")} يوفّر ${ltrIso("~30%")} من المساحة بنفس الوضوح"
    override val hevcUnavailableSubtitle = "ترميز ${ltrIso("H.265")} غير مدعوم على هذا الجهاز"
    override val bitrateLabel = "جودة البت (Bitrate)"
    override val currentTargetLabel: (String) -> String = { mbps -> "المعدل الحالي: ${ltrIso("$mbps Mbps")}" }
    override val autoSplitSectionTitle = "التقسيم التلقائي"
    override val segmentDurationLabel = "مدة كل مقطع"
    override val segmentDurationSubtitle = "يقسّم التسجيل الطويل تلقائياً لحماية المقاطع عند الانقطاع."
    override val widgetSectionTitle = "ويدجت الشاشة الرئيسية"
    override val widgetQuickToggleLabel = "أيقونة التشغيل السريع ${ltrIso("1×1")}"
    override val widgetAdded = "مضافة"
    override val widgetNotAdded = "غير مضافة"
    override val widgetSectionSubtitle = "ابدأ أو أوقف التسجيل مباشرة من الشاشة الرئيسية بضغطة واحدة."
    override val widgetAddButton = "إضافة ويدجت ${ltrIso("1×1")} للشاشة الرئيسية"
    override val widgetAddAnotherButton = "إضافة ويدجت أخرى للشاشة الرئيسية"
    override val notificationSectionTitle = "إشعار التسجيل"
    override val notificationLabel = "إشعار شريط الحالة"
    override val notificationVisible = "ظاهر"
    override val notificationHidden = "مخفي"
    override val notificationSubtitle = "يمكنك إخفاء أو تعديل إشعار التسجيل من إعدادات أندرويد."
    override val notificationOpenSettings = "إعدادات الإشعار"
    override val batteryOptimizationLabel = "تحسين البطارية"
    override val batteryUnrestricted = "غير مقيّد"
    override val batteryRestricted = "مقيّد"
    override val allowUnrestrictedBattery = "السماح بالبطارية بدون قيود"
    override val openAppSettings = "فتح إعدادات التطبيق"
    override val recommendedSetupHeader = "خطوات موصى بها لمرة واحدة:"
    override val setupGuideTitle = "دليل الإعداد السريع"
    override val setupGuideSubtitle = "خطوات الصلاحيات والويدجت والبطارية والإشعار"
    override val aboutTitle = "عن AceCam"
    override val aboutSubtitle: (String) -> String = { version -> "${ltrIso("v$version")} • المطور، الخصوصية والمصدر المفتوح" }

    override val aboutDesc = "رفيقك الشخصي للأمان والخصوصية — يسجّل الفيديو بهدوء والشاشة مغلقة، يحميك بنظام استغاثة أوفلاين وموقع دقيق، وينبّهك قبل نفاد البطارية. أوفلاين 100%، بدون إعلانات، وخفيف جداً على البطارية."
    override val offlineBadge = "أوفلاين 100%  •  بدون إعلانات  •  موفّر للبطارية"
    override val aboutHighlightsHeader = "أبرز المميزات"
    override val aboutHighlightsBody = "• تصوير في الخلفية والشاشة مغلقة بدون معاينة لتوفير البطارية وحرارة الهاتف.\n" +
        "• ويدجت 1×1 للتسجيل السريع + ويدجت 1×1 مستقل للاستغاثة بحماية 3 ضغطات وعدّ تنازلي اختياري للإلغاء.\n" +
        "• استغاثة أوفلاين مقاومة لحجب الشبكات: رسالتا SMS بدون روابط (الرسالة 1 نص الاستغاثة + الرسالة 2 إحداثيات GPS تُنسخ في خرائط جوجل) + واتساب اختياري برابط خرائط مباشر — بدون إرسال أي فيديو أبداً — مع خيار بدء التسجيل محلياً.\n" +
        "• تنبيه انخفاض البطارية عند 15%: إشعار على هاتفك مع 3 هزات طويلة مميزة (+ SMS اختياري بآخر موقع).\n" +
        "• خزنة خاصة تحفظ فيديوهاتك بأمان حتى تختار نقلها للمعرض."
    override val developerHeader = "المطور"
    override val developerBio = "مطور مستقل يركز على بناء أدوات أندرويد خفيفة، موثوقة، وتحترم الخصوصية بالكامل بدون أي تتبع أو اتصال بالإنترنت."
    override val githubProfileTitle = "حساب GitHub"
    override val sourceCodeTitle = "الكود المصدري والإصدارات"
    override val reportIssueTitle = "الإبلاغ عن مشكلة"
    override val reportIssueSubtitle = "فتح بلاغ خطأ أو اقتراح ميزة جديدة"
    override val privacySectionHeader = "الأمان والخصوصية"
    override val privacySectionBody = "تطبيق AceCam أوفلاين 100% — بدون أي صلاحية إنترنت، بدون إعلانات، وبدون أي تتبع. فيديوهاتك تبقى داخل هاتفك فقط، والـ GPS لا يعمل أبداً في الأوقات العادية بل لثوانٍ معدودة فقط لحظة الاستغاثة.\n\n" +
        "الرخصة: رخصة MIT (© 2026 Mohammed Youssuf)"

    override val onboardingTitle = "أهلاً بك في AceCam"
    override val onboardingPurpose = "مصمم لأمانك الشخصي وراحة بالك — يسجّل الفيديو بهدوء والشاشة مغلقة، يرسل استغاثة سريعة بموقعك الدقيق بدون إنترنت، وينبّهك بهزة مميزة قبل نفاد بطاريتك. أوفلاين 100%، موفّر للبطارية، وبدون أي إعلانات."
    override val onboardingStepsHeader = "خطوات الإعداد السريع (دقيقة واحدة)"
    override val onboardingStep1Title = "1. السماح بالكاميرا والمايكروفون"
    override val onboardingStep1Desc = "أساسي لكي يبدأ التسجيل فوراً عند الضغط على الزر أو الويدجت."
    override val onboardingStep1Action = "سماح"
    override val onboardingStep2Title = "2. إضافة ويدجت التسجيل 1×1"
    override val onboardingStep2Desc = "ضغطة واحدة هادئة من الشاشة الرئيسية تبدأ وتوقف التسجيل فوراً بدون فتح التطبيق."
    override val onboardingStep2Action = "إضافة"
    override val onboardingStep3Title = "3. استثناء البطارية"
    override val onboardingStep3Desc = "يضمن استمرار التسجيل والشاشة مغلقة دون أن يوقفه النظام — والتطبيق لا يستهلك بطارية أثناء التوقف."
    override val onboardingStep3Action = "تفعيل"
    override val onboardingStep4Title = "4. إخفاء إشعار التسجيل (اختياري)"
    override val onboardingStep4Desc = "إذا كنت لا تريد ظهور إشعار التسجيل، يمكنك إيقافه من إعدادات إشعارات النظام."
    override val onboardingStep4Action = "ضبط"
    override val onboardingStep5Title = "5. إضافة ويدجت الاستغاثة 1×1 (اختياري)"
    override val onboardingStep5Desc = "3 ضغطات سريعة مع اهتزاز ترسل استغاثة وموقعك عبر SMS وواتساب بأمان ضد الضغط بالخطأ. أضف رقم الطوارئ من الإعدادات."
    override val onboardingStep5Action = "إضافة SOS"
    override val onboardingDoneBadge = "تم"
    override val onboardingOptionalBadge = "اختياري"
    override val onboardingRecentsNote = "معلومة: يختفي التطبيق تلقائياً من قائمة التطبيقات المفتوحة أثناء التسجيل أو الاستغاثة، لا يستهلك بطارية وهو متوقف، وينبّهك بـ 3 هزات طويلة مميزة إذا انخفضت بطاريتك تحت 15%."
    override val onboardingStartButton = "ابدأ الاستخدام"

    override val noticeCameraPermRequired = "إذن الكاميرا مطلوب — يرجى تفعيله من إعدادات التطبيق."
    override val noticeWidgetManualHint = "اضغط مطولاً على الشاشة الرئيسية ← الويدجت ← AceCam"
    override val noticeNoShareApp = "لا يوجد تطبيق متاح لمشاركة هذا الفيديو."
    override val noticeNoExternalPlayer = "لا يوجد مشغّل فيديو خارجي متاح."
    override val noticeNoBrowser = "لا يوجد متصفح متاح لفتح الرابط."
    override val noticeSavedToGallery = "تم الحفظ في المعرض (Movies/AceCam)"
    override val noticeSavedFreshCopy = "تم حفظ نسخة جديدة في المعرض (Movies/AceCam)"
    override val noticeExportFailed: (String) -> String = { err -> "فشل التصدير: $err" }
    override val noticeRecordingDeleted = "تم حذف التسجيل"
    override val noticeDeleteFailed = "تعذّر حذف الملف"
    override val shareChooserTitle = "مشاركة الفيديو"
    override val openVideoChooserTitle = "فتح الفيديو باستخدام"

    override val bitrateBalanced = "متوازن"
    override val bitrateHigh = "عالي"
    override val splitOff = "إيقاف"
    override val splitMinutes: (Int) -> String = { mins -> "$mins د" }

    override val sosCountdownTitle = "جاري إرسال الاستغاثة"
    override val sosCountdownSubtitle = "اضغط إلغاء إذا كان بالخطأ. قفل الشاشة سيواصل الإرسال بأمان."
    override val sosCountdownCancel = "إلغاء الاستغاثة"
    override val sosCountdownSendNow = "إرسال الآن"
    override val sosLiveBannerText: (Int) -> String = { count -> "SOS Live نشط • تم إرسال $count تحديث موقع" }
    override val sosLiveStopButton = "إيقاف"
    override val sosSectionTitle = "الطوارئ والاستغاثة (أوفلاين)"
    override val sosPhoneLabel = "رقم الطوارئ الأساسي"
    override val sosPhonePlaceholder = "+201012345678"
    override val sosPhoneInvalidHint = "اكتب الرقم بكود الدولة (مثل ${ltrIso("+20...")}) للرسائل وواتساب"
    override val sosMessageLabel = "رسالة الاستغاثة"
    override val sosMessagePlaceholder = "استغاثة عاجلة! أحتاج مساعدة فوراً، يرجى التواصل معي الآن."
    override val sosWhatsAppLabel = "تطبيق واتساب"
    override val sosAutoSmsLabel = "رسالة SMS تلقائية في الخلفية (الأولوية الأولى)"
    override val sosAutoSmsSubtitle = "يرسل SMS صامت أوفلاين لأرقام الطوارئ مع استمرار التسجيل."
    override val sosSmsPermGranted = "مفعّل"
    override val sosSmsPermNeeded = "يحتاج إذن"
    override val sosSmsAllowButton = "السماح بإذن الرسائل (SMS)"
    override val sosSmsRestrictedHint = "أندرويد 13–16: لو مقفول، افتح إعدادات التطبيق ← ⋮ ← السماح بالإعدادات المقيدة."
    override val sosIncludeGpsLabel = "تحديد الموقع بدقة عالية (${ltrIso("GPS ≤ 20m")})"
    override val sosIncludeGpsSubtitle = "يجهّز الـ GPS لدقة ${ltrIso("≤ 20m")} ويحدّث موقعك تلقائياً طالما الاستغاثة نشطة."
    override val sosGpsPermNeeded = "يحتاج إذن الموقع"
    override val sosGpsAllowButton = "السماح بإذن الموقع (GPS)"
    override val sosGpsOffWarning = "زر الموقع (Location) مغلق حالياً في الهاتف."
    override val sosAutoRecordLabel = "بدء تسجيل الفيديو محلياً على الجهاز عند الاستغاثة"
    override val sosAutoRecordSubtitle = "يبدأ تسجيلاً محلياً في خزنتك عند الاستغاثة (لا يُرسل أبداً في الرسائل)."
    override val sosCountdownToggleLabel = "عدّ تنازلي 5 ثوانٍ مع زر إلغاء"
    override val sosCountdownToggleSubtitle = "يعرض شاشة إلغاء لـ 5 ثوانٍ بعد 3 ضغطات على ويدجت الاستغاثة أو 4 ضغطات على زر الباور."
    override val sosLiveLabel = "تحديث الموقع الحي SOS Live (SMS)"
    override val sosLiveSubtitle = "يرسل تحديثات موقع دورية عبر SMS حتى 8 ساعات لحين الضغط على إيقاف."
    override val sosLiveOptionOff = "إيقاف"
    override val sosLiveOption15 = "15د / كل 3د"
    override val sosLiveOption30 = "30د / كل 5د"
    override val sosLiveOption60 = "1س / كل 10د"
    override val sosLiveOption480 = "8س / كل ساعة"
    override val sosWidgetLabel = "ويدجت الاستغاثة 1×1 (حماية 3 ضغطات)"
    override val sosWidgetSubtitle = "3 ضغطات سريعة من الشاشة الرئيسية ترسل الاستغاثة وموقعك فوراً."
    override val sosWidgetAddButton = "إضافة ويدجت الاستغاثة 1×1"
    override val sosWidgetAddAnotherButton = "إضافة ويدجت استغاثة أخرى"
    override val sosTestSafeButton = "تجربة آمنة (اهتزاز فقط)"
    override val noticeSosTestDone = "تمت التجربة الآمنة بنجاح (لم تُرسل أي رسالة)"
    override val noticeSosNeedPhone = "أضف رقم الطوارئ في الإعدادات أولاً"
    override val sosCooldownWaitToast: (Long) -> String = { sec -> "مهلة حماية الاستغاثة نشطة — انتظر ${sec}ث" }

    override val batteryAlertSectionTitle = "تنبيه انخفاض البطارية"
    override val batteryAlertToggleLabel = "تنبيه محلي على الهاتف مع اهتزاز مميز"
    override val batteryAlertToggleSubtitle = "ينبّهك بإشعار و3 هزات طويلة كل 5 دقائق (حتى 4 مرات) لحين الشحن."
    override val batteryAlertThresholdLabel = "نسبة التنبيه"
    override val batteryAlertSmsLabel = "إرسال SMS تلقائي بالموقع أيضاً"
    override val batteryAlertSmsSubtitle = "يرسل SMS بالموقع كل 5 دقائق (حتى 4) ورسالة طمأنة عند الشحن."
    override val batteryAlertTestButton = "تجربة اهتزاز وإشعار البطارية"
    override val noticeBatteryTestDone = "تمت تجربة إشعار واهتزاز انخفاض البطارية"

    override val sendSosWhatsAppDesc = "إرسال لواتساب الطوارئ"

    override val toggleOn = "مفعّل"
    override val toggleOff = "إيقاف"

    override val sosDispatchingStatus = "جاري تحديد الموقع وإرسال الاستغاثة..."
    override val sosWhatsAppEnableLabel = "الاستغاثة عبر واتساب (اختياري — مقفل افتراضياً)"
    override val sosWhatsAppEnableSubtitle = "اختياري. يفتح واتساب جاهزاً بالنص ورابط الخرائط للرقم الأساسي."
    override val sosNoChannelWarning = "فعّل قناة واحدة على الأقل (SMS أو واتساب) لكي تعمل الاستغاثة."
    override val sosPhoneEgyptHelper = "اختر كود الدولة واكتب الرقم المحلي، أو الصق الرقم الدولي كاملاً."
    override val sosPhoneZeroTwoWarning = "كود مصر الصحيح هو ${ltrIso("+20")} (وليس ${ltrIso("02")}). مثال: ${ltrIso("+201012345678")}"
    override val sosPhoneReadyPreview: (String) -> String = { formatted -> "جاهز لـ SMS وواتساب: $formatted" }
    override val sosSaveContactButton = "حفظ أرقام ورسالة الطوارئ"
    override val noticeSosContactSaved = "تم حفظ أرقام ورسالة الطوارئ"
    override val settingsHubRecordingTitle = "التصوير والجودة"
    override val settingsHubSosTitle = "الطوارئ والاستغاثة (SOS)"
    override val settingsHubSosNotSet = "غير مُعدّ بعد"
    override val settingsHubSosReady: (String) -> String = { phone -> "جاهز • $phone" }
    override val settingsHubBatteryTitle = "تنبيه انخفاض البطارية"
    override val settingsHubBatterySummary: (Boolean, Int) -> String = { on, pct -> if (on) "مفعّل • تنبيه عند $pct%" else "متوقف" }
    override val settingsHubPermissionsTitle = "الصلاحيات والويدجت والنظام"
    override val settingsHubPermissionsSummary: (Int, Int) -> String = { granted, total -> "$granted من $total صلاحيات مفعّلة" }
    override val permCameraMicTitle = "الكاميرا والمايكروفون"
    override val permCameraMicSubtitle = "مطلوب لتسجيل الفيديو في الخلفية والشاشة مغلقة."
    override val permNotificationsTitle = "الإشعارات"
    override val permNotificationsSubtitle = "مطلوب لتنبيه انخفاض البطارية وحالة الاستغاثة."
    override val permSmsTitle = "الرسائل التلقائية (SMS)"
    override val permSmsSubtitle = "مطلوب لإرسال رسائل الطوارئ والبطارية بدون إنترنت."
    override val permGpsTitle = "الموقع الدقيق (GPS)"
    override val permGpsSubtitle = "يعمل لثوانٍ معدودة فقط لحظة الاستغاثة أو انخفاض البطارية."
    override val permOpenLocationToggle = "تشغيل زر الموقع في الهاتف"
    override val permOpenRestrictedSettings = "إعدادات التطبيق (الإعدادات المقيدة)"
    override val permEnableButton = "تفعيل"
    override val permGrantedBadge = "مفعّل"
    override val permMissingBadge = "يحتاج تفعيل"
    override val widgetsHubSectionTitle = "ويدجت الشاشة الرئيسية (1×1)"
    override val playProtectNoteHeader = "ملاحظة حول Google Play Protect"
    override val playProtectNoteBody = "لأن AceCam يُثبّت مباشرةً من GitHub (خارج متجر Google Play) ويطلب صلاحية إرسال SMS والموقع (GPS) للاستغاثة بدون إنترنت، قد يطلب Google Play Protect فحصاً روتينياً عند التثبيت لأول مرة. التطبيق لا يملك صلاحية الإنترنت نهائياً — مستحيل يتصل بأي خادم — وكوده مفتوح بالكامل على GitHub."

    override val updatePopupTitle = "حان وقت التحقق من التحديثات"
    override val updatePopupBody: (String) -> String = { version -> "مرّ 30 يوماً على استخدام الإصدار ${ltrIso("v$version")}. لأن التطبيق أوفلاين 100%، افتح رابط GitHub الآن للتأكد من عدم وجود تحديث أو إصلاح جديد." }
    override val updatePopupOpenButton = "فتح GitHub والتحقق من التحديثات"
    override val updatesSectionTitle = "التحديثات (أوفلاين 100%)"
    override val checkUpdatesButton: (String) -> String = { version -> "التحقق من وجود تحديثات على GitHub (${ltrIso("v$version")})" }
    override val checkUpdatesSubtitle = "تذكير كل 30 يوماً للتحقق على GitHub (بدون إنترنت أو استهلاك بطارية)."
    override val aboutCheckUpdatesTitle = "التحقق من وجود تحديثات"
    override val aboutCheckUpdatesSubtitle: (String) -> String = { version -> "الإصدار الحالي: ${ltrIso("v$version")} • فتح صفحة أحدث إصدار على GitHub" }
    override val sosCountryPickerTitle = "اختر كود الدولة"
    override val sosCountrySearchPlaceholder = "ابحث باسم الدولة أو الكود (${ltrIso("+20")})..."
    override val sosSmsMapLinkLabel = "صيغة الموقع في رسائل SMS"
    override val sosSmsMapLinkSubtitle = "الإحداثيات بدون روابط تتفادى حجب شبكات المحمول لروابط SMS."
    override val sosSmsModeTwoStep = "+ رابط خرائط إضافي"
    override val sosSmsModeCoordsOnly = "إحداثيات فقط (الأضمن — بدون روابط)"
    override val sosDualSimWarning = "لم تحدد شريحة SMS افتراضية. اختر شريحة من إعدادات الشرائح لنجاح الاستغاثة."
    override val sosOpenSimSettingsButton = "فتح إعدادات الشرائح"
    override val sosTestRealSmsButton = "اختبار إرسال SMS حقيقي"
    override val sosTestRealSmsSending = "جاري إرسال رسالة الاختبار..."
    override val sosTestRealSmsSuccess = "✓ تم قبول الرسالة من الشبكة — تأكد من وصولها للهاتف الآخر الآن."
    override val sosTestRealSmsTimedOut = "⏳ تم تسليم الرسالة للمودم وانتهت مهلة التأكيد — تحقق من وصولها للهاتف الآخر."
    override val sosTestRealSmsNoDefaultSim = "✗ فشل: لم يتم تحديد شريحة SMS افتراضية — افتح إعدادات الشرائح واختر شريحة."
    override val sosTestRealSmsNoService = "✗ فشل: لا توجد شبكة محمول أو وضع الطيران مفعّل."
    override val sosTestRealSmsFailed: (String) -> String = { reason -> "✗ رفضت الشبكة الإرسال ($reason) — تأكد من الرصيد وشريحة SMS الافتراضية." }
    override val sosTestRealSmsNeedPerm = "فعّل إذن الرسائل (SMS) أولاً لتجربة الإرسال الحقيقي."

    override val sosMessageCounterOk: (Int, Int) -> String = { count, max -> "$count / $max حرف • ✓ رسالة SMS واحدة" }
    override val sosMessageCounterLimit: (Int, Int) -> String = { count, max -> "$count / $max حرف • الحد الأقصى لرسالة SMS واحدة" }
    override val sosPreviewHeader = "معاينة رسائل SMS (ما سيصل للطرف الآخر)"
    override val sosPreviewSms1Label = "SMS #1"
    override val sosPreviewSms2Label = "SMS #2 (بعد 3 ثوانٍ)"
    override val sosPreviewSms3Label = "SMS #3 (رابط اختياري، +3 ثوانٍ)"
    override val sosMapsGuideTitle = "كيف يفتح الطرف الآخر موقعك من رسالة SMS؟"
    override val sosMapsGuideStep1 = "1. انسخ رقم الإحداثيات من الرسالة الثانية (مثال: ${ltrIso("30.04442,31.23571")})."
    override val sosMapsGuideStep2 = "2. افتح خرائط جوجل (Google Maps) أو خرائط أبل والصقه في شريط البحث."
    override val sosMapsGuideStep3 = "3. اضغط بحث ← يظهر موقعك بدقة ~1 متر مع زر الاتجاهات (وتعمل حتى على الخرائط الأوفلاين)."
    override val sosMapsGuideTip = "نصيحة: أخبر جهة الطوارئ بهذه الخطوة السريعة مسبقاً. نرسل الإحداثيات بدون روابط في SMS لتفادي حجب شبكات المحمول لروابط ${ltrIso("https://")} تلقائياً (بينما يرسل واتساب الرابط القابل للضغط بشكل طبيعي)."

    override val sosContactsCardTitle = "أرقام ورسالة الطوارئ"
    override val sosSecondaryPhoneLabel = "رقم الطوارئ الثاني (اختياري)"
    override val sosSecondaryPhoneSubtitle = "يستقبل أيضاً نفس رسائل SMS للاستغاثة والبطارية."
    override val sosSecondaryPhoneDuplicateHint = "هذا الرقم مطابق للرقم الأساسي — سيُرسل إليه مرة واحدة فقط."
    override val sosSavedContactButton = "✓ تم الحفظ"
    override val settingsHubSosReadyMultiple: (String, Int) -> String = { phone, extra -> "جاهز • $phone (+$extra)" }

    override val languageAndUpdatesTitle = "اللغة والتحديثات"
    override val developerSignature = "تطوير Mohammed Youssuf"
    override val developerBadgeName = "Mohammed Youssuf"
    override val sosTabContacts = "الأرقام"
    override val sosTabChannels = "القنوات"
    override val sosTabTest = "الاختبار"

    override val settingsHubPowerTriggerTitle = "اختصار زر الباور (4 ضغطات)"
    override val powerTriggerBadgeOff = "إيقاف"
    override val powerTriggerBadgeSos = "SOS"
    override val powerTriggerBadgeRecord = "تسجيل"
    override val powerTriggerSummaryOff = "متوقف • بدون أي عمل في الخلفية"
    override val powerTriggerSummarySos = "4 ضغطات سريعة لإطلاق الاستغاثة (SOS)"
    override val powerTriggerSummaryRecord = "4 ضغطات سريعة لبدء وإيقاف التصوير"
    override val powerTriggerSectionTitle = "اختصار زر الباور (4 ضغطات)"
    override val powerTriggerModeLabel = "وظيفة الاختصار"
    override val powerTriggerModeSubtitle = "اضغط زر الباور 4 مرات بإيقاع متوسط خلال 5 ثوانٍ (اترك الشاشة تطفي وتنوّر في كل ضغطة) — يعمل والشاشة مفتوحة أو مقفولة."
    override val powerTriggerOptionOff = "إيقاف"
    override val powerTriggerOptionSos = "استغاثة SOS"
    override val powerTriggerOptionRecord = "بدء وإيقاف التصوير"
    override val powerTriggerOverlayTitle = "يلزم إذن «الظهور فوق التطبيقات»"
    override val powerTriggerOverlayBody = "يتطلب أندرويد 14–16 هذا الإذن لبدء الكاميرا من الخلفية عبر زر الباور."
    override val powerTriggerOverlayButton = "فتح إذن الظهور فوق التطبيقات"
    override val powerTriggerSosMissingTitle = "لم يتم إضافة رقم طوارئ بعد"
    override val powerTriggerSosMissingBody = "أضف رقم طوارئ واحدًا على الأقل في إعدادات SOS حتى يعمل الاختصار."
    override val powerTriggerOpenSosButton = "فتح إعدادات الطوارئ (SOS)"
    override val powerTriggerSosAutoRecordTitle = "التصوير التلقائي مع SOS مفعّل"
    override val powerTriggerSosAutoRecordBodyGranted = "4 ضغطات باور ستُطلق الاستغاثة وتبدأ التصوير محليًا تلقائيًا أيضًا. إيقاف الاستغاثة لا يوقف التسجيل لحماية الدليل — يمكنك إيقاف التصوير من ويدجت التسجيل أو الإشعار."
    override val powerTriggerSosAutoRecordBodyNeedsOverlay = "4 ضغطات باور سترسل رسالة الاستغاثة الأولى. فعّل إذن «الظهور فوق التطبيقات» حتى يبدأ التصوير التلقائي والتتبع الحي (${ltrIso("SOS Live")}) بالكامل والشاشة مقفولة."
    override val powerTriggerSosLiveOverlayTitle = "يُنصح بإذن «الظهور فوق التطبيقات» لتشغيل ${ltrIso("SOS Live")}"
    override val powerTriggerSosLiveOverlayBody = "4 ضغطات باور سترسل رسالة الاستغاثة الأولى (${ltrIso("SMS")}). فعّل إذن «الظهور فوق التطبيقات» لإتاحة التتبع الحي الكامل (${ltrIso("SOS Live")}) والشاشة مقفولة."
    override val powerTriggerNoteTitle = "ملاحظة سريعة"
    override val powerTriggerNoteBody = "اضغط بإيقاع متوسط (حوالي ضغطة كل ثانية) بدلاً من النقرات الخاطفة المتلاحقة حتى تكمل الشاشة كل إطفاء وتشغيل. عطّل اختصار «ضغطتين باور للكاميرا» من إعدادات الهاتف لو كان مفعّلًا حتى لا يقاطع الـ 4 ضغطات. الميزة تستخدم خدمة خفيفة جدًا ولا تعمل عند الإيقاف."
}

private fun ltrIso(token: String): String = "\u2066$token\u2069"

fun stringsFor(language: AppLanguage): AceStrings =
    if (language == AppLanguage.ARABIC) ArabicStrings else EnglishStrings

val LocalAceStrings = staticCompositionLocalOf<AceStrings> { EnglishStrings }
