package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telecom.Call
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.model.CallButtonCustomizationPolicy
import com.example.model.ContactItem
import com.example.model.PhoneNumberEntry
import com.example.telecom.AutoCleanupPolicy
import com.example.telecom.AutoRecordingRule
import com.example.telecom.CallRecordingAudioFormat
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallRecordingSessionState
import com.example.telecom.CallRecordingStorageLocation
import com.example.telecom.RecordingAvailabilityLevel
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.CallRecordingSettingsScreen
import com.example.ui.screens.LiveCallRecordingBanner
import com.example.ui.screens.TopCallRecordingStatusBadge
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CallRecordingSystemRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        context = application
        CallRecordingManager.stopRecording()
        CallRecordingManager.stopPlayback()
        CallRecordingManager.clearAutoRecordTrackingForCall()
        context.getSharedPreferences("color_dialer_call_recording_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        val internalDir = File(context.filesDir, "CallRecordings")
        if (internalDir.exists()) {
            internalDir.deleteRecursively()
        }
        CallRecordingManager.initialize(context)
    }

    @Test
    fun autoCallRecordingRulesPersistAndEvaluateAllSelectedAndUnknownNumbers() {
        val initial = CallRecordingManager.sessionState.value
        assertFalse(initial.autoRecordEnabled)
        // Transparent consent-based recording is default: audible notice ON, confirmation dialog always required
        assertTrue(initial.announceConsentEnabled)
        assertFalse(initial.silentInstantStartEnabled)

        // Disabled auto-record returns false for all callers
        assertFalse(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+91 98765 43210",
                displayName = "Priya",
                isUnknownNumber = false
            )
        )

        // 1. ALL_SUPPORTED_CALLS
        CallRecordingManager.setAutoRecordEnabled(context, true)
        CallRecordingManager.setAutoRecordRule(context, AutoRecordingRule.ALL_SUPPORTED_CALLS)
        assertTrue(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+91 98765 43210",
                displayName = "Priya",
                isUnknownNumber = false
            )
        )
        assertTrue(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+1 555-0199",
                displayName = null,
                isUnknownNumber = true
            )
        )

        // 2. UNKNOWN_NUMBERS
        CallRecordingManager.setAutoRecordRule(context, AutoRecordingRule.UNKNOWN_NUMBERS)
        assertFalse(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+91 98765 43210",
                displayName = "Priya",
                isUnknownNumber = false
            )
        )
        assertTrue(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+1 555-0199",
                displayName = null,
                isUnknownNumber = true
            )
        )

        // 3. SELECTED_CONTACTS (normalizes country-code & formatting differences)
        CallRecordingManager.setAutoRecordRule(context, AutoRecordingRule.SELECTED_CONTACTS)
        assertTrue(CallRecordingManager.addAutoRecordContact(context, "Priya", "+91 98765 43210"))
        // Duplicate number should not be added twice
        assertFalse(CallRecordingManager.addAutoRecordContact(context, "Priya Duplicate", "9876543210"))

        assertTrue(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "98765-43210",
                displayName = "Priya",
                isUnknownNumber = false
            )
        )
        assertFalse(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+91 11111 22222",
                displayName = "Other",
                isUnknownNumber = false
            )
        )

        // Persistence across reload
        CallRecordingManager.initialize(context)
        val reloaded = CallRecordingManager.sessionState.value
        assertTrue(reloaded.autoRecordEnabled)
        assertEquals(AutoRecordingRule.SELECTED_CONTACTS, reloaded.autoRecordRule)
        assertEquals(1, reloaded.autoRecordSelectedContacts.size)

        // Removing selected contact updates rule evaluation immediately
        val ruleId = reloaded.autoRecordSelectedContacts.first().id
        CallRecordingManager.removeAutoRecordContact(context, ruleId)
        assertFalse(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+91 98765 43210",
                displayName = "Priya",
                isUnknownNumber = false
            )
        )

        // Master switch OFF overrides auto recording
        CallRecordingManager.setAutoRecordRule(context, AutoRecordingRule.ALL_SUPPORTED_CALLS)
        CallRecordingManager.setFeatureEnabled(context, false)
        assertFalse(
            CallRecordingManager.shouldAutoRecordCall(
                phoneNumber = "+91 98765 43210",
                displayName = "Priya",
                isUnknownNumber = false
            )
        )
    }

    @Test
    fun audioFormatSelectionStorageProtectionAndAutoCleanupPoliciesWorkAndPersist() {
        // Android version format support matrix
        val api28Formats = CallRecordingAudioFormat.supportedFormats(Build.VERSION_CODES.P)
        assertEquals(
            listOf(CallRecordingAudioFormat.M4A_AAC, CallRecordingAudioFormat.THREE_GP_AMR_WB),
            api28Formats
        )
        assertFalse(CallRecordingAudioFormat.OGG_OPUS.isSupported(Build.VERSION_CODES.P))
        assertTrue(CallRecordingAudioFormat.OGG_OPUS.isSupported(Build.VERSION_CODES.Q))
        assertEquals(3, CallRecordingAudioFormat.supportedFormats(36).size)

        // Format persistence
        CallRecordingManager.setAudioFormat(context, CallRecordingAudioFormat.OGG_OPUS)
        CallRecordingManager.initialize(context)
        assertEquals(
            CallRecordingAudioFormat.OGG_OPUS,
            CallRecordingManager.sessionState.value.selectedAudioFormat
        )

        // Default local private vault with .nomedia protection
        assertEquals(
            CallRecordingStorageLocation.APP_INTERNAL_PRIVATE,
            CallRecordingManager.sessionState.value.selectedStorage
        )
        val privateDir = CallRecordingManager.resolveRecordingDirectory(context)
        assertTrue(privateDir.absolutePath.startsWith(context.filesDir.absolutePath))
        assertTrue(File(privateDir, ".nomedia").exists())

        // Seed 3 verified recordings at different ages to test Automatic Cleanup
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60L * 60L * 1000L
        val old40Days = CallRecordingManager.saveVerifiedInternalRecordingFile(
            context = context,
            phoneNumber = "+1 555-0101",
            displayName = "Old Caller",
            durationSeconds = 30L,
            timestampMillis = now - (40L * dayMs),
            audioFormat = CallRecordingAudioFormat.M4A_AAC
        )!!
        val old10Days = CallRecordingManager.saveVerifiedInternalRecordingFile(
            context = context,
            phoneNumber = "+1 555-0102",
            displayName = "Last Week Caller",
            durationSeconds = 45L,
            timestampMillis = now - (10L * dayMs),
            audioFormat = CallRecordingAudioFormat.THREE_GP_AMR_WB
        )!!
        val recent1Day = CallRecordingManager.saveVerifiedInternalRecordingFile(
            context = context,
            phoneNumber = "+1 555-0103",
            displayName = "Recent Caller",
            durationSeconds = 60L,
            timestampMillis = now - dayMs,
            audioFormat = CallRecordingAudioFormat.OGG_OPUS
        )!!

        assertEquals(3, CallRecordingManager.sessionState.value.savedRecordings.size)
        assertTrue(CallRecordingManager.sessionState.value.totalStorageUsedBytes >= 12_288L)

        // Apply DAYS_30 -> deletes 40-day-old file from disk & metadata
        CallRecordingManager.setAutoCleanupPolicy(context, AutoCleanupPolicy.DAYS_30)
        assertFalse(File(old40Days.filePath).exists())
        assertTrue(File(old10Days.filePath).exists())
        assertTrue(File(recent1Day.filePath).exists())
        assertEquals(2, CallRecordingManager.sessionState.value.savedRecordings.size)

        // Apply DAYS_7 -> deletes 10-day-old file too, keeping only the 1-day-old recording
        CallRecordingManager.setAutoCleanupPolicy(context, AutoCleanupPolicy.DAYS_7)
        assertFalse(File(old10Days.filePath).exists())
        assertTrue(File(recent1Day.filePath).exists())
        assertEquals(1, CallRecordingManager.sessionState.value.savedRecordings.size)
        assertEquals(recent1Day.id, CallRecordingManager.sessionState.value.savedRecordings.first().id)
    }

    @Test
    fun recordingVaultSupportsDisplayRenameDeleteConfirmationAndShareWithMimeType() {
        val saved = CallRecordingManager.saveVerifiedInternalRecordingFile(
            context = context,
            phoneNumber = "+91 98765 43210",
            displayName = "Aarav Patel",
            isIncoming = true,
            durationSeconds = 95L,
            audioFormat = CallRecordingAudioFormat.OGG_OPUS
        )!!

        val sampleContacts = listOf(
            ContactItem(
                id = 1L,
                lookupKey = "k1",
                displayName = "Dr. Meera",
                phones = listOf(
                    PhoneNumberEntry(
                        dataId = 10L,
                        number = "+1 267-380-0111",
                        normalizedNumber = "+12673800111",
                        typeLabel = "Mobile",
                        isDefault = true
                    )
                )
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                CallRecordingSettingsScreen(
                    onBack = {},
                    contacts = sampleContacts
                )
            }
        }

        // Scroll LazyColumn to Recording Vault card and verify Contact Name, Phone Number & Duration
        composeTestRule.onNodeWithTag("call_recording_settings_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_recording_settings_list")
            .performScrollToNode(hasTestTag("saved_recording_card_${saved.id}"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("saved_recording_card_${saved.id}").assertIsDisplayed()
        composeTestRule.onNodeWithText("Aarav Patel").assertIsDisplayed()
        composeTestRule.onNodeWithText("+91 98765 43210").assertIsDisplayed()

        // Verify Rename via UI dialog
        composeTestRule.onNodeWithTag("recording_rename_${saved.id}").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("recording_rename_input").performTextClearance()
        composeTestRule.onNodeWithTag("recording_rename_input").performTextInput("Client Sync Call")
        composeTestRule.onNodeWithTag("recording_rename_save_btn").performClick()
        composeTestRule.waitUntil(3_000L) {
            CallRecordingManager.sessionState.value.savedRecordings.firstOrNull()?.title == "Client Sync Call"
        }

        CallRecordingManager.initialize(context)
        assertEquals("Client Sync Call", CallRecordingManager.sessionState.value.savedRecordings.first().title)

        // Verify Share launches chooser wrapping ACTION_SEND with FileProvider URI & audio/ogg MIME
        composeTestRule.onNodeWithTag("recording_share_${saved.id}").performClick()
        composeTestRule.waitForIdle()
        val chooserIntent = Shadows.shadowOf(application).nextStartedActivity
        assertNotNull(chooserIntent)
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        @Suppress("DEPRECATION")
        val targetShareIntent = chooserIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetShareIntent)
        assertEquals(Intent.ACTION_SEND, targetShareIntent!!.action)
        assertEquals("audio/ogg", targetShareIntent.type)
        assertTrue((targetShareIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val streamUri = targetShareIntent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertNotNull(streamUri)
        assertEquals("${context.packageName}.fileprovider", streamUri!!.authority)

        // Verify Delete requires confirmation: Cancel preserves file, Confirm deletes file & entry
        composeTestRule.onNodeWithTag("recording_delete_${saved.id}").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("recording_delete_cancel_btn").performClick()
        composeTestRule.waitForIdle()
        assertTrue(File(saved.filePath).exists())
        assertEquals(1, CallRecordingManager.sessionState.value.savedRecordings.size)

        composeTestRule.onNodeWithTag("recording_delete_${saved.id}").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("recording_delete_confirm_btn").performClick()
        composeTestRule.waitUntil(3_000L) {
            !File(saved.filePath).exists() && CallRecordingManager.sessionState.value.savedRecordings.isEmpty()
        }
        assertFalse(File(saved.filePath).exists())
        assertEquals(0, CallRecordingManager.sessionState.value.savedRecordings.size)
    }

    @Test
    fun autoCallRecordingAndRecordingSettingsUiDialogsWork() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CallRecordingSettingsScreen(onBack = {})
            }
        }

        // Toggle Auto Call Recording ON and select Selected Contacts rule
        composeTestRule.onNodeWithTag("call_recording_auto_toggle").performClick()
        composeTestRule.waitUntil(3_000L) {
            CallRecordingManager.sessionState.value.autoRecordEnabled
        }
        assertTrue(CallRecordingManager.sessionState.value.autoRecordEnabled)

        composeTestRule.onNodeWithTag("auto_record_rule_SELECTED_CONTACTS").performClick()
        composeTestRule.waitUntil(3_000L) {
            CallRecordingManager.sessionState.value.autoRecordRule == AutoRecordingRule.SELECTED_CONTACTS
        }
        assertEquals(
            AutoRecordingRule.SELECTED_CONTACTS,
            CallRecordingManager.sessionState.value.autoRecordRule
        )

        // Add a contact via Selected Contacts dialog
        composeTestRule.onNodeWithTag("auto_record_manage_contacts_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("auto_record_contacts_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auto_record_manual_name_input").performTextInput("Office Line")
        composeTestRule.onNodeWithTag("auto_record_manual_number_input").performTextInput("+1 555-0199")
        composeTestRule.onNodeWithTag("auto_record_manual_add_btn").performClick()
        composeTestRule.waitUntil(3_000L) {
            CallRecordingManager.sessionState.value.autoRecordSelectedContacts.size == 1
        }
        composeTestRule.onNodeWithText("Done").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, CallRecordingManager.sessionState.value.autoRecordSelectedContacts.size)

        // Scroll to Format & Cleanup settings and update both via dialogs
        composeTestRule.onNodeWithTag("call_recording_settings_list")
            .performScrollToNode(hasTestTag("call_recording_format_row"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_recording_format_row").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_recording_format_option_THREE_GP_AMR_WB").performClick()
        composeTestRule.waitUntil(3_000L) {
            CallRecordingManager.sessionState.value.selectedAudioFormat == CallRecordingAudioFormat.THREE_GP_AMR_WB
        }
        assertEquals(
            CallRecordingAudioFormat.THREE_GP_AMR_WB,
            CallRecordingManager.sessionState.value.selectedAudioFormat
        )

        composeTestRule.onNodeWithTag("call_recording_settings_list")
            .performScrollToNode(hasTestTag("call_recording_cleanup_row"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_recording_cleanup_row").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_recording_cleanup_option_DAYS_30").performClick()
        composeTestRule.waitUntil(3_000L) {
            CallRecordingManager.sessionState.value.autoCleanupPolicy == AutoCleanupPolicy.DAYS_30
        }
        assertEquals(
            AutoCleanupPolicy.DAYS_30,
            CallRecordingManager.sessionState.value.autoCleanupPolicy
        )

        // Privacy & Security card is displayed
        composeTestRule.onNodeWithTag("call_recording_settings_list")
            .performScrollToNode(hasTestTag("call_recording_privacy_security_card"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("call_recording_privacy_security_card").assertIsDisplayed()
    }

    @Test
    fun manualRecordingRespectsPermissionsCompatibilityAndNeverSimulatesFakeRecording() {
        // Developer testing mode keeps ads completely disabled
        assertTrue(CallButtonCustomizationPolicy.isAdFreeDeveloperMode())

        // Without RECORD_AUDIO permission, capability report honestly flags PERMISSION_REQUIRED
        val report = CallRecordingManager.inspectDeviceCapabilities(context)
        assertFalse(report.hasRecordAudioPermission)
        assertFalse(report.twoWayAudioAvailable)
        assertEquals(RecordingAvailabilityLevel.PERMISSION_REQUIRED, report.availabilityLevel)
        assertTrue(report.oemRestrictionSummary.contains("CAPTURE_AUDIO_OUTPUT"))

        // Starting recording without permission must NOT simulate active recording or create files
        CallRecordingManager.startRecordingWithConsent(
            context = context,
            callId = "call_no_perm_1",
            phoneNumber = "+91 98765 43210",
            displayName = "Aarav",
            isIncoming = false,
            isCallActiveOverride = true
        )
        val stateAfterDenied = CallRecordingManager.sessionState.value
        assertFalse(stateAfterDenied.isRecordingActive)
        assertTrue(
            stateAfterDenied.lastErrorOrRestrictionMessage.orEmpty().contains("RECORD_AUDIO")
        )
        assertEquals(0, stateAfterDenied.savedRecordings.size)

        // ActiveCallScreen Record button + live duration indicators render cleanly
        val activeCallState = ActiveCallUiState(
            callId = "call_rec_ui_1",
            number = "+91 98765 43210",
            displayName = "Aarav",
            state = Call.STATE_ACTIVE,
            canHold = true,
            isRecordingActive = true,
            connectTimeMillis = System.currentTimeMillis() - 65_000L
        )
        val simulatedUiRecordingState = CallRecordingSessionState(
            isRecordingActive = true,
            elapsedSeconds = 65L,
            audioSourceLabel = "VOICE_COMMUNICATION (Mic)"
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                androidx.compose.foundation.layout.Column {
                    LiveCallRecordingBanner(
                        recordingState = simulatedUiRecordingState,
                        onStopRecording = {}
                    )
                    ActiveCallScreen(
                        callState = activeCallState,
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
        }

        composeTestRule.onNodeWithTag("top_call_recording_status_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("· 00:00").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_call_recording_indicator").assertIsDisplayed()
        composeTestRule.onNodeWithText("REC 01:05").assertIsDisplayed()
        composeTestRule.onNodeWithTag("call_btn_record").assertIsDisplayed().assertIsEnabled()
    }
}
