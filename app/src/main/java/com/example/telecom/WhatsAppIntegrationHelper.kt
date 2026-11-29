package com.example.telecom

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.util.Locale

/**
 * Official WhatsApp Click-to-Chat integration helper for HET Dialer.
 *
 * Uses only official Android intents and WhatsApp's documented Click-to-Chat URI
 * (`https://wa.me/<e164Digits>`) targeted directly at `com.whatsapp` (never a browser fallback).
 *
 * Important WhatsApp platform constraint:
 * WhatsApp does not expose a documented public third-party intent API to directly
 * auto-dial a video call. Opening the contact's WhatsApp chat lets the user tap
 * WhatsApp's Video Call button directly inside WhatsApp.
 */
object WhatsAppIntegrationHelper {

    const val WHATSAPP_PACKAGE_NAME = "com.whatsapp"
    private const val MIN_E164_DIGITS = 7
    private const val MAX_E164_DIGITS = 15

    /**
     * Reliable contact / call country metadata used strictly when a phone number lacks an
     * explicit international prefix (`+` or `00`). Never modifies saved contact numbers.
     */
    data class CountryMetadata(
        val countryIso: String? = null,
        val locationLabel: String? = null,
        val address: String? = null,
        val callLogLocation: String? = null
    )

    sealed class CountryResolution {
        data class Confirmed(val isoCode: String, val callingCode: String) : CountryResolution()
        data object Missing : CountryResolution()
        data object Ambiguous : CountryResolution()
    }

    sealed class NumberValidationResult {
        data class Valid(val e164Digits: String) : NumberValidationResult()
        data class MissingCountryCode(val message: String) : NumberValidationResult()
        data class InvalidNumber(val message: String) : NumberValidationResult()
    }

    sealed class LaunchResult {
        data class OpenedChat(
            val uri: Uri,
            val message: String
        ) : LaunchResult()

        data class NotInstalled(val message: String) : LaunchResult()
        data class MissingCountryCode(val message: String) : LaunchResult()
        data class InvalidNumber(val message: String) : LaunchResult()
        data class IntentUnsupported(val message: String) : LaunchResult()
    }

    private data class CountryRule(
        val isoCode: String,
        val callingCode: String,
        val usesLeadingZeroTrunk: Boolean,
        val minSubscriberDigits: Int,
        val maxSubscriberDigits: Int
    )

    private val countryRulesByIso: Map<String, CountryRule> = listOf(
        CountryRule("IN", "91", usesLeadingZeroTrunk = true, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("US", "1", usesLeadingZeroTrunk = false, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("CA", "1", usesLeadingZeroTrunk = false, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("GB", "44", usesLeadingZeroTrunk = true, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("AE", "971", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("AU", "61", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("SG", "65", usesLeadingZeroTrunk = false, minSubscriberDigits = 8, maxSubscriberDigits = 8),
        CountryRule("DE", "49", usesLeadingZeroTrunk = true, minSubscriberDigits = 7, maxSubscriberDigits = 12),
        CountryRule("FR", "33", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("JP", "81", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 10),
        CountryRule("NZ", "64", usesLeadingZeroTrunk = true, minSubscriberDigits = 8, maxSubscriberDigits = 10),
        CountryRule("ZA", "27", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("SA", "966", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("QA", "974", usesLeadingZeroTrunk = false, minSubscriberDigits = 8, maxSubscriberDigits = 8),
        CountryRule("KW", "965", usesLeadingZeroTrunk = false, minSubscriberDigits = 8, maxSubscriberDigits = 8),
        CountryRule("OM", "968", usesLeadingZeroTrunk = false, minSubscriberDigits = 8, maxSubscriberDigits = 8),
        CountryRule("BH", "973", usesLeadingZeroTrunk = false, minSubscriberDigits = 8, maxSubscriberDigits = 8),
        CountryRule("MY", "60", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 10),
        CountryRule("PH", "63", usesLeadingZeroTrunk = true, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("ID", "62", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 12),
        CountryRule("PK", "92", usesLeadingZeroTrunk = true, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("BD", "880", usesLeadingZeroTrunk = true, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("LK", "94", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("NP", "977", usesLeadingZeroTrunk = true, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("BR", "55", usesLeadingZeroTrunk = true, minSubscriberDigits = 10, maxSubscriberDigits = 11),
        CountryRule("MX", "52", usesLeadingZeroTrunk = false, minSubscriberDigits = 10, maxSubscriberDigits = 10),
        CountryRule("IT", "39", usesLeadingZeroTrunk = false, minSubscriberDigits = 9, maxSubscriberDigits = 11),
        CountryRule("ES", "34", usesLeadingZeroTrunk = false, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("NL", "31", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("CH", "41", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 9),
        CountryRule("SE", "46", usesLeadingZeroTrunk = true, minSubscriberDigits = 7, maxSubscriberDigits = 10),
        CountryRule("NO", "47", usesLeadingZeroTrunk = false, minSubscriberDigits = 8, maxSubscriberDigits = 8),
        CountryRule("IE", "353", usesLeadingZeroTrunk = true, minSubscriberDigits = 7, maxSubscriberDigits = 9),
        CountryRule("KR", "82", usesLeadingZeroTrunk = true, minSubscriberDigits = 9, maxSubscriberDigits = 11)
    ).associateBy { it.isoCode }

    private val countryKeywordPairs: List<Pair<Regex, String>> = listOf(
        // India (explicit country names & unambiguous Indian states/major cities)
        Regex("\\bindia\\b") to "IN",
        Regex("\\bbharat\\b") to "IN",
        Regex("\\bgujarat\\b") to "IN",
        Regex("\\bmaharashtra\\b") to "IN",
        Regex("\\bkarnataka\\b") to "IN",
        Regex("\\btamil\\s+nadu\\b") to "IN",
        Regex("\\buttar\\s+pradesh\\b") to "IN",
        Regex("\\bmadhya\\s+pradesh\\b") to "IN",
        Regex("\\brajasthan\\b") to "IN",
        Regex("\\bwest\\s+bengal\\b") to "IN",
        Regex("\\bandhra\\s+pradesh\\b") to "IN",
        Regex("\\btelangana\\b") to "IN",
        Regex("\\bkerala\\b") to "IN",
        Regex("\\bharyana\\b") to "IN",
        Regex("\\bbihar\\b") to "IN",
        Regex("\\bodisha\\b") to "IN",
        Regex("\\bassam\\b") to "IN",
        Regex("\\bjharkhand\\b") to "IN",
        Regex("\\bchhattisgarh\\b") to "IN",
        Regex("\\buttarakhand\\b") to "IN",
        Regex("\\bhimachal\\s+pradesh\\b") to "IN",
        Regex("\\bnew\\s+delhi\\b") to "IN",
        Regex("\\bmumbai\\b") to "IN",
        Regex("\\bbengaluru\\b") to "IN",
        Regex("\\bbangalore\\b") to "IN",
        Regex("\\bahmedabad\\b") to "IN",
        Regex("\\bsurat\\b") to "IN",
        Regex("\\bvadodara\\b") to "IN",
        Regex("\\brajkot\\b") to "IN",
        Regex("\\bchennai\\b") to "IN",
        Regex("\\bkolkata\\b") to "IN",
        Regex("\\bpune\\b") to "IN",
        Regex("\\bjaipur\\b") to "IN",
        // Other countries (explicit country names only)
        Regex("\\bunited\\s+states(?:\\s+of\\s+america)?\\b") to "US",
        Regex("\\bu\\.?s\\.?a\\.?\\b") to "US",
        Regex("\\bcanada\\b") to "CA",
        Regex("\\bunited\\s+kingdom\\b") to "GB",
        Regex("\\bgreat\\s+britain\\b") to "GB",
        Regex("\\bengland\\b") to "GB",
        Regex("\\bscotland\\b") to "GB",
        Regex("\\bwales\\b") to "GB",
        Regex("\\bu\\.?k\\.?\\b") to "GB",
        Regex("\\bunited\\s+arab\\s+emirates\\b") to "AE",
        Regex("\\bu\\.?a\\.?e\\.?\\b") to "AE",
        Regex("\\bdubai\\b") to "AE",
        Regex("\\babu\\s+dhabi\\b") to "AE",
        Regex("\\baustralia\\b") to "AU",
        Regex("\\bsingapore\\b") to "SG",
        Regex("\\bgermany\\b") to "DE",
        Regex("\\bfrance\\b") to "FR",
        Regex("\\bjapan\\b") to "JP",
        Regex("\\bnew\\s+zealand\\b") to "NZ",
        Regex("\\bsouth\\s+africa\\b") to "ZA",
        Regex("\\bsaudi\\s+arabia\\b") to "SA",
        Regex("\\bqatar\\b") to "QA",
        Regex("\\bkuwait\\b") to "KW",
        Regex("\\boman\\b") to "OM",
        Regex("\\bbahrain\\b") to "BH",
        Regex("\\bmalaysia\\b") to "MY",
        Regex("\\bphilippines\\b") to "PH",
        Regex("\\bindonesia\\b") to "ID",
        Regex("\\bpakistan\\b") to "PK",
        Regex("\\bbangladesh\\b") to "BD",
        Regex("\\bsri\\s+lanka\\b") to "LK",
        Regex("\\bnepal\\b") to "NP",
        Regex("\\bbrazil\\b") to "BR",
        Regex("\\bmexico\\b") to "MX",
        Regex("\\bitaly\\b") to "IT",
        Regex("\\bspain\\b") to "ES",
        Regex("\\bnetherlands\\b") to "NL",
        Regex("\\bswitzerland\\b") to "CH",
        Regex("\\bsweden\\b") to "SE",
        Regex("\\bnorway\\b") to "NO",
        Regex("\\bireland\\b") to "IE",
        Regex("\\bsouth\\s+korea\\b") to "KR"
    )

    /**
     * Resolves a confirmed country calling code strictly from explicit contact/call metadata.
     * Returns [CountryResolution.Ambiguous] if metadata references conflicting countries, or
     * [CountryResolution.Missing] if no reliable country information is present.
     */
    fun resolveConfirmedCountry(metadata: CountryMetadata?): CountryResolution {
        if (metadata == null) return CountryResolution.Missing

        val matchedIsos = linkedSetOf<String>()

        metadata.countryIso?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }?.let { rawIso ->
            val normalizedIso = if (rawIso == "UK") "GB" else rawIso
            if (countryRulesByIso.containsKey(normalizedIso)) {
                matchedIsos.add(normalizedIso)
            }
        }

        val textFields = listOfNotNull(
            metadata.locationLabel,
            metadata.address,
            metadata.callLogLocation
        )

        textFields.forEach { field ->
            val trimmed = field.trim()
            if (trimmed.isEmpty()) return@forEach

            // Check exact ISO code token (e.g., "IN", "US", "UK", "GB", "AE")
            val upper = trimmed.uppercase(Locale.US)
            if (upper.length == 2) {
                val normalizedIso = if (upper == "UK") "GB" else upper
                if (countryRulesByIso.containsKey(normalizedIso)) {
                    matchedIsos.add(normalizedIso)
                    return@forEach
                }
            }

            val lower = trimmed.lowercase(Locale.US)
            countryKeywordPairs.forEach { (regex, iso) ->
                if (regex.containsMatchIn(lower)) {
                    matchedIsos.add(iso)
                }
            }
        }

        return when {
            matchedIsos.isEmpty() -> CountryResolution.Missing
            matchedIsos.size > 1 -> CountryResolution.Ambiguous
            else -> {
                val iso = matchedIsos.first()
                val rule = countryRulesByIso[iso] ?: return CountryResolution.Missing
                CountryResolution.Confirmed(isoCode = rule.isoCode, callingCode = rule.callingCode)
            }
        }
    }

    /**
     * Validates and normalizes [rawNumber] for WhatsApp Click to Chat (`https://wa.me/<digits>`).
     *
     * Rules:
     * - Preserves existing `+91` and any other valid international prefix (`+` or `00`) without
     *   ever duplicating country codes.
     * - Never mutates any saved contact number.
     * - If [rawNumber] has no explicit prefix and [countryMetadata] confirms India (`IN`), valid
     *   10-digit Indian mobile numbers (`6..9` + 9 digits), 11-digit `0`-prefixed Indian mobiles,
     *   and 12-digit `91`-prefixed Indian mobiles normalize cleanly to `91XXXXXXXXXX`.
     * - For other confirmed countries in [countryMetadata], normalizes using that country's
     *   calling code without duplicating an existing calling code.
     * - If [userProvidedCountryCode] is supplied by the user, applies it safely without duplicating.
     * - Never guesses an unknown or ambiguous country code; returns [NumberValidationResult.MissingCountryCode]
     *   so the UI can ask the user to provide it.
     */
    fun validateInternationalNumber(
        rawNumber: String?,
        countryMetadata: CountryMetadata? = null,
        userProvidedCountryCode: String? = null
    ): NumberValidationResult {
        val cleaned = rawNumber
            .orEmpty()
            .replace(Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069]"), "")
            .trim()

        if (cleaned.isEmpty()) {
            return NumberValidationResult.InvalidNumber(
                "No valid phone number is available for WhatsApp."
            )
        }

        // Only allow digits, optional leading '+', and standard phone formatting separators.
        if (!cleaned.all { it.isDigit() || it == '+' || it.isWhitespace() || it == '-' || it == '(' || it == ')' || it == '.' }) {
            return NumberValidationResult.InvalidNumber(
                "This phone number is not valid for WhatsApp."
            )
        }

        // Reject '+' anywhere other than index 0.
        val plusIndex = cleaned.indexOf('+')
        if (plusIndex > 0 || (plusIndex == 0 && cleaned.indexOf('+', startIndex = 1) >= 0)) {
            return NumberValidationResult.InvalidNumber(
                "This phone number is not valid for WhatsApp."
            )
        }

        val allDigits = cleaned.filter { it.isDigit() }
        if (allDigits.isEmpty()) {
            return NumberValidationResult.InvalidNumber(
                "No valid phone number is available for WhatsApp."
            )
        }

        val hasExplicitPlusPrefix = cleaned.startsWith("+")
        val hasExplicit00Prefix = !hasExplicitPlusPrefix && allDigits.startsWith("00")

        // 1. Existing explicit international prefix (+ or 00) is always preserved as-is.
        if (hasExplicitPlusPrefix || hasExplicit00Prefix) {
            val internationalDigits = if (hasExplicit00Prefix) {
                allDigits.removePrefix("00")
            } else {
                allDigits
            }
            if (internationalDigits.length !in MIN_E164_DIGITS..MAX_E164_DIGITS ||
                internationalDigits.startsWith("0")
            ) {
                return NumberValidationResult.InvalidNumber(
                    "This phone number is not a valid international number for WhatsApp."
                )
            }
            return NumberValidationResult.Valid(e164Digits = internationalDigits)
        }

        // 2. If user explicitly provided a country code in response to a prompt, apply it safely.
        if (!userProvidedCountryCode.isNullOrBlank()) {
            val ccDigits = normalizeUserCountryCode(userProvidedCountryCode)
                ?: return NumberValidationResult.InvalidNumber(
                    "Enter a valid country code (for example, +91 or +1)."
                )
            return applyUserCountryCode(allDigits = allDigits, ccDigits = ccDigits)
        }

        // 3. No explicit prefix -> check reliable contact/call country metadata.
        return when (val country = resolveConfirmedCountry(countryMetadata)) {
            is CountryResolution.Confirmed -> {
                normalizeWithConfirmedCountry(allDigits = allDigits, country = country)
            }
            CountryResolution.Ambiguous -> {
                if (allDigits.length in 4..MAX_E164_DIGITS) {
                    NumberValidationResult.MissingCountryCode(
                        "Country information is ambiguous. Please enter a country code (for example, +91 or +1) to open WhatsApp."
                    )
                } else {
                    NumberValidationResult.InvalidNumber(
                        "This phone number is not valid for WhatsApp."
                    )
                }
            }
            CountryResolution.Missing -> {
                if (allDigits.length in 4..MAX_E164_DIGITS) {
                    NumberValidationResult.MissingCountryCode(
                        "Country code is missing. Please enter a country code (for example, +91 or +1) to open WhatsApp."
                    )
                } else {
                    NumberValidationResult.InvalidNumber(
                        "This phone number is not valid for WhatsApp."
                    )
                }
            }
        }
    }

    private fun normalizeUserCountryCode(rawCode: String): String? {
        val trimmed = rawCode.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.all { it.isDigit() || it == '+' || it.isWhitespace() || it == '-' }) return null
        val plusIdx = trimmed.indexOf('+')
        if (plusIdx > 0 || (plusIdx == 0 && trimmed.indexOf('+', 1) >= 0)) return null
        val digits = trimmed.filter { it.isDigit() }.let { d ->
            if (!trimmed.startsWith("+") && d.startsWith("00")) d.removePrefix("00") else d
        }
        if (digits.length !in 1..3 || digits.startsWith("0")) return null
        return digits
    }

    private fun applyUserCountryCode(allDigits: String, ccDigits: String): NumberValidationResult {
        if (allDigits.length < 4 || allDigits.length > MAX_E164_DIGITS) {
            return NumberValidationResult.InvalidNumber("This phone number is not valid for WhatsApp.")
        }

        // Special safe deduplication for India (+91)
        if (ccDigits == "91") {
            return normalizeIndianNumber(allDigits)
        }

        val withoutTrunkZero = if (allDigits.startsWith("0")) allDigits.drop(1) else allDigits
        val combined = if (
            allDigits.startsWith(ccDigits) &&
            allDigits.length >= ccDigits.length + 7 &&
            allDigits.length <= MAX_E164_DIGITS
        ) {
            allDigits
        } else {
            ccDigits + withoutTrunkZero
        }

        return if (combined.length in MIN_E164_DIGITS..MAX_E164_DIGITS && !combined.startsWith("0")) {
            NumberValidationResult.Valid(e164Digits = combined)
        } else {
            NumberValidationResult.InvalidNumber(
                "This phone number is not a valid international number for WhatsApp."
            )
        }
    }

    private fun normalizeWithConfirmedCountry(
        allDigits: String,
        country: CountryResolution.Confirmed
    ): NumberValidationResult {
        if (country.isoCode == "IN") {
            return normalizeIndianNumber(allDigits)
        }

        val rule = countryRulesByIso[country.isoCode]
            ?: return NumberValidationResult.MissingCountryCode(
                "Country code is missing. Please enter a country code (for example, +91 or +1) to open WhatsApp."
            )

        val cc = rule.callingCode
        // Avoid duplicating calling code if already present at the start with valid subscriber length
        if (allDigits.startsWith(cc)) {
            val subscriberLen = allDigits.length - cc.length
            if (subscriberLen in rule.minSubscriberDigits..rule.maxSubscriberDigits &&
                allDigits.length in MIN_E164_DIGITS..MAX_E164_DIGITS
            ) {
                return NumberValidationResult.Valid(e164Digits = allDigits)
            }
        }

        val localDigits = if (rule.usesLeadingZeroTrunk && allDigits.startsWith("0")) {
            allDigits.drop(1)
        } else {
            allDigits
        }

        if (localDigits.length in rule.minSubscriberDigits..rule.maxSubscriberDigits &&
            !localDigits.startsWith("0")
        ) {
            val combined = cc + localDigits
            if (combined.length in MIN_E164_DIGITS..MAX_E164_DIGITS) {
                return NumberValidationResult.Valid(e164Digits = combined)
            }
        }

        return if (allDigits.length in 4..MAX_E164_DIGITS) {
            NumberValidationResult.MissingCountryCode(
                "Could not confirm the full international format. Please enter a country code (for example, +${rule.callingCode}) to open WhatsApp."
            )
        } else {
            NumberValidationResult.InvalidNumber("This phone number is not valid for WhatsApp.")
        }
    }

    /**
     * Normalizes an Indian mobile number when India country metadata is confirmed:
     * - `9876543210` (10 digits starting with 6-9) -> `919876543210`
     * - `09876543210` (11 digits: trunk `0` + valid 10-digit Indian mobile) -> `919876543210`
     * - `919876543210` (12 digits: already starts with `91` + valid 10-digit Indian mobile) -> `919876543210` (never duplicated)
     */
    private fun normalizeIndianNumber(allDigits: String): NumberValidationResult {
        if (isValidIndianMobile10(allDigits)) {
            return NumberValidationResult.Valid(e164Digits = "91$allDigits")
        }
        if (allDigits.length == 11 && allDigits[0] == '0' && isValidIndianMobile10(allDigits.substring(1))) {
            return NumberValidationResult.Valid(e164Digits = "91${allDigits.substring(1)}")
        }
        if (allDigits.length == 12 && allDigits.startsWith("91") && isValidIndianMobile10(allDigits.substring(2))) {
            return NumberValidationResult.Valid(e164Digits = allDigits)
        }
        return if (allDigits.length in 4..MAX_E164_DIGITS) {
            NumberValidationResult.MissingCountryCode(
                "Country code is missing or this is not a standard 10-digit Indian mobile number. Please enter the country code to open WhatsApp."
            )
        } else {
            NumberValidationResult.InvalidNumber("This phone number is not valid for WhatsApp.")
        }
    }

    private fun isValidIndianMobile10(digits: String): Boolean {
        return digits.length == 10 && digits[0] in '6'..'9' && digits.all { it.isDigit() }
    }

    /**
     * Builds an official WhatsApp Click to Chat URI (`https://wa.me/<e164Digits>`).
     */
    fun buildClickToChatUri(e164Digits: String): Uri {
        return Uri.parse("https://wa.me/$e164Digits")
    }

    /**
     * Builds the Android ACTION_VIEW intent targeting `com.whatsapp` for the official Click to Chat URI.
     */
    fun buildWhatsAppChatIntent(e164Digits: String): Intent {
        return Intent(Intent.ACTION_VIEW, buildClickToChatUri(e164Digits)).apply {
            setPackage(WHATSAPP_PACKAGE_NAME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Checks whether WhatsApp (`com.whatsapp`) is installed and enabled on this device.
     * Requires `<package android:name="com.whatsapp" />` in `AndroidManifest.xml` `<queries>`
     * for reliable visibility on Android 11+ (API 30+).
     */
    fun isWhatsAppInstalled(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    WHATSAPP_PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(WHATSAPP_PACKAGE_NAME, 0)
            }
            packageInfo?.applicationInfo?.enabled != false
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Validates [rawNumber] (using optional [countryMetadata] or [userProvidedCountryCode]),
     * verifies WhatsApp installation and intent support (never silently falling back to a browser),
     * and opens the contact's WhatsApp conversation using `https://wa.me/<digits>`.
     */
    fun openWhatsAppChat(
        context: Context,
        rawNumber: String?,
        forVideoCall: Boolean = false,
        countryMetadata: CountryMetadata? = null,
        userProvidedCountryCode: String? = null
    ): LaunchResult {
        if (!isWhatsAppInstalled(context)) {
            return LaunchResult.NotInstalled(
                "WhatsApp is not installed on this device."
            )
        }

        val validDigits = when (
            val validation = validateInternationalNumber(
                rawNumber = rawNumber,
                countryMetadata = countryMetadata,
                userProvidedCountryCode = userProvidedCountryCode
            )
        ) {
            is NumberValidationResult.Valid -> validation.e164Digits
            is NumberValidationResult.MissingCountryCode -> {
                return LaunchResult.MissingCountryCode(validation.message)
            }
            is NumberValidationResult.InvalidNumber -> {
                return LaunchResult.InvalidNumber(validation.message)
            }
        }

        val intent = buildWhatsAppChatIntent(validDigits)
        val canResolve = try {
            intent.resolveActivity(context.packageManager) != null
        } catch (_: Exception) {
            false
        }

        if (!canResolve) {
            return LaunchResult.IntentUnsupported(
                "WhatsApp on this device does not support opening this chat link."
            )
        }

        return try {
            context.startActivity(intent)
            val msg = if (forVideoCall) {
                "Opened WhatsApp chat. Tap the Video Call button inside WhatsApp to start a video call."
            } else {
                "Opened WhatsApp chat."
            }
            LaunchResult.OpenedChat(uri = buildClickToChatUri(validDigits), message = msg)
        } catch (_: ActivityNotFoundException) {
            LaunchResult.IntentUnsupported(
                "WhatsApp could not open this conversation on this device."
            )
        } catch (_: SecurityException) {
            LaunchResult.IntentUnsupported(
                "Unable to launch WhatsApp from this screen."
            )
        } catch (_: Exception) {
            LaunchResult.IntentUnsupported(
                "Unable to open WhatsApp right now."
            )
        }
    }

    fun LaunchResult.userMessage(): String = when (this) {
        is LaunchResult.OpenedChat -> message
        is LaunchResult.NotInstalled -> message
        is LaunchResult.MissingCountryCode -> message
        is LaunchResult.InvalidNumber -> message
        is LaunchResult.IntentUnsupported -> message
    }
}
