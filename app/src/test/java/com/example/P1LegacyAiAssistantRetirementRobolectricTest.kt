package com.example

import android.content.Context
import android.telecom.Call
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.model.AppThemeMode
import com.example.telecom.AiAssistantStatus
import com.example.telecom.AiCallAssistantManager
import com.example.telecom.AiConsentState
import com.example.telecom.AiConversationTurn
import com.example.telecom.CallSettingsController
import com.example.telecom.GujaratiAiCloudEngine
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies the v1.0 permanent retirement of the legacy AI Call Assistant:
 * 1. No production Settings entry or QA/simulation controls exist.
 * 2. No production Active Call screen control, overlay panel, confirmation dialog, or
 *    simulated caller speech button can launch or display the retired AI Assistant.
 * 3. Direct runtime entry points on [AiCallAssistantManager] are strict no-ops.
 * 4. [GujaratiAiCloudEngine] never transmits transcripts, history, or instructions to cloud AI.
 * 5. Core calling and settings functionality remains unaffected.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp")
class P1LegacyAiAssistantRetirementRobolectricTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CallSettingsController.resetForTests()
        AiCallAssistantManager.stopSession()
    }

    @After
    fun tearDown() {
        AiCallAssistantManager.stopSession()
        CallSettingsController.resetForTests()
    }

    @Test
    fun settingsScreen_doesNotExposeLegacyAiAssistantEntryOrQaControls() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        SettingsScreen(
                            simAccounts = emptyList(),
                            themeMode = AppThemeMode.LIGHT,
                            ringtones = emptyList(),
                            selectedRingtoneTitle = "Default",
                            vibrationEnabled = true,
                            blockedCount = 2,
                            recycleBinCount = 1,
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

            // Scroll through Card 2 (where the legacy AI Call Assistant entry previously lived)
            composeTestRule.onNode(hasScrollToKeyAction()).performScrollToKey("card_speed_answer")
            composeTestRule.waitForIdle()

            // Verify unrelated core settings remain present and visible
            composeTestRule.onNodeWithTag("settings_default_sim_row").assertIsDisplayed()
            composeTestRule.onNodeWithTag("settings_speed_dial_row").assertIsDisplayed()
            composeTestRule.onNodeWithTag("settings_answer_end_row").assertIsDisplayed()
            composeTestRule.onNodeWithTag("settings_call_recording_row").assertIsDisplayed()
            composeTestRule.onNodeWithTag("settings_blocked_numbers_row").assertIsDisplayed()

            // Verify legacy AI Assistant row and all QA/simulation controls are absent
            composeTestRule.onNodeWithTag("settings_ai_assistant_row").assertDoesNotExist()
            composeTestRule.onNodeWithTag("ai_assistant_settings_dialog").assertDoesNotExist()
            composeTestRule.onNodeWithTag("settings_start_continuous_gujarati_conversation_btn").assertDoesNotExist()
            composeTestRule.onNodeWithTag("settings_normal_mode_gujarati_mic_test_btn").assertDoesNotExist()
            composeTestRule.onNodeWithTag("settings_test_ai_pipeline_btn").assertDoesNotExist()
            composeTestRule.onNodeWithTag("settings_test_gujarati_tts_btn").assertDoesNotExist()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithText("AI Call Assistant", substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().size
            )
            assertEquals(
                0,
                composeTestRule.onAllNodesWithText("Gemini 3.8", substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().size
            )
        }
    }

    @Test
    fun activeCallScreen_doesNotExposeLegacyAiPanelOrSimulationControls_andCoreCallControlsWork() {
        var muteClicks = 0
        var holdClicks = 0
        var speakerClicks = 0
        var endClicks = 0

        val activeCallState = ActiveCallUiState(
            callId = "call-101",
            number = "+919876543210",
            displayName = "Aarav Patel",
            state = Call.STATE_ACTIVE,
            isIncoming = false,
            isMuted = false,
            isSpeakerOn = false,
            isOnHold = false,
            canHold = true,
            connectTimeMillis = System.currentTimeMillis() - 15_000L
        )

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        ActiveCallScreen(
                            callState = activeCallState,
                            initialNote = "",
                            onSaveNote = {},
                            onToggleMute = { muteClicks++ },
                            onToggleSpeaker = { speakerClicks++ },
                            onToggleHold = { holdClicks++ },
                            onAddCall = {},
                            onRequestVideo = {},
                            onRecordClick = {},
                            onPlayDtmf = {},
                            onEndCall = { endClicks++ }
                        )
                    }
                }
            }

            composeTestRule.waitForIdle()

            // Verify legacy AI Assistant button, live panel, confirmation dialog, and simulation controls do NOT exist
            composeTestRule.onNodeWithTag("call_btn_ai_assistant").assertDoesNotExist()
            composeTestRule.onNodeWithTag("ai_call_assistant_live_panel").assertDoesNotExist()
            composeTestRule.onNodeWithTag("ai_call_assistant_confirm_dialog").assertDoesNotExist()
            composeTestRule.onNodeWithTag("ai_simulate_caller_1").assertDoesNotExist()
            composeTestRule.onNodeWithTag("continuous_conversation_floating_bar").assertDoesNotExist()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithText("AI Call Assistant", substring = true, ignoreCase = true)
                    .fetchSemanticsNodes().size
            )

            // Verify core active-call buttons exist and invoke callbacks cleanly
            composeTestRule.onNodeWithTag("call_btn_mute").assertIsDisplayed().performClick()
            composeTestRule.onNodeWithTag("call_btn_hold").assertIsDisplayed().performClick()
            composeTestRule.onNodeWithTag("call_btn_speaker").assertIsDisplayed().performClick()
            composeTestRule.onNodeWithTag("call_btn_record").assertIsDisplayed()
            composeTestRule.onNodeWithTag("call_btn_keypad").assertIsDisplayed()
            composeTestRule.onNodeWithTag("call_btn_end").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()

            // Open More sheet and verify legitimate controls remain while legacy AI Assistant is absent
            composeTestRule.onNodeWithTag("call_btn_more").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("call_btn_add_call").assertExists()
            composeTestRule.onNodeWithTag("call_btn_video").assertExists()
            composeTestRule.onNodeWithTag("call_btn_notes").assertExists()
            composeTestRule.onNodeWithTag("call_btn_recordings_vault").assertExists()
            composeTestRule.onNodeWithTag("call_btn_ai_assistant").assertDoesNotExist()

            assertEquals(1, muteClicks)
            assertEquals(1, holdClicks)
            assertEquals(1, speakerClicks)
            assertEquals(1, endClicks)
        }
    }

    @Test
    fun retiredAiAssistantManager_allEntryPointsAreNoOpsAndNeverActivateSession() {
        assertTrue(AiCallAssistantManager.IS_RETIRED_FOR_V1)

        AiCallAssistantManager.startSession(
            context = context,
            customInstruction = "હું મીટિંગમાં છું"
        )
        AiCallAssistantManager.startContinuousConversation(
            context = context,
            customInstruction = "Continuous test"
        )
        AiCallAssistantManager.startStandaloneNormalModeGujaratiMicTest(context = context)
        AiCallAssistantManager.handleRecognizedCallerSpeech("નમસ્તે, શું તમે ફ્રી છો?")
        AiCallAssistantManager.resumeSession()
        AiCallAssistantManager.retryListening()
        AiCallAssistantManager.testTtsGreetingOnly(context = context)

        val state = AiCallAssistantManager.uiState.value
        assertEquals(AiAssistantStatus.IDLE, state.status)
        assertFalse(state.isActiveSession)
        assertTrue(state.turns.isEmpty())
        assertFalse(state.continuousConversation.isRunning)
        assertFalse(state.normalModeMicTest.isRunning)
        assertFalse(state.ttsAndMicTest.isRunning)
        assertFalse(state.aiEngineModeStatus.contains("gemini", ignoreCase = true))
        assertFalse(state.aiEngineModeStatus.contains("3.8", ignoreCase = true))
    }

    @Test
    fun gujaratiAiCloudEngine_neverTransmitsTranscriptsOrHistoryToCloudAi() = runBlocking {
        assertFalse(GujaratiAiCloudEngine.IS_CLOUD_AI_ENABLED)

        val sampleHistory = listOf(
            AiConversationTurn(
                speaker = "CALLER",
                text = "નમસ્તે, શું રાજેશભાઈ વાત કરે છે?"
            ),
            AiConversationTurn(
                speaker = "AI",
                text = "નમસ્તે, હું તેમનો સહાયક છું."
            )
        )

        val inCallResult = GujaratiAiCloudEngine.generateInCallGujaratiReply(
            context = context,
            callerSpeech = "મને પાર્સલ ડિલિવરી વિશે વાત કરવી છે",
            userStatusInstruction = "હું ઓફિસમાં વ્યસ્ત છું",
            consentState = AiConsentState.GRANTED,
            previousTurns = sampleHistory,
            recentTopics = listOf("GREETING"),
            isContinuousNormalMode = false
        )

        assertFalse(inCallResult.usedCloudGemini)
        assertTrue(inCallResult.shouldStopImmediately)
        assertEquals(AiConsentState.DECLINED, inCallResult.nextConsentState)
        assertEquals("RETIRED_DISABLED", inCallResult.detectedTopic)
        assertEquals("", inCallResult.gujaratiReply)
        assertFalse(inCallResult.modelSourceLabel.contains("gemini", ignoreCase = true))
        assertFalse(inCallResult.modelSourceLabel.contains("3.8", ignoreCase = true))

        val continuousResult = GujaratiAiCloudEngine.generateInCallGujaratiReply(
            context = context,
            callerSpeech = "આજે હવામાન કેવું છે?",
            userStatusInstruction = "ગુજરાતીમાં જવાબ આપો",
            consentState = AiConsentState.GRANTED,
            previousTurns = sampleHistory,
            isContinuousNormalMode = true
        )

        assertFalse(continuousResult.usedCloudGemini)
        assertTrue(continuousResult.shouldStopImmediately)
        assertEquals(AiConsentState.DECLINED, continuousResult.nextConsentState)
        assertEquals("RETIRED_DISABLED", continuousResult.detectedTopic)
        assertEquals("", continuousResult.gujaratiReply)
        assertFalse(continuousResult.modelSourceLabel.contains("gemini", ignoreCase = true))
    }
}
