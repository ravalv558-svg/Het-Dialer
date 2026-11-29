package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.Call
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.DialerRepository
import com.example.model.ActiveCallUiState
import com.example.model.AppThemeMode
import com.example.model.ContactItem
import com.example.model.PhoneNumberEntry
import com.example.model.RingtoneOption
import com.example.telecom.CallSettingsController
import com.example.telecom.ColorInCallService
import com.example.ui.screens.IncomingCallPresentationMode
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.DialerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P1SettingsWiringRobolectricTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        app = context as Application
        context.getSharedPreferences(CallSettingsController.PREFS_DIALER, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(CallSettingsController.PREFS_CALL_BEHAVIOR, Context.MODE_PRIVATE)
            .edit().clear().commit()
        CallSettingsController.resetForTests()
        CallSettingsController.bypassVibratorHardwareCheckForTests = true

        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        shadowOf(notificationManager).setNotificationsEnabled(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
            notificationManager.setInterruptionFilter(
                NotificationManager.INTERRUPTION_FILTER_ALL
            )
        }
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        FakeContactsRingtoneProvider.reset()
    }

    @After
    fun tearDown() {
        CallSettingsController.resetForTests()
        FakeContactsRingtoneProvider.reset()
    }

    // -------------------------------------------------------------------------
    // 1. Ringtone preference persistence & application + DND compliance
    // -------------------------------------------------------------------------

    @Test
    fun ringtonePreference_defaultPreservesBaseChannel_andCustomCreatesConfiguredChannelWithoutDndBypass() {
        val repo = DialerRepository(context)

        // Default configuration must preserve CHANNEL_INCOMING_CALL_ID and NEVER bypass DND
        val defaultChannelId = ColorInCallService.ensureNotificationChannels(context)
        assertEquals(ColorInCallService.CHANNEL_INCOMING_CALL_ID, defaultChannelId)
        val defaultChannel = notificationManager.getNotificationChannel(defaultChannelId)
        assertNotNull(defaultChannel)
        assertFalse("Incoming channel must not bypass Android DND", defaultChannel.canBypassDnd())
        assertTrue("Default vibrate-on-ring should enable channel vibration", defaultChannel.shouldVibrate())

        // Select a custom valid content:// ringtone
        val customUri = "content://media/internal/audio/media/42"
        repo.setSelectedRingtone(RingtoneOption(title = "Morning Chime", uriString = customUri))
        assertEquals("Morning Chime", repo.getSelectedRingtoneTitle())
        assertEquals(customUri, CallSettingsController.getSelectedRingtoneUriString(context))

        val customChannelId = ColorInCallService.ensureNotificationChannels(context)
        assertNotEquals(ColorInCallService.CHANNEL_INCOMING_CALL_ID, customChannelId)
        val customChannel = notificationManager.getNotificationChannel(customChannelId)
        assertNotNull(customChannel)
        assertEquals(Uri.parse(customUri), customChannel.sound)
        assertFalse("Custom ringtone channel must not bypass Android DND", customChannel.canBypassDnd())
        assertTrue(customChannel.shouldVibrate())

        // Contact-specific ringtone overrides app ringtone without mutating user preference
        val contactUri = "content://media/internal/audio/media/99"
        val effectiveForContact = CallSettingsController.resolveEffectiveIncomingRingtoneUri(
            context = context,
            contactCustomRingtoneUri = contactUri
        )
        assertEquals(Uri.parse(contactUri), effectiveForContact)
        assertEquals(customUri, CallSettingsController.getSelectedRingtoneUriString(context))
    }

    @Test
    fun ringtoneResolution_safelyFallsBackOnMalformedOrPlaceholderUri_andRespectsSystemSoundRestrictions() {
        assertNull(CallSettingsController.parseValidRingtoneUriOrNull(null))
        assertNull(CallSettingsController.parseValidRingtoneUriOrNull(""))
        assertNull(CallSettingsController.parseValidRingtoneUriOrNull("default"))
        assertNull(CallSettingsController.parseValidRingtoneUriOrNull("javascript:alert(1)"))
        assertNull(CallSettingsController.parseValidRingtoneUriOrNull("https://example.com/tone.mp3"))
        assertEquals(
            Uri.parse("content://media/internal/audio/media/7"),
            CallSettingsController.parseValidRingtoneUriOrNull("content://media/internal/audio/media/7")
        )

        val repo = DialerRepository(context)
        repo.setSelectedRingtone(RingtoneOption(title = "Broken", uriString = "not_a_valid_uri"))
        val resolved = CallSettingsController.resolveEffectiveIncomingRingtoneUri(context)
        assertEquals(CallSettingsController.getSystemDefaultRingtoneUri(), resolved)

        // Respects Normal vs Vibrate vs Silent vs DND vs blocked channel
        assertTrue(CallSettingsController.isIncomingSoundAllowedBySystem(context))

        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        assertFalse(CallSettingsController.isIncomingSoundAllowedBySystem(context))

        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
        assertFalse(CallSettingsController.isIncomingSoundAllowedBySystem(context))

        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        notificationManager.setInterruptionFilter(
            NotificationManager.INTERRUPTION_FILTER_NONE
        )
        assertFalse(CallSettingsController.isIncomingSoundAllowedBySystem(context))

        notificationManager.setInterruptionFilter(
            NotificationManager.INTERRUPTION_FILTER_ALL
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                ColorInCallService.CHANNEL_INCOMING_CALL_ID,
                "Incoming Calls",
                NotificationManager.IMPORTANCE_NONE
            )
        )
        assertFalse(
            CallSettingsController.isIncomingSoundAllowedBySystem(
                context,
                ColorInCallService.CHANNEL_INCOMING_CALL_ID
            )
        )
    }

    // -------------------------------------------------------------------------
    // 2. Vibrate-on-ring enabled vs disabled
    // -------------------------------------------------------------------------

    @Test
    fun vibrateOnRing_controlsNotificationChannelAndHonorsSilentAndDnd() {
        val repo = DialerRepository(context)
        assertTrue(repo.isVibrationEnabled())
        assertTrue(CallSettingsController.isIncomingVibrationAllowed(context))

        // Disabling vibrate-on-ring disables vibration on the active incoming call channel
        repo.setVibrationEnabled(false)
        assertFalse(CallSettingsController.isVibrateOnRingEnabled(context))
        assertFalse(CallSettingsController.isIncomingVibrationAllowed(context))

        val silentVibChannelId = ColorInCallService.ensureNotificationChannels(context)
        val silentVibChannel = notificationManager.getNotificationChannel(silentVibChannelId)
        assertNotNull(silentVibChannel)
        assertFalse("Channel vibration must be disabled when vibrate_on_ring is off", silentVibChannel.shouldVibrate())

        // Re-enabling restores vibration (while still honoring Silent mode & DND)
        repo.setVibrationEnabled(true)
        assertTrue(CallSettingsController.isIncomingVibrationAllowed(context))

        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
        assertFalse(CallSettingsController.isIncomingVibrationAllowed(context))

        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        assertTrue(CallSettingsController.isIncomingVibrationAllowed(context))

        notificationManager.setInterruptionFilter(
            NotificationManager.INTERRUPTION_FILTER_NONE
        )
        assertFalse(CallSettingsController.isIncomingVibrationAllowed(context))
    }

    // -------------------------------------------------------------------------
    // 3. Edge Lighting supported in-app behavior vs unsupported screen-off behavior
    // -------------------------------------------------------------------------

    @Test
    fun edgeLighting_rendersInAppOverlayOnlyWhenEnabled_andDoesNotRequireOverlayPermission() {
        assertTrue(CallSettingsController.isInAppEdgeLightingSupported())
        assertFalse(CallSettingsController.isSystemWideScreenOffEdgeLightingSupported())
        assertTrue(
            CallSettingsController.edgeLightingDescription().contains("not supported", ignoreCase = true)
        )

        // Verify SYSTEM_ALERT_WINDOW is NOT declared in the app manifest
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requestedPerms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse(
            "SYSTEM_ALERT_WINDOW must not be reintroduced",
            requestedPerms.contains(Manifest.permission.SYSTEM_ALERT_WINDOW)
        )

        val incomingCall = ActiveCallUiState(
            callId = "call-edge-1",
            number = "+919876543210",
            displayName = "Aarav Patel",
            state = Call.STATE_RINGING,
            isIncoming = true
        )

        // Disabled by default -> overlay must NOT be rendered
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        IncomingCallScreen(
                            callState = incomingCall,
                            onAnswer = {},
                            onDecline = {},
                            onRejectWithSms = {},
                            initialMode = IncomingCallPresentationMode.FULL_SCREEN,
                            edgeLightingEnabledOverride = false
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("incoming_fullscreen_container").assertIsDisplayed()
            composeTestRule.onNodeWithTag("incoming_call_edge_lighting_overlay").assertDoesNotExist()
        }

        // Enabled -> overlay MUST be rendered on full-screen incoming call UI
        CallSettingsController.setEdgeLightingEnabled(context, true)
        CallSettingsController.setEdgeLightingColorLabel(context, "Ocean Blue")
        assertTrue(CallSettingsController.isEdgeLightingEnabled(context))
        assertEquals("Ocean Blue", CallSettingsController.getEdgeLightingColorLabel(context))

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        IncomingCallScreen(
                            callState = incomingCall,
                            onAnswer = {},
                            onDecline = {},
                            onRejectWithSms = {},
                            initialMode = IncomingCallPresentationMode.FULL_SCREEN
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("incoming_fullscreen_container").assertIsDisplayed()
            composeTestRule.onNodeWithTag("incoming_call_edge_lighting_overlay").assertIsDisplayed()
        }
    }

    // -------------------------------------------------------------------------
    // 4. Power button setting capability handling & Settings UI accuracy
    // -------------------------------------------------------------------------

    @Test
    fun settingsScreen_powerButtonDisabledWithAccessibilityShortcut_andAnswerEndTogglesIndependent() {
        assertFalse(CallSettingsController.isPowerButtonEndCallSupported())
        assertEquals(
            Settings.ACTION_ACCESSIBILITY_SETTINGS,
            CallSettingsController.buildSystemAccessibilitySettingsIntent().action
        )

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        SettingsScreen(
                            simAccounts = emptyList(),
                            themeMode = AppThemeMode.FOLLOW_SYSTEM,
                            ringtones = emptyList(),
                            selectedRingtoneTitle = CallSettingsController.DEFAULT_RINGTONE_TITLE,
                            vibrationEnabled = true,
                            blockedCount = 0,
                            recycleBinCount = 0,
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

            // Edge lighting switch defaults to OFF and edge glow color row is disabled while OFF
            composeTestRule.onNode(hasScrollToKeyAction()).performScrollToKey("card_edge_lighting")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_edge_lighting_switch")
                .assertIsDisplayed()
                .assertIsOff()
            composeTestRule.onNodeWithTag("settings_lighting_color_row")
                .assertIsNotEnabled()

            // Turning edge lighting ON enables the color row and persists preference
            composeTestRule.onNodeWithTag("settings_edge_lighting_switch").performClick()
            composeTestRule.waitForIdle()
            assertTrue(CallSettingsController.isEdgeLightingEnabled(context))
            composeTestRule.onNodeWithTag("settings_lighting_color_row").assertIsEnabled()

            // Open Answer/End calls dialog
            composeTestRule.onNode(hasScrollToKeyAction()).performScrollToKey("card_speed_answer")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_answer_end_row")
                .performClick()
            composeTestRule.waitForIdle()

            // Power button switch must be disabled and unchecked with clear explanation + Accessibility shortcut
            composeTestRule.onNodeWithTag("settings_power_button_disabled_switch")
                .assertIsDisplayed()
                .assertIsOff()
                .assertIsNotEnabled()
            composeTestRule.onNodeWithTag("settings_open_accessibility_btn")
                .assertIsDisplayed()
            composeTestRule.onNodeWithText("Managed by Android System", substring = true)
                .assertIsDisplayed()

            // Answer & End vibration switches are independent
            composeTestRule.onNodeWithTag("settings_vibrate_on_answer_switch").assertIsOn()
            composeTestRule.onNodeWithTag("settings_vibrate_on_end_switch").assertIsOn()

            composeTestRule.onNodeWithTag("settings_vibrate_on_answer_switch").performClick()
            composeTestRule.waitForIdle()
            assertFalse(CallSettingsController.isVibrateOnAnswerEnabled(context))
            assertTrue(CallSettingsController.isVibrateOnEndEnabled(context))

            composeTestRule.onNodeWithTag("settings_vibrate_on_end_switch").performClick()
            composeTestRule.waitForIdle()
            assertFalse(CallSettingsController.isVibrateOnAnswerEnabled(context))
            assertFalse(CallSettingsController.isVibrateOnEndEnabled(context))
        }
    }

    // -------------------------------------------------------------------------
    // 5. Vibrate on Answer & Vibrate on End behavior
    // -------------------------------------------------------------------------

    @Test
    fun vibrateOnAnswerAndEnd_triggerOnlyWhenEnabled_skipResumeFromHold_andRespectSilentAndDnd() {
        // Case A: Both enabled (default) -> RINGING -> ACTIVE -> HOLDING -> ACTIVE -> DISCONNECTED
        CallSettingsController.registerCallInitialState("call-1", Call.STATE_RINGING)
        val answerEvent = CallSettingsController.onCallStateTransition(context, "call-1", Call.STATE_ACTIVE)
        assertEquals(CallSettingsController.CallHapticEvent.ANSWERED, answerEvent)

        // Put on hold and resume -> must NOT trigger another answer vibration
        assertNull(CallSettingsController.onCallStateTransition(context, "call-1", Call.STATE_HOLDING))
        assertNull(CallSettingsController.onCallStateTransition(context, "call-1", Call.STATE_ACTIVE))

        val endEvent = CallSettingsController.onCallStateTransition(context, "call-1", Call.STATE_DISCONNECTED)
        assertEquals(CallSettingsController.CallHapticEvent.ENDED, endEvent)
        assertEquals(2, CallSettingsController.dispatchedHapticEventsForTests.size)

        // Case B: Answer disabled, End enabled
        CallSettingsController.resetForTests()
        CallSettingsController.bypassVibratorHardwareCheckForTests = true
        CallSettingsController.setVibrateOnAnswerEnabled(context, false)
        CallSettingsController.setVibrateOnEndEnabled(context, true)

        CallSettingsController.registerCallInitialState("call-2", Call.STATE_DIALING)
        assertNull(CallSettingsController.onCallStateTransition(context, "call-2", Call.STATE_ACTIVE))
        assertEquals(
            CallSettingsController.CallHapticEvent.ENDED,
            CallSettingsController.onCallStateTransition(context, "call-2", Call.STATE_DISCONNECTED)
        )
        assertEquals(1, CallSettingsController.dispatchedHapticEventsForTests.size)

        // Case C: Silent mode suppresses call haptics even when preferences are ON
        CallSettingsController.resetForTests()
        CallSettingsController.bypassVibratorHardwareCheckForTests = true
        CallSettingsController.setVibrateOnAnswerEnabled(context, true)
        CallSettingsController.setVibrateOnEndEnabled(context, true)
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT

        CallSettingsController.registerCallInitialState("call-3", Call.STATE_RINGING)
        assertNull(CallSettingsController.onCallStateTransition(context, "call-3", Call.STATE_ACTIVE))
        assertNull(CallSettingsController.onCallStateTransition(context, "call-3", Call.STATE_DISCONNECTED))
        assertEquals(0, CallSettingsController.dispatchedHapticEventsForTests.size)

        // Case D: Total Silence DND suppresses call haptics
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        notificationManager.setInterruptionFilter(
            NotificationManager.INTERRUPTION_FILTER_NONE
        )
        CallSettingsController.registerCallInitialState("call-4", Call.STATE_RINGING)
        assertNull(CallSettingsController.onCallStateTransition(context, "call-4", Call.STATE_ACTIVE))
        assertEquals(0, CallSettingsController.dispatchedHapticEventsForTests.size)
    }

    // -------------------------------------------------------------------------
    // 6. Duplicate call-state event protection & blocked auto-reject suppression
    // -------------------------------------------------------------------------

    @Test
    fun duplicateCallStateEvents_andBlockedAutoRejectedCalls_neverTriggerDuplicateOrSpuriousHaptics() {
        CallSettingsController.setVibrateOnAnswerEnabled(context, true)
        CallSettingsController.setVibrateOnEndEnabled(context, true)

        // Rapid duplicate STATE_ACTIVE updates must vibrate only once
        CallSettingsController.registerCallInitialState("call-dup", Call.STATE_RINGING)
        assertEquals(
            CallSettingsController.CallHapticEvent.ANSWERED,
            CallSettingsController.onCallStateTransition(context, "call-dup", Call.STATE_ACTIVE)
        )
        assertNull(CallSettingsController.onCallStateTransition(context, "call-dup", Call.STATE_ACTIVE))
        assertNull(CallSettingsController.onCallStateTransition(context, "call-dup", Call.STATE_ACTIVE))

        // Rapid STATE_DISCONNECTED followed by onCallDestroyed + onCallRemoved must vibrate only once
        assertEquals(
            CallSettingsController.CallHapticEvent.ENDED,
            CallSettingsController.onCallStateTransition(context, "call-dup", Call.STATE_DISCONNECTED)
        )
        assertNull(CallSettingsController.onCallStateTransition(context, "call-dup", Call.STATE_DISCONNECTED))
        assertNull(CallSettingsController.onCallEndedOrRemoved(context, "call-dup"))
        assertNull(CallSettingsController.onCallEndedOrRemoved(context, "call-dup"))

        assertEquals(2, CallSettingsController.dispatchedHapticEventsForTests.size)

        // Blocked call auto-rejected in CallStateManager must NOT trigger an end haptic
        CallSettingsController.registerCallInitialState("call-blocked", Call.STATE_RINGING)
        CallSettingsController.markCallAutoRejectedBlocked("call-blocked")
        assertNull(CallSettingsController.onCallStateTransition(context, "call-blocked", Call.STATE_DISCONNECTED))
        assertNull(CallSettingsController.onCallEndedOrRemoved(context, "call-blocked"))
        assertEquals(2, CallSettingsController.dispatchedHapticEventsForTests.size)
    }

    // -------------------------------------------------------------------------
    // 7. Contact ringtone persistence & honest permission/write failure handling
    // -------------------------------------------------------------------------

    @Test
    fun contactRingtone_persistsAndResetsWithPermission_andFailsHonestlyWithoutPermissionOrMissingContact() = runBlocking {
        Robolectric.buildContentProvider(FakeContactsRingtoneProvider::class.java)
            .create(ContactsContract.AUTHORITY)
        val repo = DialerRepository(context)
        val targetRingtone = "content://media/internal/audio/media/77"

        // Without WRITE_CONTACTS permission -> MUST fail honestly
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_CONTACTS)
        val deniedResult = repo.updateContactRingtone(contactId = 101L, ringtoneUri = targetRingtone)
        assertTrue("Write must fail when WRITE_CONTACTS is denied", deniedResult.isFailure)
        assertEquals(0, FakeContactsRingtoneProvider.updateCalls)

        // Grant WRITE_CONTACTS permission -> missing contact (0 updated rows) MUST fail honestly
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CONTACTS)
        FakeContactsRingtoneProvider.nextUpdateRowCount = 0
        val missingResult = repo.updateContactRingtone(contactId = 999L, ringtoneUri = targetRingtone)
        assertTrue("Write must fail when ContactsContract updates 0 rows", missingResult.isFailure)

        // Invalid contactId <= 0 MUST fail honestly
        val invalidIdResult = repo.updateContactRingtone(contactId = -1L, ringtoneUri = targetRingtone)
        assertTrue(invalidIdResult.isFailure)

        // Valid contact -> persists CUSTOM_RINGTONE URI cleanly
        FakeContactsRingtoneProvider.nextUpdateRowCount = 1
        val savedResult = repo.updateContactRingtone(contactId = 101L, ringtoneUri = targetRingtone)
        assertTrue("Expected contact ringtone write to succeed", savedResult.isSuccess)
        assertEquals(
            targetRingtone,
            FakeContactsRingtoneProvider.lastWrittenValues?.getAsString(ContactsContract.Contacts.CUSTOM_RINGTONE)
        )

        // Null ringtone restores system default by writing SQL NULL to CUSTOM_RINGTONE
        val resetResult = repo.updateContactRingtone(contactId = 101L, ringtoneUri = null)
        assertTrue(resetResult.isSuccess)
        assertTrue(
            FakeContactsRingtoneProvider.lastWrittenValues?.containsKey(ContactsContract.Contacts.CUSTOM_RINGTONE) == true
        )
        assertNull(
            FakeContactsRingtoneProvider.lastWrittenValues?.getAsString(ContactsContract.Contacts.CUSTOM_RINGTONE)
        )

        // ViewModel must surface an honest failure message when permission is denied (never fake success)
        shadowOf(app).denyPermissions(Manifest.permission.WRITE_CONTACTS)
        val vm = DialerViewModel(app)
        val sampleContact = ContactItem(
            id = 101L,
            displayName = "Meera Shah",
            phones = listOf(PhoneNumberEntry(dataId = 1L, number = "+919800000000"))
        )
        vm.updateContactRingtone(sampleContact, targetRingtone, "Morning Chime")
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.uiState.value.snackbarMessage == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20L)
        }
        shadowOf(Looper.getMainLooper()).idle()
        val snackbar = vm.uiState.value.snackbarMessage.orEmpty()
        assertTrue(
            "Expected permission error message, got: $snackbar",
            snackbar.contains("permission", ignoreCase = true)
        )
        assertFalse(
            "Must never claim success when ringtone write failed",
            snackbar.contains("set to Morning Chime", ignoreCase = true)
        )
    }

    // -------------------------------------------------------------------------
    // 8. Existing settings migration & default values
    // -------------------------------------------------------------------------

    @Test
    fun settingsMigrationAndDefaults_preserveLegacyPreferencesAndSafeDefaults() {
        // Fresh install defaults
        assertEquals(
            CallSettingsController.DEFAULT_RINGTONE_TITLE,
            CallSettingsController.getSelectedRingtoneTitle(context)
        )
        assertTrue(CallSettingsController.isVibrateOnRingEnabled(context))
        assertFalse(CallSettingsController.isEdgeLightingEnabled(context))
        assertEquals(
            CallSettingsController.DEFAULT_EDGE_LIGHTING_COLOR,
            CallSettingsController.getEdgeLightingColorLabel(context)
        )
        assertTrue(CallSettingsController.isVibrateOnAnswerEnabled(context))
        assertTrue(CallSettingsController.isVibrateOnEndEnabled(context))

        // Legacy unified key pref_vibrate_answered = false migrates cleanly to both answer & end
        val behaviorPrefs = context.getSharedPreferences(
            CallSettingsController.PREFS_CALL_BEHAVIOR,
            Context.MODE_PRIVATE
        )
        behaviorPrefs.edit()
            .clear()
            .putBoolean(CallSettingsController.KEY_LEGACY_VIBRATE_ANSWERED, false)
            .putString(
                CallSettingsController.KEY_EDGE_LIGHTING_COLOR,
                CallSettingsController.LEGACY_EDGE_LIGHTING_COLOR
            )
            .commit()

        assertFalse(CallSettingsController.isVibrateOnAnswerEnabled(context))
        assertFalse(CallSettingsController.isVibrateOnEndEnabled(context))
        assertEquals(
            CallSettingsController.DEFAULT_EDGE_LIGHTING_COLOR,
            CallSettingsController.getEdgeLightingColorLabel(context)
        )

        // Independent override after migration keeps the other preference intact
        CallSettingsController.setVibrateOnAnswerEnabled(context, true)
        assertTrue(CallSettingsController.isVibrateOnAnswerEnabled(context))
        assertFalse(CallSettingsController.isVibrateOnEndEnabled(context))
    }
}

/**
 * Lightweight Robolectric ContentProvider registered for [ContactsContract.AUTHORITY]
 * to verify real `ContentResolver.update` calls for `ContactsContract.Contacts.CUSTOM_RINGTONE`.
 */
class FakeContactsRingtoneProvider : ContentProvider() {
    companion object {
        var updateCalls: Int = 0
        var lastUpdatedUri: Uri? = null
        var lastWrittenValues: ContentValues? = null
        var nextUpdateRowCount: Int = 1

        fun reset() {
            updateCalls = 0
            lastUpdatedUri = null
            lastWrittenValues = null
            nextUpdateRowCount = 1
        }
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int {
        updateCalls++
        lastUpdatedUri = uri
        lastWrittenValues = values?.let { ContentValues(it) }
        return nextUpdateRowCount
    }
}
