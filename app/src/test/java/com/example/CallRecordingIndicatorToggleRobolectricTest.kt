package com.example

import android.content.Context
import android.telecom.Call
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.telecom.CallRecordingManager
import com.example.ui.components.CallRecordingIndicatorToggle
import com.example.ui.components.CallRecordingToggleVisualState
import com.example.ui.components.resolveCallRecordingToggleState
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CallRecordingIndicatorToggleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CallRecordingManager.initialize(context)
        CallRecordingManager.setFeatureEnabled(context, true)
        CallRecordingManager.setAutoRecordEnabled(context, false)
    }

    @Test
    fun resolveCallRecordingToggleStateCoversAllSessionTransitions() {
        assertEquals(
            CallRecordingToggleVisualState.WAITING_TO_CONNECT,
            resolveCallRecordingToggleState(
                isCallConnected = false,
                isOnHold = false,
                isFeatureEnabled = true,
                isRecordingActive = false,
                isAnnouncingConsent = false
            )
        )
        assertEquals(
            CallRecordingToggleVisualState.IDLE,
            resolveCallRecordingToggleState(
                isCallConnected = true,
                isOnHold = false,
                isFeatureEnabled = true,
                isRecordingActive = false,
                isAnnouncingConsent = false
            )
        )
        assertEquals(
            CallRecordingToggleVisualState.PREPARING,
            resolveCallRecordingToggleState(
                isCallConnected = true,
                isOnHold = false,
                isFeatureEnabled = true,
                isRecordingActive = false,
                isAnnouncingConsent = true
            )
        )
        assertEquals(
            CallRecordingToggleVisualState.RECORDING,
            resolveCallRecordingToggleState(
                isCallConnected = true,
                isOnHold = false,
                isFeatureEnabled = true,
                isRecordingActive = true,
                isAnnouncingConsent = false
            )
        )
        assertEquals(
            CallRecordingToggleVisualState.ON_HOLD,
            resolveCallRecordingToggleState(
                isCallConnected = true,
                isOnHold = true,
                isFeatureEnabled = true,
                isRecordingActive = false,
                isAnnouncingConsent = false
            )
        )
        assertEquals(
            CallRecordingToggleVisualState.DISABLED_IN_SETTINGS,
            resolveCallRecordingToggleState(
                isCallConnected = true,
                isOnHold = false,
                isFeatureEnabled = false,
                isRecordingActive = false,
                isAnnouncingConsent = false
            )
        )
    }

    @Test
    fun indicatorToggleVisuallyReflectsIdlePreparingActiveAndElapsedSessionState() {
        val isRecording = mutableStateOf(false)
        val isPreparing = mutableStateOf(false)
        val elapsed = mutableStateOf(0L)
        var toggleClicks = 0

        composeTestRule.setContent {
            MyApplicationTheme {
                CallRecordingIndicatorToggle(
                    isCallConnected = true,
                    isOnHold = false,
                    isFeatureEnabled = true,
                    isRecordingActive = isRecording.value,
                    isAnnouncingConsent = isPreparing.value,
                    elapsedSeconds = elapsed.value,
                    peakAmplitude = 14000,
                    onToggleRecording = { toggleClicks++ }
                )
            }
        }

        // 1. Idle state: OFF, enabled, ready subtitle, waveform hidden
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertIsOff()
        composeTestRule.onNodeWithText("Call Recording", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Tap to start recording", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("in_call_recording_toggle_dot", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("in_call_recording_toggle_switch_track", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("in_call_recording_toggle_waveform", useUnmergedTree = true).assertDoesNotExist()

        // Tap invokes toggle callback
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle").performClick()
        assertEquals(1, toggleClicks)

        // 2. Preparing state: ON, preparing label
        composeTestRule.runOnIdle {
            isPreparing.value = true
        }
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsOn()
            .assertIsEnabled()
        composeTestRule.onNodeWithText("Preparing recording…", useUnmergedTree = true).assertIsDisplayed()

        // 3. Active recording state: ON, live formatted duration, pulsing dot & live waveform visible
        composeTestRule.runOnIdle {
            isPreparing.value = false
            isRecording.value = true
            elapsed.value = 75L
        }
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsOn()
            .assertIsEnabled()
        composeTestRule.onNodeWithText("Recording · 01:15", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("in_call_recording_toggle_waveform", useUnmergedTree = true).assertIsDisplayed()

        // Tapping while recording invokes stop callback
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle").performClick()
        assertEquals(2, toggleClicks)
    }

    @Test
    fun activeCallScreenIntegratesRecordingIndicatorToggleAcrossDialingActiveHeldAndRecording() {
        val callStateHolder = mutableStateOf(
            ActiveCallUiState(
                callId = "incall_toggle_1",
                number = "+91 98765 43210",
                displayName = "Aarav Patel",
                state = Call.STATE_DIALING,
                canHold = false,
                isRecordingActive = false
            )
        )
        var recordActionCount = 0

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = callStateHolder.value,
                    initialNote = "",
                    onSaveNote = {},
                    onToggleMute = {},
                    onToggleSpeaker = {},
                    onToggleHold = {},
                    onAddCall = {},
                    onRequestVideo = {},
                    onRecordClick = { recordActionCount++ },
                    onPlayDtmf = {},
                    onEndCall = {}
                )
            }
        }

        // 1. Dialing: toggle visible but disabled & OFF
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertIsOff()
        composeTestRule.onNodeWithText("Available when call connects", useUnmergedTree = true).assertIsDisplayed()

        // 2. Active connected call (not recording): toggle enabled & OFF
        composeTestRule.runOnIdle {
            callStateHolder.value = callStateHolder.value.copy(
                state = Call.STATE_ACTIVE,
                canHold = true,
                connectTimeMillis = System.currentTimeMillis() - 10_000L,
                isRecordingActive = false
            )
        }
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertIsOff()
        composeTestRule.onNodeWithText("Tap to start recording", useUnmergedTree = true).assertIsDisplayed()

        // 3. Active connected call WITH ongoing recording: toggle reflects ON + live status
        composeTestRule.runOnIdle {
            callStateHolder.value = callStateHolder.value.copy(isRecordingActive = true)
        }
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertIsOn()
        composeTestRule.onNodeWithTag("in_call_recording_toggle_waveform", useUnmergedTree = true).assertIsDisplayed()

        // Tapping toggle while recording stops recording & notifies onRecordClick
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle").performClick()
        assertEquals(1, recordActionCount)

        // 4. Held call: toggle disabled & OFF with hold explanation
        composeTestRule.runOnIdle {
            callStateHolder.value = callStateHolder.value.copy(
                state = Call.STATE_HOLDING,
                isOnHold = true,
                isRecordingActive = false
            )
        }
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertIsOff()
        composeTestRule.onNodeWithText("Resume call to record", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun activeCallScreenToggleShowsStatusMessageWhenRecordingFeatureDisabledInSettings() {
        CallRecordingManager.setFeatureEnabled(context, false)
        var recordActionCount = 0

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = ActiveCallUiState(
                        callId = "incall_toggle_disabled",
                        number = "+91 98765 43210",
                        displayName = "Priya",
                        state = Call.STATE_ACTIVE,
                        canHold = true,
                        connectTimeMillis = System.currentTimeMillis() - 5_000L,
                        isRecordingActive = false
                    ),
                    initialNote = "",
                    onSaveNote = {},
                    onToggleMute = {},
                    onToggleSpeaker = {},
                    onToggleHold = {},
                    onAddCall = {},
                    onRequestVideo = {},
                    onRecordClick = { recordActionCount++ },
                    onPlayDtmf = {},
                    onEndCall = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Turned off in Call Recording settings", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("in_call_recording_indicator_toggle")
            .assertIsEnabled()
            .assertIsOff()
            .performClick()

        assertEquals(1, recordActionCount)
        composeTestRule.onNodeWithTag("active_call_status_message").assertIsDisplayed()
        composeTestRule.onNodeWithText("Call recording is turned OFF. Enable it in Settings → Call recording.")
            .assertIsDisplayed()
    }
}
