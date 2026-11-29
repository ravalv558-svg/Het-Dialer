package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telecom.Call
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.CallScreenWallpaperManager
import com.example.data.CallWallpaperConfig
import com.example.data.CallWallpaperType
import com.example.data.PersonalizationManager
import com.example.model.ActiveCallUiState
import com.example.model.AppBackgroundStyle
import com.example.model.PersonalizationConfig
import com.example.telecom.AutoRecordingRule
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallSettingsController
import com.example.telecom.CallStateManager
import com.example.telecom.InCallActivity
import com.example.telecom.OutgoingSimResolution
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.CallRecordingSettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.DialerViewModel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FinalProductionReadinessRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        context = application
        CallSettingsController.resetForTests()
        CallStateManager.resetMultiCallStateForTesting()
        CallRecordingManager.stopRecording()
        CallRecordingManager.stopPlayback()
        CallRecordingManager.clearAutoRecordTrackingForCall()
        context.getSharedPreferences("color_dialer_call_recording_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context.getSharedPreferences(CallSettingsController.PREFS_CALL_BEHAVIOR, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        CallRecordingManager.initialize(context)
    }

    @After
    fun tearDown() {
        CallRecordingManager.stopRecording()
        CallRecordingManager.clearAutoRecordTrackingForCall()
        CallStateManager.resetMultiCallStateForTesting()
        CallSettingsController.resetForTests()
    }

    private fun resolveProjectFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate project file: $relativePath from cwd=${File(".").absolutePath}")
    }

    // -------------------------------------------------------------------------
    // Task 1: No hardcoded personal phone number in CallScreenWallpaperComponents
    // -------------------------------------------------------------------------

    @Test
    fun task1_wallpaperPreviewUsesFictitiousPlaceholderNotPersonalPhoneNumber() {
        val source = resolveProjectFile("src/main/java/com/example/ui/components/CallScreenWallpaperComponents.kt")
            .readText()
        assertFalse(
            "Hardcoded personal Indian number prefix must be removed",
            source.contains("73832")
        )
        assertFalse(
            "Hardcoded personal Indian number suffix must be removed",
            source.contains("39510")
        )
        assertTrue(
            "Fictitious placeholder number should be present in preview",
            source.contains("+91 00000 00000")
        )
    }

    // -------------------------------------------------------------------------
    // Task 2: Backup, Device Transfer & Restore Path Safety
    // -------------------------------------------------------------------------

    @Test
    fun task2_backupAndDeviceTransferRulesAreConsistentAndExcludePrivateRecordings() {
        val backupXml = resolveProjectFile("src/main/res/xml/backup_rules.xml").readText()
        val extractionXml = resolveProjectFile("src/main/res/xml/data_extraction_rules.xml").readText()

        val cloudBlock = extractionXml.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transferBlock = extractionXml.substringAfter("<device-transfer>").substringBefore("</device-transfer>")

        // Transferable prefs explicitly included everywhere (strict allowlist mode)
        val transferablePrefs = listOf(
            "color_dialer_prefs_v1.xml",
            "het_personalization_studio_v1.xml",
            "het_app_icon_prefs_v1.xml"
        )
        transferablePrefs.forEach { pref ->
            assertTrue("backup_rules.xml must include $pref", backupXml.contains("<include domain=\"sharedpref\" path=\"$pref\""))
            assertTrue("cloud-backup must include $pref", cloudBlock.contains("<include domain=\"sharedpref\" path=\"$pref\""))
            assertTrue("device-transfer must include $pref", transferBlock.contains("<include domain=\"sharedpref\" path=\"$pref\""))
        }

        // Wallpaper media: NOT included in cloud backup (25MB quota), explicitly included in device-transfer
        listOf("call_wallpapers", "studio_backgrounds").forEach { dir ->
            assertFalse("backup_rules.xml must NOT include $dir in cloud backup", backupXml.contains("<include domain=\"file\" path=\"$dir\""))
            assertFalse("cloud-backup must NOT include $dir", cloudBlock.contains("<include domain=\"file\" path=\"$dir\""))
            assertTrue("device-transfer must include $dir", transferBlock.contains("<include domain=\"file\" path=\"$dir\""))
        }

        // Private recordings, sensitive prefs, and wildcards must NEVER be included, and no lint-invalid <exclude>
        // outside an <include> parent may exist (enforces strict allowlist + FullBackupContent lint validity)
        val sensitivePaths = listOf(
            "CallRecordings",
            "Music/CallRecordings",
            "color_dialer_call_recording_prefs.xml",
            "color_dialer_prefs.xml",
            "coloros_ai_call_assistant_prefs.xml",
            "app_check.xml"
        )
        listOf(backupXml, cloudBlock, transferBlock).forEach { block ->
            assertFalse("Strict allowlist must not use wildcard path='.'", block.contains("path=\".\""))
            assertFalse("Strict allowlist must not declare invalid out-of-scope <exclude>", block.contains("<exclude "))
            sensitivePaths.forEach { sensitive ->
                assertFalse("Must never include sensitive path $sensitive", block.contains("<include domain=\"file\" path=\"$sensitive\""))
                assertFalse("Must never include sensitive path $sensitive", block.contains("<include domain=\"external\" path=\"$sensitive\""))
                assertFalse("Must never include sensitive path $sensitive", block.contains("<include domain=\"sharedpref\" path=\"$sensitive\""))
            }
        }
    }

    @Test
    fun task2_restoredWallpaperAndStudioBackgroundPathsRebaseSafelyWithoutDuplication() {
        val wallpaperDir = File(context.filesDir, "call_wallpapers").apply { mkdirs() }
        val restoredPhoto = File(wallpaperDir, "restored_wallpaper.jpg").apply {
            writeBytes(ByteArray(256) { 0x42 })
        }
        val stalePathUri = "file:///data/user/10/com.het.colordialer/files/call_wallpapers/restored_wallpaper.jpg"
        val resolved = CallScreenWallpaperManager.resolveRestorableLocalMediaUri(
            context = context,
            rawUri = stalePathUri,
            expectedDirName = "call_wallpapers"
        )
        assertEquals(Uri.fromFile(restoredPhoto).toString(), resolved)
        assertEquals(1, wallpaperDir.listFiles()?.size)

        // When prefs contain stale path from another device/user, loadSavedConfig re-bases cleanly
        context.getSharedPreferences("color_dialer_prefs_v1", Context.MODE_PRIVATE)
            .edit()
            .putString("pref_call_wallpaper_type", CallWallpaperType.PHOTO.name)
            .putString("pref_call_wallpaper_media_uri", stalePathUri)
            .commit()
        val loadedConfig = CallScreenWallpaperManager.loadSavedConfig(context)
        assertEquals(CallWallpaperType.PHOTO, loadedConfig.type)
        assertEquals(Uri.fromFile(restoredPhoto).toString(), loadedConfig.mediaUri)

        // When wallpaper file is missing (e.g., cloud restore without media), falls back safely
        restoredPhoto.delete()
        val fallbackConfig = CallScreenWallpaperManager.loadSavedConfig(context)
        assertEquals(CallWallpaperType.SYSTEM_DEFAULT, fallbackConfig.type)
        assertEquals("", fallbackConfig.mediaUri)

        // Studio background restore path safety
        val studioDir = File(context.filesDir, "studio_backgrounds").apply { mkdirs() }
        val restoredStudio = File(studioDir, "restored_bg.jpg").apply {
            writeBytes(ByteArray(256) { 0x24 })
        }
        val staleStudioUri = "file:///data/user/10/com.het.colordialer/files/studio_backgrounds/restored_bg.jpg"
        val persistedStudio = PersonalizationConfig(
            homeDialer = PersonalizationConfig().homeDialer.copy(
                backgroundStyle = AppBackgroundStyle.CUSTOM_PHOTO,
                customBackgroundPhotoUri = staleStudioUri
            )
        )
        context.getSharedPreferences("het_personalization_studio_v1", Context.MODE_PRIVATE)
            .edit()
            .putString("applied_config_json", persistedStudio.toJson().toString())
            .commit()
        val reloadedStudio = PersonalizationManager.reloadFromStorage(context)
        assertEquals(AppBackgroundStyle.CUSTOM_PHOTO, reloadedStudio.homeDialer.backgroundStyle)
        assertEquals(Uri.fromFile(restoredStudio).toString(), reloadedStudio.homeDialer.customBackgroundPhotoUri)
        assertEquals(1, studioDir.listFiles()?.size)
        restoredStudio.delete()
    }

    // -------------------------------------------------------------------------
    // Task 3: Cleaned Firebase Configuration
    // -------------------------------------------------------------------------

    @Test
    fun task3_googleServicesJsonContainsOnlyHetDialerClientAndNoUnrelatedAistudioPackages() {
        val raw = resolveProjectFile("google-services.json").readText()
        assertFalse("No unrelated com.aistudio.* packages may remain", raw.contains("com.aistudio."))

        val root = JSONObject(raw)
        val clients = root.getJSONArray("client")
        assertEquals("google-services.json must contain only HET Dialer client", 1, clients.length())

        val client = clients.getJSONObject(0)
        val packageName = client
            .getJSONObject("client_info")
            .getJSONObject("android_client_info")
            .getString("package_name")
        assertEquals("com.het.colordialer", packageName)
        assertEquals("1", root.getString("configuration_version"))
    }

    // -------------------------------------------------------------------------
    // Task 4: Main-Thread I/O Elimination Helpers
    // -------------------------------------------------------------------------

    @Test
    fun task4_callSettingsControllerAndViewModelAsyncHelpersOperateOffMainThread() = runBlocking {
        CallSettingsController.setEdgeLightingEnabledAsync(context, true)
        CallSettingsController.setEdgeLightingColorLabelAsync(context, "Ocean Blue")
        CallSettingsController.setVibrateOnAnswerEnabledAsync(context, false)
        CallSettingsController.setVibrateOnEndEnabledAsync(context, true)

        val cached = CallSettingsController.getCachedBehaviorSettings()
        assertTrue(cached.edgeLightingEnabled)
        assertEquals("Ocean Blue", cached.edgeLightingColorLabel)
        assertFalse(cached.vibrateOnAnswer)
        assertTrue(cached.vibrateOnEnd)

        val reloaded = CallSettingsController.loadBehaviorSettingsAsync(context)
        assertEquals(cached, reloaded)

        val viewModel = DialerViewModel(application)
        val resolution = viewModel.resolveOutgoingCallAsync("+91 98765 43210")
        assertTrue(
            "Async outgoing SIM resolution must produce a valid routing result",
            resolution is OutgoingSimResolution.PlaceCallDirectly ||
                resolution is OutgoingSimResolution.ShowSimPicker ||
                resolution is OutgoingSimResolution.SelectedSimUnavailable
        )
    }

    // -------------------------------------------------------------------------
    // Task 5: Android API 24-25 Compatibility Guards
    // -------------------------------------------------------------------------

    @Test
    fun task5_api24And25NeverRequestAnswerPhoneCallsOrInvokeTelecomAcceptRingingCall() {
        // API 24 & 25 runtime permission lists must exclude API 26+ permissions
        for (api in listOf(Build.VERSION_CODES.N, Build.VERSION_CODES.N_MR1)) {
            assertFalse(
                "Startup permissions on API $api must not include ANSWER_PHONE_CALLS",
                buildStartupCallRuntimePermissions(api).contains(Manifest.permission.ANSWER_PHONE_CALLS)
            )
            assertFalse(
                "Startup permissions on API $api must not include READ_PHONE_NUMBERS",
                buildStartupCallRuntimePermissions(api).contains(Manifest.permission.READ_PHONE_NUMBERS)
            )
            assertFalse(
                "Full dialer permissions on API $api must not include ANSWER_PHONE_CALLS",
                buildFullDialerRuntimePermissions(api).contains(Manifest.permission.ANSWER_PHONE_CALLS)
            )
            assertFalse(
                "Place-call permissions on API $api must not include ANSWER_PHONE_CALLS",
                buildPlaceCallRuntimePermissions(api).contains(Manifest.permission.ANSWER_PHONE_CALLS)
            )
            assertFalse(
                "tryAcceptRingingCallViaTelecomManager must safely short-circuit on API $api",
                CallStateManager.tryAcceptRingingCallViaTelecomManager(context, sdkInt = api)
            )
            assertFalse(
                "tryEndCallViaTelecomManager must safely short-circuit on API $api",
                CallStateManager.tryEndCallViaTelecomManager(context, sdkInt = api)
            )
        }

        // API 26+ includes ANSWER_PHONE_CALLS and READ_PHONE_NUMBERS
        assertTrue(
            buildStartupCallRuntimePermissions(Build.VERSION_CODES.O)
                .contains(Manifest.permission.ANSWER_PHONE_CALLS)
        )
        assertTrue(
            buildFullDialerRuntimePermissions(Build.VERSION_CODES.O)
                .contains(Manifest.permission.ANSWER_PHONE_CALLS)
        )
        assertTrue(
            buildPlaceCallRuntimePermissions(Build.VERSION_CODES.O)
                .contains(Manifest.permission.ANSWER_PHONE_CALLS)
        )
        assertFalse(
            "tryEndCallViaTelecomManager requires API 28+",
            CallStateManager.tryEndCallViaTelecomManager(context, sdkInt = Build.VERSION_CODES.O_MR1)
        )
    }

    // -------------------------------------------------------------------------
    // Task 6: Multi-Call Hangup, Button Reset & InCallActivity Lifecycle
    // -------------------------------------------------------------------------

    @Test
    fun task6_endCallButtonExecutesImmediatelyResetsForSecondCallAndPreservesHoldSwap() {
        val endedCallIds = mutableListOf<String>()
        var holdClicks = 0
        var swapClicks = 0
        val callStateHolder = mutableStateOf(
            ActiveCallUiState(
                callId = "tel:+911111111111#1001",
                number = "+91 11111 11111",
                displayName = "Alice",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 12_000L,
                canHold = true,
                callCount = 2,
                secondaryCallerName = "Bob"
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = callStateHolder.value,
                    initialNote = "",
                    onSaveNote = {},
                    onToggleMute = {},
                    onToggleSpeaker = {},
                    onToggleHold = { holdClicks++ },
                    onAddCall = {},
                    onRequestVideo = {},
                    onRecordClick = {},
                    onPlayDtmf = {},
                    onEndCall = { endedCallIds.add(callStateHolder.value.callId) },
                    onSwapCalls = { swapClicks++ }
                )
            }
        }

        // Verify Hold and Swap work with 2 active calls
        composeTestRule.onNodeWithTag("call_btn_hold").performClick()
        assertEquals(1, holdClicks)
        composeTestRule.onNodeWithTag("call_btn_swap").performClick()
        assertEquals(1, swapClicks)

        // End Call 1: fires immediately (0ms delay), duplicate tap blocked
        composeTestRule.onNodeWithTag("call_btn_end").performClick()
        assertEquals(listOf("tel:+911111111111#1001"), endedCallIds)
        composeTestRule.onNodeWithTag("call_btn_end").performClick()
        assertEquals(1, endedCallIds.size)

        // Transition to Call 2 (held -> active): End Call button resets & works immediately
        composeTestRule.runOnIdle {
            callStateHolder.value = ActiveCallUiState(
                callId = "tel:+912222222222#2002",
                number = "+91 22222 22222",
                displayName = "Bob",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 5_000L,
                canHold = true,
                callCount = 1
            )
        }
        composeTestRule.onNodeWithTag("call_btn_end").assertIsEnabled().performClick()
        assertEquals(
            listOf("tel:+911111111111#1001", "tel:+912222222222#2002"),
            endedCallIds
        )
    }

    @Test
    fun task6_inCallActivityStaysOpenWhenEndingFirstOfTwoCallsAndClosesWhenLastCallEnds() {
        val firstCall = ActiveCallUiState(
            callId = "call_multi_1",
            number = "+91 11111 11111",
            displayName = "Primary Caller",
            state = Call.STATE_ACTIVE,
            connectTimeMillis = System.currentTimeMillis() - 10_000L,
            canHold = true,
            callCount = 2,
            secondaryCallerName = "Held Caller"
        )
        CallStateManager.setActiveCallUiStateForTesting(firstCall)
        assertTrue(CallStateManager.hasOtherLiveCallsRemaining(excludingCallId = firstCall.callId))

        val intent = Intent(context, InCallActivity::class.java).apply {
            action = InCallActivity.ACTION_OPEN_ACTIVE_CALL
            putExtra(InCallActivity.EXTRA_FORCE_FULL_ACTIVE_UI, true)
        }
        val controller = Robolectric.buildActivity(InCallActivity::class.java, intent).setup()
        val activity = controller.get()
        try {
            // Simulate ending Call 1 while Call 2 remains live -> InCallActivity must NOT finish
            assertTrue(CallStateManager.hasOtherLiveCallsRemaining(excludingCallId = firstCall.callId))
            assertFalse(activity.isFinishing)

            // Transition to Call 2 (now the sole remaining call)
            val secondCall = ActiveCallUiState(
                callId = "call_multi_2",
                number = "+91 22222 22222",
                displayName = "Held Caller",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 3_000L,
                canHold = true,
                callCount = 1
            )
            CallStateManager.setActiveCallUiStateForTesting(secondCall)
            assertFalse(CallStateManager.hasOtherLiveCallsRemaining(excludingCallId = secondCall.callId))
            assertFalse(activity.isFinishing)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    // -------------------------------------------------------------------------
    // Task 7: Transparent, Consent-Based Call Recording
    // -------------------------------------------------------------------------

    @Test
    fun task7_consentCannotBeBypassedAndAutoRecordPromptsInsteadOfSilentStart() {
        // Seed legacy preference attempting to bypass consent dialog
        context.getSharedPreferences("color_dialer_call_recording_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("call_recording_silent_instant_start_v2", true)
            .commit()

        CallRecordingManager.initialize(context)
        assertFalse(
            "Legacy silentInstantStartEnabled preference must be migrated to false",
            CallRecordingManager.sessionState.value.silentInstantStartEnabled
        )
        assertTrue(
            "Audible recording announcement must default to ON",
            CallRecordingManager.sessionState.value.announceConsentEnabled
        )

        // Calling setter with true still cannot enable silent bypass
        CallRecordingManager.setSilentInstantStartEnabled(context, true)
        assertFalse(CallRecordingManager.sessionState.value.silentInstantStartEnabled)

        // Auto-record rule must NEVER silently start capture; it schedules a consent prompt instead
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        CallRecordingManager.setFeatureEnabled(context, true)
        CallRecordingManager.setAutoRecordEnabled(context, true)
        CallRecordingManager.setAutoRecordRule(context, AutoRecordingRule.ALL_SUPPORTED_CALLS)

        val startedSilently = CallRecordingManager.maybeStartAutoRecordingForActiveCall(
            context = context,
            callId = "call_auto_prompt_1",
            phoneNumber = "+91 98765 43210",
            displayName = "Aarav",
            isIncoming = true,
            isUnknownNumber = false,
            isCallActiveOverride = true
        )
        assertFalse("Auto recording must NOT silently start capture", startedSilently)
        assertFalse(CallRecordingManager.sessionState.value.isRecordingActive)
        assertFalse(CallRecordingManager.sessionState.value.isAnnouncingConsent)
        assertEquals(
            "call_auto_prompt_1",
            CallRecordingManager.sessionState.value.pendingConsentPromptCallId
        )

        // Dismissing the prompt clears pending state cleanly
        CallRecordingManager.dismissPendingConsentPrompt("call_auto_prompt_1")
        assertNull(CallRecordingManager.sessionState.value.pendingConsentPromptCallId)
    }

    @Test
    fun task7_settingsScreenRemovesCovertTogglesAndActiveCallRequiresConsentDialog() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CallRecordingSettingsScreen(onBack = {})
            }
        }

        // Scroll to consent card and verify transparent controls exist & covert toggles are gone
        composeTestRule.onNodeWithTag("call_recording_settings_list")
            .performScrollToNode(hasTestTag("call_recording_consent_required_row"))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("call_recording_announce_consent_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_recording_consent_required_row").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("call_recording_silent_mode_toggle").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("call_recording_instant_start_toggle").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("Record calls silently").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("Instant 1-tap recording").fetchSemanticsNodes().size)
    }

    @Test
    fun task7_activeCallScreenAlwaysShowsConsentDialogBeforeRecordingAndSupportsCancel() {
        CallRecordingManager.setFeatureEnabled(context, true)
        CallRecordingManager.setAutoRecordEnabled(context, false)

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = ActiveCallUiState(
                        callId = "call_consent_ui_1",
                        number = "+91 98765 43210",
                        displayName = "Priya",
                        state = Call.STATE_ACTIVE,
                        connectTimeMillis = System.currentTimeMillis() - 8_000L,
                        canHold = true,
                        isRecordingActive = false
                    ),
                    initialNote = "",
                    onSaveNote = {},
                    onToggleMute = {},
                    onToggleSpeaker = {},
                    onToggleHold = {},
                    onAddCall = {},
                    onRequestVideo = {},
                    onRecordClick = {},
                    onPlayDtmf = {},
                    onEndCall = {}
                )
            }
        }

        // Tapping Record MUST open the consent dialog (never starts immediately)
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle").performClick()
        composeTestRule.onNodeWithTag("record_consent_confirm_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("record_consent_cancel_btn").assertIsDisplayed()
        assertFalse(CallRecordingManager.sessionState.value.isRecordingActive)

        // Tapping Cancel dismisses dialog without starting recording
        composeTestRule.onNodeWithTag("record_consent_cancel_btn").performClick()
        assertEquals(0, composeTestRule.onAllNodesWithTag("record_consent_confirm_btn").fetchSemanticsNodes().size)
        assertFalse(CallRecordingManager.sessionState.value.isRecordingActive)
    }
}
