package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import android.telecom.PhoneAccountHandle
import com.example.data.PersonalizationManager
import com.example.model.ContactFormData
import com.example.model.SimAccountInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.example.telecom.AiAssistantUiState
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallSmartIslandManager
import com.example.telecom.CallStateManager
import com.example.telecom.DualSimManager
import com.example.telecom.InCallActivity
import com.example.telecom.IncomingCallPermissionHelper
import com.example.telecom.OutgoingSimResolution
import com.example.telecom.SmartIslandExpansionMode
import com.example.ui.components.CallSmartIslandHost
import com.example.ui.components.ColorOsBottomNavigationBar
import com.example.ui.components.ColorOsOpening3DSplash
import com.example.ui.components.DialerBottomTab
import com.example.ui.components.SimSelectionDialog
import com.example.ui.components.SmartIslandOverlayPermissionBanner
import com.example.ui.personalization.LiquidGlassBackdrop
import com.example.ui.personalization.PersonalizationStudioHost
import com.example.ui.screens.BlockedNumbersScreen
import com.example.ui.screens.CallsTabScreen
import com.example.ui.screens.ContactDetailScreen
import com.example.ui.screens.ContactsTabScreen
import com.example.ui.screens.IncomingCallBannerCard
import com.example.ui.screens.NewContactScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.RecycleBinScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SpeedDialSettingsScreen
import com.example.ui.screens.formatIncomingBannerSubtitle
import com.example.ui.theme.ColorOsGreen
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsWhite
import com.example.ui.theme.LocalPersonalizationConfig
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.DialerSubScreen
import com.example.viewmodel.DialerViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val viewModel: DialerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        com.example.telecom.FirebaseAppCheckHelper.configureAppCheck(this, intent)
        val appCtx = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            com.example.telecom.ColorInCallService.ensureNotificationChannels(appCtx)
            com.example.telecom.CallSettingsController.loadBehaviorSettingsAsync(appCtx)
            com.example.data.CallScreenWallpaperManager.ensureInitialized(appCtx)
            com.example.data.AppIconManager.ensureInitializedAndRecover(appCtx)
            PersonalizationManager.ensureInitialized(appCtx)
        }
        handleIncomingDialIntent(intent)

        setContent {
            val appliedPersonalization by PersonalizationManager.appliedConfig.collectAsStateWithLifecycle()
            MyApplicationTheme(
                themeMode = appliedPersonalization.themeMode,
                personalization = appliedPersonalization
            ) {
                ColorDialerRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingDialIntent(intent)
    }

    private fun handleIncomingDialIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action == Intent.ACTION_DIAL || action == Intent.ACTION_VIEW) {
            val data = intent.data
            if (data != null && data.scheme == "tel") {
                val number = data.schemeSpecificPart.orEmpty()
                if (number.isNotBlank()) {
                    viewModel.setDialInputFromIntent(number)
                }
            }
        }
    }
}

@Composable
fun ColorDialerRoot(
    viewModel: DialerViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeCall by CallStateManager.activeCallUiState.collectAsStateWithLifecycle()
    val recordingState by CallRecordingManager.sessionState.collectAsStateWithLifecycle()
    val smartIslandState by CallSmartIslandManager.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingCallPermissionRequest by remember { mutableStateOf<PendingCallPermissionRequest?>(null) }
    var pendingSimPickerState by remember { mutableStateOf<PendingSimPickerState?>(null) }
    var pendingSaveContactForm by remember { mutableStateOf<ContactFormData?>(null) }
    var pendingContactRingtoneUpdate by remember {
        mutableStateOf<Triple<com.example.model.ContactItem, String?, String>?>(null)
    }

    val isBannerDismissed by CallStateManager.isBannerDismissedBySwipe.collectAsStateWithLifecycle()

    // Event-driven synchronization for CallSmartIslandManager (no periodic 500ms polling loop)
    LaunchedEffect(activeCall, recordingState, isBannerDismissed) {
        val call = activeCall
        val elapsedSec = if (call != null && call.connectTimeMillis > 0L) {
            ((System.currentTimeMillis() - call.connectTimeMillis) / 1000L).coerceAtLeast(0L)
        } else {
            0L
        }
        CallSmartIslandManager.onExternalStatesUpdated(
            callState = call,
            recordingState = recordingState,
            aiState = AiAssistantUiState(),
            isBannerDismissedBySwipe = isBannerDismissed,
            elapsedCallSeconds = elapsedSec
        )
    }

    // Refresh permissions & data whenever activity resumes
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAllData()
                CallSmartIslandManager.refreshOverlayPermissionState(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Show snackbar messages
    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbarMessage()
        }
    }

    // Core permissions launcher
    val corePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshAllData()
    }

    // Dedicated Android 13+ POST_NOTIFICATIONS launcher invoked strictly from user action
    val postNotificationsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshAllData()
        if (!granted) {
            val status = IncomingCallPermissionHelper.evaluate(context)
            viewModel.showMessage(
                IncomingCallPermissionHelper.notificationDisabledRecoveryMessage(status)
            )
        }
    }

    val rootCoroutineScope = rememberCoroutineScope()
    var isResolvingOutgoingCall by remember { mutableStateOf(false) }

    var hasCheckedStartupCallPermissions by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.isDefaultDialer, uiState.showFirstLaunchRoleDialog, uiState.showOnboarding) {
        if (!hasCheckedStartupCallPermissions &&
            !uiState.showOnboarding &&
            (uiState.isDefaultDialer || !uiState.showFirstLaunchRoleDialog)
        ) {
            hasCheckedStartupCallPermissions = true
            val requiredPerms = buildStartupCallRuntimePermissions(Build.VERSION.SDK_INT)
            val missingPerms = requiredPerms.filter { perm ->
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    perm
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (missingPerms.isNotEmpty()) {
                corePermissionsLauncher.launch(missingPerms.toTypedArray())
            }
        }
    }

    // Call Log permission launcher
    val callLogPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.refreshAllData()
        val granted = result[Manifest.permission.READ_CALL_LOG] == true
        if (!granted) {
            viewModel.showMessage("Call Log permission was denied. Grant it to view your call history.")
        }
    }

    // Contacts permission launcher
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.refreshAllData()
        val granted = result[Manifest.permission.READ_CONTACTS] == true
        if (!granted) {
            viewModel.showMessage("Contacts permission was denied. Grant it to load device contacts.")
        }
    }

    // Write Contacts permission launcher for saving/editing contacts & contact ringtones
    val writeContactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.refreshAllData()
        val canWrite = result[Manifest.permission.WRITE_CONTACTS] == true
        val pendingForm = pendingSaveContactForm
        pendingSaveContactForm = null
        val pendingRingtone = pendingContactRingtoneUpdate
        pendingContactRingtoneUpdate = null
        if (canWrite && pendingForm != null) {
            viewModel.saveContact(pendingForm)
        } else if (canWrite && pendingRingtone != null) {
            viewModel.updateContactRingtone(
                contact = pendingRingtone.first,
                ringtoneUri = pendingRingtone.second,
                ringtoneTitle = pendingRingtone.third
            )
        } else if (!canWrite) {
            viewModel.showMessage(
                if (pendingRingtone != null) {
                    "Contacts write permission is required to save a contact ringtone."
                } else {
                    "Contacts write permission is required to save or edit contacts."
                }
            )
        }
    }

    // vCard (.vcf) Export SAF Launcher
    val exportVcfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/x-vcard")
    ) { uri ->
        if (uri != null) {
            viewModel.exportContactsToVcfUri(uri)
        }
    }

    // vCard (.vcf) Import SAF Launcher
    val importVcfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importContactsFromVcfUri(uri)
        }
    }

    // App Settings, Themes & Blocklist Backup (.json) Export SAF Launcher
    val exportAppBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportAppBackupToUri(uri)
        }
    }

    // App Settings, Themes & Blocklist Restore (.json) Import SAF Launcher
    val importAppBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAppBackupFromUri(uri)
        }
    }

    // CALL_PHONE permission launcher for placing real calls
    val callPhonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.refreshAllData()
        val canCall = result[Manifest.permission.CALL_PHONE] == true
        val req = pendingCallPermissionRequest
        pendingCallPermissionRequest = null
        if (canCall && req != null && req.number.isNotBlank()) {
            if (req.phoneAccountHandle != null) {
                CallStateManager.placeRealCall(
                    context = context,
                    rawNumber = req.number,
                    phoneAccountHandle = req.phoneAccountHandle,
                    isVideo = req.isVideo,
                    onNeedPermission = {},
                    onError = { err -> viewModel.showMessage(err) }
                )
            } else {
                if (!isResolvingOutgoingCall) {
                    isResolvingOutgoingCall = true
                    rootCoroutineScope.launch {
                        try {
                            when (val resolution = viewModel.resolveOutgoingCallAsync(req.number)) {
                                is OutgoingSimResolution.PlaceCallDirectly -> {
                                    CallStateManager.placeRealCall(
                                        context = context,
                                        rawNumber = req.number,
                                        phoneAccountHandle = resolution.handle,
                                        isVideo = req.isVideo,
                                        onNeedPermission = {},
                                        onError = { err -> viewModel.showMessage(err) }
                                    )
                                }
                                is OutgoingSimResolution.ShowSimPicker -> {
                                    pendingSimPickerState = PendingSimPickerState(
                                        number = req.number,
                                        isVideo = req.isVideo,
                                        availableSims = resolution.availableSims,
                                        headerNotice = resolution.headerNotice
                                    )
                                }
                                is OutgoingSimResolution.SelectedSimUnavailable -> {
                                    viewModel.applyUnavailableSimFallback(resolution.fallbackMode)
                                    if (resolution.availableSims.isNotEmpty()) {
                                        pendingSimPickerState = PendingSimPickerState(
                                            number = req.number,
                                            isVideo = req.isVideo,
                                            availableSims = resolution.availableSims,
                                            headerNotice = resolution.message
                                        )
                                    } else {
                                        viewModel.showMessage(resolution.message)
                                    }
                                }
                            }
                        } finally {
                            isResolvingOutgoingCall = false
                        }
                    }
                }
            }
        } else if (!canCall) {
            viewModel.showMessage("Phone call permission is required to place calls directly.")
        }
    }

    // Default Phone App RoleManager launcher
    val defaultDialerRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.dismissFirstLaunchRoleDialog()
        viewModel.refreshAllData()
        val nowDefault = CallStateManager.isDefaultDialer(context)
        if (nowDefault) {
            viewModel.showMessage("HET Dialer is now set as your Default Phone App.")
        } else {
            viewModel.showMessage("Default Phone App role not granted. Full incoming/active call screen requires Default Phone App status.")
        }
        val permsToRequest = buildFullDialerRuntimePermissions(Build.VERSION.SDK_INT)
        corePermissionsLauncher.launch(permsToRequest.toTypedArray())
    }

    fun requestDefaultDialerRole() {
        val roleIntent = CallStateManager.createRoleRequestIntent(context)
        if (roleIntent != null) {
            try {
                defaultDialerRoleLauncher.launch(roleIntent)
            } catch (e: Exception) {
                viewModel.showMessage("Unable to open Default Phone App settings: ${e.localizedMessage ?: "error"}")
            }
        } else {
            viewModel.showMessage("Default Phone App role management is not supported on this device.")
        }
    }

    fun handleOpenNotificationSettings() {
        val status = IncomingCallPermissionHelper.evaluate(context)
        val hostActivity = context as? ComponentActivity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !status.hasPostNotificationsPermission &&
            status.areNotificationsEnabled &&
            !status.isIncomingCallChannelBlocked &&
            hostActivity != null &&
            androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                hostActivity,
                Manifest.permission.POST_NOTIFICATIONS
            )
        ) {
            postNotificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val opened = IncomingCallPermissionHelper.openAppNotificationSettings(context)
        if (!opened) {
            viewModel.showMessage(
                IncomingCallPermissionHelper.notificationDisabledRecoveryMessage(status)
            )
        }
    }

    fun handleOpenFullScreenIntentSettings() {
        val opened = IncomingCallPermissionHelper.openFullScreenIntentSettings(context)
        if (!opened) {
            viewModel.showMessage(
                "Full-screen notification settings are not directly available on this device. Open System Settings > Apps > Notifications."
            )
        }
    }

    fun placeResolvedCall(
        rawNumber: String,
        phoneAccountHandle: PhoneAccountHandle?,
        isVideo: Boolean = false
    ) {
        CallStateManager.placeRealCall(
            context = context,
            rawNumber = rawNumber,
            phoneAccountHandle = phoneAccountHandle,
            isVideo = isVideo,
            onNeedPermission = {
                pendingCallPermissionRequest = PendingCallPermissionRequest(
                    number = rawNumber,
                    phoneAccountHandle = phoneAccountHandle,
                    isVideo = isVideo
                )
                callPhonePermissionLauncher.launch(
                    buildPlaceCallRuntimePermissions(Build.VERSION.SDK_INT).toTypedArray()
                )
            },
            onError = { err -> viewModel.showMessage(err) }
        )
    }

    fun initiateCall(rawNumber: String, isVideo: Boolean = false) {
        if (isResolvingOutgoingCall) return
        isResolvingOutgoingCall = true
        rootCoroutineScope.launch {
            try {
                when (val resolution = viewModel.resolveOutgoingCallAsync(rawNumber)) {
                    is OutgoingSimResolution.PlaceCallDirectly -> {
                        placeResolvedCall(
                            rawNumber = rawNumber,
                            phoneAccountHandle = resolution.handle,
                            isVideo = isVideo
                        )
                    }
                    is OutgoingSimResolution.ShowSimPicker -> {
                        pendingSimPickerState = PendingSimPickerState(
                            number = rawNumber,
                            isVideo = isVideo,
                            availableSims = resolution.availableSims,
                            headerNotice = resolution.headerNotice
                        )
                    }
                    is OutgoingSimResolution.SelectedSimUnavailable -> {
                        viewModel.applyUnavailableSimFallback(resolution.fallbackMode)
                        if (resolution.availableSims.isNotEmpty()) {
                            pendingSimPickerState = PendingSimPickerState(
                                number = rawNumber,
                                isVideo = isVideo,
                                availableSims = resolution.availableSims,
                                headerNotice = resolution.message
                            )
                        } else {
                            viewModel.showMessage(resolution.message)
                        }
                    }
                }
            } finally {
                isResolvingOutgoingCall = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Ongoing Active/Dialing Call return strip
            val isBannerDismissed by CallStateManager.isBannerDismissedBySwipe.collectAsStateWithLifecycle()
            val currentCall = activeCall
            if (currentCall != null && !currentCall.isRinging) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ColorOsGreen)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .clickable {
                            CallSmartIslandManager.openFullScreenCallUi(context)
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("ongoing_call_return_banner"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            currentCall.isRinging -> "Incoming call: ${currentCall.displayName ?: currentCall.number}"
                            currentCall.isOutgoingDialing -> "Calling: ${currentCall.displayName ?: currentCall.number}"
                            else -> "Active call: ${currentCall.displayName ?: currentCall.number}"
                        },
                        color = ColorOsWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (currentCall.isRinging) "Tap to open" else "Tap to return",
                        color = ColorOsWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Main Screen & Sub-Screens Routing
            when (val sub = uiState.subScreen) {
                is DialerSubScreen.ContactDetail -> {
                    val (resolvedContact, isSaved) = remember(
                        sub.contactId,
                        sub.fallbackCallLog,
                        uiState.contacts
                    ) {
                        viewModel.resolveDetailContact(sub.contactId, sub.fallbackCallLog)
                    }

                    if (resolvedContact != null) {
                        val contactLogs = remember(resolvedContact, uiState.callLogs) {
                            viewModel.filterCallLogsForContact(resolvedContact)
                        }
                        val isBlocked = remember(resolvedContact.primaryPhone, uiState.blockedNumbers) {
                            viewModel.isNumberBlocked(resolvedContact.primaryPhone.orEmpty())
                        }
                        ContactDetailScreen(
                            contact = resolvedContact,
                            contactCallLogs = contactLogs,
                            isSavedContact = isSaved,
                            isBlockedNumber = isBlocked,
                            isPhoneBlocked = { phone -> viewModel.isNumberBlocked(phone) },
                            onBack = { viewModel.navigateBackToMain() },
                            onPlaceCall = { number -> initiateCall(number) },
                            onSendSms = { number -> CallStateManager.openSmsComposer(context, number) },
                            onStartVideoCall = { number, onMsg ->
                                if (CallStateManager.isGoogleMeetInstalled(context)) {
                                    CallStateManager.launchGoogleMeetVideoCall(
                                        context = context,
                                        rawNumber = number,
                                        onMessage = onMsg
                                    )
                                } else if (CallStateManager.isCarrierVideoSupported(context)) {
                                    initiateCall(number, isVideo = true)
                                } else {
                                    CallStateManager.launchVideoCall(
                                        context = context,
                                        rawNumber = number,
                                        onNeedCallPermission = {
                                            pendingCallPermissionRequest = PendingCallPermissionRequest(
                                                number = number,
                                                phoneAccountHandle = null,
                                                isVideo = true
                                            )
                                            callPhonePermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.CALL_PHONE,
                                                    Manifest.permission.READ_PHONE_STATE
                                                )
                                            )
                                        },
                                        onMessage = onMsg
                                    )
                                }
                            },
                            onStartMeetVideoCall = { number, onMsg ->
                                CallStateManager.launchGoogleMeetVideoCall(
                                    context = context,
                                    rawNumber = number,
                                    onMessage = onMsg
                                )
                            },
                            onStartCarrierVideoCall = { number, onMsg ->
                                if (CallStateManager.isCarrierVideoSupported(context)) {
                                    initiateCall(number, isVideo = true)
                                } else {
                                    onMsg("Carrier video calling (ViLTE) is not supported on this device or SIM.")
                                }
                            },
                            onToggleFavorite = {
                                if (uiState.hasWriteContactsPermission) {
                                    viewModel.toggleFavorite(resolvedContact)
                                } else {
                                    writeContactsLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.WRITE_CONTACTS,
                                            Manifest.permission.READ_CONTACTS
                                        )
                                    )
                                }
                            },
                            onEditContact = {
                                if (isSaved) {
                                    viewModel.openEditContactForm(resolvedContact)
                                } else {
                                    viewModel.openNewContactForm(
                                        prefilledNumber = resolvedContact.primaryPhone.orEmpty()
                                    )
                                }
                            },
                            onSetDefaultNumber = { phoneDataId ->
                                viewModel.setDefaultPhoneNumber(resolvedContact.id, phoneDataId)
                            },
                            onDeleteContact = {
                                viewModel.moveContactToRecycleBin(resolvedContact)
                            },
                            onToggleBlockNumber = { phone ->
                                if (viewModel.isNumberBlocked(phone)) {
                                    viewModel.unblockNumber(phone)
                                } else {
                                    viewModel.blockNumber(phone, resolvedContact.displayName)
                                }
                            },
                            ringtones = uiState.ringtones,
                            onUpdateContactRingtone = { targetContact, ringtoneUri, ringtoneTitle ->
                                if (uiState.hasWriteContactsPermission) {
                                    viewModel.updateContactRingtone(targetContact, ringtoneUri, ringtoneTitle)
                                } else {
                                    pendingContactRingtoneUpdate = Triple(targetContact, ringtoneUri, ringtoneTitle)
                                    writeContactsLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.WRITE_CONTACTS,
                                            Manifest.permission.READ_CONTACTS
                                        )
                                    )
                                }
                            }
                        )
                    } else {
                        LaunchedEffect(Unit) {
                            viewModel.navigateBackToMain()
                        }
                    }
                }

                is DialerSubScreen.ContactForm -> {
                    NewContactScreen(
                        initialForm = sub.initialData,
                        ringtones = uiState.ringtones,
                        onCancel = { viewModel.navigateBackToMain() },
                        onSave = { form ->
                            if (uiState.hasWriteContactsPermission) {
                                viewModel.saveContact(form)
                            } else {
                                pendingSaveContactForm = form
                                writeContactsLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.WRITE_CONTACTS,
                                        Manifest.permission.READ_CONTACTS
                                    )
                                )
                            }
                        }
                    )
                }

                DialerSubScreen.Settings -> {
                    val hasAllPerms = uiState.hasContactsPermission &&
                        uiState.hasWriteContactsPermission &&
                        uiState.hasCallLogPermission &&
                        uiState.hasCallPhonePermission
                    SettingsScreen(
                        simAccounts = uiState.simAccounts,
                        themeMode = uiState.themeMode,
                        ringtones = uiState.ringtones,
                        selectedRingtoneTitle = uiState.selectedRingtoneTitle,
                        vibrationEnabled = uiState.vibrationEnabled,
                        blockedCount = uiState.blockedNumbers.size,
                        recycleBinCount = uiState.recycleBinContacts.size,
                        duplicateGroups = uiState.duplicateGroups,
                        lastBackupTimestamp = uiState.lastBackupTimestamp,
                        isDefaultDialer = uiState.isDefaultDialer,
                        hasAllCorePermissions = hasAllPerms,
                        onBack = { viewModel.navigateBackToMain() },
                        onSelectTheme = { mode -> viewModel.setThemeMode(mode) },
                        onSelectRingtone = { ringtone -> viewModel.selectRingtone(ringtone) },
                        onToggleVibration = { enabled -> viewModel.setVibrationEnabled(enabled) },
                        onOpenBlockedNumbers = { viewModel.openBlockedNumbersScreen() },
                        onOpenRecycleBin = { viewModel.openRecycleBinScreen() },
                        onImportContactsVcf = {
                            importVcfLauncher.launch(arrayOf("text/x-vcard", "text/vcard", "*/*"))
                        },
                        onExportContactsVcf = {
                            exportVcfLauncher.launch("contacts_backup.vcf")
                        },
                        onMergeDuplicates = { viewModel.mergeAllDuplicateGroups() },
                        onManualSyncContacts = { viewModel.triggerManualContactsSync() },
                        onRequestPermissionsAndRole = { requestDefaultDialerRole() },
                        onOpenPersonalizationStudio = { viewModel.openPersonalizationStudio() },
                        speedDialCount = uiState.speedDialEntries.size,
                        onOpenSpeedDial = {
                            viewModel.openSpeedDialScreen(
                                initialSelectedDigit = null,
                                returnToSettings = true
                            )
                        },
                        contacts = uiState.contacts,
                        incomingCallPermissionStatus = uiState.incomingCallPermissionStatus,
                        onOpenNotificationSettings = { handleOpenNotificationSettings() },
                        onOpenFullScreenIntentSettings = { handleOpenFullScreenIntentSettings() },
                        outgoingSimPreference = uiState.outgoingSimPreference,
                        onSelectDefaultSimPreference = { mode, sim ->
                            viewModel.selectDefaultSimPreference(mode, sim)
                        },
                        blockUnknownPrivateEnabled = uiState.blockUnknownPrivateEnabled,
                        onToggleBlockUnknownPrivate = { enabled ->
                            viewModel.toggleBlockUnknownPrivate(enabled)
                        },
                        lastAppBackupTimestamp = uiState.lastAppBackupTimestamp,
                        onExportAppBackup = {
                            exportAppBackupLauncher.launch("het_dialer_backup.json")
                        },
                        onImportAppBackup = {
                            importAppBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        onReplayOnboarding = {
                            viewModel.openOnboardingGuide()
                        }
                    )
                }

                is DialerSubScreen.SpeedDial -> {
                    SpeedDialSettingsScreen(
                        speedDialEntries = uiState.speedDialEntries,
                        contacts = uiState.contacts,
                        initialSelectedDigit = sub.initialSelectedDigit,
                        onBack = {
                            if (sub.returnToSettings) {
                                viewModel.openSettingsScreen()
                            } else {
                                viewModel.navigateBackToMain()
                            }
                        },
                        onAssignSpeedDial = { digit, phone, name, contactId, photoUri ->
                            viewModel.assignSpeedDial(
                                digit = digit,
                                phoneNumber = phone,
                                contactName = name,
                                contactId = contactId,
                                photoUri = photoUri
                            )
                        },
                        onClearSpeedDial = { digit -> viewModel.clearSpeedDial(digit) },
                        onQuickCall = { number -> initiateCall(number) }
                    )
                }

                is DialerSubScreen.PersonalizationStudio -> {
                    PersonalizationStudioHost(
                        initialCategory = sub.initialCategory,
                        onBackToApp = { viewModel.navigateBackToMain() },
                        onOpenSettings = { viewModel.openSettingsScreen() },
                        onAppliedEverywhere = {
                            val applied = PersonalizationManager.appliedConfig.value
                            viewModel.setThemeMode(applied.themeMode)
                        }
                    )
                }

                DialerSubScreen.BlockedNumbers -> {
                    BlockedNumbersScreen(
                        blockedNumbers = uiState.blockedNumbers,
                        onBack = { viewModel.openSettingsScreen() },
                        onBlockNumber = { number, label -> viewModel.blockNumber(number, label) },
                        onUnblockNumber = { number -> viewModel.unblockNumber(number) },
                        callLogs = uiState.callLogs,
                        contacts = uiState.contacts,
                        blockUnknownPrivateEnabled = uiState.blockUnknownPrivateEnabled,
                        onToggleBlockUnknownPrivate = { enabled ->
                            viewModel.toggleBlockUnknownPrivate(enabled)
                        }
                    )
                }

                DialerSubScreen.RecycleBin -> {
                    RecycleBinScreen(
                        deletedContacts = uiState.recycleBinContacts,
                        onBack = { viewModel.navigateBackToMain() },
                        onRestoreContact = { recycleId -> viewModel.restoreFromRecycleBin(recycleId) },
                        onPermanentlyDeleteContact = { recycleId ->
                            viewModel.permanentlyDeleteFromRecycleBin(recycleId)
                        },
                        onEmptyRecycleBin = { viewModel.emptyRecycleBin() }
                    )
                }

                DialerSubScreen.None -> {
                    val personalization = LocalPersonalizationConfig.current
                    val activeBottomTab = DialerBottomTab.fromIndex(uiState.selectedBottomTab)
                    LiquidGlassBackdrop(
                        config = personalization,
                        forceStudioAtmosphere = false,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                            bottomBar = {
                                ColorOsBottomNavigationBar(
                                    selectedTab = activeBottomTab.index,
                                    onSelectTab = { tab -> viewModel.selectBottomTab(tab) }
                                )
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                AnimatedContent(
                                    targetState = activeBottomTab,
                                    transitionSpec = {
                                        val movingForward = targetState.index > initialState.index
                                        val slideSpec = spring<androidx.compose.ui.unit.IntOffset>(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                        val fadeSpec = spring<Float>(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                        if (movingForward) {
                                            (slideInHorizontally(animationSpec = slideSpec) { it / 6 } + fadeIn(fadeSpec)) togetherWith
                                                (slideOutHorizontally(animationSpec = slideSpec) { -it / 6 } + fadeOut(fadeSpec))
                                        } else {
                                            (slideInHorizontally(animationSpec = slideSpec) { -it / 6 } + fadeIn(fadeSpec)) togetherWith
                                                (slideOutHorizontally(animationSpec = slideSpec) { it / 6 } + fadeOut(fadeSpec))
                                        }
                                    },
                                    label = "main_bottom_tab_transition"
                                ) { tab ->
                                    if (tab == DialerBottomTab.PHONE) {
                                        CallsTabScreen(
                                            callLogs = uiState.callLogs,
                                            contacts = uiState.contacts,
                                            dialInput = uiState.dialInput,
                                            formattedDialInput = uiState.formattedDialInput,
                                            isDialPadExpanded = uiState.isDialPadExpanded,
                                            hasCallLogPermission = uiState.hasCallLogPermission,
                                            isDefaultDialer = uiState.isDefaultDialer,
                                            onDialDigit = { viewModel.onDialDigit(it) },
                                            onSetDialInput = { viewModel.onPasteDialInput(it) },
                                            onBackspace = { viewModel.onBackspace() },
                                            onClearDialInput = { viewModel.onClearDialInput() },
                                            onToggleDialPad = { viewModel.toggleDialPad(it) },
                                            onPlaceCall = { number -> initiateCall(number) },
                                            onOpenCallDetails = { log -> viewModel.openCallLogDetails(log) },
                                            onOpenContactDetails = { contactId ->
                                                viewModel.openContactDetailById(contactId)
                                            },
                                            onDeleteCallLogItem = { logId ->
                                                viewModel.deleteCallLogEntry(logId)
                                            },
                                            onClearAllCallHistory = {
                                                viewModel.clearAllCallHistory()
                                            },
                                            onCreateContactWithNumber = { num ->
                                                viewModel.openNewContactForm(prefilledNumber = num)
                                            },
                                            onOpenSettings = { viewModel.openSettingsScreen() },
                                            onOpenPersonalizationStudio = { viewModel.openPersonalizationStudio() },
                                            onOpenBlockedNumbers = { viewModel.openBlockedNumbersScreen() },
                                            onOpenManageContacts = { viewModel.selectBottomTab(1) },
                                            onRequestCallLogPermission = {
                                                callLogPermissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.READ_CALL_LOG,
                                                        Manifest.permission.WRITE_CALL_LOG,
                                                        Manifest.permission.READ_PHONE_STATE,
                                                        Manifest.permission.READ_CONTACTS
                                                    )
                                                )
                                            },
                                            onRequestDefaultDialerRole = { requestDefaultDialerRole() },
                                            speedDialEntries = uiState.speedDialEntries,
                                            onOpenSpeedDialSettings = { digit ->
                                                viewModel.openSpeedDialScreen(
                                                    initialSelectedDigit = digit,
                                                    returnToSettings = false
                                                )
                                            },
                                            incomingCallPermissionStatus = uiState.incomingCallPermissionStatus,
                                            onOpenNotificationSettings = { handleOpenNotificationSettings() },
                                            onOpenFullScreenIntentSettings = { handleOpenFullScreenIntentSettings() },
                                            simAccounts = uiState.simAccounts,
                                            outgoingSimPreference = uiState.outgoingSimPreference,
                                            pinnedFavorites = uiState.pinnedFavorites,
                                            onPinFavoriteContact = { contact -> viewModel.pinFavoriteContact(contact) },
                                            onPinFavoriteNumber = { name, number, photoUri, contactId ->
                                                viewModel.pinFavoriteNumber(name, number, photoUri, contactId)
                                            },
                                            onUnpinFavorite = { fav -> viewModel.unpinFavorite(fav) }
                                        )
                                    } else {
                                        ContactsTabScreen(
                                            contacts = uiState.contacts,
                                            recentlyViewedContacts = uiState.recentlyViewedContacts,
                                            duplicateGroups = uiState.duplicateGroups,
                                            recycleBinCount = uiState.recycleBinContacts.size,
                                            sortOrder = uiState.sortOrder,
                                            myProfile = uiState.myProfile,
                                            hasContactsPermission = uiState.hasContactsPermission,
                                            onOpenContact = { contactId ->
                                                viewModel.openContactDetailById(contactId)
                                            },
                                            onAddContactClick = { viewModel.openNewContactForm() },
                                            onChangeSortOrder = { order -> viewModel.changeSortOrder(order) },
                                            onSaveMyProfile = { form -> viewModel.saveMyProfile(form) },
                                            onMergeDuplicateGroup = { group -> viewModel.mergeDuplicateGroup(group) },
                                            onImportContactsVcf = {
                                                importVcfLauncher.launch(arrayOf("text/x-vcard", "text/vcard", "*/*"))
                                            },
                                            onExportContactsVcf = {
                                                exportVcfLauncher.launch("contacts_backup.vcf")
                                            },
                                            onManualSyncContacts = { viewModel.triggerManualContactsSync() },
                                            onOpenRecycleBin = { viewModel.openRecycleBinScreen() },
                                            onOpenSettings = { viewModel.openSettingsScreen() },
                                            onOpenPersonalizationStudio = { viewModel.openPersonalizationStudio() },
                                            onRequestContactsPermission = {
                                                contactsPermissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.READ_CONTACTS,
                                                        Manifest.permission.WRITE_CONTACTS
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Smart Notch / Smart Island is temporarily postponed per user request.
        if (false && smartIslandState.isIslandVisible && !smartIslandState.isSystemOverlayShowing) {
            if (smartIslandState.expansionMode == SmartIslandExpansionMode.EXPANDED) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            CallSmartIslandManager.collapseIsland()
                        }
                        .testTag("smart_island_outside_tap_scrim")
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CallSmartIslandHost(
                    islandState = smartIslandState,
                    onAnswerCall = { CallStateManager.answerRingingCall(context) },
                    onDeclineOrEndCall = { CallStateManager.rejectOrDisconnectCall(context) },
                    onToggleSpeaker = { CallStateManager.toggleSpeakerphone() },
                    onToggleMute = { CallStateManager.toggleMute() },
                    onExpandIsland = { CallSmartIslandManager.expandIsland() },
                    onCollapseIsland = { CallSmartIslandManager.collapseIsland() },
                    onDismissIncomingKeepRinging = { CallStateManager.dismissIncomingBannerKeepRinging() },
                    onOpenFullScreenCall = { CallSmartIslandManager.openFullScreenCallUi(context) },
                    onUpdateLongPressProgress = { progress, active ->
                        CallSmartIslandManager.updateLongPressProgress(progress, active)
                    },
                    onCancelLongPressProgress = {
                        CallSmartIslandManager.cancelLongPressProgress()
                    }
                )

                if (activeCall != null &&
                    !smartIslandState.hasOverlayPermission &&
                    !smartIslandState.overlayPermissionPromptDismissedInSession
                ) {
                    Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                        SmartIslandOverlayPermissionBanner(
                            onGrantClick = {
                                try {
                                    val overlayIntent = CallSmartIslandManager.createManageOverlayPermissionIntent(context)
                                    context.startActivity(overlayIntent)
                                } catch (e: Exception) {
                                    viewModel.showMessage("Unable to open Overlay settings: ${e.localizedMessage ?: "error"}")
                                }
                            },
                            onDismissClick = {
                                CallSmartIslandManager.setOverlayPromptDismissedInSession(true)
                            }
                        )
                    }
                }
            }
        }

        // First-launch 3-page Onboarding overlay (also replayable from Settings)
        AnimatedVisibility(
            visible = uiState.showOnboarding,
            enter = fadeIn(animationSpec = tween(240)),
            exit = fadeOut(animationSpec = tween(220))
        ) {
            OnboardingScreen(
                onFinish = { viewModel.completeOnboarding() }
            )
        }
    }

    // Dual SIM Outgoing Call Picker Dialog
    pendingSimPickerState?.let { pickerReq ->
        SimSelectionDialog(
            targetNumber = pickerReq.number,
            availableSims = pickerReq.availableSims,
            headerNotice = pickerReq.headerNotice,
            onSelectSim = { chosenSim ->
                pendingSimPickerState = null
                placeResolvedCall(
                    rawNumber = pickerReq.number,
                    phoneAccountHandle = chosenSim.handle,
                    isVideo = pickerReq.isVideo
                )
            },
            onDismiss = {
                pendingSimPickerState = null
            }
        )
    }

    // First-Launch Default Phone App Explanation & RoleManager Prompt (shown after Onboarding)
    if (uiState.showFirstLaunchRoleDialog && !uiState.isDefaultDialer && !uiState.showOnboarding) {
        val cardBg = MaterialTheme.colorScheme.background
        val textPrimary = MaterialTheme.colorScheme.onBackground
        val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant

        AlertDialog(
            onDismissRequest = { viewModel.dismissFirstLaunchRoleDialog() },
            shape = RoundedCornerShape(22.dp),
            containerColor = cardBg,
            title = {
                Text(
                    text = stringResource(R.string.default_dialer_prompt_title),
                    color = textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.default_dialer_prompt_body),
                        color = textSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Current status: Not default phone app",
                        color = textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { requestDefaultDialerRole() },
                    colors = ButtonDefaults.buttonColors(containerColor = ColorOsGreen),
                    modifier = Modifier.testTag("dialog_set_default_dialer_btn")
                ) {
                    Text(stringResource(R.string.set_as_default), color = ColorOsWhite)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissFirstLaunchRoleDialog()
                        val perms = buildFullDialerRuntimePermissions(
                            sdkInt = Build.VERSION.SDK_INT,
                            includeOptionalPhoneNumbersAndBluetooth = false
                        )
                        corePermissionsLauncher.launch(perms.toTypedArray())
                    },
                    modifier = Modifier.testTag("dialog_continue_limited_btn")
                ) {
                    Text(
                        text = stringResource(R.string.continue_limited),
                        color = textSecondary
                    )
                }
            }
        )
    }
}

internal fun buildStartupCallRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
    val perms = mutableListOf(
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.READ_CALL_LOG
    )
    if (sdkInt >= Build.VERSION_CODES.O) {
        perms.add(Manifest.permission.ANSWER_PHONE_CALLS)
        perms.add(Manifest.permission.READ_PHONE_NUMBERS)
    }
    if (sdkInt >= Build.VERSION_CODES.S) {
        perms.add(Manifest.permission.BLUETOOTH_CONNECT)
    }
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
        perms.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return perms
}

internal fun buildFullDialerRuntimePermissions(
    sdkInt: Int = Build.VERSION.SDK_INT,
    includeOptionalPhoneNumbersAndBluetooth: Boolean = true
): List<String> {
    val perms = mutableListOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.CALL_PHONE
    )
    if (sdkInt >= Build.VERSION_CODES.O) {
        perms.add(Manifest.permission.ANSWER_PHONE_CALLS)
        if (includeOptionalPhoneNumbersAndBluetooth) {
            perms.add(Manifest.permission.READ_PHONE_NUMBERS)
        }
    }
    if (includeOptionalPhoneNumbersAndBluetooth && sdkInt >= Build.VERSION_CODES.S) {
        perms.add(Manifest.permission.BLUETOOTH_CONNECT)
    }
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
        perms.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return perms
}

internal fun buildPlaceCallRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
    val perms = mutableListOf(
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_PHONE_STATE
    )
    if (sdkInt >= Build.VERSION_CODES.O) {
        perms.add(Manifest.permission.ANSWER_PHONE_CALLS)
    }
    return perms
}

private data class PendingCallPermissionRequest(
    val number: String,
    val phoneAccountHandle: PhoneAccountHandle?,
    val isVideo: Boolean = false
)

private data class PendingSimPickerState(
    val number: String,
    val isVideo: Boolean = false,
    val availableSims: List<SimAccountInfo>,
    val headerNotice: String? = null
)
