package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppThemeMode
import com.example.model.BlockedNumberEntry
import com.example.model.CallLogItem
import com.example.model.ContactItem
import com.example.model.DeletedContactEntry
import com.example.model.DuplicateContactGroup
import com.example.model.OutgoingSimPreference
import com.example.model.OutgoingSimPreferenceMode
import com.example.model.RingtoneOption
import com.example.model.SimAccountInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.example.data.CallScreenWallpaperManager
import com.example.telecom.BlockedNumberMatcher
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallSettingsController
import com.example.telecom.DualSimManager
import com.example.telecom.IncomingCallPermissionHelper
import com.example.telecom.IncomingCallPermissionStatus
import com.example.ui.components.CallScreenBackgroundSettingsScreen
import com.example.ui.components.ContactCircleAvatar
import com.example.ui.components.DialerEmptyStateCard
import com.example.ui.theme.ColorOsGreen
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * OPPO ColorOS 16 Settings Screen (matches IMG-20261107-WA0021):
 * - Clean rounded cards on soft grey/elevated background
 * - Card 1: Speed dial, Answer/End calls
 * - Card 2: Call recording, Block & filter
 * - Card 3: Operator-related settings, More settings
 * - Card 4: Edge lighting for incoming calls (toggle), Lighting settings
 * - Card 5: Theme (Light / Dark / Follow system), Phone ringtone (SIM 1), Vibrate when ringing, Notification preferences
 * - Card 6: Contacts management (Import/Export .vcf, Duplicate contacts merge, Google Account backup & manual sync, Deleted contacts Recycle Bin)
 * - Card 7: Android permissions & Default Phone role, App information, and "You might be looking for: Mobile network"
 */
@Composable
fun SettingsScreen(
    simAccounts: List<SimAccountInfo>,
    themeMode: AppThemeMode,
    ringtones: List<RingtoneOption>,
    selectedRingtoneTitle: String,
    vibrationEnabled: Boolean,
    blockedCount: Int,
    recycleBinCount: Int,
    duplicateGroups: List<DuplicateContactGroup>,
    lastBackupTimestamp: Long,
    isDefaultDialer: Boolean,
    hasAllCorePermissions: Boolean,
    onBack: () -> Unit,
    onSelectTheme: (AppThemeMode) -> Unit,
    onSelectRingtone: (RingtoneOption) -> Unit,
    onToggleVibration: (Boolean) -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onImportContactsVcf: () -> Unit,
    onExportContactsVcf: () -> Unit,
    onMergeDuplicates: () -> Unit,
    onManualSyncContacts: () -> Unit,
    onRequestPermissionsAndRole: () -> Unit,
    onOpenPersonalizationStudio: () -> Unit = {},
    speedDialCount: Int = 0,
    onOpenSpeedDial: () -> Unit = {},
    contacts: List<ContactItem> = emptyList(),
    incomingCallPermissionStatus: IncomingCallPermissionStatus = IncomingCallPermissionStatus(),
    onOpenNotificationSettings: (() -> Unit)? = null,
    onOpenFullScreenIntentSettings: (() -> Unit)? = null,
    outgoingSimPreference: OutgoingSimPreference = OutgoingSimPreference(),
    onSelectDefaultSimPreference: (OutgoingSimPreferenceMode, SimAccountInfo?) -> Unit = { _, _ -> },
    blockUnknownPrivateEnabled: Boolean = false,
    onToggleBlockUnknownPrivate: (Boolean) -> Unit = {},
    lastAppBackupTimestamp: Long = 0L,
    onExportAppBackup: () -> Unit = {},
    onImportAppBackup: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val initialBehavior = remember { CallSettingsController.getCachedBehaviorSettings() }
    var edgeLightingEnabled by remember { mutableStateOf(initialBehavior.edgeLightingEnabled) }
    var vibrateOnAnswer by remember { mutableStateOf(initialBehavior.vibrateOnAnswer) }
    var vibrateOnEnd by remember { mutableStateOf(initialBehavior.vibrateOnEnd) }
    var lightingColorLabel by remember { mutableStateOf(initialBehavior.edgeLightingColorLabel) }
    val behaviorMutationVersion = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    val ringtonePreviewVersion = remember { java.util.concurrent.atomic.AtomicInteger(0) }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showRingtoneDialog by remember { mutableStateOf(false) }
    var showBackupConfirmDialog by remember { mutableStateOf(false) }
    var showAnswerEndDialog by remember { mutableStateOf(false) }
    var showDefaultSimDialog by remember { mutableStateOf(false) }
    var showCallRecordingScreen by rememberSaveable { mutableStateOf(false) }
    var showCallWallpaperScreen by rememberSaveable { mutableStateOf(false) }
    var showOperatorSettingsDialog by remember { mutableStateOf(false) }
    var showMoreSettingsDialog by remember { mutableStateOf(false) }
    var showLightingSettingsDialog by remember { mutableStateOf(false) }
    var showAppInfoDialog by remember { mutableStateOf(false) }
    var activePreviewRingtone by remember { mutableStateOf<Ringtone?>(null) }

    LaunchedEffect(context) {
        val versionBeforeLoad = behaviorMutationVersion.get()
        val loadedBehavior = CallSettingsController.loadBehaviorSettingsAsync(context)
        if (behaviorMutationVersion.get() == versionBeforeLoad) {
            edgeLightingEnabled = loadedBehavior.edgeLightingEnabled
            vibrateOnAnswer = loadedBehavior.vibrateOnAnswer
            vibrateOnEnd = loadedBehavior.vibrateOnEnd
            lightingColorLabel = loadedBehavior.edgeLightingColorLabel
        }
        CallScreenWallpaperManager.ensureInitializedAsync(context)
    }
    val appliedCallWallpaper by CallScreenWallpaperManager.appliedConfig.collectAsState()

    BackHandler { onBack() }

    if (showCallRecordingScreen) {
        CallRecordingSettingsScreen(
            onBack = { showCallRecordingScreen = false },
            contacts = contacts,
            modifier = modifier
        )
        return
    }

    if (showCallWallpaperScreen) {
        CallScreenBackgroundSettingsScreen(
            onBack = { showCallWallpaperScreen = false },
            modifier = modifier
        )
        return
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                activePreviewRingtone?.stop()
            } catch (_: Exception) {
            }
        }
    }

    val pageBg = MaterialTheme.colorScheme.surfaceVariant
    val cardBg = MaterialTheme.colorScheme.surface
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    val sim1Account = remember(simAccounts) { DualSimManager.findSimForSlot(simAccounts, 1) }
    val sim2Account = remember(simAccounts) { DualSimManager.findSimForSlot(simAccounts, 2) }
    val defaultSimSummary = remember(outgoingSimPreference, simAccounts) {
        DualSimManager.formatPreferenceSummary(outgoingSimPreference, simAccounts)
    }
    val isSelectedSimUnavailable = remember(outgoingSimPreference, simAccounts) {
        (outgoingSimPreference.mode == OutgoingSimPreferenceMode.SIM_1 ||
            outgoingSimPreference.mode == OutgoingSimPreferenceMode.SIM_2) &&
            DualSimManager.findPreferredSim(outgoingSimPreference, simAccounts) == null
    }
    val activeSimSummaryLabel = remember(simAccounts) {
        if (simAccounts.isEmpty()) {
            "No active SIM detected"
        } else {
            simAccounts.joinToString(" · ") { it.shortBadgeLabel }
        }
    }
    val lastSyncFormatted = remember(lastBackupTimestamp) {
        if (lastBackupTimestamp <= 0L) {
            "Manual only · Never synced"
        } else {
            val fmt = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())
            "Last manual sync: ${fmt.format(Date(lastBackupTimestamp))}"
        }
    }
    val lastAppBackupFormatted = remember(lastAppBackupTimestamp) {
        if (lastAppBackupTimestamp <= 0L) {
            "Save settings, themes, favorites & blocklist to a local file"
        } else {
            val fmt = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())
            "Last backup: ${fmt.format(Date(lastAppBackupTimestamp))}"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Top App Bar (matches IMG-20261107-WA0021)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("settings_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = textPrimary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Settings",
                color = textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "card_personalization_studio") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onOpenPersonalizationStudio)
                        .testTag("settings_personalization_studio_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF0A84FF).copy(alpha = 0.22f),
                                        Color(0xFF00C2FF).copy(alpha = 0.14f)
                                    )
                                )
                            )
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0A84FF).copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = Color(0xFF0A84FF),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "HET Personalization Studio",
                                color = textPrimary,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Make Every Call Yours · Liquid Glass themes, fonts & effects",
                                color = textSecondary,
                                fontSize = 12.5.sp
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Color(0xFF0A84FF)
                        )
                    }
                }
            }

            // Card 1: Default SIM, Speed dial & Answer/End calls
            item(key = "card_speed_answer") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    ColorOsSettingsSimpleRow(
                        title = "Default SIM for outgoing calls",
                        subtitle = defaultSimSummary,
                        textPrimary = textPrimary,
                        textSecondary = if (isSelectedSimUnavailable) {
                            MaterialTheme.colorScheme.error
                        } else {
                            textSecondary
                        },
                        onClick = { showDefaultSimDialog = true },
                        testTag = "settings_default_sim_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Speed dial",
                        subtitle = if (speedDialCount > 0) {
                            "$speedDialCount of 9 keys assigned (1–9)"
                        } else {
                            "Assign contacts to dialpad keys 1–9"
                        },
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onOpenSpeedDial,
                        testTag = "settings_speed_dial_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Answer/End calls",
                        subtitle = null,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showAnswerEndDialog = true },
                        testTag = "settings_answer_end_row"
                    )
                }
            }

            // Card 2: Call recording & Block & filter
            item(key = "card_record_block") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    ColorOsSettingsSimpleRow(
                        title = "Call recording",
                        subtitle = "Settings, device capability & saved recordings",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showCallRecordingScreen = true },
                        testTag = "settings_call_recording_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Block & filter",
                        subtitle = if (blockedCount > 0) {
                            "$blockedCount blocked number${if (blockedCount == 1) "" else "s"} · Auto-reject active"
                        } else {
                            "Manage blocked numbers from call log, contacts, or manual entry"
                        },
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onOpenBlockedNumbers,
                        testTag = "settings_blocked_numbers_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleBlockUnknownPrivate(!blockUnknownPrivateEnabled) }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Block unknown & private numbers",
                                color = textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Automatically reject incoming calls with hidden or unavailable caller ID",
                                color = textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = blockUnknownPrivateEnabled,
                            onCheckedChange = onToggleBlockUnknownPrivate,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ColorOsWhite,
                                checkedTrackColor = ColorOsGreen
                            ),
                            modifier = Modifier.testTag("settings_block_unknown_switch")
                        )
                    }
                }
            }

            // Card 3: Operator-related settings & More settings (matches IMG-20261107-WA0021)
            item(key = "card_operator_more") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    ColorOsSettingsSimpleRow(
                        title = "Operator-related settings",
                        subtitle = activeSimSummaryLabel,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showOperatorSettingsDialog = true },
                        testTag = "settings_operator_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "More settings",
                        subtitle = null,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showMoreSettingsDialog = true }
                    )
                }
            }

            // Card 4: In-app incoming call edge lighting & color
            item(key = "card_edge_lighting") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = !edgeLightingEnabled
                                edgeLightingEnabled = next
                                CallSettingsController.setEdgeLightingEnabled(context, next)
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Incoming call edge glow",
                                color = textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = CallSettingsController.edgeLightingDescription(),
                                color = textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = edgeLightingEnabled,
                            onCheckedChange = { next ->
                                behaviorMutationVersion.incrementAndGet()
                                edgeLightingEnabled = next
                                coroutineScope.launch {
                                    CallSettingsController.setEdgeLightingEnabledAsync(context, next)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ColorOsWhite,
                                checkedTrackColor = ColorOsGreen
                            ),
                            modifier = Modifier.testTag("settings_edge_lighting_switch")
                        )
                    }
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Edge glow color",
                        subtitle = if (edgeLightingEnabled) {
                            lightingColorLabel
                        } else {
                            "$lightingColorLabel · Enable edge glow to use"
                        },
                        textPrimary = if (edgeLightingEnabled) textPrimary else textSecondary,
                        textSecondary = textSecondary,
                        onClick = { showLightingSettingsDialog = true },
                        enabled = edgeLightingEnabled,
                        testTag = "settings_lighting_color_row"
                    )
                }
            }

            // Card 5: Theme, Call Screen Background, Ringtone, Vibration, Notifications
            item(key = "card_theme_sound") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    ColorOsSettingsSimpleRow(
                        title = "Theme",
                        subtitle = themeMode.label,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showThemeDialog = true },
                        testTag = "settings_theme_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Call Screen Background",
                        subtitle = appliedCallWallpaper.summarySubtitle(),
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showCallWallpaperScreen = true },
                        testTag = "settings_call_screen_background_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Phone ringtone",
                        subtitle = "$selectedRingtoneTitle · Applies to incoming alerts (respects DND & system sound)",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showRingtoneDialog = true },
                        testTag = "settings_ringtone_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Vibrate when ringing",
                                color = textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal
                            )
                            Text(
                                text = "Vibrate on incoming calls (respects Silent mode & DND)",
                                color = textSecondary,
                                fontSize = 12.5.sp
                            )
                        }
                        Switch(
                            checked = vibrationEnabled,
                            onCheckedChange = onToggleVibration,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ColorOsWhite,
                                checkedTrackColor = ColorOsGreen
                            ),
                            modifier = Modifier.testTag("settings_vibration_switch")
                        )
                    }
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Notification preferences",
                        subtitle = if (incomingCallPermissionStatus.requiresNotificationRecovery) {
                            IncomingCallPermissionHelper.notificationDisabledRecoveryMessage(
                                incomingCallPermissionStatus
                            )
                        } else {
                            "Manage incoming call & missed call alerts"
                        },
                        textPrimary = textPrimary,
                        textSecondary = if (incomingCallPermissionStatus.requiresNotificationRecovery) {
                            MaterialTheme.colorScheme.error
                        } else {
                            textSecondary
                        },
                        onClick = {
                            if (onOpenNotificationSettings != null) {
                                onOpenNotificationSettings()
                            } else {
                                IncomingCallPermissionHelper.openAppNotificationSettings(context)
                            }
                        },
                        testTag = "settings_notifications_row"
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                        incomingCallPermissionStatus.requiresFullScreenIntentRecovery
                    ) {
                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                        ColorOsSettingsSimpleRow(
                            title = "Full-screen incoming calls",
                            subtitle = if (incomingCallPermissionStatus.canUseFullScreenIntent) {
                                "Allowed · Incoming calls can appear over the lock screen"
                            } else {
                                IncomingCallPermissionHelper.fullScreenIntentDeniedRecoveryMessage()
                            },
                            textPrimary = textPrimary,
                            textSecondary = if (!incomingCallPermissionStatus.canUseFullScreenIntent) {
                                MaterialTheme.colorScheme.error
                            } else {
                                textSecondary
                            },
                            onClick = {
                                if (onOpenFullScreenIntentSettings != null) {
                                    onOpenFullScreenIntentSettings()
                                } else {
                                    IncomingCallPermissionHelper.openFullScreenIntentSettings(context)
                                }
                            },
                            testTag = "settings_fullscreen_intent_row"
                        )
                    }
                }
            }

            // Card 6: Contacts Management & Backup
            item(key = "card_contacts_mgmt") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    ColorOsSettingsSimpleRow(
                        title = "Import contacts (.vcf)",
                        subtitle = "Import vCard contacts from device storage",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onImportContactsVcf,
                        testTag = "settings_import_contacts_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Export contacts (.vcf)",
                        subtitle = "Back up all contacts to a local .vcf file",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onExportContactsVcf,
                        testTag = "settings_export_contacts_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Duplicate contact identification",
                        subtitle = if (duplicateGroups.isEmpty()) {
                            "No duplicate contacts detected"
                        } else {
                            "${duplicateGroups.size} duplicate group(s) found · Tap to merge"
                        },
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onMergeDuplicates,
                        testTag = "settings_merge_duplicates_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Google Account backup & manual sync",
                        subtitle = lastSyncFormatted,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showBackupConfirmDialog = true },
                        testTag = "settings_manual_sync_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Deleted contacts (Recycle Bin)",
                        subtitle = "$recycleBinCount contact${if (recycleBinCount == 1) "" else "s"} in Recycle Bin",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onOpenRecycleBin,
                        testTag = "settings_recycle_bin_row"
                    )
                }
            }

            // Card 6B: App Backup & Restore (settings, themes, favorites & blocklist)
            item(key = "card_app_backup_restore") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    ColorOsSettingsSimpleRow(
                        title = "Export app backup (.json)",
                        subtitle = lastAppBackupFormatted,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onExportAppBackup,
                        testTag = "settings_export_app_backup_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Restore app backup (.json)",
                        subtitle = "Import saved settings, theme choices, speed dial & blocklist",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onImportAppBackup,
                        testTag = "settings_import_app_backup_row"
                    )
                }
            }

            // Card 7: Permissions & App Info
            item(key = "card_permissions_info") {
                ColorOsSettingsCard(cardBg = cardBg) {
                    ColorOsSettingsSimpleRow(
                        title = "Android permissions & Default Phone role",
                        subtitle = if (isDefaultDialer && hasAllCorePermissions) {
                            "Default Phone App active · All core permissions granted"
                        } else {
                            "Tap to grant missing permissions or Default Phone role"
                        },
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onRequestPermissionsAndRole,
                        testTag = "settings_permissions_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "Welcome guide",
                        subtitle = "View the quick tour of themes, call blocking & favorites",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = onReplayOnboarding,
                        testTag = "settings_replay_onboarding_row"
                    )
                    HorizontalDivider(
                        color = dividerColor,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    ColorOsSettingsSimpleRow(
                        title = "App information",
                        subtitle = "HET Dialer v${com.example.BuildConfig.VERSION_NAME} · Native Android Phone & Dialer",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        onClick = { showAppInfoDialog = true },
                        showChevron = true,
                        testTag = "settings_app_info_row"
                    )
                }
            }

            // Bottom "You might be looking for: Mobile network" link (matches IMG-20261107-WA0021)
            item(key = "bottom_mobile_network_link") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "You might be looking for",
                        color = textSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Mobile network",
                        color = ColorOsGreen,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            try {
                                val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                            }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    // App Information / About Dialog
    if (showAppInfoDialog) {
        AlertDialog(
            onDismissRequest = { showAppInfoDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "About HET Dialer",
                    color = textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Version ${com.example.BuildConfig.VERSION_NAME} (Build ${com.example.BuildConfig.VERSION_CODE})",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Package: ${com.example.BuildConfig.APPLICATION_ID}",
                        color = textSecondary,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "A native Android phone & dialer with T9 keypad search, call blocking, speed-dial favorites, call insights, custom themes, and local backup — with zero ads.",
                        color = textSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAppInfoDialog = false },
                    modifier = Modifier.testTag("about_dialog_close_btn")
                ) {
                    Text("Close", color = ColorOsGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    // Answer/End Calls Settings Dialog
    if (showAnswerEndDialog) {
        AlertDialog(
            onDismissRequest = { showAnswerEndDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Answer/End calls", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Press Power button to end calls",
                                color = textSecondary,
                                fontSize = 15.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = CallSettingsController.powerButtonUnsupportedExplanation(),
                                color = textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = false,
                            onCheckedChange = {},
                            enabled = CallSettingsController.isPowerButtonEndCallSupported(),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ColorOsWhite,
                                checkedTrackColor = ColorOsGreen
                            ),
                            modifier = Modifier.testTag("settings_power_button_disabled_switch")
                        )
                    }
                    TextButton(
                        onClick = {
                            CallSettingsController.openSystemAccessibilitySettings(context)
                        },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("settings_open_accessibility_btn")
                    ) {
                        Text(
                            text = "Open Android Accessibility settings",
                            color = ColorOsGreen,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Vibrate when call is answered",
                                color = textPrimary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Short haptic pulse when an incoming or outgoing call connects",
                                color = textSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = vibrateOnAnswer,
                            onCheckedChange = { enabled ->
                                behaviorMutationVersion.incrementAndGet()
                                vibrateOnAnswer = enabled
                                coroutineScope.launch {
                                    CallSettingsController.setVibrateOnAnswerEnabledAsync(context, enabled)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ColorOsWhite,
                                checkedTrackColor = ColorOsGreen
                            ),
                            modifier = Modifier.testTag("settings_vibrate_on_answer_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Vibrate when call ends",
                                color = textPrimary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Short haptic pulse when a call disconnects",
                                color = textSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = vibrateOnEnd,
                            onCheckedChange = { enabled ->
                                behaviorMutationVersion.incrementAndGet()
                                vibrateOnEnd = enabled
                                coroutineScope.launch {
                                    CallSettingsController.setVibrateOnEndEnabledAsync(context, enabled)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ColorOsWhite,
                                checkedTrackColor = ColorOsGreen
                            ),
                            modifier = Modifier.testTag("settings_vibrate_on_end_switch")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAnswerEndDialog = false }) {
                    Text("Done", color = ColorOsGreen)
                }
            }
        )
    }

    // Default SIM for Outgoing Calls Dialog
    if (showDefaultSimDialog) {
        val systemDefaultSim = simAccounts.firstOrNull { it.isSystemDefaultOutgoing }
        val showAskEveryTimeOption = simAccounts.size >= 2 ||
            outgoingSimPreference.mode == OutgoingSimPreferenceMode.ASK_EVERY_TIME

        AlertDialog(
            onDismissRequest = { showDefaultSimDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.testTag("settings_default_sim_dialog"),
            title = {
                Text(
                    text = "Default SIM for outgoing calls",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (simAccounts.isEmpty()) {
                        Text(
                            text = "No active call-capable SIM detected on this device.",
                            color = textSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .padding(bottom = 4.dp)
                                .testTag("default_sim_no_sim_notice")
                        )
                    } else if (isSelectedSimUnavailable) {
                        Text(
                            text = "${outgoingSimPreference.mode.label} is currently unavailable. Choose an available SIM option below.",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.5.sp,
                            modifier = Modifier
                                .padding(bottom = 4.dp)
                                .testTag("default_sim_unavailable_notice")
                        )
                    }

                    // 1. System Default (always available)
                    DefaultSimOptionRow(
                        title = "System Default",
                        subtitle = if (systemDefaultSim != null) {
                            "Follow Android setting (${systemDefaultSim.shortBadgeLabel})"
                        } else {
                            "Use Android system default SIM"
                        },
                        selected = outgoingSimPreference.mode == OutgoingSimPreferenceMode.SYSTEM_DEFAULT,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        testTag = "default_sim_option_system_default",
                        onClick = {
                            onSelectDefaultSimPreference(OutgoingSimPreferenceMode.SYSTEM_DEFAULT, null)
                            showDefaultSimDialog = false
                        }
                    )

                    // 2. Ask Every Time (available when 2+ SIMs active or currently selected)
                    if (showAskEveryTimeOption) {
                        DefaultSimOptionRow(
                            title = "Ask Every Time",
                            subtitle = "Show SIM picker before placing each call",
                            selected = outgoingSimPreference.mode == OutgoingSimPreferenceMode.ASK_EVERY_TIME,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            testTag = "default_sim_option_ask_every_time",
                            onClick = {
                                onSelectDefaultSimPreference(OutgoingSimPreferenceMode.ASK_EVERY_TIME, null)
                                showDefaultSimDialog = false
                            }
                        )
                    }

                    // 3. SIM 1 (only shown when SIM 1 is active and call-capable)
                    if (sim1Account != null) {
                        val sim1Detail = buildList {
                            if (sim1Account.carrierName.isNotBlank() &&
                                !sim1Account.carrierName.equals(sim1Account.primaryDisplayName, ignoreCase = true)
                            ) {
                                add(sim1Account.carrierName)
                            }
                            sim1Account.phoneNumber?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }.joinToString(" · ")
                        DefaultSimOptionRow(
                            title = "${sim1Account.slotDisplayLabel} · ${sim1Account.primaryDisplayName}",
                            subtitle = sim1Detail.ifBlank { sim1Account.carrierName },
                            selected = outgoingSimPreference.mode == OutgoingSimPreferenceMode.SIM_1,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            testTag = "default_sim_option_sim_1",
                            onClick = {
                                onSelectDefaultSimPreference(OutgoingSimPreferenceMode.SIM_1, sim1Account)
                                showDefaultSimDialog = false
                            }
                        )
                    }

                    // 4. SIM 2 (only shown when SIM 2 is active and call-capable)
                    if (sim2Account != null) {
                        val sim2Detail = buildList {
                            if (sim2Account.carrierName.isNotBlank() &&
                                !sim2Account.carrierName.equals(sim2Account.primaryDisplayName, ignoreCase = true)
                            ) {
                                add(sim2Account.carrierName)
                            }
                            sim2Account.phoneNumber?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }.joinToString(" · ")
                        DefaultSimOptionRow(
                            title = "${sim2Account.slotDisplayLabel} · ${sim2Account.primaryDisplayName}",
                            subtitle = sim2Detail.ifBlank { sim2Account.carrierName },
                            selected = outgoingSimPreference.mode == OutgoingSimPreferenceMode.SIM_2,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            testTag = "default_sim_option_sim_2",
                            onClick = {
                                onSelectDefaultSimPreference(OutgoingSimPreferenceMode.SIM_2, sim2Account)
                                showDefaultSimDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showDefaultSimDialog = false },
                    modifier = Modifier.testTag("default_sim_dialog_close_btn")
                ) {
                    Text("Close", color = ColorOsGreen)
                }
            }
        )
    }

    // Operator-related Settings Dialog
    if (showOperatorSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showOperatorSettingsDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Operator-related settings", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (simAccounts.isEmpty()) {
                        Text(
                            text = "No active call-capable SIM detected.",
                            color = textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        simAccounts.forEach { sim ->
                            val details = buildList {
                                add(sim.slotDisplayLabel)
                                if (sim.carrierName.isNotBlank()) add(sim.carrierName)
                                sim.phoneNumber?.takeIf { it.isNotBlank() }?.let { add(it) }
                            }.joinToString(" · ")
                            Text(
                                text = details,
                                color = textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Text(
                        text = "VoLTE HD voice calling, Call forwarding, Call waiting, and Caller ID are managed by your mobile carrier.",
                        color = textSecondary,
                        fontSize = 13.5.sp
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showOperatorSettingsDialog = false
                        try {
                            val intent = Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }
                ) {
                    Text("Carrier settings", color = ColorOsGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { showOperatorSettingsDialog = false }) {
                    Text("Close", color = textSecondary)
                }
            }
        )
    }

    // More Settings Dialog
    if (showMoreSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showMoreSettingsDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("More settings", color = textPrimary) },
            text = {
                Text(
                    text = "Includes DTMF dialpad tones, proximity sensor screen-off during active calls, and live caller number formatting.",
                    color = textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showMoreSettingsDialog = false }) {
                    Text("Done", color = ColorOsGreen)
                }
            }
        )
    }

    // Edge Glow Color Dialog
    if (showLightingSettingsDialog) {
        val colors = CallSettingsController.EDGE_LIGHTING_COLOR_OPTIONS
        AlertDialog(
            onDismissRequest = { showLightingSettingsDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Edge glow color", color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    colors.forEach { option ->
                        Surface(
                            color = if (lightingColorLabel == option) ColorOsGreen.copy(alpha = 0.14f) else pageBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    behaviorMutationVersion.incrementAndGet()
                                    lightingColorLabel = option
                                    coroutineScope.launch {
                                        CallSettingsController.setEdgeLightingColorLabelAsync(context, option)
                                    }
                                    showLightingSettingsDialog = false
                                }
                        ) {
                            Text(
                                text = if (lightingColorLabel == option) "✓ $option" else option,
                                color = textPrimary,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLightingSettingsDialog = false }) {
                    Text("Close", color = ColorOsGreen)
                }
            }
        )
    }

    // Theme Picker Dialog (Light Mode / Dark Mode / Follow System)
    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Choose theme",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column {
                    AppThemeMode.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectTheme(option)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = option == themeMode,
                                onClick = {
                                    onSelectTheme(option)
                                    showThemeDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = option.label,
                                color = textPrimary,
                                fontSize = 16.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("Close", color = ColorOsGreen)
                }
            }
        )
    }

    // Ringtone Selection + Live Preview Dialog
    if (showRingtoneDialog) {
        AlertDialog(
            onDismissRequest = {
                try {
                    activePreviewRingtone?.stop()
                } catch (_: Exception) {
                }
                showRingtoneDialog = false
            },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Select & preview ringtone",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(ringtones) { item ->
                        val isSelected = item.title == selectedRingtoneTitle
                        val playRingtonePreview: (RingtoneOption) -> Unit = { selectedOption ->
                            onSelectRingtone(selectedOption)
                            val requestVersion = ringtonePreviewVersion.incrementAndGet()
                            try {
                                activePreviewRingtone?.stop()
                            } catch (_: Throwable) {
                            }
                            val previewUri = CallSettingsController.parseValidRingtoneUriOrNull(selectedOption.uriString)
                                ?: CallSettingsController.getSystemDefaultRingtoneUri()
                            if (previewUri != null) {
                                coroutineScope.launch {
                                    val ringtone = CallSettingsController.loadRingtoneAsync(context, previewUri)
                                    if (ringtonePreviewVersion.get() == requestVersion && showRingtoneDialog) {
                                        activePreviewRingtone = ringtone
                                        try {
                                            ringtone?.play()
                                        } catch (_: Throwable) {
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { playRingtonePreview(item) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { playRingtonePreview(item) },
                                colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item.title,
                                color = textPrimary,
                                fontSize = 15.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        try {
                            activePreviewRingtone?.stop()
                        } catch (_: Exception) {
                        }
                        showRingtoneDialog = false
                    }
                ) {
                    Text("Done", color = ColorOsGreen)
                }
            }
        )
    }

    // Google Account Contacts Backup & Manual Sync Confirmation Dialog
    if (showBackupConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showBackupConfirmDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Manual Contacts Sync & Backup",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Contacts sync is strictly manual and never runs automatically in the background. Would you like to sync your contacts with your device's configured Google Account now or export a backup file?",
                    color = textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBackupConfirmDialog = false
                        onManualSyncContacts()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ColorOsGreen)
                ) {
                    Text("Sync now", color = ColorOsWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupConfirmDialog = false }) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ColorOsSettingsCard(
    cardBg: Color,
    content: @Composable () -> Unit
) {
    Surface(
        color = cardBg,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun ColorOsSettingsSimpleRow(
    title: String,
    subtitle: String?,
    textPrimary: Color,
    textSecondary: Color,
    onClick: () -> Unit,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val rowMod = Modifier
        .fillMaxWidth()
        .clickable(enabled = enabled) { onClick() }
        .padding(horizontal = 18.dp, vertical = 16.dp)
        .let { if (testTag != null) it.testTag(testTag) else it }

    Row(
        modifier = rowMod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = textSecondary,
                    fontSize = 12.5.sp
                )
            }
        }
        if (showChevron) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = textSecondary.copy(alpha = 0.65f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * OPPO ColorOS 16 Blocked Numbers Screen (Block & filter):
 * - Separate blocked numbers list
 * - Block number
 * - Unblock number
 */
@Composable
fun BlockedNumbersScreen(
    blockedNumbers: List<BlockedNumberEntry>,
    onBack: () -> Unit,
    onBlockNumber: (String, String) -> Unit,
    onUnblockNumber: (String) -> Unit,
    callLogs: List<CallLogItem> = emptyList(),
    contacts: List<ContactItem> = emptyList(),
    blockUnknownPrivateEnabled: Boolean = false,
    onToggleBlockUnknownPrivate: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var showAddBlockDialog by remember { mutableStateOf(false) }
    var showCallLogPickerDialog by remember { mutableStateOf(false) }
    var showContactsPickerDialog by remember { mutableStateOf(false) }
    var numberInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    var pickerSearchQuery by remember { mutableStateOf("") }

    val pageBg = MaterialTheme.colorScheme.surfaceVariant
    val cardBg = MaterialTheme.colorScheme.surface
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    val blockedNormalizedSet = remember(blockedNumbers) {
        blockedNumbers.map { BlockedNumberMatcher.canonicalStorageKey(it.number) }.toSet()
    }

    val recentBlockCandidates = remember(callLogs, blockedNormalizedSet) {
        val seen = LinkedHashSet<String>()
        callLogs.mapNotNull { log ->
            val raw = log.number.trim()
            if (raw.isBlank() || BlockedNumberMatcher.isUnavailableCallerId(raw)) {
                null
            } else {
                val norm = BlockedNumberMatcher.canonicalStorageKey(raw)
                if (norm.isBlank() || norm in blockedNormalizedSet || !seen.add(norm)) {
                    null
                } else {
                    log
                }
            }
        }
    }

    val contactBlockCandidates = remember(contacts, blockedNormalizedSet) {
        contacts.mapNotNull { contact ->
            val primary = contact.primaryPhone?.trim().orEmpty()
            val norm = BlockedNumberMatcher.canonicalStorageKey(primary)
            if (primary.isBlank() || norm.isBlank() || norm in blockedNormalizedSet) {
                null
            } else {
                contact to primary
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("blocked_numbers_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "Call blocking",
                        color = textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (blockedNumbers.isNotEmpty()) {
                        Text(
                            text = "${blockedNumbers.size} blocked number${if (blockedNumbers.size == 1) "" else "s"}",
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            IconButton(
                onClick = {
                    numberInput = ""
                    labelInput = ""
                    showAddBlockDialog = true
                },
                modifier = Modifier.testTag("add_blocked_number_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add blocked number",
                    tint = ColorOsGreen
                )
            }
        }

        // Unknown / Private Call Blocking Card
        Surface(
            color = cardBg,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleBlockUnknownPrivate(!blockUnknownPrivateEnabled) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (blockUnknownPrivateEnabled) ColorOsRed.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = if (blockUnknownPrivateEnabled) ColorOsRed else textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Block unknown & private calls",
                        color = textPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Auto-reject hidden, restricted, or unavailable caller IDs",
                        color = textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = blockUnknownPrivateEnabled,
                    onCheckedChange = onToggleBlockUnknownPrivate,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ColorOsWhite,
                        checkedTrackColor = ColorOsGreen
                    ),
                    modifier = Modifier.testTag("blocked_screen_unknown_switch")
                )
            }
        }

        // 3-way Add-to-Blocklist Action Strip (Manual / Call Log / Contacts)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BlockQuickAddChip(
                icon = Icons.Default.Keyboard,
                label = "Manual",
                cardBg = cardBg,
                textPrimary = textPrimary,
                accentColor = ColorOsRed,
                onClick = {
                    numberInput = ""
                    labelInput = ""
                    showAddBlockDialog = true
                },
                testTag = "add_blocked_manual_btn",
                modifier = Modifier.weight(1f)
            )
            BlockQuickAddChip(
                icon = Icons.Default.History,
                label = "Call Log",
                cardBg = cardBg,
                textPrimary = textPrimary,
                accentColor = Color(0xFF0A84FF),
                onClick = {
                    pickerSearchQuery = ""
                    showCallLogPickerDialog = true
                },
                testTag = "add_blocked_from_log_btn",
                modifier = Modifier.weight(1f)
            )
            BlockQuickAddChip(
                icon = Icons.Default.Contacts,
                label = "Contacts",
                cardBg = cardBg,
                textPrimary = textPrimary,
                accentColor = ColorOsGreen,
                onClick = {
                    pickerSearchQuery = ""
                    showContactsPickerDialog = true
                },
                testTag = "add_blocked_from_contacts_btn",
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = "Calls from numbers on this blocklist are rejected automatically.",
            color = textSecondary,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )

        if (blockedNumbers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                DialerEmptyStateCard(
                    icon = Icons.Default.Shield,
                    title = "No blocked numbers yet",
                    subtitle = "Add unwanted callers manually, or pick directly from your Call Log or Contacts to reject their calls automatically.",
                    accentColor = ColorOsRed,
                    actionLabel = "Add Number",
                    actionIcon = Icons.Default.Add,
                    onActionClick = {
                        numberInput = ""
                        labelInput = ""
                        showAddBlockDialog = true
                    },
                    testTag = "blocked_numbers_empty_state"
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                item {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            blockedNumbers.forEachIndexed { idx, entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(ColorOsRed.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Block,
                                            contentDescription = null,
                                            tint = ColorOsRed,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.number,
                                            color = textPrimary,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (entry.label.isNotBlank()) {
                                            Text(
                                                text = entry.label,
                                                color = textSecondary,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = { onUnblockNumber(entry.number) },
                                        modifier = Modifier.testTag("unblock_btn_${entry.number}")
                                    ) {
                                        Text(
                                            text = "Unblock",
                                            color = ColorOsRed,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                if (idx < blockedNumbers.lastIndex) {
                                    HorizontalDivider(
                                        color = dividerColor,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(horizontal = 18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddBlockDialog) {
        AlertDialog(
            onDismissRequest = { showAddBlockDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Block phone number",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = numberInput,
                        onValueChange = { numberInput = it },
                        label = { Text("Phone number") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_block_phone_number")
                    )
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        label = { Text("Note / label (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (numberInput.isNotBlank()) {
                            onBlockNumber(numberInput.trim(), labelInput.trim())
                            showAddBlockDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ColorOsRed)
                ) {
                    Text("Block", color = ColorOsWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddBlockDialog = false }) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }

    if (showCallLogPickerDialog) {
        val filteredLogs = remember(recentBlockCandidates, pickerSearchQuery) {
            val q = pickerSearchQuery.trim()
            if (q.isBlank()) recentBlockCandidates
            else recentBlockCandidates.filter {
                it.displayTitle.contains(q, ignoreCase = true) ||
                    it.number.contains(q, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showCallLogPickerDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Block from Call Log",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pickerSearchQuery,
                        onValueChange = { pickerSearchQuery = it },
                        placeholder = { Text("Search recent callers") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = textSecondary
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("block_call_log_search_input")
                    )
                    if (filteredLogs.isEmpty()) {
                        Text(
                            text = if (recentBlockCandidates.isEmpty()) {
                                "No unblocked recent numbers available in your call log."
                            } else {
                                "No matching recent calls."
                            },
                            color = textSecondary,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                        ) {
                            items(
                                items = filteredLogs,
                                key = { "block_log_${it.id}_${it.number}" }
                            ) { log ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val label = log.cachedName?.takeIf { it.isNotBlank() }.orEmpty()
                                            onBlockNumber(log.number, label)
                                            showCallLogPickerDialog = false
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ContactCircleAvatar(
                                        name = log.displayTitle,
                                        photoUri = log.photoUri,
                                        size = 38.dp,
                                        fontSize = 15.sp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = log.displayTitle,
                                            color = textPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = log.formattedNumber.ifBlank { log.number },
                                            color = textSecondary,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "Block",
                                        color = ColorOsRed,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCallLogPickerDialog = false }) {
                    Text("Close", color = textSecondary)
                }
            }
        )
    }

    if (showContactsPickerDialog) {
        val filteredContacts = remember(contactBlockCandidates, pickerSearchQuery) {
            val q = pickerSearchQuery.trim()
            if (q.isBlank()) contactBlockCandidates
            else contactBlockCandidates.filter { (contact, phone) ->
                contact.displayName.contains(q, ignoreCase = true) ||
                    phone.contains(q, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showContactsPickerDialog = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Block from Contacts",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pickerSearchQuery,
                        onValueChange = { pickerSearchQuery = it },
                        placeholder = { Text("Search contacts") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = textSecondary
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("block_contacts_search_input")
                    )
                    if (filteredContacts.isEmpty()) {
                        Text(
                            text = if (contactBlockCandidates.isEmpty()) {
                                "No unblocked contacts with phone numbers available."
                            } else {
                                "No matching contacts."
                            },
                            color = textSecondary,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                        ) {
                            items(
                                items = filteredContacts,
                                key = { (contact, phone) -> "block_contact_${contact.id}_$phone" }
                            ) { (contact, phone) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            onBlockNumber(phone, contact.displayName)
                                            showContactsPickerDialog = false
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ContactCircleAvatar(
                                        name = contact.displayName,
                                        photoUri = contact.photoUri,
                                        size = 38.dp,
                                        fontSize = 15.sp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = contact.displayName,
                                            color = textPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = phone,
                                            color = textSecondary,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "Block",
                                        color = ColorOsRed,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContactsPickerDialog = false }) {
                    Text("Close", color = textSecondary)
                }
            }
        )
    }
}

@Composable
private fun BlockQuickAddChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    cardBg: Color,
    textPrimary: Color,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = cardBg,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                color = textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * OPPO ColorOS 16 Deleted Contacts / Recycle Bin Screen:
 * - Separate Recycle Bin for deleted contacts.
 * - Deleted contacts remain until manually removed.
 * - Restore contacts or Permanently delete contacts.
 */
@Composable
fun RecycleBinScreen(
    deletedContacts: List<DeletedContactEntry>,
    onBack: () -> Unit,
    onRestoreContact: (String) -> Unit,
    onPermanentlyDeleteContact: (String) -> Unit,
    onEmptyRecycleBin: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var showEmptyConfirm by remember { mutableStateOf(false) }

    val pageBg = MaterialTheme.colorScheme.surfaceVariant
    val cardBg = MaterialTheme.colorScheme.surface
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("recycle_bin_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Deleted contacts",
                    color = textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (deletedContacts.isNotEmpty()) {
                TextButton(
                    onClick = { showEmptyConfirm = true },
                    modifier = Modifier.testTag("empty_recycle_bin_button")
                ) {
                    Text(
                        text = "Empty all",
                        color = ColorOsRed,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Text(
            text = "Deleted contacts remain in the Recycle Bin until you manually restore or permanently delete them.",
            color = textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
        )

        if (deletedContacts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.RestoreFromTrash,
                        contentDescription = null,
                        tint = textSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Recycle Bin is empty",
                        color = textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Contacts you delete will appear here so you can restore them anytime.",
                        color = textSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = deletedContacts, key = { it.deletedId }) { item ->
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(ColorOsGreen.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = item.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "#",
                                    color = ColorOsGreen,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    color = textPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (item.primaryNumber.isNotBlank()) {
                                    Text(
                                        text = item.primaryNumber,
                                        color = textSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                            TextButton(
                                onClick = { onRestoreContact(item.deletedId) },
                                modifier = Modifier.testTag("restore_contact_${item.deletedId}")
                            ) {
                                Text("Restore", color = ColorOsGreen, fontWeight = FontWeight.SemiBold)
                            }
                            IconButton(
                                onClick = { onPermanentlyDeleteContact(item.deletedId) },
                                modifier = Modifier.testTag("perm_delete_contact_${item.deletedId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteForever,
                                    contentDescription = "Delete permanently",
                                    tint = ColorOsRed
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Empty Recycle Bin?",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "All ${deletedContacts.size} deleted contacts will be permanently removed and cannot be recovered.",
                    color = textSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEmptyConfirm = false
                        onEmptyRecycleBin()
                    }
                ) {
                    Text("Delete permanently", color = ColorOsRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }
}

@Composable
private fun DefaultSimOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = ColorOsGreen)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = textPrimary,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = textSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

