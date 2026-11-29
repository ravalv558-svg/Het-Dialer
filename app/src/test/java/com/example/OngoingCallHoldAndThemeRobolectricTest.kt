package com.example

import android.content.Context
import android.telecom.Call
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.CallScreenWallpaperManager
import com.example.data.CallWallpaperType
import com.example.data.PersonalizationManager
import com.example.model.ActiveCallUiState
import com.example.model.CallButtonCustomizationPolicy
import com.example.model.OngoingButtonVisualStyle
import com.example.telecom.CallStateManager
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class OngoingCallHoldAndThemeRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CallScreenWallpaperManager.resetToDefault(context)
        PersonalizationManager.resetToDefault(context)
    }

    @Test
    fun holdButtonReplacesAiAssistantAndSyncsStrictlyWithCallState() {
        var toggleCount = 0
        val callStateHolder = mutableStateOf(
            ActiveCallUiState(
                callId = "hold_test_1",
                number = "+1 267-380-0123",
                displayName = "Sophia",
                state = Call.STATE_ACTIVE,
                canHold = true,
                isOnHold = false,
                connectTimeMillis = System.currentTimeMillis() - 12_000L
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
                    onToggleHold = { toggleCount++ },
                    onAddCall = {},
                    onRequestVideo = {},
                    onRecordClick = {},
                    onPlayDtmf = {},
                    onEndCall = {}
                )
            }
        }

        // AI Call Assistant button must no longer exist on the ongoing-call screen
        assertEquals(
            0,
            composeTestRule.onAllNodes(hasTestTag("call_btn_ai_assistant")).fetchSemanticsNodes().size
        )

        // Hold button is displayed with Pause/Hold icon and "Hold" label
        composeTestRule.onNodeWithTag("call_btn_hold").assertIsDisplayed().assertIsEnabled()
        composeTestRule.onNodeWithText("Hold").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Hold", useUnmergedTree = true).assertIsDisplayed()

        // Tapping Hold dispatches Telecom request; button stays "Hold" until Telecom actually transitions state
        composeTestRule.onNodeWithTag("call_btn_hold").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, toggleCount)
        composeTestRule.onNodeWithText("Hold").assertIsDisplayed()

        // Once Telecom reports STATE_HOLDING, button updates to active "Resume" state
        callStateHolder.value = callStateHolder.value.copy(
            state = Call.STATE_HOLDING,
            isOnHold = true
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Resume").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Resume", useUnmergedTree = true).assertIsDisplayed()

        // Tapping Resume invokes unhold
        composeTestRule.onNodeWithTag("call_btn_hold").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, toggleCount)

        // When Telecom transitions back to STATE_ACTIVE, button reverts to "Hold"
        callStateHolder.value = callStateHolder.value.copy(
            state = Call.STATE_ACTIVE,
            isOnHold = false
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hold").assertIsDisplayed()
    }

    @Test
    fun holdButtonDisablesAndShowsExplanationWhenUnsupported() {
        var toggleCount = 0
        val unsupportedState = ActiveCallUiState(
            callId = "hold_unsupported_1",
            number = "+1 555-0199",
            displayName = "Carrier Conf",
            state = Call.STATE_ACTIVE,
            canHold = false,
            isOnHold = false,
            connectTimeMillis = System.currentTimeMillis() - 8_000L
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = unsupportedState,
                    initialNote = "",
                    onSaveNote = {},
                    onToggleMute = {},
                    onToggleSpeaker = {},
                    onToggleHold = { toggleCount++ },
                    onAddCall = {},
                    onRequestVideo = {},
                    onRecordClick = {},
                    onPlayDtmf = {},
                    onEndCall = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("call_btn_hold").assertIsDisplayed().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("call_hold_unsupported_notice").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Hold unavailable — not supported by this device, carrier, or connection"
        ).assertIsDisplayed()
        assertEquals(0, toggleCount)
    }

    @Test
    fun telecomHoldDecisionHelpersRespectCapabilities() {
        assertFalse(CallStateManager.evaluateCallHoldCapability(0))
        assertFalse(CallStateManager.evaluateCallHoldCapability(Call.Details.CAPABILITY_SUPPORT_HOLD))
        assertTrue(CallStateManager.evaluateCallHoldCapability(Call.Details.CAPABILITY_HOLD))

        val unsupportedActive = CallStateManager.evaluateHoldAction(
            state = Call.STATE_ACTIVE,
            callCapabilities = Call.Details.CAPABILITY_SUPPORT_HOLD
        )
        assertFalse(unsupportedActive.canExecute)
        assertNotNull(unsupportedActive.explanationMessage)

        val supportedActive = CallStateManager.evaluateHoldAction(
            state = Call.STATE_ACTIVE,
            callCapabilities = Call.Details.CAPABILITY_HOLD or Call.Details.CAPABILITY_SUPPORT_HOLD
        )
        assertTrue(supportedActive.canExecute)
        assertFalse(supportedActive.shouldUnhold)

        val holdingCall = CallStateManager.evaluateHoldAction(
            state = Call.STATE_HOLDING,
            callCapabilities = Call.Details.CAPABILITY_HOLD
        )
        assertTrue(holdingCall.canExecute)
        assertTrue(holdingCall.shouldUnhold)
    }

    @Test
    fun moreMenuContainsCallThemeSwitcherWithLivePreviewAndPersistence() {
        // Ad-free developer testing mode must keep all themes unlocked with no ads
        assertTrue(CallButtonCustomizationPolicy.isAdFreeDeveloperMode())

        val activeState = ActiveCallUiState(
            callId = "theme_test_1",
            number = "+91 98765 43210",
            displayName = "Aarav",
            state = Call.STATE_ACTIVE,
            canHold = true,
            isOnHold = false,
            connectTimeMillis = System.currentTimeMillis() - 20_000L
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = activeState,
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

        // Open More menu
        composeTestRule.onNodeWithTag("call_btn_more").performClick()
        composeTestRule.waitForIdle()

        // Existing More items preserved + new "Call Theme" item present
        composeTestRule.onNodeWithTag("more_sheet_btn_hold").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_btn_add_call").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_btn_bluetooth").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_btn_video").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_btn_notes").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_btn_recordings_vault").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_btn_call_theme").assertIsDisplayed()
        composeTestRule.onNodeWithText("Call Theme").assertIsDisplayed()

        // Tap Call Theme to open theme selection sheet with live preview
        composeTestRule.onNodeWithTag("call_btn_call_theme").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("call_theme_switcher_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_theme_live_preview").assertIsDisplayed()

        // Select "Liquid Ocean" and verify live preview updates immediately
        composeTestRule.onNodeWithTag("call_theme_option_liquid_ocean").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_theme_preview_title", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_theme_apply_button").performClick()
        composeTestRule.waitForIdle()

        // Sheet dismisses and chosen theme is active in both managers
        assertEquals("liquid_ocean", CallScreenWallpaperManager.selectedOngoingThemeId.value)
        assertEquals(CallWallpaperType.BUILT_IN, CallScreenWallpaperManager.appliedConfig.value.type)
        assertEquals("builtin_ocean_abyss", CallScreenWallpaperManager.appliedConfig.value.builtInId)
        assertEquals(
            OngoingButtonVisualStyle.LIQUID_GLASS,
            PersonalizationManager.appliedConfig.value.ongoingCall.buttonStyle
        )

        // Simulate full app restart by reloading both managers from SharedPreferences
        CallScreenWallpaperManager.loadSavedConfig(context)
        PersonalizationManager.reloadFromStorage(context)

        assertEquals("liquid_ocean", CallScreenWallpaperManager.selectedOngoingThemeId.value)
        assertEquals("builtin_ocean_abyss", CallScreenWallpaperManager.appliedConfig.value.builtInId)
        assertEquals(
            OngoingButtonVisualStyle.LIQUID_GLASS,
            PersonalizationManager.appliedConfig.value.ongoingCall.buttonStyle
        )
    }
}
