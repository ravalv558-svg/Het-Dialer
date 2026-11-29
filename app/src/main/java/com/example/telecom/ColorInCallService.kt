package com.example.telecom

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.ActiveCallUiState
import com.example.ui.screens.IncomingCallPresentationMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class ColorInCallService : InCallService() {

    companion object {
        private const val TAG = "ColorInCallService"
        const val CHANNEL_INCOMING_CALL_ID = "het_phone_incoming_call_high_v4"
        const val CHANNEL_ONGOING_CALL_ID = "het_phone_ongoing_call_v5"
        private const val LEGACY_CHANNEL_ONGOING_CALL_ID = "het_phone_ongoing_call_v4"
        @VisibleForTesting
        internal const val NOTIFICATION_ID = 1001
        private const val REQ_OPEN_ACTIVE_CALL = 2001
        private const val REQ_ANSWER_CALL = 2002
        private const val REQ_DECLINE_CALL = 2003
        private const val REQ_OPEN_FULL_INCOMING = 2004
        private const val REQ_RESTORE_BANNER = 2005
        private const val REQ_TOGGLE_SPEAKER = 2006
        private const val REQ_TOGGLE_MUTE = 2007
        private const val REQ_RESTORE_INCOMING_NOTIFICATION = 2008
        private const val REQ_OPEN_INCOMING_CONTENT = 2009

        private const val CUSTOM_INCOMING_CHANNEL_PREFIX = "${CHANNEL_INCOMING_CALL_ID}_cfg_"

        /**
         * Ensures the incoming-call and ongoing-call notification channels exist and reflect
         * the user's selected ringtone and vibrate-on-ring preferences (plus any contact-specific
         * custom ringtone) while strictly respecting Android NotificationChannel blocks and DND.
         *
         * Returns the active incoming-call channel ID to use for incoming call notifications.
         */
        fun ensureNotificationChannels(
            context: Context,
            contactCustomRingtoneUri: String? = null
        ): String {
            val activeIncomingChannelId = CallSettingsController.resolveActiveIncomingCallChannelId(
                context = context,
                contactCustomRingtoneUri = contactCustomRingtoneUri
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return activeIncomingChannelId

                val ringtoneAudioAttrs = try {
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                } catch (_: Throwable) {
                    null
                }

                // Respect user-disabled incoming-call channel: never bypass IMPORTANCE_NONE by
                // silently switching to a freshly enabled channel ID.
                val existingBaseChannel = try {
                    nm.getNotificationChannel(CHANNEL_INCOMING_CALL_ID)
                } catch (_: Throwable) {
                    null
                }
                val isBaseChannelBlockedByUser =
                    existingBaseChannel != null && existingBaseChannel.importance == NotificationManager.IMPORTANCE_NONE

                val defaultRingtoneUri = CallSettingsController.getSystemDefaultRingtoneUri()
                if (existingBaseChannel == null) {
                    val baseIncomingChannel = NotificationChannel(
                        CHANNEL_INCOMING_CALL_ID,
                        "Incoming Calls",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Displays incoming calls, heads-up call alerts, and Answer/Decline controls"
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                        if (defaultRingtoneUri != null && ringtoneAudioAttrs != null) {
                            setSound(defaultRingtoneUri, ringtoneAudioAttrs)
                        }
                        enableVibration(true)
                        vibrationPattern = CallSettingsController.INCOMING_RING_VIBRATION_PATTERN
                        setShowBadge(true)
                    }
                    nm.createNotificationChannel(baseIncomingChannel)
                }

                // If the base channel is explicitly blocked by the user, honor that restriction.
                val effectiveChannelId = if (isBaseChannelBlockedByUser) {
                    CHANNEL_INCOMING_CALL_ID
                } else {
                    activeIncomingChannelId
                }

                if (effectiveChannelId != CHANNEL_INCOMING_CALL_ID) {
                    val existingCustomChannel = try {
                        nm.getNotificationChannel(effectiveChannelId)
                    } catch (_: Throwable) {
                        null
                    }
                    if (existingCustomChannel == null) {
                        val effectiveRingtoneUri = CallSettingsController.resolveEffectiveIncomingRingtoneUri(
                            context = context,
                            contactCustomRingtoneUri = contactCustomRingtoneUri,
                            verifyLoadable = false
                        )
                        val vibrateOnRing = CallSettingsController.isVibrateOnRingEnabled(context)
                        val customIncomingChannel = NotificationChannel(
                            effectiveChannelId,
                            "Incoming Calls",
                            NotificationManager.IMPORTANCE_HIGH
                        ).apply {
                            description = "Displays incoming calls using your selected HET Dialer ringtone and vibration settings"
                            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                            if (effectiveRingtoneUri != null && ringtoneAudioAttrs != null) {
                                setSound(effectiveRingtoneUri, ringtoneAudioAttrs)
                            }
                            enableVibration(vibrateOnRing)
                            vibrationPattern = if (vibrateOnRing) {
                                CallSettingsController.INCOMING_RING_VIBRATION_PATTERN
                            } else {
                                null
                            }
                            setShowBadge(true)
                        }
                        nm.createNotificationChannel(customIncomingChannel)
                    }
                }

                // Clean up obsolete preference-generated incoming channels that are no longer active
                // (never deleting a channel explicitly blocked by the user).
                try {
                    nm.notificationChannels.orEmpty().forEach { ch ->
                        if (ch.id.startsWith(CUSTOM_INCOMING_CHANNEL_PREFIX) &&
                            ch.id != effectiveChannelId &&
                            ch.importance != NotificationManager.IMPORTANCE_NONE
                        ) {
                            nm.deleteNotificationChannel(ch.id)
                        }
                    }
                } catch (_: Throwable) {
                }

                // Ongoing active call status channel with IMPORTANCE_DEFAULT (silent) so Android keeps
                // the CallStyle active-call status bar chip and shade controls visible without alerting.
                val ongoingCallChannel = NotificationChannel(
                    CHANNEL_ONGOING_CALL_ID,
                    "Ongoing Calls",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Shows ongoing call status and call controls"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }

                nm.createNotificationChannel(ongoingCallChannel)
                try {
                    nm.deleteNotificationChannel(LEGACY_CHANNEL_ONGOING_CALL_ID)
                } catch (_: Throwable) {
                }
                return effectiveChannelId
            }
            return activeIncomingChannelId
        }

        /**
         * Resolves the foreground service type mask for [ColorInCallService]:
         * - API 24-29 (Android 7-10): returns `null` so the 2-argument `startForeground(id, notif)`
         *   API is called directly (`FOREGROUND_SERVICE_TYPE_PHONE_CALL` did not exist before API 30).
         * - API 30+ (Android 11+): returns `FOREGROUND_SERVICE_TYPE_PHONE_CALL`, combined with
         *   `FOREGROUND_SERVICE_TYPE_MICROPHONE` when call recording is active with mic permission.
         */
        @VisibleForTesting
        internal fun resolveForegroundServiceTypes(
            sdkInt: Int = Build.VERSION.SDK_INT,
            includeMicrophoneType: Boolean = false,
            hasMicPermission: Boolean = false
        ): Int? {
            if (sdkInt < Build.VERSION_CODES.R) return null
            return if (includeMicrophoneType && hasMicPermission) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null
    private var followUpLaunchJob: Job? = null
    private var hasInCallWindowBeenShownForCurrentCall = false
    private var isHandlingOnCallAdded = false
    private var isLaunchingInCallWindow = false
    private var isServiceInForeground = false
    private var isMicrophoneForegroundTypeActive = false
    @VisibleForTesting
    internal var lastAppliedForegroundServiceTypes: Int? = null
    private var lastPostedNotificationSignature: String? = null
    private var lastAutoPresentedCallId: String? = null
    private var incomingAlertCallId: String? = null
    private var incomingAlertWhenMs: Long = 0L
    private var hasSeenNotificationInActiveList = false
    private var smartIslandOverlayController: SmartIslandOverlayWindowController? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            CallStateManager.onExternalAudioDevicesChanged(applicationContext)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            CallStateManager.onExternalAudioDevicesChanged(applicationContext)
        }
    }

    override fun onCreate() {
        super.onCreate()
        smartIslandOverlayController = SmartIslandOverlayWindowController(applicationContext)
        CallSmartIslandManager.refreshOverlayPermissionState(applicationContext)
        ensureNotificationChannels(this)
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        } catch (_: Throwable) {
        }
        startObservingCallState()
    }

    override fun onBind(intent: Intent?): IBinder? {
        ensureNotificationChannels(this)
        CallStateManager.attachService(this)
        CallSmartIslandManager.refreshOverlayPermissionState(applicationContext)
        startObservingCallState()
        return super.onBind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        followUpLaunchJob?.cancel()
        CallStateManager.detachService(this)
        syncSmartIslandImmediate()
        hasInCallWindowBeenShownForCurrentCall = false
        isHandlingOnCallAdded = false
        isLaunchingInCallWindow = false
        lastAutoPresentedCallId = null
        stopForegroundAndCancelNotification()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        followUpLaunchJob?.cancel()
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Throwable) {
        }
        smartIslandOverlayController?.detachOverlay()
        smartIslandOverlayController = null
        hasInCallWindowBeenShownForCurrentCall = false
        isHandlingOnCallAdded = false
        isLaunchingInCallWindow = false
        lastAutoPresentedCallId = null
        stopForegroundAndCancelNotification()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        ensureNotificationChannels(this)
        hasInCallWindowBeenShownForCurrentCall = CallStateManager.isInCallActivityVisible.value
        CallStateManager.resetMinimizedStateForNewCall()

        isHandlingOnCallAdded = true
        try {
            CallStateManager.attachService(this)
            CallStateManager.onCallAdded(applicationContext, call)
        } finally {
            isHandlingOnCallAdded = false
        }

        val uiState = CallStateManager.activeCallUiState.value
        val isAlreadyVisible = CallStateManager.isInCallActivityVisible.value
        lastAutoPresentedCallId = uiState?.callId

        // 1. Immediately publish the valid incoming/outgoing call notification and promote
        //    ColorInCallService to FOREGROUND_SERVICE_TYPE_PHONE_CALL FIRST.
        if (uiState != null) {
            updateCallNotification(
                uiState = uiState,
                isBannerDismissedBySwipe = false,
                isInCallWindowVisible = isAlreadyVisible,
                isInitialAlert = true
            )
        }

        // 2. Launch the Full-Screen Call Activity (InCallActivity) only for outgoing/active calls
        //    (never launch the custom full-screen incoming call UI when a call is ringing).
        if (!isAlreadyVisible && uiState != null && !uiState.isRinging) {
            launchInCallWindow(
                compactIncomingOnly = false,
                initialIncomingMode = IncomingCallPresentationMode.FULL_SCREEN
            )
        }

        // 3. Synchronize Smart Island state (never suppressing or covering the incoming/outgoing call UI).
        syncSmartIslandImmediate()
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        CallStateManager.onCallRemoved(call)
        syncSmartIslandImmediate()
        if (calls.isEmpty()) {
            followUpLaunchJob?.cancel()
            hasInCallWindowBeenShownForCurrentCall = false
            isLaunchingInCallWindow = false
            lastAutoPresentedCallId = null
            stopForegroundAndCancelNotification()
        }
    }

    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        CallStateManager.onAudioStateChanged(audioState)
        syncSmartIslandImmediate()
    }

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            CallStateManager.onPlatformCallEndpointChanged(callEndpoint)
            syncSmartIslandImmediate()
        }
    }

    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            CallStateManager.onPlatformAvailableCallEndpointsChanged(availableEndpoints)
            syncSmartIslandImmediate()
        }
    }

    /**
     * Invoked when Telecom reports a state transition on an active or newly placed call.
     */
    fun onTelecomCallStateChanged(call: Call, state: Int) {
        syncSmartIslandImmediate()
        val uiState = CallStateManager.activeCallUiState.value ?: return
        val isVisible = CallStateManager.isInCallActivityVisible.value
        val userMinimized = CallStateManager.hasUserMinimizedCurrentCall.value

        val shouldEnsureFullScreenVisible =
            (state == Call.STATE_DIALING ||
                state == Call.STATE_CONNECTING ||
                state == Call.STATE_ACTIVE) &&
                !isVisible &&
                !userMinimized &&
                !hasInCallWindowBeenShownForCurrentCall &&
                !isLaunchingInCallWindow

        if (shouldEnsureFullScreenVisible) {
            updateCallNotification(
                uiState = uiState,
                isBannerDismissedBySwipe = CallStateManager.isBannerDismissedBySwipe.value,
                isInCallWindowVisible = false,
                isInitialAlert = false
            )
            launchInCallWindow(
                compactIncomingOnly = false,
                initialIncomingMode = IncomingCallPresentationMode.FULL_SCREEN
            )
        }
    }

    private fun computeElapsedCallSeconds(callState: ActiveCallUiState?): Long {
        if (callState == null) return 0L
        if (callState.state != Call.STATE_ACTIVE && callState.state != Call.STATE_HOLDING) return 0L
        val baseMillis = callState.connectTimeMillis
        if (baseMillis <= 0L) return 0L
        return ((System.currentTimeMillis() - baseMillis) / 1000L).coerceAtLeast(0L)
    }

    private fun syncSmartIslandImmediate() {
        val callState = CallStateManager.activeCallUiState.value
        val recState = CallRecordingManager.sessionState.value
        val aiState = AiAssistantUiState()
        val dismissed = CallStateManager.isBannerDismissedBySwipe.value
        val isInCallVisible = CallStateManager.isInCallActivityVisible.value
        val elapsedSec = computeElapsedCallSeconds(callState)

        CallSmartIslandManager.onExternalStatesUpdated(
            callState = callState,
            recordingState = recState,
            aiState = aiState,
            isBannerDismissedBySwipe = dismissed,
            elapsedCallSeconds = elapsedSec,
            isFullScreenCallUiVisible = isInCallVisible
        )

        // Smart Island / Smart Notch is currently disabled:
        // keep the cross-app overlay detached without running any periodic polling loop.
        smartIslandOverlayController?.syncOverlayVisibility(false)
    }

    private fun ensureCallNotificationStillPresentInShade() {
        if (isHandlingOnCallAdded || !hasSeenNotificationInActiveList) return
        val uiState = CallStateManager.activeCallUiState.value ?: return
        if (uiState.state == Call.STATE_DISCONNECTED || uiState.state == Call.STATE_DISCONNECTING) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val stillPresent = try {
            nm.activeNotifications.any { it.id == NOTIFICATION_ID }
        } catch (_: Throwable) {
            true
        }
        if (!stillPresent) {
            updateCallNotification(
                uiState = uiState,
                isBannerDismissedBySwipe = true,
                isInCallWindowVisible = CallStateManager.isInCallActivityVisible.value,
                isInitialAlert = false,
                forceRepost = true
            )
        }
    }

    /**
     * Synchronously hides the Smart Island overlay when [InCallActivity] becomes visible
     * and restores it when [InCallActivity] leaves the foreground.
     */
    fun onInCallActivityVisibilityChanged(visible: Boolean) {
        if (visible) {
            hasInCallWindowBeenShownForCurrentCall = true
            isLaunchingInCallWindow = false
            followUpLaunchJob?.cancel()
        }

        CallSmartIslandManager.setFullScreenCallUiVisible(visible)
        syncSmartIslandImmediate()

        val currentCall = CallStateManager.activeCallUiState.value
        if (currentCall != null) {
            updateCallNotification(
                uiState = currentCall,
                isBannerDismissedBySwipe = CallStateManager.isBannerDismissedBySwipe.value,
                isInCallWindowVisible = visible,
                isInitialAlert = false
            )
        }
    }

    /**
     * Called when the user swipes UP on the incoming-call banner/island to dismiss it
     * while keeping the incoming call ringing.
     */
    fun onBannerDismissedBySwipeUp() {
        followUpLaunchJob?.cancel()
        isLaunchingInCallWindow = false
        syncSmartIslandImmediate()
        val currentCall = CallStateManager.activeCallUiState.value
        if (currentCall != null) {
            updateCallNotification(
                uiState = currentCall,
                isBannerDismissedBySwipe = true,
                isInCallWindowVisible = false,
                isInitialAlert = false,
                forceRepost = true
            )
        }
    }

    /**
     * Called when the system removes or swipes away the incoming-call notification while the call
     * is still ringing. Restores the notification to the shade silently so Answer/Decline remain accessible.
     */
    fun onIncomingNotificationDismissedBySwipe() {
        val currentCall = CallStateManager.activeCallUiState.value ?: return
        if (!(currentCall.isRinging || currentCall.isWaitingCallRinging)) return
        updateCallNotification(
            uiState = currentCall,
            isBannerDismissedBySwipe = true,
            isInCallWindowVisible = CallStateManager.isInCallActivityVisible.value,
            isInitialAlert = false,
            forceRepost = true
        )
    }

    /**
     * Requests presenting the incoming call UI in either compact banner or full-screen mode.
     * Custom incoming call screen is disabled; ringing calls use only the native notification.
     */
    fun requestPresentIncomingUi(compactIncomingOnly: Boolean) {
        val currentCall = CallStateManager.activeCallUiState.value ?: return
        if (!currentCall.isRinging) {
            requestPresentActiveCallUi()
            return
        }
        updateCallNotification(
            uiState = currentCall,
            isBannerDismissedBySwipe = CallStateManager.isBannerDismissedBySwipe.value,
            isInCallWindowVisible = false,
            isInitialAlert = false
        )
    }

    /**
     * Presents the Full-Screen Active Call Screen (`InCallActivity`) when an incoming call is answered,
     * an outgoing call is placed, or the user performs a 3-second long press on the Call Smart Island.
     */
    fun requestPresentActiveCallUi() {
        val currentCall = CallStateManager.activeCallUiState.value ?: return
        if (currentCall.isRinging) {
            return
        }
        followUpLaunchJob?.cancel()
        CallStateManager.resetMinimizedStateForNewCall()
        updateCallNotification(
            uiState = currentCall,
            isBannerDismissedBySwipe = CallStateManager.isBannerDismissedBySwipe.value,
            isInCallWindowVisible = CallStateManager.isInCallActivityVisible.value,
            isInitialAlert = !CallStateManager.isInCallActivityVisible.value
        )
        launchInCallWindow(
            compactIncomingOnly = false,
            initialIncomingMode = IncomingCallPresentationMode.FULL_SCREEN
        )
    }

    private fun startObservingCallState() {
        if (stateCollectorJob?.isActive == true) return
        stateCollectorJob = serviceScope.launch {
            var wasRingingPreviously = false
            combine(
                CallStateManager.activeCallUiState,
                CallStateManager.isBannerDismissedBySwipe,
                CallStateManager.isInCallActivityVisible,
                CallRecordingManager.sessionState
            ) { uiState, isDismissed, isVisible, _ ->
                Triple(uiState, isDismissed, isVisible)
            }.collectLatest { (uiState, isDismissed, isVisible) ->
                syncSmartIslandImmediate()
                if (uiState == null) {
                    wasRingingPreviously = false
                    lastAutoPresentedCallId = null
                    hasInCallWindowBeenShownForCurrentCall = false
                    isLaunchingInCallWindow = false
                    followUpLaunchJob?.cancel()
                    stopForegroundAndCancelNotification()
                } else {
                    if (isHandlingOnCallAdded) {
                        wasRingingPreviously = uiState.isRinging
                        return@collectLatest
                    }

                    val isNewCallId = uiState.callId != lastAutoPresentedCallId
                    val transitionedFromRingingToActive = wasRingingPreviously && !uiState.isRinging
                    wasRingingPreviously = uiState.isRinging

                    if (isNewCallId) {
                        lastAutoPresentedCallId = uiState.callId
                        hasInCallWindowBeenShownForCurrentCall = isVisible
                    }

                    if (transitionedFromRingingToActive ||
                        (isNewCallId && !isVisible && !CallStateManager.hasUserMinimizedCurrentCall.value)
                    ) {
                        CallStateManager.resetMinimizedStateForNewCall()
                        updateCallNotification(
                            uiState = uiState,
                            isBannerDismissedBySwipe = isDismissed,
                            isInCallWindowVisible = isVisible,
                            isInitialAlert = !isVisible
                        )
                        if (!uiState.isRinging && !isVisible && !isLaunchingInCallWindow) {
                            launchInCallWindow(
                                compactIncomingOnly = false,
                                initialIncomingMode = IncomingCallPresentationMode.FULL_SCREEN
                            )
                        }
                    } else {
                        updateCallNotification(
                            uiState = uiState,
                            isBannerDismissedBySwipe = isDismissed,
                            isInCallWindowVisible = isVisible,
                            isInitialAlert = false
                        )
                    }
                }
            }
        }
    }

    private fun buildInCallActivityIntent(
        compactIncomingOnly: Boolean,
        initialIncomingMode: IncomingCallPresentationMode?,
        intentAction: String = InCallActivity.ACTION_OPEN_ACTIVE_CALL,
        openedFromIncomingNotificationTap: Boolean = false
    ): Intent {
        val mode = initialIncomingMode ?: IncomingCallPresentationMode.FULL_SCREEN
        return Intent(this, InCallActivity::class.java).apply {
            action = intentAction
            putExtra(InCallActivity.EXTRA_USER_TAPPED_INCOMING_NOTIFICATION, openedFromIncomingNotificationTap)
            putExtra(InCallActivity.EXTRA_COMPACT_INCOMING_ONLY, compactIncomingOnly)
            putExtra(InCallActivity.EXTRA_FORCE_FULL_ACTIVE_UI, !compactIncomingOnly)
            putExtra(InCallActivity.EXTRA_INITIAL_INCOMING_MODE, mode.name)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
    }

    private fun launchInCallWindow(
        compactIncomingOnly: Boolean,
        initialIncomingMode: IncomingCallPresentationMode? = IncomingCallPresentationMode.FULL_SCREEN
    ): Boolean {
        isLaunchingInCallWindow = true
        val intent = buildInCallActivityIntent(compactIncomingOnly, initialIncomingMode)
        var launchedImmediate = false
        try {
            startActivity(intent)
            launchedImmediate = true
        } catch (_: Throwable) {
            launchedImmediate = sendFullScreenCallPendingIntent(intent)
        }

        // Single clean follow-up check at 550ms: allows lock-screen wake-up and activity transition
        // to complete without overlapping launch interrupts. If InCallActivity has still not reached
        // STARTED/RESUMED, fire the full-screen PendingIntent once and clear isLaunchingInCallWindow.
        followUpLaunchJob?.cancel()
        followUpLaunchJob = serviceScope.launch {
            delay(550L)
            if (CallStateManager.activeCallUiState.value != null &&
                !CallStateManager.isInCallActivityVisible.value &&
                !CallStateManager.hasUserMinimizedCurrentCall.value
            ) {
                sendFullScreenCallPendingIntent(intent)
                delay(250L)
            }
            isLaunchingInCallWindow = false
            syncSmartIslandImmediate()
        }
        return launchedImmediate
    }

    private fun sendFullScreenCallPendingIntent(intent: Intent): Boolean {
        return try {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQ_OPEN_ACTIVE_CALL,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = android.app.ActivityOptions.makeBasic().apply {
                    try {
                        setPendingIntentBackgroundActivityStartMode(
                            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    } catch (_: Throwable) {
                    }
                }
                pendingIntent.send(this, 0, null, null, null, null, options.toBundle())
            } else {
                pendingIntent.send()
            }
            true
        } catch (_: Throwable) {
            try {
                startActivity(intent)
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    private data class IncomingCallerDisplayInfo(
        val title: String,
        val phoneNumber: String,
        val subtitle: String,
        val verificationText: String?
    )

    private fun isDeviceKeyguardLocked(): Boolean {
        return try {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isKeyguardLocked == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun resolveIncomingCallerDisplayInfo(
        uiState: ActiveCallUiState,
        isDeviceLocked: Boolean = false
    ): IncomingCallerDisplayInfo {
        val savedName: String?
        val number: String
        val location: String?
        if (uiState.isWaitingCallRinging) {
            savedName = uiState.waitingCallerName?.trim()?.takeIf { it.isNotEmpty() }
            number = uiState.waitingCallNumber?.trim().orEmpty()
            location = null
        } else {
            savedName = uiState.displayName?.trim()?.takeIf { it.isNotEmpty() }
            number = uiState.number.trim()
            // Avoid exposing optional extra location metadata unnecessarily on a locked screen.
            location = if (isDeviceLocked) null else uiState.locationLabel?.trim()?.takeIf { it.isNotEmpty() }
        }

        val title = savedName ?: number.ifEmpty { "Unknown" }
        val subtitle = when {
            savedName != null && number.isNotEmpty() && !isDeviceLocked -> "Incoming call • $number"
            location != null -> "Incoming call • $location"
            else -> "Incoming call"
        }
        val verificationText = when {
            isDeviceLocked -> null
            savedName != null && number.isNotEmpty() -> number
            location != null -> location
            else -> null
        }
        return IncomingCallerDisplayInfo(
            title = title,
            phoneNumber = number,
            subtitle = subtitle,
            verificationText = verificationText
        )
    }

    private fun resolveCallerSingleLabel(uiState: ActiveCallUiState): String {
        return resolveIncomingCallerDisplayInfo(uiState).title
    }

    @VisibleForTesting
    internal fun buildCallNotification(
        uiState: ActiveCallUiState,
        isBannerDismissedBySwipe: Boolean,
        isInCallWindowVisible: Boolean,
        isInitialAlert: Boolean = false
    ): Notification {
        val isRingingOrWaiting = uiState.isRinging || uiState.isWaitingCallRinging
        val isDeviceLocked = isDeviceKeyguardLocked()
        val callerInfo = resolveIncomingCallerDisplayInfo(uiState, isDeviceLocked = isDeviceLocked)
        val callerSingleTitle = callerInfo.title

        if (isRingingOrWaiting) {
            val alertKey = "${uiState.callId}|${uiState.isWaitingCallRinging}|${callerInfo.phoneNumber}"
            if (incomingAlertCallId != alertKey || incomingAlertWhenMs <= 0L) {
                incomingAlertCallId = alertKey
                incomingAlertWhenMs = System.currentTimeMillis()
            }
        } else {
            incomingAlertCallId = null
            incomingAlertWhenMs = 0L
        }

        val answerIntent = Intent(this, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_ANSWER_CALL
        }
        val answerPendingIntent = PendingIntent.getBroadcast(
            this,
            REQ_ANSWER_CALL,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(this, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_DECLINE_CALL
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            this,
            REQ_DECLINE_CALL,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val restoreIncomingIntent = Intent(this, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_RESTORE_INCOMING_NOTIFICATION
        }
        val restoreIncomingPendingIntent = PendingIntent.getBroadcast(
            this,
            REQ_RESTORE_INCOMING_NOTIFICATION,
            restoreIncomingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val fullScreenCallIntent = buildInCallActivityIntent(
            compactIncomingOnly = false,
            initialIncomingMode = IncomingCallPresentationMode.FULL_SCREEN,
            intentAction = InCallActivity.ACTION_SYSTEM_FULL_SCREEN_ALERT,
            openedFromIncomingNotificationTap = false
        )
        val openFullCallPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_FULL_INCOMING,
            fullScreenCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val incomingContentIntent = buildInCallActivityIntent(
            compactIncomingOnly = false,
            initialIncomingMode = IncomingCallPresentationMode.FULL_SCREEN,
            intentAction = InCallActivity.ACTION_OPEN_INCOMING_FROM_NOTIFICATION,
            openedFromIncomingNotificationTap = true
        )
        val openIncomingContentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_INCOMING_CONTENT,
            incomingContentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val activeCallContentIntent = buildInCallActivityIntent(
            compactIncomingOnly = false,
            initialIncomingMode = IncomingCallPresentationMode.FULL_SCREEN,
            intentAction = InCallActivity.ACTION_OPEN_ACTIVE_CALL,
            openedFromIncomingNotificationTap = false
        )
        val openActiveCallPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_ACTIVE_CALL,
            activeCallContentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val personBuilder = Person.Builder()
            .setName(callerSingleTitle)
            .setImportant(true)
        if (callerInfo.phoneNumber.isNotBlank()) {
            personBuilder.setKey(callerInfo.phoneNumber)
            personBuilder.setUri("tel:${Uri.encode(callerInfo.phoneNumber)}")
        }
        val callerPerson = personBuilder.build()

        return if (isRingingOrWaiting) {
            val activeIncomingChannelId = ensureNotificationChannels(
                context = this,
                contactCustomRingtoneUri = uiState.customRingtoneUri
            )
            val builder = NotificationCompat.Builder(this, activeIncomingChannelId)
                .setSmallIcon(R.drawable.ic_call_answer_white)
                .setContentTitle(callerSingleTitle)
                .setContentText(callerInfo.subtitle)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(!isInitialAlert || isBannerDismissedBySwipe)
                .setShowWhen(true)
                .setWhen(incomingAlertWhenMs)
                .setContentIntent(openIncomingContentPendingIntent)
                .setDeleteIntent(restoreIncomingPendingIntent)
                .addPerson(callerPerson)

            // Pre-Oreo (API 24-25): apply configured ringtone and vibrate-on-ring directly
            // on NotificationCompat.Builder while respecting DND and ringer mode restrictions.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                val effectiveRingtone = CallSettingsController.resolveEffectiveIncomingRingtoneUri(
                    context = this,
                    contactCustomRingtoneUri = uiState.customRingtoneUri,
                    verifyLoadable = false
                )
                if (effectiveRingtone != null &&
                    CallSettingsController.isIncomingSoundAllowedBySystem(this, activeIncomingChannelId)
                ) {
                    builder.setSound(effectiveRingtone, AudioManager.STREAM_RING)
                } else {
                    builder.setSound(null)
                }
                if (CallSettingsController.isIncomingVibrationAllowed(this, activeIncomingChannelId)) {
                    builder.setVibrate(CallSettingsController.INCOMING_RING_VIBRATION_PATTERN)
                } else {
                    builder.setVibrate(longArrayOf(0L))
                }
            }

            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) {
                // Per Android CallStyle compatibility guidance, colorized + foreground service
                // promotes incoming call notifications on API 24-30 to match API 31+ CallStyle rank.
                builder.setColorized(true)
                builder.setColor(0xFF0E223D.toInt())
                // NotificationCompat.CallStyle overwrites contentText with generic "Incoming call" on API <= 30;
                // setSubText keeps the phone number / verification label visible alongside caller name.
                if (!callerInfo.verificationText.isNullOrBlank()) {
                    builder.setSubText(callerInfo.verificationText)
                }
            }

            if (isInitialAlert && !isBannerDismissedBySwipe) {
                // Attach fullScreenIntent for genuine incoming calls on BOTH locked and unlocked
                // screens whenever Android 14+ USE_FULL_SCREEN_INTENT permission is granted.
                if (canUseFullScreenCallIntent()) {
                    builder.setFullScreenIntent(openFullCallPendingIntent, true)
                } else {
                    Log.w(
                        TAG,
                        "Full-screen incoming-call intent unavailable (canUseFullScreenIntent=false); falling back to standard high-priority CallStyle notification."
                    )
                }
            }

            try {
                val callStyle = NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declinePendingIntent,
                    answerPendingIntent
                )
                if (!callerInfo.verificationText.isNullOrBlank()) {
                    callStyle.setVerificationText(callerInfo.verificationText)
                }
                builder.setStyle(callStyle)
            } catch (_: Throwable) {
                builder.addAction(
                    R.drawable.ic_call_end_white,
                    "Decline",
                    declinePendingIntent
                )
                builder.addAction(
                    R.drawable.ic_call_answer_white,
                    "Answer",
                    answerPendingIntent
                )
            }

            builder.build().apply {
                flags = flags or Notification.FLAG_ONGOING_EVENT
            }
        } else {
            val speakerIntent = Intent(this, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_TOGGLE_SPEAKER_CALL
            }
            val speakerPendingIntent = PendingIntent.getBroadcast(
                this,
                REQ_TOGGLE_SPEAKER,
                speakerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val muteIntent = Intent(this, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_TOGGLE_MUTE_CALL
            }
            val mutePendingIntent = PendingIntent.getBroadcast(
                this,
                REQ_TOGGLE_MUTE,
                muteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val statusLabel = when {
                uiState.isRecordingActive -> "Recording active • Tap for Call Screen"
                uiState.state == Call.STATE_HOLDING -> "Call on hold"
                uiState.state == Call.STATE_DIALING || uiState.state == Call.STATE_CONNECTING -> "Calling..."
                else -> "Ongoing call"
            }

            val builder = NotificationCompat.Builder(this, CHANNEL_ONGOING_CALL_ID)
                .setSmallIcon(R.drawable.ic_call_answer_white)
                .setContentTitle(callerSingleTitle)
                .setContentText(statusLabel)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(false)
                .setContentIntent(openActiveCallPendingIntent)
                .addPerson(callerPerson)

            if (uiState.state == Call.STATE_ACTIVE && uiState.connectTimeMillis > 0L) {
                builder.setUsesChronometer(true)
                builder.setShowWhen(true)
                builder.setWhen(uiState.connectTimeMillis)
            }

            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) {
                builder.setColorized(true)
                builder.setColor(0xFF0E223D.toInt())
                if (!callerInfo.verificationText.isNullOrBlank()) {
                    builder.setSubText(callerInfo.verificationText)
                }
            }

            try {
                val ongoingStyle = NotificationCompat.CallStyle.forOngoingCall(
                    callerPerson,
                    declinePendingIntent
                )
                if (!callerInfo.verificationText.isNullOrBlank()) {
                    ongoingStyle.setVerificationText(callerInfo.verificationText)
                }
                builder.setStyle(ongoingStyle)
            } catch (_: Throwable) {
                builder.addAction(R.drawable.ic_call_end_white, "End Call", declinePendingIntent)
            }

            builder.addAction(
                R.drawable.ic_call_answer_white,
                if (uiState.isSpeakerOn) "Speaker: ON" else "Speaker",
                speakerPendingIntent
            )
            builder.addAction(
                R.drawable.ic_call_answer_white,
                if (uiState.isMuted) "Unmute" else "Mute",
                mutePendingIntent
            )

            builder.build().apply {
                flags = flags or Notification.FLAG_ONGOING_EVENT
            }
        }
    }

    @VisibleForTesting
    internal fun canUseFullScreenCallIntent(): Boolean {
        return IncomingCallPermissionHelper.canUseFullScreenIntent(this)
    }

    @VisibleForTesting
    internal fun evaluateIncomingCallPermissions(): IncomingCallPermissionStatus {
        return IncomingCallPermissionHelper.evaluate(this)
    }

    @VisibleForTesting
    internal fun updateCallNotification(
        uiState: ActiveCallUiState,
        isBannerDismissedBySwipe: Boolean,
        isInCallWindowVisible: Boolean,
        isInitialAlert: Boolean = false,
        forceRepost: Boolean = false
    ) {
        try {
            val activeChannelId = ensureNotificationChannels(this, uiState.customRingtoneUri)
            val permissionStatus = evaluateIncomingCallPermissions()
            if (!permissionStatus.canPostIncomingCallNotifications) {
                Log.w(
                    TAG,
                    "Incoming-call notifications are disabled or POST_NOTIFICATIONS is denied; reliable notification presentation cannot be guaranteed."
                )
            }

            val isRingingOrWaiting = uiState.isRinging || uiState.isWaitingCallRinging
            val callerInfo = resolveIncomingCallerDisplayInfo(
                uiState = uiState,
                isDeviceLocked = isDeviceKeyguardLocked()
            )
            val signature = buildString {
                append(uiState.callId)
                append('|').append(uiState.state)
                append('|').append(isRingingOrWaiting)
                append('|').append(callerInfo.title)
                append('|').append(callerInfo.phoneNumber)
                append('|').append(uiState.locationLabel.orEmpty())
                append('|').append(uiState.customRingtoneUri.orEmpty())
                append('|').append(activeChannelId)
                append('|').append(uiState.isSpeakerOn)
                append('|').append(uiState.isBluetoothOn)
                append('|').append(uiState.activeAudioEndpoint.id)
                append('|').append(uiState.isMuted)
                append('|').append(uiState.isRecordingActive)
                append('|').append(isInCallWindowVisible)
                append('|').append(isBannerDismissedBySwipe)
                append('|').append(permissionStatus.canUseFullScreenIntent)
                append('|').append(permissionStatus.canPostIncomingCallNotifications)
            }

            if (!forceRepost && !isInitialAlert && isServiceInForeground && signature == lastPostedNotificationSignature) {
                return
            }
            lastPostedNotificationSignature = signature

            val notification = buildCallNotification(
                uiState = uiState,
                isBannerDismissedBySwipe = isBannerDismissedBySwipe,
                isInCallWindowVisible = isInCallWindowVisible,
                isInitialAlert = isInitialAlert
            )
            promoteForegroundOrNotify(
                notification = notification,
                forceNotify = forceRepost,
                includeMicrophoneType = uiState.isRecordingActive,
                canPostNotifications = permissionStatus.canPostIncomingCallNotifications
            )
        } catch (_: Exception) {
        }
    }

    /**
     * Synchronously promotes [ColorInCallService] to `phoneCall|microphone` foreground service types
     * BEFORE starting call audio capture, and downgrades back to `phoneCall` when recording stops.
     * Returns true when the requested foreground service state is satisfied.
     */
    fun ensureMicrophoneForegroundForRecording(enable: Boolean): Boolean {
        val permissionStatus = evaluateIncomingCallPermissions()
        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (enable && !hasMicPermission) {
            return false
        }

        val currentUi = CallStateManager.activeCallUiState.value
        val notification = if (currentUi != null) {
            buildCallNotification(
                uiState = currentUi.copy(isRecordingActive = enable),
                isBannerDismissedBySwipe = CallStateManager.isBannerDismissedBySwipe.value,
                isInCallWindowVisible = CallStateManager.isInCallActivityVisible.value,
                isInitialAlert = false
            )
        } else {
            ensureNotificationChannels(this)
            NotificationCompat.Builder(this, CHANNEL_ONGOING_CALL_ID)
                .setSmallIcon(R.drawable.ic_call_answer_white)
                .setContentTitle(if (enable) "Call recording active" else "Ongoing call")
                .setContentText(
                    if (enable) "HET Dialer is recording call audio" else "Return to active call"
                )
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
        }

        promoteForegroundOrNotify(
            notification = notification,
            forceNotify = false,
            includeMicrophoneType = enable,
            canPostNotifications = permissionStatus.canPostIncomingCallNotifications
        )

        return if (enable) {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R || isMicrophoneForegroundTypeActive
        } else {
            !isMicrophoneForegroundTypeActive
        }
    }

    private fun promoteForegroundOrNotify(
        notification: Notification,
        forceNotify: Boolean = false,
        includeMicrophoneType: Boolean = false,
        canPostNotifications: Boolean = true
    ) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        var postedViaForeground = false
        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val fgsTypes = resolveForegroundServiceTypes(
            sdkInt = Build.VERSION.SDK_INT,
            includeMicrophoneType = includeMicrophoneType,
            hasMicPermission = hasMicPermission
        )
        val wantsMicForegroundType = fgsTypes != null &&
            (fgsTypes and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) != 0

        val needsForegroundUpdate = !isServiceInForeground ||
            (wantsMicForegroundType != isMicrophoneForegroundTypeActive)

        if (needsForegroundUpdate) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && fgsTypes != null) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        fgsTypes
                    )
                    lastAppliedForegroundServiceTypes = fgsTypes
                } else {
                    // Android 7-10 (API 24-29): FOREGROUND_SERVICE_TYPE_PHONE_CALL does not exist before API 30.
                    startForeground(NOTIFICATION_ID, notification)
                    lastAppliedForegroundServiceTypes = null
                }
                isServiceInForeground = true
                isMicrophoneForegroundTypeActive = wantsMicForegroundType
                postedViaForeground = true
            } catch (_: Exception) {
                // On Android 11+ (API 30+), if starting with MICROPHONE type is blocked by OS background
                // FGS restrictions, fall back cleanly to PHONE_CALL type without relying on exceptions for API < 30.
                if (wantsMicForegroundType && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                        )
                        isServiceInForeground = true
                        isMicrophoneForegroundTypeActive = false
                        lastAppliedForegroundServiceTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                        postedViaForeground = true
                    } catch (_: Exception) {
                    }
                }
            }
        }
        if ((!postedViaForeground || forceNotify) && canPostNotifications) {
            try {
                nm?.notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                Log.w(TAG, "SecurityException posting call notification; POST_NOTIFICATIONS denied.")
            } catch (_: Exception) {
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && nm != null && canPostNotifications) {
            try {
                if (nm.activeNotifications.any { it.id == NOTIFICATION_ID }) {
                    hasSeenNotificationInActiveList = true
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun stopForegroundAndCancelNotification() {
        isServiceInForeground = false
        isMicrophoneForegroundTypeActive = false
        lastAppliedForegroundServiceTypes = null
        hasSeenNotificationInActiveList = false
        incomingAlertCallId = null
        incomingAlertWhenMs = 0L
        lastPostedNotificationSignature = null
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }
}
