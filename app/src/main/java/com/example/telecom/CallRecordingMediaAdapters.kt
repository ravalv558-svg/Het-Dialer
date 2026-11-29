package com.example.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.util.concurrent.Executor

/**
 * Thin testable wrapper around Android's [MediaRecorder] so production code uses genuine
 * Android recording APIs (including API 29+ [AudioRecordingConfiguration.isClientSilenced]
 * callbacks and API 30+ privacy flags) while JVM/Robolectric tests can deterministically
 * verify failure, silencing, and finalization behaviors.
 */
internal interface CallRecorderHandle {
    fun setAudioSource(audioSource: Int)
    fun setOutputFormat(outputFormat: Int)
    fun setAudioEncoder(audioEncoder: Int)
    fun setAudioChannels(numChannels: Int)
    fun setAudioSamplingRate(samplingRate: Int)
    fun setAudioEncodingBitRate(bitRate: Int)
    fun setPrivacySensitive(privacySensitive: Boolean)
    fun setOutputFile(path: String)
    fun setOnErrorListener(listener: (what: Int, extra: Int) -> Unit)
    fun setOnInfoListener(listener: (what: Int, extra: Int) -> Unit)
    fun registerSilencedCallback(
        executor: Executor,
        onSilencedChanged: (isSilenced: Boolean, audioDeviceType: String?) -> Unit
    )
    fun unregisterSilencedCallback()
    fun isCurrentlyClientSilenced(): Boolean
    fun getActiveAudioDeviceLabel(): String?
    fun prepare()
    fun start()
    fun stop()
    fun reset()
    fun release()
    fun getMaxAmplitude(): Int
}

internal class AndroidMediaRecorderHandle(context: Context) : CallRecorderHandle {

    private val recorder: MediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
    } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
    }

    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private var isInInitializedState: Boolean = false

    override fun setAudioSource(audioSource: Int) {
        recorder.setAudioSource(audioSource)
        isInInitializedState = true
    }

    override fun setOutputFormat(outputFormat: Int) {
        isInInitializedState = false
        recorder.setOutputFormat(outputFormat)
    }

    override fun setAudioEncoder(audioEncoder: Int) {
        recorder.setAudioEncoder(audioEncoder)
    }

    override fun setAudioChannels(numChannels: Int) {
        recorder.setAudioChannels(numChannels)
    }

    override fun setAudioSamplingRate(samplingRate: Int) {
        recorder.setAudioSamplingRate(samplingRate)
    }

    override fun setAudioEncodingBitRate(bitRate: Int) {
        recorder.setAudioEncodingBitRate(bitRate)
    }

    override fun setPrivacySensitive(privacySensitive: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isInInitializedState) {
            try {
                recorder.setPrivacySensitive(privacySensitive)
            } catch (_: Throwable) {
            }
        }
    }

    override fun setOutputFile(path: String) {
        recorder.setOutputFile(path)
    }

    override fun setOnErrorListener(listener: (what: Int, extra: Int) -> Unit) {
        recorder.setOnErrorListener { _, what, extra ->
            listener(what, extra)
        }
    }

    override fun setOnInfoListener(listener: (what: Int, extra: Int) -> Unit) {
        recorder.setOnInfoListener { _, what, extra ->
            listener(what, extra)
        }
    }

    override fun registerSilencedCallback(
        executor: Executor,
        onSilencedChanged: (isSilenced: Boolean, audioDeviceType: String?) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        unregisterSilencedCallback()
        try {
            val callback = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                    val active = try {
                        recorder.activeRecordingConfiguration
                    } catch (_: Throwable) {
                        configs?.firstOrNull()
                    }
                    if (active != null) {
                        onSilencedChanged(
                            active.isClientSilenced,
                            formatAudioDevice(active.audioDevice)
                        )
                    }
                }
            }
            recordingCallback = callback
            recorder.registerAudioRecordingCallback(executor, callback)
        } catch (_: Throwable) {
        }
    }

    override fun unregisterSilencedCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cb = recordingCallback ?: return
        recordingCallback = null
        try {
            recorder.unregisterAudioRecordingCallback(cb)
        } catch (_: Throwable) {
        }
    }

    override fun isCurrentlyClientSilenced(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            recorder.activeRecordingConfiguration?.isClientSilenced == true
        } catch (_: Throwable) {
            false
        }
    }

    override fun getActiveAudioDeviceLabel(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            formatAudioDevice(recorder.activeRecordingConfiguration?.audioDevice)
        } catch (_: Throwable) {
            null
        }
    }

    override fun prepare() {
        isInInitializedState = false
        recorder.prepare()
    }

    override fun start() {
        isInInitializedState = false
        recorder.start()
    }

    override fun stop() {
        isInInitializedState = false
        recorder.stop()
    }

    override fun reset() {
        isInInitializedState = false
        recorder.reset()
    }

    override fun release() {
        isInInitializedState = false
        unregisterSilencedCallback()
        recorder.release()
    }

    override fun getMaxAmplitude(): Int {
        return recorder.maxAmplitude
    }

    companion object {
        private fun formatAudioDevice(device: AudioDeviceInfo?): String? {
            if (device == null) return null
            val typeLabel = when (device.type) {
                AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in Mic"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset Mic"
                AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset Mic"
                AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony Line"
                else -> "AudioDevice(${device.type})"
            }
            val product = device.productName?.toString()?.trim().orEmpty()
            return if (product.isNotBlank()) "$typeLabel ($product)" else typeLabel
        }
    }
}

/**
 * Thin testable wrapper around Android's [MediaPlayer] configured with proper speech
 * [AudioAttributes] and explicit error/completion listeners.
 */
internal interface CallPlaybackHandle {
    fun setDataSource(path: String)
    fun setOnErrorListener(listener: (what: Int, extra: Int) -> Boolean)
    fun setOnCompletionListener(listener: () -> Unit)
    fun prepare()
    fun start()
    fun pause()
    fun seekTo(msec: Int)
    fun stop()
    fun release()
    val isPlaying: Boolean
    val currentPosition: Int
    val duration: Int
}

internal class AndroidMediaPlayerHandle : CallPlaybackHandle {

    private val player = MediaPlayer().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
    }

    override fun setDataSource(path: String) {
        player.setDataSource(path)
    }

    override fun setOnErrorListener(listener: (what: Int, extra: Int) -> Boolean) {
        player.setOnErrorListener { _, what, extra -> listener(what, extra) }
    }

    override fun setOnCompletionListener(listener: () -> Unit) {
        player.setOnCompletionListener { listener() }
    }

    override fun prepare() {
        player.prepare()
    }

    override fun start() {
        player.start()
    }

    override fun pause() {
        player.pause()
    }

    override fun seekTo(msec: Int) {
        player.seekTo(msec)
    }

    override fun stop() {
        player.stop()
    }

    override fun release() {
        player.release()
    }

    override val isPlaying: Boolean
        get() = player.isPlaying

    override val currentPosition: Int
        get() = player.currentPosition

    override val duration: Int
        get() = player.duration
}

/**
 * Manages transient audio focus for Recording Vault playback across API 24–37.
 */
internal class PlaybackAudioFocusHelper(private val context: Context) {

    private val audioManager: AudioManager? = try {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    } catch (_: Throwable) {
        null
    }

    private var focusRequest: AudioFocusRequest? = null
    private var legacyListener: AudioManager.OnAudioFocusChangeListener? = null

    fun requestPlaybackFocus(onFocusLost: () -> Unit): Boolean {
        val am = audioManager ?: return true
        val listener = AudioManager.OnAudioFocusChangeListener { focusChange ->
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
                focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                onFocusLost()
            }
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(listener)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                legacyListener = listener
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    listener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        } catch (_: Throwable) {
            true
        }
    }

    fun abandonPlaybackFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                legacyListener?.let { am.abandonAudioFocus(it) }
                legacyListener = null
            }
        } catch (_: Throwable) {
        }
    }
}
