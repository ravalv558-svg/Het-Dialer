package com.example.telecom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.Call
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.model.ContactItem
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class CallRecordingQuality(
    val id: String,
    val label: String,
    val subtitle: String,
    val sampleRateHz: Int,
    val bitRateBps: Int
) {
    STANDARD(
        id = "STANDARD",
        label = "Standard (AAC-LC · 64 kbps)",
        subtitle = "16 kHz · Compact storage (~480 KB/min)",
        sampleRateHz = 16000,
        bitRateBps = 64000
    ),
    HIGH(
        id = "HIGH",
        label = "High Fidelity (AAC-LC · 128 kbps)",
        subtitle = "44.1 kHz · Clear voice detail (~960 KB/min)",
        sampleRateHz = 44100,
        bitRateBps = 128000
    );

    companion object {
        fun fromId(id: String?): CallRecordingQuality {
            return entries.firstOrNull { it.id == id } ?: HIGH
        }
    }
}

enum class CallRecordingStorageLocation(
    val id: String,
    val label: String,
    val description: String
) {
    APP_INTERNAL_PRIVATE(
        id = "APP_INTERNAL_PRIVATE",
        label = "Internal Private Vault (Default)",
        description = "Secure sandboxed internal files/CallRecordings directory"
    ),
    APP_EXTERNAL_MEDIA(
        id = "APP_EXTERNAL_MEDIA",
        label = "App Media Storage",
        description = "App-scoped external Music/CallRecordings directory"
    );

    companion object {
        fun fromId(id: String?): CallRecordingStorageLocation {
            return entries.firstOrNull { it.id == id } ?: APP_INTERNAL_PRIVATE
        }
    }
}

enum class CallRecordingAudioFormat(
    val id: String,
    val label: String,
    val subtitle: String,
    val fileExtension: String,
    val mimeType: String,
    val minApiLevel: Int
) {
    M4A_AAC(
        id = "M4A_AAC",
        label = "M4A (MPEG-4 · AAC-LC)",
        subtitle = "Best overall compatibility and voice clarity (.m4a)",
        fileExtension = "m4a",
        mimeType = "audio/mp4",
        minApiLevel = Build.VERSION_CODES.N
    ),
    THREE_GP_AMR_WB(
        id = "THREE_GP_AMR_WB",
        label = "3GP (AMR-WB · Wideband Voice)",
        subtitle = "Ultra-compact wideband voice files (.3gp)",
        fileExtension = "3gp",
        mimeType = "audio/3gpp",
        minApiLevel = Build.VERSION_CODES.N
    ),
    OGG_OPUS(
        id = "OGG_OPUS",
        label = "OGG (Opus · Modern Voice)",
        subtitle = "Efficient modern voice codec · Android 10+ (.ogg)",
        fileExtension = "ogg",
        mimeType = "audio/ogg",
        minApiLevel = Build.VERSION_CODES.Q
    );

    fun isSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= minApiLevel

    companion object {
        fun supportedFormats(sdkInt: Int = Build.VERSION.SDK_INT): List<CallRecordingAudioFormat> {
            return entries.filter { it.isSupported(sdkInt) }
        }

        fun fromId(id: String?, sdkInt: Int = Build.VERSION.SDK_INT): CallRecordingAudioFormat {
            val matched = entries.firstOrNull { it.id == id } ?: M4A_AAC
            return if (matched.isSupported(sdkInt)) matched else M4A_AAC
        }

        fun inferMimeTypeFromPath(filePath: String): String {
            return when (filePath.substringAfterLast('.', "").lowercase(Locale.US)) {
                "3gp" -> THREE_GP_AMR_WB.mimeType
                "ogg" -> OGG_OPUS.mimeType
                else -> M4A_AAC.mimeType
            }
        }
    }
}

enum class AutoRecordingRule(
    val id: String,
    val label: String,
    val description: String
) {
    ALL_SUPPORTED_CALLS(
        id = "ALL_SUPPORTED_CALLS",
        label = "All supported calls",
        description = "Prompt for recording confirmation whenever a supported call connects."
    ),
    SELECTED_CONTACTS(
        id = "SELECTED_CONTACTS",
        label = "Selected contacts",
        description = "Prompt for recording confirmation only for contacts or numbers in your selected list."
    ),
    UNKNOWN_NUMBERS(
        id = "UNKNOWN_NUMBERS",
        label = "Unknown numbers",
        description = "Prompt for recording confirmation on calls from unsaved or unknown numbers."
    );

    companion object {
        fun fromId(id: String?): AutoRecordingRule {
            return entries.firstOrNull { it.id == id } ?: ALL_SUPPORTED_CALLS
        }
    }
}

data class AutoRecordContactRule(
    val id: String,
    val displayName: String,
    val phoneNumber: String,
    val normalizedDigits: String
)

enum class AutoCleanupPolicy(
    val id: String,
    val label: String,
    val description: String,
    val maxAgeDays: Int? = null,
    val maxRecordingsCount: Int? = null
) {
    NEVER(
        id = "NEVER",
        label = "Never (Keep all)",
        description = "Keep recordings until you delete them manually."
    ),
    DAYS_7(
        id = "DAYS_7",
        label = "Delete after 7 days",
        description = "Automatically remove recordings older than 7 days.",
        maxAgeDays = 7
    ),
    DAYS_30(
        id = "DAYS_30",
        label = "Delete after 30 days",
        description = "Automatically remove recordings older than 30 days.",
        maxAgeDays = 30
    ),
    DAYS_90(
        id = "DAYS_90",
        label = "Delete after 90 days",
        description = "Automatically remove recordings older than 90 days.",
        maxAgeDays = 90
    ),
    KEEP_LAST_50(
        id = "KEEP_LAST_50",
        label = "Keep latest 50 recordings",
        description = "Automatically remove oldest recordings beyond 50 files.",
        maxRecordingsCount = 50
    );

    companion object {
        fun fromId(id: String?): AutoCleanupPolicy {
            return entries.firstOrNull { it.id == id } ?: NEVER
        }
    }
}

enum class RecordingAvailabilityLevel {
    OEM_PRIVILEGED_TWO_WAY,
    ACOUSTIC_VOICE_COMMUNICATION_SUPPORTED,
    PERMISSION_REQUIRED,
    DISABLED_IN_SETTINGS
}

data class DeviceRecordingCapabilityReport(
    val deviceManufacturer: String,
    val deviceModel: String,
    val androidRelease: String,
    val sdkInt: Int,
    val hasRecordAudioPermission: Boolean,
    val isDefaultDialer: Boolean,
    val hasCaptureAudioOutputPrivilege: Boolean,
    val availabilityLevel: RecordingAvailabilityLevel,
    val statusBadgeText: String,
    val statusHeadline: String,
    val technicalExplanation: String,
    val freeStorageBytes: Long,
    val storageDirectoryPath: String,
    val isInternalPrivateDirectory: Boolean = true,
    val hasReadPhoneStatePermission: Boolean = false,
    val twoWayAudioAvailable: Boolean = false,
    val oemRestrictionSummary: String = "",
    val totalRecordingsCount: Int = 0,
    val totalRecordingsSizeBytes: Long = 0L,
    val supportedFormatsCount: Int = 2,
    val appOpsRecordAudioAllowed: Boolean = true,
    val isMicrophoneMuted: Boolean = false,
    val currentAudioModeLabel: String = "MODE_NORMAL",
    val lastSessionDiagnosticCode: RecordingDiagnosticCode = RecordingDiagnosticCode.READY,
    val lastSessionDiagnosticSummary: String = ""
)

data class SavedCallRecording(
    val id: String,
    val title: String,
    val phoneNumber: String,
    val contactName: String?,
    val callDirection: String,
    val simLabel: String,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val fileSizeBytes: Long,
    val filePath: String,
    val audioSourceUsed: String,
    val qualityLabel: String,
    val isStoredInSecureInternalDir: Boolean = true,
    val formatId: String = CallRecordingAudioFormat.M4A_AAC.id,
    val mimeType: String = CallRecordingAudioFormat.M4A_AAC.mimeType,
    val audioValidationSummary: String = ""
)

data class CallRecordingSessionState(
    val isFeatureEnabled: Boolean = true,
    val announceConsentEnabled: Boolean = true,
    val silentInstantStartEnabled: Boolean = false,
    val autoSpeakerForAcousticCapture: Boolean = false,
    val selectedQuality: CallRecordingQuality = CallRecordingQuality.HIGH,
    val selectedAudioFormat: CallRecordingAudioFormat = CallRecordingAudioFormat.M4A_AAC,
    val selectedStorage: CallRecordingStorageLocation = CallRecordingStorageLocation.APP_INTERNAL_PRIVATE,
    val autoRecordEnabled: Boolean = false,
    val autoRecordRule: AutoRecordingRule = AutoRecordingRule.ALL_SUPPORTED_CALLS,
    val autoRecordSelectedContacts: List<AutoRecordContactRule> = emptyList(),
    val autoCleanupPolicy: AutoCleanupPolicy = AutoCleanupPolicy.NEVER,
    val isRecordingActive: Boolean = false,
    val isAnnouncingConsent: Boolean = false,
    val pendingConsentPromptCallId: String? = null,
    val activeCallId: String? = null,
    val activeNumber: String = "",
    val activeDisplayName: String? = null,
    val elapsedSeconds: Long = 0L,
    val peakAmplitude: Int = 0,
    val audioSourceLabel: String = "",
    val activeStorageDirectoryPath: String = "",
    val lastSavedRecording: SavedCallRecording? = null,
    val lastErrorOrRestrictionMessage: String? = null,
    val savedRecordings: List<SavedCallRecording> = emptyList(),
    val totalStorageUsedBytes: Long = 0L,
    val playingRecordingId: String? = null,
    val isPlaybackPlaying: Boolean = false,
    val isPlaybackPaused: Boolean = false,
    val playbackPositionMs: Int = 0,
    val playbackDurationMs: Int = 0,
    val isCaptureSilencedByOs: Boolean = false,
    val lastDiagnosticCode: RecordingDiagnosticCode = RecordingDiagnosticCode.READY,
    val lastValidationResult: AudioFileValidationResult? = null,
    val playbackWarningMessage: String? = null
)

/**
 * Manages genuine Android call recording with explicit per-call user consent confirmation,
 * visible active recording status, optional audible participant notice (default ON), real OS/OEM
 * capability inspection, anti-empty/fake file verification, automatic cleanup, and local Vault playback.
 */
object CallRecordingManager {

    private const val PREFS_NAME = "color_dialer_call_recording_prefs"
    private const val KEY_FEATURE_ENABLED = "call_recording_enabled"
    private const val KEY_ANNOUNCE_CONSENT = "call_recording_announce_consent_v2"
    private const val KEY_SILENT_INSTANT_START = "call_recording_silent_instant_start_v2"
    private const val KEY_AUTO_SPEAKER = "call_recording_auto_speaker_v2"
    private const val KEY_QUALITY_ID = "call_recording_quality_id"
    private const val KEY_AUDIO_FORMAT_ID = "call_recording_audio_format_id"
    private const val KEY_STORAGE_ID = "call_recording_storage_id"
    private const val KEY_AUTO_RECORD_ENABLED = "call_recording_auto_enabled_v1"
    private const val KEY_AUTO_RECORD_RULE = "call_recording_auto_rule_v1"
    private const val KEY_AUTO_RECORD_CONTACTS_JSON = "call_recording_auto_contacts_json_v1"
    private const val KEY_AUTO_CLEANUP_POLICY = "call_recording_auto_cleanup_policy_v1"
    private const val KEY_SAVED_RECORDINGS_JSON = "call_recording_saved_list_json"
    private const val MIN_VALID_AUDIO_FILE_BYTES = 1024L
    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
    const val CONTACT_RECORDINGS_PREVIEW_LIMIT = 5

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val mainExecutor: Executor by lazy { Executor { command -> mainHandler.post(command) } }
    private var appContext: Context? = null
    private var activeRecorderHandle: CallRecorderHandle? = null
    private var activeOutputFile: File? = null
    private var activeRecordingFormat: CallRecordingAudioFormat = CallRecordingAudioFormat.M4A_AAC
    private var recordingStartMillis: Long = 0L
    private var activeCallDirectionLabel: String = "Outgoing"
    private var activeSimLabel: String = "SIM 1"
    private var activeAudioSourceName: String = "VOICE_COMMUNICATION"
    @Volatile
    private var activeCaptureTelemetry: AudioCaptureTelemetry? = null
    private var consentTts: TextToSpeech? = null
    private var consentToneGenerator: ToneGenerator? = null
    private val releaseConsentToneRunnable = Runnable { releaseConsentToneGenerator() }
    private var activePlaybackHandle: CallPlaybackHandle? = null
    private var playbackFocusHelper: PlaybackAudioFocusHelper? = null
    private val autoRecordAttemptedCallIds = mutableSetOf<String>()
    @Volatile
    private var isInitialized: Boolean = false

    @VisibleForTesting
    internal var recorderFactoryForTesting: ((Context) -> CallRecorderHandle)? = null

    @VisibleForTesting
    internal var playbackFactoryForTesting: (() -> CallPlaybackHandle)? = null

    @VisibleForTesting
    internal var fileValidatorOverrideForTesting: ((File?, String, AudioCaptureTelemetry?) -> AudioFileValidationResult)? = null

    @VisibleForTesting
    internal fun resetTestingHooks() {
        recorderFactoryForTesting = null
        playbackFactoryForTesting = null
        fileValidatorOverrideForTesting = null
        activeCaptureTelemetry = null
        AppOpsAndAudioPolicyInspector.resetTestingOverrides()
        CallStateManager.foregroundRecordingPromoterOverrideForTesting = null
    }

    @VisibleForTesting
    internal fun pollRecordingAmplitudeForTesting() {
        sampleActiveRecordingTelemetry()
    }

    @VisibleForTesting
    internal fun getActiveCaptureTelemetryForTesting(): AudioCaptureTelemetry? = activeCaptureTelemetry

    private val _sessionState = MutableStateFlow(CallRecordingSessionState())
    val sessionState: StateFlow<CallRecordingSessionState> = _sessionState.asStateFlow()

    private fun sampleActiveRecordingTelemetry() {
        val current = _sessionState.value
        if (!current.isRecordingActive) return

        val elapsed = ((System.currentTimeMillis() - recordingStartMillis) / 1000L)
            .coerceAtLeast(0L)
        val recorder = activeRecorderHandle
        val amp = try {
            recorder?.getMaxAmplitude() ?: 0
        } catch (_: Exception) {
            0
        }
        val silencedNow = try {
            recorder?.isCurrentlyClientSilenced() == true
        } catch (_: Exception) {
            false
        }
        val activeDevice = try {
            recorder?.getActiveAudioDeviceLabel()
        } catch (_: Exception) {
            null
        }

        val prevTelemetry = activeCaptureTelemetry
        if (prevTelemetry != null) {
            val isAudibleSample = amp >= CallRecordingAudioValidator.MIN_AUDIBLE_PEAK_AMPLITUDE
            val becameSilenced = silencedNow && !prevTelemetry.wasClientSilencedByOs
            val nextTelemetry = prevTelemetry.copy(
                maxAmplitudeObserved = maxOf(prevTelemetry.maxAmplitudeObserved, amp),
                nonZeroAmplitudeSamples = prevTelemetry.nonZeroAmplitudeSamples + if (isAudibleSample) 1 else 0,
                totalAmplitudeSamples = prevTelemetry.totalAmplitudeSamples + 1,
                wasClientSilencedByOs = prevTelemetry.wasClientSilencedByOs || silencedNow,
                silencedEventsCount = prevTelemetry.silencedEventsCount + if (silencedNow) 1 else 0,
                activeAudioDeviceType = activeDevice ?: prevTelemetry.activeAudioDeviceType
            )
            activeCaptureTelemetry = nextTelemetry
            if (becameSilenced) {
                notifyCaptureSilencedByOs(nextTelemetry)
            }
        }

        _sessionState.update {
            it.copy(
                elapsedSeconds = elapsed,
                peakAmplitude = amp,
                isCaptureSilencedByOs = silencedNow || (activeCaptureTelemetry?.wasClientSilencedByOs == true)
            )
        }
    }

    private fun notifyCaptureSilencedByOs(telemetry: AudioCaptureTelemetry) {
        val osRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "API ${Build.VERSION.SDK_INT}" }
        val warning =
            "Android $osRelease is silencing call audio capture (${telemetry.audioSourceLabel}) while this cellular call is active. Recording may contain no audible sound."
        _sessionState.update {
            it.copy(
                isCaptureSilencedByOs = true,
                lastDiagnosticCode = RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS,
                lastErrorOrRestrictionMessage = warning
            )
        }
        CallStateManager.showStatusMessage(warning)
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (_sessionState.value.isRecordingActive) {
                sampleActiveRecordingTelemetry()
                mainHandler.postDelayed(this, 500L)
            }
        }
    }

    private val playbackProgressRunnable = object : Runnable {
        override fun run() {
            val player = activePlaybackHandle
            if (player != null && _sessionState.value.isPlaybackPlaying) {
                try {
                    val pos = player.currentPosition
                    val dur = player.duration.coerceAtLeast(1)
                    _sessionState.update {
                        it.copy(
                            playbackPositionMs = pos,
                            playbackDurationMs = dur
                        )
                    }
                    mainHandler.postDelayed(this, 250L)
                } catch (_: Exception) {
                }
            }
        }
    }

    private val storageLock = Any()

    fun initialize(context: Context) = synchronized(storageLock) {
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_FEATURE_ENABLED, true)
        val announce = prefs.getBoolean(KEY_ANNOUNCE_CONSENT, true)
        // Consent confirmation is always required; migrate any legacy instant-bypass preference to false.
        if (prefs.getBoolean(KEY_SILENT_INSTANT_START, false)) {
            prefs.edit().putBoolean(KEY_SILENT_INSTANT_START, false).apply()
        }
        val silentInstant = false
        val autoSpeaker = prefs.getBoolean(KEY_AUTO_SPEAKER, false)
        val quality = CallRecordingQuality.fromId(prefs.getString(KEY_QUALITY_ID, null))
        val audioFormat = CallRecordingAudioFormat.fromId(prefs.getString(KEY_AUDIO_FORMAT_ID, null))
        val storage = CallRecordingStorageLocation.fromId(prefs.getString(KEY_STORAGE_ID, null))
        val autoEnabled = prefs.getBoolean(KEY_AUTO_RECORD_ENABLED, false)
        val autoRule = AutoRecordingRule.fromId(prefs.getString(KEY_AUTO_RECORD_RULE, null))
        val autoContacts = loadAutoRecordContacts(ctx)
        val cleanupPolicy = AutoCleanupPolicy.fromId(prefs.getString(KEY_AUTO_CLEANUP_POLICY, null))
        val dirPath = resolveRecordingDirectory(ctx, storage).absolutePath
        val verifiedRecordings = loadVerifiedSavedRecordings(ctx)
        val recordings = pruneRecordingsForPolicy(
            context = ctx,
            recordings = verifiedRecordings,
            policy = cleanupPolicy,
            nowMillis = System.currentTimeMillis()
        ).first

        _sessionState.update {
            it.copy(
                isFeatureEnabled = enabled,
                announceConsentEnabled = announce,
                silentInstantStartEnabled = silentInstant,
                autoSpeakerForAcousticCapture = autoSpeaker,
                selectedQuality = quality,
                selectedAudioFormat = audioFormat,
                selectedStorage = storage,
                autoRecordEnabled = autoEnabled,
                autoRecordRule = autoRule,
                autoRecordSelectedContacts = autoContacts,
                autoCleanupPolicy = cleanupPolicy,
                activeStorageDirectoryPath = dirPath,
                savedRecordings = recordings,
                totalStorageUsedBytes = recordings.sumOf { rec -> rec.fileSizeBytes }
            )
        }
        isInitialized = true
    }

    /**
     * Runs [initialize] on [Dispatchers.IO] so disk verification and cleanup never block the main thread.
     */
    suspend fun initializeAsync(context: Context) = withContext(Dispatchers.IO) {
        initialize(context)
    }

    /**
     * Ensures [CallRecordingManager] has been initialized on [Dispatchers.IO] without re-reading
     * disk metadata unnecessarily if already initialized.
     */
    suspend fun ensureInitializedAsync(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!isInitialized) {
            withContext(Dispatchers.IO) {
                ensureInitialized(ctx)
            }
        }
    }

    private fun ensureInitialized(context: Context) {
        if (!isInitialized) {
            initialize(context)
        } else {
            appContext = context.applicationContext
        }
    }

    /**
     * Returns only the [SavedCallRecording] entries belonging strictly to [contact], matched via
     * normalized phone-number metadata across all of [contact]'s saved phone numbers, sorted
     * newest first. Never falls back to unrelated contacts or display-name-only matching.
     */
    fun filterRecordingsForContact(
        contact: ContactItem,
        recordings: List<SavedCallRecording> = _sessionState.value.savedRecordings,
        defaultCountryIso: String = BlockedNumberMatcher.defaultCountryIso()
    ): List<SavedCallRecording> {
        val candidateContactNumbers = contact.phones
            .flatMap { entry ->
                listOf(entry.number, entry.normalizedNumber)
            }
            .map { it.trim() }
            .filter { it.isNotEmpty() && !BlockedNumberMatcher.isUnavailableCallerId(it) }
            .distinct()

        if (candidateContactNumbers.isEmpty() || recordings.isEmpty()) {
            return emptyList()
        }

        return recordings
            .filter { recording ->
                val recNumber = recording.phoneNumber.trim()
                if (BlockedNumberMatcher.isUnavailableCallerId(recNumber)) {
                    false
                } else {
                    candidateContactNumbers.any { contactNumber ->
                        recordingMatchesContactNumber(
                            recordingNumber = recNumber,
                            contactNumber = contactNumber,
                            defaultCountryIso = defaultCountryIso
                        )
                    }
                }
            }
            .sortedByDescending { it.timestampMillis }
    }

    internal fun recordingMatchesContactNumber(
        recordingNumber: String?,
        contactNumber: String?,
        defaultCountryIso: String = BlockedNumberMatcher.defaultCountryIso()
    ): Boolean {
        if (BlockedNumberMatcher.isUnavailableCallerId(recordingNumber) ||
            BlockedNumberMatcher.isUnavailableCallerId(contactNumber)
        ) {
            return false
        }
        if (BlockedNumberMatcher.numbersMatch(recordingNumber, contactNumber, defaultCountryIso)) {
            return true
        }
        // Handle mixed international vs domestic formatting when device locale differs from number's
        // country code (e.g., "+91 98765 43210" vs "9876543210" on an en_US device), while strictly
        // rejecting conflicting explicit international country codes (e.g., "+44" vs "+91").
        val normA = BlockedNumberMatcher.normalizeForComparison(recordingNumber, defaultCountryIso) ?: return false
        val normB = BlockedNumberMatcher.normalizeForComparison(contactNumber, defaultCountryIso) ?: return false
        if (normA.hadExplicitCountryCode && normB.hadExplicitCountryCode) {
            return false
        }
        if (normA.hadExplicitCountryCode != normB.hadExplicitCountryCode) {
            return normA.nationalDigits.length >= 10 &&
                normB.nationalDigits.length >= 10 &&
                normA.nationalDigits == normB.nationalDigits
        }
        return false
    }

    @VisibleForTesting
    internal fun setSavedRecordingsForTesting(recordings: List<SavedCallRecording>) {
        val sorted = recordings.sortedByDescending { it.timestampMillis }
        _sessionState.update {
            it.copy(
                savedRecordings = sorted,
                totalStorageUsedBytes = sorted.sumOf { rec -> rec.fileSizeBytes }
            )
        }
        isInitialized = true
    }

    suspend fun setFeatureEnabledAsync(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        setFeatureEnabled(context, enabled)
    }

    suspend fun setAnnounceConsentEnabledAsync(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        setAnnounceConsentEnabled(context, enabled)
    }

    suspend fun setSilentInstantStartEnabledAsync(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        setSilentInstantStartEnabled(context, enabled)
    }

    suspend fun setAutoSpeakerEnabledAsync(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        setAutoSpeakerEnabled(context, enabled)
    }

    suspend fun setRecordingQualityAsync(context: Context, quality: CallRecordingQuality) = withContext(Dispatchers.IO) {
        setRecordingQuality(context, quality)
    }

    suspend fun setAudioFormatAsync(context: Context, format: CallRecordingAudioFormat) = withContext(Dispatchers.IO) {
        setAudioFormat(context, format)
    }

    suspend fun setStorageLocationAsync(context: Context, location: CallRecordingStorageLocation) = withContext(Dispatchers.IO) {
        setStorageLocation(context, location)
    }

    suspend fun setAutoRecordEnabledAsync(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        setAutoRecordEnabled(context, enabled)
    }

    suspend fun setAutoRecordRuleAsync(context: Context, rule: AutoRecordingRule) = withContext(Dispatchers.IO) {
        setAutoRecordRule(context, rule)
    }

    suspend fun addAutoRecordContactAsync(
        context: Context,
        displayName: String?,
        phoneNumber: String
    ): Boolean = withContext(Dispatchers.IO) {
        addAutoRecordContact(context, displayName, phoneNumber)
    }

    suspend fun removeAutoRecordContactAsync(context: Context, ruleId: String) = withContext(Dispatchers.IO) {
        removeAutoRecordContact(context, ruleId)
    }

    fun setFeatureEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FEATURE_ENABLED, enabled)
            .apply()
        if (!enabled && _sessionState.value.isRecordingActive) {
            stopRecording(reason = "Call recording disabled in settings.")
        }
        _sessionState.update { it.copy(isFeatureEnabled = enabled) }
    }

    fun setAnnounceConsentEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ANNOUNCE_CONSENT, enabled)
            .apply()
        _sessionState.update { it.copy(announceConsentEnabled = enabled) }
    }

    /**
     * Consent confirmation cannot be bypassed in v1.0+; always enforces `false`.
     */
    fun setSilentInstantStartEnabled(context: Context, @Suppress("UNUSED_PARAMETER") enabled: Boolean) {
        ensureInitialized(context)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SILENT_INSTANT_START, false)
            .apply()
        _sessionState.update { it.copy(silentInstantStartEnabled = false) }
    }

    fun setAutoSpeakerEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_SPEAKER, enabled)
            .apply()
        _sessionState.update { it.copy(autoSpeakerForAcousticCapture = enabled) }
    }

    fun setRecordingQuality(context: Context, quality: CallRecordingQuality) {
        ensureInitialized(context)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUALITY_ID, quality.id)
            .apply()
        _sessionState.update { it.copy(selectedQuality = quality) }
    }

    fun setAudioFormat(context: Context, format: CallRecordingAudioFormat) {
        ensureInitialized(context)
        val safeFormat = if (format.isSupported()) format else CallRecordingAudioFormat.M4A_AAC
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUDIO_FORMAT_ID, safeFormat.id)
            .apply()
        _sessionState.update { it.copy(selectedAudioFormat = safeFormat) }
    }

    fun setStorageLocation(context: Context, location: CallRecordingStorageLocation) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STORAGE_ID, location.id)
            .apply()
        val dirPath = resolveRecordingDirectory(ctx, location).absolutePath
        _sessionState.update {
            it.copy(
                selectedStorage = location,
                activeStorageDirectoryPath = dirPath
            )
        }
    }

    fun setAutoRecordEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_RECORD_ENABLED, enabled)
            .apply()
        _sessionState.update { it.copy(autoRecordEnabled = enabled) }
    }

    fun setAutoRecordRule(context: Context, rule: AutoRecordingRule) {
        ensureInitialized(context)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUTO_RECORD_RULE, rule.id)
            .apply()
        _sessionState.update { it.copy(autoRecordRule = rule) }
    }

    fun addAutoRecordContact(
        context: Context,
        displayName: String?,
        phoneNumber: String
    ): Boolean {
        ensureInitialized(context)
        val normalized = normalizePhoneDigits(phoneNumber)
        if (normalized.length < 3) return false
        val ctx = context.applicationContext
        val current = _sessionState.value.autoRecordSelectedContacts
        if (current.any { phonesMatchForAutoRecord(it.normalizedDigits, normalized) }) {
            return false
        }
        val cleanNumber = phoneNumber.trim()
        val label = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: cleanNumber
        val next = current + AutoRecordContactRule(
            id = UUID.randomUUID().toString(),
            displayName = label,
            phoneNumber = cleanNumber,
            normalizedDigits = normalized
        )
        saveAutoRecordContacts(ctx, next)
        _sessionState.update { it.copy(autoRecordSelectedContacts = next) }
        return true
    }

    fun removeAutoRecordContact(context: Context, ruleId: String) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val next = _sessionState.value.autoRecordSelectedContacts.filterNot { it.id == ruleId }
        saveAutoRecordContacts(ctx, next)
        _sessionState.update { it.copy(autoRecordSelectedContacts = next) }
    }

    fun setAutoCleanupPolicy(context: Context, policy: AutoCleanupPolicy) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUTO_CLEANUP_POLICY, policy.id)
            .apply()
        _sessionState.update { it.copy(autoCleanupPolicy = policy) }
        if (policy != AutoCleanupPolicy.NEVER) {
            applyAutoCleanup(ctx)
        }
    }

    suspend fun setAutoCleanupPolicyAsync(context: Context, policy: AutoCleanupPolicy): Int =
        withContext(Dispatchers.IO) {
            val ctx = context.applicationContext
            ensureInitialized(ctx)
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_AUTO_CLEANUP_POLICY, policy.id)
                .apply()
            _sessionState.update { it.copy(autoCleanupPolicy = policy) }
            if (policy != AutoCleanupPolicy.NEVER) {
                applyAutoCleanup(ctx)
            } else {
                0
            }
        }

    fun applyAutoCleanup(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val state = _sessionState.value
        val (kept, deletedCount) = pruneRecordingsForPolicy(
            context = ctx,
            recordings = state.savedRecordings,
            policy = state.autoCleanupPolicy,
            nowMillis = nowMillis
        )
        if (deletedCount > 0) {
            _sessionState.update {
                it.copy(
                    savedRecordings = kept,
                    totalStorageUsedBytes = kept.sumOf { rec -> rec.fileSizeBytes }
                )
            }
        }
        return deletedCount
    }

    suspend fun applyAutoCleanupAsync(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        applyAutoCleanup(context, nowMillis)
    }

    fun normalizePhoneDigits(raw: String?): String {
        return raw.orEmpty().filter { it.isDigit() }
    }

    private fun phonesMatchForAutoRecord(savedDigits: String, candidateDigits: String): Boolean {
        if (savedDigits.isBlank() || candidateDigits.isBlank()) return false
        if (savedDigits == candidateDigits) return true
        val compareLen = minOf(savedDigits.length, candidateDigits.length, 10)
        return compareLen >= 7 &&
            savedDigits.takeLast(compareLen) == candidateDigits.takeLast(compareLen)
    }

    /**
     * Pure rule evaluator for Automatic Call Recording.
     */
    fun shouldAutoRecordCall(
        phoneNumber: String,
        displayName: String?,
        isUnknownNumber: Boolean,
        state: CallRecordingSessionState = _sessionState.value
    ): Boolean {
        if (!state.isFeatureEnabled || !state.autoRecordEnabled) return false
        return when (state.autoRecordRule) {
            AutoRecordingRule.ALL_SUPPORTED_CALLS -> true
            AutoRecordingRule.UNKNOWN_NUMBERS -> {
                isUnknownNumber || displayName.isNullOrBlank()
            }
            AutoRecordingRule.SELECTED_CONTACTS -> {
                val candidateDigits = normalizePhoneDigits(phoneNumber)
                if (candidateDigits.isEmpty()) return false
                state.autoRecordSelectedContacts.any { rule ->
                    phonesMatchForAutoRecord(rule.normalizedDigits, candidateDigits)
                }
            }
        }
    }

    /**
     * Invoked when a Telecom call transitions to [Call.STATE_ACTIVE].
     * Never starts silent background recording without explicit per-call user confirmation.
     * Instead, when Auto Recording rules match, schedules a visible consent prompt
     * (`pendingConsentPromptCallId`) so the in-call UI asks the user to confirm before recording.
     * Returns `false` because audio capture does not begin until the user confirms.
     */
    fun maybeStartAutoRecordingForActiveCall(
        context: Context,
        callId: String,
        phoneNumber: String,
        displayName: String?,
        @Suppress("UNUSED_PARAMETER") isIncoming: Boolean,
        isUnknownNumber: Boolean,
        @Suppress("UNUSED_PARAMETER") simLabel: String = "SIM 1",
        @Suppress("UNUSED_PARAMETER") isCallActiveOverride: Boolean = false
    ): Boolean {
        ensureInitialized(context)
        val state = _sessionState.value
        if (callId.isBlank() || autoRecordAttemptedCallIds.contains(callId)) return false
        if (state.isRecordingActive || state.isAnnouncingConsent) return false
        if (!shouldAutoRecordCall(phoneNumber, displayName, isUnknownNumber, state)) return false

        autoRecordAttemptedCallIds.add(callId)
        _sessionState.update { it.copy(pendingConsentPromptCallId = callId) }
        return false
    }

    fun dismissPendingConsentPrompt(callId: String? = null) {
        _sessionState.update { current ->
            if (callId == null || current.pendingConsentPromptCallId == callId) {
                current.copy(pendingConsentPromptCallId = null)
            } else {
                current
            }
        }
    }

    fun clearAutoRecordTrackingForCall(callId: String? = null) {
        if (callId == null) {
            autoRecordAttemptedCallIds.clear()
            _sessionState.update { it.copy(pendingConsentPromptCallId = null) }
        } else {
            autoRecordAttemptedCallIds.remove(callId)
            dismissPendingConsentPrompt(callId)
        }
    }

    /**
     * Inspects actual runtime permissions, Default Phone App role, OEM CAPTURE_AUDIO_OUTPUT
     * privilege, Android version/OEM restrictions, and local storage usage on the current device.
     */
    fun inspectDeviceCapabilities(context: Context): DeviceRecordingCapabilityReport {
        val ctx = context.applicationContext
        val state = _sessionState.value
        val policy = AppOpsAndAudioPolicyInspector.inspect(ctx)

        val hasReadPhoneState = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val isDefaultDialer = CallStateManager.isDefaultDialer(ctx)
        val storageDir = resolveRecordingDirectory(ctx, state.selectedStorage)
        val freeBytes = try {
            val stat = StatFs(storageDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }

        val manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Android" }
        val model = Build.MODEL.orEmpty().ifBlank { "Device" }
        val release = Build.VERSION.RELEASE.orEmpty().ifBlank { "${Build.VERSION.SDK_INT}" }
        val sdk = Build.VERSION.SDK_INT
        val supportedFormatCount = CallRecordingAudioFormat.supportedFormats(sdk).size
        val totalUsedBytes = state.savedRecordings.sumOf { it.fileSizeBytes }

        val oemRestrictionSummary = when {
            policy.hasCaptureAudioOutputPrivilege ->
                "System CAPTURE_AUDIO_OUTPUT privilege is granted; direct two-way cellular line capture (VOICE_CALL) is permitted."
            sdk >= Build.VERSION_CODES.Q ->
                "Android $release (API $sdk) restricts CAPTURE_AUDIO_OUTPUT (VOICE_CALL) to privileged system/OEM dialers even when HET Dialer is set as Default Phone App. During active cellular calls (MODE_IN_CALL), Android AudioPolicyService can silence non-privileged microphone capture (isClientSilenced=true), causing empty or silent audio. HET Dialer validates recorded audio energy and refuses to save silent files as valid recordings."
            sdk >= Build.VERSION_CODES.P ->
                "Android 9 (API 28) restricts third-party VOICE_CALL capture. Recording uses supported microphone audio sources where permitted by the OEM firmware."
            else ->
                "Uses standard Android MediaRecorder audio sources supported by this device."
        }

        val level = when {
            !state.isFeatureEnabled -> RecordingAvailabilityLevel.DISABLED_IN_SETTINGS
            !policy.hasRecordAudioPermission || !policy.appOpsRecordAudioAllowed ->
                RecordingAvailabilityLevel.PERMISSION_REQUIRED
            policy.hasCaptureAudioOutputPrivilege -> RecordingAvailabilityLevel.OEM_PRIVILEGED_TWO_WAY
            else -> RecordingAvailabilityLevel.ACOUSTIC_VOICE_COMMUNICATION_SUPPORTED
        }

        val (badge, headline, explanation) = when {
            level == RecordingAvailabilityLevel.DISABLED_IN_SETTINGS -> Triple(
                "Disabled",
                "Call Recording is Turned Off",
                "Turn on the Call Recording toggle above to enable manual or automatic in-call recording."
            )
            !policy.hasRecordAudioPermission -> Triple(
                "Permission Needed",
                "Microphone Permission Required (RECORD_AUDIO)",
                "Grant RECORD_AUDIO permission so Android MediaRecorder can access supported audio input during calls."
            )
            !policy.appOpsRecordAudioAllowed -> Triple(
                "AppOps Blocked",
                "Microphone Access Blocked by Android Privacy / AppOps",
                "Android AppOps is currently denying OPSTR_RECORD_AUDIO for HET Dialer (for example via the system Microphone privacy toggle or app permissions). Re-enable microphone access in system settings before recording."
            )
            level == RecordingAvailabilityLevel.OEM_PRIVILEGED_TWO_WAY -> Triple(
                "Full Two-Way Line",
                "OEM Privileged Two-Way Call Audio Enabled",
                "This package holds system CAPTURE_AUDIO_OUTPUT privilege for direct cellular downlink/uplink recording without simulating audio."
            )
            state.lastDiagnosticCode == RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS -> Triple(
                "Silenced by OS (Android $release)",
                "Call Audio Capture Restricted on $manufacturer $model",
                "During your recent cellular call on $manufacturer $model (Android $release / API $sdk), Android AudioPolicyService silenced non-privileged audio capture. Without system CAPTURE_AUDIO_OUTPUT privilege, user-installed dialers cannot bypass OS cellular call silencing. HET Dialer discards silent recordings instead of saving empty audio."
            )
            else -> Triple(
                "Mic Fallback (OS-Limited · Android $release)",
                "Two-Way Cellular Capture Unavailable · Mic Path Subject to OS Policy",
                "On $manufacturer $model (Android $release / API $sdk), Android restricts CAPTURE_AUDIO_OUTPUT to privileged system apps even when set as Default Phone App. Direct two-way cellular line capture (VOICE_CALL) is unavailable. HET Dialer attempts standard microphone sources (VOICE_COMMUNICATION / VOICE_RECOGNITION / MIC), monitors OS silencing live, verifies recorded audio energy, and reports an error if the device silences audio during the call."
            )
        }

        val lastDiagnosticSummary = state.lastErrorOrRestrictionMessage
            ?: state.lastDiagnosticCode.shortLabel

        return DeviceRecordingCapabilityReport(
            deviceManufacturer = manufacturer,
            deviceModel = model,
            androidRelease = release,
            sdkInt = sdk,
            hasRecordAudioPermission = policy.hasRecordAudioPermission,
            isDefaultDialer = isDefaultDialer,
            hasCaptureAudioOutputPrivilege = policy.hasCaptureAudioOutputPrivilege,
            availabilityLevel = level,
            statusBadgeText = badge,
            statusHeadline = headline,
            technicalExplanation = explanation,
            freeStorageBytes = freeBytes,
            storageDirectoryPath = storageDir.absolutePath,
            isInternalPrivateDirectory = state.selectedStorage == CallRecordingStorageLocation.APP_INTERNAL_PRIVATE ||
                storageDir.absolutePath.startsWith(ctx.filesDir.absolutePath),
            hasReadPhoneStatePermission = hasReadPhoneState,
            twoWayAudioAvailable = policy.hasCaptureAudioOutputPrivilege,
            oemRestrictionSummary = oemRestrictionSummary,
            totalRecordingsCount = state.savedRecordings.size,
            totalRecordingsSizeBytes = totalUsedBytes,
            supportedFormatsCount = supportedFormatCount,
            appOpsRecordAudioAllowed = policy.appOpsRecordAudioAllowed,
            isMicrophoneMuted = policy.isMicrophoneMuted,
            currentAudioModeLabel = policy.audioModeLabel,
            lastSessionDiagnosticCode = state.lastDiagnosticCode,
            lastSessionDiagnosticSummary = lastDiagnosticSummary
        )
    }

    /**
     * Runs [inspectDeviceCapabilities] on [Dispatchers.IO] so directory setup and [StatFs] disk
     * queries never block the main thread.
     */
    suspend fun inspectDeviceCapabilitiesAsync(context: Context): DeviceRecordingCapabilityReport =
        withContext(Dispatchers.IO) {
            inspectDeviceCapabilities(context)
        }

    /**
     * Lightweight, zero-disk-I/O initial snapshot suitable for immediate composition while
     * [inspectDeviceCapabilitiesAsync] loads storage availability on [Dispatchers.IO].
     */
    fun inspectDeviceCapabilitiesFastSnapshot(context: Context): DeviceRecordingCapabilityReport {
        val ctx = context.applicationContext
        val state = _sessionState.value
        val policy = AppOpsAndAudioPolicyInspector.inspect(ctx)
        val hasReadPhoneState = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val isDefaultDialer = CallStateManager.isDefaultDialer(ctx)
        val manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Android" }
        val model = Build.MODEL.orEmpty().ifBlank { "Device" }
        val release = Build.VERSION.RELEASE.orEmpty().ifBlank { "${Build.VERSION.SDK_INT}" }
        val sdk = Build.VERSION.SDK_INT
        val level = when {
            !state.isFeatureEnabled -> RecordingAvailabilityLevel.DISABLED_IN_SETTINGS
            !policy.hasRecordAudioPermission || !policy.appOpsRecordAudioAllowed ->
                RecordingAvailabilityLevel.PERMISSION_REQUIRED
            policy.hasCaptureAudioOutputPrivilege -> RecordingAvailabilityLevel.OEM_PRIVILEGED_TWO_WAY
            else -> RecordingAvailabilityLevel.ACOUSTIC_VOICE_COMMUNICATION_SUPPORTED
        }
        val (badge, headline, explanation) = when {
            level == RecordingAvailabilityLevel.DISABLED_IN_SETTINGS -> Triple(
                "Disabled",
                "Call Recording is Turned Off",
                "Turn on the Call Recording toggle above to enable manual or automatic in-call recording."
            )
            !policy.hasRecordAudioPermission -> Triple(
                "Permission Needed",
                "Microphone Permission Required (RECORD_AUDIO)",
                "Grant RECORD_AUDIO permission so Android MediaRecorder can access supported audio input during calls."
            )
            !policy.appOpsRecordAudioAllowed -> Triple(
                "AppOps Blocked",
                "Microphone Access Blocked by Android Privacy / AppOps",
                "Android AppOps is currently denying microphone capture for HET Dialer."
            )
            level == RecordingAvailabilityLevel.OEM_PRIVILEGED_TWO_WAY -> Triple(
                "Full Two-Way Line",
                "OEM Privileged Two-Way Call Audio Enabled",
                "This package holds system CAPTURE_AUDIO_OUTPUT privilege for direct cellular downlink/uplink recording without simulating audio."
            )
            else -> Triple(
                "Mic Fallback (OS-Limited · Android $release)",
                "Two-Way Cellular Capture Unavailable · Mic Path Subject to OS Policy",
                "On $manufacturer $model (Android $release / API $sdk), Android restricts CAPTURE_AUDIO_OUTPUT to privileged system apps even when set as Default Phone App. Direct two-way cellular line capture (VOICE_CALL) is unavailable."
            )
        }
        return DeviceRecordingCapabilityReport(
            deviceManufacturer = manufacturer,
            deviceModel = model,
            androidRelease = release,
            sdkInt = sdk,
            hasRecordAudioPermission = policy.hasRecordAudioPermission,
            isDefaultDialer = isDefaultDialer,
            hasCaptureAudioOutputPrivilege = policy.hasCaptureAudioOutputPrivilege,
            availabilityLevel = level,
            statusBadgeText = badge,
            statusHeadline = headline,
            technicalExplanation = explanation,
            freeStorageBytes = 0L,
            storageDirectoryPath = state.activeStorageDirectoryPath,
            isInternalPrivateDirectory = state.selectedStorage == CallRecordingStorageLocation.APP_INTERNAL_PRIVATE,
            hasReadPhoneStatePermission = hasReadPhoneState,
            twoWayAudioAvailable = policy.hasCaptureAudioOutputPrivilege,
            oemRestrictionSummary = "",
            totalRecordingsCount = state.savedRecordings.size,
            totalRecordingsSizeBytes = state.savedRecordings.sumOf { it.fileSizeBytes },
            supportedFormatsCount = CallRecordingAudioFormat.supportedFormats(sdk).size,
            appOpsRecordAudioAllowed = policy.appOpsRecordAudioAllowed,
            isMicrophoneMuted = policy.isMicrophoneMuted,
            currentAudioModeLabel = policy.audioModeLabel,
            lastSessionDiagnosticCode = state.lastDiagnosticCode,
            lastSessionDiagnosticSummary = state.lastErrorOrRestrictionMessage ?: state.lastDiagnosticCode.shortLabel
        )
    }

    /**
     * Resolves and secures the call recording directory.
     * Defaults to the app's sandboxed private internal directory (`context.filesDir/CallRecordings`),
     * enforcing owner-only POSIX permissions and a `.nomedia` sentinel so external apps and
     * media scanners cannot access private recordings.
     */
    fun resolveRecordingDirectory(
        context: Context,
        location: CallRecordingStorageLocation = _sessionState.value.selectedStorage
    ): File {
        val ctx = context.applicationContext
        val baseDir = when (location) {
            CallRecordingStorageLocation.APP_INTERNAL_PRIVATE -> {
                ctx.filesDir
            }
            CallRecordingStorageLocation.APP_EXTERNAL_MEDIA -> {
                ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: ctx.filesDir
            }
        }
        val dir = File(baseDir, "CallRecordings")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        enforceSecureDirectoryPermissions(dir)
        return dir
    }

    fun enforceSecureDirectoryPermissions(dir: File) {
        try {
            dir.setReadable(false, false)
            dir.setReadable(true, true)
            dir.setWritable(false, false)
            dir.setWritable(true, true)
            dir.setExecutable(false, false)
            dir.setExecutable(true, true)
            val noMedia = File(dir, ".nomedia")
            if (!noMedia.exists()) {
                noMedia.createNewFile()
                enforceOwnerOnlyFilePermissions(noMedia)
            }
        } catch (_: Exception) {
        }
    }

    fun enforceOwnerOnlyFilePermissions(file: File) {
        try {
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
        } catch (_: Exception) {
        }
    }

    /**
     * Starts genuine call recording after explicit user confirmation and participant consent notification.
     * Never creates fake or empty files. If MediaRecorder is blocked by Android 17 / Motorola baseband,
     * cleans up immediately and reports the exact hardware/OS error.
     */
    fun startRecordingWithConsent(
        context: Context,
        callId: String,
        phoneNumber: String,
        displayName: String?,
        isIncoming: Boolean,
        simLabel: String = "SIM 1",
        isCallActiveOverride: Boolean = false
    ) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val currentState = _sessionState.value

        if (!currentState.isFeatureEnabled) {
            val msg = "Call recording is turned OFF in Call Recording settings."
            _sessionState.update {
                it.copy(
                    lastDiagnosticCode = RecordingDiagnosticCode.READY,
                    lastErrorOrRestrictionMessage = msg
                )
            }
            CallStateManager.showStatusMessage(msg)
            return
        }

        if (currentState.isRecordingActive || currentState.isAnnouncingConsent) {
            return
        }

        val policy = AppOpsAndAudioPolicyInspector.inspect(ctx)
        if (!policy.hasRecordAudioPermission) {
            val msg = "Microphone permission (RECORD_AUDIO) is required to record calls."
            _sessionState.update {
                it.copy(
                    lastDiagnosticCode = RecordingDiagnosticCode.PERMISSION_DENIED,
                    lastErrorOrRestrictionMessage = msg
                )
            }
            CallStateManager.showStatusMessage(msg)
            return
        }

        if (!policy.appOpsRecordAudioAllowed) {
            val msg = "Microphone capture is currently blocked by Android AppOps / privacy controls (OPSTR_RECORD_AUDIO denied). Enable microphone access in system settings and try again."
            _sessionState.update {
                it.copy(
                    lastDiagnosticCode = RecordingDiagnosticCode.APP_OPS_DENIED,
                    lastErrorOrRestrictionMessage = msg
                )
            }
            CallStateManager.showStatusMessage(msg)
            return
        }

        activeCallDirectionLabel = if (isIncoming) "Incoming" else "Outgoing"
        activeSimLabel = simLabel
        val targetDir = resolveRecordingDirectory(ctx, currentState.selectedStorage)

        val hasCapturePrivilege = policy.hasCaptureAudioOutputPrivilege

        if (!hasCapturePrivilege && currentState.autoSpeakerForAcousticCapture) {
            CallStateManager.ensureSpeakerphoneAndUnmutedForAi(ctx)
        }

        if (currentState.announceConsentEnabled) {
            _sessionState.update {
                it.copy(
                    isAnnouncingConsent = true,
                    activeCallId = callId,
                    activeNumber = phoneNumber,
                    activeDisplayName = displayName,
                    activeStorageDirectoryPath = targetDir.absolutePath,
                    isCaptureSilencedByOs = false,
                    lastErrorOrRestrictionMessage = null
                )
            }
            playConsentDisclosureThenStartRecorder(
                context = ctx,
                callId = callId,
                phoneNumber = phoneNumber,
                displayName = displayName,
                hasCapturePrivilege = hasCapturePrivilege,
                isCallActiveOverride = isCallActiveOverride
            )
        } else {
            beginMediaRecorderCapture(
                context = ctx,
                callId = callId,
                phoneNumber = phoneNumber,
                displayName = displayName,
                hasCapturePrivilege = hasCapturePrivilege,
                isCallActiveOverride = isCallActiveOverride
            )
        }
    }

    private fun playConsentDisclosureThenStartRecorder(
        context: Context,
        callId: String,
        phoneNumber: String,
        displayName: String?,
        hasCapturePrivilege: Boolean,
        isCallActiveOverride: Boolean = false
    ) {
        // Play an audible alert beep first and always release ToneGenerator once finished
        releaseConsentToneGenerator()
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 85)
            consentToneGenerator = toneGen
            toneGen.startTone(ToneGenerator.TONE_SUP_CONFIRM, 240)
            mainHandler.postDelayed(releaseConsentToneRunnable, 350L)
        } catch (_: Exception) {
            releaseConsentToneGenerator()
        }

        try {
            consentTts?.stop()
            consentTts?.shutdown()
        } catch (_: Exception) {
        }

        var startedRecorder = false
        val proceedToRecord = Runnable {
            if (!startedRecorder && _sessionState.value.isAnnouncingConsent) {
                startedRecorder = true
                try {
                    consentTts?.stop()
                    consentTts?.shutdown()
                } catch (_: Exception) {
                }
                consentTts = null
                beginMediaRecorderCapture(
                    context = context,
                    callId = callId,
                    phoneNumber = phoneNumber,
                    displayName = displayName,
                    hasCapturePrivilege = hasCapturePrivilege,
                    isCallActiveOverride = isCallActiveOverride
                )
            }
        }

        // Fallback timeout so if TTS hangs on the device, MediaRecorder still starts promptly
        mainHandler.postDelayed(proceedToRecord, 3400L)

        consentTts = TextToSpeech(context) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS && _sessionState.value.isAnnouncingConsent) {
                    val tts = consentTts ?: return@post
                    tts.setLanguage(Locale.US)
                    tts.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                mainHandler.removeCallbacks(proceedToRecord)
                                proceedToRecord.run()
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                mainHandler.removeCallbacks(proceedToRecord)
                                proceedToRecord.run()
                            }
                        }
                    })
                    val params = Bundle().apply {
                        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_VOICE_CALL)
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                    }
                    val speakRes = tts.speak(
                        "This call is now being recorded.",
                        TextToSpeech.QUEUE_FLUSH,
                        params,
                        "CONSENT_ANNOUNCEMENT"
                    )
                    if (speakRes == TextToSpeech.ERROR) {
                        mainHandler.removeCallbacks(proceedToRecord)
                        proceedToRecord.run()
                    }
                } else {
                    mainHandler.removeCallbacks(proceedToRecord)
                    proceedToRecord.run()
                }
            }
        }
    }

    private fun beginMediaRecorderCapture(
        context: Context,
        callId: String,
        phoneNumber: String,
        displayName: String?,
        hasCapturePrivilege: Boolean,
        isCallActiveOverride: Boolean = false
    ) {
        val currentCall = CallStateManager.activeCallUiState.value
        val isCallConnected = isCallActiveOverride || (currentCall != null && currentCall.state == Call.STATE_ACTIVE)
        if (!isCallConnected) {
            _sessionState.update {
                it.copy(
                    isAnnouncingConsent = false,
                    isRecordingActive = false
                )
            }
            return
        }

        val state = _sessionState.value
        val policy = AppOpsAndAudioPolicyInspector.inspect(context)
        val format = if (state.selectedAudioFormat.isSupported()) {
            state.selectedAudioFormat
        } else {
            CallRecordingAudioFormat.M4A_AAC
        }
        val dir = resolveRecordingDirectory(context, state.selectedStorage)
        val timestamp = System.currentTimeMillis()
        val sanitizedNumber = phoneNumber.replace(Regex("[^0-9+]"), "").ifBlank { "call" }
        val fileName = "Call_${sanitizedNumber}_${timestamp}.${format.fileExtension}"
        val targetFile = File(dir, fileName)

        // CRITICAL (Android 11-17): Promote InCallService to FOREGROUND_SERVICE_TYPE_PHONE_CALL |
        // FOREGROUND_SERVICE_TYPE_MICROPHONE synchronously BEFORE MediaRecorder.start() so the OS
        // recognizes active microphone foreground-service eligibility prior to opening audio input.
        CallStateManager.prepareForegroundServiceForRecording(enable = true)

        // Try supported public AudioSources in order of genuine platform capability:
        // 1. VOICE_CALL (only if OEM CAPTURE_AUDIO_OUTPUT is granted)
        // 2. VOICE_COMMUNICATION (voice communication microphone path)
        // 3. VOICE_RECOGNITION (clean unattenuated mic path)
        // 4. MIC (standard hardware microphone)
        // 5. DEFAULT (device default fallback if preset sources fail initialization)
        val candidateSources = buildList {
            if (hasCapturePrivilege) {
                add(MediaRecorder.AudioSource.VOICE_CALL to "VOICE_CALL (Two-Way Line)")
            }
            add(MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION (Mic)")
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION (Mic)")
            add(MediaRecorder.AudioSource.MIC to "MIC (Microphone)")
            add(MediaRecorder.AudioSource.DEFAULT to "DEFAULT (Mic)")
        }

        var lastException: Exception? = null
        var allExceptionsUnsupported = true
        val attemptErrors = mutableListOf<String>()
        var startedSourceInt = MediaRecorder.AudioSource.VOICE_COMMUNICATION
        var startedSourceLabel: String? = null
        var activeRecorder: CallRecorderHandle? = null
        var startedImmediatelySilenced = false

        for ((index, candidatePair) in candidateSources.withIndex()) {
            val (sourceInt, sourceLabel) = candidatePair
            var candidateRecorder: CallRecorderHandle? = null
            try {
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                candidateRecorder = recorderFactoryForTesting?.invoke(context)
                    ?: AndroidMediaRecorderHandle(context)
                candidateRecorder.setAudioSource(sourceInt)
                // Android MediaRecorder requires setPrivacySensitive() in the Initialized state
                // (after setAudioSource() and strictly before setOutputFormat()).
                candidateRecorder.setPrivacySensitive(false)
                configureRecorderFormat(candidateRecorder, format, state.selectedQuality)
                candidateRecorder.setOutputFile(targetFile.absolutePath)
                candidateRecorder.setOnErrorListener { what, extra ->
                    activeCaptureTelemetry = activeCaptureTelemetry?.copy(
                        recorderErrorWhat = what,
                        recorderErrorExtra = extra
                    )
                }
                candidateRecorder.setOnInfoListener { _, _ -> }
                candidateRecorder.registerSilencedCallback(mainExecutor) { isSilenced, deviceLabel ->
                    val currentTelemetry = activeCaptureTelemetry
                    if (currentTelemetry != null) {
                        val becameSilenced = isSilenced && !currentTelemetry.wasClientSilencedByOs
                        val updated = currentTelemetry.copy(
                            wasClientSilencedByOs = currentTelemetry.wasClientSilencedByOs || isSilenced,
                            silencedEventsCount = currentTelemetry.silencedEventsCount + if (isSilenced) 1 else 0,
                            activeAudioDeviceType = deviceLabel ?: currentTelemetry.activeAudioDeviceType
                        )
                        activeCaptureTelemetry = updated
                        if (becameSilenced) {
                            notifyCaptureSilencedByOs(updated)
                        }
                    }
                }
                candidateRecorder.prepare()
                candidateRecorder.start()
                enforceOwnerOnlyFilePermissions(targetFile)

                val silencedAtStart = candidateRecorder.isCurrentlyClientSilenced()
                val hasMoreCandidates = index < candidateSources.lastIndex
                if (silencedAtStart && hasMoreCandidates) {
                    // Android silenced this audio source immediately; probe remaining public sources
                    // in case another source is permitted by the device's audio policy.
                    // Abort via reset() + release() WITHOUT stop(): calling stop() with zero encoded
                    // frames triggers native Stagefright "stop failed: -1007" while we discard the file anyway.
                    attemptErrors.add("$sourceLabel: silenced by OS immediately")
                    try {
                        candidateRecorder.unregisterSilencedCallback()
                    } catch (_: Exception) {
                    }
                    try {
                        candidateRecorder.reset()
                    } catch (_: Exception) {
                    }
                    try {
                        candidateRecorder.release()
                    } catch (_: Exception) {
                    }
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    continue
                }

                activeRecorder = candidateRecorder
                startedSourceInt = sourceInt
                startedSourceLabel = sourceLabel
                startedImmediatelySilenced = silencedAtStart
                break
            } catch (e: Exception) {
                lastException = e
                if (e !is IllegalArgumentException && e !is UnsupportedOperationException) {
                    allExceptionsUnsupported = false
                }
                attemptErrors.add("$sourceLabel: ${e.javaClass.simpleName}(${e.localizedMessage ?: "failed"})")
                try {
                    candidateRecorder?.unregisterSilencedCallback()
                } catch (_: Exception) {
                }
                try {
                    candidateRecorder?.reset()
                } catch (_: Exception) {
                }
                try {
                    candidateRecorder?.release()
                } catch (_: Exception) {
                }
                if (targetFile.exists()) {
                    targetFile.delete()
                }
            }
        }

        if (activeRecorder != null && startedSourceLabel != null) {
            activeRecorderHandle = activeRecorder
            activeOutputFile = targetFile
            activeRecordingFormat = format
            recordingStartMillis = System.currentTimeMillis()
            activeAudioSourceName = startedSourceLabel

            val initialTelemetry = AudioCaptureTelemetry(
                audioSourceInt = startedSourceInt,
                audioSourceLabel = startedSourceLabel,
                isTwoWayPrivileged = hasCapturePrivilege && startedSourceInt == MediaRecorder.AudioSource.VOICE_CALL,
                activeAudioModeAtStart = policy.audioMode,
                wasClientSilencedByOs = startedImmediatelySilenced,
                silencedEventsCount = if (startedImmediatelySilenced) 1 else 0,
                activeAudioDeviceType = activeRecorder.getActiveAudioDeviceLabel(),
                sourceAttemptErrors = attemptErrors.toList()
            )
            activeCaptureTelemetry = initialTelemetry

            val initialDiagnostic = when {
                startedImmediatelySilenced -> RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS
                policy.isMicrophoneMuted -> RecordingDiagnosticCode.MICROPHONE_MUTED
                !hasCapturePrivilege -> RecordingDiagnosticCode.DEVICE_RESTRICTION_TWO_WAY_UNAVAILABLE
                else -> RecordingDiagnosticCode.READY
            }
            val initialWarning = when {
                startedImmediatelySilenced ->
                    "Android ${Build.VERSION.RELEASE.orEmpty().ifBlank { "API ${Build.VERSION.SDK_INT}" }} is silencing call audio capture ($startedSourceLabel). Recording may contain no audible sound."
                policy.isMicrophoneMuted ->
                    "Microphone is currently muted; unmute to capture your voice."
                else -> null
            }

            _sessionState.update {
                it.copy(
                    isAnnouncingConsent = false,
                    isRecordingActive = true,
                    activeCallId = callId,
                    activeNumber = phoneNumber,
                    activeDisplayName = displayName,
                    elapsedSeconds = 0L,
                    peakAmplitude = 0,
                    audioSourceLabel = startedSourceLabel,
                    activeStorageDirectoryPath = dir.absolutePath,
                    isCaptureSilencedByOs = startedImmediatelySilenced,
                    lastDiagnosticCode = initialDiagnostic,
                    lastErrorOrRestrictionMessage = initialWarning
                )
            }
            CallStateManager.setRecordingActiveState(true)
            val storageLabel = if (state.selectedStorage == CallRecordingStorageLocation.APP_INTERNAL_PRIVATE) {
                "private vault"
            } else {
                "app media storage"
            }
            val statusNotice = initialWarning
                ?: "Recording to $storageLabel ($startedSourceLabel · ${format.fileExtension.uppercase(Locale.US)})"
            CallStateManager.showStatusMessage(statusNotice)
            mainHandler.removeCallbacks(timerRunnable)
            mainHandler.postDelayed(timerRunnable, 500L)
        } else {
            // Downgrade foreground service cleanly because audio capture did not start.
            CallStateManager.prepareForegroundServiceForRecording(enable = false)
            if (targetFile.exists()) {
                targetFile.delete()
            }
            val osRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "API ${Build.VERSION.SDK_INT}" }
            val deviceLabel = listOf(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { "this device" }
            val diagnosticCode = when {
                lastException == null && attemptErrors.any { it.contains("silenced by OS") } ->
                    RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS
                lastException != null && allExceptionsUnsupported ->
                    RecordingDiagnosticCode.AUDIO_SOURCE_UNSUPPORTED
                else -> RecordingDiagnosticCode.AUDIO_SOURCE_INIT_FAILED
            }
            val reason = lastException?.localizedMessage
                ?: attemptErrors.lastOrNull()
                ?: "Audio input locked by cellular modem"
            val detailedError = when (diagnosticCode) {
                RecordingDiagnosticCode.AUDIO_SOURCE_UNSUPPORTED ->
                    "No supported recording audio source is available on $deviceLabel (Android $osRelease): $reason."
                RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS ->
                    "Android $osRelease on $deviceLabel silenced all available microphone sources during the active cellular call."
                else ->
                    "Call recording failed to initialize on Android $osRelease / $deviceLabel ($reason). Direct two-way cellular line capture requires system CAPTURE_AUDIO_OUTPUT privilege, and concurrent microphone capture failed."
            }
            _sessionState.update {
                it.copy(
                    isAnnouncingConsent = false,
                    isRecordingActive = false,
                    activeCallId = null,
                    isCaptureSilencedByOs = diagnosticCode == RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS,
                    lastDiagnosticCode = diagnosticCode,
                    lastErrorOrRestrictionMessage = detailedError
                )
            }
            CallStateManager.setRecordingActiveState(false)
            CallStateManager.showStatusMessage(detailedError)
        }
    }

    private fun configureRecorderFormat(
        recorder: CallRecorderHandle,
        format: CallRecordingAudioFormat,
        quality: CallRecordingQuality
    ) {
        when (format) {
            CallRecordingAudioFormat.M4A_AAC -> {
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioChannels(1)
                recorder.setAudioSamplingRate(quality.sampleRateHz)
                recorder.setAudioEncodingBitRate(quality.bitRateBps)
            }
            CallRecordingAudioFormat.THREE_GP_AMR_WB -> {
                recorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_WB)
                recorder.setAudioChannels(1)
                recorder.setAudioSamplingRate(16000)
                recorder.setAudioEncodingBitRate(23850)
            }
            CallRecordingAudioFormat.OGG_OPUS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    recorder.setOutputFormat(MediaRecorder.OutputFormat.OGG)
                    recorder.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                    recorder.setAudioChannels(1)
                    recorder.setAudioSamplingRate(if (quality == CallRecordingQuality.HIGH) 48000 else 16000)
                    recorder.setAudioEncodingBitRate(if (quality == CallRecordingQuality.HIGH) 96000 else 48000)
                } else {
                    recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    recorder.setAudioChannels(1)
                    recorder.setAudioSamplingRate(quality.sampleRateHz)
                    recorder.setAudioEncodingBitRate(quality.bitRateBps)
                }
            }
        }
    }

    /**
     * Stops the active recording, downgrades the foreground service microphone type,
     * validates container integrity and audible signal energy (rejecting OS-silenced or
     * empty recordings instead of reporting false success), and saves verified files only.
     */
    fun stopRecording(reason: String? = null) {
        mainHandler.removeCallbacks(timerRunnable)
        releaseConsentToneGenerator()

        try {
            consentTts?.stop()
            consentTts?.shutdown()
        } catch (_: Exception) {
        }
        consentTts = null

        val current = _sessionState.value
        if (!current.isRecordingActive && !current.isAnnouncingConsent) {
            return
        }

        val recorder = activeRecorderHandle
        activeRecorderHandle = null
        val file = activeOutputFile
        activeOutputFile = null
        val telemetrySnapshot = activeCaptureTelemetry
        activeCaptureTelemetry = null

        var stoppedCleanly = false
        var stopFailureMessage: String? = null
        if (recorder != null) {
            try {
                recorder.unregisterSilencedCallback()
            } catch (_: Exception) {
            }
            try {
                recorder.stop()
                stoppedCleanly = true
            } catch (e: Exception) {
                stoppedCleanly = false
                stopFailureMessage = e.localizedMessage ?: e.javaClass.simpleName
            } finally {
                try {
                    recorder.reset()
                } catch (_: Exception) {
                }
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
            }
        }

        CallStateManager.setRecordingActiveState(false)
        CallStateManager.prepareForegroundServiceForRecording(enable = false)

        val elapsedSec = ((System.currentTimeMillis() - recordingStartMillis) / 1000L)
            .coerceAtLeast(1L)

        // 1. Handle MediaRecorder.stop() finalization failure explicitly
        if (!stoppedCleanly) {
            try {
                file?.delete()
            } catch (_: Exception) {
            }
            val silencedByOs = telemetrySnapshot?.wasClientSilencedByOs == true
            val failureCode = if (silencedByOs) {
                RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS
            } else {
                RecordingDiagnosticCode.FILE_FINALIZATION_FAILED
            }
            val detail = stopFailureMessage?.let { " ($it)" }.orEmpty()
            val msg = reason ?: if (silencedByOs) {
                val osRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "API ${Build.VERSION.SDK_INT}" }
                "Android $osRelease silenced call audio capture during this call so no audio frames were recorded. No silent or corrupted file was saved."
            } else {
                "Recording failed to finalize audio file$detail. No silent or corrupted file was saved."
            }
            val failedValidation = AudioFileValidationResult(
                isValid = false,
                diagnosticCode = failureCode,
                fileExists = false,
                fileSizeBytes = 0L,
                hasAudioTrack = false,
                mimeType = activeRecordingFormat.mimeType,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = msg
            )
            _sessionState.update {
                it.copy(
                    isAnnouncingConsent = false,
                    isRecordingActive = false,
                    activeCallId = null,
                    elapsedSeconds = 0L,
                    peakAmplitude = 0,
                    isCaptureSilencedByOs = false,
                    lastDiagnosticCode = failureCode,
                    lastValidationResult = failedValidation,
                    lastErrorOrRestrictionMessage = msg
                )
            }
            CallStateManager.showStatusMessage(msg)
            return
        }

        // 2. Strict audio validation: container, audio track, duration, OS silencing & audible energy
        val validation = fileValidatorOverrideForTesting?.invoke(
            file,
            activeRecordingFormat.mimeType,
            telemetrySnapshot
        ) ?: CallRecordingAudioValidator.validateRecordedFile(
            file = file,
            expectedMimeType = activeRecordingFormat.mimeType,
            telemetry = telemetrySnapshot
        )

        if (!validation.isValid || file == null) {
            try {
                file?.delete()
            } catch (_: Exception) {
            }
            val failureMsg = validation.failureReason
                ?: reason
                ?: "Recording was not saved because no audible call audio was captured."
            _sessionState.update {
                it.copy(
                    isAnnouncingConsent = false,
                    isRecordingActive = false,
                    activeCallId = null,
                    elapsedSeconds = 0L,
                    peakAmplitude = 0,
                    isCaptureSilencedByOs = false,
                    lastDiagnosticCode = validation.diagnosticCode,
                    lastValidationResult = validation,
                    lastErrorOrRestrictionMessage = failureMsg
                )
            }
            // Never show a false success message for silent, empty, or invalid recordings
            CallStateManager.showStatusMessage(failureMsg)
            return
        }

        enforceOwnerOnlyFilePermissions(file)

        val verifiedDurationSec = if (validation.durationMs >= 1000L) {
            (validation.durationMs / 1000L).coerceAtLeast(1L)
        } else {
            extractDurationSecondsSafe(file.absolutePath, elapsedSec)
        }

        val defaultTitle = current.activeDisplayName?.takeIf { it.isNotBlank() }
            ?: current.activeNumber.ifBlank { "Recorded Call" }

        val ctx = appContext
        val isInternalDir = ctx == null || file.absolutePath.startsWith(ctx.filesDir.absolutePath)
        val validationBadge = when (validation.diagnosticCode) {
            RecordingDiagnosticCode.SINGLE_CHANNEL_SILENT -> "Verified audio (1 channel silent)"
            RecordingDiagnosticCode.SUCCESS_VERIFIED_AUDIO -> "Verified audible audio"
            else -> validation.diagnosticCode.shortLabel
        }

        val newEntry = SavedCallRecording(
            id = UUID.randomUUID().toString(),
            title = defaultTitle,
            phoneNumber = current.activeNumber,
            contactName = current.activeDisplayName,
            callDirection = activeCallDirectionLabel,
            simLabel = activeSimLabel,
            timestampMillis = recordingStartMillis,
            durationSeconds = verifiedDurationSec,
            fileSizeBytes = file.length(),
            filePath = file.absolutePath,
            audioSourceUsed = activeAudioSourceName,
            qualityLabel = current.selectedQuality.label,
            isStoredInSecureInternalDir = isInternalDir,
            formatId = activeRecordingFormat.id,
            mimeType = activeRecordingFormat.mimeType,
            audioValidationSummary = validationBadge
        )

        val updatedList = if (ctx != null) {
            val existing = loadVerifiedSavedRecordings(ctx)
            val combined = listOf(newEntry) + existing
            val (pruned, _) = pruneRecordingsForPolicy(
                context = ctx,
                recordings = combined,
                policy = current.autoCleanupPolicy,
                nowMillis = System.currentTimeMillis()
            )
            saveRecordingsMetadata(ctx, pruned)
            pruned
        } else {
            listOf(newEntry) + current.savedRecordings
        }

        _sessionState.update {
            it.copy(
                isAnnouncingConsent = false,
                isRecordingActive = false,
                activeCallId = null,
                elapsedSeconds = 0L,
                peakAmplitude = 0,
                isCaptureSilencedByOs = false,
                lastDiagnosticCode = validation.diagnosticCode,
                lastValidationResult = validation,
                lastErrorOrRestrictionMessage = validation.warningMessage,
                lastSavedRecording = newEntry,
                savedRecordings = updatedList,
                totalStorageUsedBytes = updatedList.sumOf { rec -> rec.fileSizeBytes }
            )
        }

        val savedNotice = reason ?: if (validation.diagnosticCode == RecordingDiagnosticCode.SINGLE_CHANNEL_SILENT) {
            "Call recording saved (${formatDurationShort(verifiedDurationSec)} · single channel audible)"
        } else {
            "Call recording saved to local vault (${formatDurationShort(verifiedDurationSec)})"
        }
        CallStateManager.showStatusMessage(savedNotice)
    }

    /**
     * Saves a verified audio payload directly into the secure internal directory (`files/CallRecordings`)
     * with owner-only POSIX permissions and registers it in the Recording Vault.
     */
    fun saveVerifiedInternalRecordingFile(
        context: Context,
        phoneNumber: String,
        displayName: String?,
        isIncoming: Boolean = true,
        simLabel: String = "SIM 1",
        durationSeconds: Long = 15L,
        audioSourceLabel: String = "VOICE_COMMUNICATION (Internal Vault)",
        audioPayloadBytes: ByteArray = ByteArray(4096) { (it % 127).toByte() },
        timestampMillis: Long = System.currentTimeMillis(),
        audioFormat: CallRecordingAudioFormat = _sessionState.value.selectedAudioFormat
    ): SavedCallRecording? {
        initialize(context)
        if (audioPayloadBytes.size < MIN_VALID_AUDIO_FILE_BYTES) {
            return null
        }
        val ctx = context.applicationContext
        val internalDir = resolveRecordingDirectory(ctx, CallRecordingStorageLocation.APP_INTERNAL_PRIVATE)
        val sanitizedNumber = phoneNumber.replace(Regex("[^0-9+]"), "").ifBlank { "call" }
        val uniqueSuffix = UUID.randomUUID().toString().take(6)
        val file = File(internalDir, "Call_${sanitizedNumber}_${timestampMillis}_${uniqueSuffix}.${audioFormat.fileExtension}")
        return try {
            file.writeBytes(audioPayloadBytes)
            enforceOwnerOnlyFilePermissions(file)
            val entry = SavedCallRecording(
                id = UUID.randomUUID().toString(),
                title = displayName?.takeIf { it.isNotBlank() } ?: phoneNumber.ifBlank { "Recorded Call" },
                phoneNumber = phoneNumber,
                contactName = displayName,
                callDirection = if (isIncoming) "Incoming" else "Outgoing",
                simLabel = simLabel,
                timestampMillis = timestampMillis,
                durationSeconds = durationSeconds.coerceAtLeast(1L),
                fileSizeBytes = file.length(),
                filePath = file.absolutePath,
                audioSourceUsed = audioSourceLabel,
                qualityLabel = _sessionState.value.selectedQuality.label,
                isStoredInSecureInternalDir = file.absolutePath.startsWith(ctx.filesDir.absolutePath),
                formatId = audioFormat.id,
                mimeType = audioFormat.mimeType
            )
            val existing = loadVerifiedSavedRecordings(ctx)
            val updated = (listOf(entry) + existing).sortedByDescending { it.timestampMillis }
            saveRecordingsMetadata(ctx, updated)
            _sessionState.update {
                it.copy(
                    lastSavedRecording = entry,
                    savedRecordings = updated,
                    totalStorageUsedBytes = updated.sumOf { rec -> rec.fileSizeBytes },
                    activeStorageDirectoryPath = internalDir.absolutePath
                )
            }
            entry
        } catch (_: Exception) {
            null
        }
    }

    fun renameRecording(context: Context, recordingId: String, newTitle: String) = synchronized(storageLock) {
        ensureInitialized(context)
        val clean = newTitle.trim()
        if (clean.isEmpty()) return@synchronized
        val ctx = context.applicationContext
        val updated = _sessionState.value.savedRecordings.map { item ->
            if (item.id == recordingId) item.copy(title = clean) else item
        }
        saveRecordingsMetadata(ctx, updated)
        _sessionState.update { it.copy(savedRecordings = updated) }
    }

    suspend fun renameRecordingAsync(context: Context, recordingId: String, newTitle: String) =
        withContext(Dispatchers.IO) {
            renameRecording(context, recordingId, newTitle)
        }

    fun deleteRecording(context: Context, recordingId: String) = synchronized(storageLock) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        if (_sessionState.value.playingRecordingId == recordingId) {
            stopPlayback()
        }
        val target = _sessionState.value.savedRecordings.firstOrNull { it.id == recordingId }
        if (target != null) {
            try {
                val file = File(target.filePath)
                if (file.exists()) {
                    file.delete()
                }
            } catch (_: Exception) {
            }
        }
        val remaining = _sessionState.value.savedRecordings.filterNot { it.id == recordingId }
        saveRecordingsMetadata(ctx, remaining)
        _sessionState.update {
            it.copy(
                savedRecordings = remaining,
                totalStorageUsedBytes = remaining.sumOf { rec -> rec.fileSizeBytes }
            )
        }
    }

    suspend fun deleteRecordingAsync(context: Context, recordingId: String) =
        withContext(Dispatchers.IO) {
            deleteRecording(context, recordingId)
        }

    fun shareRecording(context: Context, recording: SavedCallRecording) {
        val file = File(recording.filePath)
        if (!file.exists()) {
            CallStateManager.showStatusMessage("Recording file not found on disk.")
            return
        }
        try {
            val authority = "${context.packageName}.fileprovider"
            val uri: Uri = FileProvider.getUriForFile(context, authority, file)
            val mimeType = recording.mimeType.ifBlank {
                CallRecordingAudioFormat.inferMimeTypeFromPath(recording.filePath)
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Call Recording - ${recording.title}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(shareIntent, "Share call recording").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            CallStateManager.showStatusMessage("Unable to share recording: ${e.localizedMessage ?: "error"}")
        }
    }

    fun pausePlayback() {
        val player = activePlaybackHandle ?: return
        try {
            if (player.isPlaying) {
                player.pause()
            }
            mainHandler.removeCallbacks(playbackProgressRunnable)
            playbackFocusHelper?.abandonPlaybackFocus()
            _sessionState.update {
                it.copy(
                    isPlaybackPlaying = false,
                    isPlaybackPaused = it.playingRecordingId != null
                )
            }
        } catch (_: Exception) {
        }
    }

    fun resumePlayback() {
        val player = activePlaybackHandle ?: return
        val current = _sessionState.value
        if (current.playingRecordingId == null) return
        try {
            if (current.playbackDurationMs > 0 && current.playbackPositionMs >= current.playbackDurationMs) {
                player.seekTo(0)
            }
            appContext?.let { ctx ->
                val helper = playbackFocusHelper ?: PlaybackAudioFocusHelper(ctx).also {
                    playbackFocusHelper = it
                }
                helper.requestPlaybackFocus {
                    mainHandler.post { pausePlayback() }
                }
            }
            player.start()
            _sessionState.update {
                it.copy(
                    isPlaybackPlaying = true,
                    isPlaybackPaused = false
                )
            }
            mainHandler.post(playbackProgressRunnable)
        } catch (e: Exception) {
            stopPlayback()
            _sessionState.update {
                it.copy(
                    lastDiagnosticCode = RecordingDiagnosticCode.PLAYBACK_FAILED,
                    lastErrorOrRestrictionMessage = "Unable to resume playback: ${e.localizedMessage ?: "MediaPlayer error"}."
                )
            }
        }
    }

    fun togglePlayback(recording: SavedCallRecording) {
        val current = _sessionState.value
        if (current.playingRecordingId == recording.id) {
            val player = activePlaybackHandle
            if (player != null) {
                try {
                    if (player.isPlaying) {
                        pausePlayback()
                    } else {
                        resumePlayback()
                    }
                    return
                } catch (_: Exception) {
                }
            }
        }

        stopPlayback()
        val file = File(recording.filePath)
        val fileCheck = CallRecordingAudioValidator.validateFileForPlayback(file)
        if (!fileCheck.isValid) {
            _sessionState.update {
                it.copy(
                    lastDiagnosticCode = fileCheck.diagnosticCode,
                    lastErrorOrRestrictionMessage = fileCheck.failureReason
                        ?: "Recording file cannot be played on this device.",
                    playbackWarningMessage = null
                )
            }
            return
        }

        val volumeWarning = appContext?.let { ctx ->
            val policy = AppOpsAndAudioPolicyInspector.inspect(ctx)
            if (policy.mediaStreamVolume <= 0) {
                "Media volume is muted (0%). Increase media volume to hear this recording."
            } else {
                null
            }
        }
        val combinedWarning = listOfNotNull(fileCheck.warningMessage, volumeWarning)
            .joinToString(" ")
            .takeIf { it.isNotBlank() }

        var createdPlayer: CallPlaybackHandle? = null
        try {
            val player = playbackFactoryForTesting?.invoke() ?: AndroidMediaPlayerHandle()
            createdPlayer = player
            player.setOnErrorListener { what, extra ->
                stopPlayback()
                _sessionState.update {
                    it.copy(
                        lastDiagnosticCode = RecordingDiagnosticCode.PLAYBACK_FAILED,
                        lastErrorOrRestrictionMessage = "Unable to play this recording file (MediaPlayer error $what/$extra). The file may use an unsupported codec or be corrupted."
                    )
                }
                true
            }
            player.setOnCompletionListener {
                mainHandler.removeCallbacks(playbackProgressRunnable)
                playbackFocusHelper?.abandonPlaybackFocus()
                _sessionState.update {
                    it.copy(
                        isPlaybackPlaying = false,
                        isPlaybackPaused = true,
                        playbackPositionMs = it.playbackDurationMs
                    )
                }
            }
            player.setDataSource(file.absolutePath)
            player.prepare()

            appContext?.let { ctx ->
                val helper = playbackFocusHelper ?: PlaybackAudioFocusHelper(ctx).also {
                    playbackFocusHelper = it
                }
                helper.requestPlaybackFocus {
                    mainHandler.post { pausePlayback() }
                }
            }

            player.start()
            activePlaybackHandle = player
            _sessionState.update {
                it.copy(
                    playingRecordingId = recording.id,
                    isPlaybackPlaying = true,
                    isPlaybackPaused = false,
                    playbackPositionMs = 0,
                    playbackDurationMs = player.duration.coerceAtLeast(1),
                    playbackWarningMessage = combinedWarning,
                    lastErrorOrRestrictionMessage = null
                )
            }
            mainHandler.post(playbackProgressRunnable)
        } catch (e: Exception) {
            if (createdPlayer != null && createdPlayer !== activePlaybackHandle) {
                try {
                    createdPlayer.release()
                } catch (_: Throwable) {
                }
            }
            stopPlayback()
            val reason = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            _sessionState.update {
                it.copy(
                    lastDiagnosticCode = RecordingDiagnosticCode.PLAYBACK_FAILED,
                    lastErrorOrRestrictionMessage = "Unable to play this recording file ($reason)."
                )
            }
        }
    }

    fun releaseConsentToneGenerator() {
        mainHandler.removeCallbacks(releaseConsentToneRunnable)
        val gen = consentToneGenerator
        consentToneGenerator = null
        if (gen != null) {
            try {
                gen.release()
            } catch (_: Throwable) {
            }
        }
    }

    @VisibleForTesting
    internal fun extractDurationSecondsSafe(filePath: String, fallbackSeconds: Long): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: (fallbackSeconds * 1000L)
            (durMs / 1000L).coerceAtLeast(1L)
        } catch (_: Exception) {
            fallbackSeconds
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    fun stopPlayback() {
        mainHandler.removeCallbacks(playbackProgressRunnable)
        playbackFocusHelper?.abandonPlaybackFocus()
        val player = activePlaybackHandle
        activePlaybackHandle = null
        if (player != null) {
            try {
                player.stop()
            } catch (_: Exception) {
            }
            try {
                player.release()
            } catch (_: Exception) {
            }
        }
        _sessionState.update {
            it.copy(
                playingRecordingId = null,
                isPlaybackPlaying = false,
                isPlaybackPaused = false,
                playbackPositionMs = 0,
                playbackDurationMs = 0,
                playbackWarningMessage = null
            )
        }
    }

    private fun pruneRecordingsForPolicy(
        context: Context,
        recordings: List<SavedCallRecording>,
        policy: AutoCleanupPolicy,
        nowMillis: Long
    ): Pair<List<SavedCallRecording>, Int> {
        if (policy == AutoCleanupPolicy.NEVER || recordings.isEmpty()) {
            return recordings to 0
        }
        val sorted = recordings.sortedByDescending { it.timestampMillis }
        val toKeep = mutableListOf<SavedCallRecording>()
        val toRemove = mutableListOf<SavedCallRecording>()

        val maxAgeDays = policy.maxAgeDays
        val maxCount = policy.maxRecordingsCount

        sorted.forEachIndexed { index, rec ->
            val expiredByAge = maxAgeDays != null &&
                (nowMillis - rec.timestampMillis) > (maxAgeDays.toLong() * MILLIS_PER_DAY)
            val exceededByCount = maxCount != null && index >= maxCount
            if (expiredByAge || exceededByCount) {
                toRemove.add(rec)
            } else {
                toKeep.add(rec)
            }
        }

        if (toRemove.isEmpty()) return sorted to 0

        toRemove.forEach { rec ->
            if (_sessionState.value.playingRecordingId == rec.id) {
                stopPlayback()
            }
            try {
                val file = File(rec.filePath)
                if (file.exists()) {
                    file.delete()
                }
            } catch (_: Exception) {
            }
        }
        saveRecordingsMetadata(context, toKeep)
        return toKeep to toRemove.size
    }

    private fun loadAutoRecordContacts(context: Context): List<AutoRecordContactRule> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_AUTO_RECORD_CONTACTS_JSON, null) ?: return emptyList()
        val list = mutableListOf<AutoRecordContactRule>()
        try {
            val array = JSONArray(rawJson)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val number = obj.optString("phoneNumber", "").trim()
                val digits = obj.optString("normalizedDigits", "").ifBlank { normalizePhoneDigits(number) }
                if (number.isBlank() || digits.isBlank()) continue
                list.add(
                    AutoRecordContactRule(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        displayName = obj.optString("displayName", number).ifBlank { number },
                        phoneNumber = number,
                        normalizedDigits = digits
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun saveAutoRecordContacts(context: Context, contacts: List<AutoRecordContactRule>) {
        val array = JSONArray()
        contacts.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("displayName", item.displayName)
                put("phoneNumber", item.phoneNumber)
                put("normalizedDigits", item.normalizedDigits)
            }
            array.put(obj)
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUTO_RECORD_CONTACTS_JSON, array.toString())
            .apply()
    }

    private fun loadVerifiedSavedRecordings(context: Context): List<SavedCallRecording> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_SAVED_RECORDINGS_JSON, null) ?: return emptyList()
        val verified = mutableListOf<SavedCallRecording>()
        try {
            val array = JSONArray(rawJson)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val path = obj.optString("filePath")
                if (path.isBlank()) continue
                val file = File(path)
                // Only include recordings whose physical non-empty audio file genuinely exists
                if (!file.exists() || file.length() < MIN_VALID_AUDIO_FILE_BYTES) continue
                val formatId = obj.optString("formatId", CallRecordingAudioFormat.M4A_AAC.id)
                val mimeType = obj.optString("mimeType", "").ifBlank {
                    CallRecordingAudioFormat.inferMimeTypeFromPath(path)
                }
                verified.add(
                    SavedCallRecording(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", "Recorded Call"),
                        phoneNumber = obj.optString("phoneNumber", ""),
                        contactName = obj.optString("contactName", "").takeIf { it.isNotBlank() },
                        callDirection = obj.optString("callDirection", "Outgoing"),
                        simLabel = obj.optString("simLabel", "SIM 1"),
                        timestampMillis = obj.optLong("timestampMillis", file.lastModified()),
                        durationSeconds = obj.optLong("durationSeconds", 1L),
                        fileSizeBytes = file.length(),
                        filePath = path,
                        audioSourceUsed = obj.optString("audioSourceUsed", "VOICE_COMMUNICATION"),
                        qualityLabel = obj.optString("qualityLabel", CallRecordingQuality.HIGH.label),
                        isStoredInSecureInternalDir = path.startsWith(context.applicationContext.filesDir.absolutePath),
                        formatId = formatId,
                        mimeType = mimeType,
                        audioValidationSummary = obj.optString("audioValidationSummary", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return verified.sortedByDescending { it.timestampMillis }
    }

    private fun saveRecordingsMetadata(context: Context, list: List<SavedCallRecording>) {
        val array = JSONArray()
        list.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("phoneNumber", item.phoneNumber)
                put("contactName", item.contactName.orEmpty())
                put("callDirection", item.callDirection)
                put("simLabel", item.simLabel)
                put("timestampMillis", item.timestampMillis)
                put("durationSeconds", item.durationSeconds)
                put("fileSizeBytes", item.fileSizeBytes)
                put("filePath", item.filePath)
                put("audioSourceUsed", item.audioSourceUsed)
                put("qualityLabel", item.qualityLabel)
                put("formatId", item.formatId)
                put("mimeType", item.mimeType)
                put("audioValidationSummary", item.audioValidationSummary)
            }
            array.put(obj)
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_RECORDINGS_JSON, array.toString())
            .apply()
    }

    fun formatDurationShort(seconds: Long): String {
        val mins = seconds / 60L
        val secs = seconds % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun formatFileSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
            bytes >= 1024L -> String.format(Locale.US, "%d KB", bytes / 1024L)
            else -> "$bytes B"
        }
    }

    fun formatTimestamp(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return fmt.format(Date(timestampMillis))
    }
}
