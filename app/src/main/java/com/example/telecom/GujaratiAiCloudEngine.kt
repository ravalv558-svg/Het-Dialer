package com.example.telecom

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.util.Locale

/**
 * Result of evaluating a legacy Gujarati assistant turn.
 *
 * The legacy AI Call Assistant is permanently retired for v1.0. Cloud AI transmission is disabled
 * and [usedCloudGemini] is always `false`.
 */
data class GujaratiAiGenerationResult(
    val gujaratiReply: String,
    val nextConsentState: AiConsentState,
    val shouldStopImmediately: Boolean,
    val detectedTopic: String,
    val usedCloudGemini: Boolean,
    val modelSourceLabel: String,
    val fallbackReason: String? = null
)

/**
 * Retired legacy Gujarati AI Call Assistant helper retained only for pure on-device safety/echo
 * utility compatibility with existing unit tests.
 *
 * Permanently retired for v1.0:
 * - No cloud AI SDK calls are made.
 * - No caller transcript, conversation history, or user instruction is transmitted off-device.
 * - No replacement AI model or cloud request is introduced.
 */
object GujaratiAiCloudEngine {
    const val IS_CLOUD_AI_ENABLED: Boolean = false

    private val commitmentOrPaymentKeywords = listOf(
        "પૈસા", "રૂપિયા", "પેમેન્ટ", "ટ્રાન્સફર", "ગૂગલ પે", "ફોન પે", "પેટીએમ",
        "ઓટીપી", "પાસવર્ડ", "બેંક", "એકાઉન્ટ", "લોન", "વચન", "પ્રોમિસ", "ગેરંટી", "સહી",
        "paisa", "rupiya", "payment", "transfer", "gpay", "google pay", "phonepe", "paytm",
        "upi", "otp", "password", "pin", "bank", "account", "loan", "promise", "guarantee",
        "commit", "commitment", "deal confirm", "order confirm"
    )

    /**
     * Checks whether the caller's speech asks for payments, OTP/passwords, financial transfers,
     * or binding commitments/promises on behalf of the phone owner.
     */
    fun isSensitiveCommitmentOrPaymentRequest(callerSpeech: String): Boolean {
        val normalized = callerSpeech.trim().lowercase(Locale.ROOT)
        if (normalized.isBlank()) return false
        return commitmentOrPaymentKeywords.any { keyword -> normalized.contains(keyword) }
    }

    /**
     * Builds a safe, polite Gujarati refusal when the caller asks for payments, OTPs, or commitments.
     */
    fun buildSafeNoCommitmentGujaratiReply(callerSpeech: String): String {
        val normalized = callerSpeech.trim().lowercase(Locale.ROOT)
        return if (normalized.contains("ઓટીપી") || normalized.contains("otp") ||
            normalized.contains("પાસવર્ડ") || normalized.contains("password") ||
            normalized.contains("pin")
        ) {
            "માફ કરશો, હું એક AI કૉલ સહાયક છું. સુરક્ષાના કારણોસર હું કોઈ OTP, પાસવર્ડ કે બેંકની માહિતી આપી શકતો નથી."
        } else {
            "હું એક AI કૉલ સહાયક છું, તેથી હું કોઈ નાણાકીય વ્યવહાર, પેમેન્ટ કે પાકું વચન આપી શકતો નથી. મેં તમારી વાત નોંધી લીધી છે અને તેઓ પોતે તમને ફોન કરીને નિર્ણય જણાવશે."
        }
    }

    /**
     * Detects whether a recognized speech transcript is actually acoustic echo from the AI's own
     * recent Gujarati TTS output so the assistant never talks to itself.
     */
    fun isLikelyTtsSelfEcho(
        recognizedText: String,
        lastAiSpokenText: String,
        timeSinceTtsEndedMs: Long = Long.MAX_VALUE
    ): Boolean {
        val cleanRecognized = normalizeForEchoComparison(recognizedText)
        val cleanAi = normalizeForEchoComparison(lastAiSpokenText)
        if (cleanRecognized.isBlank() || cleanAi.isBlank()) return false

        if (cleanRecognized.length < 4) {
            return timeSinceTtsEndedMs < 1_500L && cleanRecognized == cleanAi
        }

        if (cleanRecognized == cleanAi) return true
        if (cleanRecognized.length >= 6 && cleanAi.contains(cleanRecognized)) return true
        if (cleanAi.length >= 8 && cleanRecognized.contains(cleanAi)) return true

        val recWords = cleanRecognized.split(" ").filter { it.length >= 2 }
        val aiWords = cleanAi.split(" ").filter { it.length >= 2 }.toSet()
        if (recWords.size >= 3 && aiWords.isNotEmpty()) {
            val matched = recWords.count { it in aiWords }
            val ratio = matched.toDouble() / recWords.size.toDouble()
            if (ratio >= 0.72) return true
        }
        return false
    }

    private fun normalizeForEchoComparison(input: String): String {
        return input
            .lowercase(Locale.ROOT)
            .replace(Regex("[.,!?;:\"'()\\[\\]\\-–—।]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Formats a session duration as `MM:SS` (or `HH:MM:SS` if >= 1 hour).
     */
    fun formatSessionDuration(startTimeMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (startTimeMillis <= 0L || nowMillis < startTimeMillis) return "00:00"
        val totalSeconds = ((nowMillis - startTimeMillis) / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun isNetworkConnected(context: Context?): Boolean {
        if (context == null) return false
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Retired for v1.0: never transmits caller transcripts, conversation history, or user
     * instructions to any cloud AI model or network endpoint.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun generateInCallGujaratiReply(
        context: Context?,
        callerSpeech: String,
        userStatusInstruction: String,
        consentState: AiConsentState,
        previousTurns: List<AiConversationTurn>,
        recentTopics: List<String> = emptyList(),
        isContinuousNormalMode: Boolean = false
    ): GujaratiAiGenerationResult {
        return GujaratiAiGenerationResult(
            gujaratiReply = "",
            nextConsentState = AiConsentState.DECLINED,
            shouldStopImmediately = true,
            detectedTopic = "RETIRED_DISABLED",
            usedCloudGemini = false,
            modelSourceLabel = "Legacy AI Call Assistant Retired (Cloud AI Disabled)",
            fallbackReason = "Legacy AI Call Assistant is permanently retired for v1.0; cloud AI requests are disabled."
        )
    }
}
