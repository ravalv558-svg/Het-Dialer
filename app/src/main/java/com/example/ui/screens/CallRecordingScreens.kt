package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ContactItem
import com.example.telecom.AutoCleanupPolicy
import com.example.telecom.AutoRecordingRule
import com.example.telecom.CallRecordingAudioFormat
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallRecordingQuality
import com.example.telecom.CallRecordingSessionState
import com.example.telecom.CallRecordingStorageLocation
import com.example.telecom.RecordingAvailabilityLevel
import com.example.telecom.RecordingDiagnosticCode
import com.example.telecom.SavedCallRecording
import com.example.ui.theme.ColorOsGreen
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsWhite
import kotlinx.coroutines.launch

/**
 * Full OPPO ColorOS 16 Call Recording Settings & Recording Library Screen.
 * Replaces the old informational restriction popup with:
 * 1. Clear ON/OFF Call Recording toggle.
 * 2. Live Device & Android 17 Capability Status card (Motorola G57 Power / CAPTURE_AUDIO_OUTPUT / RECORD_AUDIO).
 * 3. Participant Notification & Speakerphone Acoustic Coupling settings.
 * 4. Recording Audio Quality & Storage Location settings.
 * 5. Saved Call Recordings Library with real MediaPlayer playback, Rename, Share, and Delete.
 */
@Composable
fun CallRecordingSettingsScreen(
    onBack: () -> Unit,
    contacts: List<ContactItem> = emptyList(),
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        CallRecordingManager.initializeAsync(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            CallRecordingManager.stopPlayback()
        }
    }

    val sessionState by CallRecordingManager.sessionState.collectAsState()
    var capabilityRefreshTick by remember { mutableIntStateOf(0) }

    var capabilityReport by remember {
        mutableStateOf(CallRecordingManager.inspectDeviceCapabilitiesFastSnapshot(context))
    }

    LaunchedEffect(
        sessionState.isFeatureEnabled,
        sessionState.selectedStorage,
        sessionState.savedRecordings.size,
        sessionState.totalStorageUsedBytes,
        sessionState.lastDiagnosticCode,
        sessionState.lastErrorOrRestrictionMessage,
        capabilityRefreshTick
    ) {
        capabilityReport = CallRecordingManager.inspectDeviceCapabilitiesAsync(context)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        capabilityRefreshTick++
    }

    var showFormatDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showStorageDialog by remember { mutableStateOf(false) }
    var showCleanupDialog by remember { mutableStateOf(false) }
    var showAutoContactsDialog by remember { mutableStateOf(false) }
    var cleanupFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var recordingToRename by remember { mutableStateOf<SavedCallRecording?>(null) }
    var recordingToDelete by remember { mutableStateOf<SavedCallRecording?>(null) }

    val pageBg = MaterialTheme.colorScheme.surfaceVariant
    val cardBg = MaterialTheme.colorScheme.surface
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("call_recording_settings_screen")
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("call_recording_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = textPrimary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Call recording",
                color = textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("call_recording_settings_list"),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 1: Master Call Recording ON/OFF Toggle
            item(key = "card_master_toggle") {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val nextEnabled = !sessionState.isFeatureEnabled
                                coroutineScope.launch {
                                    CallRecordingManager.setFeatureEnabledAsync(context, nextEnabled)
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable call recording",
                                color = textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = if (sessionState.isFeatureEnabled) {
                                    "ON · Manual and automatic call recording via supported Android APIs"
                                } else {
                                    "OFF · Manual and automatic call recording are disabled"
                                },
                                color = textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = sessionState.isFeatureEnabled,
                            onCheckedChange = { enabled ->
                                coroutineScope.launch {
                                    CallRecordingManager.setFeatureEnabledAsync(context, enabled)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ColorOsWhite,
                                checkedTrackColor = ColorOsGreen
                            ),
                            modifier = Modifier.testTag("call_recording_master_toggle")
                        )
                    }
                }
            }

            // Card 1B: Automatic Call Recording Rules
            item(key = "card_auto_call_recording") {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_recording_auto_card")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = sessionState.isFeatureEnabled) {
                                    val nextAuto = !sessionState.autoRecordEnabled
                                    coroutineScope.launch {
                                        CallRecordingManager.setAutoRecordEnabledAsync(context, nextAuto)
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Automatic recording prompt",
                                    color = textPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (sessionState.autoRecordEnabled) {
                                        "ON · ${sessionState.autoRecordRule.label} · Prompts for your confirmation when a call connects"
                                    } else {
                                        "OFF · Tap Record manually during active calls"
                                    },
                                    color = textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = sessionState.autoRecordEnabled,
                                enabled = sessionState.isFeatureEnabled,
                                onCheckedChange = { enabled ->
                                    coroutineScope.launch {
                                        CallRecordingManager.setAutoRecordEnabledAsync(context, enabled)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ColorOsWhite,
                                    checkedTrackColor = ColorOsGreen
                                ),
                                modifier = Modifier.testTag("call_recording_auto_toggle")
                            )
                        }

                        if (sessionState.autoRecordEnabled) {
                            HorizontalDivider(
                                color = dividerColor,
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(horizontal = 18.dp)
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                AutoRecordingRule.entries.forEach { rule ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(enabled = sessionState.isFeatureEnabled) {
                                                coroutineScope.launch {
                                                    CallRecordingManager.setAutoRecordRuleAsync(context, rule)
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 8.dp)
                                            .testTag("auto_record_rule_${rule.id}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = sessionState.autoRecordRule == rule,
                                            enabled = sessionState.isFeatureEnabled,
                                            onClick = {
                                                coroutineScope.launch {
                                                    CallRecordingManager.setAutoRecordRuleAsync(context, rule)
                                                }
                                            },
                                            colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = rule.label,
                                                color = textPrimary,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = rule.description,
                                                color = textSecondary,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp
                                            )
                                        }
                                    }
                                }

                                if (sessionState.autoRecordRule == AutoRecordingRule.SELECTED_CONTACTS) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Selected contacts (${sessionState.autoRecordSelectedContacts.size})",
                                            color = textPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        TextButton(
                                            onClick = { showAutoContactsDialog = true },
                                            modifier = Modifier.testTag("auto_record_manage_contacts_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = "Add contact",
                                                tint = ColorOsGreen,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Add contact",
                                                color = ColorOsGreen,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    if (sessionState.autoRecordSelectedContacts.isEmpty()) {
                                        Text(
                                            text = "No contacts selected yet. Add contacts or phone numbers to auto-record.",
                                            color = textSecondary,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                        )
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            sessionState.autoRecordSelectedContacts.forEach { contactRule ->
                                                Surface(
                                                    color = pageBg,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = contactRule.displayName,
                                                                color = textPrimary,
                                                                fontSize = 13.5.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            if (contactRule.phoneNumber != contactRule.displayName) {
                                                                Text(
                                                                    text = contactRule.phoneNumber,
                                                                    color = textSecondary,
                                                                    fontSize = 11.5.sp
                                                                )
                                                            }
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                coroutineScope.launch {
                                                                    CallRecordingManager.removeAutoRecordContactAsync(
                                                                        context,
                                                                        contactRule.id
                                                                    )
                                                                }
                                                            },
                                                            modifier = Modifier
                                                                .size(32.dp)
                                                                .testTag("auto_record_remove_contact_${contactRule.id}")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Filled.Close,
                                                                contentDescription = "Remove ${contactRule.displayName}",
                                                                tint = textSecondary,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Card 2: Actual Device & Android 17 Capability Status
            item(key = "card_capability_status") {
                val badgeColor = when (capabilityReport.availabilityLevel) {
                    RecordingAvailabilityLevel.OEM_PRIVILEGED_TWO_WAY -> ColorOsGreen
                    RecordingAvailabilityLevel.ACOUSTIC_VOICE_COMMUNICATION_SUPPORTED -> Color(0xFFD97706)
                    RecordingAvailabilityLevel.PERMISSION_REQUIRED -> ColorOsRed
                    RecordingAvailabilityLevel.DISABLED_IN_SETTINGS -> textSecondary
                }

                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_recording_capability_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Device & Android Capability",
                                color = textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                color = badgeColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = capabilityReport.statusBadgeText,
                                    color = badgeColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = capabilityReport.statusHeadline,
                            color = textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Text(
                            text = capabilityReport.technicalExplanation,
                            color = textSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )

                        HorizontalDivider(color = dividerColor, thickness = 0.5.dp)

                        // Capability matrix rows
                        CapabilityCheckRow(
                            label = "Target Device / OS",
                            value = "${capabilityReport.deviceManufacturer} ${capabilityReport.deviceModel} · Android ${capabilityReport.androidRelease} (API ${capabilityReport.sdkInt})",
                            isOk = true,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        CapabilityCheckRow(
                            label = "Microphone Permission (RECORD_AUDIO)",
                            value = if (capabilityReport.hasRecordAudioPermission) "Granted" else "Not granted",
                            isOk = capabilityReport.hasRecordAudioPermission,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        CapabilityCheckRow(
                            label = "Phone State Permission (READ_PHONE_STATE)",
                            value = if (capabilityReport.hasReadPhoneStatePermission) "Granted" else "Not granted",
                            isOk = capabilityReport.hasReadPhoneStatePermission,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        CapabilityCheckRow(
                            label = "Default Phone App Role (ROLE_DIALER)",
                            value = if (capabilityReport.isDefaultDialer) "Active" else "Not default (InCallService requires role)",
                            isOk = capabilityReport.isDefaultDialer,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        CapabilityCheckRow(
                            label = "Two-Way Line Capture (CAPTURE_AUDIO_OUTPUT)",
                            value = if (capabilityReport.hasCaptureAudioOutputPrivilege) {
                                "Granted (System / OEM app)"
                            } else {
                                "Unavailable (Restricted by Android ${capabilityReport.androidRelease} · Mic fallback)"
                            },
                            isOk = capabilityReport.hasCaptureAudioOutputPrivilege,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        CapabilityCheckRow(
                            label = "Microphone AppOps / Privacy",
                            value = if (capabilityReport.appOpsRecordAudioAllowed) {
                                "Allowed (${capabilityReport.currentAudioModeLabel}${if (capabilityReport.isMicrophoneMuted) " · Mic Muted" else ""})"
                            } else {
                                "Blocked by Android AppOps / Privacy toggle"
                            },
                            isOk = capabilityReport.appOpsRecordAudioAllowed && !capabilityReport.isMicrophoneMuted,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        if (capabilityReport.lastSessionDiagnosticCode != RecordingDiagnosticCode.READY) {
                            CapabilityCheckRow(
                                label = "Last Recording Diagnostic",
                                value = capabilityReport.lastSessionDiagnosticCode.shortLabel,
                                isOk = !capabilityReport.lastSessionDiagnosticCode.isFailure,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary
                            )
                        }

                        if (capabilityReport.oemRestrictionSummary.isNotBlank()) {
                            Surface(
                                color = pageBg,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = capabilityReport.oemRestrictionSummary,
                                    color = textSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (!capabilityReport.hasRecordAudioPermission) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ColorOsGreen),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("call_recording_grant_mic_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Mic,
                                    contentDescription = null,
                                    tint = ColorOsWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Grant Microphone Permission",
                                    color = ColorOsWhite,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Card 3: Participant Notice, Required Consent Confirmation & Acoustic Routing
            item(key = "card_consent_and_routing") {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Row 1: Audible recording announcement (Default ON for transparency)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = sessionState.isFeatureEnabled) {
                                    val nextAnnounce = !sessionState.announceConsentEnabled
                                    coroutineScope.launch {
                                        CallRecordingManager.setAnnounceConsentEnabledAsync(context, nextAnnounce)
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Audible recording announcement",
                                    color = textPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Normal
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (sessionState.announceConsentEnabled) {
                                        "ON · Plays a clear audible notice before recording starts so participants know the call is recorded."
                                    } else {
                                        "OFF · You must verbally inform all call participants and obtain consent before recording."
                                    },
                                    color = textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = sessionState.announceConsentEnabled,
                                enabled = sessionState.isFeatureEnabled,
                                onCheckedChange = { announceOn ->
                                    coroutineScope.launch {
                                        CallRecordingManager.setAnnounceConsentEnabledAsync(
                                            context,
                                            announceOn
                                        )
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ColorOsWhite,
                                    checkedTrackColor = ColorOsGreen
                                ),
                                modifier = Modifier.testTag("call_recording_announce_consent_toggle")
                            )
                        }

                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )

                        // Row 2: Pre-recording consent confirmation (Always ON — non-bypassable)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("call_recording_consent_required_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pre-recording consent confirmation",
                                    color = textPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Normal
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Always asks you to confirm before starting call recording and displays an active Recording indicator throughout.",
                                    color = textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Surface(
                                color = ColorOsGreen.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "Always ON",
                                    color = ColorOsGreen,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )

                        // Row 3: Auto-enable Speakerphone
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = sessionState.isFeatureEnabled) {
                                    val nextSpeaker = !sessionState.autoSpeakerForAcousticCapture
                                    coroutineScope.launch {
                                        CallRecordingManager.setAutoSpeakerEnabledAsync(context, nextSpeaker)
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-enable Speakerphone for acoustic capture",
                                    color = textPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Normal
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Keep OFF to use earpiece or headset audio, or turn ON to route call audio to Speakerphone for acoustic capture.",
                                    color = textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = sessionState.autoSpeakerForAcousticCapture,
                                enabled = sessionState.isFeatureEnabled,
                                onCheckedChange = { speakerOn ->
                                    coroutineScope.launch {
                                        CallRecordingManager.setAutoSpeakerEnabledAsync(context, speakerOn)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ColorOsWhite,
                                    checkedTrackColor = ColorOsGreen
                                )
                            )
                        }
                    }
                }
            }

            // Card 4: Audio Format, Quality, Storage & Automatic Cleanup Settings
            item(key = "card_quality_and_storage") {
                val totalUsedBytes = sessionState.totalStorageUsedBytes
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = sessionState.isFeatureEnabled) {
                                    showFormatDialog = true
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("call_recording_format_row")
                        ) {
                            Text(
                                text = "Audio format",
                                color = textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Normal
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${sessionState.selectedAudioFormat.label} · ${sessionState.selectedAudioFormat.subtitle}",
                                color = textSecondary,
                                fontSize = 12.5.sp
                            )
                        }

                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = sessionState.isFeatureEnabled) {
                                    showQualityDialog = true
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("call_recording_quality_row")
                        ) {
                            Text(
                                text = "Audio quality & bitrate",
                                color = textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Normal
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${sessionState.selectedQuality.label} · ${sessionState.selectedQuality.subtitle}",
                                color = textSecondary,
                                fontSize = 12.5.sp
                            )
                        }

                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = sessionState.isFeatureEnabled) {
                                    showStorageDialog = true
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("call_recording_storage_row")
                        ) {
                            Text(
                                text = "Recording storage location",
                                color = textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Normal
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${sessionState.selectedStorage.label} · Used: ${CallRecordingManager.formatFileSize(totalUsedBytes)} · Free: ${CallRecordingManager.formatFileSize(capabilityReport.freeStorageBytes)}",
                                color = textSecondary,
                                fontSize = 12.5.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = capabilityReport.storageDirectoryPath,
                                color = textSecondary.copy(alpha = 0.8f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = sessionState.isFeatureEnabled) {
                                    showCleanupDialog = true
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("call_recording_cleanup_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Automatic cleanup",
                                    color = textPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Normal
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${sessionState.autoCleanupPolicy.label} · ${sessionState.autoCleanupPolicy.description}",
                                    color = textSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.sp
                                )
                                if (!cleanupFeedbackMessage.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = cleanupFeedbackMessage.orEmpty(),
                                        color = ColorOsGreen,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            if (sessionState.autoCleanupPolicy != AutoCleanupPolicy.NEVER) {
                                TextButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            val removed = CallRecordingManager.applyAutoCleanupAsync(context)
                                            cleanupFeedbackMessage = if (removed > 0) {
                                                "Cleaned up $removed recording(s)."
                                            } else {
                                                "No recordings matched cleanup policy."
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("call_recording_cleanup_run_now_btn")
                                ) {
                                    Text("Clean now", color = ColorOsGreen, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Card 5: Storage Usage & Privacy Security Summary
            item(key = "card_privacy_and_storage_summary") {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_recording_privacy_security_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = ColorOsGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Local Storage Usage & Privacy Protection",
                                color = textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        CapabilityCheckRow(
                            label = "Vault Storage Usage",
                            value = "${capabilityReport.totalRecordingsCount} file(s) · ${CallRecordingManager.formatFileSize(capabilityReport.totalRecordingsSizeBytes)} used · ${CallRecordingManager.formatFileSize(capabilityReport.freeStorageBytes)} free",
                            isOk = true,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                        Text(
                            text = "• Local-only storage in sandboxed internal app storage (files/CallRecordings) with owner-only file permissions and .nomedia protection.\n• Excluded from Android cloud auto-backup and device transfer. Recordings are never uploaded automatically.\n• Transparent consent & active indicator: HET Dialer always asks for confirmation before recording and shows a visible Recording indicator. Always follow local call-recording and participant-consent laws.\n• Device & Android limits: Call recording availability varies by Android version and device manufacturer. If the OS restricts or silences call audio, HET Dialer reports it honestly and discards silent files.",
                            color = textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            // Section Header: Recording Vault
            item(key = "header_recording_library") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("call_recording_vault_section"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recording Vault (${sessionState.savedRecordings.size})",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Verified local audio only",
                        color = textSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            val activeDiagnosticBanner = sessionState.lastErrorOrRestrictionMessage
                ?: sessionState.playbackWarningMessage
            if (!activeDiagnosticBanner.isNullOrBlank()) {
                item(key = "vault_diagnostic_banner") {
                    Surface(
                        color = Color(0xFFFFF7ED),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .testTag("call_recording_diagnostic_banner")
                    ) {
                        Text(
                            text = activeDiagnosticBanner,
                            color = Color(0xFF92400E),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }

            if (sessionState.savedRecordings.isEmpty()) {
                item(key = "empty_recordings_card") {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_recording_empty_library")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = null,
                                tint = textSecondary.copy(alpha = 0.6f),
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "No saved call recordings yet",
                                color = textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "During an active call, tap Record and confirm participant notification. Only genuine, non-empty audio recordings are saved here—fake or 0-byte recordings are never created.",
                                color = textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            } else {
                items(
                    items = sessionState.savedRecordings,
                    key = { it.id }
                ) { recording ->
                    SavedRecordingItemCard(
                        recording = recording,
                        isPlayingThis = sessionState.playingRecordingId == recording.id && sessionState.isPlaybackPlaying,
                        isSelectedForPlayback = sessionState.playingRecordingId == recording.id,
                        playbackPositionMs = sessionState.playbackPositionMs,
                        playbackDurationMs = sessionState.playbackDurationMs,
                        cardBg = cardBg,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onTogglePlay = { CallRecordingManager.togglePlayback(recording) },
                        onStopPlay = { CallRecordingManager.stopPlayback() },
                        onRename = { recordingToRename = recording },
                        onShare = { CallRecordingManager.shareRecording(context, recording) },
                        onDelete = { recordingToDelete = recording }
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Audio Format Picker Dialog
    if (showFormatDialog) {
        AlertDialog(
            onDismissRequest = { showFormatDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Select audio format", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CallRecordingAudioFormat.entries.forEach { format ->
                        val supported = format.isSupported()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = supported) {
                                    coroutineScope.launch {
                                        CallRecordingManager.setAudioFormatAsync(context, format)
                                    }
                                    showFormatDialog = false
                                }
                                .padding(vertical = 8.dp, horizontal = 6.dp)
                                .testTag("call_recording_format_option_${format.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = sessionState.selectedAudioFormat == format,
                                enabled = supported,
                                onClick = {
                                    coroutineScope.launch {
                                        CallRecordingManager.setAudioFormatAsync(context, format)
                                    }
                                    showFormatDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = format.label,
                                    color = if (supported) textPrimary else textSecondary.copy(alpha = 0.6f),
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (supported) format.subtitle else "Requires Android ${format.minApiLevel}+",
                                    color = textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFormatDialog = false }) {
                    Text("Close", color = ColorOsGreen)
                }
            }
        )
    }

    // Audio Quality Picker Dialog
    if (showQualityDialog) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Select audio quality", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CallRecordingQuality.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    coroutineScope.launch {
                                        CallRecordingManager.setRecordingQualityAsync(context, option)
                                    }
                                    showQualityDialog = false
                                }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = sessionState.selectedQuality == option,
                                onClick = {
                                    coroutineScope.launch {
                                        CallRecordingManager.setRecordingQualityAsync(context, option)
                                    }
                                    showQualityDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(option.label, color = textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                Text(option.subtitle, color = textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) {
                    Text("Close", color = ColorOsGreen)
                }
            }
        )
    }

    // Storage Location Picker Dialog
    if (showStorageDialog) {
        AlertDialog(
            onDismissRequest = { showStorageDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Recording storage location", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CallRecordingStorageLocation.entries.forEach { loc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    coroutineScope.launch {
                                        CallRecordingManager.setStorageLocationAsync(context, loc)
                                    }
                                    showStorageDialog = false
                                }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = sessionState.selectedStorage == loc,
                                onClick = {
                                    coroutineScope.launch {
                                        CallRecordingManager.setStorageLocationAsync(context, loc)
                                    }
                                    showStorageDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(loc.label, color = textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                Text(loc.description, color = textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStorageDialog = false }) {
                    Text("Close", color = ColorOsGreen)
                }
            }
        )
    }

    // Automatic Cleanup Policy Picker Dialog
    if (showCleanupDialog) {
        AlertDialog(
            onDismissRequest = { showCleanupDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Automatic cleanup", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoCleanupPolicy.entries.forEach { policy ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    coroutineScope.launch {
                                        CallRecordingManager.setAutoCleanupPolicyAsync(context, policy)
                                    }
                                    cleanupFeedbackMessage = null
                                    showCleanupDialog = false
                                }
                                .padding(vertical = 8.dp, horizontal = 6.dp)
                                .testTag("call_recording_cleanup_option_${policy.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = sessionState.autoCleanupPolicy == policy,
                                onClick = {
                                    coroutineScope.launch {
                                        CallRecordingManager.setAutoCleanupPolicyAsync(context, policy)
                                    }
                                    cleanupFeedbackMessage = null
                                    showCleanupDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(policy.label, color = textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                Text(policy.description, color = textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCleanupDialog = false }) {
                    Text("Close", color = ColorOsGreen)
                }
            }
        )
    }

    // Selected Contacts Picker Dialog for Auto Call Recording
    if (showAutoContactsDialog) {
        var searchQuery by remember { mutableStateOf("") }
        var manualName by remember { mutableStateOf("") }
        var manualNumber by remember { mutableStateOf("") }
        val filteredContacts = remember(contacts, searchQuery) {
            val q = searchQuery.trim().lowercase()
            contacts.filter { contact ->
                val primary = contact.primaryPhone.orEmpty()
                primary.isNotBlank() && (
                    q.isEmpty() ||
                        contact.displayName.lowercase().contains(q) ||
                        primary.lowercase().contains(q)
                    )
            }.take(20)
        }
        RecordingModalDialogOverlay(
            title = "Add contact for auto recording",
            cardBg = cardBg,
            textPrimary = textPrimary,
            onDismiss = { showAutoContactsDialog = false },
            dialogTestTag = "auto_record_contacts_dialog",
            actions = {
                TextButton(onClick = { showAutoContactsDialog = false }) {
                    Text("Done", color = ColorOsGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (contacts.isNotEmpty()) {
                    RecordingDialogTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "Search contacts",
                        placeholder = "Name or phone number",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        fieldBg = pageBg,
                        borderColor = dividerColor
                    )
                    filteredContacts.forEach { contact ->
                        val phone = contact.primaryPhone.orEmpty()
                        val alreadyAdded = sessionState.autoRecordSelectedContacts.any {
                            it.normalizedDigits == CallRecordingManager.normalizePhoneDigits(phone)
                        }
                        Surface(
                            color = pageBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !alreadyAdded) {
                                    coroutineScope.launch {
                                        CallRecordingManager.addAutoRecordContactAsync(
                                            context = context,
                                            displayName = contact.displayName,
                                            phoneNumber = phone
                                        )
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.displayName,
                                        color = textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = phone,
                                        color = textSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                Text(
                                    text = if (alreadyAdded) "Added" else "Add",
                                    color = if (alreadyAdded) textSecondary else ColorOsGreen,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
                }

                Text(
                    text = "Or add a phone number manually",
                    color = textSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                RecordingDialogTextField(
                    value = manualName,
                    onValueChange = { manualName = it },
                    label = "Contact name (optional)",
                    placeholder = "e.g. Office Line",
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    fieldBg = pageBg,
                    borderColor = dividerColor,
                    inputTestTag = "auto_record_manual_name_input"
                )
                RecordingDialogTextField(
                    value = manualNumber,
                    onValueChange = { manualNumber = it },
                    label = "Phone number",
                    placeholder = "e.g. +1 555-0199",
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    fieldBg = pageBg,
                    borderColor = dividerColor,
                    inputTestTag = "auto_record_manual_number_input"
                )
                Button(
                    onClick = {
                        val nameToAdd = manualName
                        val numberToAdd = manualNumber
                        coroutineScope.launch {
                            if (CallRecordingManager.addAutoRecordContactAsync(context, nameToAdd, numberToAdd)) {
                                manualName = ""
                                manualNumber = ""
                            }
                        }
                    },
                    enabled = CallRecordingManager.normalizePhoneDigits(manualNumber).length >= 3,
                    colors = ButtonDefaults.buttonColors(containerColor = ColorOsGreen),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_record_manual_add_btn")
                ) {
                    Text("Add number", color = ColorOsWhite, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    // Rename Recording Dialog
    val targetRename = recordingToRename
    if (targetRename != null) {
        var renameDraft by remember(targetRename) { mutableStateOf(targetRename.title) }
        RecordingModalDialogOverlay(
            title = "Rename recording",
            cardBg = cardBg,
            textPrimary = textPrimary,
            onDismiss = { recordingToRename = null },
            dialogTestTag = "recording_rename_dialog",
            actions = {
                TextButton(onClick = { recordingToRename = null }) {
                    Text("Cancel", color = textSecondary)
                }
                TextButton(
                    onClick = {
                        val idToRename = targetRename.id
                        val updatedTitle = renameDraft
                        recordingToRename = null
                        coroutineScope.launch {
                            CallRecordingManager.renameRecordingAsync(context, idToRename, updatedTitle)
                        }
                    },
                    modifier = Modifier.testTag("recording_rename_save_btn")
                ) {
                    Text("Save", color = ColorOsGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        ) {
            RecordingDialogTextField(
                value = renameDraft,
                onValueChange = { renameDraft = it },
                label = "Recording title",
                placeholder = "Enter recording name",
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                fieldBg = pageBg,
                borderColor = dividerColor,
                inputTestTag = "recording_rename_input"
            )
        }
    }

    // Delete Recording Confirmation Dialog
    val targetDelete = recordingToDelete
    if (targetDelete != null) {
        AlertDialog(
            onDismissRequest = { recordingToDelete = null },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Delete recording?", color = textPrimary) },
            text = {
                Text(
                    text = "Permanently delete \"${targetDelete.title}\" (${CallRecordingManager.formatDurationShort(targetDelete.durationSeconds)}) from device storage?",
                    color = textSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val idToDelete = targetDelete.id
                        recordingToDelete = null
                        coroutineScope.launch {
                            CallRecordingManager.deleteRecordingAsync(context, idToDelete)
                        }
                    },
                    modifier = Modifier.testTag("recording_delete_confirm_btn")
                ) {
                    Text("Delete", color = ColorOsRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { recordingToDelete = null },
                    modifier = Modifier.testTag("recording_delete_cancel_btn")
                ) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }
    }
}

@Composable
private fun RecordingModalDialogOverlay(
    title: String,
    cardBg: Color,
    textPrimary: Color,
    onDismiss: () -> Unit,
    dialogTestTag: String? = null,
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = cardBg,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 280.dp, max = 520.dp)
                .clickable(enabled = false, onClick = {})
                .then(if (dialogTestTag != null) Modifier.testTag(dialogTestTag) else Modifier)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = title,
                    color = textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                content()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actions()
                }
            }
        }
    }
}

@Composable
private fun RecordingDialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    textPrimary: Color,
    textSecondary: Color,
    fieldBg: Color,
    borderColor: Color,
    inputTestTag: String? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            color = textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Surface(
            color = fieldBg,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = textSecondary.copy(alpha = 0.65f),
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = textPrimary,
                        fontSize = 14.5.sp
                    ),
                    cursorBrush = SolidColor(ColorOsGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (inputTestTag != null) Modifier.testTag(inputTestTag) else Modifier)
                )
            }
        }
    }
}

@Composable
private fun CapabilityCheckRow(
    label: String,
    value: String,
    isOk: Boolean,
    textPrimary: Color,
    textSecondary: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = textSecondary,
            fontSize = 12.sp,
            modifier = Modifier.weight(0.48f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            color = if (isOk) textPrimary else Color(0xFFD97706),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.52f)
        )
    }
}

@Composable
private fun SavedRecordingItemCard(
    recording: SavedCallRecording,
    isPlayingThis: Boolean,
    isSelectedForPlayback: Boolean,
    playbackPositionMs: Int,
    playbackDurationMs: Int,
    cardBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    onTogglePlay: () -> Unit,
    onStopPlay: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = cardBg,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_recording_card_${recording.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.title,
                        color = textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (recording.phoneNumber.isNotBlank() && recording.phoneNumber != recording.title) {
                        Text(
                            text = recording.phoneNumber,
                            color = textSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${recording.callDirection} · ${recording.simLabel} · ${CallRecordingManager.formatTimestamp(recording.timestampMillis)}",
                        color = textSecondary,
                        fontSize = 12.sp
                    )
                }

                // Play / Pause / Resume Circular Button
                val playButtonActionLabel = when {
                    isPlayingThis -> "Pause"
                    isSelectedForPlayback -> "Resume"
                    else -> "Play"
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(ColorOsGreen)
                        .clickable { onTogglePlay() }
                        .testTag("recording_play_pause_${recording.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlayingThis) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = playButtonActionLabel,
                        tint = ColorOsWhite,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Playback Progress Bar when active or paused
            if (isSelectedForPlayback) {
                val progress = (playbackPositionMs.toFloat() / playbackDurationMs.coerceAtLeast(1).toFloat())
                    .coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = ColorOsGreen,
                        trackColor = textSecondary.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${if (isPlayingThis) "Playing" else "Paused"} · ${CallRecordingManager.formatDurationShort((playbackPositionMs / 1000).toLong())} / ${CallRecordingManager.formatDurationShort(recording.durationSeconds)}",
                            color = textSecondary,
                            fontSize = 11.5.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onTogglePlay) {
                                Text(
                                    text = if (isPlayingThis) "Pause" else "Resume",
                                    color = ColorOsGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            TextButton(onClick = onStopPlay) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = "Stop playback",
                                    tint = ColorOsRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Stop", color = ColorOsRed, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Bottom Metadata + Action Row (Rename, Share, Delete)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${CallRecordingManager.formatDurationShort(recording.durationSeconds)} · ${CallRecordingManager.formatFileSize(recording.fileSizeBytes)} · ${recording.audioSourceUsed}",
                    color = textSecondary,
                    fontSize = 11.5.sp,
                    modifier = Modifier.weight(1f)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onRename,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("recording_rename_${recording.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Rename recording",
                            tint = textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("recording_share_${recording.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share recording",
                            tint = textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("recording_delete_${recording.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete recording",
                            tint = ColorOsRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * In-Call Consent & Disclosure Confirmation Dialog displayed before starting genuine call recording.
 * Adheres to Android privacy guidelines: never secretly records calls or bypasses Android security rules,
 * and saves strictly to the app's secure internal directory (`files/CallRecordings`).
 */
@Composable
fun CallRecordingConsentDialog(
    callerDisplay: String,
    announceEnabled: Boolean,
    autoSpeakerEnabled: Boolean,
    hasCapturePrivilege: Boolean,
    onConfirmStartRecording: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1F1736),
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Start Local Call Recording?",
                color = ColorOsWhite,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "You are about to record the call with $callerDisplay.",
                    color = Color(0xFFE8E2F4),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "• Participant Consent & Privacy Notice: ${if (announceEnabled) "An audible announcement (\"This call is now being recorded\") will play so all participants are notified." else "Ensure you verbally notify all participants and obtain their consent before recording."}",
                            color = Color(0xFFD8D0E8),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                        Text(
                            text = "• Secure Internal Storage: Audio is saved strictly to this app's sandboxed private internal directory (files/CallRecordings) with owner-only permissions and excluded from cloud auto-backup.",
                            color = Color(0xFF98F5B1),
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp
                        )
                        if (!hasCapturePrivilege) {
                            Text(
                                text = "• Android & Device Limitations: Direct cellular line capture requires OEM system privilege (CAPTURE_AUDIO_OUTPUT). Recording is not guaranteed on every Android phone; HET Dialer uses standard MediaRecorder (${if (autoSpeakerEnabled) "with Speakerphone enabled for acoustic pickup" else "via microphone"}), displays a visible active indicator, reports OS silencing honestly, and stops automatically when the call ends.",
                                color = Color(0xFFC9C0DE),
                                fontSize = 12.sp,
                                lineHeight = 16.5.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmStartRecording,
                colors = ButtonDefaults.buttonColors(containerColor = ColorOsGreen),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("record_consent_confirm_btn")
            ) {
                Text(
                    text = "Confirm & Record",
                    color = ColorOsWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("record_consent_cancel_btn")
            ) {
                Text("Cancel", color = Color(0xFFD0CADC))
            }
        }
    )
}

/**
 * Subtle, non-intrusive 'Recording' status badge and pulsing animation displayed at the
 * top center of the ongoing call screen ([ActiveCallScreen]) when a call is being recorded.
 */
@Composable
fun TopCallRecordingStatusBadge(
    isVisible: Boolean,
    isAnnouncingConsent: Boolean = false,
    elapsedSeconds: Long = 0L,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(animationSpec = tween(220)) + scaleIn(
            initialScale = 0.92f,
            animationSpec = tween(220)
        ),
        exit = fadeOut(animationSpec = tween(180)) + scaleOut(
            targetScale = 0.92f,
            animationSpec = tween(180)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "top_rec_status_transition")
        val pulseProgress by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "top_rec_dot_pulse"
        )
        val wavePhase by infiniteTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 620),
                repeatMode = RepeatMode.Reverse
            ),
            label = "top_rec_wave_phase"
        )

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                color = Color(0x662B1220),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(
                        width = 0.8.dp,
                        color = ColorOsRed.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onClick() }
                    .semantics {
                        contentDescription = "Call recording active status indicator"
                    }
                    .testTag("top_call_recording_status_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Subtle pulsing red recording dot with dual concentric halo rings
                    Canvas(
                        modifier = Modifier
                            .size(13.dp)
                            .testTag("top_call_recording_pulse_icon")
                    ) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = size.minDimension / 2f
                        drawCircle(
                            color = ColorOsRed.copy(alpha = 0.24f * pulseProgress),
                            radius = maxRadius * (0.78f + 0.22f * pulseProgress),
                            center = center
                        )
                        drawCircle(
                            color = ColorOsRed.copy(alpha = 0.42f * (1.2f - 0.5f * pulseProgress)),
                            radius = maxRadius * 0.64f,
                            center = center
                        )
                        drawCircle(
                            color = ColorOsRed.copy(alpha = 0.78f + 0.22f * pulseProgress),
                            radius = maxRadius * 0.44f,
                            center = center
                        )
                    }

                    Text(
                        text = "Recording",
                        color = Color(0xFFFFE4E8),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp
                    )

                    if (!isAnnouncingConsent) {
                        Text(
                            text = "· ${CallRecordingManager.formatDurationShort(elapsedSeconds)}",
                            color = Color(0xFFE6C8D0),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Subtle 3-bar mini animated audio waveform icon
                    Canvas(
                        modifier = Modifier.size(width = 11.dp, height = 10.dp)
                    ) {
                        val barWidth = size.width / 5f
                        val gap = barWidth
                        val heights = floatArrayOf(
                            size.height * (0.38f + 0.45f * wavePhase),
                            size.height * (0.95f - 0.40f * wavePhase),
                            size.height * (0.45f + 0.50f * (1f - wavePhase * 0.5f))
                        )
                        heights.forEachIndexed { index, barHeight ->
                            val h = barHeight.coerceIn(size.height * 0.28f, size.height)
                            val left = index * (barWidth + gap)
                            val top = (size.height - h) / 2f
                            drawRoundRect(
                                color = Color(0xFFFF8A9B).copy(alpha = 0.88f),
                                topLeft = Offset(left, top),
                                size = Size(barWidth, h),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Live In-Call Recording Indicator Pill shown on [ActiveCallScreen] while consent is being
 * announced or while genuine recording is active, with privacy & secure internal storage badge,
 * 1-tap Vault access, and 1-tap Stop button.
 */
@Composable
fun LiveCallRecordingBanner(
    recordingState: CallRecordingSessionState,
    onStopRecording: () -> Unit,
    onOpenRecordingsVault: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = recordingState.isAnnouncingConsent || recordingState.isRecordingActive,
        modifier = modifier
    ) {
        val pulseTransition = rememberInfiniteTransition(label = "rec_dot_pulse")
        val dotAlpha by pulseTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650),
                repeatMode = RepeatMode.Reverse
            ),
            label = "rec_dot_alpha"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xE63B1626),
                            Color(0xE626142E)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = ColorOsRed.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("live_call_recording_indicator")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(ColorOsRed.copy(alpha = dotAlpha))
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (recordingState.isAnnouncingConsent) {
                                    "Announcing recording consent..."
                                } else {
                                    "REC ${CallRecordingManager.formatDurationShort(recordingState.elapsedSeconds)}"
                                },
                                color = ColorOsWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                color = if (recordingState.isCaptureSilencedByOs) {
                                    Color(0xFFF59E0B).copy(alpha = 0.28f)
                                } else {
                                    ColorOsGreen.copy(alpha = 0.22f)
                                },
                                shape = RoundedCornerShape(8.dp),
                                modifier = if (recordingState.isCaptureSilencedByOs) {
                                    Modifier.testTag("live_call_recording_silenced_badge")
                                } else {
                                    Modifier
                                }
                            ) {
                                Text(
                                    text = if (recordingState.isCaptureSilencedByOs) {
                                        "Silenced by OS"
                                    } else {
                                        "Internal Vault"
                                    },
                                    color = if (recordingState.isCaptureSilencedByOs) {
                                        Color(0xFFFDE68A)
                                    } else {
                                        Color(0xFF98F5B1)
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (recordingState.audioSourceLabel.isNotBlank()) {
                                "${recordingState.audioSourceLabel} · files/CallRecordings"
                            } else {
                                "Saving locally to secure internal directory (files/CallRecordings)"
                            },
                            color = Color(0xFFD8CAD8),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenRecordingsVault() }
                            .testTag("call_btn_open_recordings_vault")
                    ) {
                        Text(
                            text = "Vault",
                            color = ColorOsWhite,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Surface(
                        color = ColorOsRed,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onStopRecording() }
                            .testTag("call_btn_stop_recording")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = "Stop recording",
                                tint = ColorOsWhite,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Stop",
                                color = ColorOsWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * In-Call Local Recordings & Privacy Vault Sheet content accessible directly from the
 * Ongoing Call interface (`ActiveCallScreen`).
 * Displays Android privacy compliance status, the secure internal storage directory path
 * (`files/CallRecordings`), participant consent controls, and saved local call recordings.
 */
@Composable
fun InCallLocalRecordingsVaultContent(
    recordingState: CallRecordingSessionState,
    onToggleAnnounceConsent: (Boolean) -> Unit,
    onTogglePlayRecording: (SavedCallRecording) -> Unit,
    onStopPlayback: () -> Unit,
    onRenameRecording: ((SavedCallRecording, String) -> Unit)? = null,
    onShareRecording: (SavedCallRecording) -> Unit,
    onDeleteRecording: (SavedCallRecording) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var vaultRecordingToRename by remember { mutableStateOf<SavedCallRecording?>(null) }
    var vaultRecordingToDelete by remember { mutableStateOf<SavedCallRecording?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("in_call_recordings_vault_sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Local Call Recording Vault",
                    color = ColorOsWhite,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Secure Internal Directory · files/CallRecordings",
                    color = Color(0xFF98F5B1),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testTag("in_call_vault_internal_dir_label")
                )
            }
            TextButton(onClick = onClose) {
                Text("Close", color = Color(0xFFD0CADC))
            }
        }

        // Privacy & Security Compliance Card
        Surface(
            color = Color.White.copy(alpha = 0.08f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("in_call_recording_privacy_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Android Privacy & Internal Storage Protection",
                    color = ColorOsWhite,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "• Files are saved exclusively in this app's private internal directory (files/CallRecordings) with owner-only file permissions.\n• Excluded from cloud auto-backup and external media scanning (.nomedia). Never uploaded automatically.\n• Recording uses supported Android APIs, requires RECORD_AUDIO permission, and stops automatically when the call ends.",
                    color = Color(0xFFD8D0E8),
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f), thickness = 0.5.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Audible recording announcement",
                            color = ColorOsWhite,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Plays an audible notice so participants know the call is being recorded",
                            color = Color(0xFFC2BBD1),
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(
                        checked = recordingState.announceConsentEnabled,
                        onCheckedChange = onToggleAnnounceConsent,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ColorOsWhite,
                            checkedTrackColor = ColorOsGreen
                        ),
                        modifier = Modifier.testTag("in_call_vault_consent_toggle")
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("in_call_vault_consent_required_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pre-recording confirmation dialog",
                            color = ColorOsWhite,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Always required before call recording starts",
                            color = Color(0xFFC2BBD1),
                            fontSize = 11.5.sp
                        )
                    }
                    Surface(
                        color = ColorOsGreen.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Always ON",
                            color = Color(0xFF98F5B1),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Saved Recordings in Secure Internal Vault
        Text(
            text = "Saved Internal Recordings (${recordingState.savedRecordings.size})",
            color = ColorOsWhite,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold
        )

        if (recordingState.savedRecordings.isEmpty()) {
            Surface(
                color = Color.White.copy(alpha = 0.06f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No recordings saved in files/CallRecordings yet. Tap Record during an active call to capture audio locally.",
                    color = Color(0xFFC2BBD1),
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recordingState.savedRecordings.forEach { rec ->
                    val isSelected = recordingState.playingRecordingId == rec.id
                    val isPlaying = isSelected && recordingState.isPlaybackPlaying
                    Surface(
                        color = Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("in_call_vault_recording_${rec.id}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rec.title,
                                        color = ColorOsWhite,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (rec.phoneNumber.isNotBlank() && rec.phoneNumber != rec.title) {
                                        Text(
                                            text = rec.phoneNumber,
                                            color = Color(0xFFD0CADC),
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    Text(
                                        text = "${CallRecordingManager.formatTimestamp(rec.timestampMillis)} · ${CallRecordingManager.formatDurationShort(rec.durationSeconds)} · ${CallRecordingManager.formatFileSize(rec.fileSizeBytes)}",
                                        color = Color(0xFF98F5B1),
                                        fontSize = 11.sp
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    IconButton(
                                        onClick = { onTogglePlayRecording(rec) },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("in_call_vault_play_${rec.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = when {
                                                isPlaying -> "Pause"
                                                isSelected -> "Resume"
                                                else -> "Play"
                                            },
                                            tint = ColorOsGreen
                                        )
                                    }
                                    if (onRenameRecording != null) {
                                        IconButton(
                                            onClick = { vaultRecordingToRename = rec },
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("in_call_vault_rename_${rec.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Edit,
                                                contentDescription = "Rename",
                                                tint = Color(0xFFD0CADC)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onShareRecording(rec) },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("in_call_vault_share_${rec.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Share,
                                            contentDescription = "Share",
                                            tint = ColorOsWhite
                                        )
                                    }
                                    IconButton(
                                        onClick = { vaultRecordingToDelete = rec },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("in_call_vault_delete_${rec.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Delete",
                                            tint = ColorOsRed
                                        )
                                    }
                                }
                            }

                            if (isSelected) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isPlaying) "Playing..." else "Paused",
                                        color = Color(0xFF98F5B1),
                                        fontSize = 11.sp
                                    )
                                    TextButton(onClick = onStopPlayback) {
                                        Text("Stop", color = ColorOsRed, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    val renameTarget = vaultRecordingToRename
    if (renameTarget != null && onRenameRecording != null) {
        var draft by remember(renameTarget) { mutableStateOf(renameTarget.title) }
        AlertDialog(
            onDismissRequest = { vaultRecordingToRename = null },
            containerColor = Color(0xFF1F1736),
            shape = RoundedCornerShape(22.dp),
            title = { Text("Rename recording", color = ColorOsWhite) },
            text = {
                RecordingDialogTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = "Recording title",
                    placeholder = "Enter recording name",
                    textPrimary = ColorOsWhite,
                    textSecondary = Color(0xFFD0CADC),
                    fieldBg = Color(0xFF2B2145),
                    borderColor = Color(0xFF473A6B),
                    inputTestTag = "in_call_recording_rename_input"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameRecording(renameTarget, draft)
                        vaultRecordingToRename = null
                    }
                ) {
                    Text("Save", color = ColorOsGreen, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { vaultRecordingToRename = null }) {
                    Text("Cancel", color = Color(0xFFD0CADC))
                }
            }
        )
    }

    val deleteTarget = vaultRecordingToDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { vaultRecordingToDelete = null },
            containerColor = Color(0xFF1F1736),
            shape = RoundedCornerShape(22.dp),
            title = { Text("Delete recording?", color = ColorOsWhite) },
            text = {
                Text(
                    text = "Permanently delete \"${deleteTarget.title}\" from device storage?",
                    color = Color(0xFFD8D0E8)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteRecording(deleteTarget)
                        vaultRecordingToDelete = null
                    }
                ) {
                    Text("Delete", color = ColorOsRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { vaultRecordingToDelete = null }) {
                    Text("Cancel", color = Color(0xFFD0CADC))
                }
            }
        )
    }
}

