package com.example

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.DialerRepository
import com.example.model.ContactItem
import com.example.model.PhoneNumberEntry
import com.example.model.SpeedDialEntry
import com.example.ui.screens.CallsTabScreen
import com.example.ui.screens.SpeedDialSettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpeedDialRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var repository: DialerRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("color_dialer_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("color_dialer_prefs_v1", Context.MODE_PRIVATE).edit().clear().commit()
        repository = DialerRepository(context)
    }

    @Test
    fun repositoryPersistsAllDigitsOneThroughNineAndIgnoresOutOfRangeKeys() {
        for (digit in 1..9) {
            repository.saveSpeedDialEntry(
                SpeedDialEntry(
                    digit = digit,
                    phoneNumber = "+91987654321$digit",
                    contactName = "Contact $digit",
                    contactId = digit.toLong()
                )
            )
        }
        // Out of range keys should be ignored
        repository.saveSpeedDialEntry(SpeedDialEntry(digit = 0, phoneNumber = "000"))
        repository.saveSpeedDialEntry(SpeedDialEntry(digit = 10, phoneNumber = "1010"))

        val loaded = repository.loadSpeedDialEntries()
        assertEquals(9, loaded.size)
        assertEquals("+919876543211", loaded[1]?.phoneNumber)
        assertEquals("Contact 1", loaded[1]?.contactName)
        assertEquals("+919876543219", loaded[9]?.phoneNumber)
        assertNull(loaded[0])
        assertNull(loaded[10])

        val afterClear = repository.clearSpeedDialEntry(1)
        assertEquals(8, afterClear.size)
        assertNull(afterClear[1])
    }

    @Test
    fun repositoryMigratesLegacyPrefSpeedDialNumbersOnce() {
        context.getSharedPreferences("color_dialer_prefs_v1", Context.MODE_PRIVATE)
            .edit()
            .putString("pref_speed_dial_3", "+15551234567")
            .commit()

        val migrated = repository.loadSpeedDialEntries()
        assertEquals("+15551234567", migrated[3]?.phoneNumber)

        val legacyRemaining = context.getSharedPreferences("color_dialer_prefs_v1", Context.MODE_PRIVATE)
            .getString("pref_speed_dial_3", null)
        assertNull(legacyRemaining)
    }

    @Test
    fun settingsScreenAssignsContactToDigitOneAndMultiNumberContactToDigitNine() {
        val sampleContacts = listOf(
            ContactItem(
                id = 101L,
                displayName = "Aarav Patel",
                phones = listOf(PhoneNumberEntry(dataId = 1L, number = "+919800001111", isDefault = true))
            ),
            ContactItem(
                id = 202L,
                displayName = "Meera Shah",
                phones = listOf(
                    PhoneNumberEntry(dataId = 2L, number = "+919800002222", typeLabel = "Mobile", isDefault = true),
                    PhoneNumberEntry(dataId = 3L, number = "+919800003333", typeLabel = "Work")
                )
            )
        )
        val assignedCalls = mutableListOf<Triple<Int, String, String>>()
        val clearedDigits = mutableListOf<Int>()

        composeTestRule.setContent {
            MaterialTheme {
                SpeedDialSettingsScreen(
                    speedDialEntries = mapOf(
                        5 to SpeedDialEntry(digit = 5, phoneNumber = "+919999999999", contactName = "Mom")
                    ),
                    contacts = sampleContacts,
                    onBack = {},
                    onAssignSpeedDial = { digit, phone, name, _, _ ->
                        assignedCalls.add(Triple(digit, phone, name))
                    },
                    onClearSpeedDial = { digit -> clearedDigits.add(digit) }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Assign Aarav Patel to digit 1
        composeTestRule.onNodeWithTag("speed_dial_slot_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speed_dial_contact_item_101").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, assignedCalls.size)
        assertEquals(Triple(1, "+919800001111", "Aarav Patel"), assignedCalls.first())

        // Clear digit 5
        composeTestRule.onNodeWithTag("speed_dial_slots_list").performScrollToKey("speed_dial_slot_5")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speed_dial_clear_5").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(5), clearedDigits)

        // Assign Work number of multi-number contact Meera Shah to digit 9
        composeTestRule.onNodeWithTag("speed_dial_slots_list").performScrollToKey("speed_dial_slot_9")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speed_dial_slot_9").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speed_dial_contact_search_input").performTextInput("Meera")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speed_dial_contact_item_202").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speed_dial_phone_option_+919800003333").performClick()
        composeTestRule.waitForIdle()

        assertEquals(Triple(9, "+919800003333", "Meera Shah"), assignedCalls.last())
    }

    @Test
    fun dialerPadLongPressPlacesCallForAssignedDigitsAndPromptsForUnassignedDigits() {
        val placedCalls = mutableListOf<String>()
        val openedSettingsForDigits = mutableListOf<Int>()

        val speedDials = mapOf(
            1 to SpeedDialEntry(digit = 1, phoneNumber = "+919811111111", contactName = "Home"),
            7 to SpeedDialEntry(digit = 7, phoneNumber = "+919877777777", contactName = "Office")
        )

        composeTestRule.setContent {
            MaterialTheme {
                CallsTabScreen(
                    callLogs = emptyList(),
                    contacts = emptyList(),
                    dialInput = "",
                    formattedDialInput = "",
                    isDialPadExpanded = true,
                    hasCallLogPermission = true,
                    isDefaultDialer = true,
                    onDialDigit = {},
                    onSetDialInput = {},
                    onBackspace = {},
                    onClearDialInput = {},
                    onToggleDialPad = {},
                    onPlaceCall = { number -> placedCalls.add(number) },
                    onOpenCallDetails = {},
                    onOpenContactDetails = {},
                    onDeleteCallLogItem = {},
                    onClearAllCallHistory = {},
                    onCreateContactWithNumber = {},
                    onOpenSettings = {},
                    onOpenBlockedNumbers = {},
                    onRequestCallLogPermission = {},
                    onRequestDefaultDialerRole = {},
                    speedDialEntries = speedDials,
                    onOpenSpeedDialSettings = { digit -> openedSettingsForDigits.add(digit) }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Assigned badges visible on keys 1 and 7
        composeTestRule.onNodeWithTag("dial_key_speed_dial_badge_1", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("dial_key_speed_dial_badge_7", useUnmergedTree = true).assertIsDisplayed()

        // Long-press key 1 -> triggers call directly
        composeTestRule.onNodeWithTag("dial_key_1").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("+919811111111"), placedCalls)

        // Long-press key 7 -> triggers call directly
        composeTestRule.onNodeWithTag("dial_key_7").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("+919811111111", "+919877777777"), placedCalls)

        // Long-press unassigned key 4 -> prompts to assign without placing a call
        composeTestRule.onNodeWithTag("dial_key_4").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Speed dial key 4").assertIsDisplayed()
        composeTestRule.onNodeWithTag("speed_dial_prompt_assign_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals(2, placedCalls.size)
        assertTrue(openedSettingsForDigits.contains(4))
    }
}
