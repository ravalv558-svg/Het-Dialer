package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import android.telecom.Call
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.model.ContactItem
import com.example.model.PhoneNumberEntry
import com.example.telecom.WhatsAppIntegrationHelper
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.ContactDetailScreen
import com.example.ui.theme.MyApplicationTheme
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class WhatsAppVideoIntegrationRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        context = application
    }

    private fun installFakeWhatsApp(registerClickToChatHandler: Boolean) {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val pkgInfo = PackageInfo().apply {
            packageName = WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME
            applicationInfo = ApplicationInfo().apply {
                packageName = WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME
                enabled = true
            }
        }
        shadowPm.installPackage(pkgInfo)

        if (registerClickToChatHandler) {
            val component = ComponentName(
                WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME,
                "com.whatsapp.Conversation"
            )
            val activityInfo = ActivityInfo().apply {
                packageName = WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME
                name = component.className
                exported = true
                enabled = true
                applicationInfo = pkgInfo.applicationInfo
            }
            shadowPm.addOrUpdateActivity(activityInfo)
            val filter = IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("https")
                addDataAuthority("wa.me", null)
            }
            shadowPm.addIntentFilterForActivity(component, filter)
        }
    }

    @Test
    fun validateInternationalNumberNormalizesConfirmedIndianMobileNumbersWithoutDuplication() {
        val indiaByLocation = WhatsAppIntegrationHelper.CountryMetadata(locationLabel = "India")
        val indiaByState = WhatsAppIntegrationHelper.CountryMetadata(locationLabel = "Gujarat, India")
        val indiaByIso = WhatsAppIntegrationHelper.CountryMetadata(countryIso = "IN")
        val indiaByAddress = WhatsAppIntegrationHelper.CountryMetadata(address = "Ahmedabad, Gujarat")
        val indiaByCallLog = WhatsAppIntegrationHelper.CountryMetadata(callLogLocation = "Mumbai, India")

        val tenDigit = WhatsAppIntegrationHelper.validateInternationalNumber("98765 43210", indiaByLocation)
        assertTrue(tenDigit is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("919876543210", (tenDigit as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val startingWithSix = WhatsAppIntegrationHelper.validateInternationalNumber("61234-56789", indiaByState)
        assertTrue(startingWithSix is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("916123456789", (startingWithSix as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val withLeadingZero = WhatsAppIntegrationHelper.validateInternationalNumber("09876543210", indiaByIso)
        assertTrue(withLeadingZero is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("919876543210", (withLeadingZero as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        // Never duplicate +91 when already prefixed with 91 or +91
        val alreadyPrefixedNoPlus = WhatsAppIntegrationHelper.validateInternationalNumber("919876543210", indiaByAddress)
        assertTrue(alreadyPrefixedNoPlus is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("919876543210", (alreadyPrefixedNoPlus as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val alreadyPrefixedWithPlus = WhatsAppIntegrationHelper.validateInternationalNumber("+91 98765 43210", indiaByCallLog)
        assertTrue(alreadyPrefixedWithPlus is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("919876543210", (alreadyPrefixedWithPlus as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        // Non-mobile 10-digit number starting with 2 does not blindly prepend +91
        val nonMobileIndia = WhatsAppIntegrationHelper.validateInternationalNumber("2212345678", indiaByLocation)
        assertTrue(nonMobileIndia is WhatsAppIntegrationHelper.NumberValidationResult.MissingCountryCode)
    }

    @Test
    fun validateInternationalNumberPreservesExistingInternationalPrefixesAndSupportsOtherConfirmedCountries() {
        val indiaMetadata = WhatsAppIntegrationHelper.CountryMetadata(locationLabel = "India")

        // Explicit international prefixes are ALWAYS preserved even if metadata says another country
        val usExplicit = WhatsAppIntegrationHelper.validateInternationalNumber("+1 (267) 380-0123", indiaMetadata)
        assertTrue(usExplicit is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("12673800123", (usExplicit as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val zeroZero = WhatsAppIntegrationHelper.validateInternationalNumber("0091 98765-43210", indiaMetadata)
        assertTrue(zeroZero is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("919876543210", (zeroZero as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val withBidi = WhatsAppIntegrationHelper.validateInternationalNumber("\u202A+44 7700 900077\u202C")
        assertTrue(withBidi is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("447700900077", (withBidi as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        // Other confirmed countries via reliable metadata
        val usByMetadata = WhatsAppIntegrationHelper.validateInternationalNumber(
            rawNumber = "267-380-0123",
            countryMetadata = WhatsAppIntegrationHelper.CountryMetadata(locationLabel = "United States")
        )
        assertTrue(usByMetadata is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("12673800123", (usByMetadata as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val usAlreadyPrefixed = WhatsAppIntegrationHelper.validateInternationalNumber(
            rawNumber = "12673800123",
            countryMetadata = WhatsAppIntegrationHelper.CountryMetadata(countryIso = "US")
        )
        assertTrue(usAlreadyPrefixed is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("12673800123", (usAlreadyPrefixed as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val ukByMetadata = WhatsAppIntegrationHelper.validateInternationalNumber(
            rawNumber = "07700 900077",
            countryMetadata = WhatsAppIntegrationHelper.CountryMetadata(address = "London, United Kingdom")
        )
        assertTrue(ukByMetadata is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("447700900077", (ukByMetadata as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val uaeByMetadata = WhatsAppIntegrationHelper.validateInternationalNumber(
            rawNumber = "050 123 4567",
            countryMetadata = WhatsAppIntegrationHelper.CountryMetadata(locationLabel = "Dubai")
        )
        assertTrue(uaeByMetadata is WhatsAppIntegrationHelper.NumberValidationResult.Valid)
        assertEquals("971501234567", (uaeByMetadata as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        // User-supplied country code never duplicates an already present country code
        val userProvidedIndia = WhatsAppIntegrationHelper.validateInternationalNumber(
            rawNumber = "98765 43210",
            userProvidedCountryCode = "+91"
        )
        assertEquals("919876543210", (userProvidedIndia as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)

        val userProvidedNoDup = WhatsAppIntegrationHelper.validateInternationalNumber(
            rawNumber = "919876543210",
            userProvidedCountryCode = "91"
        )
        assertEquals("919876543210", (userProvidedNoDup as WhatsAppIntegrationHelper.NumberValidationResult.Valid).e164Digits)
    }

    @Test
    fun validateInternationalNumberNeverGuessesMissingOrAmbiguousCountryAndRejectsInvalidNumbers() {
        // Missing country metadata must NEVER guess
        assertTrue(
            WhatsAppIntegrationHelper.validateInternationalNumber("98765 43210") is
                WhatsAppIntegrationHelper.NumberValidationResult.MissingCountryCode
        )
        assertTrue(
            WhatsAppIntegrationHelper.validateInternationalNumber("267-380-0123") is
                WhatsAppIntegrationHelper.NumberValidationResult.MissingCountryCode
        )
        assertTrue(
            WhatsAppIntegrationHelper.validateInternationalNumber("09876543210") is
                WhatsAppIntegrationHelper.NumberValidationResult.MissingCountryCode
        )

        // Ambiguous conflicting metadata must NEVER guess
        val ambiguousMetadata = WhatsAppIntegrationHelper.CountryMetadata(
            locationLabel = "India",
            address = "London, United Kingdom"
        )
        assertEquals(
            WhatsAppIntegrationHelper.CountryResolution.Ambiguous,
            WhatsAppIntegrationHelper.resolveConfirmedCountry(ambiguousMetadata)
        )
        val ambiguousResult = WhatsAppIntegrationHelper.validateInternationalNumber("98765 43210", ambiguousMetadata)
        assertTrue(ambiguousResult is WhatsAppIntegrationHelper.NumberValidationResult.MissingCountryCode)
        assertTrue(
            (ambiguousResult as WhatsAppIntegrationHelper.NumberValidationResult.MissingCountryCode)
                .message.contains("ambiguous", ignoreCase = true)
        )

        // Invalid numbers
        val invalidInputs = listOf(
            null,
            "",
            "   ",
            "Unknown number",
            "+0123456789",
            "123",
            "+123456",
            "abc",
            "+12+3456789",
            "+1234567890123456"
        )
        invalidInputs.forEach { raw ->
            assertTrue(
                "Expected InvalidNumber for '$raw'",
                WhatsAppIntegrationHelper.validateInternationalNumber(raw) is
                    WhatsAppIntegrationHelper.NumberValidationResult.InvalidNumber
            )
        }
    }

    @Test
    fun openWhatsAppChatChecksInstallationIntentResolutionAndHonestVideoGuidance() {
        // 1. WhatsApp not installed -> graceful NotInstalled, no browser fallback intent (even if country code missing)
        assertFalse(WhatsAppIntegrationHelper.isWhatsAppInstalled(context))
        val notInstalled = WhatsAppIntegrationHelper.openWhatsAppChat(
            context = context,
            rawNumber = "98765 43210",
            forVideoCall = true
        )
        assertTrue(notInstalled is WhatsAppIntegrationHelper.LaunchResult.NotInstalled)
        assertNull(Shadows.shadowOf(application).nextStartedActivity)

        // 2. WhatsApp installed without wa.me intent handler -> IntentUnsupported
        installFakeWhatsApp(registerClickToChatHandler = false)
        assertTrue(WhatsAppIntegrationHelper.isWhatsAppInstalled(context))
        val unsupported = WhatsAppIntegrationHelper.openWhatsAppChat(
            context = context,
            rawNumber = "+91 98765 43210",
            forVideoCall = true
        )
        assertTrue(unsupported is WhatsAppIntegrationHelper.LaunchResult.IntentUnsupported)
        assertNull(Shadows.shadowOf(application).nextStartedActivity)

        // 3. WhatsApp installed with Click-to-Chat handler -> opens https://wa.me/<digits> in com.whatsapp
        installFakeWhatsApp(registerClickToChatHandler = true)
        val missingCc = WhatsAppIntegrationHelper.openWhatsAppChat(
            context = context,
            rawNumber = "98765 43210",
            forVideoCall = true
        )
        assertTrue(missingCc is WhatsAppIntegrationHelper.LaunchResult.MissingCountryCode)
        assertNull(Shadows.shadowOf(application).nextStartedActivity)

        val opened = WhatsAppIntegrationHelper.openWhatsAppChat(
            context = context,
            rawNumber = "98765 43210",
            forVideoCall = true,
            countryMetadata = WhatsAppIntegrationHelper.CountryMetadata(locationLabel = "India")
        )
        assertTrue(opened is WhatsAppIntegrationHelper.LaunchResult.OpenedChat)
        val openedResult = opened as WhatsAppIntegrationHelper.LaunchResult.OpenedChat
        assertEquals(Uri.parse("https://wa.me/919876543210"), openedResult.uri)
        assertTrue(openedResult.message.contains("Tap the Video Call button inside WhatsApp"))

        val launchedIntent = Shadows.shadowOf(application).nextStartedActivity
        assertNotNull(launchedIntent)
        assertEquals(Intent.ACTION_VIEW, launchedIntent.action)
        assertEquals(WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME, launchedIntent.`package`)
        assertEquals(Uri.parse("https://wa.me/919876543210"), launchedIntent.data)
    }

    @Test
    fun contactProfileVideoDirectlyOpensWhatsAppWithoutIntermediateDialogAndPreservesSavedNumber() {
        installFakeWhatsApp(registerClickToChatHandler = true)

        var meetRequestedNumber: String? = null
        val indianContact = ContactItem(
            id = 42L,
            lookupKey = "lookup_42",
            displayName = "Priya Sharma",
            phones = listOf(
                PhoneNumberEntry(
                    dataId = 101L,
                    number = "98765 43210",
                    normalizedNumber = "+919876543210",
                    typeLabel = "Mobile",
                    location = "Gujarat, India",
                    isDefault = true
                )
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ContactDetailScreen(
                    contact = indianContact,
                    contactCallLogs = emptyList(),
                    isSavedContact = true,
                    onBack = {},
                    onPlaceCall = {},
                    onSendSms = {},
                    onStartVideoCall = { num, _ -> meetRequestedNumber = num },
                    onStartMeetVideoCall = { _, _ -> },
                    onStartCarrierVideoCall = { _, _ -> },
                    onToggleFavorite = {},
                    onEditContact = {},
                    onSetDefaultNumber = {},
                    onDeleteContact = {}
                )
            }
        }

        // Single tap on Contact Profile -> Video directly opens WhatsApp chat with +91 prepended
        composeTestRule.onNodeWithTag("detail_card_video").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        // No intermediate video options chooser dialog (Google Meet / Carrier ViLTE removed from Video button)
        composeTestRule.onNodeWithTag("contact_video_options_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("contact_video_option_meet").assertDoesNotExist()
        composeTestRule.onNodeWithTag("contact_video_option_carrier_vilte").assertDoesNotExist()
        composeTestRule.onNodeWithTag("contact_whatsapp_country_code_dialog").assertDoesNotExist()

        val startedIntent = Shadows.shadowOf(application).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals(WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME, startedIntent.`package`)
        assertEquals(Uri.parse("https://wa.me/919876543210"), startedIntent.data)

        // Original saved contact number is never modified
        assertEquals("98765 43210", indianContact.phones.first().number)

        // Separate Google Meet connected card remains preserved
        composeTestRule.onNodeWithTag("contact_detail_scroll").performScrollToKey("meet_connected_card")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Video call 98765 43210 on Meet").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals("98765 43210", meetRequestedNumber)
    }

    @Test
    fun contactProfileVideoShowsClearMessageWhenWhatsAppNotInstalledAndNeverFallsBackToBrowser() {
        val contact = ContactItem(
            id = 44L,
            lookupKey = "lookup_44",
            displayName = "Rohan Mehta",
            phones = listOf(
                PhoneNumberEntry(
                    dataId = 104L,
                    number = "+91 98765 43210",
                    normalizedNumber = "+919876543210",
                    typeLabel = "Mobile",
                    location = "India",
                    isDefault = true
                )
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ContactDetailScreen(
                    contact = contact,
                    contactCallLogs = emptyList(),
                    isSavedContact = true,
                    onBack = {},
                    onPlaceCall = {},
                    onSendSms = {},
                    onStartVideoCall = { _, _ -> },
                    onToggleFavorite = {},
                    onEditContact = {},
                    onSetDefaultNumber = {},
                    onDeleteContact = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("detail_card_video").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("contact_video_options_dialog").assertDoesNotExist()
        assertNull(Shadows.shadowOf(application).nextStartedActivity)
        composeTestRule.onNodeWithText("WhatsApp is not installed on this device.").assertIsDisplayed()
    }

    @Test
    fun contactProfileVideoPromptsForMissingCountryCodeWithoutGuessingOrModifyingContact() {
        installFakeWhatsApp(registerClickToChatHandler = true)

        val contactWithoutCountryMetadata = ContactItem(
            id = 43L,
            lookupKey = "lookup_43",
            displayName = "Local Contact",
            phones = listOf(
                PhoneNumberEntry(
                    dataId = 102L,
                    number = "98765 43210",
                    normalizedNumber = "+919876543210", // Device locale inference must NOT be treated as confirmed country
                    typeLabel = "Mobile",
                    location = null,
                    isDefault = true
                )
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ContactDetailScreen(
                    contact = contactWithoutCountryMetadata,
                    contactCallLogs = emptyList(),
                    isSavedContact = true,
                    onBack = {},
                    onPlaceCall = {},
                    onSendSms = {},
                    onStartVideoCall = { _, _ -> },
                    onToggleFavorite = {},
                    onEditContact = {},
                    onSetDefaultNumber = {},
                    onDeleteContact = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("detail_card_video").performClick()
        composeTestRule.waitForIdle()

        // Must NOT launch WhatsApp with a guessed country code; asks user instead
        assertNull(Shadows.shadowOf(application).nextStartedActivity)
        composeTestRule.onNodeWithTag("contact_video_options_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("contact_whatsapp_country_code_dialog").assertIsDisplayed()

        // User enters +91 and confirms -> opens WhatsApp without mutating the saved contact
        composeTestRule.onNodeWithTag("contact_whatsapp_country_code_input").performTextInput("+91")
        composeTestRule.onNodeWithTag("contact_whatsapp_country_code_confirm").performClick()
        composeTestRule.waitForIdle()

        val startedIntent = Shadows.shadowOf(application).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals(WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME, startedIntent.`package`)
        assertEquals(Uri.parse("https://wa.me/919876543210"), startedIntent.data)
        assertEquals("98765 43210", contactWithoutCountryMetadata.phones.first().number)
    }

    @Test
    fun ongoingCallMoreVideoDirectlyOpensWhatsAppWithoutChooserDialog() {
        val callState = ActiveCallUiState(
            callId = "wa_ongoing_1",
            number = "98765 43210",
            displayName = "Aarav",
            locationLabel = "Gujarat, India",
            state = Call.STATE_ACTIVE,
            canHold = true,
            supportsVideo = true,
            connectTimeMillis = System.currentTimeMillis() - 10_000L
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = callState,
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

        // 1. WhatsApp NOT installed -> More -> Video shows clear message directly (no chooser dialog, no browser fallback)
        composeTestRule.onNodeWithTag("call_btn_more").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_btn_video").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ongoing_video_options_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ongoing_video_option_carrier_vilte").assertDoesNotExist()
        composeTestRule.onNodeWithTag("active_call_status_message").assertIsDisplayed()
        composeTestRule.onNodeWithText("WhatsApp is not installed on this device.").assertIsDisplayed()
        assertNull(Shadows.shadowOf(application).nextStartedActivity)

        // 2. WhatsApp installed -> More -> Video directly opens WhatsApp chat with +91 applied from confirmed India metadata
        installFakeWhatsApp(registerClickToChatHandler = true)
        composeTestRule.onNodeWithTag("call_btn_more").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_btn_video").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ongoing_video_options_dialog").assertDoesNotExist()
        val startedIntent = Shadows.shadowOf(application).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals(WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME, startedIntent.`package`)
        assertEquals(Uri.parse("https://wa.me/919876543210"), startedIntent.data)
        composeTestRule.onNodeWithText(
            "Opened WhatsApp chat. Tap the Video Call button inside WhatsApp to start a video call."
        ).assertIsDisplayed()
    }

    @Test
    fun ongoingCallMoreVideoPromptsForCountryCodeWhenMissingAndOpensWhatsApp() {
        installFakeWhatsApp(registerClickToChatHandler = true)

        val callState = ActiveCallUiState(
            callId = "wa_ongoing_missing_cc",
            number = "98765 43210",
            displayName = "Unknown Region Caller",
            locationLabel = null,
            state = Call.STATE_ACTIVE,
            canHold = true,
            supportsVideo = false,
            connectTimeMillis = System.currentTimeMillis() - 5_000L
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                ActiveCallScreen(
                    callState = callState,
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

        composeTestRule.onNodeWithTag("call_btn_more").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_btn_video").performClick()
        composeTestRule.waitForIdle()

        assertNull(Shadows.shadowOf(application).nextStartedActivity)
        composeTestRule.onNodeWithTag("ongoing_video_options_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ongoing_whatsapp_country_code_dialog").assertIsDisplayed()

        composeTestRule.onNodeWithTag("ongoing_whatsapp_country_code_input").performTextInput("+91")
        composeTestRule.onNodeWithTag("ongoing_whatsapp_country_code_confirm").performClick()
        composeTestRule.waitForIdle()

        val startedIntent = Shadows.shadowOf(application).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals(WhatsAppIntegrationHelper.WHATSAPP_PACKAGE_NAME, startedIntent.`package`)
        assertEquals(Uri.parse("https://wa.me/919876543210"), startedIntent.data)
    }
}
