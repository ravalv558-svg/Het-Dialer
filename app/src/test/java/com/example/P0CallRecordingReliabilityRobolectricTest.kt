package com.example

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.telecom.Call
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.telecom.AppOpsAndAudioPolicyInspector
import com.example.telecom.AudioCaptureTelemetry
import com.example.telecom.AutoCleanupPolicy
import com.example.telecom.AutoRecordingRule
import com.example.telecom.CallPlaybackHandle
import com.example.telecom.CallRecorderHandle
import com.example.telecom.CallRecordingAudioFormat
import com.example.telecom.CallRecordingAudioValidator
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallRecordingQuality
import com.example.telecom.CallRecordingSessionState
import com.example.telecom.CallStateManager
import com.example.telecom.ColorInCallService
import com.example.telecom.RecordingAvailabilityLevel
import com.example.telecom.RecordingDiagnosticCode
import com.example.telecom.SavedCallRecording
import com.example.ui.screens.CallRecordingSettingsScreen
import com.example.ui.screens.LiveCallRecordingBanner
import com.example.ui.theme.MyApplicationTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executor
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class P0CallRecordingReliabilityRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        context = application
        CallRecordingManager.stopRecording()
        CallRecordingManager.stopPlayback()
        CallRecordingManager.resetTestingHooks()
        CallRecordingManager.clearAutoRecordTrackingForCall()
        CallStateManager.setActiveCallUiStateForTesting(null)
        CallStateManager.setRecordingActiveState(false)

        context.getSharedPreferences("color_dialer_call_recording_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        val internalDir = File(context.filesDir, "CallRecordings")
        if (internalDir.exists()) {
            internalDir.deleteRecursively()
        }
        CallRecordingManager.initialize(context)
        // Production defaults announceConsentEnabled = true (verified in Task 7 & settings tests).
        // Disable TTS pre-announcement delay here so these low-level capture pipeline scenarios
        // exercise MediaRecorder / FGS / WAV validation synchronously.
        CallRecordingManager.setAnnounceConsentEnabled(context, false)
    }

    @After
    fun tearDown() {
        CallRecordingManager.stopRecording()
        CallRecordingManager.stopPlayback()
        CallRecordingManager.resetTestingHooks()
        CallStateManager.setActiveCallUiStateForTesting(null)
        CallStateManager.setRecordingActiveState(false)
    }

    private fun grantRecordAudioPermission() {
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.RECORD_AUDIO)
    }

    private fun setActiveConnectedCall(callId: String = "call_active_1") {
        CallStateManager.setActiveCallUiStateForTesting(
            ActiveCallUiState(
                callId = callId,
                number = "+1 555-0199",
                displayName = "Alex Rivera",
                state = Call.STATE_ACTIVE,
                canHold = true,
                connectTimeMillis = System.currentTimeMillis() - 5_000L
            )
        )
    }

    /**
     * Generates a genuine PCM-16 WAV file on disk for deterministic audio-validation testing.
     */
    private fun writePcm16WavFile(
        target: File,
        sampleRateHz: Int = 16000,
        channels: Int = 1,
        durationMillis: Int = 600,
        channelFrequenciesHz: List<Double> = listOf(440.0),
        channelAmplitudes: List<Int> = listOf(12000)
    ): File {
        val totalFrames = (sampleRateHz * durationMillis) / 1000
        val dataBytes = totalFrames * channels * 2
        val byteOut = ByteArrayOutputStream(44 + dataBytes)

        fun writeAscii(text: String) = byteOut.write(text.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) = byteOut.write(
            ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
        )
        fun writeShortLE(v: Int) = byteOut.write(
            ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array()
        )

        writeAscii("RIFF")
        writeIntLE(36 + dataBytes)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16)
        writeShortLE(1) // PCM
        writeShortLE(channels)
        writeIntLE(sampleRateHz)
        writeIntLE(sampleRateHz * channels * 2)
        writeShortLE(channels * 2)
        writeShortLE(16)
        writeAscii("data")
        writeIntLE(dataBytes)

        val pcmBuffer = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in 0 until totalFrames) {
            val t = frame.toDouble() / sampleRateHz.toDouble()
            for (ch in 0 until channels) {
                val amp = channelAmplitudes.getOrElse(ch) { 0 }
                val freq = channelFrequenciesHz.getOrElse(ch) { 440.0 }
                val sample = if (amp > 0) {
                    (sin(2.0 * PI * freq * t) * amp).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                } else {
                    0
                }
                pcmBuffer.putShort(sample.toShort())
            }
        }
        byteOut.write(pcmBuffer.array())
        target.parentFile?.mkdirs()
        target.writeBytes(byteOut.toByteArray())
        return target
    }

    private fun writeM4aHeaderBytes(target: File, payloadSizeBytes: Int = 4096): File {
        target.parentFile?.mkdirs()
        val bytes = ByteArray(payloadSizeBytes)
        // Standard ISO BMFF ftyp header at bytes 4..7
        bytes[3] = 0x18
        "ftypM4A ".toByteArray(Charsets.US_ASCII).copyInto(bytes, destinationOffset = 4)
        target.writeBytes(bytes)
        return target
    }

    private class FakeCallRecorderHandle(
        private val onStartCallback: ((Int, File?) -> Unit)? = null,
        private val onStopCallback: ((File?) -> Unit)? = null,
        private val prepareExceptionForSource: ((Int) -> Exception?)? = null,
        private val startExceptionForSource: ((Int) -> Exception?)? = null,
        private val stopException: Exception? = null,
        private val silencedForSource: ((Int) -> Boolean)? = null,
        private val amplitudeProvider: () -> Int = { 8500 }
    ) : CallRecorderHandle {
        var selectedAudioSource: Int = -1
        var outputPath: String? = null
        var started: Boolean = false
        var stopped: Boolean = false
        var released: Boolean = false
        var privacySensitiveArg: Boolean? = null
        var audioSourceSet: Boolean = false
        var outputFormatSet: Boolean = false
        var privacySensitiveCalledInValidState: Boolean = false
        var stopCallCount: Int = 0
        var resetCallCount: Int = 0
        private var silencedListener: ((Boolean, String?) -> Unit)? = null
        private var errorListener: ((Int, Int) -> Unit)? = null
        var dynamicSilencedState: Boolean = false

        fun triggerSilencedFromOs(silenced: Boolean, device: String? = "Built-in Mic") {
            dynamicSilencedState = silenced
            silencedListener?.invoke(silenced, device)
        }

        fun triggerHalError(what: Int, extra: Int) {
            errorListener?.invoke(what, extra)
        }

        override fun setAudioSource(audioSource: Int) {
            selectedAudioSource = audioSource
            audioSourceSet = true
        }

        override fun setOutputFormat(outputFormat: Int) {
            outputFormatSet = true
        }

        override fun setAudioEncoder(audioEncoder: Int) {}
        override fun setAudioChannels(numChannels: Int) {}
        override fun setAudioSamplingRate(samplingRate: Int) {}
        override fun setAudioEncodingBitRate(bitRate: Int) {}
        override fun setPrivacySensitive(privacySensitive: Boolean) {
            privacySensitiveArg = privacySensitive
            privacySensitiveCalledInValidState = audioSourceSet && !outputFormatSet
        }

        override fun setOutputFile(path: String) {
            outputPath = path
        }

        override fun setOnErrorListener(listener: (what: Int, extra: Int) -> Unit) {
            errorListener = listener
        }

        override fun setOnInfoListener(listener: (what: Int, extra: Int) -> Unit) {}

        override fun registerSilencedCallback(
            executor: Executor,
            onSilencedChanged: (isSilenced: Boolean, audioDeviceType: String?) -> Unit
        ) {
            silencedListener = onSilencedChanged
        }

        override fun unregisterSilencedCallback() {
            silencedListener = null
        }

        override fun isCurrentlyClientSilenced(): Boolean {
            return dynamicSilencedState || (silencedForSource?.invoke(selectedAudioSource) == true)
        }

        override fun getActiveAudioDeviceLabel(): String = "Built-in Mic"

        override fun prepare() {
            prepareExceptionForSource?.invoke(selectedAudioSource)?.let { throw it }
        }

        override fun start() {
            startExceptionForSource?.invoke(selectedAudioSource)?.let { throw it }
            started = true
            onStartCallback?.invoke(selectedAudioSource, outputPath?.let(::File))
        }

        override fun stop() {
            stopCallCount += 1
            stopException?.let { throw it }
            stopped = true
            onStopCallback?.invoke(outputPath?.let(::File))
        }

        override fun reset() {
            resetCallCount += 1
        }

        override fun release() {
            released = true
        }

        override fun getMaxAmplitude(): Int = amplitudeProvider()
    }

    private class FakeCallPlaybackHandle(
        private val prepareException: Exception? = null,
        private val durationMs: Int = 12_000
    ) : CallPlaybackHandle {
        var prepared = false
        var started = false
        var released = false
        var paused = false
        private var playing = false
        private var errorListener: ((Int, Int) -> Boolean)? = null
        private var completionListener: (() -> Unit)? = null

        fun triggerError(what: Int, extra: Int) {
            errorListener?.invoke(what, extra)
        }

        override fun setDataSource(path: String) {}
        override fun setOnErrorListener(listener: (what: Int, extra: Int) -> Boolean) {
            errorListener = listener
        }

        override fun setOnCompletionListener(listener: () -> Unit) {
            completionListener = listener
        }

        override fun prepare() {
            prepareException?.let { throw it }
            prepared = true
        }

        override fun start() {
            started = true
            playing = true
            paused = false
        }

        override fun pause() {
            playing = false
            paused = true
        }

        override fun seekTo(msec: Int) {}

        override fun stop() {
            playing = false
        }

        override fun release() {
            released = true
            playing = false
        }

        override val isPlaying: Boolean get() = playing
        override val currentPosition: Int get() = 1_500
        override val duration: Int get() = durationMs
    }

    // -------------------------------------------------------------------------
    // 1. Recorder Initialization Failure
    // -------------------------------------------------------------------------

    @Test
    fun scenario1_recorderInitializationFailureReportsDiagnosticAndDowngradesFgs() {
        grantRecordAudioPermission()
        setActiveConnectedCall("call_init_fail")
        val fgsEvents = mutableListOf<Boolean>()
        CallStateManager.foregroundRecordingPromoterOverrideForTesting = { enable ->
            fgsEvents.add(enable)
            true
        }
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                prepareExceptionForSource = { IOException("Audio HAL busy") }
            )
        }

        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_init_fail",
            phoneNumber = "+1 555-0100",
            displayName = "Init Fail",
            isIncoming = false,
            isCallActiveOverride = true
        )

        val state = CallRecordingManager.sessionState.value
        assertFalse(state.isRecordingActive)
        assertEquals(RecordingDiagnosticCode.AUDIO_SOURCE_INIT_FAILED, state.lastDiagnosticCode)
        assertTrue(state.lastErrorOrRestrictionMessage.orEmpty().contains("Audio HAL busy"))
        assertEquals(listOf(true, false), fgsEvents)
        assertTrue(state.savedRecordings.isEmpty())
    }

    // -------------------------------------------------------------------------
    // 2. Permission and AppOps Denial
    // -------------------------------------------------------------------------

    @Test
    fun scenario2_permissionAndAppOpsDenialFailCleanlyWithExactDiagnostics() {
        // A. Runtime RECORD_AUDIO denied
        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_perm_denied",
            phoneNumber = "+1 555-0101",
            displayName = "No Perm",
            isIncoming = true,
            isCallActiveOverride = true
        )
        assertFalse(CallRecordingManager.sessionState.value.isRecordingActive)
        assertEquals(
            RecordingDiagnosticCode.PERMISSION_DENIED,
            CallRecordingManager.sessionState.value.lastDiagnosticCode
        )

        // B. Runtime RECORD_AUDIO granted, but Android AppOps blocks OPSTR_RECORD_AUDIO
        grantRecordAudioPermission()
        AppOpsAndAudioPolicyInspector.appOpsModeOverrideForTesting = AppOpsManager.MODE_IGNORED

        val report = CallRecordingManager.inspectDeviceCapabilities(context)
        assertTrue(report.hasRecordAudioPermission)
        assertFalse(report.appOpsRecordAudioAllowed)
        assertEquals(RecordingAvailabilityLevel.PERMISSION_REQUIRED, report.availabilityLevel)
        assertTrue(report.statusBadgeText.contains("AppOps"))

        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_appops_denied",
            phoneNumber = "+1 555-0102",
            displayName = "AppOps Blocked",
            isIncoming = true,
            isCallActiveOverride = true
        )
        val afterAppOps = CallRecordingManager.sessionState.value
        assertFalse(afterAppOps.isRecordingActive)
        assertEquals(RecordingDiagnosticCode.APP_OPS_DENIED, afterAppOps.lastDiagnosticCode)
        assertTrue(afterAppOps.lastErrorOrRestrictionMessage.orEmpty().contains("AppOps"))
    }

    // -------------------------------------------------------------------------
    // 3. Unsupported Audio Source & Fallback
    // -------------------------------------------------------------------------

    @Test
    fun scenario3_unsupportedAudioSourceDetectedAndFallbackWorks() {
        grantRecordAudioPermission()
        setActiveConnectedCall("call_unsupported_src")

        // All audio sources unsupported -> AUDIO_SOURCE_UNSUPPORTED
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                prepareExceptionForSource = { IllegalArgumentException("Source $it unsupported") }
            )
        }
        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_unsupported_src",
            phoneNumber = "+1 555-0103",
            displayName = "Unsupported Src",
            isIncoming = false,
            isCallActiveOverride = true
        )
        assertFalse(CallRecordingManager.sessionState.value.isRecordingActive)
        assertEquals(
            RecordingDiagnosticCode.AUDIO_SOURCE_UNSUPPORTED,
            CallRecordingManager.sessionState.value.lastDiagnosticCode
        )

        // VOICE_COMMUNICATION unsupported, VOICE_RECOGNITION supported -> falls back cleanly
        val attemptedSources = mutableListOf<Int>()
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                prepareExceptionForSource = { src ->
                    attemptedSources.add(src)
                    if (src == MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
                        IllegalArgumentException("VOICE_COMMUNICATION unsupported")
                    } else {
                        null
                    }
                },
                onStopCallback = { file -> file?.let { writePcm16WavFile(it) } }
            )
        }
        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_fallback_src",
            phoneNumber = "+1 555-0104",
            displayName = "Fallback Src",
            isIncoming = false,
            isCallActiveOverride = true
        )
        assertTrue(CallRecordingManager.sessionState.value.isRecordingActive)
        assertEquals("VOICE_RECOGNITION (Mic)", CallRecordingManager.sessionState.value.audioSourceLabel)
        assertEquals(
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.VOICE_RECOGNITION
            ),
            attemptedSources
        )
        CallRecordingManager.stopRecording()
    }

    // -------------------------------------------------------------------------
    // 4 & 12. Empty / Silent Recording Detection & No False Success Notification
    // -------------------------------------------------------------------------

    @Test
    fun scenario4and12_silentWavAndOsSilencedCaptureAreDetectedDiscardedAndNeverReportSuccess() {
        grantRecordAudioPermission()
        setActiveConnectedCall("call_silent_moto")
        AppOpsAndAudioPolicyInspector.audioModeOverrideForTesting = AudioManager.MODE_IN_CALL

        // Direct PCM-16 silent WAV validation check
        val silentWav = writePcm16WavFile(
            target = File(context.cacheDir, "silent_test.wav"),
            channels = 1,
            channelAmplitudes = listOf(0)
        )
        val silentResult = CallRecordingAudioValidator.validateRecordedFile(
            file = silentWav,
            expectedMimeType = "audio/wav",
            telemetry = AudioCaptureTelemetry(
                audioSourceInt = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                audioSourceLabel = "VOICE_COMMUNICATION (Mic)",
                isTwoWayPrivileged = false,
                activeAudioModeAtStart = AudioManager.MODE_IN_CALL,
                wasClientSilencedByOs = true
            )
        )
        assertFalse(silentResult.isValid)
        assertEquals(RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS, silentResult.diagnosticCode)
        assertTrue(silentResult.inspectedDecodedPcm)
        assertEquals(0, silentResult.peakAmplitude)
        silentWav.delete()

        // End-to-end silent recording during MODE_IN_CALL (all sources silenced by OS, 0 amplitude)
        var createdFile: File? = null
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                silencedForSource = { true },
                amplitudeProvider = { 0 },
                onStartCallback = { _, f -> createdFile = f },
                onStopCallback = { f ->
                    // Simulates Android MediaRecorder writing a normal-size file containing all-zero PCM silence
                    f?.let { writeM4aHeaderBytes(it, payloadSizeBytes = 24_576) }
                }
            )
        }

        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_silent_moto",
            phoneNumber = "+1 555-0105",
            displayName = "Silent Cellular Call",
            isIncoming = true,
            isCallActiveOverride = true
        )

        assertTrue(CallRecordingManager.sessionState.value.isRecordingActive)
        assertTrue(CallRecordingManager.sessionState.value.isCaptureSilencedByOs)

        // Simulate 2 amplitude polling ticks returning 0 amplitude
        CallRecordingManager.pollRecordingAmplitudeForTesting()
        CallRecordingManager.pollRecordingAmplitudeForTesting()

        CallRecordingManager.stopRecording()

        val afterStop = CallRecordingManager.sessionState.value
        assertFalse(afterStop.isRecordingActive)
        assertFalse(afterStop.isCaptureSilencedByOs)
        assertEquals(RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS, afterStop.lastDiagnosticCode)
        assertTrue(afterStop.savedRecordings.isEmpty())
        assertFalse(
            "Silent recording file must be deleted instead of polluting vault",
            createdFile?.exists() == true
        )

        // Scenario 12: NEVER show a false success message for silent/invalid recordings
        val statusMsg = CallStateManager.activeCallUiState.value?.statusMessage.orEmpty()
        assertFalse(
            "Must never claim recording was saved when audio is silent: $statusMsg",
            statusMsg.contains("Call recording saved", ignoreCase = true)
        )
        assertTrue(
            "Status message must clearly explain OS silencing: $statusMsg",
            statusMsg.contains("silenced", ignoreCase = true)
        )
    }

    // -------------------------------------------------------------------------
    // 5. Valid Audio File Detection (Mono Audible + Stereo Single-Channel Silent)
    // -------------------------------------------------------------------------

    @Test
    fun scenario5_validAudibleAudioAndSingleChannelSilentAreDetectedAccurately() {
        // A. Valid mono audible WAV
        val audibleMono = writePcm16WavFile(
            target = File(context.cacheDir, "audible_mono.wav"),
            channels = 1,
            durationMillis = 1200,
            channelFrequenciesHz = listOf(440.0),
            channelAmplitudes = listOf(14000)
        )
        val monoValidation = CallRecordingAudioValidator.validateRecordedFile(
            file = audibleMono,
            expectedMimeType = "audio/wav"
        )
        assertTrue(monoValidation.isValid)
        assertEquals(RecordingDiagnosticCode.SUCCESS_VERIFIED_AUDIO, monoValidation.diagnosticCode)
        assertTrue(monoValidation.peakAmplitude >= 10_000)
        assertTrue(monoValidation.rmsLevel > 1000.0)
        assertEquals(listOf(true), monoValidation.channelHasSignal)
        audibleMono.delete()

        // B. Stereo WAV where channel 0 (local mic) has audio and channel 1 (remote downlink) is silent
        val stereoOneChannelSilent = writePcm16WavFile(
            target = File(context.cacheDir, "stereo_one_silent.wav"),
            channels = 2,
            durationMillis = 1000,
            channelFrequenciesHz = listOf(440.0, 0.0),
            channelAmplitudes = listOf(12000, 0)
        )
        val stereoValidation = CallRecordingAudioValidator.validateRecordedFile(
            file = stereoOneChannelSilent,
            expectedMimeType = "audio/wav"
        )
        assertTrue(stereoValidation.isValid)
        assertEquals(RecordingDiagnosticCode.SINGLE_CHANNEL_SILENT, stereoValidation.diagnosticCode)
        assertEquals(listOf(true, false), stereoValidation.channelHasSignal)
        assertNotNull(stereoValidation.warningMessage)
        stereoOneChannelSilent.delete()

        // C. End-to-end valid capture saves to Recording Vault
        grantRecordAudioPermission()
        setActiveConnectedCall("call_valid_save")
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                amplitudeProvider = { 12_500 },
                onStopCallback = { f ->
                    f?.let { writePcm16WavFile(it, durationMillis = 1500, channelAmplitudes = listOf(12000)) }
                }
            )
        }
        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_valid_save",
            phoneNumber = "+1 555-0106",
            displayName = "Verified Caller",
            isIncoming = false,
            isCallActiveOverride = true
        )
        CallRecordingManager.pollRecordingAmplitudeForTesting()
        CallRecordingManager.stopRecording()

        val savedState = CallRecordingManager.sessionState.value
        assertEquals(RecordingDiagnosticCode.SUCCESS_VERIFIED_AUDIO, savedState.lastDiagnosticCode)
        assertEquals(1, savedState.savedRecordings.size)
        assertTrue(File(savedState.savedRecordings.first().filePath).exists())
        assertTrue(
            CallStateManager.activeCallUiState.value?.statusMessage.orEmpty()
                .contains("Call recording saved")
        )
    }

    // -------------------------------------------------------------------------
    // 6. File Finalization Failure
    // -------------------------------------------------------------------------

    @Test
    fun scenario6_fileFinalizationFailureOnRecorderStopDeletesPartialFileAndReportsError() {
        grantRecordAudioPermission()
        setActiveConnectedCall("call_finalize_fail")
        var partialFile: File? = null
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                onStartCallback = { _, f ->
                    partialFile = f
                    f?.writeBytes(ByteArray(2048) { 1 })
                },
                stopException = RuntimeException("stop failed: -1007")
            )
        }

        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_finalize_fail",
            phoneNumber = "+1 555-0107",
            displayName = "Finalize Fail",
            isIncoming = true,
            isCallActiveOverride = true
        )
        assertTrue(CallRecordingManager.sessionState.value.isRecordingActive)

        CallRecordingManager.stopRecording()

        val afterStop = CallRecordingManager.sessionState.value
        assertFalse(afterStop.isRecordingActive)
        assertEquals(RecordingDiagnosticCode.FILE_FINALIZATION_FAILED, afterStop.lastDiagnosticCode)
        assertTrue(afterStop.savedRecordings.isEmpty())
        assertFalse(partialFile?.exists() == true)
        assertTrue(afterStop.lastErrorOrRestrictionMessage.orEmpty().contains("finalize", ignoreCase = true))
        assertFalse(
            CallStateManager.activeCallUiState.value?.statusMessage.orEmpty()
                .contains("Call recording saved", ignoreCase = true)
        )
    }

    // -------------------------------------------------------------------------
    // 7. Playback Preparation & Runtime Error Failure
    // -------------------------------------------------------------------------

    @Test
    fun scenario7_playbackPreparationFailureErrorCallbackAndMutedVolumeWarningHandledCleanly() {
        val audibleFile = writePcm16WavFile(
            target = File(CallRecordingManager.resolveRecordingDirectory(context), "playback_test.wav"),
            durationMillis = 1000
        )
        val entry = SavedCallRecording(
            id = "rec_play_1",
            title = "Playback Test",
            phoneNumber = "+1 555-0108",
            contactName = "Playback Test",
            callDirection = "Incoming",
            simLabel = "SIM 1",
            timestampMillis = System.currentTimeMillis(),
            durationSeconds = 1L,
            fileSizeBytes = audibleFile.length(),
            filePath = audibleFile.absolutePath,
            audioSourceUsed = "VOICE_COMMUNICATION (Mic)",
            qualityLabel = CallRecordingQuality.HIGH.label
        )

        // A. prepare() throws IOException -> player released & PLAYBACK_FAILED reported
        var failingPlayer: FakeCallPlaybackHandle? = null
        CallRecordingManager.playbackFactoryForTesting = {
            FakeCallPlaybackHandle(prepareException = IOException("Unsupported codec"))
                .also { failingPlayer = it }
        }
        CallRecordingManager.togglePlayback(entry)
        assertFalse(CallRecordingManager.sessionState.value.isPlaybackPlaying)
        assertEquals(RecordingDiagnosticCode.PLAYBACK_FAILED, CallRecordingManager.sessionState.value.lastDiagnosticCode)
        assertTrue(CallRecordingManager.sessionState.value.lastErrorOrRestrictionMessage.orEmpty().contains("Unsupported codec"))
        assertTrue(failingPlayer?.released == true)

        // B. MediaPlayer starts with media volume muted (0) -> warning surfaced, then runtime OnError cleans up
        AppOpsAndAudioPolicyInspector.mediaVolumeOverrideForTesting = 0 to 15
        var activePlayer: FakeCallPlaybackHandle? = null
        CallRecordingManager.playbackFactoryForTesting = {
            FakeCallPlaybackHandle().also { activePlayer = it }
        }
        CallRecordingManager.togglePlayback(entry)
        assertTrue(CallRecordingManager.sessionState.value.isPlaybackPlaying)
        assertTrue(
            CallRecordingManager.sessionState.value.playbackWarningMessage.orEmpty()
                .contains("Media volume is muted", ignoreCase = true)
        )

        activePlayer!!.triggerError(what = 1, extra = -1004)
        assertFalse(CallRecordingManager.sessionState.value.isPlaybackPlaying)
        assertEquals(RecordingDiagnosticCode.PLAYBACK_FAILED, CallRecordingManager.sessionState.value.lastDiagnosticCode)
        assertTrue(
            CallRecordingManager.sessionState.value.lastErrorOrRestrictionMessage.orEmpty()
                .contains("1/-1004")
        )
        assertTrue(activePlayer!!.released)

        // C. Empty (<1024 B) file rejected before touching MediaPlayer
        val tinyFile = File(CallRecordingManager.resolveRecordingDirectory(context), "empty.m4a").apply {
            writeBytes(ByteArray(128))
        }
        CallRecordingManager.togglePlayback(entry.copy(id = "rec_tiny", filePath = tinyFile.absolutePath))
        assertEquals(
            RecordingDiagnosticCode.FILE_FINALIZATION_FAILED,
            CallRecordingManager.sessionState.value.lastDiagnosticCode
        )
    }

    // -------------------------------------------------------------------------
    // 8 & 9. Recording State Transitions & Foreground Service Promotion Ordering
    // -------------------------------------------------------------------------

    @Test
    fun scenario8and9_foregroundServicePromotesBeforeRecorderStartAndDowngradesOnStop() {
        grantRecordAudioPermission()
        setActiveConnectedCall("call_fgs_order")

        val timeline = mutableListOf<String>()
        CallStateManager.foregroundRecordingPromoterOverrideForTesting = { enable ->
            timeline.add(if (enable) "FGS_PROMOTE_MIC" else "FGS_DOWNGRADE_PHONE_CALL")
            true
        }
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                onStartCallback = { _, _ -> timeline.add("RECORDER_START") },
                onStopCallback = { f ->
                    timeline.add("RECORDER_STOP")
                    f?.let { writePcm16WavFile(it, durationMillis = 1200) }
                }
            )
        }

        // Idle state
        assertFalse(CallRecordingManager.sessionState.value.isRecordingActive)
        assertFalse(CallStateManager.activeCallUiState.value?.isRecordingActive == true)

        // Start recording
        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_fgs_order",
            phoneNumber = "+1 555-0109",
            displayName = "FGS Order",
            isIncoming = false,
            isCallActiveOverride = true
        )
        assertTrue(CallRecordingManager.sessionState.value.isRecordingActive)
        assertTrue(CallStateManager.activeCallUiState.value?.isRecordingActive == true)

        // Stop recording
        CallRecordingManager.pollRecordingAmplitudeForTesting()
        CallRecordingManager.stopRecording()
        assertFalse(CallRecordingManager.sessionState.value.isRecordingActive)
        assertFalse(CallStateManager.activeCallUiState.value?.isRecordingActive == true)

        assertEquals(
            listOf("FGS_PROMOTE_MIC", "RECORDER_START", "RECORDER_STOP", "FGS_DOWNGRADE_PHONE_CALL"),
            timeline
        )

        // Also verify real ColorInCallService.ensureMicrophoneForegroundForRecording promotes & downgrades types
        val controller = Robolectric.buildService(ColorInCallService::class.java).create()
        val service = controller.get()
        try {
            assertTrue(service.ensureMicrophoneForegroundForRecording(enable = true))
            assertEquals(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                service.lastAppliedForegroundServiceTypes
            )

            assertTrue(service.ensureMicrophoneForegroundForRecording(enable = false))
            assertEquals(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
                service.lastAppliedForegroundServiceTypes
            )
        } finally {
            controller.destroy()
        }
    }

    // -------------------------------------------------------------------------
    // 10. Existing Recording Settings & Metadata Migration Compatibility
    // -------------------------------------------------------------------------

    @Test
    fun scenario10_existingRecordingSettingsAndLegacyVaultJsonMigrateCleanly() {
        val recordingDir = CallRecordingManager.resolveRecordingDirectory(context)
        val legacyFile = writeM4aHeaderBytes(File(recordingDir, "legacy_call.m4a"), payloadSizeBytes = 8192)

        // Seed legacy SharedPreferences JSON (no audioValidationSummary, no formatId/mimeType)
        val legacyJson = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("id", "legacy_rec_1")
                    put("title", "Legacy Call")
                    put("phoneNumber", "+1 555-0110")
                    put("contactName", "Legacy Contact")
                    put("callDirection", "Incoming")
                    put("simLabel", "SIM 1")
                    put("timestampMillis", System.currentTimeMillis() - 60_000L)
                    put("durationSeconds", 42L)
                    put("fileSizeBytes", legacyFile.length())
                    put("filePath", legacyFile.absolutePath)
                    put("audioSourceUsed", "VOICE_COMMUNICATION (Mic)")
                    put("qualityLabel", CallRecordingQuality.STANDARD.label)
                }
            )
        }

        context.getSharedPreferences("color_dialer_call_recording_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("call_recording_enabled", true)
            .putBoolean("call_recording_auto_enabled_v1", true)
            .putString("call_recording_auto_rule_v1", AutoRecordingRule.UNKNOWN_NUMBERS.id)
            .putString("call_recording_quality_id", CallRecordingQuality.STANDARD.id)
            .putString("call_recording_audio_format_id", CallRecordingAudioFormat.THREE_GP_AMR_WB.id)
            .putString("call_recording_auto_cleanup_policy_v1", AutoCleanupPolicy.DAYS_90.id)
            .putString("call_recording_saved_list_json", legacyJson.toString())
            .commit()

        CallRecordingManager.initialize(context)
        val migrated = CallRecordingManager.sessionState.value
        assertTrue(migrated.isFeatureEnabled)
        assertTrue(migrated.autoRecordEnabled)
        assertEquals(AutoRecordingRule.UNKNOWN_NUMBERS, migrated.autoRecordRule)
        assertEquals(CallRecordingQuality.STANDARD, migrated.selectedQuality)
        assertEquals(CallRecordingAudioFormat.THREE_GP_AMR_WB, migrated.selectedAudioFormat)
        assertEquals(AutoCleanupPolicy.DAYS_90, migrated.autoCleanupPolicy)
        assertEquals(1, migrated.savedRecordings.size)
        assertEquals("Legacy Call", migrated.savedRecordings.first().title)
        assertEquals("audio/mp4", migrated.savedRecordings.first().mimeType)
    }

    // -------------------------------------------------------------------------
    // 11. Recording Indicator & Diagnostic Banner UI Behavior
    // -------------------------------------------------------------------------

    @Test
    fun scenario11_liveIndicatorReflectsOsSilencingAndSettingsScreenShowsDiagnosticBanner() {
        grantRecordAudioPermission()
        setActiveConnectedCall("call_ui_silenced")

        // Trigger a silenced failure so sessionState holds a real diagnostic message
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                silencedForSource = { true },
                amplitudeProvider = { 0 },
                onStopCallback = { f -> f?.let { writeM4aHeaderBytes(it, payloadSizeBytes = 8192) } }
            )
        }
        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_ui_silenced",
            phoneNumber = "+1 555-0111",
            displayName = "UI Banner Check",
            isIncoming = true,
            isCallActiveOverride = true
        )
        CallRecordingManager.pollRecordingAmplitudeForTesting()
        CallRecordingManager.pollRecordingAmplitudeForTesting()
        CallRecordingManager.stopRecording()

        composeTestRule.setContent {
            MyApplicationTheme {
                androidx.compose.foundation.layout.Column {
                    LiveCallRecordingBanner(
                        recordingState = CallRecordingSessionState(
                            isRecordingActive = true,
                            elapsedSeconds = 12L,
                            isCaptureSilencedByOs = true,
                            audioSourceLabel = "VOICE_COMMUNICATION (Mic)"
                        ),
                        onStopRecording = {}
                    )
                    CallRecordingSettingsScreen(onBack = {})
                }
            }
        }

        // Live banner honestly flags OS silencing instead of claiming normal vault capture
        composeTestRule.onNodeWithTag("live_call_recording_silenced_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("Silenced by OS").assertIsDisplayed()

        // Settings screen surfaces diagnostic banner in the Recording Vault
        composeTestRule.onNodeWithTag("call_recording_settings_list")
            .performScrollToNode(hasTestTag("call_recording_diagnostic_banner"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_recording_diagnostic_banner").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 13. MediaRecorder State Machine Ordering & Silenced Probe Teardown
    // -------------------------------------------------------------------------

    @Test
    fun scenario13_setPrivacySensitiveRunsInInitializedStateAndSilencedProbesAbortWithoutStop() {
        grantRecordAudioPermission()
        setActiveConnectedCall("call_state_order")

        val createdRecorders = mutableListOf<FakeCallRecorderHandle>()
        CallRecordingManager.recorderFactoryForTesting = {
            FakeCallRecorderHandle(
                silencedForSource = { true },
                amplitudeProvider = { 0 },
                stopException = RuntimeException("stop failed: -1007")
            ).also { createdRecorders.add(it) }
        }

        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_state_order",
            phoneNumber = "+1 555-0113",
            displayName = "State Order Check",
            isIncoming = false,
            isCallActiveOverride = true
        )

        // All 4 public microphone sources probed: VOICE_COMMUNICATION, VOICE_RECOGNITION, MIC, DEFAULT
        assertEquals(4, createdRecorders.size)
        createdRecorders.forEach { recorder ->
            assertEquals(false, recorder.privacySensitiveArg)
            assertTrue(
                "setPrivacySensitive(false) must be called after setAudioSource() and before setOutputFormat()",
                recorder.privacySensitiveCalledInValidState
            )
        }

        // First 3 discarded silenced candidates must NOT call stop() (avoids native stop failed: -1007),
        // and must cleanly reset() and release()
        createdRecorders.dropLast(1).forEach { discarded ->
            assertEquals("Discarded silenced probe must not call MediaRecorder.stop()", 0, discarded.stopCallCount)
            assertEquals(1, discarded.resetCallCount)
            assertTrue(discarded.released)
        }

        // Stopping the final silenced recorder when stop() throws -1007 attributes root cause to OS silencing
        CallRecordingManager.stopRecording()
        val afterStop = CallRecordingManager.sessionState.value
        assertFalse(afterStop.isRecordingActive)
        assertEquals(RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS, afterStop.lastDiagnosticCode)
    }
}
