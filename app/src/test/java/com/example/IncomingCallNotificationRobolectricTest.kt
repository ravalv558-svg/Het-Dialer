package com.example

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Build
import android.provider.Settings
import android.telecom.Call
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.telecom.CallActionReceiver
import com.example.telecom.CallStateManager
import com.example.telecom.ColorInCallService
import com.example.telecom.InCallActivity
import com.example.telecom.IncomingCallPermissionHelper
import com.example.telecom.IncomingCallPermissionStatus
import com.example.ui.screens.CallsTabScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager

@Implements(NotificationManager::class)
class TestableShadowNotificationManager : ShadowNotificationManager() {
    companion object {
        @JvmStatic
        var canUseFullScreenIntentResult: Boolean = true
    }

    @Implementation(minSdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun canUseFullScreenIntent(): Boolean = canUseFullScreenIntentResult
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [TestableShadowNotificationManager::class])
class IncomingCallNotificationRobolectricTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private lateinit var context: Context
    private lateinit var notificationManager: NotificationManager
    private lateinit var serviceController: ServiceController<ColorInCallService>
    private lateinit var service: ColorInCallService

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val app = context as Application
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        TestableShadowNotificationManager.canUseFullScreenIntentResult = true
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(notificationManager).setNotificationsEnabled(true)
        notificationManager.cancelAll()
        serviceController = Robolectric.buildService(ColorInCallService::class.java).create()
        service = serviceController.get()
        CallStateManager.attachService(service)
    }

    @After
    fun tearDown() {
        setActiveCallStateForTest(null)
        CallStateManager.detachService(service)
        serviceController.destroy()
        notificationManager.cancelAll()
    }

    private fun setActiveCallStateForTest(state: ActiveCallUiState?) {
        val field = CallStateManager::class.java.getDeclaredField("_activeCallUiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(CallStateManager) as MutableStateFlow<ActiveCallUiState?>
        flow.value = state
    }

    private fun sampleRingingCall(
        name: String? = "Aarav Patel",
        number: String = "+91 98765 43210"
    ) = ActiveCallUiState(
        callId = "incoming_1",
        number = number,
        displayName = name,
        locationLabel = "Mumbai, India",
        state = Call.STATE_RINGING,
        isIncoming = true
    )

    @Test
    fun channelsAreConfiguredWithRequiredImportanceAndPublicVisibility() {
        ColorInCallService.ensureNotificationChannels(context)

        val incomingChannel = notificationManager.getNotificationChannel(
            ColorInCallService.CHANNEL_INCOMING_CALL_ID
        )
        assertNotNull(incomingChannel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, incomingChannel!!.importance)
        assertEquals(Notification.VISIBILITY_PUBLIC, incomingChannel.lockscreenVisibility)

        val ongoingChannel = notificationManager.getNotificationChannel(
            ColorInCallService.CHANNEL_ONGOING_CALL_ID
        )
        assertNotNull(ongoingChannel)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, ongoingChannel!!.importance)
        assertEquals(Notification.VISIBILITY_PUBLIC, ongoingChannel.lockscreenVisibility)
        assertNull(ongoingChannel.sound)
        assertFalse(ongoingChannel.shouldVibrate())
    }

    @Test
    fun incomingCallDisplaysCallerNameAndNumberWithNativeCallStyleAndActions() {
        val ringing = sampleRingingCall(name = "Aarav Patel", number = "+91 98765 43210")
        setActiveCallStateForTest(ringing)

        val notification = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        assertEquals(ColorInCallService.CHANNEL_INCOMING_CALL_ID, notification.channelId)
        assertEquals(Notification.CATEGORY_CALL, notification.category)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertTrue((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertTrue((notification.flags and Notification.FLAG_AUTO_CANCEL) == 0)
        assertTrue((notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) == 0)

        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val verificationText = notification.extras.getCharSequence("android.verificationText")?.toString().orEmpty()
        assertEquals("Aarav Patel", title)
        assertTrue("Expected phone number in subtitle: $text", text.contains("+91 98765 43210"))
        assertEquals("+91 98765 43210", verificationText)

        // Verify native CallStyle template & Answer/Decline PendingIntents
        val styleName = notification.extras.getString(Notification.EXTRA_TEMPLATE)
        assertEquals(Notification.CallStyle::class.java.name, styleName)

        val answerPi = notification.extras.getParcelable(
            Notification.EXTRA_ANSWER_INTENT,
            android.app.PendingIntent::class.java
        )
        val declinePi = notification.extras.getParcelable(
            Notification.EXTRA_DECLINE_INTENT,
            android.app.PendingIntent::class.java
        )
        assertNotNull(answerPi)
        assertNotNull(declinePi)
        assertEquals(
            CallActionReceiver.ACTION_ANSWER_CALL,
            shadowOf(answerPi).savedIntent.action
        )
        assertEquals(
            CallActionReceiver.ACTION_DECLINE_CALL,
            shadowOf(declinePi).savedIntent.action
        )

        // Verify contentIntent, deleteIntent (swipe protection), and unlocked fullScreenIntent (for HUN)
        assertNotNull(notification.contentIntent)
        assertNotNull(notification.deleteIntent)
        assertEquals(
            CallActionReceiver.ACTION_RESTORE_INCOMING_NOTIFICATION,
            shadowOf(notification.deleteIntent).savedIntent.action
        )
        assertNotNull(notification.fullScreenIntent)
    }

    @Test
    fun incomingCallOnLockedScreenIncludesFullScreenIntentWhenPermittedAndMinimizesPrivateExtras() {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowOf(km).setKeyguardLocked(true)

        val ringing = sampleRingingCall(name = "Aarav Patel", number = "+1 415-555-0199")
        val notification = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        assertNotNull(
            "Locked-screen incoming call must attach fullScreenIntent when permitted",
            notification.fullScreenIntent
        )
        assertEquals(
            InCallActivity.ACTION_SYSTEM_FULL_SCREEN_ALERT,
            shadowOf(notification.fullScreenIntent).savedIntent.action
        )
        assertEquals("Aarav Patel", notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)

        // Private optional details should not be exposed unnecessarily on the lock screen
        val subtitleText = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertFalse("Location metadata should be omitted on lock screen", subtitleText.contains("Mumbai"))
        assertNull(
            "Verification text should be omitted on lock screen",
            notification.extras.getCharSequence("android.verificationText")
        )

        // Answer & Decline CallStyle actions remain intact on lock screen
        val answerPi = notification.extras.getParcelable(
            Notification.EXTRA_ANSWER_INTENT,
            android.app.PendingIntent::class.java
        )
        val declinePi = notification.extras.getParcelable(
            Notification.EXTRA_DECLINE_INTENT,
            android.app.PendingIntent::class.java
        )
        assertNotNull(answerPi)
        assertNotNull(declinePi)
        assertEquals(CallActionReceiver.ACTION_ANSWER_CALL, shadowOf(answerPi).savedIntent.action)
        assertEquals(CallActionReceiver.ACTION_DECLINE_CALL, shadowOf(declinePi).savedIntent.action)
    }

    @Test
    fun swipingHeadsUpBannerDoesNotCancelNotificationAndRestoresSilentlyToShade() {
        val ringing = sampleRingingCall(name = "Maya Lin", number = "+1 650-555-0142")
        setActiveCallStateForTest(ringing)

        service.updateCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        val shadowService = shadowOf(service)
        val initialNotif = shadowService.lastForegroundNotification
        assertNotNull(initialNotif)
        assertFalse(shadowService.isLastForegroundNotificationAttached.not())

        // Simulate user swiping away the heads-up banner triggering deleteIntent broadcast
        val receiver = CallActionReceiver()
        receiver.onReceive(
            context,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_RESTORE_INCOMING_NOTIFICATION
            }
        )

        val restoredNotif = shadowOf(notificationManager).getNotification(ColorInCallService.NOTIFICATION_ID)
        assertNotNull("Restored notification must stay accessible in shade", restoredNotif)
        assertTrue((restoredNotif!!.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertTrue(
            "Restored shade notification must not re-pop heads-up banner",
            (restoredNotif.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
        )
        assertNull(
            "Restored shade notification must not carry fullScreenIntent",
            restoredNotif.fullScreenIntent
        )
        assertEquals("Maya Lin", restoredNotif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
    }

    @Test
    fun callWaitingNotificationShowsWaitingCallerNameAndNumber() {
        val waitingState = ActiveCallUiState(
            callId = "primary_1",
            number = "+1 111-222-3333",
            displayName = "Primary Caller",
            state = Call.STATE_ACTIVE,
            isWaitingCallRinging = true,
            waitingCallerName = "Waiting VIP",
            waitingCallNumber = "+1 800-555-0190"
        )

        val notification = service.buildCallNotification(
            uiState = waitingState,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = true,
            isInitialAlert = true
        )

        assertEquals("Waiting VIP", notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue("Waiting caller number must appear: $text", text.contains("+1 800-555-0190"))
    }

    @Test
    fun activeCallUsesSilentOngoingChannelWithCallStyleAndClearsWhenCallEnds() {
        val activeState = ActiveCallUiState(
            callId = "active_1",
            number = "+91 98765 43210",
            displayName = "Aarav Patel",
            state = Call.STATE_ACTIVE,
            connectTimeMillis = System.currentTimeMillis() - 12_000L,
            isIncoming = true
        )
        setActiveCallStateForTest(activeState)

        service.updateCallNotification(
            uiState = activeState,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        val activeNotif = shadowOf(service).lastForegroundNotification
        assertNotNull(activeNotif)
        assertEquals(ColorInCallService.CHANNEL_ONGOING_CALL_ID, activeNotif!!.channelId)
        assertEquals(Notification.CallStyle::class.java.name, activeNotif.extras.getString(Notification.EXTRA_TEMPLATE))
        assertTrue((activeNotif.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertTrue(activeNotif.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false))
        assertNotNull(activeNotif.contentIntent)

        // End call -> notification & foreground service cleared
        setActiveCallStateForTest(null)
        serviceController.unbind()
        assertTrue(shadowOf(service).isForegroundStopped)
        assertNull(shadowOf(notificationManager).getNotification(ColorInCallService.NOTIFICATION_ID))
    }

    @Test
    @Config(sdk = [30])
    fun legacyAndroid11UsesColorizedCallStyleCompatNotificationWithDeclineAndAnswerActions() {
        val ringing = sampleRingingCall(name = "Rohan Shah", number = "+91 99887 76655")
        val notification = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        assertTrue((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertTrue(notification.extras.getBoolean(NotificationCompat.EXTRA_COLORIZED, false))
        assertNotNull(notification.contentIntent)
        assertNotNull(notification.deleteIntent)
        assertNotNull(notification.fullScreenIntent)
        assertEquals("Rohan Shah", notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        val subText = notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        assertEquals("+91 99887 76655", subText)

        val answerPi = androidx.core.os.BundleCompat.getParcelable(
            notification.extras,
            NotificationCompat.EXTRA_ANSWER_INTENT,
            android.app.PendingIntent::class.java
        )
        val declinePi = androidx.core.os.BundleCompat.getParcelable(
            notification.extras,
            NotificationCompat.EXTRA_DECLINE_INTENT,
            android.app.PendingIntent::class.java
        )
        assertNotNull(answerPi)
        assertNotNull(declinePi)
        assertEquals(CallActionReceiver.ACTION_ANSWER_CALL, shadowOf(answerPi).savedIntent.action)
        assertEquals(CallActionReceiver.ACTION_DECLINE_CALL, shadowOf(declinePi).savedIntent.action)
    }

    @Test
    @Config(sdk = [24])
    fun minSdk24Android7BuildsIncomingAndOngoingNotificationsWithoutChannelCrash() {
        ColorInCallService.ensureNotificationChannels(context)
        val ringing = sampleRingingCall(name = "Kiran Mehta", number = "+91 98250 11223")
        val incoming = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        assertTrue((incoming.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertNotNull(incoming.contentIntent)
        assertNotNull(incoming.deleteIntent)
        assertNotNull(incoming.fullScreenIntent)
        assertEquals("Kiran Mehta", incoming.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("+91 98250 11223", incoming.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
    }

    @Test
    fun callActionReceiverAnswerAndDeclineActionsSynchronizeCallStateCleanly() {
        val ringing = sampleRingingCall(name = "Test Caller", number = "+1 212-555-0188")
        setActiveCallStateForTest(ringing)
        CallStateManager.onIncomingNotificationDismissedFromShade()
        assertTrue(CallStateManager.isBannerDismissedBySwipe.value)

        val receiver = CallActionReceiver()
        receiver.onReceive(
            context,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_ANSWER_CALL
            }
        )
        assertFalse(
            "Answering from notification must clear banner-dismissed state",
            CallStateManager.isBannerDismissedBySwipe.value
        )

        receiver.onReceive(
            context,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_DECLINE_CALL
            }
        )
        assertNull(CallStateManager.activeCallUiState.value)
    }

    @Test
    fun tappingNotificationBodyOpensFullScreenIncomingCallInterfaceWithSmsReplyWhileActionsStayIsolated() {
        val ringing = sampleRingingCall(name = "Aarav Patel", number = "+91 98765 43210")
        setActiveCallStateForTest(ringing)

        val notification = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        // 1. Verify separate, non-conflicting PendingIntents for notification body tap, HUN FSI, Answer, and Decline
        val contentSavedIntent = shadowOf(notification.contentIntent).savedIntent
        val fullScreenSavedIntent = shadowOf(notification.fullScreenIntent).savedIntent
        val answerPi = androidx.core.os.BundleCompat.getParcelable(
            notification.extras,
            Notification.EXTRA_ANSWER_INTENT,
            android.app.PendingIntent::class.java
        )
        val declinePi = androidx.core.os.BundleCompat.getParcelable(
            notification.extras,
            Notification.EXTRA_DECLINE_INTENT,
            android.app.PendingIntent::class.java
        )
        assertNotNull(answerPi)
        assertNotNull(declinePi)

        assertEquals(
            com.example.telecom.InCallActivity.ACTION_OPEN_INCOMING_FROM_NOTIFICATION,
            contentSavedIntent.action
        )
        assertTrue(
            contentSavedIntent.getBooleanExtra(
                com.example.telecom.InCallActivity.EXTRA_USER_TAPPED_INCOMING_NOTIFICATION,
                false
            )
        )
        assertEquals(
            com.example.telecom.InCallActivity.ACTION_SYSTEM_FULL_SCREEN_ALERT,
            fullScreenSavedIntent.action
        )
        assertFalse(
            fullScreenSavedIntent.getBooleanExtra(
                com.example.telecom.InCallActivity.EXTRA_USER_TAPPED_INCOMING_NOTIFICATION,
                true
            )
        )
        assertEquals(CallActionReceiver.ACTION_ANSWER_CALL, shadowOf(answerPi).savedIntent.action)
        assertEquals(CallActionReceiver.ACTION_DECLINE_CALL, shadowOf(declinePi).savedIntent.action)
        assertTrue(
            "Notification body tap PendingIntent must launch InCallActivity even over another app",
            (contentSavedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0
        )

        // 2. Simulate user tapping Answer or Decline: must NOT start InCallActivity
        val app = context as android.app.Application
        shadowOf(app).clearNextStartedActivities()
        val receiver = CallActionReceiver()
        receiver.onReceive(context, shadowOf(answerPi).savedIntent)
        assertNull(
            "Tapping Answer on notification must NOT open full-screen InCallActivity while ringing",
            shadowOf(app).nextStartedActivity
        )

        setActiveCallStateForTest(ringing)
        shadowOf(app).clearNextStartedActivities()
        receiver.onReceive(context, shadowOf(declinePi).savedIntent)
        assertNull(
            "Tapping Decline on notification must NOT open full-screen InCallActivity",
            shadowOf(app).nextStartedActivity
        )

        // 3. Simulate system launching legitimate fullScreenIntent (ACTION_SYSTEM_FULL_SCREEN_ALERT):
        // must remain open so locked-screen / full-screen incoming calls are not immediately dismissed,
        // while a stray non-incoming launch (ACTION_OPEN_ACTIVE_CALL while ringing) still dismisses safely.
        setActiveCallStateForTest(ringing)
        val legitimateFullScreenController = Robolectric.buildActivity(
            InCallActivity::class.java,
            fullScreenSavedIntent
        ).create().start().resume()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(
            "Legitimate full-screen incoming alert must NOT be immediately dismissed",
            legitimateFullScreenController.get().isFinishing
        )
        legitimateFullScreenController.pause().stop().destroy()

        setActiveCallStateForTest(ringing)
        val strayNonIncomingIntent = Intent(context, InCallActivity::class.java).apply {
            action = InCallActivity.ACTION_OPEN_ACTIVE_CALL
            putExtra(InCallActivity.EXTRA_USER_TAPPED_INCOMING_NOTIFICATION, false)
        }
        val strayController = Robolectric.buildActivity(
            InCallActivity::class.java,
            strayNonIncomingIntent
        ).create().start().resume()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(
            "Stray non-incoming launch while ringing must dismiss cleanly",
            strayController.get().isFinishing
        )
        strayController.pause().stop().destroy()

        // 4. Simulate user tapping the notification body (contentIntent): MUST open full-screen InCallActivity
        // with caller name, phone number, Answer, Decline, and SMS Reply controls visible.
        setActiveCallStateForTest(ringing)
        ActivityScenario.launch<com.example.telecom.InCallActivity>(contentSavedIntent).use { scenario ->
            composeTestRule.waitForIdle()
            scenario.onActivity { activity ->
                assertFalse(
                    "Tapping notification body must keep full-screen InCallActivity open while ringing",
                    activity.isFinishing
                )
            }
            assertTrue(CallStateManager.isInCallActivityVisible.value)
            composeTestRule.onNodeWithTag("incoming_fullscreen_container").assertIsDisplayed()
            composeTestRule.onNodeWithText("Aarav Patel").assertIsDisplayed()
            composeTestRule.onNodeWithText("+91 98765 43210").assertIsDisplayed()
            composeTestRule.onNodeWithTag("incoming_answer_button").assertIsDisplayed()
            composeTestRule.onNodeWithTag("incoming_decline_button").assertIsDisplayed()
            composeTestRule.onNodeWithTag("incoming_sms_reply_button").assertIsDisplayed()
        }
    }

    @Test
    fun swipedHeadsUpRestoredInShadeStillOpensFullScreenIncomingCallOnTap() {
        val ringing = sampleRingingCall(name = "Maya Lin", number = "+1 650-555-0142")
        setActiveCallStateForTest(ringing)

        service.updateCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        val receiver = CallActionReceiver()
        receiver.onReceive(
            context,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_RESTORE_INCOMING_NOTIFICATION
            }
        )

        val restoredNotif = shadowOf(notificationManager).getNotification(ColorInCallService.NOTIFICATION_ID)
        assertNotNull(restoredNotif)
        assertNotNull(restoredNotif!!.contentIntent)
        val restoredTapIntent = shadowOf(restoredNotif.contentIntent).savedIntent
        assertEquals(
            com.example.telecom.InCallActivity.ACTION_OPEN_INCOMING_FROM_NOTIFICATION,
            restoredTapIntent.action
        )
        assertTrue(
            restoredTapIntent.getBooleanExtra(
                com.example.telecom.InCallActivity.EXTRA_USER_TAPPED_INCOMING_NOTIFICATION,
                false
            )
        )
    }

    @Test
    fun inCallActivityKeepsLegitimateFullScreenIncomingCallOpenOnLockedScreenAndProtectsPrivateExtras() {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowOf(km).setKeyguardLocked(true)

        val ringing = sampleRingingCall(name = "Aarav Patel", number = "+91 98765 43210")
        setActiveCallStateForTest(ringing)

        val notification = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )
        assertNotNull(notification.fullScreenIntent)
        val fullScreenIntent = shadowOf(notification.fullScreenIntent).savedIntent

        ActivityScenario.launch<InCallActivity>(fullScreenIntent).use { scenario ->
            composeTestRule.waitForIdle()
            scenario.onActivity { activity ->
                assertFalse(
                    "InCallActivity must NOT dismiss a legitimate full-screen incoming call on the lock screen",
                    activity.isFinishing
                )
            }
            assertTrue(CallStateManager.isInCallActivityVisible.value)
            composeTestRule.onNodeWithTag("incoming_fullscreen_container").assertIsDisplayed()
            composeTestRule.onNodeWithText("Aarav Patel").assertIsDisplayed()
            composeTestRule.onNodeWithTag("incoming_answer_button").assertIsDisplayed()
            composeTestRule.onNodeWithTag("incoming_decline_button").assertIsDisplayed()
            // Private extras (SMS reply pill, location, duplicate phone number) stay hidden while locked
            composeTestRule.onNodeWithTag("incoming_sms_reply_button").assertDoesNotExist()
            composeTestRule.onNodeWithTag("incoming_caller_location").assertDoesNotExist()
        }
    }

    @Test
    @Config(sdk = [34], shadows = [TestableShadowNotificationManager::class])
    fun android14FullScreenIntentPermissionGrantedAttachesFullScreenIntent() {
        TestableShadowNotificationManager.canUseFullScreenIntentResult = true
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowOf(km).setKeyguardLocked(true)

        val status = IncomingCallPermissionHelper.evaluate(context)
        assertTrue(status.canUseFullScreenIntent)
        assertFalse(status.requiresFullScreenIntentRecovery)
        assertTrue(service.canUseFullScreenCallIntent())

        val ringing = sampleRingingCall(name = "Priya Nair", number = "+91 98201 55443")
        val notification = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        assertNotNull(
            "Android 14+ with full-screen intent permission granted must attach fullScreenIntent",
            notification.fullScreenIntent
        )
        assertEquals(
            InCallActivity.ACTION_SYSTEM_FULL_SCREEN_ALERT,
            shadowOf(notification.fullScreenIntent).savedIntent.action
        )
    }

    @Test
    @Config(sdk = [34], shadows = [TestableShadowNotificationManager::class])
    fun android14FullScreenIntentPermissionDeniedOmitsFullScreenIntentAndProvidesSafeSettingsIntent() {
        TestableShadowNotificationManager.canUseFullScreenIntentResult = false
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowOf(km).setKeyguardLocked(true)

        val status = IncomingCallPermissionHelper.evaluate(context)
        assertFalse(status.canUseFullScreenIntent)
        assertTrue(status.requiresFullScreenIntentRecovery)
        assertFalse(service.canUseFullScreenCallIntent())

        val ringing = sampleRingingCall(name = "Priya Nair", number = "+91 98201 55443")
        val notification = service.buildCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true
        )

        assertNull(
            "Android 14+ with full-screen intent permission denied must NOT rely on fullScreenIntent",
            notification.fullScreenIntent
        )
        assertNotNull("Tap-to-open contentIntent must remain intact", notification.contentIntent)
        assertEquals(Notification.CallStyle::class.java.name, notification.extras.getString(Notification.EXTRA_TEMPLATE))

        // Verify Android 14+ settings intent routes to ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT when supported
        val shadowPm = shadowOf(context.packageManager)
        val settingsComponent = ComponentName("com.android.settings", "com.android.settings.ManageFullScreenIntentActivity")
        shadowPm.addActivityIfNotPresent(settingsComponent)
        shadowPm.addIntentFilterForActivity(
            settingsComponent,
            IntentFilter(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("package")
            }
        )
        val fsiSettingsIntent = IncomingCallPermissionHelper.buildFullScreenIntentSettingsIntent(context)
        assertNotNull(fsiSettingsIntent)
        assertEquals(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, fsiSettingsIntent!!.action)
        assertEquals("package:${context.packageName}", fsiSettingsIntent.dataString)
    }

    @Test
    @Config(sdk = [33])
    fun android13PostNotificationsGrantedAllowsIncomingCallNotificationPosting() {
        val app = context as Application
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(notificationManager).setNotificationsEnabled(true)

        val status = IncomingCallPermissionHelper.evaluate(context)
        assertTrue(status.hasPostNotificationsPermission)
        assertTrue(status.canPostIncomingCallNotifications)
        assertFalse(status.requiresNotificationRecovery)

        val ringing = sampleRingingCall(name = "Dev Shah", number = "+91 98111 22334")
        setActiveCallStateForTest(ringing)
        service.updateCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true,
            forceRepost = true
        )

        val posted = shadowOf(notificationManager).getNotification(ColorInCallService.NOTIFICATION_ID)
        assertNotNull("Notification must be posted when POST_NOTIFICATIONS is granted", posted)
        assertEquals("Dev Shah", posted!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
    }

    @Test
    @Config(sdk = [33])
    fun android13PostNotificationsDeniedDegradesGracefullyWithoutCrashOrUnauthorizedActivityLaunch() {
        val app = context as Application
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(app).clearNextStartedActivities()

        val status = IncomingCallPermissionHelper.evaluate(context)
        assertFalse(status.hasPostNotificationsPermission)
        assertFalse(status.canPostIncomingCallNotifications)
        assertTrue(status.requiresNotificationRecovery)

        val recoveryMessage = IncomingCallPermissionHelper.notificationDisabledRecoveryMessage(status)
        assertTrue(
            "Recovery guidance must clearly explain incoming-call notification presentation cannot be guaranteed",
            recoveryMessage.contains("cannot be guaranteed", ignoreCase = true)
        )

        val ringing = sampleRingingCall(name = "Dev Shah", number = "+91 98111 22334")
        setActiveCallStateForTest(ringing)
        service.updateCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = true,
            forceRepost = true
        )

        // Foreground service remains healthy without crashing, and observed status reflects denial
        assertNotNull(shadowOf(service).lastForegroundNotification)
        assertTrue(IncomingCallPermissionHelper.lastObservedStatus.value.requiresNotificationRecovery)

        // Once already in foreground, subsequent forceRepost must skip direct nm.notify() while denied
        // and must NEVER launch an unauthorized background activity to bypass Android restrictions.
        notificationManager.cancelAll()
        service.updateCallNotification(
            uiState = ringing,
            isBannerDismissedBySwipe = false,
            isInCallWindowVisible = false,
            isInitialAlert = false,
            forceRepost = true
        )
        assertNull(shadowOf(notificationManager).getNotification(ColorInCallService.NOTIFICATION_ID))
        assertNull(
            "Must not launch unauthorized background activity when notifications are denied",
            shadowOf(app).nextStartedActivity
        )
    }

    @Test
    fun notificationDisabledAndFullScreenIntentDeniedRecoveryGuidanceIsStrictlyUserInitiated() {
        var notificationSettingsClicks = 0
        var fullScreenSettingsClicks = 0

        // 1. Notifications disabled recovery banner
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        CallsTabScreen(
                            callLogs = emptyList(),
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
                            incomingCallPermissionStatus = IncomingCallPermissionStatus(
                                hasPostNotificationsPermission = false,
                                areNotificationsEnabled = true,
                                isIncomingCallChannelBlocked = false,
                                canUseFullScreenIntent = true
                            ),
                            onOpenNotificationSettings = { notificationSettingsClicks++ },
                            onOpenFullScreenIntentSettings = { fullScreenSettingsClicks++ }
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            assertEquals("Settings must NEVER be auto-launched on composition", 0, notificationSettingsClicks)
            composeTestRule.onNodeWithTag("banner_notifications_disabled").assertIsDisplayed()
            composeTestRule.onNodeWithTag("banner_enable_notifications_btn").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            assertEquals(1, notificationSettingsClicks)
            assertEquals(0, fullScreenSettingsClicks)
        }

        // 2. Android 14+ Full-screen intent denied recovery banner
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MyApplicationTheme {
                        CallsTabScreen(
                            callLogs = emptyList(),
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
                            incomingCallPermissionStatus = IncomingCallPermissionStatus(
                                hasPostNotificationsPermission = true,
                                areNotificationsEnabled = true,
                                isIncomingCallChannelBlocked = false,
                                canUseFullScreenIntent = false
                            ),
                            onOpenNotificationSettings = { notificationSettingsClicks++ },
                            onOpenFullScreenIntentSettings = { fullScreenSettingsClicks++ }
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            assertEquals("Full-screen settings must NEVER be auto-launched on composition", 0, fullScreenSettingsClicks)
            composeTestRule.onNodeWithTag("banner_fullscreen_intent_denied").assertIsDisplayed()
            composeTestRule.onNodeWithTag("banner_enable_fullscreen_intent_btn").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            assertEquals(1, fullScreenSettingsClicks)
        }
    }
}
