package com.example.telecom

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.telecom.Call
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Centralized settings, capability checks, incoming-call alert resolution, and
 * call-state haptic feedback controller for HET Dialer.
 *
 * Preserves existing preference files and keys for seamless upgrade migration:
 * - `"color_dialer_prefs"`: `selected_ringtone_title`, `selected_ringtone_uri`, `vibrate_on_ring`
 * - `"color_dialer_prefs_v1"`: `pref_edge_lighting`, `pref_lighting_color`,
 *   `pref_vibrate_answered` (legacy unified key), `pref_vibrate_on_answer`, `pref_vibrate_on_end`
 */
object CallSettingsController {

    const val PREFS_DIALER = "color_dialer_prefs"
    const val PREFS_CALL_BEHAVIOR = "color_dialer_prefs_v1"

    const val KEY_SELECTED_RINGTONE_TITLE = "selected_ringtone_title"
    const val KEY_SELECTED_RINGTONE_URI = "selected_ringtone_uri"
    const val KEY_VIBRATE_ON_RING = "vibrate_on_ring"

    const val KEY_EDGE_LIGHTING_ENABLED = "pref_edge_lighting"
    const val KEY_EDGE_LIGHTING_COLOR = "pref_lighting_color"
    const val KEY_LEGACY_POWER_BUTTON_ENDS_CALL = "pref_power_ends_call"
    const val KEY_LEGACY_VIBRATE_ANSWERED = "pref_vibrate_answered"
    const val KEY_VIBRATE_ON_ANSWER = "pref_vibrate_on_answer"
    const val KEY_VIBRATE_ON_END = "pref_vibrate_on_end"

    const val DEFAULT_RINGTONE_TITLE = "Phone Default Ringtone"
    const val DEFAULT_EDGE_LIGHTING_COLOR = "HET Emerald Green"
    const val LEGACY_EDGE_LIGHTING_COLOR = "OPPO Emerald Green"

    val EDGE_LIGHTING_COLOR_OPTIONS: List<String> = listOf(
        "HET Emerald Green",
        "Ocean Blue",
        "Sunset Amber",
        "Royal Purple"
    )

    val INCOMING_RING_VIBRATION_PATTERN: LongArray = longArrayOf(0L, 550L, 450L, 550L)

    private const val ANSWER_HAPTIC_DURATION_MS = 45L
    private const val END_HAPTIC_DURATION_MS = 65L
    private const val MIN_DUPLICATE_EVENT_GUARD_MS = 250L

    private val ALLOWED_RINGTONE_SCHEMES = setOf("content", "android.resource", "file")

    enum class CallHapticEvent {
        ANSWERED,
        ENDED
    }

    data class CallHapticDispatchRecord(
        val callId: String,
        val event: CallHapticEvent,
        val durationMs: Long,
        val timestampElapsedMs: Long
    )

    data class BehaviorSettingsSnapshot(
        val edgeLightingEnabled: Boolean = false,
        val edgeLightingColorLabel: String = DEFAULT_EDGE_LIGHTING_COLOR,
        val vibrateOnAnswer: Boolean = true,
        val vibrateOnEnd: Boolean = true
    )

    private val lock = Any()
    @Volatile
    private var cachedBehaviorSettings: BehaviorSettingsSnapshot? = null
    private val trackedCallStates = HashMap<String, Int>()
    private val answeredVibratedCalls = HashSet<String>()
    private val endedVibratedCalls = HashSet<String>()
    private val autoRejectedBlockedCalls = HashSet<String>()
    private var lastHapticElapsedMs = 0L

    @VisibleForTesting
    internal val dispatchedHapticEventsForTests = mutableListOf<CallHapticDispatchRecord>()

    @VisibleForTesting
    internal var bypassVibratorHardwareCheckForTests: Boolean = false

    private fun dialerPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_DIALER, Context.MODE_PRIVATE)

    private fun behaviorPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_CALL_BEHAVIOR, Context.MODE_PRIVATE)

    // -------------------------------------------------------------------------
    // 1. Platform Capability Checks
    // -------------------------------------------------------------------------

    /**
     * Android does not expose a supported public Telecom or Activity API for a
     * third-party default dialer to intercept hardware Power button presses during calls
     * (`KEYCODE_POWER` is consumed by `PhoneWindowManager` and `INCALL_POWER_BUTTON_BEHAVIOR`
     * requires signature-only `WRITE_SECURE_SETTINGS`).
     */
    fun isPowerButtonEndCallSupported(): Boolean = false

    fun powerButtonUnsupportedExplanation(): String =
        "Managed by Android System · Android restricts apps from intercepting the Power button during calls. Enable \"Power button ends call\" in Android Accessibility settings instead."

    fun buildSystemAccessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun openSystemAccessibilitySettings(context: Context): Boolean {
        return try {
            val intent = buildSystemAccessibilitySettingsIntent()
            if (intent.resolveActivity(context.packageManager) == null) {
                return false
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * In-app edge lighting renders on HET Dialer's full-screen [InCallActivity] incoming call UI
     * without requiring `SYSTEM_ALERT_WINDOW` or any special overlay permission.
     * System-wide screen-off or cross-app edge lighting is NOT supported.
     */
    fun isInAppEdgeLightingSupported(): Boolean = true

    fun isSystemWideScreenOffEdgeLightingSupported(): Boolean = false

    fun edgeLightingDescription(): String =
        "Lights up the edges of HET Dialer's full-screen incoming call screen. Screen-off and cross-app overlay lighting are not supported."

    // -------------------------------------------------------------------------
    // 2. Ringtone & Vibrate-on-Ring Preferences + Safe Resolution
    // -------------------------------------------------------------------------

    fun getSelectedRingtoneTitle(context: Context): String {
        return dialerPrefs(context).getString(KEY_SELECTED_RINGTONE_TITLE, DEFAULT_RINGTONE_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_RINGTONE_TITLE
    }

    fun getSelectedRingtoneUriString(context: Context): String {
        return dialerPrefs(context).getString(KEY_SELECTED_RINGTONE_URI, "").orEmpty().trim()
    }

    fun isVibrateOnRingEnabled(context: Context): Boolean {
        return dialerPrefs(context).getBoolean(KEY_VIBRATE_ON_RING, true)
    }

    fun setVibrateOnRingEnabled(context: Context, enabled: Boolean) {
        dialerPrefs(context).edit().putBoolean(KEY_VIBRATE_ON_RING, enabled).apply()
    }

    fun getSystemDefaultRingtoneUri(): Uri? {
        return try {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Safely validates a candidate ringtone URI string.
     * Returns `null` for blank values, placeholder `"default"`, malformed URIs, or
     * unsupported URI schemes so callers can fall back cleanly to the system default ringtone.
     */
    fun parseValidRingtoneUriOrNull(rawUri: String?): Uri? {
        val trimmed = rawUri?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("default", ignoreCase = true)) {
            return null
        }
        return try {
            val parsed = Uri.parse(trimmed)
            val scheme = parsed.scheme?.lowercase().orEmpty()
            if (scheme !in ALLOWED_RINGTONE_SCHEMES) {
                null
            } else if (parsed.schemeSpecificPart.isNullOrBlank()) {
                null
            } else {
                parsed
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Probes whether a ringtone URI can be safely opened/resolved via [RingtoneManager]
     * without throwing a `SecurityException` or runtime error.
     */
    fun isRingtoneUriLoadable(context: Context, uri: Uri): Boolean {
        return try {
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri)
            ringtone != null
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Resolves a ringtone URI's display title off the main thread.
     */
    suspend fun resolveRingtoneTitleAsync(context: Context, rawUri: String?): String? {
        val parsed = parseValidRingtoneUriOrNull(rawUri) ?: return null
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            try {
                RingtoneManager.getRingtone(appContext, parsed)
                    ?.getTitle(appContext)
                    ?.takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
                null
            }
        }
    }

    /**
     * Loads a [Ringtone] instance for preview playback off the main thread.
     */
    suspend fun loadRingtoneAsync(context: Context, uri: Uri): Ringtone? {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            try {
                RingtoneManager.getRingtone(appContext, uri)
            } catch (_: Throwable) {
                null
            }
        }
    }

    /**
     * Resolves the effective ringtone URI for an incoming call:
     * 1. Valid, loadable contact-specific `CUSTOM_RINGTONE` URI (when provided).
     * 2. Valid, loadable user-selected HET Dialer ringtone preference.
     * 3. System default ringtone URI (`RingtoneManager.TYPE_RINGTONE`).
     */
    fun resolveEffectiveIncomingRingtoneUri(
        context: Context,
        contactCustomRingtoneUri: String? = null,
        verifyLoadable: Boolean = false
    ): Uri? {
        val candidates = listOf(contactCustomRingtoneUri, getSelectedRingtoneUriString(context))
        for (raw in candidates) {
            val parsed = parseValidRingtoneUriOrNull(raw) ?: continue
            if (!verifyLoadable || isRingtoneUriLoadable(context, parsed)) {
                return parsed
            }
        }
        return getSystemDefaultRingtoneUri()
    }

    /**
     * Returns `true` when incoming call alerts use the system default ringtone and default
     * vibrate-on-ring (`true`) with no contact-specific override.
     */
    fun isUsingDefaultIncomingAlertConfiguration(
        context: Context,
        contactCustomRingtoneUri: String? = null
    ): Boolean {
        if (!isVibrateOnRingEnabled(context)) return false
        val defaultUriString = getSystemDefaultRingtoneUri()?.toString().orEmpty()
        val contactParsed = parseValidRingtoneUriOrNull(contactCustomRingtoneUri)
        if (contactParsed != null && contactParsed.toString() != defaultUriString) {
            return false
        }
        val selectedParsed = parseValidRingtoneUriOrNull(getSelectedRingtoneUriString(context))
        if (selectedParsed != null && selectedParsed.toString() != defaultUriString) {
            return false
        }
        return true
    }

    /**
     * Resolves the Android 8.0+ NotificationChannel ID for incoming calls:
     * - Returns [ColorInCallService.CHANNEL_INCOMING_CALL_ID] when using default ringtone + vibrate ON
     *   (preserving default channel continuity and existing user settings).
     * - Returns a deterministic preference-keyed channel ID when ringtone or vibrate-on-ring is customized,
     *   because Android locks a NotificationChannel's sound and vibration properties once created.
     */
    fun resolveActiveIncomingCallChannelId(
        context: Context,
        contactCustomRingtoneUri: String? = null
    ): String {
        if (isUsingDefaultIncomingAlertConfiguration(context, contactCustomRingtoneUri)) {
            return ColorInCallService.CHANNEL_INCOMING_CALL_ID
        }
        val effectiveUri = resolveEffectiveIncomingRingtoneUri(
            context = context,
            contactCustomRingtoneUri = contactCustomRingtoneUri,
            verifyLoadable = false
        )?.toString().orEmpty()
        val vibrateOnRing = isVibrateOnRingEnabled(context)
        val configKey = "$effectiveUri|vib=$vibrateOnRing"
        val hashHex = (configKey.hashCode().toLong() and 0xFFFFFFFFL).toString(16)
        return "${ColorInCallService.CHANNEL_INCOMING_CALL_ID}_cfg_$hashHex"
    }

    /**
     * Checks whether Android sound / notification / DND restrictions allow audible incoming ringtone.
     * Never bypasses Do Not Disturb, Silent mode, or blocked notifications/channels.
     */
    fun isIncomingSoundAllowedBySystem(context: Context, channelId: String? = null): Boolean {
        if (!areNotificationsAndChannelEnabled(context, channelId)) return false
        if (isDndBlockingCalls(context)) return false
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            return false
        }
        return true
    }

    /**
     * Checks whether Android vibration / notification / DND restrictions AND the user's
     * `vibrate_on_ring` preference allow incoming-call vibration.
     */
    fun isIncomingVibrationAllowed(
        context: Context,
        channelId: String? = null
    ): Boolean {
        if (!isVibrateOnRingEnabled(context)) return false
        if (!areNotificationsAndChannelEnabled(context, channelId)) return false
        if (isDndBlockingCalls(context)) return false
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode == AudioManager.RINGER_MODE_SILENT) {
            return false
        }
        return true
    }

    private fun areNotificationsAndChannelEnabled(context: Context, channelId: String?): Boolean {
        val appEnabled = try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Throwable) {
            true
        }
        if (!appEnabled) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null) {
                val baseChannel = nm.getNotificationChannel(ColorInCallService.CHANNEL_INCOMING_CALL_ID)
                if (baseChannel != null && baseChannel.importance == NotificationManager.IMPORTANCE_NONE) {
                    return false
                }
                if (!channelId.isNullOrBlank() && channelId != ColorInCallService.CHANNEL_INCOMING_CALL_ID) {
                    val activeChannel = nm.getNotificationChannel(channelId)
                    if (activeChannel != null && activeChannel.importance == NotificationManager.IMPORTANCE_NONE) {
                        return false
                    }
                }
            }
        }
        return true
    }

    /**
     * Respects Android Do Not Disturb interruption filters without bypassing OS restrictions.
     * - `INTERRUPTION_FILTER_NONE` (Total silence) and `INTERRUPTION_FILTER_ALARMS` block alerts.
     */
    fun isDndBlockingCalls(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            when (nm.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_NONE,
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
                else -> false
            }
        } catch (_: Throwable) {
            false
        }
    }

    // -------------------------------------------------------------------------
    // 3. Edge Lighting & Call Behavior Preferences (Cache + Async IO)
    // -------------------------------------------------------------------------

    /**
     * Non-blocking snapshot for Compose initial state; never touches SharedPreferences on the main thread.
     */
    fun getCachedBehaviorSettings(): BehaviorSettingsSnapshot =
        cachedBehaviorSettings ?: BehaviorSettingsSnapshot()

    /**
     * Loads all call-behavior preferences on [Dispatchers.IO] and refreshes the in-memory cache.
     */
    suspend fun loadBehaviorSettingsAsync(context: Context): BehaviorSettingsSnapshot {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            val snapshot = BehaviorSettingsSnapshot(
                edgeLightingEnabled = isEdgeLightingEnabled(appContext),
                edgeLightingColorLabel = getEdgeLightingColorLabel(appContext),
                vibrateOnAnswer = isVibrateOnAnswerEnabled(appContext),
                vibrateOnEnd = isVibrateOnEndEnabled(appContext)
            )
            synchronized(lock) {
                cachedBehaviorSettings = snapshot
            }
            snapshot
        }
    }

    fun isEdgeLightingEnabled(context: Context): Boolean {
        return behaviorPrefs(context).getBoolean(KEY_EDGE_LIGHTING_ENABLED, false)
    }

    fun setEdgeLightingEnabled(context: Context, enabled: Boolean) {
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(edgeLightingEnabled = enabled)
        }
        behaviorPrefs(context).edit().putBoolean(KEY_EDGE_LIGHTING_ENABLED, enabled).apply()
    }

    suspend fun setEdgeLightingEnabledAsync(context: Context, enabled: Boolean) {
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(edgeLightingEnabled = enabled)
        }
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            behaviorPrefs(appContext).edit().putBoolean(KEY_EDGE_LIGHTING_ENABLED, enabled).apply()
        }
    }

    fun getEdgeLightingColorLabel(context: Context): String {
        val raw = behaviorPrefs(context).getString(KEY_EDGE_LIGHTING_COLOR, DEFAULT_EDGE_LIGHTING_COLOR)
            ?: DEFAULT_EDGE_LIGHTING_COLOR
        val normalized = if (raw == LEGACY_EDGE_LIGHTING_COLOR) DEFAULT_EDGE_LIGHTING_COLOR else raw
        return if (normalized in EDGE_LIGHTING_COLOR_OPTIONS) normalized else DEFAULT_EDGE_LIGHTING_COLOR
    }

    fun setEdgeLightingColorLabel(context: Context, label: String) {
        val normalized = if (label in EDGE_LIGHTING_COLOR_OPTIONS) label else DEFAULT_EDGE_LIGHTING_COLOR
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(edgeLightingColorLabel = normalized)
        }
        behaviorPrefs(context).edit().putString(KEY_EDGE_LIGHTING_COLOR, normalized).apply()
    }

    suspend fun setEdgeLightingColorLabelAsync(context: Context, label: String) {
        val normalized = if (label in EDGE_LIGHTING_COLOR_OPTIONS) label else DEFAULT_EDGE_LIGHTING_COLOR
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(edgeLightingColorLabel = normalized)
        }
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            behaviorPrefs(appContext).edit().putString(KEY_EDGE_LIGHTING_COLOR, normalized).apply()
        }
    }

    fun resolveEdgeLightingColors(label: String): Pair<Color, Color> {
        return when (label) {
            "Ocean Blue" -> Color(0xFF0A84FF) to Color(0xFF38BDF8)
            "Sunset Amber" -> Color(0xFFFF8A00) to Color(0xFFFFC83D)
            "Royal Purple" -> Color(0xFF7C3AED) to Color(0xFFC084FC)
            else -> Color(0xFF1BBF72) to Color(0xFF34E89E) // HET Emerald Green
        }
    }

    // -------------------------------------------------------------------------
    // 4. Vibrate on Answer & Vibrate on End Preferences (with Legacy Migration)
    // -------------------------------------------------------------------------

    fun isVibrateOnAnswerEnabled(context: Context): Boolean {
        val prefs = behaviorPrefs(context)
        return if (prefs.contains(KEY_VIBRATE_ON_ANSWER)) {
            prefs.getBoolean(KEY_VIBRATE_ON_ANSWER, true)
        } else {
            prefs.getBoolean(KEY_LEGACY_VIBRATE_ANSWERED, true)
        }
    }

    fun setVibrateOnAnswerEnabled(context: Context, enabled: Boolean) {
        val prefs = behaviorPrefs(context)
        val endEnabled = isVibrateOnEndEnabled(context)
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(vibrateOnAnswer = enabled, vibrateOnEnd = endEnabled)
        }
        prefs.edit()
            .putBoolean(KEY_VIBRATE_ON_ANSWER, enabled)
            .putBoolean(KEY_VIBRATE_ON_END, endEnabled)
            .putBoolean(KEY_LEGACY_VIBRATE_ANSWERED, enabled || endEnabled)
            .apply()
    }

    suspend fun setVibrateOnAnswerEnabledAsync(context: Context, enabled: Boolean) {
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(vibrateOnAnswer = enabled)
        }
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            setVibrateOnAnswerEnabled(appContext, enabled)
        }
    }

    fun isVibrateOnEndEnabled(context: Context): Boolean {
        val prefs = behaviorPrefs(context)
        return if (prefs.contains(KEY_VIBRATE_ON_END)) {
            prefs.getBoolean(KEY_VIBRATE_ON_END, true)
        } else {
            prefs.getBoolean(KEY_LEGACY_VIBRATE_ANSWERED, true)
        }
    }

    fun setVibrateOnEndEnabled(context: Context, enabled: Boolean) {
        val prefs = behaviorPrefs(context)
        val answerEnabled = isVibrateOnAnswerEnabled(context)
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(vibrateOnAnswer = answerEnabled, vibrateOnEnd = enabled)
        }
        prefs.edit()
            .putBoolean(KEY_VIBRATE_ON_END, enabled)
            .putBoolean(KEY_VIBRATE_ON_ANSWER, answerEnabled)
            .putBoolean(KEY_LEGACY_VIBRATE_ANSWERED, answerEnabled || enabled)
            .apply()
    }

    suspend fun setVibrateOnEndEnabledAsync(context: Context, enabled: Boolean) {
        synchronized(lock) {
            val current = cachedBehaviorSettings ?: BehaviorSettingsSnapshot()
            cachedBehaviorSettings = current.copy(vibrateOnEnd = enabled)
        }
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            setVibrateOnEndEnabled(appContext, enabled)
        }
    }

    // -------------------------------------------------------------------------
    // 5. Call-State Transition Haptic Execution (Duplicate-Protected)
    // -------------------------------------------------------------------------

    fun registerCallInitialState(callId: String, initialState: Int) {
        if (callId.isBlank()) return
        synchronized(lock) {
            trackedCallStates[callId] = initialState
            answeredVibratedCalls.remove(callId)
            endedVibratedCalls.remove(callId)
            autoRejectedBlockedCalls.remove(callId)
        }
    }

    fun markCallAutoRejectedBlocked(callId: String) {
        if (callId.isBlank()) return
        synchronized(lock) {
            autoRejectedBlockedCalls.add(callId)
        }
    }

    /**
     * Handles a Telecom call state transition and triggers a single short haptic pulse
     * on legitimate call Answer (`-> STATE_ACTIVE` from a pre-active state, never from `STATE_HOLDING`)
     * or Call End (`-> STATE_DISCONNECTED`), while preventing duplicates across rapid updates.
     *
     * Returns the [CallHapticEvent] triggered, or `null` if suppressed / disabled / duplicate.
     */
    fun onCallStateTransition(
        context: Context,
        callId: String,
        newState: Int
    ): CallHapticEvent? {
        if (callId.isBlank()) return null

        val eventToTrigger: CallHapticEvent? = synchronized(lock) {
            val previousState = trackedCallStates[callId]
            trackedCallStates[callId] = newState

            when (newState) {
                Call.STATE_ACTIVE -> {
                    val isResumeFromHold = previousState == Call.STATE_HOLDING
                    val isAlreadyActive = previousState == Call.STATE_ACTIVE
                    if (!isResumeFromHold && !isAlreadyActive && answeredVibratedCalls.add(callId)) {
                        CallHapticEvent.ANSWERED
                    } else {
                        null
                    }
                }
                Call.STATE_DISCONNECTED -> {
                    val wasBlocked = autoRejectedBlockedCalls.contains(callId)
                    val wasTracked = previousState != null
                    if (!wasBlocked && wasTracked && endedVibratedCalls.add(callId)) {
                        CallHapticEvent.ENDED
                    } else {
                        null
                    }
                }
                else -> null
            }
        }

        if (eventToTrigger == null) return null
        return dispatchCallHapticIfPermitted(context, callId, eventToTrigger)
    }

    /**
     * Invoked on `onCallRemoved` / `onCallDestroyed` in case Telecom removes a call
     * without delivering a prior `STATE_DISCONNECTED` callback. Duplicate-safe with
     * [onCallStateTransition].
     */
    fun onCallEndedOrRemoved(context: Context, callId: String): CallHapticEvent? {
        if (callId.isBlank()) return null

        val shouldTriggerEnd: Boolean = synchronized(lock) {
            val wasTracked = trackedCallStates.remove(callId) != null
            val wasBlocked = autoRejectedBlockedCalls.remove(callId)
            answeredVibratedCalls.remove(callId)
            val firstEnd = endedVibratedCalls.add(callId)
            val shouldVibrate = wasTracked && !wasBlocked && firstEnd
            // Keep endedVibratedCalls bounded while preventing back-to-back onCallDestroyed + onCallRemoved duplicates.
            if (endedVibratedCalls.size > 32) {
                endedVibratedCalls.clear()
                endedVibratedCalls.add(callId)
            }
            shouldVibrate
        }

        if (!shouldTriggerEnd) return null
        return dispatchCallHapticIfPermitted(context, callId, CallHapticEvent.ENDED)
    }

    fun clearAllCallHapticTracking() {
        synchronized(lock) {
            trackedCallStates.clear()
            answeredVibratedCalls.clear()
            endedVibratedCalls.clear()
            autoRejectedBlockedCalls.clear()
        }
    }

    @VisibleForTesting
    internal fun resetForTests() {
        synchronized(lock) {
            cachedBehaviorSettings = null
            trackedCallStates.clear()
            answeredVibratedCalls.clear()
            endedVibratedCalls.clear()
            autoRejectedBlockedCalls.clear()
            lastHapticElapsedMs = 0L
            dispatchedHapticEventsForTests.clear()
            bypassVibratorHardwareCheckForTests = false
        }
    }

    private fun dispatchCallHapticIfPermitted(
        context: Context,
        callId: String,
        event: CallHapticEvent
    ): CallHapticEvent? {
        val prefEnabled = when (event) {
            CallHapticEvent.ANSWERED -> isVibrateOnAnswerEnabled(context)
            CallHapticEvent.ENDED -> isVibrateOnEndEnabled(context)
        }
        if (!prefEnabled) return null
        if (!isCallHapticAllowedByDevice(context)) return null

        val nowElapsed = SystemClock.elapsedRealtime()
        synchronized(lock) {
            if (lastHapticElapsedMs > 0L && (nowElapsed - lastHapticElapsedMs) < MIN_DUPLICATE_EVENT_GUARD_MS) {
                // Allow an END event immediately after an ANSWER event if user hung up rapidly,
                // while still blocking rapid duplicate identical events within the debounce window.
                val lastRecord = dispatchedHapticEventsForTests.lastOrNull()
                if (lastRecord != null && lastRecord.callId == callId && lastRecord.event == event) {
                    return null
                }
            }
            lastHapticElapsedMs = nowElapsed
        }

        val durationMs = when (event) {
            CallHapticEvent.ANSWERED -> ANSWER_HAPTIC_DURATION_MS
            CallHapticEvent.ENDED -> END_HAPTIC_DURATION_MS
        }

        val vibrated = performOneShotVibration(context, durationMs)
        if (!vibrated) return null

        synchronized(lock) {
            dispatchedHapticEventsForTests.add(
                CallHapticDispatchRecord(
                    callId = callId,
                    event = event,
                    durationMs = durationMs,
                    timestampElapsedMs = nowElapsed
                )
            )
        }
        return event
    }

    /**
     * Respects Android audio ringer mode and Do Not Disturb Total Silence for call-state haptics.
     * - Silent mode (`RINGER_MODE_SILENT`) suppresses haptics.
     * - Total silence DND (`INTERRUPTION_FILTER_NONE`) suppresses haptics.
     */
    fun isCallHapticAllowedByDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode == AudioManager.RINGER_MODE_SILENT) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE) {
                return false
            }
        }
        return true
    }

    @Suppress("DEPRECATION")
    private fun performOneShotVibration(context: Context, durationMs: Long): Boolean {
        return try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null) {
                return bypassVibratorHardwareCheckForTests
            }
            if (!vibrator.hasVibrator() && !bypassVibratorHardwareCheckForTests) {
                return false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST)
                    .build()
                vibrator.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
                    attrs
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                vibrator.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
                    audioAttrs
                )
            } else {
                vibrator.vibrate(durationMs)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }
}
