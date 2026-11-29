package com.example.telecom

import android.provider.CallLog
import android.telephony.PhoneNumberUtils
import com.example.model.BlockedNumberEntry
import com.example.model.CallDirection
import java.util.Locale

/**
 * Local, on-device phone-number normalization and blocked-call matcher for HET Dialer.
 *
 * Design principles:
 * - Never guesses whether a number is blocked.
 * - Explicitly rejects unknown, private, restricted, payphone, or empty caller IDs
 *   (unless Android's CallLog explicitly logged [CallDirection.BLOCKED]).
 * - Normalizes formatting, whitespace, punctuation, IDD (`00`), trunk (`0`), and country codes
 *   consistently while preventing false cross-country collisions (e.g. `+44` vs `+91`).
 * - Performs all matching strictly locally without transmitting any data off-device.
 */
object BlockedNumberMatcher {

    /**
     * Common ISO-3166-1 alpha-2 country codes mapped to ITU-T E.164 calling codes.
     * Used as a deterministic fallback when Android's `PhoneNumberUtils.formatNumberToE164`
     * returns null (e.g., in local JVM/Robolectric tests or partial inputs).
     */
    private val COUNTRY_CALLING_CODES: Map<String, String> = mapOf(
        "IN" to "91",
        "US" to "1",
        "CA" to "1",
        "GB" to "44",
        "UK" to "44",
        "AU" to "61",
        "DE" to "49",
        "FR" to "33",
        "IT" to "39",
        "ES" to "34",
        "BR" to "55",
        "MX" to "52",
        "JP" to "81",
        "KR" to "82",
        "CN" to "86",
        "SG" to "65",
        "AE" to "971",
        "SA" to "966",
        "PK" to "92",
        "BD" to "880",
        "NP" to "977",
        "LK" to "94",
        "NZ" to "64",
        "ZA" to "27",
        "NL" to "31",
        "CH" to "41",
        "SE" to "46"
    )

    private val KNOWN_CALLING_CODES_DESC: List<String> = COUNTRY_CALLING_CODES.values
        .distinct()
        .sortedByDescending { it.length }

    private val UNAVAILABLE_CALLER_TOKENS: Set<String> = setOf(
        "-1",
        "-2",
        "-3",
        "unknown",
        "private",
        "private number",
        "restricted",
        "anonymous",
        "payphone",
        "blocked",
        "unavailable",
        "withheld",
        "no caller id"
    )

    data class NormalizedPhone(
        /** E.164 representation starting with `+` when country code is known or resolved. */
        val e164: String?,
        /** Explicit calling code digits (e.g. `"91"`, `"1"`, `"44"`) if an explicit `+`/`00` prefix was present or resolved. */
        val countryCode: String?,
        /** National significant number digits with leading trunk `0` stripped when applicable. */
        val nationalDigits: String,
        /** True if the input explicitly contained an international prefix (`+` or `00`). */
        val hadExplicitCountryCode: Boolean
    )

    /**
     * Returns true if the caller ID is missing, private, restricted, payphone, or otherwise
     * unavailable for reliable blocked-number matching.
     */
    fun isUnavailableCallerId(
        rawNumber: String?,
        numberPresentation: Int = CallLog.Calls.PRESENTATION_ALLOWED
    ): Boolean {
        if (numberPresentation != CallLog.Calls.PRESENTATION_ALLOWED) {
            return true
        }
        val trimmed = rawNumber?.trim().orEmpty()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower in UNAVAILABLE_CALLER_TOKENS) return true
        // Reject negative sentinel values like "-1", "-2", "-3"
        if (trimmed.startsWith("-") && trimmed.drop(1).all { it.isDigit() }) return true

        // Strip any post-dial / wait / pause extension portion before counting dialable digits
        val dialableCore = trimmed.substringBefore(';').substringBefore(',')
        val digitCount = dialableCore.count { it.isDigit() }
        // Fewer than 3 digits is not a reliable phone number for blocklist matching
        return digitCount < 3
    }

    /**
     * Normalizes a raw phone number into structured E.164 / national components.
     * Returns `null` for unavailable/private/unknown caller IDs.
     */
    fun normalizeForComparison(
        rawNumber: String?,
        defaultCountryIso: String = defaultCountryIso()
    ): NormalizedPhone? {
        if (isUnavailableCallerId(rawNumber)) return null
        val trimmed = rawNumber!!.trim()
            .substringBefore(';')
            .substringBefore(',')
            .trim()
        val iso = defaultCountryIso.trim().uppercase(Locale.ROOT).ifBlank { "US" }
        val defaultCc = COUNTRY_CALLING_CODES[iso]

        // Preserve leading '+' or convert leading IDD '00' to '+', strip all formatting punctuation/spaces
        val stripped = buildString(trimmed.length) {
            for (ch in trimmed) {
                when {
                    ch.isDigit() -> append(ch)
                    ch == '+' && isEmpty() -> append('+')
                }
            }
        }
        if (stripped.isEmpty()) return null

        val normalizedInput = when {
            stripped.startsWith("00") && stripped.length > 4 -> "+" + stripped.drop(2)
            else -> stripped
        }

        val hadExplicitCc = normalizedInput.startsWith("+")

        // 1. Try Android's official E.164 formatter when available
        val platformE164 = try {
            PhoneNumberUtils.formatNumberToE164(normalizedInput, iso)
                ?.takeIf { it.startsWith("+") && it.length >= 6 }
        } catch (_: Throwable) {
            null
        }

        if (platformE164 != null) {
            val digitsAfterPlus = platformE164.drop(1)
            val extractedCc = extractCallingCode(digitsAfterPlus, defaultCc)
            val national = if (extractedCc != null && digitsAfterPlus.length > extractedCc.length + 3) {
                digitsAfterPlus.drop(extractedCc.length)
            } else {
                digitsAfterPlus
            }
            return NormalizedPhone(
                e164 = platformE164,
                countryCode = extractedCc,
                nationalDigits = national,
                hadExplicitCountryCode = hadExplicitCc
            )
        }

        // 2. Deterministic local fallback (handles Robolectric & regions without libphonenumber metadata)
        if (hadExplicitCc) {
            val digitsAfterPlus = normalizedInput.drop(1)
            if (digitsAfterPlus.length < 4) return null
            val extractedCc = extractCallingCode(digitsAfterPlus, defaultCc)
            val national = if (extractedCc != null && digitsAfterPlus.length > extractedCc.length + 3) {
                digitsAfterPlus.drop(extractedCc.length).trimStart('0').ifEmpty { digitsAfterPlus.drop(extractedCc.length) }
            } else {
                digitsAfterPlus
            }
            val canonicalE164 = if (extractedCc != null) "+$extractedCc$national" else "+$digitsAfterPlus"
            return NormalizedPhone(
                e164 = canonicalE164,
                countryCode = extractedCc,
                nationalDigits = national,
                hadExplicitCountryCode = true
            )
        }

        // Domestic number without '+' or '00'
        val digitsOnly = normalizedInput
        if (digitsOnly.length < 3) return null

        // Handle domestic numbers prefixed with local calling code without '+' (e.g. 919876543210 in IN, 14155552671 in US)
        if (defaultCc != null &&
            digitsOnly.startsWith(defaultCc) &&
            digitsOnly.length == defaultCc.length + 10
        ) {
            val national = digitsOnly.drop(defaultCc.length)
            return NormalizedPhone(
                e164 = "+$defaultCc$national",
                countryCode = defaultCc,
                nationalDigits = national,
                hadExplicitCountryCode = false
            )
        }

        // Strip national trunk prefix '0' (e.g. 09876543210 -> 9876543210 in IN/UK/AU/DE)
        val national = if (digitsOnly.startsWith("0") && digitsOnly.length > 7) {
            digitsOnly.trimStart('0').ifEmpty { digitsOnly }
        } else {
            digitsOnly
        }

        val resolvedE164 = if (defaultCc != null && national.length >= 7) {
            "+$defaultCc$national"
        } else {
            null
        }

        return NormalizedPhone(
            e164 = resolvedE164,
            countryCode = defaultCc,
            nationalDigits = national,
            hadExplicitCountryCode = false
        )
    }

    /**
     * Returns true iff [first] and [second] reliably represent the same phone number after
     * formatting and country-code normalization.
     *
     * Never matches unavailable/private/unknown caller IDs and never conflates two numbers
     * that carry different explicit international country codes.
     */
    fun numbersMatch(
        first: String?,
        second: String?,
        defaultCountryIso: String = defaultCountryIso()
    ): Boolean {
        val normA = normalizeForComparison(first, defaultCountryIso) ?: return false
        val normB = normalizeForComparison(second, defaultCountryIso) ?: return false

        // If both carry explicit country codes, their E.164 values must match exactly
        if (normA.hadExplicitCountryCode && normB.hadExplicitCountryCode) {
            return normA.e164 != null && normA.e164 == normB.e164
        }

        // If both resolved to E.164 (including domestic resolved with default country), compare E.164 directly
        if (normA.e164 != null && normB.e164 != null) {
            return normA.e164 == normB.e164
        }

        // If one has an explicit foreign country code that doesn't match the other's country code, do NOT match
        if (normA.countryCode != null && normB.countryCode != null && normA.countryCode != normB.countryCode) {
            return false
        }

        // Same-country / short-code fallback: exact national digits equality
        return normA.nationalDigits == normB.nationalDigits
    }

    /**
     * Returns a stable canonical key for deduplicating blocked numbers in local storage.
     */
    fun canonicalStorageKey(
        rawNumber: String?,
        defaultCountryIso: String = defaultCountryIso()
    ): String {
        val norm = normalizeForComparison(rawNumber, defaultCountryIso) ?: return ""
        return norm.e164 ?: norm.nationalDigits
    }

    /**
     * Checks whether [rawNumber] reliably matches any entry in [blockedEntries].
     */
    fun isNumberBlocked(
        rawNumber: String?,
        blockedEntries: Collection<BlockedNumberEntry>,
        defaultCountryIso: String = defaultCountryIso(),
        numberPresentation: Int = CallLog.Calls.PRESENTATION_ALLOWED
    ): Boolean {
        if (blockedEntries.isEmpty()) return false
        if (isUnavailableCallerId(rawNumber, numberPresentation)) return false
        return blockedEntries.any { entry ->
            numbersMatch(rawNumber, entry.number, defaultCountryIso)
        }
    }

    /**
     * Authoritative blocked-call classifier for a Call History item.
     *
     * Rules:
     * 1. If Android CallLog explicitly recorded [CallDirection.BLOCKED] (`CallLog.Calls.BLOCKED_TYPE`),
     *    returns `true`.
     * 2. If caller ID is private, restricted, unknown, or unavailable, returns `false` (never guesses).
     * 3. If the number reliably matches HET Dialer's blocked-number records (or legacy keys), returns `true`.
     * 4. Otherwise, if a read-only Android `BlockedNumberContract.isBlocked` check is supplied and
     *    returns `true`, returns `true`.
     * 5. Ordinary missed, rejected, incoming, or outgoing calls are never marked blocked unless matched above.
     */
    fun isCallLogBlocked(
        rawNumber: String?,
        direction: CallDirection,
        blockedEntries: Collection<BlockedNumberEntry>,
        legacyBlockedKeys: Set<String> = emptySet(),
        defaultCountryIso: String = defaultCountryIso(),
        numberPresentation: Int = CallLog.Calls.PRESENTATION_ALLOWED,
        systemBlockedCheck: ((String) -> Boolean)? = null
    ): Boolean {
        if (direction == CallDirection.BLOCKED) return true
        if (isUnavailableCallerId(rawNumber, numberPresentation)) return false

        if (isNumberBlocked(rawNumber, blockedEntries, defaultCountryIso, numberPresentation)) {
            return true
        }
        if (legacyBlockedKeys.isNotEmpty()) {
            val matchedLegacy = legacyBlockedKeys.any { key ->
                numbersMatch(rawNumber, key, defaultCountryIso)
            }
            if (matchedLegacy) return true
        }
        if (systemBlockedCheck != null) {
            val clean = rawNumber?.trim().orEmpty()
            if (clean.isNotEmpty()) {
                val systemBlocked = try {
                    systemBlockedCheck(clean)
                } catch (_: Throwable) {
                    false
                }
                if (systemBlocked) return true
            }
        }
        return false
    }

    fun defaultCountryIso(): String {
        return Locale.getDefault().country.ifBlank { "US" }.uppercase(Locale.ROOT)
    }

    private fun extractCallingCode(digitsAfterPlus: String, preferredCc: String?): String? {
        if (preferredCc != null &&
            digitsAfterPlus.startsWith(preferredCc) &&
            digitsAfterPlus.length >= preferredCc.length + 4
        ) {
            return preferredCc
        }
        return KNOWN_CALLING_CODES_DESC.firstOrNull { cc ->
            digitsAfterPlus.startsWith(cc) && digitsAfterPlus.length >= cc.length + 4
        }
    }
}
