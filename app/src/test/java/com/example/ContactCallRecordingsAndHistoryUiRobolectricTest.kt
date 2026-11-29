package com.example

import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppThemeMode
import com.example.model.CallDirection
import com.example.model.CallLogItem
import com.example.model.ContactItem
import com.example.model.PhoneNumberEntry
import com.example.telecom.CallPlaybackHandle
import com.example.telecom.CallRecordingManager
import com.example.telecom.IncomingCallPermissionStatus
import com.example.telecom.SavedCallRecording
import com.example.ui.screens.CallsTabScreen
import com.example.ui.screens.ContactDetailScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.After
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class ContactCallRecordingsAndHistoryUiRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var recordingsDir: File

    private val vijayContact = ContactItem(
        id = 101L,
        displayName = "Vijay",
        phones = listOf(
            PhoneNumberEntry(
                dataId = 1L,
                number = "+91 98765 43210",
                normalizedNumber = "+919876543210",
                typeLabel = "Mobile",
                isDefault = true
            ),
            PhoneNumberEntry(
                dataId = 2L,
                number = "+91 98111 22222",
                normalizedNumber = "+919811122222",
                typeLabel = "Work",
                isDefault = false
            )
        )
    )

    private val rinkuBhabhiContact = ContactItem(
        id = 202L,
        displayName = "Rinku Bhabhi",
        phones = listOf(
            PhoneNumberEntry(
                dataId = 3L,
                number = "+91 99887 76655",
                normalizedNumber = "+919988776655",
                typeLabel = "Mobile",
                isDefault = true
            )
        )
    )

    private val emptyRecordingsContact = ContactItem(
        id = 303L,
        displayName = "Neha Patel",
        phones = listOf(
            PhoneNumberEntry(
                dataId = 4L,
                number = "+91 90000 12345",
                normalizedNumber = "+919000012345",
                typeLabel = "Mobile",
                isDefault = true
            )
        )
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CallRecordingManager.stopRecording()
        CallRecordingManager.stopPlayback()
        CallRecordingManager.resetTestingHooks()
        context.getSharedPreferences("color_dialer_call_recording_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        recordingsDir = File(context.filesDir, "CallRecordings").apply {
            deleteRecursively()
            mkdirs()
        }
        CallRecordingManager.initialize(context)
    }

    @After
    fun tearDown() {
        CallRecordingManager.stopPlayback()
        CallRecordingManager.stopRecording()
        CallRecordingManager.resetTestingHooks()
    }

    private fun createValidRecordingFile(fileName: String): File {
        return File(recordingsDir, fileName).apply {
            val payload = ByteArray(4096) { idx -> (idx % 127).toByte() }
            // Write valid MP4 ftyp header so CallRecordingAudioValidator accepts it
            val ftyp = byteArrayOf(
                0x00, 0x00, 0x00, 0x18,
                'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
                'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte()
            )
            System.arraycopy(ftyp, 0, payload, 0, ftyp.size)
            writeBytes(payload)
        }
    }

    private fun makeRecording(
        id: String,
        phoneNumber: String,
        contactName: String?,
        timestampMillis: Long,
        durationSeconds: Long = 65L,
        filePath: String = createValidRecordingFile("$id.m4a").absolutePath
    ): SavedCallRecording {
        return SavedCallRecording(
            id = id,
            title = contactName ?: phoneNumber,
            phoneNumber = phoneNumber,
            contactName = contactName,
            callDirection = "Incoming",
            simLabel = "SIM 1 · Jio True5G — Jio",
            timestampMillis = timestampMillis,
            durationSeconds = durationSeconds,
            fileSizeBytes = 4096L,
            filePath = filePath,
            audioSourceUsed = "VOICE_COMMUNICATION",
            qualityLabel = "High (128 kbps)"
        )
    }

    // -------------------------------------------------------------------------
    // Task 1: Call History UI Cleanup (SIM badge removed, VoLTE & HD preserved)
    // -------------------------------------------------------------------------

    @Test
    fun task1_callHistoryRemovesOnlySimCarrierBadgeAndKeepsVoLteAndHdVisible() {
        val jioHdLog = CallLogItem(
            id = 501L,
            number = "+919876543210",
            formattedNumber = "+91 98765 43210",
            cachedName = "Vijay",
            contactId = vijayContact.id,
            timestamp = System.currentTimeMillis() - 60_000L,
            durationSeconds = 95L,
            direction = CallDirection.OUTGOING,
            isHd = true,
            geocodedLocation = "India",
            simLabel = "SIM 1 · Jio True5G — Jio",
            phoneAccountId = "sub_jio_1"
        )
        val grantedStatus = IncomingCallPermissionStatus(
            areNotificationsEnabled = true,
            hasPostNotificationsPermission = true,
            canUseFullScreenIntent = true,
            isIncomingCallChannelBlocked = false
        )

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                CallsTabScreen(
                    callLogs = listOf(jioHdLog),
                    contacts = listOf(vijayContact),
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
                    incomingCallPermissionStatus = grantedStatus
                )
            }
        }
        composeTestRule.waitForIdle()

        // Caller row, VoLTE, and HD remain visible
        composeTestRule.onNodeWithTag("call_log_row_501").assertIsDisplayed()
        composeTestRule.onNodeWithText("Vijay").assertIsDisplayed()
        composeTestRule.onNodeWithText("Vo", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("LTE", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("HD", useUnmergedTree = true).assertIsDisplayed()

        // Green SIM/carrier badge is removed from Call History
        composeTestRule.onAllNodesWithTag("call_log_sim_badge_501", useUnmergedTree = true)
            .assertCountEquals(0)
        composeTestRule.onAllNodesWithText("SIM 1 · Jio True5G — Jio", useUnmergedTree = true)
            .assertCountEquals(0)

        // Underlying CallLogItem SIM metadata stays untouched
        assertEquals("SIM 1 · Jio True5G — Jio", jioHdLog.simLabel)
        assertEquals("sub_jio_1", jioHdLog.phoneAccountId)
    }

    // -------------------------------------------------------------------------
    // Task 2: Strict Contact Isolation, Multi-Number Matching & Newest-First Sort
    // -------------------------------------------------------------------------

    @Test
    fun task2_strictContactIsolationMultiNumberMatchingAndNewestFirstOrdering() {
        val baseTime = 1_760_000_000_000L
        val allRecordings = listOf(
            // Vijay mobile (E.164), local domestic (no +91), trunk 0, and Vijay Work number
            makeRecording("vijay_1_oldest", "9876543210", "Vijay", baseTime + 1_000L),
            makeRecording("vijay_2_work", "+91 98111 22222", "Vijay", baseTime + 2_000L),
            makeRecording("vijay_3_trunk", "09876543210", "Vijay", baseTime + 3_000L),
            makeRecording("vijay_4_newest", "+919876543210", "Vijay", baseTime + 4_000L),
            // Rinku Bhabhi recordings — including one with a stale/wrong contactName="Vijay"
            makeRecording("rinku_1", "+91 99887 76655", "Rinku Bhabhi", baseTime + 5_000L),
            makeRecording("rinku_2_wrong_name", "9988776655", "Vijay", baseTime + 6_000L),
            // Foreign country code collision trap (+44 vs +91) and private/unknown caller IDs
            makeRecording("foreign_uk_same_digits", "+44 98765 43210", "Vijay", baseTime + 7_000L),
            makeRecording("private_unknown", "Private number", "Vijay", baseTime + 8_000L),
            makeRecording("empty_number", "", "Vijay", baseTime + 9_000L)
        )

        val vijayMatches = CallRecordingManager.filterRecordingsForContact(vijayContact, allRecordings)
        assertEquals(
            listOf("vijay_4_newest", "vijay_3_trunk", "vijay_2_work", "vijay_1_oldest"),
            vijayMatches.map { it.id }
        )

        val rinkuMatches = CallRecordingManager.filterRecordingsForContact(rinkuBhabhiContact, allRecordings)
        assertEquals(
            listOf("rinku_2_wrong_name", "rinku_1"),
            rinkuMatches.map { it.id }
        )

        val nehaMatches = CallRecordingManager.filterRecordingsForContact(emptyRecordingsContact, allRecordings)
        assertTrue(nehaMatches.isEmpty())
    }

    // -------------------------------------------------------------------------
    // Task 2: Preview Shows Latest 5, View All Shows Every Recording & Returns
    // -------------------------------------------------------------------------

    @Test
    fun task2_contactDetailsShowsLatestFivePreviewAndViewAllDisplaysAllForVijayOnly() {
        val baseTime = 1_760_000_000_000L
        val seededRecordings = listOf(
            // 7 recordings for Vijay (mixed across his 2 saved numbers, out-of-order input)
            makeRecording("vijay_rec_1", "+91 98765 43210", "Vijay", baseTime + 10_000L, 21L),
            makeRecording("vijay_rec_6", "+91 98111 22222", "Vijay", baseTime + 60_000L, 66L),
            makeRecording("vijay_rec_3", "9876543210", "Vijay", baseTime + 30_000L, 33L),
            makeRecording("vijay_rec_7_newest", "+919876543210", "Vijay", baseTime + 70_000L, 77L),
            makeRecording("vijay_rec_2", "+91 98111 22222", "Vijay", baseTime + 20_000L, 22L),
            makeRecording("vijay_rec_5", "+91 98765 43210", "Vijay", baseTime + 50_000L, 55L),
            makeRecording("vijay_rec_4", "09876543210", "Vijay", baseTime + 40_000L, 44L),
            // 2 recordings for Rinku Bhabhi (must NEVER appear in Vijay's Contact Details)
            makeRecording("rinku_rec_1", "+91 99887 76655", "Rinku Bhabhi", baseTime + 80_000L, 88L),
            makeRecording("rinku_rec_2", "9988776655", "Rinku Bhabhi", baseTime + 90_000L, 99L)
        )
        CallRecordingManager.setSavedRecordingsForTesting(seededRecordings)

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                ContactDetailScreen(
                    contact = vijayContact,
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
        composeTestRule.waitForIdle()

        // Scroll to Call Recordings section below Call logs
        composeTestRule.onNodeWithTag("contact_detail_scroll")
            .performScrollToNode(hasTestTag("contact_detail_recordings_header"))
        composeTestRule.onNodeWithTag("contact_detail_recordings_header").assertIsDisplayed()
        composeTestRule.onNodeWithTag("contact_detail_view_all_recordings").assertIsDisplayed()

        composeTestRule.onNodeWithTag("contact_detail_scroll")
            .performScrollToNode(hasTestTag("contact_detail_recordings_card"))

        // Latest 5 for Vijay appear in preview
        listOf("vijay_rec_7_newest", "vijay_rec_6", "vijay_rec_5", "vijay_rec_4", "vijay_rec_3").forEach { id ->
            composeTestRule.onAllNodesWithTag("contact_recording_row_$id").assertCountEquals(1)
        }
        // Older 6th and 7th recordings are NOT in the 5-item preview
        composeTestRule.onAllNodesWithTag("contact_recording_row_vijay_rec_2").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("contact_recording_row_vijay_rec_1").assertCountEquals(0)
        // Rinku Bhabhi's recordings NEVER appear in Vijay's preview
        composeTestRule.onAllNodesWithTag("contact_recording_row_rinku_rec_1").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("contact_recording_row_rinku_rec_2").assertCountEquals(0)

        // Tap "View all" -> opens dedicated full list showing ALL 7 Vijay recordings, newest first
        composeTestRule.onNodeWithTag("contact_detail_scroll")
            .performScrollToNode(hasTestTag("contact_detail_view_all_recordings"))
        composeTestRule.onNodeWithTag("contact_detail_view_all_recordings").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("contact_all_recordings_list").assertIsDisplayed()
        composeTestRule.onNodeWithText("Vijay · 7 recordings").assertIsDisplayed()

        // Verify newest-first + older recordings (6th and 7th) are reachable in full list
        composeTestRule.onNodeWithTag("contact_all_recordings_list")
            .performScrollToNode(hasTestTag("contact_recording_row_vijay_rec_7_newest"))
        composeTestRule.onNodeWithTag("contact_recording_row_vijay_rec_7_newest").assertIsDisplayed()

        composeTestRule.onNodeWithTag("contact_all_recordings_list")
            .performScrollToNode(hasTestTag("contact_recording_row_vijay_rec_2"))
        composeTestRule.onNodeWithTag("contact_recording_row_vijay_rec_2").assertIsDisplayed()

        composeTestRule.onNodeWithTag("contact_all_recordings_list")
            .performScrollToNode(hasTestTag("contact_recording_row_vijay_rec_1"))
        composeTestRule.onNodeWithTag("contact_recording_row_vijay_rec_1").assertIsDisplayed()

        // Rinku Bhabhi's recordings NEVER appear in Vijay's View All screen either
        composeTestRule.onAllNodesWithTag("contact_recording_row_rinku_rec_1").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("contact_recording_row_rinku_rec_2").assertCountEquals(0)

        // Back button returns cleanly to Contact Details
        composeTestRule.onNodeWithTag("contact_all_recordings_back_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("contact_detail_scroll").assertIsDisplayed()
    }

    @Test
    fun task2_rinkuBhabhiContactDetailsShowsOnlyHerRecordingsAndHidesViewAllWhenFiveOrFewer() {
        val baseTime = 1_760_000_000_000L
        CallRecordingManager.setSavedRecordingsForTesting(
            listOf(
                makeRecording("vijay_only_rec", "+91 98765 43210", "Vijay", baseTime + 50_000L),
                makeRecording("rinku_rec_a", "+91 99887 76655", "Rinku Bhabhi", baseTime + 10_000L),
                makeRecording("rinku_rec_b", "9988776655", "Rinku Bhabhi", baseTime + 20_000L)
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                ContactDetailScreen(
                    contact = rinkuBhabhiContact,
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
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("contact_detail_scroll")
            .performScrollToNode(hasTestTag("contact_detail_recordings_card"))

        composeTestRule.onAllNodesWithTag("contact_recording_row_rinku_rec_b").assertCountEquals(1)
        composeTestRule.onAllNodesWithTag("contact_recording_row_rinku_rec_a").assertCountEquals(1)
        composeTestRule.onAllNodesWithTag("contact_recording_row_vijay_only_rec").assertCountEquals(0)
        // <= 5 recordings -> "View all" is not shown
        composeTestRule.onAllNodesWithTag("contact_detail_view_all_recordings").assertCountEquals(0)
    }

    // -------------------------------------------------------------------------
    // Task 2: Empty State, Missing File Safety, Playback, Delete & Consent Preservation
    // -------------------------------------------------------------------------

    @Test
    fun task2_emptyStateWorksAndNeverFallsBackToOtherContactsRecordings() {
        val baseTime = 1_760_000_000_000L
        CallRecordingManager.setSavedRecordingsForTesting(
            listOf(
                makeRecording("vijay_rec", "+91 98765 43210", "Vijay", baseTime + 10_000L),
                makeRecording("rinku_rec", "+91 99887 76655", "Rinku Bhabhi", baseTime + 20_000L)
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                ContactDetailScreen(
                    contact = emptyRecordingsContact,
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
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("contact_detail_scroll")
            .performScrollToNode(hasTestTag("contact_detail_recordings_empty"))
        composeTestRule.onNodeWithTag("contact_detail_recordings_empty").assertIsDisplayed()
        composeTestRule.onNodeWithText("No call recordings for this contact").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("contact_recording_row_vijay_rec").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("contact_recording_row_rinku_rec").assertCountEquals(0)
    }

    @Test
    fun task2_missingRecordingFileDoesNotCrashAndPlayReportsCleanError() {
        val missingFilePath = File(recordingsDir, "deleted_or_missing_call.m4a").absolutePath
        CallRecordingManager.setSavedRecordingsForTesting(
            listOf(
                makeRecording(
                    id = "vijay_missing_rec",
                    phoneNumber = "+91 98765 43210",
                    contactName = "Vijay",
                    timestampMillis = 1_760_000_050_000L,
                    durationSeconds = 42L,
                    filePath = missingFilePath
                )
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                ContactDetailScreen(
                    contact = vijayContact,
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
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("contact_detail_scroll")
            .performScrollToNode(hasTestTag("contact_recording_row_vijay_missing_rec"))
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule.onAllNodesWithText("File unavailable", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("contact_recording_row_vijay_missing_rec").assertIsDisplayed()

        // Tapping Play on missing file must not crash and must populate error diagnostics
        composeTestRule.onNodeWithTag("contact_recording_play_vijay_missing_rec").performClick()
        composeTestRule.waitForIdle()
        assertFalse(CallRecordingManager.sessionState.value.isPlaybackPlaying)
        assertNotNull(CallRecordingManager.sessionState.value.lastErrorOrRestrictionMessage)
    }

    @Test
    fun task2_playbackDeleteConfirmationAndRecordingConsentBehaviorRemainIntact() {
        var startedPath: String? = null
        CallRecordingManager.playbackFactoryForTesting = {
            object : CallPlaybackHandle {
                private var playing = false
                override fun setDataSource(path: String) {
                    startedPath = path
                }
                override fun prepare() = Unit
                override fun start() {
                    playing = true
                }
                override fun pause() {
                    playing = false
                }
                override fun stop() {
                    playing = false
                }
                override fun release() {
                    playing = false
                }
                override fun seekTo(msec: Int) = Unit
                override val isPlaying: Boolean get() = playing
                override val currentPosition: Int get() = 1000
                override val duration: Int get() = 65_000
                override fun setOnCompletionListener(listener: () -> Unit) = Unit
                override fun setOnErrorListener(listener: (Int, Int) -> Boolean) = Unit
            }
        }

        val validFile = createValidRecordingFile("vijay_playable.m4a")
        CallRecordingManager.setSavedRecordingsForTesting(
            listOf(
                makeRecording(
                    id = "vijay_playable",
                    phoneNumber = "+91 98765 43210",
                    contactName = "Vijay",
                    timestampMillis = 1_760_000_100_000L,
                    durationSeconds = 65L,
                    filePath = validFile.absolutePath
                )
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                ContactDetailScreen(
                    contact = vijayContact,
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
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("contact_detail_scroll")
            .performScrollToNode(hasTestTag("contact_recording_row_vijay_playable"))

        // Play starts via existing CallRecordingManager.togglePlayback
        composeTestRule.onNodeWithTag("contact_recording_play_vijay_playable").performClick()
        composeTestRule.waitForIdle()
        assertEquals(validFile.absolutePath, startedPath)
        assertTrue(CallRecordingManager.sessionState.value.isPlaybackPlaying)
        assertEquals("vijay_playable", CallRecordingManager.sessionState.value.playingRecordingId)

        // Tap Play again -> pauses via existing playback mechanism
        composeTestRule.onNodeWithTag("contact_recording_play_vijay_playable").performClick()
        composeTestRule.waitForIdle()
        assertFalse(CallRecordingManager.sessionState.value.isPlaybackPlaying)
        assertTrue(CallRecordingManager.sessionState.value.isPlaybackPaused)

        // Delete button opens confirmation dialog before deleting
        composeTestRule.onNodeWithTag("contact_recording_delete_vijay_playable").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("contact_recording_delete_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("contact_recording_delete_confirm_btn").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            CallRecordingManager.sessionState.value.savedRecordings.isEmpty()
        }
        composeTestRule.waitForIdle()
        assertFalse(validFile.exists())

        // Existing consent and anti-silent recording protections remain intact
        val state = CallRecordingManager.sessionState.value
        assertTrue(state.announceConsentEnabled)
        assertFalse(state.silentInstantStartEnabled)
    }
}
