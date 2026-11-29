package com.example.telecom

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Process
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Granular diagnostic classification for HET Dialer's call recording capture,
 * audio file validation, and playback pipelines.
 */
enum class RecordingDiagnosticCode(
    val shortLabel: String,
    val isFailure: Boolean
) {
    READY("Ready", isFailure = false),
    SUCCESS_VERIFIED_AUDIO("Verified audio", isFailure = false),
    PERMISSION_DENIED("Microphone permission denied", isFailure = true),
    APP_OPS_DENIED("Microphone blocked by Android AppOps / privacy toggle", isFailure = true),
    MICROPHONE_MUTED("Microphone is muted", isFailure = false),
    AUDIO_SOURCE_UNSUPPORTED("Audio source unsupported on this device", isFailure = true),
    AUDIO_SOURCE_INIT_FAILED("Recorder initialization failed", isFailure = true),
    CLIENT_SILENCED_BY_OS("Audio capture silenced by Android during cellular call", isFailure = true),
    NO_AUDIO_DATA_RECEIVED("Recording contains no audible sound", isFailure = true),
    SINGLE_CHANNEL_SILENT("Single audio channel captured (other channel silent)", isFailure = false),
    FILE_FINALIZATION_FAILED("Recording file finalization failed", isFailure = true),
    INVALID_CONTAINER_OR_CODEC("Invalid or unreadable audio container/codec", isFailure = true),
    PLAYBACK_FAILED("Audio playback failed", isFailure = true),
    DEVICE_RESTRICTION_TWO_WAY_UNAVAILABLE("Two-way cellular capture restricted by Android", isFailure = false)
}

/**
 * Snapshot of Android runtime permissions, AppOps microphone access, audio mode,
 * microphone mute state, and playback volume.
 */
data class AudioPolicySnapshot(
    val hasRecordAudioPermission: Boolean,
    val appOpsRecordAudioAllowed: Boolean,
    val appOpsModeCode: Int,
    val hasCaptureAudioOutputPrivilege: Boolean,
    val isMicrophoneMuted: Boolean,
    val audioMode: Int,
    val audioModeLabel: String,
    val isInCellularCallAudioMode: Boolean,
    val mediaStreamVolume: Int,
    val mediaStreamMaxVolume: Int
)

/**
 * Live telemetry gathered while a recording session is running.
 * Stores numeric amplitude/silencing counters only — never stores or transmits call audio content.
 */
data class AudioCaptureTelemetry(
    val audioSourceInt: Int,
    val audioSourceLabel: String,
    val isTwoWayPrivileged: Boolean,
    val activeAudioModeAtStart: Int,
    val maxAmplitudeObserved: Int = 0,
    val nonZeroAmplitudeSamples: Int = 0,
    val totalAmplitudeSamples: Int = 0,
    val wasClientSilencedByOs: Boolean = false,
    val silencedEventsCount: Int = 0,
    val activeAudioDeviceType: String? = null,
    val recorderErrorWhat: Int? = null,
    val recorderErrorExtra: Int? = null,
    val sourceAttemptErrors: List<String> = emptyList()
) {
    fun hasVerifiedLiveSignal(): Boolean {
        return maxAmplitudeObserved >= CallRecordingAudioValidator.MIN_AUDIBLE_PEAK_AMPLITUDE &&
            nonZeroAmplitudeSamples > 0
    }

    fun appearsCompletelySilent(): Boolean {
        return totalAmplitudeSamples >= 2 &&
            maxAmplitudeObserved < CallRecordingAudioValidator.MIN_AUDIBLE_PEAK_AMPLITUDE &&
            nonZeroAmplitudeSamples == 0
    }
}

/**
 * Result of analyzing decoded 16-bit signed PCM audio frames.
 */
data class PcmSignalAnalysis(
    val totalFramesAnalyzed: Int,
    val channelCount: Int,
    val peakAmplitude: Int,
    val rmsLevel: Double,
    val channelPeakAmplitudes: List<Int>,
    val channelHasSignal: List<Boolean>,
    val hasAudibleAudio: Boolean,
    val hasSingleSilentChannel: Boolean
)

/**
 * Result of validating a recorded audio file after capture stops or prior to playback.
 */
data class AudioFileValidationResult(
    val isValid: Boolean,
    val diagnosticCode: RecordingDiagnosticCode,
    val fileExists: Boolean,
    val fileSizeBytes: Long,
    val hasAudioTrack: Boolean,
    val mimeType: String?,
    val durationMs: Long,
    val sampleRateHz: Int,
    val channelCount: Int,
    val channelHasSignal: List<Boolean> = emptyList(),
    val peakAmplitude: Int = 0,
    val rmsLevel: Double = 0.0,
    val inspectedDecodedPcm: Boolean = false,
    val warningMessage: String? = null,
    val failureReason: String? = null
)

/**
 * Inspects real Android audio policy, AppOps microphone authorization,
 * audio mode, hardware mic mute state, and media playback volume.
 */
object AppOpsAndAudioPolicyInspector {

    @VisibleForTesting
    internal var appOpsModeOverrideForTesting: Int? = null

    @VisibleForTesting
    internal var audioModeOverrideForTesting: Int? = null

    @VisibleForTesting
    internal var micMutedOverrideForTesting: Boolean? = null

    @VisibleForTesting
    internal var mediaVolumeOverrideForTesting: Pair<Int, Int>? = null

    @VisibleForTesting
    internal fun resetTestingOverrides() {
        appOpsModeOverrideForTesting = null
        audioModeOverrideForTesting = null
        micMutedOverrideForTesting = null
        mediaVolumeOverrideForTesting = null
    }

    fun inspect(context: Context): AudioPolicySnapshot {
        val ctx = context.applicationContext
        val hasRecordAudio = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasCaptureOutput = ContextCompat.checkSelfPermission(
            ctx,
            "android.permission.CAPTURE_AUDIO_OUTPUT"
        ) == PackageManager.PERMISSION_GRANTED

        val appOpsMode = appOpsModeOverrideForTesting ?: checkRecordAudioAppOp(ctx)
        val appOpsAllowed = when (appOpsMode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT -> hasRecordAudio
            else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                appOpsMode == AppOpsManager.MODE_FOREGROUND
        }

        val audioManager = try {
            ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } catch (_: Throwable) {
            null
        }

        val audioMode = audioModeOverrideForTesting ?: try {
            audioManager?.mode ?: AudioManager.MODE_NORMAL
        } catch (_: Throwable) {
            AudioManager.MODE_NORMAL
        }

        val isMicMuted = micMutedOverrideForTesting ?: try {
            audioManager?.isMicrophoneMute ?: false
        } catch (_: Throwable) {
            false
        }

        val (mediaVol, mediaMaxVol) = mediaVolumeOverrideForTesting ?: try {
            val vol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 5
            val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
            vol to maxVol
        } catch (_: Throwable) {
            5 to 15
        }

        val inCallMode = audioMode == AudioManager.MODE_IN_CALL ||
            audioMode == AudioManager.MODE_IN_COMMUNICATION ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                audioMode == AudioManager.MODE_CALL_SCREENING)

        return AudioPolicySnapshot(
            hasRecordAudioPermission = hasRecordAudio,
            appOpsRecordAudioAllowed = appOpsAllowed,
            appOpsModeCode = appOpsMode,
            hasCaptureAudioOutputPrivilege = hasCaptureOutput,
            isMicrophoneMuted = isMicMuted,
            audioMode = audioMode,
            audioModeLabel = formatAudioMode(audioMode),
            isInCellularCallAudioMode = inCallMode,
            mediaStreamVolume = mediaVol,
            mediaStreamMaxVolume = mediaMaxVol
        )
    }

    private fun checkRecordAudioAppOp(context: Context): Int {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return AppOpsManager.MODE_ALLOWED
            val uid = Process.myUid()
            val pkg = context.packageName
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_RECORD_AUDIO, uid, pkg)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_RECORD_AUDIO, uid, pkg)
            }
        } catch (_: Throwable) {
            AppOpsManager.MODE_ALLOWED
        }
    }

    fun formatAudioMode(mode: Int): String {
        return when (mode) {
            AudioManager.MODE_NORMAL -> "MODE_NORMAL"
            AudioManager.MODE_RINGTONE -> "MODE_RINGTONE"
            AudioManager.MODE_IN_CALL -> "MODE_IN_CALL"
            AudioManager.MODE_IN_COMMUNICATION -> "MODE_IN_COMMUNICATION"
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    mode == AudioManager.MODE_CALL_SCREENING
                ) {
                    "MODE_CALL_SCREENING"
                } else {
                    "MODE_$mode"
                }
            }
        }
    }
}

/**
 * Validates recorded audio files for container integrity, audio track presence,
 * duration, and actual audible PCM audio energy (including per-channel silence detection).
 */
object CallRecordingAudioValidator {

    const val MIN_VALID_AUDIO_FILE_BYTES: Long = 1024L
    const val MIN_AUDIBLE_PEAK_AMPLITUDE: Int = 120
    const val MIN_AUDIBLE_RMS: Double = 35.0
    private const val MAX_DECODED_PCM_SAMPLES_TO_INSPECT: Int = 160_000
    private const val MAX_DECODER_ITERATIONS: Int = 180

    /**
     * Pure signal-energy analyzer over interleaved signed 16-bit PCM samples.
     * Computes overall peak, RMS, and per-channel signal presence without retaining audio data.
     */
    fun analyzePcmSamples(
        samples: ShortArray,
        channelCount: Int = 1
    ): PcmSignalAnalysis {
        val safeChannels = channelCount.coerceAtLeast(1)
        if (samples.isEmpty()) {
            return PcmSignalAnalysis(
                totalFramesAnalyzed = 0,
                channelCount = safeChannels,
                peakAmplitude = 0,
                rmsLevel = 0.0,
                channelPeakAmplitudes = List(safeChannels) { 0 },
                channelHasSignal = List(safeChannels) { false },
                hasAudibleAudio = false,
                hasSingleSilentChannel = false
            )
        }

        val channelPeaks = IntArray(safeChannels)
        var overallPeak = 0
        var sumSquares = 0.0

        for (index in samples.indices) {
            val sampleInt = samples[index].toInt()
            val magnitude = abs(sampleInt)
            val ch = index % safeChannels
            if (magnitude > channelPeaks[ch]) {
                channelPeaks[ch] = magnitude
            }
            if (magnitude > overallPeak) {
                overallPeak = magnitude
            }
            sumSquares += sampleInt.toDouble() * sampleInt.toDouble()
        }

        val rms = sqrt(sumSquares / samples.size.toDouble())
        val channelSignals = channelPeaks.map { it >= MIN_AUDIBLE_PEAK_AMPLITUDE }
        val hasAudible = overallPeak >= MIN_AUDIBLE_PEAK_AMPLITUDE && rms >= MIN_AUDIBLE_RMS
        val hasSingleSilent = safeChannels >= 2 &&
            channelSignals.any { it } &&
            channelSignals.any { !it }

        return PcmSignalAnalysis(
            totalFramesAnalyzed = samples.size / safeChannels,
            channelCount = safeChannels,
            peakAmplitude = overallPeak,
            rmsLevel = rms,
            channelPeakAmplitudes = channelPeaks.toList(),
            channelHasSignal = channelSignals,
            hasAudibleAudio = hasAudible,
            hasSingleSilentChannel = hasSingleSilent
        )
    }

    /**
     * Validates a freshly finalized call recording file using container/codec checks,
     * decoded PCM energy inspection (when WAV or MediaCodec decoding is available),
     * and live [AudioCaptureTelemetry] (OS silencing & live amplitude).
     */
    fun validateRecordedFile(
        file: File?,
        expectedMimeType: String,
        telemetry: AudioCaptureTelemetry? = null,
        minimumDurationMs: Long = 200L
    ): AudioFileValidationResult {
        if (file == null || !file.exists()) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.FILE_FINALIZATION_FAILED,
                fileExists = false,
                fileSizeBytes = 0L,
                hasAudioTrack = false,
                mimeType = null,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = "Recording file was not created or disappeared during finalization."
            )
        }

        val fileSize = file.length()
        if (fileSize < MIN_VALID_AUDIO_FILE_BYTES) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.FILE_FINALIZATION_FAILED,
                fileExists = true,
                fileSizeBytes = fileSize,
                hasAudioTrack = false,
                mimeType = null,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = "Recording file is too small ($fileSize bytes) and contains no usable audio."
            )
        }

        if (telemetry?.recorderErrorWhat != null) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.FILE_FINALIZATION_FAILED,
                fileExists = true,
                fileSizeBytes = fileSize,
                hasAudioTrack = false,
                mimeType = expectedMimeType,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = "MediaRecorder reported hardware/HAL error (${telemetry.recorderErrorWhat}/${telemetry.recorderErrorExtra ?: 0}) during capture."
            )
        }

        // 1. If the file is an uncompressed PCM-16 WAV container, inspect header & samples directly
        val wavInspection = tryInspectPcm16WavFile(file)
        if (wavInspection != null) {
            return evaluateSignalAndTelemetry(
                fileSize = fileSize,
                mimeType = "audio/wav",
                durationMs = wavInspection.durationMs,
                sampleRateHz = wavInspection.sampleRateHz,
                channelCount = wavInspection.channelCount,
                pcmAnalysis = wavInspection.pcmAnalysis,
                telemetry = telemetry,
                minimumDurationMs = minimumDurationMs
            )
        }

        // 2. Inspect container & audio track using Android MediaExtractor (+ MediaCodec PCM decode if supported)
        val extractorResult = tryInspectWithMediaExtractorAndCodec(file)
        if (extractorResult != null) {
            if (!extractorResult.hasAudioTrack || !extractorResult.hasEncodedFrames) {
                if (telemetry?.wasClientSilencedByOs == true && !telemetry.hasVerifiedLiveSignal()) {
                    return AudioFileValidationResult(
                        isValid = false,
                        diagnosticCode = RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS,
                        fileExists = true,
                        fileSizeBytes = fileSize,
                        hasAudioTrack = extractorResult.hasAudioTrack,
                        mimeType = extractorResult.mimeType,
                        durationMs = extractorResult.durationMs,
                        sampleRateHz = extractorResult.sampleRateHz,
                        channelCount = extractorResult.channelCount,
                        failureReason = buildOsSilencedExplanation(telemetry)
                    )
                }
                return AudioFileValidationResult(
                    isValid = false,
                    diagnosticCode = RecordingDiagnosticCode.INVALID_CONTAINER_OR_CODEC,
                    fileExists = true,
                    fileSizeBytes = fileSize,
                    hasAudioTrack = extractorResult.hasAudioTrack,
                    mimeType = extractorResult.mimeType,
                    durationMs = extractorResult.durationMs,
                    sampleRateHz = extractorResult.sampleRateHz,
                    channelCount = extractorResult.channelCount,
                    failureReason = "Recorded container does not contain a valid audio track with encoded frames."
                )
            }
            if (extractorResult.pcmAnalysis != null) {
                return evaluateSignalAndTelemetry(
                    fileSize = fileSize,
                    mimeType = extractorResult.mimeType ?: expectedMimeType,
                    durationMs = extractorResult.durationMs,
                    sampleRateHz = extractorResult.sampleRateHz,
                    channelCount = extractorResult.channelCount,
                    pcmAnalysis = extractorResult.pcmAnalysis,
                    telemetry = telemetry,
                    minimumDurationMs = minimumDurationMs
                )
            }
            // MediaExtractor confirmed valid container + audio track, but MediaCodec decode wasn't available.
            // Rely strictly on telemetry to catch OS-silenced or zero-amplitude captures.
            return evaluateTelemetryOnlyFallback(
                fileSize = fileSize,
                hasAudioTrack = true,
                mimeType = extractorResult.mimeType ?: expectedMimeType,
                durationMs = extractorResult.durationMs,
                sampleRateHz = extractorResult.sampleRateHz,
                channelCount = extractorResult.channelCount,
                telemetry = telemetry,
                minimumDurationMs = minimumDurationMs
            )
        }

        // 3. Fallback container signature check (e.g., JVM/Robolectric environment without native Stagefright)
        val hasKnownContainerHeader = hasRecognizedAudioContainerSignature(file)
        if (!hasKnownContainerHeader) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.INVALID_CONTAINER_OR_CODEC,
                fileExists = true,
                fileSizeBytes = fileSize,
                hasAudioTrack = false,
                mimeType = null,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = "Recorded file header is not a valid M4A, 3GP, OGG, or WAV audio container."
            )
        }

        val retrieverDurationMs = extractDurationMillisSafe(file.absolutePath)
        return evaluateTelemetryOnlyFallback(
            fileSize = fileSize,
            hasAudioTrack = true,
            mimeType = expectedMimeType,
            durationMs = retrieverDurationMs,
            sampleRateHz = 0,
            channelCount = 1,
            telemetry = telemetry,
            minimumDurationMs = minimumDurationMs
        )
    }

    /**
     * Independent pre-playback check before passing a recording file to MediaPlayer.
     */
    fun validateFileForPlayback(file: File?): AudioFileValidationResult {
        if (file == null || !file.exists()) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.PLAYBACK_FAILED,
                fileExists = false,
                fileSizeBytes = 0L,
                hasAudioTrack = false,
                mimeType = null,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = "Recording file is missing on device storage."
            )
        }
        val size = file.length()
        if (size < MIN_VALID_AUDIO_FILE_BYTES) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.FILE_FINALIZATION_FAILED,
                fileExists = true,
                fileSizeBytes = size,
                hasAudioTrack = false,
                mimeType = null,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = "Recording file is empty or incomplete ($size bytes)."
            )
        }
        if (!file.canRead()) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.PLAYBACK_FAILED,
                fileExists = true,
                fileSizeBytes = size,
                hasAudioTrack = false,
                mimeType = null,
                durationMs = 0L,
                sampleRateHz = 0,
                channelCount = 0,
                failureReason = "Recording file cannot be read from storage."
            )
        }

        // If native MediaExtractor runs on device and confirms zero audio tracks, fail fast with a clear message
        val wavInspection = tryInspectPcm16WavFile(file)
        if (wavInspection != null) {
            return AudioFileValidationResult(
                isValid = true,
                diagnosticCode = if (wavInspection.pcmAnalysis.hasAudibleAudio) {
                    RecordingDiagnosticCode.SUCCESS_VERIFIED_AUDIO
                } else {
                    RecordingDiagnosticCode.NO_AUDIO_DATA_RECEIVED
                },
                fileExists = true,
                fileSizeBytes = size,
                hasAudioTrack = true,
                mimeType = "audio/wav",
                durationMs = wavInspection.durationMs,
                sampleRateHz = wavInspection.sampleRateHz,
                channelCount = wavInspection.channelCount,
                channelHasSignal = wavInspection.pcmAnalysis.channelHasSignal,
                peakAmplitude = wavInspection.pcmAnalysis.peakAmplitude,
                rmsLevel = wavInspection.pcmAnalysis.rmsLevel,
                inspectedDecodedPcm = true,
                warningMessage = if (!wavInspection.pcmAnalysis.hasAudibleAudio) {
                    "This recording file contains silence (no audible audio energy)."
                } else {
                    null
                }
            )
        }

        val extractorResult = tryInspectWithMediaExtractorAndCodec(file, decodePcm = false)
        if (extractorResult != null && !extractorResult.hasAudioTrack) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.INVALID_CONTAINER_OR_CODEC,
                fileExists = true,
                fileSizeBytes = size,
                hasAudioTrack = false,
                mimeType = extractorResult.mimeType,
                durationMs = extractorResult.durationMs,
                sampleRateHz = extractorResult.sampleRateHz,
                channelCount = extractorResult.channelCount,
                failureReason = "Recording file contains no playable audio track."
            )
        }

        return AudioFileValidationResult(
            isValid = true,
            diagnosticCode = RecordingDiagnosticCode.SUCCESS_VERIFIED_AUDIO,
            fileExists = true,
            fileSizeBytes = size,
            hasAudioTrack = true,
            mimeType = extractorResult?.mimeType ?: CallRecordingAudioFormat.inferMimeTypeFromPath(file.absolutePath),
            durationMs = extractorResult?.durationMs ?: extractDurationMillisSafe(file.absolutePath),
            sampleRateHz = extractorResult?.sampleRateHz ?: 0,
            channelCount = extractorResult?.channelCount ?: 1
        )
    }

    private fun evaluateSignalAndTelemetry(
        fileSize: Long,
        mimeType: String,
        durationMs: Long,
        sampleRateHz: Int,
        channelCount: Int,
        pcmAnalysis: PcmSignalAnalysis,
        telemetry: AudioCaptureTelemetry?,
        minimumDurationMs: Long
    ): AudioFileValidationResult {
        if (durationMs in 1L until minimumDurationMs && pcmAnalysis.totalFramesAnalyzed == 0) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.FILE_FINALIZATION_FAILED,
                fileExists = true,
                fileSizeBytes = fileSize,
                hasAudioTrack = true,
                mimeType = mimeType,
                durationMs = durationMs,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                failureReason = "Recording duration is too short (${durationMs} ms) to contain audio."
            )
        }

        if (!pcmAnalysis.hasAudibleAudio) {
            val silencedByOs = telemetry?.wasClientSilencedByOs == true ||
                telemetry?.activeAudioModeAtStart == AudioManager.MODE_IN_CALL
            val code = if (silencedByOs) {
                RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS
            } else {
                RecordingDiagnosticCode.NO_AUDIO_DATA_RECEIVED
            }
            val reason = if (silencedByOs) {
                buildOsSilencedExplanation(telemetry)
            } else {
                "Recording was not saved because the audio file contains only silence (peak=${pcmAnalysis.peakAmplitude}, RMS=${"%.1f".format(pcmAnalysis.rmsLevel)})."
            }
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = code,
                fileExists = true,
                fileSizeBytes = fileSize,
                hasAudioTrack = true,
                mimeType = mimeType,
                durationMs = durationMs,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                channelHasSignal = pcmAnalysis.channelHasSignal,
                peakAmplitude = pcmAnalysis.peakAmplitude,
                rmsLevel = pcmAnalysis.rmsLevel,
                inspectedDecodedPcm = true,
                failureReason = reason
            )
        }

        val diagnosticCode = if (pcmAnalysis.hasSingleSilentChannel) {
            RecordingDiagnosticCode.SINGLE_CHANNEL_SILENT
        } else {
            RecordingDiagnosticCode.SUCCESS_VERIFIED_AUDIO
        }
        val warning = if (pcmAnalysis.hasSingleSilentChannel) {
            "Audio verified on one channel only; the other channel is silent (typical when Android restricts remote cellular downlink capture)."
        } else if (telemetry?.isTwoWayPrivileged == false) {
            "Microphone audio verified; remote caller audio may be quiet or absent due to Android call audio restrictions."
        } else {
            null
        }

        return AudioFileValidationResult(
            isValid = true,
            diagnosticCode = diagnosticCode,
            fileExists = true,
            fileSizeBytes = fileSize,
            hasAudioTrack = true,
            mimeType = mimeType,
            durationMs = durationMs,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            channelHasSignal = pcmAnalysis.channelHasSignal,
            peakAmplitude = pcmAnalysis.peakAmplitude,
            rmsLevel = pcmAnalysis.rmsLevel,
            inspectedDecodedPcm = true,
            warningMessage = warning
        )
    }

    private fun evaluateTelemetryOnlyFallback(
        fileSize: Long,
        hasAudioTrack: Boolean,
        mimeType: String,
        durationMs: Long,
        sampleRateHz: Int,
        channelCount: Int,
        telemetry: AudioCaptureTelemetry?,
        minimumDurationMs: Long
    ): AudioFileValidationResult {
        if (durationMs in 1L until minimumDurationMs && telemetry?.hasVerifiedLiveSignal() != true) {
            return AudioFileValidationResult(
                isValid = false,
                diagnosticCode = RecordingDiagnosticCode.FILE_FINALIZATION_FAILED,
                fileExists = true,
                fileSizeBytes = fileSize,
                hasAudioTrack = hasAudioTrack,
                mimeType = mimeType,
                durationMs = durationMs,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                failureReason = "Recording ended with insufficient duration (${durationMs} ms)."
            )
        }

        if (telemetry != null) {
            if (telemetry.wasClientSilencedByOs && !telemetry.hasVerifiedLiveSignal()) {
                return AudioFileValidationResult(
                    isValid = false,
                    diagnosticCode = RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS,
                    fileExists = true,
                    fileSizeBytes = fileSize,
                    hasAudioTrack = hasAudioTrack,
                    mimeType = mimeType,
                    durationMs = durationMs,
                    sampleRateHz = sampleRateHz,
                    channelCount = channelCount,
                    peakAmplitude = telemetry.maxAmplitudeObserved,
                    failureReason = buildOsSilencedExplanation(telemetry)
                )
            }
            if (telemetry.appearsCompletelySilent()) {
                val silencedDuringCall = telemetry.activeAudioModeAtStart == AudioManager.MODE_IN_CALL
                val code = if (silencedDuringCall) {
                    RecordingDiagnosticCode.CLIENT_SILENCED_BY_OS
                } else {
                    RecordingDiagnosticCode.NO_AUDIO_DATA_RECEIVED
                }
                return AudioFileValidationResult(
                    isValid = false,
                    diagnosticCode = code,
                    fileExists = true,
                    fileSizeBytes = fileSize,
                    hasAudioTrack = hasAudioTrack,
                    mimeType = mimeType,
                    durationMs = durationMs,
                    sampleRateHz = sampleRateHz,
                    channelCount = channelCount,
                    peakAmplitude = telemetry.maxAmplitudeObserved,
                    failureReason = if (silencedDuringCall) {
                        buildOsSilencedExplanation(telemetry)
                    } else {
                        "Recording was discarded because no audible microphone signal was received (peak amplitude ${telemetry.maxAmplitudeObserved})."
                    }
                )
            }
        }

        return AudioFileValidationResult(
            isValid = true,
            diagnosticCode = RecordingDiagnosticCode.SUCCESS_VERIFIED_AUDIO,
            fileExists = true,
            fileSizeBytes = fileSize,
            hasAudioTrack = hasAudioTrack,
            mimeType = mimeType,
            durationMs = durationMs,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            peakAmplitude = telemetry?.maxAmplitudeObserved ?: 0
        )
    }

    internal fun buildOsSilencedExplanation(telemetry: AudioCaptureTelemetry?): String {
        val osRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "API ${Build.VERSION.SDK_INT}" }
        val device = listOf(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "this device" }
        val sourceNote = telemetry?.audioSourceLabel?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        return "Recording was not saved because Android $osRelease on $device silenced audio capture$sourceNote during the active cellular call. Without privileged system CAPTURE_AUDIO_OUTPUT access, Android AudioPolicyService can zero out recorded audio while a cellular call is active."
    }

    private data class WavInspection(
        val sampleRateHz: Int,
        val channelCount: Int,
        val durationMs: Long,
        val pcmAnalysis: PcmSignalAnalysis
    )

    private fun tryInspectPcm16WavFile(file: File): WavInspection? {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < 44L) return null
                val header = ByteArray(12)
                raf.readFully(header)
                val riff = String(header, 0, 4, Charsets.US_ASCII)
                val wave = String(header, 8, 4, Charsets.US_ASCII)
                if (riff != "RIFF" || wave != "WAVE") return null

                var audioFormat = -1
                var channelCount = 0
                var sampleRate = 0
                var bitsPerSample = 0
                var dataOffset = -1L
                var dataSize = 0L

                val chunkHeader = ByteArray(8)
                while (raf.filePointer + 8L <= raf.length()) {
                    raf.readFully(chunkHeader)
                    val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                    val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int
                        .toLong() and 0xFFFFFFFFL
                    val chunkDataPos = raf.filePointer
                    if (chunkId == "fmt " && chunkSize >= 16L) {
                        val fmt = ByteArray(16)
                        raf.readFully(fmt)
                        val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                        audioFormat = bb.short.toInt() and 0xFFFF
                        channelCount = bb.short.toInt() and 0xFFFF
                        sampleRate = bb.int
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt() and 0xFFFF
                    } else if (chunkId == "data") {
                        dataOffset = chunkDataPos
                        dataSize = minOf(chunkSize, raf.length() - chunkDataPos)
                        break
                    }
                    val nextPos = chunkDataPos + chunkSize + (chunkSize and 1L)
                    if (nextPos > raf.length() || nextPos <= chunkDataPos) break
                    raf.seek(nextPos)
                }

                if (audioFormat != 1 || bitsPerSample != 16 || channelCount <= 0 || sampleRate <= 0 || dataOffset < 0L) {
                    return null
                }

                val bytesPerFrame = channelCount * 2
                val totalFrames = dataSize / bytesPerFrame
                val durationMs = if (sampleRate > 0) (totalFrames * 1000L) / sampleRate else 0L

                val maxBytesToRead = minOf(dataSize, (MAX_DECODED_PCM_SAMPLES_TO_INSPECT * 2).toLong()).toInt()
                val alignedBytes = maxBytesToRead - (maxBytesToRead % 2)
                val rawBytes = ByteArray(alignedBytes)
                raf.seek(dataOffset)
                raf.readFully(rawBytes)

                val samples = ShortArray(alignedBytes / 2)
                ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
                val analysis = analyzePcmSamples(samples, channelCount)

                WavInspection(
                    sampleRateHz = sampleRate,
                    channelCount = channelCount,
                    durationMs = durationMs,
                    pcmAnalysis = analysis
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private data class ExtractorInspection(
        val hasAudioTrack: Boolean,
        val hasEncodedFrames: Boolean,
        val mimeType: String?,
        val durationMs: Long,
        val sampleRateHz: Int,
        val channelCount: Int,
        val pcmAnalysis: PcmSignalAnalysis?
    )

    private fun tryInspectWithMediaExtractorAndCodec(
        file: File,
        decodePcm: Boolean = true
    ): ExtractorInspection? {
        val extractor = try {
            MediaExtractor()
        } catch (_: Throwable) {
            return null
        }

        return try {
            extractor.setDataSource(file.absolutePath)
            val trackCount = extractor.trackCount
            if (trackCount == 0 && Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                return null
            }
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            var mimeType: String? = null

            for (i in 0 until trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    mimeType = mime
                    break
                }
            }

            if (audioTrackIndex < 0 || audioFormat == null || mimeType == null) {
                return ExtractorInspection(
                    hasAudioTrack = false,
                    hasEncodedFrames = false,
                    mimeType = null,
                    durationMs = 0L,
                    sampleRateHz = 0,
                    channelCount = 0,
                    pcmAnalysis = null
                )
            }

            extractor.selectTrack(audioTrackIndex)
            val sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                0
            }
            val channelCount = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                1
            }
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            val durationMs = (durationUs / 1000L).takeIf { it > 0L }
                ?: extractDurationMillisSafe(file.absolutePath)

            val probeBuffer = ByteBuffer.allocate(16 * 1024)
            val firstSampleBytes = extractor.readSampleData(probeBuffer, 0)
            val hasEncodedFrames = firstSampleBytes > 0

            val pcmAnalysis = if (decodePcm && hasEncodedFrames) {
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                tryDecodeBoundedPcm(extractor, audioFormat, mimeType, channelCount)
            } else {
                null
            }

            ExtractorInspection(
                hasAudioTrack = true,
                hasEncodedFrames = hasEncodedFrames,
                mimeType = mimeType,
                durationMs = durationMs,
                sampleRateHz = sampleRate,
                channelCount = channelCount,
                pcmAnalysis = pcmAnalysis
            )
        } catch (_: Throwable) {
            null
        } finally {
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun tryDecodeBoundedPcm(
        extractor: MediaExtractor,
        format: MediaFormat,
        mimeType: String,
        initialChannelCount: Int
    ): PcmSignalAnalysis? {
        var codec: MediaCodec? = null
        return try {
            codec = MediaCodec.createDecoderByType(mimeType)
            codec.configure(format, null, null, 0)
            codec.start()

            val collected = ShortArray(MAX_DECODED_PCM_SAMPLES_TO_INSPECT)
            var collectedCount = 0
            var resolvedChannels = initialChannelCount.coerceAtLeast(1)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var iterations = 0

            while (!outputDone && iterations < MAX_DECODER_ITERATIONS && collectedCount < MAX_DECODED_PCM_SAMPLES_TO_INSPECT) {
                iterations++
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(5_000L)
                    if (inIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                                codec.queueInputBuffer(inIndex, 0, sampleSize, presentationTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            resolvedChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIndex >= 0 -> {
                        val outBuffer = codec.getOutputBuffer(outIndex)
                        if (outBuffer != null && bufferInfo.size > 0) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuffer.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val toCopy = minOf(shortBuf.remaining(), MAX_DECODED_PCM_SAMPLES_TO_INSPECT - collectedCount)
                            if (toCopy > 0) {
                                shortBuf.get(collected, collectedCount, toCopy)
                                collectedCount += toCopy
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone -> {
                        // Allow a few drain iterations
                        if (iterations > 30 && collectedCount > 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (collectedCount == 0) {
                null
            } else {
                analyzePcmSamples(collected.copyOf(collectedCount), resolvedChannels)
            }
        } catch (_: Throwable) {
            null
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
        }
    }

    internal fun hasRecognizedAudioContainerSignature(file: File): Boolean {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < 12L) return false
                val header = ByteArray(12)
                raf.readFully(header)
                val ascii0to4 = String(header, 0, 4, Charsets.US_ASCII)
                val ascii4to8 = String(header, 4, 4, Charsets.US_ASCII)
                val ascii8to12 = String(header, 8, 4, Charsets.US_ASCII)
                // ISO BMFF (.m4a, .mp4, .3gp): bytes 4..7 == "ftyp"
                if (ascii4to8 == "ftyp") return true
                // OGG Opus (.ogg): bytes 0..3 == "OggS"
                if (ascii0to4 == "OggS") return true
                // WAV (.wav): "RIFF" ... "WAVE"
                if (ascii0to4 == "RIFF" && ascii8to12 == "WAVE") return true
                // Raw AMR-NB / AMR-WB header
                if (ascii0to4 == "#!AM") return true
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun extractDurationMillisSafe(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }
}
