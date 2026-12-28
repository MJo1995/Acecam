package com.acecam.app.ui.screens.settings

import android.content.Context
import android.telephony.TelephonyManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.acecam.app.service.PowerButtonTriggerMode
import com.acecam.app.sos.CountryDialCode
import com.acecam.app.sos.CountryDialCodes
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.sos.SosLocationSnapshot
import com.acecam.app.sos.SosMessageBuilder
import com.acecam.app.sos.SosPhoneFormatter
import com.acecam.app.sos.WhatsAppVariant
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

private enum class PhoneFieldTarget {
    PRIMARY,
    SECONDARY
}

private enum class SosTab {
    CONTACTS,
    CHANNELS,
    TEST
}

@Composable
internal fun SosSettingsSubPage(
    state: SettingsUiState,
    actions: SettingsActions,
    onBack: () -> Unit
) {
    val s = LocalAceStrings.current
    val context = LocalContext.current
    val isArabic = state.language == AppLanguage.ARABIC
    val sosConfig = state.sosConfig
    val status = state.systemStatus

    var activeTab by remember { mutableStateOf(SosTab.CONTACTS) }

    val fallbackCountry = remember(context) {
        val networkIso = runCatching {
            (context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager)?.networkCountryIso
        }.getOrNull()
        CountryDialCodes.defaultCountry(networkCountryIso = networkIso)
    }

    val initialPrimarySplit = remember(sosConfig.emergencyPhone, fallbackCountry) {
        CountryDialCodes.splitPhone(sosConfig.emergencyPhone, fallbackCountry)
    }
    val initialSecondarySplit = remember(sosConfig.secondaryEmergencyPhone, fallbackCountry) {
        CountryDialCodes.splitPhone(sosConfig.secondaryEmergencyPhone, fallbackCountry)
    }

    // Local draft state saved explicitly via Save button (prevents DataStore typing race!)
    var selectedCountry by remember(sosConfig.emergencyPhone) { mutableStateOf(initialPrimarySplit.first) }
    var localPhoneDraft by remember(sosConfig.emergencyPhone) { mutableStateOf(initialPrimarySplit.second) }

    var selectedSecondaryCountry by remember(sosConfig.secondaryEmergencyPhone) {
        mutableStateOf(initialSecondarySplit.first)
    }
    var localSecondaryPhoneDraft by remember(sosConfig.secondaryEmergencyPhone) {
        mutableStateOf(initialSecondarySplit.second)
    }

    var messageDraft by remember(sosConfig.sosMessage) {
        mutableStateOf(sosConfig.sosMessage.take(SosMessageBuilder.MAX_CUSTOM_SOS_CHARS))
    }
    var countryPickerTarget by remember { mutableStateOf<PhoneFieldTarget?>(null) }

    val combinedE164 = CountryDialCodes.combineToE164(selectedCountry, localPhoneDraft)
    val hasZeroTwoMistake = selectedCountry.iso == "EG" &&
        SosPhoneFormatter.looksLikeEgyptZeroTwoMistake(localPhoneDraft)
    val effectivePhoneForSave = if (localPhoneDraft.isBlank()) "" else combinedE164.ifEmpty { localPhoneDraft.trim() }

    val combinedSecondaryE164 = CountryDialCodes.combineToE164(selectedSecondaryCountry, localSecondaryPhoneDraft)
    val hasSecondaryZeroTwoMistake = selectedSecondaryCountry.iso == "EG" &&
        SosPhoneFormatter.looksLikeEgyptZeroTwoMistake(localSecondaryPhoneDraft)
    val effectiveSecondaryForSave = if (localSecondaryPhoneDraft.isBlank()) {
        ""
    } else {
        combinedSecondaryE164.ifEmpty { localSecondaryPhoneDraft.trim() }
    }
    val isDuplicateSecondary = combinedSecondaryE164.isNotEmpty() && combinedSecondaryE164 == combinedE164

    val primaryValidOrEmpty = localPhoneDraft.isBlank() || (!hasZeroTwoMistake && combinedE164.isNotEmpty())
    val secondaryValidOrEmpty = localSecondaryPhoneDraft.isBlank() ||
        (!hasSecondaryZeroTwoMistake && combinedSecondaryE164.isNotEmpty())

    val isDirty = effectivePhoneForSave != sosConfig.emergencyPhone ||
        effectiveSecondaryForSave != sosConfig.secondaryEmergencyPhone ||
        messageDraft.trim().take(SosMessageBuilder.MAX_CUSTOM_SOS_CHARS) != sosConfig.sosMessage
    val canSave = isDirty && primaryValidOrEmpty && secondaryValidOrEmpty
    val hasSavedContact = sosConfig.resolvedEmergencyPhones().isNotEmpty()

    countryPickerTarget?.let { target ->
        CountryCodePickerDialog(
            selectedCountry = if (target == PhoneFieldTarget.PRIMARY) selectedCountry else selectedSecondaryCountry,
            isArabic = isArabic,
            onSelect = { chosen ->
                if (target == PhoneFieldTarget.PRIMARY) {
                    selectedCountry = chosen
                } else {
                    selectedSecondaryCountry = chosen
                }
                countryPickerTarget = null
            },
            onDismiss = { countryPickerTarget = null }
        )
    }

    SubPageContainer(
        title = s.settingsHubSosTitle,
        onBack = onBack
    ) {
        // 3 compact single-line horizontal tabs (fits 360dp cleanly without wrapping)
        SosTabSelector(
            activeTab = activeTab,
            contactsLabel = s.sosTabContacts,
            channelsLabel = s.sosTabChannels,
            testLabel = s.sosTabTest,
            onSelectTab = { activeTab = it }
        )

        when (activeTab) {
            SosTab.CONTACTS -> {
                // Tab 1: International Emergency Contacts (Primary + Optional Secondary) & SOS Message
                SettingsCard(title = s.sosContactsCardTitle) {
                    SettingLabel(
                        title = s.sosPhoneLabel,
                        subtitle = s.sosPhoneEgyptHelper
                    )

                    // Always LTR for country code + digits so numbers never visually reverse in Arabic RTL
                    PhoneDialInputRow(
                        selectedCountry = selectedCountry,
                        localDraft = localPhoneDraft,
                        onPickCountry = { countryPickerTarget = PhoneFieldTarget.PRIMARY },
                        onValueChange = { typed ->
                            val trimmed = typed.trim()
                            if (trimmed.startsWith("+") || (trimmed.startsWith("00") && trimmed.length > 4)) {
                                val (detected, remainder) = CountryDialCodes.splitPhone(trimmed, selectedCountry)
                                selectedCountry = detected
                                localPhoneDraft = remainder
                            } else {
                                localPhoneDraft = typed
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    when {
                        hasZeroTwoMistake -> {
                            Text(
                                text = s.sosPhoneZeroTwoWarning,
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.AmberFlash
                            )
                        }
                        combinedE164.isNotEmpty() -> {
                            Text(
                                text = "✓ ${s.sosPhoneReadyPreview(combinedE164)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.SuccessGreen
                            )
                        }
                        localPhoneDraft.isNotBlank() -> {
                            Text(
                                text = s.sosPhoneInvalidHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.AmberFlash
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    SettingLabel(
                        title = s.sosSecondaryPhoneLabel,
                        subtitle = s.sosSecondaryPhoneSubtitle
                    )

                    PhoneDialInputRow(
                        selectedCountry = selectedSecondaryCountry,
                        localDraft = localSecondaryPhoneDraft,
                        onPickCountry = { countryPickerTarget = PhoneFieldTarget.SECONDARY },
                        onValueChange = { typed ->
                            val trimmed = typed.trim()
                            if (trimmed.startsWith("+") || (trimmed.startsWith("00") && trimmed.length > 4)) {
                                val (detected, remainder) = CountryDialCodes.splitPhone(trimmed, selectedSecondaryCountry)
                                selectedSecondaryCountry = detected
                                localSecondaryPhoneDraft = remainder
                            } else {
                                localSecondaryPhoneDraft = typed
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    when {
                        hasSecondaryZeroTwoMistake -> {
                            Text(
                                text = s.sosPhoneZeroTwoWarning,
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.AmberFlash
                            )
                        }
                        isDuplicateSecondary -> {
                            Text(
                                text = s.sosSecondaryPhoneDuplicateHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.AmberFlash
                            )
                        }
                        combinedSecondaryE164.isNotEmpty() -> {
                            Text(
                                text = "✓ ${s.sosPhoneReadyPreview(combinedSecondaryE164)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.SuccessGreen
                            )
                        }
                        localSecondaryPhoneDraft.isNotBlank() -> {
                            Text(
                                text = s.sosPhoneInvalidHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.AmberFlash
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    SettingLabel(title = s.sosMessageLabel)
                    LightTextField(
                        value = messageDraft,
                        onValueChange = { typed ->
                            messageDraft = typed.take(SosMessageBuilder.MAX_CUSTOM_SOS_CHARS)
                        },
                        placeholder = s.sosMessagePlaceholder,
                        singleLine = false,
                        keyboardType = KeyboardType.Text
                    )

                    val previewSms1 = SosMessageBuilder.buildSmsPrimaryMessage(
                        customText = messageDraft,
                        isArabic = isArabic,
                        locationOffHint = false
                    )
                    val displayedCharCount = if (messageDraft.isEmpty()) previewSms1.length else messageDraft.length
                    val isAtCharLimit = messageDraft.length >= SosMessageBuilder.MAX_CUSTOM_SOS_CHARS

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isAtCharLimit) {
                            s.sosMessageCounterLimit(displayedCharCount, SosMessageBuilder.MAX_CUSTOM_SOS_CHARS)
                        } else {
                            s.sosMessageCounterOk(displayedCharCount, SosMessageBuilder.MAX_CUSTOM_SOS_CHARS)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isAtCharLimit) AceColors.AmberFlash else AceColors.SuccessGreen
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = AceColors.Background,
                        border = BorderStroke(1.dp, AceColors.Border)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = s.sosPreviewHeader,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = AceColors.TextMuted
                            )
                            SmsPreviewBubble(
                                label = s.sosPreviewSms1Label,
                                body = previewSms1
                            )
                            if (sosConfig.includeGps) {
                                val sampleLocation = remember {
                                    SosLocationSnapshot(30.04442, 31.23571, 10f, 1_000L)
                                }
                                SmsPreviewBubble(
                                    label = s.sosPreviewSms2Label,
                                    body = SosMessageBuilder.buildSmsLocationInstructionMessage(
                                        location = sampleLocation,
                                        isArabic = isArabic
                                    )
                                )
                                if (sosConfig.smsIncludeMapLink) {
                                    SmsPreviewBubble(
                                        label = s.sosPreviewSms3Label,
                                        body = SosMessageBuilder.buildSmsMapLinkMessage(
                                            sampleLocation.latitude,
                                            sampleLocation.longitude
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val showSavedState = !isDirty && hasSavedContact
                    Button(
                        onClick = {
                            actions.onSaveEmergencyContact(
                                effectivePhoneForSave,
                                effectiveSecondaryForSave,
                                messageDraft.take(SosMessageBuilder.MAX_CUSTOM_SOS_CHARS)
                            )
                        },
                        enabled = canSave,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AceColors.TextPrimary,
                            contentColor = AceColors.Background,
                            disabledContainerColor = AceColors.SurfaceElevated,
                            disabledContentColor = if (showSavedState) AceColors.SuccessGreen else AceColors.TextMuted
                        )
                    ) {
                        Text(if (showSavedState) s.sosSavedContactButton else s.sosSaveContactButton)
                    }
                }
            }

            SosTab.CHANNELS -> {
                // Tab 2: Channels & Safety Controls
                SettingsCard(title = s.sosSectionTitle) {
                    if (!sosConfig.whatsAppEnabled && !sosConfig.autoSmsEnabled) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = AceColors.Background,
                            border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = s.sosNoChannelWarning,
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.AmberFlash,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Priority #1: Auto SMS Master Toggle
                    StatusHeaderRow(
                        title = s.sosAutoSmsLabel,
                        badge = if (status.hasSmsPermission) s.permGrantedBadge else s.permMissingBadge,
                        badgeColor = if (status.hasSmsPermission) AceColors.SuccessGreen else AceColors.AmberFlash
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = s.sosAutoSmsSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OptionRow(
                        options = listOf(
                            Triple(s.toggleOn, sosConfig.autoSmsEnabled, true),
                            Triple(s.toggleOff, !sosConfig.autoSmsEnabled, true)
                        ),
                        onSelectIndex = { actions.onSetAutoSmsEnabled(it == 0) }
                    )

                    if (sosConfig.autoSmsEnabled) {
                        if (!status.hasSmsPermission) {
                            Spacer(modifier = Modifier.height(8.dp))
                            AmberActionButton(label = s.sosSmsAllowButton, onClick = actions.onRequestSmsPermission)
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = actions.onOpenAppSettings,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AceColors.Border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextSecondary)
                            ) {
                                Text(s.permOpenRestrictedSettings)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = s.sosSmsRestrictedHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = AceColors.TextMuted,
                                lineHeight = 17.sp
                            )
                        }

                        // Dual-SIM without default SMS SIM warning (zero extra permissions)
                        if (status.isDualSimWithoutDefaultSmsSim) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = AceColors.Background,
                                border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = s.sosDualSimWarning,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AceColors.AmberFlash,
                                        lineHeight = 18.sp
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    AmberActionButton(
                                        label = s.sosOpenSimSettingsButton,
                                        onClick = actions.onOpenSimSettings
                                    )
                                }
                            }
                        }

                        // Anti-Filter SMS Location Format
                        Spacer(modifier = Modifier.height(14.dp))
                        SettingLabel(
                            title = s.sosSmsMapLinkLabel,
                            subtitle = s.sosSmsMapLinkSubtitle
                        )
                        OptionRow(
                            options = listOf(
                                Triple(s.sosSmsModeCoordsOnly, !sosConfig.smsIncludeMapLink, true),
                                Triple(s.sosSmsModeTwoStep, sosConfig.smsIncludeMapLink, true)
                            ),
                            onSelectIndex = { actions.onSetSmsIncludeMapLink(it == 1) }
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        SettingLabel(
                            title = s.sosLiveLabel,
                            subtitle = s.sosLiveSubtitle
                        )
                        OptionRow(
                            options = listOf(
                                Triple(s.sosLiveOptionOff, sosConfig.sosLiveDuration == SosLiveDuration.OFF, true),
                                Triple(s.sosLiveOption15, sosConfig.sosLiveDuration == SosLiveDuration.MIN_15, true),
                                Triple(s.sosLiveOption30, sosConfig.sosLiveDuration == SosLiveDuration.MIN_30, true)
                            ),
                            onSelectIndex = {
                                val chosen = listOf(
                                    SosLiveDuration.OFF,
                                    SosLiveDuration.MIN_15,
                                    SosLiveDuration.MIN_30
                                )[it]
                                actions.onSelectSosLiveDuration(chosen)
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OptionRow(
                            options = listOf(
                                Triple(s.sosLiveOption60, sosConfig.sosLiveDuration == SosLiveDuration.HOUR_1, true),
                                Triple(s.sosLiveOption480, sosConfig.sosLiveDuration == SosLiveDuration.HOURS_8, true)
                            ),
                            onSelectIndex = {
                                val chosen = listOf(
                                    SosLiveDuration.HOUR_1,
                                    SosLiveDuration.HOURS_8
                                )[it]
                                actions.onSelectSosLiveDuration(chosen)
                            }
                        )

                        if (!sosConfig.autoRecordOnSos &&
                            sosConfig.sosLiveDuration != SosLiveDuration.OFF &&
                            state.powerButtonTriggerMode == PowerButtonTriggerMode.SOS &&
                            !status.hasOverlayPermission
                        ) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = AceColors.Background,
                                border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = s.powerTriggerSosLiveOverlayTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = AceColors.AmberFlash
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = s.powerTriggerSosLiveOverlayBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AceColors.TextMuted,
                                        lineHeight = 18.sp
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    AmberActionButton(
                                        label = s.powerTriggerOverlayButton,
                                        onClick = actions.onOpenOverlaySettings
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // High-Accuracy Offline GPS (≤ 20m)
                    StatusHeaderRow(
                        title = s.sosIncludeGpsLabel,
                        badge = if (status.hasLocationPermission) s.permGrantedBadge else s.permMissingBadge,
                        badgeColor = if (status.hasLocationPermission) AceColors.SuccessGreen else AceColors.AmberFlash
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = s.sosIncludeGpsSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OptionRow(
                        options = listOf(
                            Triple(s.toggleOn, sosConfig.includeGps, true),
                            Triple(s.toggleOff, !sosConfig.includeGps, true)
                        ),
                        onSelectIndex = { actions.onSetIncludeGps(it == 0) }
                    )
                    if (sosConfig.includeGps && !status.hasLocationPermission) {
                        Spacer(modifier = Modifier.height(8.dp))
                        AmberActionButton(label = s.sosGpsAllowButton, onClick = actions.onRequestLocationPermission)
                    } else if (sosConfig.includeGps && !status.isLocationServiceEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        AmberActionButton(label = s.permOpenLocationToggle, onClick = actions.onOpenLocationSettings)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Optional WhatsApp Master Toggle
                    SettingLabel(
                        title = s.sosWhatsAppEnableLabel,
                        subtitle = s.sosWhatsAppEnableSubtitle
                    )
                    OptionRow(
                        options = listOf(
                            Triple(s.toggleOn, sosConfig.whatsAppEnabled, true),
                            Triple(s.toggleOff, !sosConfig.whatsAppEnabled, true)
                        ),
                        onSelectIndex = { actions.onSetWhatsAppEnabled(it == 0) }
                    )

                    if (sosConfig.whatsAppEnabled) {
                        Spacer(modifier = Modifier.height(12.dp))
                        SettingLabel(title = s.sosWhatsAppLabel)
                        OptionRow(
                            options = WhatsAppVariant.entries.map { variant ->
                                Triple(variant.label, sosConfig.whatsAppVariant == variant, true)
                            },
                            onSelectIndex = { actions.onSelectWhatsAppVariant(WhatsAppVariant.entries[it]) }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Optional Local-Only Auto-Record Video on SOS
                    SettingLabel(
                        title = s.sosAutoRecordLabel,
                        subtitle = s.sosAutoRecordSubtitle
                    )
                    OptionRow(
                        options = listOf(
                            Triple(s.toggleOn, sosConfig.autoRecordOnSos, true),
                            Triple(s.toggleOff, !sosConfig.autoRecordOnSos, true)
                        ),
                        onSelectIndex = { actions.onSetAutoRecordOnSos(it == 0) }
                    )

                    if (sosConfig.autoRecordOnSos &&
                        state.powerButtonTriggerMode == PowerButtonTriggerMode.SOS
                    ) {
                        Spacer(modifier = Modifier.height(10.dp))
                        if (!status.hasOverlayPermission) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = AceColors.Background,
                                border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = s.powerTriggerSosAutoRecordTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = AceColors.AmberFlash
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = s.powerTriggerSosAutoRecordBodyNeedsOverlay,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AceColors.TextMuted,
                                        lineHeight = 18.sp
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    AmberActionButton(
                                        label = s.powerTriggerOverlayButton,
                                        onClick = actions.onOpenOverlaySettings
                                    )
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = AceColors.Background,
                                border = BorderStroke(1.dp, AceColors.Border)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = s.powerTriggerSosAutoRecordTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = AceColors.TextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = s.powerTriggerSosAutoRecordBodyGranted,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AceColors.TextMuted,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 5-Second Cancel Countdown
                    SettingLabel(
                        title = s.sosCountdownToggleLabel,
                        subtitle = s.sosCountdownToggleSubtitle
                    )
                    OptionRow(
                        options = listOf(
                            Triple(s.toggleOn, sosConfig.countdownEnabled, true),
                            Triple(s.toggleOff, !sosConfig.countdownEnabled, true)
                        ),
                        onSelectIndex = { actions.onSetSosCountdownEnabled(it == 0) }
                    )
                }
            }

            SosTab.TEST -> {
                // Tab 3: SOS Widget, Real SMS Delivery Test & Safe Vibration Test
                SettingsCard(title = s.sosWidgetLabel) {
                    StatusHeaderRow(
                        title = s.sosWidgetLabel,
                        badge = if (status.hasSosPinnedWidget) s.widgetAdded else s.widgetNotAdded,
                        badgeColor = if (status.hasSosPinnedWidget) AceColors.SuccessGreen else AceColors.AmberFlash
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = s.sosWidgetSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (status.hasSosPinnedWidget) {
                        OutlinedButton(
                            onClick = actions.onPinSosWidget,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AceColors.Border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
                        ) {
                            Text(s.sosWidgetAddAnotherButton)
                        }
                    } else {
                        AmberActionButton(label = s.sosWidgetAddButton, onClick = actions.onPinSosWidget)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Real SMS Delivery Diagnostic Test
                    OutlinedButton(
                        onClick = { actions.onTestRealSms(effectivePhoneForSave, effectiveSecondaryForSave) },
                        enabled = !state.isTestingRealSms,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AceColors.TextPrimary.copy(alpha = 0.35f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
                    ) {
                        Text(if (state.isTestingRealSms) s.sosTestRealSmsSending else s.sosTestRealSmsButton)
                    }

                    state.smsTestFeedback?.let { (ok, feedbackText) ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = feedbackText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) AceColors.SuccessGreen else AceColors.AmberFlash,
                            lineHeight = 18.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = actions.onRunSosSafeTest,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AceColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextSecondary)
                    ) {
                        Text(s.sosTestSafeButton)
                    }
                }
            }
        }
    }
}

@Composable
private fun SosTabSelector(
    activeTab: SosTab,
    contactsLabel: String,
    channelsLabel: String,
    testLabel: String,
    onSelectTab: (SosTab) -> Unit
) {
    val tabs = listOf(
        SosTab.CONTACTS to contactsLabel,
        SosTab.CHANNELS to channelsLabel,
        SosTab.TEST to testLabel
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = AceColors.Surface,
        border = BorderStroke(1.dp, AceColors.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEach { (tab, label) ->
                val selected = activeTab == tab
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AceColors.SurfaceElevated else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (selected) AceColors.TextPrimary.copy(alpha = 0.35f) else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) AceColors.TextPrimary else AceColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneDialInputRow(
    selectedCountry: CountryDialCode,
    localDraft: String,
    onPickCountry: () -> Unit,
    onValueChange: (String) -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(AceColors.Background)
                    .border(1.dp, AceColors.Border, RoundedCornerShape(12.dp))
                    .clickable(onClick = onPickCountry)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "${selectedCountry.flag} +${selectedCountry.dialCode} ▾",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    color = AceColors.TextPrimary
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                LightTextField(
                    value = localDraft,
                    onValueChange = onValueChange,
                    placeholder = selectedCountry.exampleLocal,
                    singleLine = true,
                    keyboardType = KeyboardType.Phone
                )
            }
        }
    }
}

@Composable
private fun SmsPreviewBubble(
    label: String,
    body: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = AceColors.Surface,
        border = BorderStroke(1.dp, AceColors.Border.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = AceColors.SuccessGreen
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = AceColors.TextPrimary,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun CountryCodePickerDialog(
    selectedCountry: CountryDialCode,
    isArabic: Boolean,
    onSelect: (CountryDialCode) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAceStrings.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) { CountryDialCodes.search(query) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = AceColors.Surface,
            border = BorderStroke(1.dp, AceColors.Border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = s.sosCountryPickerTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = AceColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                LightTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = s.sosCountrySearchPlaceholder,
                    singleLine = true,
                    keyboardType = KeyboardType.Text
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(filtered, key = { it.iso }) { country ->
                        val isSelected = country.iso == selectedCountry.iso
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) AceColors.SurfaceElevated else AceColors.Surface
                                )
                                .clickable { onSelect(country) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = country.flag,
                                fontSize = 18.sp
                            )
                            Text(
                                text = if (isArabic) country.nameAr else country.nameEn,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = AceColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "+${country.dialCode}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSelected) AceColors.SuccessGreen else AceColors.TextSecondary
                            )
                        }
                        HorizontalDivider(color = AceColors.Border.copy(alpha = 0.4f))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(s.cancel, color = AceColors.TextSecondary)
                    }
                }
            }
        }
    }
}
