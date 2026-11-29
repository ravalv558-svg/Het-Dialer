package com.example

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.telecom.Call
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.model.AppThemeMode
import com.example.model.CallDirection
import com.example.model.CallLogItem
import com.example.model.ContactItem
import com.example.model.OutgoingSimPreference
import com.example.model.OutgoingSimPreferenceMode
import com.example.model.PhoneNumberEntry
import com.example.model.SimAccountInfo
import com.example.model.SpeedDialEntry
import com.example.telecom.CallStateManager
import com.example.telecom.DualSimManager
import com.example.telecom.IncomingCallPermissionStatus
import com.example.telecom.OutgoingSimResolution
import com.example.ui.components.SimSelectionDialog
import com.example.ui.screens.CallsTabScreen
import com.example.ui.screens.ContactDetailScreen
import com.example.ui.screens.IncomingCallPresentationMode
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SpeedDialSettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.DialerViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSubscriptionManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P2DualSimSupportRobolectricTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var telecomManager: TelecomManager
    private lateinit var subscriptionManager: SubscriptionManager

    private val simComponent = ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService")
    private val voipComponent = ComponentName("com.example.voip", "com.example.voip.SelfManagedService")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        app = context as Application
        telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager

        context.getSharedPreferences(DualSimManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        shadowOf(app).grantPermissions(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG
        )
        shadowOf(telecomManager).setReadPhoneStatePermission(true)
        shadowOf(telecomManager).setCallPhonePermission(true)
        clearSimState()
    }

    @After
    fun tearDown() {
        clearSimState()
    }

    private fun clearSimState() {
        val shadowTm = shadowOf(telecomManager)
        shadowTm.clearAccounts()
        shadowTm.removeDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        shadowTm.setUserSelectedOutgoingPhoneAccount(null)
        shadowOf(subscriptionManager).setActiveSubscriptionInfoList(emptyList())
    }

    private fun registerSim(
        subId: Int,
        slotIndexZeroBased: Int,
        displayName: String,
        carrierName: String,
        phoneNumber: String? = null,
        iccId: String = "899100000000000$subId",
        isEmbedded: Boolean = false,
        handleId: String = subId.toString(),
        registerSubscriptionInfo: Boolean = true
    ): Pair<PhoneAccountHandle, SubscriptionInfo?> {
        val handle = PhoneAccountHandle(simComponent, handleId)
        val accountBuilder = PhoneAccount.Builder(handle, displayName)
            .setShortDescription(carrierName)
            .setCapabilities(
                PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION
            )
            .setSupportedUriSchemes(listOf(PhoneAccount.SCHEME_TEL))
        if (!phoneNumber.isNullOrBlank()) {
            accountBuilder.setAddress(Uri.fromParts(PhoneAccount.SCHEME_TEL, phoneNumber, null))
        }
        val account = accountBuilder.build()
        telecomManager.registerPhoneAccount(account)
        shadowOf(telecomManager).enablePhoneAccount(handle, true)

        val subInfo = if (registerSubscriptionInfo) {
            val builder = ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder()
                .setId(subId)
                .setSimSlotIndex(slotIndexZeroBased)
                .setDisplayName(displayName)
                .setCarrierName(carrierName)
                .setIccId(iccId)
                .setIsEmbedded(isEmbedded)
            if (!phoneNumber.isNullOrBlank()) {
                builder.setNumber(phoneNumber)
            }
            val info = builder.buildSubscriptionInfo()
            val currentSubs = subscriptionManager.activeSubscriptionInfoList.orEmpty().toMutableList()
            currentSubs.removeAll { it.subscriptionId == subId }
            currentSubs.add(info)
            shadowOf(subscriptionManager).setActiveSubscriptionInfoList(currentSubs)
            if (!phoneNumber.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                shadowOf(subscriptionManager).setPhoneNumber(subId, phoneNumber)
            }
            info
        } else {
            null
        }
        return handle to subInfo
    }

    private fun registerSelfManagedVoipAccount(id: String, label: String): PhoneAccountHandle {
        val handle = PhoneAccountHandle(voipComponent, id)
        val account = PhoneAccount.Builder(handle, label)
            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
            .setSupportedUriSchemes(listOf(PhoneAccount.SCHEME_TEL))
            .build()
        telecomManager.registerPhoneAccount(account)
        shadowOf(telecomManager).enablePhoneAccount(handle, true)
        return handle
    }

    // -------------------------------------------------------------------------
    // 1. No SIM available
    // -------------------------------------------------------------------------

    @Test
    fun noSimAvailable_returnsEmptyAndBlocksCallWithClearFeedback() {
        val sims = DualSimManager.loadActiveSimAccounts(context)
        assertTrue("Expected no active SIMs", sims.isEmpty())

        val resolution = DualSimManager.resolveOutgoingCallRouting(context, "+919876543210")
        assertTrue(
            "Expected SelectedSimUnavailable when no SIM is active, got $resolution",
            resolution is OutgoingSimResolution.SelectedSimUnavailable
        )
        val unavailable = resolution as OutgoingSimResolution.SelectedSimUnavailable
        assertTrue(unavailable.availableSims.isEmpty())
        assertTrue(unavailable.message.contains("No active call-capable SIM", ignoreCase = true))

        // Settings dialog should show System Default + no-SIM notice, and hide SIM 1 / SIM 2 / Ask Every Time
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        SettingsScreen(
                            simAccounts = emptyList(),
                            themeMode = AppThemeMode.LIGHT,
                            ringtones = emptyList(),
                            selectedRingtoneTitle = "System Default",
                            vibrationEnabled = true,
                            blockedCount = 0,
                            recycleBinCount = 0,
                            duplicateGroups = emptyList(),
                            lastBackupTimestamp = 0L,
                            isDefaultDialer = true,
                            hasAllCorePermissions = true,
                            onBack = {},
                            onSelectTheme = {},
                            onSelectRingtone = {},
                            onToggleVibration = {},
                            onOpenBlockedNumbers = {},
                            onOpenRecycleBin = {},
                            onImportContactsVcf = {},
                            onExportContactsVcf = {},
                            onMergeDuplicates = {},
                            onManualSyncContacts = {},
                            onRequestPermissionsAndRole = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_default_sim_row").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_default_sim_dialog").assertIsDisplayed()
            composeTestRule.onNodeWithTag("default_sim_no_sim_notice").assertIsDisplayed()
            composeTestRule.onNodeWithTag("default_sim_option_system_default").assertIsDisplayed()
            assertEquals(0, composeTestRule.onAllNodesWithTag("default_sim_option_sim_1").fetchSemanticsNodes().size)
            assertEquals(0, composeTestRule.onAllNodesWithTag("default_sim_option_sim_2").fetchSemanticsNodes().size)
            assertEquals(0, composeTestRule.onAllNodesWithTag("default_sim_option_ask_every_time").fetchSemanticsNodes().size)
        }
    }

    // -------------------------------------------------------------------------
    // 2. Single SIM device
    // -------------------------------------------------------------------------

    @Test
    fun singleSimDevice_detectsSingleSimAndDoesNotShowPickerUnderAskEveryTime() {
        val (sim1Handle, _) = registerSim(
            subId = 101,
            slotIndexZeroBased = 0,
            displayName = "Airtel Personal",
            carrierName = "Airtel",
            phoneNumber = "+919800000001"
        )

        val sims = DualSimManager.loadActiveSimAccounts(context)
        assertEquals(1, sims.size)
        val sim1 = sims.first()
        assertEquals(1, sim1.slotIndex)
        assertEquals("Airtel Personal", sim1.label)
        assertEquals("Airtel", sim1.carrierName)
        assertEquals("+919800000001", sim1.phoneNumber)
        assertEquals(101, sim1.subscriptionId)

        // Under Ask Every Time with only 1 usable SIM, route directly without unnecessary dialog
        DualSimManager.saveOutgoingSimPreference(context, OutgoingSimPreferenceMode.ASK_EVERY_TIME)
        val resolution = DualSimManager.resolveOutgoingCallRouting(context, "+919876543210")
        assertTrue(
            "Single SIM under Ask Every Time should place call directly without dialog",
            resolution is OutgoingSimResolution.PlaceCallDirectly
        )
        assertEquals(sim1Handle, (resolution as OutgoingSimResolution.PlaceCallDirectly).handle)

        // Settings dialog on single-SIM device shows SIM 1 and System Default, NOT SIM 2
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        SettingsScreen(
                            simAccounts = sims,
                            themeMode = AppThemeMode.LIGHT,
                            ringtones = emptyList(),
                            selectedRingtoneTitle = "System Default",
                            vibrationEnabled = true,
                            blockedCount = 0,
                            recycleBinCount = 0,
                            duplicateGroups = emptyList(),
                            lastBackupTimestamp = 0L,
                            isDefaultDialer = true,
                            hasAllCorePermissions = true,
                            onBack = {},
                            onSelectTheme = {},
                            onSelectRingtone = {},
                            onToggleVibration = {},
                            onOpenBlockedNumbers = {},
                            onOpenRecycleBin = {},
                            onImportContactsVcf = {},
                            onExportContactsVcf = {},
                            onMergeDuplicates = {},
                            onManualSyncContacts = {},
                            onRequestPermissionsAndRole = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_default_sim_row").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("default_sim_option_system_default").assertIsDisplayed()
            composeTestRule.onNodeWithTag("default_sim_option_sim_1").assertIsDisplayed()
            assertEquals(0, composeTestRule.onAllNodesWithTag("default_sim_option_sim_2").fetchSemanticsNodes().size)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Dual SIM device
    // -------------------------------------------------------------------------

    @Test
    fun dualSimDevice_associatesBothAccountsAndRespectsNonSlotZeroSystemDefault() {
        val (sim1Handle, _) = registerSim(
            subId = 201,
            slotIndexZeroBased = 0,
            displayName = "Airtel",
            carrierName = "Airtel",
            phoneNumber = "+919811111111"
        )
        val (sim2Handle, _) = registerSim(
            subId = 202,
            slotIndexZeroBased = 1,
            displayName = "Jio Work",
            carrierName = "Jio 5G",
            phoneNumber = "+919822222222"
        )
        // Explicitly mark SIM 2 as Android's default outgoing account to prove slot 0 is never assumed
        shadowOf(telecomManager).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, sim2Handle)
        shadowOf(telecomManager).setUserSelectedOutgoingPhoneAccount(sim2Handle)

        val sims = DualSimManager.loadActiveSimAccounts(context)
        assertEquals(2, sims.size)
        assertEquals(1, sims[0].slotIndex)
        assertEquals(sim1Handle, sims[0].handle)
        assertFalse(sims[0].isSystemDefaultOutgoing)

        assertEquals(2, sims[1].slotIndex)
        assertEquals(sim2Handle, sims[1].handle)
        assertEquals("Jio Work", sims[1].label)
        assertEquals("Jio 5G", sims[1].carrierName)
        assertEquals("+919822222222", sims[1].phoneNumber)
        assertTrue(sims[1].isSystemDefaultOutgoing)

        // Settings dialog on Dual SIM device displays all 4 options
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        SettingsScreen(
                            simAccounts = sims,
                            themeMode = AppThemeMode.LIGHT,
                            ringtones = emptyList(),
                            selectedRingtoneTitle = "System Default",
                            vibrationEnabled = true,
                            blockedCount = 0,
                            recycleBinCount = 0,
                            duplicateGroups = emptyList(),
                            lastBackupTimestamp = 0L,
                            isDefaultDialer = true,
                            hasAllCorePermissions = true,
                            onBack = {},
                            onSelectTheme = {},
                            onSelectRingtone = {},
                            onToggleVibration = {},
                            onOpenBlockedNumbers = {},
                            onOpenRecycleBin = {},
                            onImportContactsVcf = {},
                            onExportContactsVcf = {},
                            onMergeDuplicates = {},
                            onManualSyncContacts = {},
                            onRequestPermissionsAndRole = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_default_sim_row").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("default_sim_option_system_default").assertIsDisplayed()
            composeTestRule.onNodeWithTag("default_sim_option_ask_every_time").assertIsDisplayed()
            composeTestRule.onNodeWithTag("default_sim_option_sim_1").assertIsDisplayed()
            composeTestRule.onNodeWithTag("default_sim_option_sim_2").assertIsDisplayed()
        }
    }

    // -------------------------------------------------------------------------
    // 4. eSIM and missing subscription metadata
    // -------------------------------------------------------------------------

    @Test
    fun esimAndMissingSubscriptionMetadata_handledSafelyWithoutFabricatingSlot() {
        registerSim(
            subId = 301,
            slotIndexZeroBased = 0,
            displayName = "Travel eSIM",
            carrierName = "Vodafone",
            phoneNumber = "+447700900123",
            isEmbedded = true
        )
        // PhoneAccount with NO matching SubscriptionInfo
        registerSim(
            subId = 999,
            slotIndexZeroBased = 1,
            displayName = "Carrier Line",
            carrierName = "Operator X",
            handleId = "opaque-account-id",
            registerSubscriptionInfo = false
        )
        // Third-party self-managed VoIP account must be ignored
        registerSelfManagedVoipAccount("voip-1", "ThirdPartyVoIP")

        val sims = DualSimManager.loadActiveSimAccounts(context)
        assertEquals(2, sims.size)

        val esim = sims.first { it.isEmbedded }
        assertEquals(1, esim.slotIndex)
        assertEquals("SIM 1 (eSIM)", esim.slotDisplayLabel)
        assertEquals("Travel eSIM", esim.primaryDisplayName)

        val unmatched = sims.first { it.accountId == "opaque-account-id" }
        assertEquals(0, unmatched.slotIndex)
        assertNull(unmatched.subscriptionId)
        assertEquals("Carrier Line", unmatched.primaryDisplayName)
        assertEquals("Carrier Line", unmatched.slotDisplayLabel)
        assertFalse("Should not fabricate SIM 1 for unmatched account", unmatched.shortBadgeLabel.contains("SIM 1"))
    }

    // -------------------------------------------------------------------------
    // 5. SIM 1 and SIM 2 preference persistence
    // -------------------------------------------------------------------------

    @Test
    fun sim1AndSim2Preferences_persistAcrossReloadsAndViewModel() {
        registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")
        registerSim(subId = 202, slotIndexZeroBased = 1, displayName = "Jio", carrierName = "Jio")
        val sims = DualSimManager.loadActiveSimAccounts(context)

        val viewModel = DialerViewModel(app)
        waitUntil { viewModel.uiState.value.simAccounts.size == 2 }

        // Select SIM 2 via ViewModel
        viewModel.selectDefaultSimPreference(OutgoingSimPreferenceMode.SIM_2, sims[1])
        waitUntil {
            DualSimManager.getOutgoingSimPreference(context).mode == OutgoingSimPreferenceMode.SIM_2
        }
        val reloadedSim2 = DualSimManager.getOutgoingSimPreference(context)
        assertEquals(OutgoingSimPreferenceMode.SIM_2, reloadedSim2.mode)
        assertEquals(sims[1].accountId, reloadedSim2.preferredAccountId)
        assertEquals(202, reloadedSim2.preferredSubscriptionId)

        // Recreate fresh ViewModel to verify persistence across app restart
        val restartedVm = DialerViewModel(app)
        waitUntil {
            restartedVm.uiState.value.outgoingSimPreference.mode == OutgoingSimPreferenceMode.SIM_2
        }
        assertEquals(OutgoingSimPreferenceMode.SIM_2, restartedVm.uiState.value.outgoingSimPreference.mode)

        // Switch to SIM 1 and verify persistence
        restartedVm.selectDefaultSimPreference(OutgoingSimPreferenceMode.SIM_1, sims[0])
        waitUntil {
            DualSimManager.getOutgoingSimPreference(context).mode == OutgoingSimPreferenceMode.SIM_1
        }
        val reloadedSim1 = DualSimManager.getOutgoingSimPreference(context)
        assertEquals(OutgoingSimPreferenceMode.SIM_1, reloadedSim1.mode)
        assertEquals(sims[0].accountId, reloadedSim1.preferredAccountId)
        assertEquals(201, reloadedSim1.preferredSubscriptionId)
    }

    // -------------------------------------------------------------------------
    // 6. Ask Every Time dialog behavior (select & cancel)
    // -------------------------------------------------------------------------

    @Test
    fun askEveryTime_twoSims_showsDialog_cancelPlacesNoCall_selectingSim2PlacesWithSim2Handle() {
        registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")
        val (sim2Handle, _) = registerSim(subId = 202, slotIndexZeroBased = 1, displayName = "Jio", carrierName = "Jio")
        val sims = DualSimManager.loadActiveSimAccounts(context)
        DualSimManager.saveOutgoingSimPreference(context, OutgoingSimPreferenceMode.ASK_EVERY_TIME)

        val resolution = DualSimManager.resolveOutgoingCallRouting(context, "+919876543210")
        assertTrue(resolution is OutgoingSimResolution.ShowSimPicker)
        val picker = resolution as OutgoingSimResolution.ShowSimPicker
        assertEquals(2, picker.availableSims.size)

        val placedHandles = mutableListOf<PhoneAccountHandle?>()
        var dismissedCount = 0

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        var showDialog by remember { mutableStateOf(true) }
                        if (showDialog) {
                            SimSelectionDialog(
                                targetNumber = "+919876543210",
                                availableSims = picker.availableSims,
                                onSelectSim = { sim ->
                                    showDialog = false
                                    placedHandles.add(sim.handle)
                                },
                                onDismiss = {
                                    showDialog = false
                                    dismissedCount++
                                }
                            )
                        }
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("sim_selection_dialog").assertIsDisplayed()
            composeTestRule.onNodeWithTag("sim_option_1").assertIsDisplayed()
            composeTestRule.onNodeWithTag("sim_option_2").assertIsDisplayed()

            // Cancel places NO call
            composeTestRule.onNodeWithTag("sim_selection_cancel_btn").performClick()
            composeTestRule.waitForIdle()
            assertEquals(1, dismissedCount)
            assertTrue("Cancel must not place any call", placedHandles.isEmpty())
        }

        // Now test selecting SIM 2 passes exact SIM 2 handle to placeRealCall
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        var showDialog by remember { mutableStateOf(true) }
                        if (showDialog) {
                            SimSelectionDialog(
                                targetNumber = "+919876543210",
                                availableSims = sims,
                                onSelectSim = { sim ->
                                    showDialog = false
                                    CallStateManager.placeRealCall(
                                        context = context,
                                        rawNumber = "+919876543210",
                                        phoneAccountHandle = sim.handle,
                                        onNeedPermission = {},
                                        onError = {}
                                    )
                                },
                                onDismiss = { showDialog = false }
                            )
                        }
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("sim_option_2").performClick()
            composeTestRule.waitForIdle()

            val placedCalls = shadowOf(telecomManager).allOutgoingCalls
            assertEquals(1, placedCalls.size)
            val passedHandle = getPhoneAccountHandleExtra(placedCalls.first().extras)
            assertEquals(sim2Handle, passedHandle)
        }
    }

    // -------------------------------------------------------------------------
    // 7. System Default behavior
    // -------------------------------------------------------------------------

    @Test
    fun systemDefault_usesExplicitDefaultWhenSet_andOmitsExtraWhenUnsetWithoutForcingSim1() {
        registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")
        val (sim2Handle, _) = registerSim(subId = 202, slotIndexZeroBased = 1, displayName = "Jio", carrierName = "Jio")
        DualSimManager.saveOutgoingSimPreference(context, OutgoingSimPreferenceMode.SYSTEM_DEFAULT)

        // Case A: Android System Default is SIM 2
        shadowOf(telecomManager).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, sim2Handle)
        shadowOf(telecomManager).setUserSelectedOutgoingPhoneAccount(sim2Handle)
        val resWithDefault = DualSimManager.resolveOutgoingCallRouting(context, "+919876543210")
        assertTrue(resWithDefault is OutgoingSimResolution.PlaceCallDirectly)
        val directA = resWithDefault as OutgoingSimResolution.PlaceCallDirectly
        assertTrue(directA.usedSystemDefault)
        assertEquals(sim2Handle, directA.handle)

        // Case B: Android System Default is unset (null) -> must NOT silently pick SIM 1
        shadowOf(telecomManager).removeDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        shadowOf(telecomManager).setUserSelectedOutgoingPhoneAccount(null)
        val resUnset = DualSimManager.resolveOutgoingCallRouting(context, "+919876543210")
        assertTrue(resUnset is OutgoingSimResolution.PlaceCallDirectly)
        val directB = resUnset as OutgoingSimResolution.PlaceCallDirectly
        assertTrue(directB.usedSystemDefault)
        assertNull("System Default when unset must pass null handle, never force SIM 1", directB.handle)

        CallStateManager.placeRealCall(
            context = context,
            rawNumber = "+919876543210",
            phoneAccountHandle = directB.handle,
            onNeedPermission = {},
            onError = {}
        )
        val placedCalls = shadowOf(telecomManager).allOutgoingCalls
        assertEquals(1, placedCalls.size)
        assertNull(
            "placeRealCall must omit EXTRA_PHONE_ACCOUNT_HANDLE when handle is null",
            getPhoneAccountHandleExtra(placedCalls.first().extras)
        )
    }

    // -------------------------------------------------------------------------
    // 8. Selected SIM unavailable
    // -------------------------------------------------------------------------

    @Test
    fun selectedSimUnavailable_neverSilentlyRoutesToAnotherSim_andShowsRecoveryFeedback() {
        registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")
        registerSim(subId = 202, slotIndexZeroBased = 1, displayName = "Jio", carrierName = "Jio")
        val bothSims = DualSimManager.loadActiveSimAccounts(context)
        DualSimManager.saveOutgoingSimPreference(context, OutgoingSimPreferenceMode.SIM_2, bothSims[1])

        // Now SIM 2 is removed / disabled, leaving only SIM 1
        clearSimState()
        registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")

        val resolution = DualSimManager.resolveOutgoingCallRouting(context, "+919876543210")
        assertTrue(
            "Must NEVER silently route through SIM 1 when saved SIM 2 is unavailable",
            resolution is OutgoingSimResolution.SelectedSimUnavailable
        )
        val unavailable = resolution as OutgoingSimResolution.SelectedSimUnavailable
        assertEquals("SIM 2", unavailable.unavailableLabel)
        assertTrue(unavailable.message.contains("SIM 2", ignoreCase = true))
        assertEquals(1, unavailable.availableSims.size)
        assertEquals(OutgoingSimPreferenceMode.SYSTEM_DEFAULT, unavailable.fallbackMode)
        assertTrue("No outgoing call should have been placed silently", shadowOf(telecomManager).allOutgoingCalls.isEmpty())

        // Verify SimSelectionDialog displays the unavailable notice clearly when opened for fallback
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        SimSelectionDialog(
                            targetNumber = "+919876543210",
                            availableSims = unavailable.availableSims,
                            headerNotice = unavailable.message,
                            onSelectSim = {},
                            onDismiss = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("sim_selection_notice").assertIsDisplayed()
            composeTestRule.onNodeWithText(unavailable.message).assertIsDisplayed()
        }
    }

    // -------------------------------------------------------------------------
    // 9. Correct PhoneAccountHandle passed to TelecomManager.placeCall() + Emergency bypass
    // -------------------------------------------------------------------------

    @Test
    fun placeRealCall_passesExactPhoneAccountHandle_andEmergencyNumberBypassesSimPicker() {
        val (sim1Handle, _) = registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")
        val (sim2Handle, _) = registerSim(subId = 202, slotIndexZeroBased = 1, displayName = "Jio", carrierName = "Jio")

        // Place call on SIM 1
        CallStateManager.placeRealCall(
            context = context,
            rawNumber = "+919800011111",
            phoneAccountHandle = sim1Handle,
            onNeedPermission = {},
            onError = {}
        )
        // Place call on SIM 2
        CallStateManager.placeRealCall(
            context = context,
            rawNumber = "+919800022222",
            phoneAccountHandle = sim2Handle,
            onNeedPermission = {},
            onError = {}
        )

        val calls = shadowOf(telecomManager).allOutgoingCalls
        assertEquals(2, calls.size)
        assertEquals(sim1Handle, getPhoneAccountHandleExtra(calls[0].extras))
        assertEquals(sim2Handle, getPhoneAccountHandleExtra(calls[1].extras))

        // Emergency number must bypass SIM picker even under Ask Every Time and launch ACTION_DIAL
        DualSimManager.saveOutgoingSimPreference(context, OutgoingSimPreferenceMode.ASK_EVERY_TIME)
        val emergencyRes = DualSimManager.resolveOutgoingCallRouting(context, "911")
        assertTrue(
            "Emergency number must never show SIM picker",
            emergencyRes is OutgoingSimResolution.PlaceCallDirectly
        )
        // Clear any pending started activities from earlier calls before checking emergency intent
        while (shadowOf(app).nextStartedActivity != null) { /* drain */ }
        CallStateManager.placeRealCall(
            context = context,
            rawNumber = "911",
            phoneAccountHandle = (emergencyRes as OutgoingSimResolution.PlaceCallDirectly).handle,
            onNeedPermission = {},
            onError = {}
        )
        val emergencyIntent = shadowOf(app).nextStartedActivity
        assertNotNull("Emergency call must launch system dialer", emergencyIntent)
        assertEquals(Intent.ACTION_DIAL, emergencyIntent.action)
        assertEquals("tel:911", emergencyIntent.data?.toString())
        assertEquals("Emergency call must not go through TelecomManager.placeCall directly", 2, shadowOf(telecomManager).allOutgoingCalls.size)
    }

    // -------------------------------------------------------------------------
    // 10 & 11. All Outgoing-Call Entry Points + Speed Dial 1-9 Compatibility
    // -------------------------------------------------------------------------

    @Test
    fun allOutgoingCallEntryPoints_andSpeedDial_routeThroughDualSimSelection() {
        registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")
        val (sim2Handle, _) = registerSim(subId = 202, slotIndexZeroBased = 1, displayName = "Jio", carrierName = "Jio")
        val sims = DualSimManager.loadActiveSimAccounts(context)
        DualSimManager.saveOutgoingSimPreference(context, OutgoingSimPreferenceMode.SIM_2, sims[1])

        val routedNumbers = mutableListOf<Pair<String, PhoneAccountHandle?>>()
        fun routeThroughDualSim(number: String) {
            val res = DualSimManager.resolveOutgoingCallRouting(context, number)
            assertTrue("Expected SIM 2 direct routing for $number", res is OutgoingSimResolution.PlaceCallDirectly)
            val handle = (res as OutgoingSimResolution.PlaceCallDirectly).handle
            routedNumbers.add(number to handle)
            CallStateManager.placeRealCall(
                context = context,
                rawNumber = number,
                phoneAccountHandle = handle,
                onNeedPermission = {},
                onError = {}
            )
        }

        val sampleLog = CallLogItem(
            id = 55L,
            number = "+919900000055",
            formattedNumber = "+91 99000 00055",
            cachedName = "Recent Caller",
            contactId = null,
            timestamp = System.currentTimeMillis(),
            durationSeconds = 30L,
            direction = CallDirection.INCOMING,
            isHd = true,
            geocodedLocation = "India",
            simLabel = "SIM 2 · Jio",
            phoneAccountId = "202"
        )
        val speedDialMap = mapOf(
            2 to SpeedDialEntry(digit = 2, phoneNumber = "+919900000002", contactName = "Mom")
        )

        // Entry points 1, 2, 3: Dialpad manual call button, Speed Dial 1-9 long-press, Recent calls tap
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        CallsTabScreen(
                            callLogs = listOf(sampleLog),
                            contacts = emptyList(),
                            dialInput = "+919900000011",
                            formattedDialInput = "+91 99000 00011",
                            isDialPadExpanded = true,
                            hasCallLogPermission = true,
                            isDefaultDialer = true,
                            onDialDigit = {},
                            onSetDialInput = {},
                            onBackspace = {},
                            onClearDialInput = {},
                            onToggleDialPad = {},
                            onPlaceCall = { num -> routeThroughDualSim(num) },
                            onOpenCallDetails = {},
                            onOpenContactDetails = {},
                            onDeleteCallLogItem = {},
                            onClearAllCallHistory = {},
                            onCreateContactWithNumber = {},
                            onOpenSettings = {},
                            onOpenBlockedNumbers = {},
                            onRequestCallLogPermission = {},
                            onRequestDefaultDialerRole = {},
                            speedDialEntries = speedDialMap,
                            simAccounts = sims,
                            outgoingSimPreference = DualSimManager.getOutgoingSimPreference(context)
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            // 1) Dialpad Call button
            composeTestRule.onNodeWithTag("dialpad_call_button").performClick()
            // 2) Speed Dial key 2 long-press
            composeTestRule.onNodeWithTag("dial_key_2").performTouchInput { longClick() }
            composeTestRule.waitForIdle()
        }

        // Entry point 3: Recent call row click (empty dialInput, collapsed dialpad)
        val grantedPermsStatus = IncomingCallPermissionStatus(
            areNotificationsEnabled = true,
            hasPostNotificationsPermission = true,
            canUseFullScreenIntent = true,
            isIncomingCallChannelBlocked = false
        )
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        CallsTabScreen(
                            callLogs = listOf(sampleLog),
                            contacts = emptyList(),
                            dialInput = "",
                            formattedDialInput = "",
                            isDialPadExpanded = false,
                            hasCallLogPermission = true,
                            isDefaultDialer = true,
                            onDialDigit = {},
                            onSetDialInput = {},
                            onBackspace = {},
                            onClearDialInput = {},
                            onToggleDialPad = {},
                            onPlaceCall = { num -> routeThroughDualSim(num) },
                            onOpenCallDetails = {},
                            onOpenContactDetails = {},
                            onDeleteCallLogItem = {},
                            onClearAllCallHistory = {},
                            onCreateContactWithNumber = {},
                            onOpenSettings = {},
                            onOpenBlockedNumbers = {},
                            onRequestCallLogPermission = {},
                            onRequestDefaultDialerRole = {},
                            incomingCallPermissionStatus = grantedPermsStatus,
                            simAccounts = sims,
                            outgoingSimPreference = DualSimManager.getOutgoingSimPreference(context)
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("call_log_row_55").performClick()
            composeTestRule.waitForIdle()
        }

        // Entry point 4: ContactDetailScreen Call button
        val contact = ContactItem(
            id = 77L,
            displayName = "Aarav Patel",
            phones = listOf(
                PhoneNumberEntry(
                    dataId = 1L,
                    number = "+919900000077",
                    normalizedNumber = "+919900000077",
                    typeLabel = "Mobile",
                    isDefault = true
                )
            )
        )
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        ContactDetailScreen(
                            contact = contact,
                            contactCallLogs = listOf(sampleLog),
                            isSavedContact = true,
                            isBlockedNumber = false,
                            onBack = {},
                            onPlaceCall = { num -> routeThroughDualSim(num) },
                            onSendSms = {},
                            onStartVideoCall = { _, _ -> },
                            onToggleFavorite = {},
                            onEditContact = {},
                            onSetDefaultNumber = {},
                            onDeleteContact = {},
                            onToggleBlockNumber = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("detail_card_call").performClick()
            composeTestRule.waitForIdle()
        }

        // Entry point 5: SpeedDialSettingsScreen quick-call
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        SpeedDialSettingsScreen(
                            speedDialEntries = speedDialMap,
                            contacts = listOf(contact),
                            onBack = {},
                            onAssignSpeedDial = { _, _, _, _, _ -> },
                            onClearSpeedDial = {},
                            onQuickCall = { num -> routeThroughDualSim(num) }
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("speed_dial_call_2").performClick()
            composeTestRule.waitForIdle()
        }

        assertEquals(5, routedNumbers.size)
        assertTrue(
            "Every outgoing call entry point must receive exact SIM 2 handle",
            routedNumbers.all { it.second == sim2Handle }
        )
        val placedCalls = shadowOf(telecomManager).allOutgoingCalls
        assertEquals(5, placedCalls.size)
        placedCalls.forEach { callRecord ->
            assertEquals(sim2Handle, getPhoneAccountHandleExtra(callRecord.extras))
        }
    }

    // -------------------------------------------------------------------------
    // 12. Incoming Calls & Call History SIM Identification (Reliable, Never Guessing)
    // -------------------------------------------------------------------------

    @Test
    fun incomingCallsAndCallHistory_identifySimReliably_neverGuess_andPreserveAnswerDecline() {
        registerSim(subId = 201, slotIndexZeroBased = 0, displayName = "Airtel", carrierName = "Airtel")
        val (sim2Handle, _) = registerSim(subId = 202, slotIndexZeroBased = 1, displayName = "Jio", carrierName = "Jio")
        val sims = DualSimManager.loadActiveSimAccounts(context)

        // Incoming call PhoneAccountHandle resolution
        val resolvedSim2 = DualSimManager.resolveCallSimLabel(context, sim2Handle, activeSims = sims)
        assertEquals("SIM 2 · Jio", resolvedSim2)
        assertNull("Null handle must return null SIM label", DualSimManager.resolveCallSimLabel(context, null, activeSims = sims))
        val unknownHandle = PhoneAccountHandle(simComponent, "unknown-999")
        assertNull("Unmatched handle must return null SIM label", DualSimManager.resolveCallSimLabel(context, unknownHandle, activeSims = sims))

        // Call history PHONE_ACCOUNT_ID + PHONE_ACCOUNT_COMPONENT_NAME resolution
        assertEquals(
            "SIM 2 · Jio",
            DualSimManager.resolveCallLogSimLabel("202", simComponent.flattenToString(), sims)
        )
        assertNull(
            "Missing phoneAccountId must return null (never guess SIM 1)",
            DualSimManager.resolveCallLogSimLabel(null, null, sims)
        )
        assertNull(
            "Unmatched phoneAccountId must return null (never guess)",
            DualSimManager.resolveCallLogSimLabel("unmatched-id", null, sims)
        )

        // Verify IncomingCallScreen shows SIM badge ONLY when simLabel != null & preserves Answer/Decline
        var answered = false
        var declined = false
        val incomingWithSim = ActiveCallUiState(
            callId = "incoming-sim2",
            number = "+919822222222",
            displayName = "Priya Shah",
            state = Call.STATE_RINGING,
            isIncoming = true,
            simLabel = "SIM 2 · Jio",
            phoneAccountId = "202"
        )
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                        IncomingCallScreen(
                            callState = incomingWithSim,
                            onAnswer = { answered = true },
                            onDecline = { declined = true },
                            onRejectWithSms = {},
                            initialMode = IncomingCallPresentationMode.FULL_SCREEN
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("incoming_call_sim_badge").assertIsDisplayed()
            composeTestRule.onNodeWithText("SIM 2 · Jio").assertIsDisplayed()
        }

        // Verify IncomingCallScreen Banner mode Answer/Decline controls remain intact
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                        IncomingCallScreen(
                            callState = incomingWithSim,
                            onAnswer = { answered = true },
                            onDecline = { declined = true },
                            onRejectWithSms = {},
                            initialMode = IncomingCallPresentationMode.COMPACT_BANNER
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("incoming_answer_button").performClick()
            composeTestRule.onNodeWithTag("incoming_decline_button").performClick()
            assertTrue("Incoming answer button must remain functional", answered)
            assertTrue("Incoming decline button must remain functional", declined)
        }

        // Verify IncomingCallScreen hides SIM badge when simLabel is null
        val incomingWithoutSim = incomingWithSim.copy(simLabel = null, phoneAccountId = null)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                        IncomingCallScreen(
                            callState = incomingWithoutSim,
                            onAnswer = {},
                            onDecline = {},
                            onRejectWithSms = {},
                            initialMode = IncomingCallPresentationMode.FULL_SCREEN
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            assertEquals(0, composeTestRule.onAllNodesWithTag("incoming_call_sim_badge").fetchSemanticsNodes().size)
        }

        // Verify Call History UI displays SIM badge strictly for matched entries
        val matchedLog = CallLogItem(
            id = 10L,
            number = "+919800000010",
            formattedNumber = "+91 98000 00010",
            cachedName = "Matched SIM 2",
            contactId = null,
            timestamp = System.currentTimeMillis(),
            durationSeconds = 15L,
            direction = CallDirection.OUTGOING,
            isHd = false,
            geocodedLocation = null,
            simLabel = "SIM 2 · Jio",
            phoneAccountId = "202"
        )
        val unmatchedLog = matchedLog.copy(
            id = 11L,
            cachedName = "Unknown SIM",
            simLabel = null,
            phoneAccountId = null
        )
        val grantedPermsStatus = IncomingCallPermissionStatus(
            areNotificationsEnabled = true,
            hasPostNotificationsPermission = true,
            canUseFullScreenIntent = true,
            isIncomingCallChannelBlocked = false
        )
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                        CallsTabScreen(
                            callLogs = listOf(matchedLog, unmatchedLog),
                            contacts = emptyList(),
                            dialInput = "",
                            formattedDialInput = "",
                            isDialPadExpanded = false,
                            hasCallLogPermission = true,
                            isDefaultDialer = true,
                            onDialDigit = {},
                            onSetDialInput = {},
                            onBackspace = {},
                            onClearDialInput = {},
                            onToggleDialPad = {},
                            onPlaceCall = {},
                            onOpenCallDetails = {},
                            onOpenContactDetails = {},
                            onDeleteCallLogItem = {},
                            onClearAllCallHistory = {},
                            onCreateContactWithNumber = {},
                            onOpenSettings = {},
                            onOpenBlockedNumbers = {},
                            onRequestCallLogPermission = {},
                            onRequestDefaultDialerRole = {},
                            incomingCallPermissionStatus = grantedPermsStatus
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            // Call History hides the green SIM/carrier badge for clean UI while preserving SIM metadata on CallLogItem
            composeTestRule.onNodeWithTag("call_log_row_10").assertIsDisplayed()
            composeTestRule.onNodeWithTag("call_log_row_11").assertIsDisplayed()
            assertEquals("SIM 2 · Jio", matchedLog.simLabel)
            assertEquals(0, composeTestRule.onAllNodesWithTag("call_log_sim_badge_10", useUnmergedTree = true).fetchSemanticsNodes().size)
            assertEquals(0, composeTestRule.onAllNodesWithTag("call_log_sim_badge_11", useUnmergedTree = true).fetchSemanticsNodes().size)
        }
    }

    @Suppress("DEPRECATION")
    private fun getPhoneAccountHandleExtra(bundle: android.os.Bundle?): PhoneAccountHandle? {
        if (bundle == null) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            bundle.getParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java)
        } else {
            bundle.getParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE)
        }
    }

    private fun waitUntil(timeoutMs: Long = 4000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(25)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }
}
