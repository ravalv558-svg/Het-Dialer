package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PersonalizationManager
import com.example.ui.components.DialerEmptyStateCard
import com.example.ui.components.DialpadCallButtonVisual
import com.example.ui.components.rememberColorOsDialPadRipple
import com.example.model.AppBackgroundStyle
import com.example.model.CallDirection
import com.example.model.CallDirectionIconStyle
import com.example.model.CallHistoryAppearanceConfig
import com.example.model.CallHistoryLayoutStyle
import com.example.model.CallLogItem
import com.example.model.ContactItem
import com.example.model.DialpadButtonVisualStyle
import com.example.model.DialpadCallButtonStyle
import com.example.model.OutgoingSimPreference
import com.example.model.PinnedFavoriteEntry
import com.example.model.SimAccountInfo
import com.example.model.SpeedDialEntry
import com.example.telecom.BlockedNumberMatcher
import com.example.telecom.DualSimManager
import com.example.ui.components.CallDirectionArrowIcon
import com.example.ui.components.ContactCircleAvatar
import com.example.ui.components.HdBadge
import com.example.ui.components.OutlinedBackspaceIcon
import com.example.ui.components.OutlinedInfoIcon
import com.example.ui.components.TenDotKeypadIcon
import com.example.ui.components.VoLteBadge
import com.example.ui.components.VoicemailReelIcon
import com.example.ui.personalization.LiquidGlassBackdrop
import com.example.ui.personalization.LiquidGlassCard
import com.example.ui.theme.ColorOsGreen
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsStarGold
import com.example.ui.theme.ColorOsWhite
import com.example.ui.theme.LocalPersonalizationConfig
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class CallFilter(val label: String) {
    ALL("All calls"),
    MISSED("Missed calls"),
    INCOMING("Incoming calls"),
    OUTGOING("Outgoing calls")
}

private enum class CallsTopSection {
    ALL,
    MISSED,
    INSIGHTS
}

/**
 * OPPO ColorOS 16 Phone / Call History Screen & Expandable Dialpad:
 * - Top centered segmented capsule ("All" | "Missed") + Search icon + 3-dot menu ("Edit", "Block & filter", "Manage contacts", "Settings")
 * - Large bold "Phone" heading
 * - Call log rows with direction arrows, VoLTE & HD badges, formatted time/date, and (i) info button
 * - Clean ColorOS 16 Dialpad with large numeric keys, alphabet sub-labels, Paste/Copy/Formatting, and green Call button
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CallsTabScreen(
    callLogs: List<CallLogItem>,
    contacts: List<ContactItem>,
    dialInput: String,
    formattedDialInput: String,
    isDialPadExpanded: Boolean,
    hasCallLogPermission: Boolean,
    isDefaultDialer: Boolean,
    onDialDigit: (Char) -> Unit,
    onSetDialInput: (String) -> Unit,
    onBackspace: () -> Unit,
    onClearDialInput: () -> Unit,
    onToggleDialPad: (Boolean) -> Unit,
    onPlaceCall: (String) -> Unit,
    onOpenCallDetails: (CallLogItem) -> Unit,
    onOpenContactDetails: (Long) -> Unit,
    onDeleteCallLogItem: (Long) -> Unit,
    onClearAllCallHistory: () -> Unit,
    onCreateContactWithNumber: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBlockedNumbers: () -> Unit,
    onRequestCallLogPermission: () -> Unit,
    onRequestDefaultDialerRole: () -> Unit,
    onOpenManageContacts: () -> Unit = onOpenSettings,
    onOpenPersonalizationStudio: () -> Unit = {},
    speedDialEntries: Map<Int, SpeedDialEntry> = emptyMap(),
    onOpenSpeedDialSettings: (Int) -> Unit = { onOpenSettings() },
    incomingCallPermissionStatus: com.example.telecom.IncomingCallPermissionStatus = com.example.telecom.IncomingCallPermissionStatus(),
    onOpenNotificationSettings: () -> Unit = {},
    onOpenFullScreenIntentSettings: () -> Unit = {},
    simAccounts: List<SimAccountInfo> = emptyList(),
    outgoingSimPreference: OutgoingSimPreference = OutgoingSimPreference(),
    pinnedFavorites: List<PinnedFavoriteEntry> = emptyList(),
    onPinFavoriteContact: (ContactItem) -> Unit = {},
    onPinFavoriteNumber: (String, String, String?, Long?) -> Unit = { _, _, _, _ -> },
    onUnpinFavorite: (PinnedFavoriteEntry) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val personalization = LocalPersonalizationConfig.current
    val useBackdrop = personalization.homeDialer.backgroundStyle != AppBackgroundStyle.THEME_SOLID
    val primaryAccent = if (personalization.useCustomColors) personalization.primaryColor else ColorOsGreen
    val dialPadAccent = if (personalization.homeDialer.useCustomDialerAccent) {
        personalization.homeDialer.customDialpadAccentColor
    } else {
        primaryAccent
    }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var activeSection by remember { mutableStateOf(CallsTopSection.ALL) }
    var activeFilter by remember { mutableStateOf(CallFilter.ALL) }
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var selectedLogForAction by remember { mutableStateOf<CallLogItem?>(null) }
    var unassignedSpeedDialDigitPrompt by remember { mutableStateOf<Int?>(null) }
    var showPinFavoriteDialog by remember { mutableStateOf(false) }
    var pinSearchQuery by remember { mutableStateOf("") }
    var favoritesGridMode by remember { mutableStateOf(false) }
    var selectedFavoriteForAction by remember { mutableStateOf<PinnedFavoriteEntry?>(null) }

    val baseCallLogsByFilter = remember(callLogs, activeFilter) {
        when (activeFilter) {
            CallFilter.ALL -> callLogs
            CallFilter.MISSED -> callLogs.filter { it.direction == CallDirection.MISSED }
            CallFilter.INCOMING -> callLogs.filter { it.direction == CallDirection.INCOMING }
            CallFilter.OUTGOING -> callLogs.filter { it.direction == CallDirection.OUTGOING }
        }
    }

    val filteredCallLogs = remember(baseCallLogsByFilter, searchQuery, dialInput, isSearchActive) {
        val query = if (isSearchActive) searchQuery.trim() else dialInput.trim()
        if (query.isEmpty()) {
            baseCallLogsByFilter
        } else {
            val cleanDigits = extractDialSearchChars(query)
            baseCallLogsByFilter.filter { item ->
                val matchesName = item.displayTitle.contains(query, ignoreCase = true) ||
                    matchesT9Name(item.displayTitle, cleanDigits)
                val matchesNumber = cleanDigits.isNotEmpty() &&
                    containsDialDigits(item.number, cleanDigits)
                matchesName || matchesNumber
            }
        }
    }

    val dialPadMatchedContacts = remember(contacts, dialInput) {
        val clean = dialInput.trim()
        if (clean.isEmpty()) {
            emptyList()
        } else {
            val cleanDigits = extractDialSearchChars(clean)
            val result = ArrayList<ContactItem>(6)
            for (contact in contacts) {
                val nameMatch = contact.displayName.contains(clean, ignoreCase = true) ||
                    matchesT9Name(contact.displayName, cleanDigits)
                val phoneMatch = cleanDigits.isNotEmpty() && contact.phones.any { phone ->
                    containsDialDigits(phone.number, cleanDigits)
                }
                if (nameMatch || phoneMatch) {
                    result.add(contact)
                    if (result.size >= 6) break
                }
            }
            result
        }
    }

    val bgColor = if (useBackdrop) Color.Transparent else MaterialTheme.colorScheme.background
    val surfaceColor = MaterialTheme.colorScheme.surface
    val pillContainerColor = MaterialTheme.colorScheme.surfaceVariant
    val textPrimary = MaterialTheme.colorScheme.onBackground
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = MaterialTheme.colorScheme.outline

    LiquidGlassBackdrop(
        config = personalization,
        forceStudioAtmosphere = false,
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar: Centered "All | Missed" Segmented Capsule + Search & 3-Dot Overflow Menu
            if (isSearchActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = pillContainerColor,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = textPrimary,
                                    fontSize = 16.sp
                                ),
                                cursorBrush = SolidColor(ColorOsGreen),
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                text = "Search calls or contacts",
                                                color = textSecondary,
                                                fontSize = 16.sp
                                            )
                                        }
                                        innerTextField()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calls_search_input")
                            )
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear search",
                                        tint = textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Text(
                        text = "Cancel",
                        color = ColorOsGreen,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                searchQuery = ""
                                isSearchActive = false
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    // Centered ColorOS 16 "All | Missed | Insights" Segmented Capsule
                    Surface(
                        color = pillContainerColor,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(236.dp)
                            .height(38.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isAllSelected = activeSection == CallsTopSection.ALL
                            val isMissedSelected = activeSection == CallsTopSection.MISSED
                            val isInsightsSelected = activeSection == CallsTopSection.INSIGHTS
                            val allTabBg by animateColorAsState(
                                targetValue = if (isAllSelected) surfaceColor else Color.Transparent,
                                animationSpec = tween(180),
                                label = "all_tab_bg"
                            )
                            val missedTabBg by animateColorAsState(
                                targetValue = if (isMissedSelected) surfaceColor else Color.Transparent,
                                animationSpec = tween(180),
                                label = "missed_tab_bg"
                            )
                            val insightsTabBg by animateColorAsState(
                                targetValue = if (isInsightsSelected) surfaceColor else Color.Transparent,
                                animationSpec = tween(180),
                                label = "insights_tab_bg"
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(19.dp))
                                    .background(allTabBg)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        activeSection = CallsTopSection.ALL
                                        activeFilter = CallFilter.ALL
                                    }
                                    .testTag("filter_pill_all_calls"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "All",
                                    color = if (isAllSelected) textPrimary else textSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isAllSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(19.dp))
                                    .background(missedTabBg)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        activeSection = CallsTopSection.MISSED
                                        activeFilter = CallFilter.MISSED
                                    }
                                    .testTag("filter_pill_missed_calls"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Missed",
                                    color = if (isMissedSelected) textPrimary else textSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isMissedSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(19.dp))
                                    .background(insightsTabBg)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        activeSection = CallsTopSection.INSIGHTS
                                        onToggleDialPad(false)
                                    }
                                    .testTag("filter_pill_insights"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Insights",
                                    color = if (isInsightsSelected) textPrimary else textSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isInsightsSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Right-aligned Search & 3-Dot Overflow Menu
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                onToggleDialPad(false)
                                isSearchActive = true
                            },
                            modifier = Modifier.testTag("calls_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search calls",
                                tint = textPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("calls_overflow_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "More options",
                                    tint = textPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                shape = RoundedCornerShape(18.dp),
                                containerColor = surfaceColor
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Clear call history",
                                            color = if (callLogs.isNotEmpty()) textPrimary else textSecondary.copy(alpha = 0.55f),
                                            fontSize = 16.sp
                                        )
                                    },
                                    enabled = callLogs.isNotEmpty(),
                                    onClick = {
                                        showOverflowMenu = false
                                        if (callLogs.isNotEmpty()) {
                                            showClearHistoryConfirm = true
                                        }
                                    }
                                )
                                HorizontalDivider(
                                    color = dividerColor.copy(alpha = 0.6f),
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Block & filter",
                                            color = textPrimary,
                                            fontSize = 16.sp
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenBlockedNumbers()
                                    }
                                )
                                HorizontalDivider(
                                    color = dividerColor.copy(alpha = 0.6f),
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Manage contacts",
                                            color = textPrimary,
                                            fontSize = 16.sp
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenManageContacts()
                                    }
                                )
                                HorizontalDivider(
                                    color = dividerColor.copy(alpha = 0.6f),
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Personalization Studio",
                                            color = primaryAccent,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenPersonalizationStudio()
                                    },
                                    modifier = Modifier.testTag("calls_menu_personalization_studio")
                                )
                                HorizontalDivider(
                                    color = dividerColor.copy(alpha = 0.6f),
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Settings",
                                            color = textPrimary,
                                            fontSize = 16.sp
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenSettings()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Large Bold "Phone" / "Call Insights" Heading
            if (!isSearchActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeSection == CallsTopSection.INSIGHTS) "Insights" else "Phone",
                        color = textPrimary,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("calls_screen_heading")
                    )
                }
            }

            // Default dialer status banner when not yet default
            if (!isDefaultDialer) {
                Surface(
                    color = ColorOsGreen.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Not set as Default Phone App",
                                color = textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Enable to handle incoming calls in HET Dialer",
                                color = textSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = ColorOsGreen,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .clickable { onRequestDefaultDialerRole() }
                                .testTag("banner_set_default_dialer")
                        ) {
                            Text(
                                text = "Set Default",
                                color = ColorOsWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // User-initiated recovery guidance when incoming-call notifications or Android 14+ full-screen intent permission are unavailable
            if (incomingCallPermissionStatus.requiresNotificationRecovery) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .testTag("banner_notifications_disabled")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Incoming call notifications disabled",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = com.example.telecom.IncomingCallPermissionHelper.notificationDisabledRecoveryMessage(
                                    incomingCallPermissionStatus
                                ),
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.88f),
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.error,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .clickable { onOpenNotificationSettings() }
                                .testTag("banner_enable_notifications_btn")
                        ) {
                            Text(
                                text = "Enable",
                                color = MaterialTheme.colorScheme.onError,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            } else if (incomingCallPermissionStatus.requiresFullScreenIntentRecovery) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .testTag("banner_fullscreen_intent_denied")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Full-screen incoming calls limited",
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = com.example.telecom.IncomingCallPermissionHelper.fullScreenIntentDeniedRecoveryMessage(),
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f),
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = ColorOsGreen,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .clickable { onOpenFullScreenIntentSettings() }
                                .testTag("banner_enable_fullscreen_intent_btn")
                        ) {
                            Text(
                                text = "Allow",
                                color = ColorOsWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Call History / Insights Content
            if (!hasCallLogPermission) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        DialerEmptyStateCard(
                            icon = Icons.Default.History,
                            title = "Call log access needed",
                            subtitle = "Allow Call Log permission so HET Dialer can display your recent calls, missed alerts, and call insights.",
                            accentColor = dialPadAccent,
                            compact = isDialPadExpanded,
                            testTag = "call_log_permission_empty_state"
                        )
                        Button(
                            onClick = onRequestCallLogPermission,
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ColorOsGreen),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("grant_call_log_permission_btn")
                        ) {
                            Text(
                                text = "Allow Call Log Access",
                                color = ColorOsWhite,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                AnimatedContent(
                    targetState = activeSection == CallsTopSection.INSIGHTS && !isSearchActive,
                    transitionSpec = {
                        val fadeSpring = spring<Float>(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                        (fadeIn(animationSpec = fadeSpring) + scaleIn(initialScale = 0.985f, animationSpec = fadeSpring)) togetherWith
                            fadeOut(animationSpec = tween(160))
                    },
                    label = "calls_history_or_insights",
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { showingInsights ->
                    if (showingInsights) {
                        CallHistoryInsightsSection(
                            callLogs = callLogs,
                            onCallNumber = { number ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPlaceCall(number)
                            },
                            onOpenContactDetail = { log -> onOpenCallDetails(log) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val density = LocalDensity.current
                        val currentIsDialPadExpanded by rememberUpdatedState(isDialPadExpanded)
                        val currentOnToggleDialPad by rememberUpdatedState(onToggleDialPad)
                        val upwardSwipeThresholdPx = remember(density) { with(density) { 36.dp.toPx() } }
                        val upwardFlingVelocityThresholdPx = remember(density) { with(density) { 380.dp.toPx() } }
                        var accumulatedUpwardScrollPx by remember { mutableFloatStateOf(0f) }

                        val callHistoryNestedScrollConnection = remember(upwardSwipeThresholdPx, upwardFlingVelocityThresholdPx) {
                            object : NestedScrollConnection {
                                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                    if (source == NestedScrollSource.UserInput && currentIsDialPadExpanded) {
                                        if (available.y < 0f) {
                                            accumulatedUpwardScrollPx += available.y
                                            if (shouldAutoHideDialPadOnCallHistorySwipe(
                                                    isDialPadExpanded = currentIsDialPadExpanded,
                                                    accumulatedUpwardDeltaPx = accumulatedUpwardScrollPx,
                                                    distanceThresholdPx = upwardSwipeThresholdPx
                                                )
                                            ) {
                                                accumulatedUpwardScrollPx = 0f
                                                currentOnToggleDialPad(false)
                                            }
                                        } else if (available.y > 0f) {
                                            accumulatedUpwardScrollPx = 0f
                                        }
                                    } else if (!currentIsDialPadExpanded) {
                                        accumulatedUpwardScrollPx = 0f
                                    }
                                    return Offset.Zero
                                }

                                override suspend fun onPreFling(available: Velocity): Velocity {
                                    if (shouldAutoHideDialPadOnCallHistorySwipe(
                                            isDialPadExpanded = currentIsDialPadExpanded,
                                            accumulatedUpwardDeltaPx = accumulatedUpwardScrollPx,
                                            flingVelocityY = available.y,
                                            distanceThresholdPx = upwardSwipeThresholdPx,
                                            velocityThresholdPxPerSec = upwardFlingVelocityThresholdPx
                                        )
                                    ) {
                                        accumulatedUpwardScrollPx = 0f
                                        currentOnToggleDialPad(false)
                                    } else {
                                        accumulatedUpwardScrollPx = 0f
                                    }
                                    return Velocity.Zero
                                }
                            }
                        }

                        val callHistoryBottomPadding by animateDpAsState(
                            targetValue = if (isDialPadExpanded) 432.dp else 104.dp,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "call_history_bottom_padding"
                        )

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(callHistoryNestedScrollConnection)
                                .pointerInput(upwardSwipeThresholdPx) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        val pointerId = down.id
                                        var totalDx = 0f
                                        var totalDy = 0f
                                        var upwardDragAccumulatedPx = 0f
                                        var hasCollapsedInThisGesture = false

                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull { it.id == pointerId }
                                                ?: event.changes.firstOrNull()
                                                ?: break
                                            if (!change.pressed) break

                                            val dx = change.position.x - change.previousPosition.x
                                            val dy = change.position.y - change.previousPosition.y
                                            totalDx += dx
                                            totalDy += dy

                                            if (dy < 0f) {
                                                upwardDragAccumulatedPx += dy
                                            } else if (dy > 0f) {
                                                upwardDragAccumulatedPx = 0f
                                            }

                                            val isPredominantlyVertical =
                                                kotlin.math.abs(totalDy) > kotlin.math.abs(totalDx) * 1.15f

                                            if (!hasCollapsedInThisGesture &&
                                                isPredominantlyVertical &&
                                                shouldAutoHideDialPadOnCallHistorySwipe(
                                                    isDialPadExpanded = currentIsDialPadExpanded,
                                                    accumulatedUpwardDeltaPx = upwardDragAccumulatedPx,
                                                    distanceThresholdPx = upwardSwipeThresholdPx
                                                )
                                            ) {
                                                hasCollapsedInThisGesture = true
                                                accumulatedUpwardScrollPx = 0f
                                                currentOnToggleDialPad(false)
                                            }
                                        }
                                    }
                                }
                                .testTag("call_log_list"),
                            contentPadding = PaddingValues(
                                bottom = callHistoryBottomPadding
                            )
                        ) {
                            // Speed Dial Favorites Row / Grid at the top of the dialer
                            if (dialInput.isBlank() && !isSearchActive && activeFilter == CallFilter.ALL) {
                                item(
                                    key = "speed_dial_favorites_section",
                                    contentType = "favorites_section"
                                ) {
                                    SpeedDialFavoritesSection(
                                        favorites = pinnedFavorites,
                                        isGridMode = favoritesGridMode,
                                        accentColor = dialPadAccent,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary,
                                        surfaceColor = surfaceColor,
                                        pillContainerColor = pillContainerColor,
                                        onToggleGridMode = { favoritesGridMode = !favoritesGridMode },
                                        onOpenPinPicker = {
                                            pinSearchQuery = ""
                                            showPinFavoriteDialog = true
                                        },
                                        onOpenSpeedDialSettings = { onOpenSpeedDialSettings(2) },
                                        onCallFavorite = { fav ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPlaceCall(fav.phoneNumber)
                                        },
                                        onLongPressFavorite = { fav ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedFavoriteForAction = fav
                                        }
                                    )
                                }
                            }

                            if (dialInput.isNotBlank()) {
                                item(
                                    key = "add_to_contacts_$dialInput",
                                    contentType = "add_to_contacts_row"
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onCreateContactWithNumber(dialInput) }
                                            .padding(horizontal = 24.dp, vertical = 12.dp)
                                            .testTag("dialpad_save_number_row"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PersonAdd,
                                            contentDescription = "Create contact",
                                            tint = dialPadAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Text(
                                            text = "Create new contact ($formattedDialInput)",
                                            color = dialPadAccent,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                items(
                                    items = dialPadMatchedContacts,
                                    key = { "match_contact_${it.id}" },
                                    contentType = { "matched_contact_row" }
                                ) { matchedContact ->
                                    val primaryNum = matchedContact.primaryPhone.orEmpty()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (primaryNum.isNotBlank()) {
                                                    onPlaceCall(primaryNum)
                                                } else {
                                                    onOpenContactDetails(matchedContact.id)
                                                }
                                            }
                                            .padding(horizontal = 24.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        ContactCircleAvatar(
                                            name = matchedContact.displayName,
                                            photoUri = matchedContact.photoUri,
                                            size = 38.dp,
                                            fontSize = 16.sp
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = matchedContact.displayName,
                                                color = textPrimary,
                                                fontSize = 16.sp
                                            )
                                            if (primaryNum.isNotBlank()) {
                                                Text(
                                                    text = primaryNum,
                                                    color = textSecondary,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { onOpenContactDetails(matchedContact.id) }
                                        ) {
                                            OutlinedInfoIcon(tint = textPrimary)
                                        }
                                    }
                                }
                            }

                            if (filteredCallLogs.isEmpty() && dialPadMatchedContacts.isEmpty()) {
                                item(
                                    key = "empty_call_logs",
                                    contentType = "empty_state"
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        when {
                                            dialInput.isNotBlank() || searchQuery.isNotBlank() -> {
                                                DialerEmptyStateCard(
                                                    icon = Icons.Default.Search,
                                                    title = "No matching calls found",
                                                    subtitle = "No contacts or call history entries match your current query.",
                                                    accentColor = dialPadAccent,
                                                    compact = isDialPadExpanded,
                                                    testTag = "call_log_search_empty_state"
                                                )
                                            }
                                            activeFilter == CallFilter.MISSED -> {
                                                DialerEmptyStateCard(
                                                    icon = Icons.AutoMirrored.Filled.CallMissed,
                                                    title = "No missed calls",
                                                    subtitle = "You're all caught up — there are no missed calls to return.",
                                                    accentColor = ColorOsGreen,
                                                    compact = isDialPadExpanded,
                                                    testTag = "call_log_missed_empty_state"
                                                )
                                            }
                                            else -> {
                                                DialerEmptyStateCard(
                                                    icon = Icons.Default.Call,
                                                    title = "No recent calls yet",
                                                    subtitle = "Dial a number using the keypad or tap a favorite to start your first call.",
                                                    accentColor = dialPadAccent,
                                                    actionLabel = if (!isDialPadExpanded) "Open Dial Pad" else null,
                                                    onActionClick = if (!isDialPadExpanded) {
                                                        { onToggleDialPad(true) }
                                                    } else null,
                                                    compact = isDialPadExpanded,
                                                    testTag = "call_log_empty_state"
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(
                                    items = filteredCallLogs,
                                    key = { "call_log_${it.id}" },
                                    contentType = { "call_log_row" }
                                ) { item ->
                                    CallLogRow(
                                        item = item,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary,
                                        dividerColor = dividerColor,
                                        onCallClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPlaceCall(item.number)
                                        },
                                        onLongClick = { selectedLogForAction = item },
                                        onInfoClick = { onOpenCallDetails(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Expandable OPPO ColorOS 16 Dialpad Sheet with smooth spring transition
        AnimatedVisibility(
            visible = isDialPadExpanded,
            enter = slideInVertically(
                initialOffsetY = { fullHeight -> fullHeight },
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + expandVertically(
                expandFrom = Alignment.Bottom,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ),
            exit = slideOutVertically(
                targetOffsetY = { fullHeight -> fullHeight },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + shrinkVertically(
                shrinkTowards = Alignment.Bottom,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeOut(animationSpec = tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val dialSimStatusLabel = remember(simAccounts, outgoingSimPreference) {
                if (simAccounts.isNotEmpty()) {
                    DualSimManager.formatPreferenceSummary(outgoingSimPreference, simAccounts)
                } else {
                    "Ready to call"
                }
            }
            ColorOsDialPadSheet(
                dialInput = dialInput,
                formattedDialInput = formattedDialInput,
                liveMatchCount = dialPadMatchedContacts.size + filteredCallLogs.size,
                speedDialEntries = speedDialEntries,
                simStatusLabel = dialSimStatusLabel,
                onDigitClick = { digit ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDialDigit(digit)
                },
                onSpeedDialLongPress = { digit ->
                    val entry = speedDialEntries[digit]
                    if (entry != null && entry.phoneNumber.isNotBlank()) {
                        onPlaceCall(entry.phoneNumber)
                    } else {
                        unassignedSpeedDialDigitPrompt = digit
                    }
                },
                onPasteText = { pasted ->
                    onSetDialInput(pasted)
                },
                onBackspace = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onBackspace()
                },
                onClearAll = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClearDialInput()
                },
                onCollapseDialPad = { onToggleDialPad(false) },
                onCallClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (dialInput.isNotBlank()) {
                        onPlaceCall(dialInput)
                    } else {
                        val lastNumber = callLogs.firstOrNull()?.number.orEmpty()
                        if (lastNumber.isNotBlank()) {
                            onSetDialInput(lastNumber)
                        }
                    }
                }
            )
        }

        // Floating Dialpad Re-Expand Button when collapsed (hidden on Insights view)
        AnimatedVisibility(
            visible = !isDialPadExpanded && activeSection != CallsTopSection.INSIGHTS,
            enter = scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(
                    dampingRatio = 0.64f,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.82f, animationSpec = tween(140)) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 22.dp, bottom = 18.dp)
        ) {
            val fabShape = PersonalizationManager.shapeFor(personalization.homeDialer.dialpadButtonShape, 58f)
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .shadow(8.dp, fabShape, spotColor = dialPadAccent.copy(alpha = 0.5f))
                    .clip(fabShape)
                    .background(dialPadAccent)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleDialPad(true)
                    }
                    .testTag("fab_expand_dialpad"),
                contentAlignment = Alignment.Center
            ) {
                TenDotKeypadIcon(tint = ColorOsWhite)
            }
        }
        }
    }

    // Individual Call Log Action Dialog (Delete entry / Copy number)
    selectedLogForAction?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedLogForAction = null },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(22.dp),
            title = { Text(item.displayTitle, color = textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Number: ${item.formattedNumber.ifBlank { item.number }}",
                        color = textSecondary
                    )
                    if (!item.simLabel.isNullOrBlank()) {
                        Text(
                            text = "SIM: ${item.simLabel}",
                            color = textSecondary
                        )
                    }
                    if (item.isBlockedOrSpam) {
                        Text(
                            text = "Status: Blocked number",
                            color = ColorOsRed,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("call_log_dialog_blocked_status")
                        )
                    }
                    if (item.durationSeconds > 0) {
                        Text(
                            text = "Duration: ${formatShortDuration(item.durationSeconds)}",
                            color = textSecondary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = item.id
                        selectedLogForAction = null
                        onDeleteCallLogItem(id)
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = null,
                        tint = ColorOsRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete entry", color = ColorOsRed)
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Phone", item.number))
                            selectedLogForAction = null
                        }
                    ) {
                        Text("Copy number", color = ColorOsGreen)
                    }
                    TextButton(onClick = { selectedLogForAction = null }) {
                        Text("Close", color = textSecondary)
                    }
                }
            }
        )
    }

    // Clear All Call History Confirmation Dialog
    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Clear call history?", color = textPrimary) },
            text = {
                Text(
                    "All call history entries will be removed from this list.",
                    color = textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryConfirm = false
                        onClearAllCallHistory()
                    }
                ) {
                    Text("Clear", color = ColorOsRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }

    // Prompt when user long-presses an unassigned Speed Dial key (1..9)
    unassignedSpeedDialDigitPrompt?.let { digit ->
        AlertDialog(
            onDismissRequest = { unassignedSpeedDialDigitPrompt = null },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Speed dial key $digit",
                    color = textPrimary
                )
            },
            text = {
                Text(
                    text = "No contact is assigned to key $digit yet. Assign a contact in Speed dial settings to call them with a long press.",
                    color = textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        unassignedSpeedDialDigitPrompt = null
                        onOpenSpeedDialSettings(digit)
                    },
                    modifier = Modifier.testTag("speed_dial_prompt_assign_button")
                ) {
                    Text("Assign contact", color = ColorOsGreen, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { unassignedSpeedDialDigitPrompt = null },
                    modifier = Modifier.testTag("speed_dial_prompt_cancel_button")
                ) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }

    // Long-press action dialog for a pinned favorite
    selectedFavoriteForAction?.let { fav ->
        AlertDialog(
            onDismissRequest = { selectedFavoriteForAction = null },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = fav.displayName,
                    color = textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = fav.phoneNumber,
                        color = textSecondary,
                        fontSize = 14.sp
                    )
                    if (fav.speedDialDigit != null) {
                        Text(
                            text = "Speed dial key: ${fav.speedDialDigit} (long-press ${fav.speedDialDigit} on keypad)",
                            color = dialPadAccent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (fav.isSystemStarred) {
                        Text(
                            text = "Synced from your starred contacts.",
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val number = fav.phoneNumber
                        selectedFavoriteForAction = null
                        onPlaceCall(number)
                    }
                ) {
                    Text("Call now", color = dialPadAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    if (!fav.isSystemStarred) {
                        TextButton(
                            onClick = {
                                val target = fav
                                selectedFavoriteForAction = null
                                onUnpinFavorite(target)
                            },
                            modifier = Modifier.testTag("favorite_dialog_unpin_btn")
                        ) {
                            Text("Unpin", color = ColorOsRed)
                        }
                    }
                    TextButton(
                        onClick = {
                            selectedFavoriteForAction = null
                            onOpenSpeedDialSettings(fav.speedDialDigit ?: 2)
                        }
                    ) {
                        Text("Speed dial", color = textPrimary)
                    }
                }
            }
        )
    }

    // Pin Favorite Picker Dialog (Contacts & Recent Callers)
    if (showPinFavoriteDialog) {
        val alreadyPinnedNorm = remember(pinnedFavorites) {
            pinnedFavorites.map { BlockedNumberMatcher.canonicalStorageKey(it.phoneNumber) }.toSet()
        }
        val contactCandidates = remember(contacts, alreadyPinnedNorm, pinSearchQuery) {
            val q = pinSearchQuery.trim()
            contacts.filter { contact ->
                val primary = contact.primaryPhone?.trim().orEmpty()
                val norm = BlockedNumberMatcher.canonicalStorageKey(primary)
                primary.isNotBlank() &&
                    norm !in alreadyPinnedNorm &&
                    (q.isBlank() || contact.displayName.contains(q, ignoreCase = true) || primary.contains(q, ignoreCase = true))
            }
        }
        val recentCandidates = remember(callLogs, alreadyPinnedNorm, contactCandidates, pinSearchQuery) {
            val q = pinSearchQuery.trim()
            val contactNorms = contactCandidates.mapNotNull { it.primaryPhone }
                .map { BlockedNumberMatcher.canonicalStorageKey(it) }.toSet()
            val seen = LinkedHashSet<String>()
            callLogs.filter { log ->
                val raw = log.number.trim()
                val norm = BlockedNumberMatcher.canonicalStorageKey(raw)
                raw.isNotBlank() &&
                    !BlockedNumberMatcher.isUnavailableCallerId(raw) &&
                    norm !in alreadyPinnedNorm &&
                    norm !in contactNorms &&
                    seen.add(norm) &&
                    (q.isBlank() || log.displayTitle.contains(q, ignoreCase = true) || raw.contains(q, ignoreCase = true))
            }.take(12)
        }

        AlertDialog(
            onDismissRequest = { showPinFavoriteDialog = false },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Pin a favorite contact",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pinSearchQuery,
                        onValueChange = { pinSearchQuery = it },
                        placeholder = { Text("Search contacts or recent calls") },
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
                            .testTag("pin_favorite_search_input")
                    )
                    if (contactCandidates.isEmpty() && recentCandidates.isEmpty()) {
                        Text(
                            text = "No more unpinned contacts or recent numbers found.",
                            color = textSecondary,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(vertical = 14.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                        ) {
                            if (contactCandidates.isNotEmpty()) {
                                items(
                                    items = contactCandidates,
                                    key = { "pin_contact_${it.id}" }
                                ) { contact ->
                                    val phone = contact.primaryPhone.orEmpty()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onPinFavoriteContact(contact)
                                                showPinFavoriteDialog = false
                                            }
                                            .padding(horizontal = 6.dp, vertical = 9.dp),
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
                                        Icon(
                                            imageVector = Icons.Default.PushPin,
                                            contentDescription = "Pin",
                                            tint = dialPadAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            if (recentCandidates.isNotEmpty()) {
                                item(key = "pin_recent_header") {
                                    Text(
                                        text = "Recent callers",
                                        color = textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 6.dp)
                                    )
                                }
                                items(
                                    items = recentCandidates,
                                    key = { "pin_recent_${it.id}_${it.number}" }
                                ) { log ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onPinFavoriteNumber(
                                                    log.displayTitle,
                                                    log.number,
                                                    log.photoUri,
                                                    log.contactId
                                                )
                                                showPinFavoriteDialog = false
                                            }
                                            .padding(horizontal = 6.dp, vertical = 9.dp),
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
                                        Icon(
                                            imageVector = Icons.Default.PushPin,
                                            contentDescription = "Pin",
                                            tint = dialPadAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPinFavoriteDialog = false }) {
                    Text("Close", color = textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpeedDialFavoritesSection(
    favorites: List<PinnedFavoriteEntry>,
    isGridMode: Boolean,
    accentColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    surfaceColor: Color,
    pillContainerColor: Color,
    onToggleGridMode: () -> Unit,
    onOpenPinPicker: () -> Unit,
    onOpenSpeedDialSettings: () -> Unit,
    onCallFavorite: (PinnedFavoriteEntry) -> Unit,
    onLongPressFavorite: (PinnedFavoriteEntry) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .testTag("speed_dial_favorites_section")
    ) {
        if (favorites.isEmpty()) {
            // Sleek compact 1-line invite bar so Call History stays visible immediately below
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = pillContainerColor.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenPinPicker)
                        .testTag("favorites_empty_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = ColorOsStarGold,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Pin favorite contacts for 1-tap calling",
                            color = textSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "+ Pin",
                            color = accentColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("favorites_pin_button")
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = pillContainerColor,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenSpeedDialSettings)
                        .testTag("favorites_speed_dial_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = "Speed dial keys",
                            tint = textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "1–9",
                            color = textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = ColorOsStarGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Favorites",
                        color = textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (favorites.size >= 4) {
                        Surface(
                            color = pillContainerColor,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onToggleGridMode)
                                .testTag("favorites_layout_toggle_btn")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isGridMode) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                    contentDescription = if (isGridMode) "Switch to row" else "Switch to grid",
                                    tint = textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        color = pillContainerColor,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenSpeedDialSettings)
                            .testTag("favorites_speed_dial_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = "Speed dial keys",
                                tint = textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "1–9",
                                color = textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Surface(
                        color = accentColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenPinPicker)
                            .testTag("favorites_pin_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Pin favorite",
                                tint = accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Pin",
                                color = accentColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (isGridMode && favorites.size >= 4) {
                val rows = remember(favorites) { favorites.chunked(4) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { fav ->
                                FavoriteAvatarTile(
                                    favorite = fav,
                                    accentColor = accentColor,
                                    textPrimary = textPrimary,
                                    surfaceColor = surfaceColor,
                                    onClick = { onCallFavorite(fav) },
                                    onLongClick = { onLongPressFavorite(fav) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(4 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = favorites,
                        key = { "pinned_fav_${it.id}" }
                    ) { fav ->
                        FavoriteAvatarTile(
                            favorite = fav,
                            accentColor = accentColor,
                            textPrimary = textPrimary,
                            surfaceColor = surfaceColor,
                            onClick = { onCallFavorite(fav) },
                            onLongClick = { onLongPressFavorite(fav) },
                            modifier = Modifier.width(68.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteAvatarTile(
    favorite: PinnedFavoriteEntry,
    accentColor: Color,
    textPrimary: Color,
    surfaceColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag("pinned_favorite_tile_${favorite.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            ContactCircleAvatar(
                name = favorite.displayName,
                photoUri = favorite.photoUri,
                size = 50.dp,
                fontSize = 19.sp
            )
            if (favorite.speedDialDigit != null) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                        .border(1.5.dp, surfaceColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = favorite.speedDialDigit.toString(),
                        color = ColorOsWhite,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(ColorOsGreen)
                        .border(1.5.dp, surfaceColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        tint = ColorOsWhite,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = favorite.shortName,
            color = textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * OPPO ColorOS 16 Call History Row matching `IMG-20261107-WA0012` & `IMG-20261107-WA0015`:
 * - Left direction arrow (`↖`, `↘`, or `⊘`) aligned with the primary caller title.
 * - Primary title (Contact Name or Phone Number, red when Missed).
 * - Subtitle row with `VoLTE` badge, optional `HD` badge, phone number / geocoded location, and call duration.
 * - Right-aligned timestamp (`9:45 pm` or `04/11/26`) and outlined circle `(i)` info icon.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallLogRow(
    item: CallLogItem,
    textPrimary: Color,
    textSecondary: Color,
    dividerColor: Color,
    onCallClick: () -> Unit,
    onLongClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val personalization = LocalPersonalizationConfig.current
    val historyConfig: CallHistoryAppearanceConfig = personalization.callHistory
    val isMissed = item.direction == CallDirection.MISSED
    val titleColor = if (isMissed) Color(historyConfig.missedCallColorArgb) else textPrimary
    val formattedTime = remember(item.timestamp) { formatCallLogTimestamp(item.timestamp) }
    val durationLabel = remember(item.durationSeconds, historyConfig.showCallDuration) {
        if (historyConfig.showCallDuration && item.durationSeconds > 0L) {
            " · ${formatShortDuration(item.durationSeconds)}"
        } else {
            ""
        }
    }
    val verticalPad = if (historyConfig.layoutStyle == CallHistoryLayoutStyle.COMPACT_DENSE) 8.dp else 13.dp

    val rowBody: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onCallClick,
                    onLongClick = onLongClick
                )
                .padding(start = 20.dp, end = 12.dp, top = verticalPad, bottom = verticalPad)
                .testTag("call_log_row_${item.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Direction indicator styled per PersonalizationConfig
            Box(
                modifier = Modifier
                    .padding(end = 14.dp, bottom = 14.dp)
                    .size(22.dp),
                contentAlignment = Alignment.Center
            ) {
                when (historyConfig.directionIconStyle) {
                    CallDirectionIconStyle.CLASSIC_ARROWS -> {
                        CallDirectionArrowIcon(direction = item.direction)
                    }
                    CallDirectionIconStyle.BADGE_PILLS -> {
                        val badgeBg = when (item.direction) {
                            CallDirection.MISSED -> Color(historyConfig.missedCallColorArgb).copy(alpha = 0.16f)
                            CallDirection.BLOCKED -> ColorOsRed.copy(alpha = 0.16f)
                            CallDirection.REJECTED -> textSecondary.copy(alpha = 0.16f)
                            CallDirection.OUTGOING -> personalization.primaryColor.copy(alpha = 0.16f)
                            CallDirection.INCOMING -> Color(0xFF10B981).copy(alpha = 0.16f)
                        }
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            CallDirectionArrowIcon(direction = item.direction)
                        }
                    }
                    CallDirectionIconStyle.MINIMAL_DOTS -> {
                        val dotColor = when (item.direction) {
                            CallDirection.MISSED -> Color(historyConfig.missedCallColorArgb)
                            CallDirection.BLOCKED -> ColorOsRed
                            CallDirection.REJECTED -> textSecondary
                            CallDirection.OUTGOING -> personalization.primaryColor
                            CallDirection.INCOMING -> Color(0xFF10B981)
                        }
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }
            }

            // Center: Caller Name/Number + VoLTE / HD / Blocked / Subtitle / Duration
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayTitle,
                    color = titleColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (historyConfig.showVoLteAndHdBadges) {
                        VoLteBadge(tint = textSecondary.copy(alpha = 0.78f))
                        Spacer(modifier = Modifier.width(6.dp))
                        if (item.isHd) {
                            HdBadge()
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                    }
                    if (item.isBlockedOrSpam) {
                        Surface(
                            color = ColorOsRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.testTag("call_log_blocked_badge_${item.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Block,
                                    contentDescription = "Blocked number",
                                    tint = ColorOsRed,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Blocked",
                                    color = ColorOsRed,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "${item.displaySubtitle}$durationLabel",
                        color = textSecondary,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right: Timestamp + Outlined (i) info button
            Text(
                text = formattedTime,
                color = textSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 8.dp, end = 4.dp)
            )

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onInfoClick() }
                    .testTag("call_log_info_${item.id}"),
                contentAlignment = Alignment.Center
            ) {
                OutlinedInfoIcon(tint = textPrimary)
            }
        }
    }

    if (historyConfig.layoutStyle == CallHistoryLayoutStyle.GLASS_CARDS) {
        LiquidGlassCard(
            config = personalization,
            cornerRadius = historyConfig.rowCornerRadiusDp.dp,
            contentPadding = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 5.dp)
        ) {
            rowBody()
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            rowBody()
            HorizontalDivider(
                color = dividerColor.copy(alpha = 0.65f),
                thickness = 0.5.dp,
                modifier = Modifier.padding(start = 50.dp, end = 20.dp)
            )
        }
    }
}

/**
 * OPPO ColorOS 16 Expandable Dialpad Sheet matching `IMG-20261107-WA0014` & `IMG-20261107-WA0020`:
 * - Rounded white/dark-elevated bottom sheet (`RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)`)
 * - Top centered grey grab handle bar
 * - Number entry bar with live number formatting, Paste action, and Copy action
 * - Clean, spacious 3x4 numeric buttons with alphabet labels (`مه` under `1`, `ABC` under `2`, ..., `+` under `0`)
 * - Bottom row: 10-dot collapse icon (left), large green circular Call button (center), and grey tag Backspace icon (right)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColorOsDialPadSheet(
    dialInput: String,
    formattedDialInput: String,
    liveMatchCount: Int,
    speedDialEntries: Map<Int, SpeedDialEntry>,
    simStatusLabel: String = "Ready to call",
    onDigitClick: (Char) -> Unit,
    onSpeedDialLongPress: (Int) -> Unit,
    onPasteText: (String) -> Unit,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
    onCollapseDialPad: () -> Unit,
    onCallClick: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val personalization = LocalPersonalizationConfig.current
    val isGlassSheet = personalization.homeDialer.dialpadGlassSheet
    val sheetAccent = if (personalization.homeDialer.useCustomDialerAccent) {
        personalization.homeDialer.customDialpadAccentColor
    } else if (personalization.useCustomColors) {
        personalization.primaryColor
    } else {
        ColorOsGreen
    }

    val surfaceColor = if (isGlassSheet) {
        MaterialTheme.colorScheme.surface.copy(
            alpha = (1f - personalization.visualEffects.glassTransparency * 0.4f).coerceIn(0.66f, 0.94f)
        )
    } else {
        MaterialTheme.colorScheme.surface
    }
    val pillBgColor = MaterialTheme.colorScheme.surfaceVariant
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 24.dp,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.22f)
            )
            .border(
                width = if (isGlassSheet) 1.dp else 0.6.dp,
                color = if (isGlassSheet) {
                    Color.White.copy(alpha = 0.42f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            )
            .testTag("dialpad_sheet"),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = surfaceColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top collapse pill handle
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                        onCollapseDialPad()
                    }
                    .padding(vertical = 4.dp, horizontal = 24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(4.5.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(textSecondary.copy(alpha = 0.36f))
                )
            }

            // Number Entry & Paste / Live Formatting Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .testTag("dialpad_input_field")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Paste Pill
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (dialInput.isNotEmpty()) pillBgColor.copy(alpha = 0.7f) else Color.Transparent
                            )
                            .clickable {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                val cleaned = clipText.filter {
                                    it.isDigit() || it == '+' || it == '*' || it == '#'
                                }
                                if (cleaned.isNotEmpty()) {
                                    onPasteText(cleaned)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("dialpad_paste_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Paste number",
                            tint = textSecondary.copy(alpha = if (dialInput.isNotEmpty()) 0.9f else 0.55f),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Paste",
                            color = textSecondary.copy(alpha = if (dialInput.isNotEmpty()) 0.9f else 0.55f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Center: Formatted Dial Input Field
                    val dynamicFontSize = when {
                        formattedDialInput.length > 16 -> 22.sp
                        formattedDialInput.length > 12 -> 26.sp
                        else -> 30.sp
                    }

                    BasicTextField(
                        value = formattedDialInput,
                        onValueChange = { updatedText ->
                            val rawFiltered = updatedText.filter {
                                it.isDigit() || it == '+' || it == '*' || it == '#' || it == ',' || it == ';'
                            }
                            onPasteText(rawFiltered)
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = textPrimary,
                            fontSize = dynamicFontSize,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(sheetAccent),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone
                        ),
                        decorationBox = { innerField ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                innerField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                            .testTag("dialpad_input_display")
                    )

                    // Right: Copy button when number is entered
                    if (dialInput.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Phone Number", dialInput))
                            },
                            modifier = Modifier
                                .size(30.dp)
                                .testTag("dialpad_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy number",
                                tint = sheetAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(30.dp))
                    }
                }
            }

            if (dialInput.isNotEmpty()) {
                Text(
                    text = if (liveMatchCount > 0) {
                        "$liveMatchCount matching contact/call result${if (liveMatchCount == 1) "" else "s"}"
                    } else {
                        simStatusLabel
                    },
                    color = if (liveMatchCount > 0) sheetAccent else textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .testTag("dialpad_live_search_status")
                )
            }

            // 3x4 Numeric Keypad Grid (0-9, *, #) via Compose LazyVerticalGrid
            DialPadGrid(
                speedDialEntries = speedDialEntries,
                onDigitClick = onDigitClick,
                onSpeedDialLongPress = onSpeedDialLongPress,
                horizontalSpacing = 10.dp,
                verticalSpacing = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Bottom Control Row: 10-Dot Collapse Icon (Left), Styled Telephone Call Button (Center), Grey Tag Backspace (Right)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                val isCompactWidth = maxWidth < 340.dp
                val callPhotoHeight = if (isCompactWidth) 74.dp else 86.dp
                val callVisualWidth = if (isCompactWidth) 78.dp else 92.dp
                val callVisualHeight = if (isCompactWidth) 54.dp else 62.dp
                val callIconSize = if (isCompactWidth) 26.dp else 30.dp

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: Collapse Keypad Icon
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(callPhotoHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        val collapseInteraction = remember { MutableInteractionSource() }
                        val collapseRipple = rememberColorOsDialPadRipple(
                            color = textPrimary,
                            maxAlpha = 0.16f,
                            enabled = personalization.animations.microInteractionsEnabled
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = collapseInteraction,
                                    indication = collapseRipple
                                ) {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                    onCollapseDialPad()
                                }
                                .testTag("dialpad_collapse_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            TenDotKeypadIcon(tint = textPrimary)
                        }
                    }

                    // Center: Customizable Telephone Call Button (1.0 -> 1.10 -> 1.0 scale animation on tap)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(callPhotoHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        val callInteraction = remember { MutableInteractionSource() }
                        val coroutineScope = rememberCoroutineScope()
                        val callScaleAnim = remember { Animatable(1f) }
                        val callRipple = rememberColorOsDialPadRipple(
                            color = MaterialTheme.colorScheme.primary,
                            maxAlpha = 0.22f,
                            enabled = personalization.animations.microInteractionsEnabled
                        )

                        val selectedCallButtonStyle = personalization.homeDialer.callButtonStyle
                        val isPhotoCallButton = selectedCallButtonStyle == DialpadCallButtonStyle.DEVASHISH_PHOTO
                        Box(
                            modifier = Modifier
                                .height(callPhotoHeight)
                                .widthIn(min = callVisualWidth)
                                .scale(callScaleAnim.value)
                                .clip(
                                    if (isPhotoCallButton) RoundedCornerShape(16.dp)
                                    else RoundedCornerShape(callVisualHeight / 2)
                                )
                                .clickable(
                                    interactionSource = callInteraction,
                                    indication = callRipple
                                ) {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                    coroutineScope.launch {
                                        callScaleAnim.snapTo(1f)
                                        callScaleAnim.animateTo(
                                            targetValue = 1.10f,
                                            animationSpec = tween(durationMillis = 110)
                                        )
                                        callScaleAnim.animateTo(
                                            targetValue = 1.0f,
                                            animationSpec = tween(durationMillis = 130)
                                        )
                                    }
                                    onCallClick()
                                }
                                .testTag("dialpad_call_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            DialpadCallButtonVisual(
                                style = selectedCallButtonStyle,
                                config = personalization,
                                modifier = if (isPhotoCallButton) {
                                    Modifier.size(width = callVisualWidth, height = callPhotoHeight)
                                } else {
                                    Modifier.size(width = callVisualWidth, height = callVisualHeight)
                                },
                                iconSize = callIconSize,
                                contentDescription = "Call"
                            )
                        }
                    }

                    // Right: Backspace Tag Button (tap to delete 1 digit, long-press to clear all)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(callPhotoHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        val backspaceInteraction = remember { MutableInteractionSource() }
                        val backspaceRipple = rememberColorOsDialPadRipple(
                            color = textPrimary,
                            maxAlpha = 0.16f,
                            enabled = personalization.animations.microInteractionsEnabled
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    interactionSource = backspaceInteraction,
                                    indication = backspaceRipple,
                                    onClick = {
                                        view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                        onBackspace()
                                    },
                                    onLongClick = {
                                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                        onClearAll()
                                    }
                                )
                                .testTag("dialpad_backspace_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            OutlinedBackspaceIcon(
                                tint = if (dialInput.isNotEmpty()) {
                                    textSecondary.copy(alpha = 0.72f)
                                } else {
                                    textSecondary.copy(alpha = 0.50f)
                                },
                                crossTint = surfaceColor
                            )
                        }
                    }
                }
            }
        }
    }
}


private val sameDayTimeFormatter = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
}

private val olderDateFormatter = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd/MM/yy", Locale.getDefault())
}

private val reusableCalendar = object : ThreadLocal<Calendar>() {
    override fun initialValue(): Calendar = Calendar.getInstance()
}

private fun formatCallLogTimestamp(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return ""
    val cal = reusableCalendar.get() ?: Calendar.getInstance()
    cal.timeInMillis = System.currentTimeMillis()
    val nowYear = cal.get(Calendar.YEAR)
    val nowDay = cal.get(Calendar.DAY_OF_YEAR)

    cal.timeInMillis = timestampMillis
    val sameDay = nowYear == cal.get(Calendar.YEAR) && nowDay == cal.get(Calendar.DAY_OF_YEAR)
    val date = Date(timestampMillis)

    return if (sameDay) {
        (sameDayTimeFormatter.get() ?: SimpleDateFormat("h:mm a", Locale.getDefault()))
            .format(date)
            .lowercase(Locale.getDefault())
    } else {
        (olderDateFormatter.get() ?: SimpleDateFormat("dd/MM/yy", Locale.getDefault()))
            .format(date)
    }
}

private fun formatShortDuration(seconds: Long): String {
    if (seconds <= 0L) return "0s"
    val mins = seconds / 60L
    val secs = seconds % 60L
    return if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
}

internal fun extractDialSearchChars(query: String): String {
    var allDialChars = true
    for (i in 0 until query.length) {
        val c = query[i]
        if (!c.isDigit() && c != '+' && c != '*' && c != '#') {
            allDialChars = false
            break
        }
    }
    if (allDialChars) return query
    return buildString(query.length) {
        for (i in 0 until query.length) {
            val c = query[i]
            if (c.isDigit() || c == '+' || c == '*' || c == '#') {
                append(c)
            }
        }
    }
}

internal fun containsDialDigits(phoneNumber: String, cleanDigits: String): Boolean {
    if (cleanDigits.isEmpty() || phoneNumber.length < cleanDigits.length) return false
    val maxStart = phoneNumber.length - cleanDigits.length
    var i = 0
    while (i <= maxStart) {
        var pIdx = i
        var dIdx = 0
        while (pIdx < phoneNumber.length && dIdx < cleanDigits.length) {
            val pc = phoneNumber[pIdx]
            if (!pc.isDigit() && pc != '+' && pc != '*' && pc != '#') {
                pIdx++
                continue
            }
            if (pc != cleanDigits[dIdx]) {
                break
            }
            pIdx++
            dIdx++
        }
        if (dIdx == cleanDigits.length) return true
        i++
    }
    return false
}

private fun charToT9Digit(ch: Char): Char {
    return when (ch.lowercaseChar()) {
        'a', 'b', 'c' -> '2'
        'd', 'e', 'f' -> '3'
        'g', 'h', 'i' -> '4'
        'j', 'k', 'l' -> '5'
        'm', 'n', 'o' -> '6'
        'p', 'q', 'r', 's' -> '7'
        't', 'u', 'v' -> '8'
        'w', 'x', 'y', 'z' -> '9'
        else -> '\u0000'
    }
}

internal fun matchesT9Name(name: String, digits: String): Boolean {
    if (digits.isEmpty() || name.length < digits.length) return false
    for (i in 0 until digits.length) {
        if (digits[i] !in '2'..'9') return false
    }
    val maxStart = name.length - digits.length
    var start = 0
    while (start <= maxStart) {
        var nIdx = start
        var dIdx = 0
        while (nIdx < name.length && dIdx < digits.length) {
            val t9 = charToT9Digit(name[nIdx])
            if (t9 == '\u0000') {
                nIdx++
                continue
            }
            if (t9 != digits[dIdx]) {
                break
            }
            nIdx++
            dIdx++
        }
        if (dIdx == digits.length) return true
        start++
    }
    return false
}

/**
 * Pure helper evaluating whether an upward swipe/scroll gesture on the Call History list
 * should auto-hide the expanded Dialpad bottom sheet.
 *
 * - Upward finger drag produces negative delta (`accumulatedUpwardDeltaPx < 0f`) and negative
 *   vertical fling velocity (`flingVelocityY < 0f`).
 * - Downward swipes (`accumulatedUpwardDeltaPx >= 0f` and `flingVelocityY >= 0f`) NEVER trigger
 *   Dialpad state changes.
 * - Tiny accidental touches smaller than `distanceThresholdPx` are ignored so normal taps,
 *   long-presses, and (i) info button clicks are unaffected.
 */
internal fun shouldAutoHideDialPadOnCallHistorySwipe(
    isDialPadExpanded: Boolean,
    accumulatedUpwardDeltaPx: Float,
    flingVelocityY: Float = 0f,
    distanceThresholdPx: Float = 36f,
    velocityThresholdPxPerSec: Float = 380f
): Boolean {
    if (!isDialPadExpanded) return false
    val threshold = kotlin.math.abs(distanceThresholdPx).coerceAtLeast(1f)
    val velocityThreshold = kotlin.math.abs(velocityThresholdPxPerSec).coerceAtLeast(1f)
    val metDistanceThreshold = accumulatedUpwardDeltaPx <= -threshold
    val metVelocityThreshold = flingVelocityY <= -velocityThreshold && accumulatedUpwardDeltaPx < -8f
    return metDistanceThreshold || metVelocityThreshold
}

