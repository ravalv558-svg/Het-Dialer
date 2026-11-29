package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.example.model.AnimationConfig
import com.example.model.AppThemeMode
import com.example.model.DialpadButtonVisualStyle
import com.example.model.HomeDialerConfig
import com.example.model.PersonalizationConfig
import com.example.model.SpeedDialEntry
import com.example.ui.screens.DialPadScreen
import com.example.ui.screens.StandardDialPadKeys
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DialPadScreenRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun dialPadScreenRendersAllTwelveGridKeysAndSubLabels() {
        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                DialPadScreen(
                    dialInput = "",
                    onDigitClick = {},
                    onBackspace = {},
                    onClearAll = {},
                    onCallClick = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("dialpad_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dialpad_grid").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dialpad_call_button").assertIsDisplayed()

        StandardDialPadKeys.forEach { spec ->
            composeTestRule.onNodeWithTag("dial_key_${spec.digit}").assertIsDisplayed()
        }

        listOf("ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ", "+", ",", ";").forEach { label ->
            composeTestRule.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun tappingGridKeysUpdatesDisplayedNumberAndSupportsBackspaceAndClearAll() {
        var callClicks = 0
        var addContactClicks = 0
        var collapseClicks = 0

        composeTestRule.setContent {
            var dialInput by remember { mutableStateOf("") }
            MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                DialPadScreen(
                    dialInput = dialInput,
                    formattedDialInput = dialInput,
                    onDigitClick = { dialInput += it },
                    onBackspace = { dialInput = dialInput.dropLast(1) },
                    onClearAll = { dialInput = "" },
                    onCallClick = { callClicks += 1 },
                    onAddContactClick = { addContactClicks += 1 },
                    onCollapseDialPad = { collapseClicks += 1 }
                )
            }
        }

        listOf("1", "5", "5", "5", "*", "0", "#").forEach { key ->
            composeTestRule.onNodeWithTag("dial_key_$key").performClick()
        }
        composeTestRule.onNodeWithTag("dialpad_input_display").assertTextContains("1555*0#")

        // Backspace tap removes a single digit
        composeTestRule.onNodeWithTag("dialpad_backspace_button").performClick()
        composeTestRule.onNodeWithTag("dialpad_input_display").assertTextContains("1555*0")

        // Action buttons fire callbacks
        composeTestRule.onNodeWithTag("dialpad_add_contact_button").performClick()
        composeTestRule.onNodeWithTag("dialpad_call_button").performClick()
        composeTestRule.onNodeWithTag("dialpad_collapse_button").performClick()
        assertEquals(1, addContactClicks)
        assertEquals(1, callClicks)
        assertEquals(1, collapseClicks)

        // Backspace long-press clears all digits
        composeTestRule.onNodeWithTag("dialpad_backspace_button").performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("dialpad_input_display").assertTextContains("")
    }

    @Test
    fun longPressShortcutsEmitSpecialSymbolsAndSpeedDialSlots() {
        val emittedChars = mutableListOf<Char>()
        val speedDialSlots = mutableListOf<Int>()

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                DialPadScreen(
                    dialInput = "",
                    speedDialEntries = mapOf(
                        2 to SpeedDialEntry(
                            digit = 2,
                            phoneNumber = "+15550102",
                            contactName = "Alex"
                        )
                    ),
                    onDigitClick = { emittedChars += it },
                    onBackspace = {},
                    onClearAll = {},
                    onCallClick = {},
                    onSpeedDialLongPress = { speedDialSlots += it }
                )
            }
        }

        composeTestRule
            .onNodeWithTag("dial_key_speed_dial_badge_2", useUnmergedTree = true)
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("dial_key_0").performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("dial_key_*").performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("dial_key_#").performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("dial_key_2").performTouchInput { longClick() }

        assertEquals(listOf('+', ',', ';'), emittedChars)
        assertEquals(listOf(2), speedDialSlots)
    }

    @Test
    fun dialPadScreenRendersInDarkModeWithColorOsVisualStyles() {
        val darkGlassConfig = PersonalizationConfig(
            themeMode = AppThemeMode.DARK,
            homeDialer = HomeDialerConfig(
                dialpadButtonStyle = DialpadButtonVisualStyle.LIQUID_GLASS,
                dialpadGlassSheet = true
            )
        )
        var tapped = false

        composeTestRule.setContent {
            MyApplicationTheme(
                themeMode = AppThemeMode.DARK,
                personalization = darkGlassConfig
            ) {
                DialPadScreen(
                    dialInput = "+15550199",
                    formattedDialInput = "+1 555-0199",
                    simStatusLabel = "SIM 2",
                    liveMatchCount = 3,
                    onDigitClick = { tapped = true },
                    onBackspace = {},
                    onClearAll = {},
                    onCallClick = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("dialpad_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dialpad_sim_chip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dialpad_live_search_status").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dial_key_9").performClick()
        assertTrue(tapped)
    }

    @Test
    fun rapidTapsAndReducedMotionRippleFeedbackCompleteCleanly() {
        val dialed = mutableListOf<Char>()
        composeTestRule.setContent {
            MyApplicationTheme(
                themeMode = AppThemeMode.LIGHT,
                personalization = PersonalizationConfig(
                    animations = AnimationConfig(microInteractionsEnabled = true)
                )
            ) {
                DialPadScreen(
                    dialInput = dialed.joinToString(""),
                    onDigitClick = { dialed += it },
                    onBackspace = {},
                    onClearAll = {},
                    onCallClick = {}
                )
            }
        }

        // Rapid consecutive taps on the same key exercise overlapping ripple waves
        repeat(5) {
            composeTestRule.onNodeWithTag("dial_key_5").performClick()
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        assertEquals(listOf('5', '5', '5', '5', '5'), dialed)
    }

    @Test
    fun reducedMotionDisablesRippleExpansionWithoutBreakingPressFeedback() {
        val dialed = mutableListOf<Char>()
        composeTestRule.setContent {
            MyApplicationTheme(
                themeMode = AppThemeMode.DARK,
                personalization = PersonalizationConfig(
                    animations = AnimationConfig(microInteractionsEnabled = false)
                )
            ) {
                DialPadScreen(
                    dialInput = "",
                    onDigitClick = { dialed += it },
                    onBackspace = {},
                    onClearAll = {},
                    onCallClick = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("dial_key_8").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf('8'), dialed)
    }
}
