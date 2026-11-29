package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.DialerRepository
import com.example.model.BlockedNumberEntry
import com.example.model.CallDirection
import com.example.model.CallLogItem
import com.example.model.ContactItem
import com.example.model.PhoneNumberEntry
import com.example.telecom.BlockedNumberMatcher
import com.example.telecom.IncomingCallPermissionStatus
import com.example.ui.screens.CallsTabScreen
import com.example.ui.screens.ContactDetailScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.DialerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P2BlockedCallHistoryRobolectricTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var originalLocale: Locale

    private val grantedPermissionsStatus = IncomingCallPermissionStatus(
        hasPostNotificationsPermission = true,
        areNotificationsEnabled = true,
        isIncomingCallChannelBlocked = false,
        canUseFullScreenIntent = true
    )

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.Builder().setLanguage("en").setRegion("IN").build())

        context = ApplicationProvider.getApplicationContext()
        app = context as Application

        context.getSharedPreferences("color_dialer_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        shadowOf(app).grantPermissions(
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE
        )
        FakeCallLogContentProvider.rows.clear()
    }

    @After
    fun tearDown() {
        FakeCallLogContentProvider.rows.clear()
        Locale.setDefault(originalLocale)
    }

    private fun registerFakeCallLogProvider() {
        Robolectric.buildContentProvider(FakeCallLogContentProvider::class.java)
            .create(CallLog.AUTHORITY)
    }

    private fun awaitViewModelCondition(
        timeoutMs: Long = 8_000L,
        predicate: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    // -------------------------------------------------------------------------
    // 1. Reliably blocked call identification (BLOCKED_TYPE, local blocklist, read-only system check)
    // -------------------------------------------------------------------------
    @Test
    fun reliablyIdentifiesBlockedCallsFromCallLogTypeBlocklistAndSystemCheck() = runBlocking {
        registerFakeCallLogProvider()
        val now = System.currentTimeMillis()
        FakeCallLogContentProvider.rows.addAll(
            listOf(
                FakeCallRow(
                    id = 101L,
                    number = "+919876543210",
                    type = CallLog.Calls.BLOCKED_TYPE,
                    date = now - 1_000L
                ),
                FakeCallRow(
                    id = 102L,
                    number = "+919123456789",
                    type = CallLog.Calls.INCOMING_TYPE,
                    date = now - 2_000L
                ),
                FakeCallRow(
                    id = 103L,
                    number = "+919999988888",
                    type = CallLog.Calls.INCOMING_TYPE,
                    date = now - 3_000L
                )
            )
        )

        val repo = DialerRepository(context)
        assertTrue(repo.blockNumber("+91 91234 56789", "Telemarketer"))
        val blockedList = repo.loadBlockedNumbers()

        val logs = repo.loadCallLogs(blockedNumbers = blockedList)
        val byId = logs.associateBy { it.id }

        assertTrue("CallLog.Calls.BLOCKED_TYPE must be marked blocked", byId.getValue(101L).isBlockedOrSpam)
        assertEquals(CallDirection.BLOCKED, byId.getValue(101L).direction)
        assertTrue("User-blocked number must be marked blocked", byId.getValue(102L).isBlockedOrSpam)
        assertFalse("Unblocked normal incoming call must NOT be marked blocked", byId.getValue(103L).isBlockedOrSpam)

        // Read-only system BlockedNumberContract callback path
        assertTrue(
            BlockedNumberMatcher.isCallLogBlocked(
                rawNumber = "+919999988888",
                direction = CallDirection.INCOMING,
                blockedEntries = emptyList(),
                systemBlockedCheck = { it == "+919999988888" }
            )
        )
    }

    // -------------------------------------------------------------------------
    // 2. Ordinary missed call NOT marked blocked
    // -------------------------------------------------------------------------
    @Test
    fun ordinaryMissedCallIsNeverMarkedBlocked() = runBlocking {
        registerFakeCallLogProvider()
        FakeCallLogContentProvider.rows.add(
            FakeCallRow(
                id = 201L,
                number = "+919811122233",
                type = CallLog.Calls.MISSED_TYPE,
                date = System.currentTimeMillis()
            )
        )

        val repo = DialerRepository(context)
        repo.blockNumber("+919000011111")
        val logs = repo.loadCallLogs(blockedNumbers = repo.loadBlockedNumbers())

        assertEquals(1, logs.size)
        assertEquals(CallDirection.MISSED, logs.first().direction)
        assertFalse("Ordinary missed call must NOT be labeled blocked", logs.first().isBlockedOrSpam)
    }

    // -------------------------------------------------------------------------
    // 3. Rejected call NOT automatically marked blocked
    // -------------------------------------------------------------------------
    @Test
    fun rejectedCallIsNotAutomaticallyMarkedBlocked() = runBlocking {
        registerFakeCallLogProvider()
        FakeCallLogContentProvider.rows.add(
            FakeCallRow(
                id = 301L,
                number = "+919822233344",
                type = CallLog.Calls.REJECTED_TYPE,
                date = System.currentTimeMillis()
            )
        )

        val repo = DialerRepository(context)
        val logs = repo.loadCallLogs(blockedNumbers = emptyList())

        assertEquals(1, logs.size)
        assertEquals(CallDirection.REJECTED, logs.first().direction)
        assertFalse("Declined/rejected call must NOT automatically be labeled blocked", logs.first().isBlockedOrSpam)
    }

    // -------------------------------------------------------------------------
    // 4. Blocked number with different formatting
    // -------------------------------------------------------------------------
    @Test
    fun blockedNumberMatchesAcrossDifferentFormatting() {
        val blocked = listOf(
            BlockedNumberEntry(
                id = 1L,
                number = "(415) 555-2671",
                formattedNumber = "(415) 555-2671",
                addedTimestamp = 1_000L
            )
        )

        assertTrue(BlockedNumberMatcher.isNumberBlocked("415-555-2671", blocked, defaultCountryIso = "US"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("415.555.2671", blocked, defaultCountryIso = "US"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("415 555 2671", blocked, defaultCountryIso = "US"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("4155552671", blocked, defaultCountryIso = "US"))
        assertFalse(BlockedNumberMatcher.isNumberBlocked("415-555-9999", blocked, defaultCountryIso = "US"))
    }

    // -------------------------------------------------------------------------
    // 5. Country-code normalization & preventing cross-country false collisions
    // -------------------------------------------------------------------------
    @Test
    fun countryCodeNormalizationMatchesSameCountryAndAvoidsCrossCountryCollision() {
        val indiaBlocked = listOf(
            BlockedNumberEntry(
                id = 1L,
                number = "+91 98765 43210",
                formattedNumber = "+91 98765 43210",
                addedTimestamp = 1_000L
            )
        )

        // Same country variants in India
        assertTrue(BlockedNumberMatcher.isNumberBlocked("9876543210", indiaBlocked, defaultCountryIso = "IN"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("09876543210", indiaBlocked, defaultCountryIso = "IN"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("98765-43210", indiaBlocked, defaultCountryIso = "IN"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("00919876543210", indiaBlocked, defaultCountryIso = "IN"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("919876543210", indiaBlocked, defaultCountryIso = "IN"))

        // Different explicit country code sharing the same 10 trailing digits MUST NOT collide
        assertFalse(
            "UK +44 number must not falsely match blocked IN +91 number",
            BlockedNumberMatcher.isNumberBlocked("+44 9876543210", indiaBlocked, defaultCountryIso = "IN")
        )
        assertFalse(
            "US +1 number must not falsely match blocked IN +91 number",
            BlockedNumberMatcher.isNumberBlocked("+1 9876543210", indiaBlocked, defaultCountryIso = "IN")
        )

        // US country-code normalization
        val usBlocked = listOf(
            BlockedNumberEntry(
                id = 2L,
                number = "+1 (415) 555-2671",
                formattedNumber = "+1 (415) 555-2671",
                addedTimestamp = 2_000L
            )
        )
        assertTrue(BlockedNumberMatcher.isNumberBlocked("415-555-2671", usBlocked, defaultCountryIso = "US"))
        assertTrue(BlockedNumberMatcher.isNumberBlocked("14155552671", usBlocked, defaultCountryIso = "US"))
        assertFalse(BlockedNumberMatcher.isNumberBlocked("+444155552671", usBlocked, defaultCountryIso = "US"))
    }

    // -------------------------------------------------------------------------
    // 6. Unknown / private / restricted caller IDs NOT marked blocked
    // -------------------------------------------------------------------------
    @Test
    fun unknownPrivateAndRestrictedCallerIdsAreNotGuessedAsBlocked() = runBlocking {
        registerFakeCallLogProvider()
        val now = System.currentTimeMillis()
        FakeCallLogContentProvider.rows.addAll(
            listOf(
                FakeCallRow(
                    id = 601L,
                    number = "",
                    type = CallLog.Calls.INCOMING_TYPE,
                    date = now - 1_000L,
                    presentation = CallLog.Calls.PRESENTATION_UNKNOWN
                ),
                FakeCallRow(
                    id = 602L,
                    number = "-1",
                    type = CallLog.Calls.MISSED_TYPE,
                    date = now - 2_000L,
                    presentation = CallLog.Calls.PRESENTATION_RESTRICTED
                ),
                FakeCallRow(
                    id = 603L,
                    number = "Private",
                    type = CallLog.Calls.INCOMING_TYPE,
                    date = now - 3_000L,
                    presentation = CallLog.Calls.PRESENTATION_RESTRICTED
                ),
                FakeCallRow(
                    id = 604L,
                    number = "-2",
                    type = CallLog.Calls.INCOMING_TYPE,
                    date = now - 4_000L,
                    presentation = CallLog.Calls.PRESENTATION_PAYPHONE
                ),
                // Explicit BLOCKED_TYPE with restricted caller ID IS reliably blocked by Android
                FakeCallRow(
                    id = 605L,
                    number = "",
                    type = CallLog.Calls.BLOCKED_TYPE,
                    date = now - 5_000L,
                    presentation = CallLog.Calls.PRESENTATION_RESTRICTED
                )
            )
        )

        val repo = DialerRepository(context)
        assertFalse("Unavailable sentinel '-1' cannot be added to blocklist", repo.blockNumber("-1"))
        assertFalse("Unavailable 'Private' cannot be added to blocklist", repo.blockNumber("Private"))
        assertTrue(repo.blockNumber("+919876543210"))

        val logs = repo.loadCallLogs(blockedNumbers = repo.loadBlockedNumbers()).associateBy { it.id }

        assertFalse("Empty unknown caller must NOT be marked blocked", logs.getValue(601L).isBlockedOrSpam)
        assertFalse("Sentinel '-1' restricted caller must NOT be marked blocked", logs.getValue(602L).isBlockedOrSpam)
        assertFalse("Private caller must NOT be marked blocked", logs.getValue(603L).isBlockedOrSpam)
        assertFalse("Payphone '-2' caller must NOT be marked blocked", logs.getValue(604L).isBlockedOrSpam)
        assertTrue("Android BLOCKED_TYPE call must still be marked blocked", logs.getValue(605L).isBlockedOrSpam)
    }

    // -------------------------------------------------------------------------
    // 7. Multiple phone numbers belonging to one contact (no blanket contact blocking)
    // -------------------------------------------------------------------------
    @Test
    fun multiNumberContactOnlyMarksSpecificBlockedNumberAndItsCallLogs() {
        val numberA = "+91 98765 11111"
        val numberB = "+91 98765 22222"
        val blockedEntries = listOf(
            BlockedNumberEntry(
                id = 1L,
                number = numberA,
                formattedNumber = numberA,
                label = "Aarav Work",
                addedTimestamp = 1_000L
            )
        )
        val contact = ContactItem(
            id = 77L,
            displayName = "Aarav Patel",
            phones = listOf(
                PhoneNumberEntry(
                    dataId = 1L,
                    number = numberA,
                    normalizedNumber = numberA,
                    typeLabel = "Work",
                    isDefault = true
                ),
                PhoneNumberEntry(
                    dataId = 2L,
                    number = numberB,
                    normalizedNumber = numberB,
                    typeLabel = "Mobile",
                    isDefault = false
                )
            )
        )
        val now = System.currentTimeMillis()
        val logA = CallLogItem(
            id = 701L,
            number = numberA,
            formattedNumber = numberA,
            cachedName = "Aarav Patel",
            contactId = 77L,
            timestamp = now - 1_000L,
            durationSeconds = 0L,
            direction = CallDirection.INCOMING,
            isHd = false,
            geocodedLocation = null,
            simLabel = "SIM 1",
            phoneAccountId = "sub_1",
            isBlockedOrSpam = BlockedNumberMatcher.isCallLogBlocked(numberA, CallDirection.INCOMING, blockedEntries)
        )
        val logB = CallLogItem(
            id = 702L,
            number = numberB,
            formattedNumber = numberB,
            cachedName = "Aarav Patel",
            contactId = 77L,
            timestamp = now - 2_000L,
            durationSeconds = 42L,
            direction = CallDirection.INCOMING,
            isHd = false,
            geocodedLocation = null,
            simLabel = "SIM 2",
            phoneAccountId = "sub_2",
            isBlockedOrSpam = BlockedNumberMatcher.isCallLogBlocked(numberB, CallDirection.INCOMING, blockedEntries)
        )

        assertTrue("Call log for blocked number A must be marked blocked", logA.isBlockedOrSpam)
        assertFalse("Call log for unblocked number B must NOT be marked blocked", logB.isBlockedOrSpam)

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        ContactDetailScreen(
                            contact = contact,
                            contactCallLogs = listOf(logA, logB),
                            isSavedContact = true,
                            isBlockedNumber = true,
                            isPhoneBlocked = { num -> BlockedNumberMatcher.isNumberBlocked(num, blockedEntries) },
                            onBack = {},
                            onPlaceCall = {},
                            onSendSms = {},
                            onStartVideoCall = { _, _ -> },
                            onToggleFavorite = {},
                            onEditContact = {},
                            onSetDefaultNumber = {},
                            onToggleBlockNumber = {},
                            onDeleteContact = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            // Whole-contact top header Blocked badge must NOT appear when only 1 of 2 numbers is blocked
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("contact_detail_blocked_badge", useUnmergedTree = true)
                    .fetchSemanticsNodes().size
            )

            // Scroll to phone numbers & verify ONLY number A has a per-number Blocked badge
            composeTestRule.onNodeWithTag("contact_detail_scroll")
                .performScrollToNode(hasTestTag("contact_phone_row_$numberA"))
            composeTestRule.onNodeWithTag("contact_phone_blocked_badge_$numberA", useUnmergedTree = true)
                .assertIsDisplayed()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("contact_phone_blocked_badge_$numberB", useUnmergedTree = true)
                    .fetchSemanticsNodes().size
            )

            // Scroll to contact call logs & verify ONLY logA has Blocked badge (alongside its SIM badge)
            composeTestRule.onNodeWithTag("contact_detail_scroll")
                .performScrollToNode(hasTestTag("contact_call_log_row_701"))
            composeTestRule.onNodeWithTag("contact_call_log_blocked_701", useUnmergedTree = true)
                .assertIsDisplayed()
            composeTestRule.onNodeWithTag("contact_call_log_sim_701", useUnmergedTree = true)
                .assertIsDisplayed()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("contact_call_log_blocked_702", useUnmergedTree = true)
                    .fetchSemanticsNodes().size
            )
        }
    }

    // -------------------------------------------------------------------------
    // 8. Blocking and unblocking immediately updates call-history indicators
    // -------------------------------------------------------------------------
    @Test
    fun blockingAndUnblockingImmediatelyRefreshesCallHistoryIndicators() {
        registerFakeCallLogProvider()
        val now = System.currentTimeMillis()
        FakeCallLogContentProvider.rows.addAll(
            listOf(
                FakeCallRow(
                    id = 801L,
                    number = "+919876500001",
                    type = CallLog.Calls.INCOMING_TYPE,
                    date = now - 1_000L
                ),
                FakeCallRow(
                    id = 802L,
                    number = "+919876500002",
                    type = CallLog.Calls.INCOMING_TYPE,
                    date = now - 2_000L
                )
            )
        )

        val vm = DialerViewModel(app)
        awaitViewModelCondition { vm.uiState.value.callLogs.size == 2 }
        assertEquals("Expected 2 call logs loaded", 2, vm.uiState.value.callLogs.size)

        assertFalse(vm.uiState.value.callLogs.first { it.id == 801L }.isBlockedOrSpam)
        assertFalse(vm.uiState.value.callLogs.first { it.id == 802L }.isBlockedOrSpam)

        // Block 801's number using domestic format to verify normalization + immediate refresh
        vm.blockNumber("98765-00001", "Spam Caller")
        awaitViewModelCondition {
            vm.uiState.value.callLogs.firstOrNull { it.id == 801L }?.isBlockedOrSpam == true
        }

        assertTrue(
            "Blocking must immediately mark matching call log blocked",
            vm.uiState.value.callLogs.first { it.id == 801L }.isBlockedOrSpam
        )
        assertFalse(
            "Unrelated call log must remain unblocked",
            vm.uiState.value.callLogs.first { it.id == 802L }.isBlockedOrSpam
        )
        assertTrue(vm.isNumberBlocked("+91 98765 00001"))

        // Unblock and verify call-history indicator clears immediately
        vm.unblockNumber("+91 98765 00001")
        awaitViewModelCondition {
            vm.uiState.value.callLogs.firstOrNull { it.id == 801L }?.isBlockedOrSpam == false
        }

        assertFalse(
            "Unblocking must immediately clear call log blocked flag",
            vm.uiState.value.callLogs.first { it.id == 801L }.isBlockedOrSpam
        )
        assertFalse(vm.isNumberBlocked("9876500001"))
    }

    // -------------------------------------------------------------------------
    // 9. Persistence after app restart
    // -------------------------------------------------------------------------
    @Test
    fun blockedNumberAndCallHistoryIndicatorPersistAfterAppRestart() = runBlocking {
        registerFakeCallLogProvider()
        FakeCallLogContentProvider.rows.add(
            FakeCallRow(
                id = 901L,
                number = "+919876599999",
                type = CallLog.Calls.MISSED_TYPE,
                date = System.currentTimeMillis()
            )
        )

        // Session 1: block number and label
        val firstRepo = DialerRepository(context)
        assertTrue(firstRepo.blockNumber("+91 98765 99999", "Persistent Spam"))

        // Session 2: recreate fresh repository & ViewModel simulating process restart
        val restartedRepo = DialerRepository(context)
        val persistedBlocked = restartedRepo.loadBlockedNumbers()
        assertEquals(1, persistedBlocked.size)
        assertEquals("Persistent Spam", persistedBlocked.first().label)
        assertTrue(restartedRepo.isNumberBlockedSync("9876599999"))

        val restartedVm = DialerViewModel(app)
        restartedVm.refreshAllData()
        awaitViewModelCondition { restartedVm.uiState.value.callLogs.size == 1 }

        val reloadedLog = restartedVm.uiState.value.callLogs.first()
        assertEquals(901L, reloadedLog.id)
        assertTrue("Blocked indicator must persist in Call History after restart", reloadedLog.isBlockedOrSpam)
    }

    // -------------------------------------------------------------------------
    // 10 & 11 & 12. SIM + Blocked badge together, UI rendering, Call Details dialog, & existing behaviors
    // -------------------------------------------------------------------------
    @Test
    fun callHistoryUiRendersSimAndBlockedBadgesTogetherShowsDialogStatusAndPreservesBehavior() {
        val now = System.currentTimeMillis()
        val blockedWithSim = CallLogItem(
            id = 1001L,
            number = "+919876501001",
            formattedNumber = "+91 98765 01001",
            cachedName = "Known Spam",
            contactId = null,
            timestamp = now - 60_000L,
            durationSeconds = 0L,
            direction = CallDirection.BLOCKED,
            isHd = false,
            geocodedLocation = null,
            simLabel = "SIM 1",
            phoneAccountId = "sub_1",
            isBlockedOrSpam = true
        )
        val missedNotBlocked = CallLogItem(
            id = 1002L,
            number = "+919876501002",
            formattedNumber = "+91 98765 01002",
            cachedName = "Priya",
            contactId = null,
            timestamp = now - 120_000L,
            durationSeconds = 0L,
            direction = CallDirection.MISSED,
            isHd = false,
            geocodedLocation = null,
            simLabel = "SIM 2",
            phoneAccountId = "sub_2",
            isBlockedOrSpam = false
        )
        val rejectedNotBlocked = CallLogItem(
            id = 1003L,
            number = "+919876501003",
            formattedNumber = "+91 98765 01003",
            cachedName = "Rohan",
            contactId = null,
            timestamp = now - 180_000L,
            durationSeconds = 0L,
            direction = CallDirection.REJECTED,
            isHd = false,
            geocodedLocation = null,
            simLabel = "SIM 1",
            phoneAccountId = "sub_1",
            isBlockedOrSpam = false
        )

        var dialedNumber: String? = null
        var deletedId: Long? = null

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        CallsTabScreen(
                            callLogs = listOf(blockedWithSim, missedNotBlocked, rejectedNotBlocked),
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
                            onPlaceCall = { dialedNumber = it },
                            onOpenCallDetails = {},
                            onOpenContactDetails = {},
                            onDeleteCallLogItem = { deletedId = it },
                            onClearAllCallHistory = {},
                            onCreateContactWithNumber = {},
                            onOpenSettings = {},
                            onOpenBlockedNumbers = {},
                            onRequestCallLogPermission = {},
                            onRequestDefaultDialerRole = {},
                            incomingCallPermissionStatus = grantedPermissionsStatus
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            // 10. Blocked badge renders cleanly on blocked row while green SIM carrier badge stays hidden
            composeTestRule.onNodeWithTag("call_log_row_1001").assertIsDisplayed()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("call_log_sim_badge_1001", useUnmergedTree = true)
                    .fetchSemanticsNodes().size
            )
            composeTestRule.onNodeWithTag("call_log_blocked_badge_1001", useUnmergedTree = true).assertIsDisplayed()

            // Ordinary missed & rejected rows MUST NOT display Blocked badge
            composeTestRule.onNodeWithTag("call_log_row_1002").assertIsDisplayed()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("call_log_blocked_badge_1002", useUnmergedTree = true)
                    .fetchSemanticsNodes().size
            )
            composeTestRule.onNodeWithTag("call_log_row_1003").assertIsDisplayed()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("call_log_blocked_badge_1003", useUnmergedTree = true)
                    .fetchSemanticsNodes().size
            )

            // 12. Existing tap-to-call behavior preserved
            composeTestRule.onNodeWithTag("call_log_row_1002").performClick()
            assertEquals("+919876501002", dialedNumber)

            // 11. Long-press opens Call Log Action Dialog showing blocked status, and Delete works
            composeTestRule.onNodeWithTag("call_log_row_1001").performTouchInput { longClick() }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("call_log_dialog_blocked_status").assertIsDisplayed()
            composeTestRule.onNodeWithText("Delete entry").performClick()
            composeTestRule.waitForIdle()
            assertEquals(1001L, deletedId)

            // Long-press on non-blocked row must NOT show blocked status in dialog
            composeTestRule.onNodeWithTag("call_log_row_1003").performTouchInput { longClick() }
            composeTestRule.waitForIdle()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("call_log_dialog_blocked_status").fetchSemanticsNodes().size
            )
            composeTestRule.onNodeWithText("Close").performClick()
            composeTestRule.waitForIdle()

            // 12. Existing Missed filter preserves missed call and hides blocked/rejected rows
            composeTestRule.onNodeWithTag("filter_pill_missed_calls").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("call_log_row_1002").assertIsDisplayed()
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("call_log_row_1001").fetchSemanticsNodes().size
            )
            assertEquals(
                0,
                composeTestRule.onAllNodesWithTag("call_log_row_1003").fetchSemanticsNodes().size
            )
        }
    }

    // -------------------------------------------------------------------------
    // Test CallLog ContentProvider backed by in-memory rows
    // -------------------------------------------------------------------------
    data class FakeCallRow(
        val id: Long,
        val number: String,
        val type: Int,
        val date: Long,
        val duration: Long = 0L,
        val cachedName: String? = null,
        val presentation: Int = CallLog.Calls.PRESENTATION_ALLOWED,
        val phoneAccountId: String? = null,
        val phoneAccountComponent: String? = null
    )

    class FakeCallLogContentProvider : ContentProvider() {
        companion object {
            val rows = mutableListOf<FakeCallRow>()
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val cols = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.CACHED_FORMATTED_NUMBER,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.TYPE,
                CallLog.Calls.FEATURES,
                CallLog.Calls.GEOCODED_LOCATION,
                CallLog.Calls.PHONE_ACCOUNT_ID,
                CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
                CallLog.Calls.NUMBER_PRESENTATION
            )
            val cursor = MatrixCursor(cols)
            rows.sortedByDescending { it.date }.forEach { row ->
                cursor.addRow(
                    arrayOf<Any?>(
                        row.id,
                        row.number,
                        row.cachedName,
                        null,
                        row.date,
                        row.duration,
                        row.type,
                        0,
                        null,
                        row.phoneAccountId,
                        row.phoneAccountComponent,
                        row.presentation
                    )
                )
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0
    }
}
