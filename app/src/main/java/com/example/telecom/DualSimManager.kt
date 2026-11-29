package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.model.OutgoingSimPreference
import com.example.model.OutgoingSimPreferenceMode
import com.example.model.SimAccountInfo

/**
 * Result of resolving which SIM / PhoneAccountHandle should be used for an outgoing call.
 */
sealed class OutgoingSimResolution {
    /**
     * Place the call directly with [handle].
     * When [usedSystemDefault] is true and [handle] is null, Android Telecom applies the system default.
     */
    data class PlaceCallDirectly(
        val handle: PhoneAccountHandle?,
        val simInfo: SimAccountInfo?,
        val usedSystemDefault: Boolean = false
    ) : OutgoingSimResolution()

    /**
     * Present the SIM Selection Dialog so the user explicitly chooses which active SIM to use.
     */
    data class ShowSimPicker(
        val availableSims: List<SimAccountInfo>,
        val headerNotice: String? = null
    ) : OutgoingSimResolution()

    /**
     * The user's selected SIM is currently unavailable (disabled, removed, or no active SIM).
     * Never silently route through a different SIM without explicit user choice.
     */
    data class SelectedSimUnavailable(
        val unavailableLabel: String,
        val message: String,
        val availableSims: List<SimAccountInfo>,
        val fallbackMode: OutgoingSimPreferenceMode
    ) : OutgoingSimResolution()
}

/**
 * Centralized Dual SIM & Subscription manager for HET Dialer.
 *
 * Uses supported Android Telecom (`TelecomManager`) and Telephony (`SubscriptionManager`) APIs:
 * - Enumerates all call-capable `PhoneAccountHandle` entries without assuming slot 0 / SIM 1.
 * - Associates `SubscriptionInfo` entries via supported identifiers (`subscriptionId`, `iccId`,
 *   or `TelephonyManager.getSubscriptionId(handle)` on API 30+) — never guessing by list order or number.
 * - Persists outgoing SIM preference (`System Default`, `Ask Every Time`, `SIM 1`, `SIM 2`).
 * - Resolves incoming call and call history SIM labels strictly when reliably matched.
 */
object DualSimManager {

    const val PREFS_NAME = "color_dialer_prefs"
    const val KEY_DEFAULT_SIM_MODE = "default_sim_preference_mode"
    const val KEY_DEFAULT_SIM_ACCOUNT_ID = "default_sim_account_id"
    const val KEY_DEFAULT_SIM_SUBSCRIPTION_ID = "default_sim_subscription_id"

    private const val INVALID_SUB_ID = -1

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasReadPhoneStatePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasReadPhoneNumbersPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_NUMBERS
            ) == PackageManager.PERMISSION_GRANTED || hasReadPhoneStatePermission(context)
        } else {
            hasReadPhoneStatePermission(context)
        }
    }

    // -------------------------------------------------------------------------
    // 1. Active SIM & Call-Capable PhoneAccount Detection
    // -------------------------------------------------------------------------

    /**
     * Retrieves all active, call-capable SIM / PSTN phone accounts and enriches them with
     * matched [SubscriptionInfo] metadata (slot index, display name, carrier, eSIM flag, phone number).
     *
     * Handles single SIM, dual SIM, eSIM, disabled SIMs, missing SubscriptionInfo, and missing
     * permissions safely without crashing or assuming slot 0 is preferred.
     */
    @SuppressLint("MissingPermission")
    fun loadActiveSimAccounts(context: Context): List<SimAccountInfo> {
        if (!hasReadPhoneStatePermission(context)) {
            return emptyList()
        }

        val telecomManager = try {
            context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        } catch (_: Throwable) {
            null
        } ?: return emptyList()

        val callCapableHandles: List<PhoneAccountHandle> = try {
            telecomManager.callCapablePhoneAccounts.orEmpty()
        } catch (_: SecurityException) {
            return emptyList()
        } catch (_: Throwable) {
            return emptyList()
        }

        if (callCapableHandles.isEmpty()) {
            return emptyList()
        }

        val defaultOutgoingHandle: PhoneAccountHandle? = try {
            telecomManager.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        } catch (_: Throwable) {
            null
        }

        val subscriptionManager = try {
            context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        } catch (_: Throwable) {
            null
        }

        val activeSubscriptions: List<SubscriptionInfo> = try {
            subscriptionManager?.activeSubscriptionInfoList.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }

        val telephonyManager = try {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        } catch (_: Throwable) {
            null
        }

        val canReadPhoneNumbers = hasReadPhoneNumbersPermission(context)
        val result = mutableListOf<SimAccountInfo>()

        for (handle in callCapableHandles) {
            val account: PhoneAccount? = try {
                telecomManager.getPhoneAccount(handle)
            } catch (_: Throwable) {
                null
            }

            // Exclude third-party self-managed VoIP accounts that are not SIM/carrier subscriptions
            if (account != null && isNonSimSelfManagedAccount(account)) {
                continue
            }

            val matchedSub = matchSubscriptionForHandle(
                handle = handle,
                activeSubscriptions = activeSubscriptions,
                telephonyManager = telephonyManager
            )

            // 1-based slot index when known from SubscriptionInfo (0 means slot unknown — never guess)
            val resolvedSlotIndex = matchedSub?.simSlotIndex
                ?.takeIf { it >= 0 }
                ?.plus(1)
                ?: 0

            val isEmbedded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    matchedSub?.isEmbedded == true
                } catch (_: Throwable) {
                    false
                }
            } else {
                false
            }

            val subDisplayName = matchedSub?.displayName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val subCarrierName = matchedSub?.carrierName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val accountLabel = account?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val accountShortDesc = account?.shortDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }

            val fallbackLabel = when {
                resolvedSlotIndex > 0 && isEmbedded -> "SIM $resolvedSlotIndex (eSIM)"
                resolvedSlotIndex > 0 -> "SIM $resolvedSlotIndex"
                isEmbedded -> "eSIM"
                else -> "SIM"
            }

            val displayName = subDisplayName ?: accountLabel ?: subCarrierName ?: fallbackLabel
            val carrierName = subCarrierName ?: accountShortDesc ?: accountLabel ?: displayName

            val phoneNumber = if (canReadPhoneNumbers) {
                resolvePhoneNumberSafely(
                    subscriptionManager = subscriptionManager,
                    subscriptionInfo = matchedSub,
                    phoneAccount = account
                )
            } else {
                null
            }

            val capabilities = account?.capabilities ?: 0
            val isHd = (capabilities and PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION) != 0 ||
                (capabilities and PhoneAccount.CAPABILITY_CALL_PROVIDER) != 0

            val isSystemDefault = defaultOutgoingHandle != null &&
                handlesMatch(handle, defaultOutgoingHandle)

            result.add(
                SimAccountInfo(
                    handle = handle,
                    label = displayName,
                    slotIndex = resolvedSlotIndex,
                    carrierName = carrierName,
                    isHdCapable = isHd,
                    subscriptionId = matchedSub?.subscriptionId,
                    phoneNumber = phoneNumber,
                    isEmbedded = isEmbedded,
                    accountId = handle.id.orEmpty(),
                    componentNameFlat = handle.componentName.flattenToString(),
                    isSystemDefaultOutgoing = isSystemDefault
                )
            )
        }

        // Deterministic ordering: known slots (1, 2, ...) first, then unknown-slot accounts (e.g. eSIM without metadata)
        return result.sortedWith(
            compareBy<SimAccountInfo>(
                { if (it.slotIndex > 0) 0 else 1 },
                { it.slotIndex },
                { it.label.lowercase() },
                { it.accountId }
            )
        )
    }

    private fun isNonSimSelfManagedAccount(account: PhoneAccount): Boolean {
        val caps = account.capabilities
        val isSelfManaged = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (caps and PhoneAccount.CAPABILITY_SELF_MANAGED) != 0
        } else {
            false
        }
        val isSimSub = (caps and PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION) != 0
        return isSelfManaged && !isSimSub
    }

    /**
     * Associates a [PhoneAccountHandle] with its active [SubscriptionInfo] using supported
     * Android identifiers (`TelephonyManager.getSubscriptionId(handle)`, `subscriptionId`, `iccId`).
     * Never guesses based on list index or phone number.
     */
    private fun matchSubscriptionForHandle(
        handle: PhoneAccountHandle,
        activeSubscriptions: List<SubscriptionInfo>,
        telephonyManager: TelephonyManager?
    ): SubscriptionInfo? {
        if (activeSubscriptions.isEmpty()) return null

        // 1. Official Android 11+ TelephonyManager.getSubscriptionId(PhoneAccountHandle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && telephonyManager != null) {
            try {
                val resolvedSubId = telephonyManager.getSubscriptionId(handle)
                if (resolvedSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && resolvedSubId >= 0) {
                    activeSubscriptions.firstOrNull { it.subscriptionId == resolvedSubId }?.let { return it }
                }
            } catch (_: Throwable) {
            }
        }

        val handleId = handle.id?.trim().orEmpty()
        if (handleId.isEmpty()) return null

        // 2. Direct match on subscriptionId string (common AOSP/Telecom convention)
        val parsedSubId = handleId.toIntOrNull()
        if (parsedSubId != null) {
            activeSubscriptions.firstOrNull { it.subscriptionId == parsedSubId }?.let { return it }
        }

        // 3. Match on ICCID (exact or OEM-suffixed ICCID when non-blank and sufficiently specific)
        val normalizedHandleId = handleId.uppercase()
        for (sub in activeSubscriptions) {
            val iccId = try {
                sub.iccId?.trim().orEmpty()
            } catch (_: Throwable) {
                ""
            }
            if (iccId.length >= 6) {
                val upperIcc = iccId.uppercase()
                if (normalizedHandleId == upperIcc ||
                    normalizedHandleId.startsWith(upperIcc) ||
                    upperIcc.startsWith(normalizedHandleId)
                ) {
                    return sub
                }
            }
        }

        return null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun resolvePhoneNumberSafely(
        subscriptionManager: SubscriptionManager?,
        subscriptionInfo: SubscriptionInfo?,
        phoneAccount: PhoneAccount?
    ): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            subscriptionManager != null &&
            subscriptionInfo != null
        ) {
            try {
                val num = subscriptionManager.getPhoneNumber(subscriptionInfo.subscriptionId)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                if (num != null) return num
            } catch (_: Throwable) {
            }
        }

        try {
            val legacyNum = subscriptionInfo?.number?.trim()?.takeIf { it.isNotEmpty() }
            if (legacyNum != null) return legacyNum
        } catch (_: Throwable) {
        }

        return try {
            phoneAccount?.address?.schemeSpecificPart?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun handlesMatch(a: PhoneAccountHandle, b: PhoneAccountHandle): Boolean {
        return a == b || (a.id == b.id && a.componentName == b.componentName)
    }

    // -------------------------------------------------------------------------
    // 2. Persistent Default SIM Preference
    // -------------------------------------------------------------------------

    fun getOutgoingSimPreference(context: Context): OutgoingSimPreference {
        val sp = prefs(context)
        val rawMode = sp.getString(KEY_DEFAULT_SIM_MODE, OutgoingSimPreferenceMode.SYSTEM_DEFAULT.name)
            ?: OutgoingSimPreferenceMode.SYSTEM_DEFAULT.name
        val mode = try {
            OutgoingSimPreferenceMode.valueOf(rawMode)
        } catch (_: IllegalArgumentException) {
            OutgoingSimPreferenceMode.SYSTEM_DEFAULT
        }
        val accountId = sp.getString(KEY_DEFAULT_SIM_ACCOUNT_ID, null)?.takeIf { it.isNotBlank() }
        val subId = sp.getInt(KEY_DEFAULT_SIM_SUBSCRIPTION_ID, INVALID_SUB_ID)
            .takeIf { it >= 0 }
        return OutgoingSimPreference(
            mode = mode,
            preferredAccountId = accountId,
            preferredSubscriptionId = subId
        )
    }

    fun saveOutgoingSimPreference(
        context: Context,
        mode: OutgoingSimPreferenceMode,
        targetSim: SimAccountInfo? = null
    ): OutgoingSimPreference {
        val accountId = when (mode) {
            OutgoingSimPreferenceMode.SIM_1,
            OutgoingSimPreferenceMode.SIM_2 -> targetSim?.accountId?.takeIf { it.isNotBlank() }
            else -> null
        }
        val subId = when (mode) {
            OutgoingSimPreferenceMode.SIM_1,
            OutgoingSimPreferenceMode.SIM_2 -> targetSim?.subscriptionId
            else -> null
        }

        prefs(context).edit()
            .putString(KEY_DEFAULT_SIM_MODE, mode.name)
            .putString(KEY_DEFAULT_SIM_ACCOUNT_ID, accountId)
            .putInt(KEY_DEFAULT_SIM_SUBSCRIPTION_ID, subId ?: INVALID_SUB_ID)
            .apply()

        return OutgoingSimPreference(
            mode = mode,
            preferredAccountId = accountId,
            preferredSubscriptionId = subId
        )
    }

    /**
     * Resolves a slot-specific preference (`SIM_1` or `SIM_2`) against currently active SIM accounts.
     * Returns `null` if the selected SIM is no longer active or call-capable.
     */
    fun findPreferredSim(
        preference: OutgoingSimPreference,
        activeSims: List<SimAccountInfo>
    ): SimAccountInfo? {
        if (activeSims.isEmpty()) return null
        val targetSlot = when (preference.mode) {
            OutgoingSimPreferenceMode.SIM_1 -> 1
            OutgoingSimPreferenceMode.SIM_2 -> 2
            else -> return null
        }

        // 1. Exact match by persisted accountId or subscriptionId first (protects against slot shifts)
        if (!preference.preferredAccountId.isNullOrBlank()) {
            activeSims.firstOrNull { it.accountId == preference.preferredAccountId }?.let { return it }
        }
        if (preference.preferredSubscriptionId != null) {
            activeSims.firstOrNull { it.subscriptionId == preference.preferredSubscriptionId }?.let { return it }
        }

        // 2. If specific account/sub ID was recorded and is missing, also check if another SIM sits in the exact target slot
        //    ONLY when no specific account/sub ID was saved; if a saved SIM ID vanished, do NOT silently switch SIMs.
        if (preference.preferredAccountId.isNullOrBlank() && preference.preferredSubscriptionId == null) {
            activeSims.firstOrNull { it.slotIndex == targetSlot }?.let { return it }
        }

        return null
    }

    /**
     * Returns available `SimAccountInfo` for SIM slot 1 (1-based `slotIndex == 1`) if present.
     */
    fun findSimForSlot(activeSims: List<SimAccountInfo>, oneBasedSlot: Int): SimAccountInfo? {
        return activeSims.firstOrNull { it.slotIndex == oneBasedSlot }
    }

    /**
     * Human-readable summary of the active default SIM preference for Settings & Dialpad UI.
     */
    fun formatPreferenceSummary(
        preference: OutgoingSimPreference,
        activeSims: List<SimAccountInfo>
    ): String {
        return when (preference.mode) {
            OutgoingSimPreferenceMode.SYSTEM_DEFAULT -> {
                val sysDefault = activeSims.firstOrNull { it.isSystemDefaultOutgoing }
                if (sysDefault != null) {
                    "System Default (${sysDefault.shortBadgeLabel})"
                } else {
                    "System Default"
                }
            }
            OutgoingSimPreferenceMode.ASK_EVERY_TIME -> {
                if (activeSims.size >= 2) {
                    "Ask Every Time (${activeSims.size} SIMs active)"
                } else if (activeSims.size == 1) {
                    "Ask Every Time (1 SIM active)"
                } else {
                    "Ask Every Time"
                }
            }
            OutgoingSimPreferenceMode.SIM_1,
            OutgoingSimPreferenceMode.SIM_2 -> {
                val matched = findPreferredSim(preference, activeSims)
                if (matched != null) {
                    matched.shortBadgeLabel
                } else {
                    "${preference.mode.label} (Unavailable)"
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. Outgoing Call SIM Routing
    // -------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    fun resolveOutgoingCallRouting(
        context: Context,
        rawNumber: String,
        cachedSims: List<SimAccountInfo>? = null,
        preferenceOverride: OutgoingSimPreference? = null
    ): OutgoingSimResolution {
        val clean = rawNumber.trim()
        // Never interfere with emergency numbers — let CallStateManager launch emergency dialer immediately
        val isEmergency = try {
            clean.isNotEmpty() && PhoneNumberUtils.isEmergencyNumber(clean)
        } catch (_: Throwable) {
            false
        }
        if (isEmergency) {
            return OutgoingSimResolution.PlaceCallDirectly(
                handle = null,
                simInfo = null,
                usedSystemDefault = true
            )
        }

        val hasPhoneState = hasReadPhoneStatePermission(context)
        val activeSims = cachedSims ?: loadActiveSimAccounts(context)
        val preference = preferenceOverride ?: getOutgoingSimPreference(context)

        // If READ_PHONE_STATE is not granted, we cannot query active SIMs — defer cleanly to Android Telecom
        if (!hasPhoneState && activeSims.isEmpty()) {
            return OutgoingSimResolution.PlaceCallDirectly(
                handle = null,
                simInfo = null,
                usedSystemDefault = true
            )
        }

        // No call-capable SIM available on device
        if (activeSims.isEmpty()) {
            val unavailableLabel = when (preference.mode) {
                OutgoingSimPreferenceMode.SIM_1,
                OutgoingSimPreferenceMode.SIM_2 -> preference.mode.label
                else -> "SIM"
            }
            val msg = when (preference.mode) {
                OutgoingSimPreferenceMode.SIM_1,
                OutgoingSimPreferenceMode.SIM_2 ->
                    "${preference.mode.label} is unavailable. No active call-capable SIM was found."
                else ->
                    "No active call-capable SIM available on this device."
            }
            return OutgoingSimResolution.SelectedSimUnavailable(
                unavailableLabel = unavailableLabel,
                message = msg,
                availableSims = emptyList(),
                fallbackMode = OutgoingSimPreferenceMode.SYSTEM_DEFAULT
            )
        }

        return when (preference.mode) {
            OutgoingSimPreferenceMode.SYSTEM_DEFAULT -> {
                val systemDefaultSim = activeSims.firstOrNull { it.isSystemDefaultOutgoing }
                val explicitSystemDefaultHandle: PhoneAccountHandle? = systemDefaultSim?.handle ?: try {
                    val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    tm?.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
                } catch (_: Throwable) {
                    null
                }
                // Never guess slot 0: if Android has no explicit default handle, pass null so Telecom handles System Default
                OutgoingSimResolution.PlaceCallDirectly(
                    handle = explicitSystemDefaultHandle,
                    simInfo = systemDefaultSim,
                    usedSystemDefault = true
                )
            }

            OutgoingSimPreferenceMode.ASK_EVERY_TIME -> {
                if (activeSims.size >= 2) {
                    OutgoingSimResolution.ShowSimPicker(availableSims = activeSims)
                } else {
                    // Single usable SIM: do not show unnecessary picker dialog
                    val single = activeSims.first()
                    OutgoingSimResolution.PlaceCallDirectly(
                        handle = single.handle,
                        simInfo = single,
                        usedSystemDefault = false
                    )
                }
            }

            OutgoingSimPreferenceMode.SIM_1,
            OutgoingSimPreferenceMode.SIM_2 -> {
                val matched = findPreferredSim(preference, activeSims)
                if (matched != null) {
                    OutgoingSimResolution.PlaceCallDirectly(
                        handle = matched.handle,
                        simInfo = matched,
                        usedSystemDefault = false
                    )
                } else {
                    // Saved SIM is unavailable — NEVER silently route through another SIM!
                    val fallbackMode = if (activeSims.size >= 2) {
                        OutgoingSimPreferenceMode.ASK_EVERY_TIME
                    } else {
                        OutgoingSimPreferenceMode.SYSTEM_DEFAULT
                    }
                    OutgoingSimResolution.SelectedSimUnavailable(
                        unavailableLabel = preference.mode.label,
                        message = "${preference.mode.label} is currently unavailable. Choose an available SIM to place this call.",
                        availableSims = activeSims,
                        fallbackMode = fallbackMode
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. Reliable SIM Identification for Incoming Calls & Call History
    // -------------------------------------------------------------------------

    /**
     * Resolves a reliable SIM display label for an active/incoming [PhoneAccountHandle].
     * Returns `null` when the account handle is missing or cannot be reliably identified.
     * Never guesses from phone numbers or slot order.
     */
    @SuppressLint("MissingPermission")
    fun resolveCallSimLabel(
        context: Context,
        accountHandle: PhoneAccountHandle?,
        activeSims: List<SimAccountInfo>? = null
    ): String? {
        if (accountHandle == null) return null

        val sims = activeSims ?: loadActiveSimAccounts(context)
        sims.firstOrNull { handlesMatch(it.handle, accountHandle) }?.let { matched ->
            return matched.shortBadgeLabel
        }

        // If handle wasn't in active list (e.g., permission check or newly registered account),
        // inspect TelecomManager.getPhoneAccount directly without guessing slot indices.
        if (hasReadPhoneStatePermission(context)) {
            try {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                val account = tm?.getPhoneAccount(accountHandle)
                val label = account?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                if (label != null) {
                    return label
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    /**
     * Resolves a reliable SIM badge label for a CallLog entry using ONLY `PHONE_ACCOUNT_ID`
     * (and optional `PHONE_ACCOUNT_COMPONENT_NAME`) matched against active [SimAccountInfo].
     *
     * Returns `null` whenever `phoneAccountId` is absent or does not match a known active SIM.
     * Never guesses from phone numbers, call direction, or slot order.
     */
    fun resolveCallLogSimLabel(
        phoneAccountId: String?,
        phoneAccountComponentName: String?,
        activeSims: List<SimAccountInfo>
    ): String? {
        val cleanId = phoneAccountId?.trim().orEmpty()
        if (cleanId.isEmpty() || activeSims.isEmpty()) return null

        val cleanComp = phoneAccountComponentName?.trim().orEmpty()

        // 1. Strictest match: both componentName and accountId (or subscriptionId) match
        if (cleanComp.isNotEmpty()) {
            activeSims.firstOrNull { sim ->
                sim.componentNameFlat == cleanComp &&
                    (sim.accountId == cleanId || sim.subscriptionId?.toString() == cleanId)
            }?.let { return it.shortBadgeLabel }
        }

        // 2. Unique match by accountId or subscriptionId
        val matches = activeSims.filter { sim ->
            sim.accountId == cleanId || sim.subscriptionId?.toString() == cleanId
        }
        if (matches.size == 1) {
            return matches.first().shortBadgeLabel
        }

        return null
    }
}
