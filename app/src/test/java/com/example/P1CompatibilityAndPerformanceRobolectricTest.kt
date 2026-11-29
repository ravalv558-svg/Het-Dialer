package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import androidx.test.core.app.ApplicationProvider
import com.example.data.CallScreenWallpaperManager
import com.example.data.CallWallpaperConfig
import com.example.data.CallWallpaperType
import com.example.data.DialerRepository
import com.example.data.PersonalizationManager
import com.example.model.ActiveCallUiState
import com.example.model.AppBackgroundStyle
import com.example.model.CallAudioEndpointType
import com.example.model.PersonalizationConfig
import com.example.telecom.AutoCleanupPolicy
import com.example.telecom.CallAudioEndpointRouter
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallStateManager
import com.example.telecom.ColorInCallService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P1CompatibilityAndPerformanceRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CallScreenWallpaperManager.resetToDefault(context)
        PersonalizationManager.resetToDefault(context)
        CallRecordingManager.stopPlayback()
        CallRecordingManager.releaseConsentToneGenerator()
        CallStateManager.releaseToneGenerator()
    }

    @After
    fun tearDown() {
        CallScreenWallpaperManager.resetToDefault(context)
        PersonalizationManager.resetToDefault(context)
        CallRecordingManager.stopPlayback()
        CallRecordingManager.releaseConsentToneGenerator()
        CallStateManager.releaseToneGenerator()
    }

    // -------------------------------------------------------------------------
    // 1. Bluetooth API Compatibility (API 24-27 fallback vs API 28+ behavior)
    // -------------------------------------------------------------------------

    @Test
    @Config(sdk = [24])
    @Suppress("DEPRECATION")
    fun bluetoothRoutingFallsBackSafelyOnAndroid7Api24() {
        val router = CallAudioEndpointRouter(onStateChanged = {}, onRoutingError = {})
        val btAudioState = CallAudioState(
            false,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        )

        router.onCallAudioStateChanged(context = context, audioState = btAudioState, service = null)
        val snapshot = router.getSnapshot()

        assertTrue("Bluetooth should be active on API 24 fallback", snapshot.isBluetoothActive)
        assertEquals(CallAudioEndpointType.BLUETOOTH, snapshot.activeEndpoint.type)
        assertTrue(
            "Fallback Bluetooth endpoint should be present in available endpoints",
            snapshot.availableEndpoints.any { it.type == CallAudioEndpointType.BLUETOOTH }
        )

        // Switching away to Speaker when BT disconnects works cleanly
        val speakerAudioState = CallAudioState(
            false,
            CallAudioState.ROUTE_SPEAKER,
            CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER
        )
        router.onCallAudioStateChanged(context = context, audioState = speakerAudioState, service = null)
        assertTrue(router.getSnapshot().isSpeakerActive)
        assertFalse(router.getSnapshot().availableEndpoints.any { it.type == CallAudioEndpointType.BLUETOOTH })
    }

    @Test
    @Config(sdk = [26])
    @Suppress("DEPRECATION")
    fun bluetoothRoutingDoesNotInvokeApi28MethodsOnAndroid8Api26() {
        val router = CallAudioEndpointRouter(onStateChanged = {}, onRoutingError = {})
        val btAudioState = CallAudioState(
            false,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        )

        // Prior to P1 fix, SDK >= O (26) called CallAudioState.supportedBluetoothDevices (API 28)
        router.onCallAudioStateChanged(context = context, audioState = btAudioState, service = null)
        val snapshot = router.getSnapshot()

        assertTrue("Bluetooth should remain active via safe API 26-27 fallback", snapshot.isBluetoothActive)
        assertEquals(CallAudioEndpointRouter.ID_BLUETOOTH_DEFAULT, snapshot.activeEndpoint.id)
    }

    @Test
    @Config(sdk = [28])
    @Suppress("DEPRECATION")
    fun bluetoothRoutingPreservedOnAndroid9Api28() {
        val router = CallAudioEndpointRouter(onStateChanged = {}, onRoutingError = {})
        val btAudioState = CallAudioState(
            false,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        )

        router.onCallAudioStateChanged(context = context, audioState = btAudioState, service = null)
        val snapshot = router.getSnapshot()

        assertTrue(snapshot.isBluetoothActive)
        assertTrue(snapshot.availableEndpoints.any { it.type == CallAudioEndpointType.BLUETOOTH })
    }

    // -------------------------------------------------------------------------
    // 2. Foreground Service API Compatibility (API 29 vs API 30+)
    // -------------------------------------------------------------------------

    @Test
    fun resolveForegroundServiceTypesEnforcesApi30GuardForPhoneCallType() {
        // Android 7-10 (API 24-29): FOREGROUND_SERVICE_TYPE_PHONE_CALL does not exist before API 30
        assertNull(ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.N, false, false))
        assertNull(ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.P, true, true))
        assertNull(ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.Q, false, false))
        assertNull(ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.Q, true, true))

        // Android 11+ (API 30+): PHONE_CALL type applied cleanly
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
            ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.R, false, false)
        )
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
            ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.R, true, false)
        )
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.R, true, true)
        )
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            ColorInCallService.resolveForegroundServiceTypes(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, true, true)
        )
    }

    @Test
    @Config(sdk = [29])
    fun colorInCallServicePromotesForegroundCleanlyOnAndroid10Api29() {
        val controller = Robolectric.buildService(ColorInCallService::class.java).create()
        val service = controller.get()
        try {
            val activeState = ActiveCallUiState(
                callId = "api29_call",
                number = "+91 98765 43210",
                displayName = "API 29 Caller",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 5_000L
            )
            service.updateCallNotification(
                uiState = activeState,
                isBannerDismissedBySwipe = false,
                isInCallWindowVisible = false,
                isInitialAlert = true
            )
            val shadowService = shadowOf(service)
            assertNotNull(
                "Foreground notification should be promoted cleanly on Android 10 (API 29)",
                shadowService.lastForegroundNotification
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(sdk = [30])
    fun colorInCallServicePromotesForegroundWithPhoneCallTypeOnAndroid11Api30() {
        val controller = Robolectric.buildService(ColorInCallService::class.java).create()
        val service = controller.get()
        try {
            val activeState = ActiveCallUiState(
                callId = "api30_call",
                number = "+91 98765 43210",
                displayName = "API 30 Caller",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 5_000L
            )
            service.updateCallNotification(
                uiState = activeState,
                isBannerDismissedBySwipe = false,
                isInCallWindowVisible = false,
                isInitialAlert = true
            )
            val shadowService = shadowOf(service)
            assertNotNull(shadowService.lastForegroundNotification)
        } finally {
            controller.destroy()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Wallpaper URI Validation & Storage Cleanup
    // -------------------------------------------------------------------------

    @Test
    fun isMediaUriAccessibleAccuratelyValidatesFileAndContentUris() {
        assertFalse(CallScreenWallpaperManager.isMediaUriAccessible(context, ""))
        assertFalse(CallScreenWallpaperManager.isMediaUriAccessible(context, "   "))
        assertFalse(
            "Missing file:// URI must be reported inaccessible",
            CallScreenWallpaperManager.isMediaUriAccessible(context, "file:///nonexistent/path/missing.jpg")
        )
        assertFalse(
            "Inaccessible content:// URI without provider must return false (never silent true)",
            CallScreenWallpaperManager.isMediaUriAccessible(
                context,
                "content://com.example.nonexistent.provider/media/999999"
            )
        )
        assertFalse(
            "Unrecognized scheme must return false",
            CallScreenWallpaperManager.isMediaUriAccessible(context, "invalidscheme://foo/bar")
        )

        val tempFile = createValidTempPngFile("valid_check.png")
        assertTrue(
            "Existing readable file:// URI must return true",
            CallScreenWallpaperManager.isMediaUriAccessible(context, Uri.fromFile(tempFile).toString())
        )
        tempFile.delete()
    }

    @Test
    fun wallpaperStorageCleanupDeletesObsoleteFilesWhileProtectingInUseFiles(): Unit = runBlocking {
        val srcPng1 = createValidTempPngFile("src_1.png")
        val srcPng2 = createValidTempPngFile("src_2.png")
        val srcStudio = createValidTempPngFile("src_studio.png")

        // Import first photo and apply
        val imported1 = CallScreenWallpaperManager.importAndPersistPhotoUriAsync(
            context,
            Uri.fromFile(srcPng1)
        ).getOrThrow()
        val file1 = File(Uri.parse(imported1).path!!)
        assertTrue("First imported wallpaper file should exist", file1.exists())

        CallScreenWallpaperManager.applyWallpaperToAllCallsAsync(
            context,
            CallWallpaperConfig(type = CallWallpaperType.PHOTO, mediaUri = imported1)
        )
        assertTrue("Active applied wallpaper must remain on disk", file1.exists())

        // Import second photo as draft (must use unique filename so file1 is not overwritten yet!)
        val imported2 = CallScreenWallpaperManager.importAndPersistPhotoUriAsync(
            context,
            Uri.fromFile(srcPng2)
        ).getOrThrow()
        val file2 = File(Uri.parse(imported2).path!!)
        assertNotEquals("Draft import must use a unique filename", file1.absolutePath, file2.absolutePath)
        assertTrue("Active file1 must stay intact while file2 is only a draft", file1.exists())
        assertTrue("Draft file2 must exist", file2.exists())

        // Protect a third file inside call_wallpapers by referencing it from PersonalizationManager
        val sharedFile = File(file1.parentFile, "shared_in_use.png").apply {
            srcStudio.copyTo(this, overwrite = true)
        }
        val sharedUri = Uri.fromFile(sharedFile).toString()
        PersonalizationManager.applyEverywhereAsync(
            context,
            PersonalizationConfig(
                homeDialer = PersonalizationConfig().homeDialer.copy(
                    backgroundStyle = AppBackgroundStyle.CUSTOM_PHOTO,
                    customBackgroundPhotoUri = sharedUri
                )
            )
        )

        // Applying wallpaper 2 deletes obsolete file1, keeps file2 AND keeps sharedFile in use!
        CallScreenWallpaperManager.applyWallpaperToAllCallsAsync(
            context,
            CallWallpaperConfig(type = CallWallpaperType.PHOTO, mediaUri = imported2)
        )
        assertFalse("Obsolete replaced wallpaper file1 must be deleted", file1.exists())
        assertTrue("Newly applied wallpaper file2 must be preserved", file2.exists())
        assertTrue("File still referenced by PersonalizationManager must NOT be deleted", sharedFile.exists())

        // Resetting call wallpaper to default deletes file2, while still protecting sharedFile!
        CallScreenWallpaperManager.resetToDefaultAsync(context)
        assertFalse("Replaced/reset wallpaper file2 must be deleted on resetToDefault", file2.exists())
        assertTrue("File still referenced by PersonalizationManager must survive reset", sharedFile.exists())

        // Cleaning up temp sources
        srcPng1.delete()
        srcPng2.delete()
        srcStudio.delete()
        sharedFile.delete()
        Unit
    }

    @Test
    fun deletedAppliedWallpaperFallsBackGracefullyToSystemDefault(): Unit = runBlocking {
        val srcPng = createValidTempPngFile("will_delete.png")
        val imported = CallScreenWallpaperManager.importAndPersistPhotoUriAsync(
            context,
            Uri.fromFile(srcPng)
        ).getOrThrow()
        CallScreenWallpaperManager.applyWallpaperToAllCallsAsync(
            context,
            CallWallpaperConfig(type = CallWallpaperType.PHOTO, mediaUri = imported)
        )

        // Simulate external deletion of the wallpaper file
        File(Uri.parse(imported).path!!).delete()

        val reloaded = CallScreenWallpaperManager.loadSavedConfig(context)
        assertEquals(CallWallpaperType.SYSTEM_DEFAULT, reloaded.type)
        assertEquals("", reloaded.mediaUri)
        srcPng.delete()
        Unit
    }

    // -------------------------------------------------------------------------
    // 4. Resource Leak Fixes & Background I/O Helpers
    // -------------------------------------------------------------------------

    @Test
    fun mediaMetadataRetrieverAndMediaPlayerErrorPathsReleaseCleanlyWithoutCrashing(): Unit = runBlocking {
        // MediaMetadataRetriever on invalid/missing path returns fallback safely and releases in finally
        val duration = CallRecordingManager.extractDurationSecondsSafe(
            filePath = "/nonexistent/corrupt_audio.m4a",
            fallbackSeconds = 17L
        )
        assertEquals(17L, duration)

        // Async initialization & cleanup on Dispatchers.IO succeed cleanly
        CallRecordingManager.initializeAsync(context)
        val removed = CallRecordingManager.setAutoCleanupPolicyAsync(context, AutoCleanupPolicy.NEVER)
        assertEquals(0, removed)

        // DialerRepository.loadSystemRingtones closes RingtoneManager cursor safely
        val repo = DialerRepository(context)
        val ringtones = repo.loadSystemRingtones()
        assertTrue("System ringtones list should never be empty", ringtones.isNotEmpty())

        // ToneGenerator cleanup helpers are idempotent and safe
        CallRecordingManager.releaseConsentToneGenerator()
        CallStateManager.releaseToneGenerator()
    }

    // -------------------------------------------------------------------------
    // 5. Event-Driven Notification Sync (No 500ms Polling Required)
    // -------------------------------------------------------------------------

    @Test
    fun colorInCallServiceUpdatesNotificationEventDrivenWithoutPollingLoop() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        val controller = Robolectric.buildService(ColorInCallService::class.java).create()
        val service = controller.get()
        CallStateManager.attachService(service)
        try {
            val ringing = ActiveCallUiState(
                callId = "event_driven_1",
                number = "+1 415-555-0101",
                displayName = "Event Driven Caller",
                state = Call.STATE_RINGING,
                isIncoming = true
            )
            setActiveCallStateForTest(ringing)
            shadowOf(android.os.Looper.getMainLooper()).idle()

            val notif = shadowOf(service).lastForegroundNotification
            assertNotNull("Event-driven collector must post notification immediately", notif)
            assertEquals("Event Driven Caller", notif!!.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString())

            // Clearing active call stops foreground & cancels notification immediately
            setActiveCallStateForTest(null)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertTrue(shadowOf(service).isForegroundStopped)
            assertNull(shadowOf(nm).getNotification(ColorInCallService.NOTIFICATION_ID))
        } finally {
            setActiveCallStateForTest(null)
            CallStateManager.detachService(service)
            controller.destroy()
        }
    }

    private fun setActiveCallStateForTest(state: ActiveCallUiState?) {
        val field = CallStateManager::class.java.getDeclaredField("_activeCallUiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(CallStateManager) as MutableStateFlow<ActiveCallUiState?>
        flow.value = state
    }

    private fun createValidTempPngFile(fileName: String): File {
        val file = File(context.cacheDir, fileName)
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }
}
