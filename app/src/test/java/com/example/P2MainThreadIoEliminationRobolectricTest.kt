package com.example

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.telecom.Call
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppIconManager
import com.example.data.AppIconOption
import com.example.data.AppIconSwitchResult
import com.example.data.CallScreenWallpaperManager
import com.example.data.ContactPhotoProcessor
import com.example.data.DialerRepository
import com.example.data.PersonalizationManager
import com.example.model.ActiveCallUiState
import com.example.model.AppThemeMode
import com.example.model.ContactFormData
import com.example.model.ContactSortOrder
import com.example.model.OutgoingSimPreferenceMode
import com.example.model.RingtoneOption
import com.example.model.SpeedDialEntry
import com.example.telecom.CallRecordingAudioFormat
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallStateManager
import com.example.telecom.InCallActivity
import com.example.viewmodel.DialerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext

/**
 * P2-3 Regression Suite: Main-Thread I/O Elimination & Background Dispatcher Verification.
 *
 * Covers:
 * 1. ViewModel initialization without main-thread disk/SharedPreferences I/O.
 * 2. Personalization preference loading & persistence off the main thread.
 * 3. Speed Dial 1-9 persistence & legacy migration off the main thread.
 * 4. Contact image decoding, downsampling, cropping & JPEG compression on background dispatchers.
 * 5. InCallActivity call-note async reads & writes with destroyed-activity safety.
 * 6. CallRecordingManager async initialization, capability inspection, rename & delete.
 * 7. Coroutine cancellation & lifecycle cleanup.
 * 8. Preference update consistency under rapid sequential/concurrent updates.
 * 9. Existing call-state responsiveness (call controls never blocked by background I/O).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P2MainThreadIoEliminationRobolectricTest {

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app.applicationContext

        clearPrefs("color_dialer_prefs_v1")
        clearPrefs("het_speed_dial_prefs_v1")
        clearPrefs("het_dual_sim_prefs_v1")
        clearPrefs("het_personalization_studio_v1")
        clearPrefs("het_call_wallpaper_prefs_v1")
        clearPrefs("het_app_icon_prefs_v1")
        clearPrefs("het_call_recording_prefs_v1")

        File(context.filesDir, "CallRecordings").deleteRecursively()
        CallStateManager.setActiveCallUiStateForTesting(null)
        CallRecordingManager.initialize(context)
        PersonalizationManager.reloadFromStorage(context)
    }

    @After
    fun tearDown() {
        CallStateManager.setActiveCallUiStateForTesting(null)
        CallRecordingManager.stopPlayback()
    }

    private fun clearPrefs(name: String) {
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(15L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition not met within ${timeoutMs}ms", predicate())
    }

    private class MainThreadTrackingContext(
        base: Context,
        val mainThreadPrefAccessCount: AtomicInteger = AtomicInteger(0)
    ) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                mainThreadPrefAccessCount.incrementAndGet()
            }
            return super.getSharedPreferences(name, mode)
        }
    }

    private class ThreadRecordingDispatcher(
        private val delegate: CoroutineDispatcher
    ) : CoroutineDispatcher() {
        val ranOnMainThread = AtomicBoolean(false)
        val dispatchCount = AtomicInteger(0)
        val threadNames = CopyOnWriteArrayList<String>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            delegate.dispatch(context) {
                dispatchCount.incrementAndGet()
                threadNames.add(Thread.currentThread().name)
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    ranOnMainThread.set(true)
                }
                block.run()
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. ViewModel initialization without main-thread disk/SharedPreferences I/O
    // -------------------------------------------------------------------------

    @Test
    fun repositoryAndViewModelInitialization_avoidMainThreadSharedPreferencesIo_andLoadAsync() {
        // Pre-populate persisted preferences before ViewModel starts.
        val setupRepo = DialerRepository(context)
        setupRepo.setThemeMode(AppThemeMode.DARK)
        setupRepo.setContactSortOrder(ContactSortOrder.NAME_DESC)
        setupRepo.setVibrationEnabled(false)
        setupRepo.saveOutgoingSimPreference(OutgoingSimPreferenceMode.ASK_EVERY_TIME, null)
        setupRepo.saveSpeedDialEntry(
            SpeedDialEntry(digit = 3, phoneNumber = "+15550103", contactName = "Aria")
        )

        // DialerRepository construction itself must be lazy and perform 0 main-thread SharedPreferences reads.
        val trackingContext = MainThreadTrackingContext(context)
        val lazyRepo = DialerRepository(trackingContext)
        assertNotNull(lazyRepo)
        assertEquals(
            "DialerRepository constructor must not read SharedPreferences on the main thread",
            0,
            trackingContext.mainThreadPrefAccessCount.get()
        )

        // DialerViewModel starts immediately with safe defaults and loads persisted prefs asynchronously on IO.
        val viewModel = DialerViewModel(app)
        waitUntil {
            val s = viewModel.uiState.value
            s.themeMode == AppThemeMode.DARK &&
                s.sortOrder == ContactSortOrder.NAME_DESC &&
                !s.vibrationEnabled &&
                s.outgoingSimPreference.mode == OutgoingSimPreferenceMode.ASK_EVERY_TIME &&
                s.speedDialEntries[3]?.phoneNumber == "+15550103"
        }

        val state = viewModel.uiState.value
        assertEquals(AppThemeMode.DARK, state.themeMode)
        assertEquals(ContactSortOrder.NAME_DESC, state.sortOrder)
        assertFalse(state.vibrationEnabled)
        assertEquals(OutgoingSimPreferenceMode.ASK_EVERY_TIME, state.outgoingSimPreference.mode)
        assertEquals("Aria", state.speedDialEntries[3]?.contactName)
    }

    // -------------------------------------------------------------------------
    // 2. Personalization preference loading & persistence off the main thread
    // -------------------------------------------------------------------------

    @Test
    fun personalizationManager_asyncLoadingAndPersistence_runsOffMainThreadAndPersists() = runBlocking {
        val trackingContext = MainThreadTrackingContext(context)

        PersonalizationManager.ensureInitializedAsync(trackingContext)
        PersonalizationManager.updateDraft {
            it.copy(
                themeMode = AppThemeMode.DARK,
                primaryColorArgb = 0xFF1E88E5,
                activeThemeName = "Oceanic Glass"
            )
        }
        val applied = PersonalizationManager.applyEverywhereAsync(trackingContext)
        assertEquals(AppThemeMode.DARK, applied.themeMode)
        assertEquals(0xFF1E88E5, applied.primaryColorArgb)

        val saveResult = PersonalizationManager.saveCustomThemeAsync(trackingContext, "Oceanic Saved")
        assertTrue(saveResult.isSuccess)
        val savedTheme = saveResult.getOrThrow()

        val renameResult = PersonalizationManager.renameCustomThemeAsync(
            trackingContext,
            savedTheme.id,
            "Oceanic Renamed"
        )
        assertTrue(renameResult.isSuccess)
        assertEquals("Oceanic Renamed", renameResult.getOrThrow().name)

        val applySavedResult = PersonalizationManager.applySavedOrPresetThemeAsync(
            trackingContext,
            savedTheme.id
        )
        assertTrue(applySavedResult.isSuccess)
        assertEquals("Oceanic Renamed", applySavedResult.getOrThrow().activeThemeName)

        // Verify persisted state survives clean reload from storage on Dispatchers.IO.
        val reloaded = withContext(Dispatchers.IO) {
            PersonalizationManager.reloadFromStorage(trackingContext)
        }
        assertEquals(AppThemeMode.DARK, reloaded.themeMode)
        assertEquals("Oceanic Renamed", reloaded.activeThemeName)
        assertTrue(PersonalizationManager.savedThemes.value.any { it.name == "Oceanic Renamed" })

        val deleted = PersonalizationManager.deleteCustomThemeAsync(trackingContext, savedTheme.id)
        assertTrue(deleted)
        assertFalse(PersonalizationManager.savedThemes.value.any { it.id == savedTheme.id })

        assertEquals(
            "Personalization async operations must not access SharedPreferences on the main thread",
            0,
            trackingContext.mainThreadPrefAccessCount.get()
        )
    }

    // -------------------------------------------------------------------------
    // 3. Speed Dial 1–9 persistence & migration off the main thread
    // -------------------------------------------------------------------------

    @Test
    fun speedDial_asyncMigrationAndConcurrentUpdates_preserveAllDigits1To9() = runBlocking {
        // Seed legacy speed dial keys in color_dialer_prefs_v1 for digits 2 and 5.
        context.getSharedPreferences("color_dialer_prefs_v1", Context.MODE_PRIVATE)
            .edit()
            .putString("pref_speed_dial_2", "+15550002")
            .putString("pref_speed_dial_5", "+15550005")
            .apply()

        val trackingContext = MainThreadTrackingContext(context)
        val repository = DialerRepository(trackingContext)

        val migrated = repository.loadSpeedDialEntriesAsync()
        assertEquals("+15550002", migrated[2]?.phoneNumber)
        assertEquals("+15550005", migrated[5]?.phoneNumber)

        // Concurrently assign remaining digits on Dispatchers.IO and verify no lost updates.
        val jobs = listOf(1, 3, 4, 6, 7, 8, 9).map { digit ->
            async(Dispatchers.IO) {
                repository.saveSpeedDialEntry(
                    SpeedDialEntry(
                        digit = digit,
                        phoneNumber = "+1555000$digit",
                        contactName = "Contact $digit"
                    )
                )
            }
        }
        jobs.awaitAll()

        val allEntries = repository.loadSpeedDialEntriesAsync()
        assertEquals(9, allEntries.size)
        for (digit in 1..9) {
            assertEquals("+1555000$digit", allEntries[digit]?.phoneNumber)
        }

        // Clear digit 5 and verify persistence.
        withContext(Dispatchers.IO) {
            repository.clearSpeedDialEntry(5)
        }
        val afterClear = repository.loadSpeedDialEntriesAsync()
        assertEquals(8, afterClear.size)
        assertFalse(afterClear.containsKey(5))
        assertEquals(
            "Async Speed Dial migration & persistence must not touch SharedPreferences on Main",
            0,
            trackingContext.mainThreadPrefAccessCount.get()
        )
    }

    // -------------------------------------------------------------------------
    // 4. Contact image processing on a background dispatcher
    // -------------------------------------------------------------------------

    @Test
    fun contactPhotoProcessor_decodesDownsamplesCropsAndCompressesOffMainThread() = runBlocking {
        // Verify power-of-2 downsampling calculation for oversized camera photos.
        assertEquals(2, ContactPhotoProcessor.calculateInSampleSize(4096, 3072, 1024, 1024))
        assertEquals(4, ContactPhotoProcessor.calculateInSampleSize(4096, 4096, 1024, 1024))
        assertEquals(8, ContactPhotoProcessor.calculateInSampleSize(4096, 4096, 512, 512))
        assertEquals(1, ContactPhotoProcessor.calculateInSampleSize(512, 512, 1024, 1024))

        // Write a real 1600x1200 PNG to cache so ContentResolver can open it via file:// URI.
        val sourceBitmap = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        sourceBitmap.eraseColor(Color.rgb(34, 140, 220))
        val imageFile = File(context.cacheDir, "p2_3_contact_photo_test.png")
        FileOutputStream(imageFile).use { fos ->
            sourceBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        sourceBitmap.recycle()

        val ioRecorder = ThreadRecordingDispatcher(Dispatchers.IO)
        val computeRecorder = ThreadRecordingDispatcher(Dispatchers.Default)

        try {
            val decoded = ContactPhotoProcessor.decodeSampledBitmapFromUri(
                context = context,
                uri = Uri.fromFile(imageFile),
                maxDimensionPx = 512,
                ioDispatcher = ioRecorder,
                computeDispatcher = computeRecorder
            )
            assertNotNull("Sampled bitmap should decode cleanly", decoded)
            assertTrue("Decoded width must be bounded <= 512", decoded!!.width <= 512)
            assertTrue("Decoded height must be bounded <= 512", decoded.height <= 512)
            assertFalse("IO decode must never run on Main thread", ioRecorder.ranOnMainThread.get())
            assertFalse("Compute scaling must never run on Main thread", computeRecorder.ranOnMainThread.get())
            assertTrue("IO dispatcher should be invoked", ioRecorder.dispatchCount.get() >= 2)
            assertTrue("Compute dispatcher should be invoked", computeRecorder.dispatchCount.get() >= 2)

            val cropped = ContactPhotoProcessor.cropAndCompressContactPhoto(
                source = decoded,
                zoom = 1.5f,
                panX = 12f,
                panY = -8f,
                outputSize = 320,
                jpegQuality = 90,
                computeDispatcher = computeRecorder
            )
            assertEquals(320, cropped.previewBitmap.width)
            assertEquals(320, cropped.previewBitmap.height)
            assertTrue("Compressed JPEG bytes must be non-empty", cropped.jpegBytes.isNotEmpty())
            assertFalse("Crop & JPEG compression must never run on Main thread", computeRecorder.ranOnMainThread.get())

            // Verify persisted JPEG bytes decode back off-main-thread cleanly.
            val previewFromBytes = ContactPhotoProcessor.decodePreviewBitmapFromBytes(
                bytes = cropped.jpegBytes,
                maxDimensionPx = 256,
                computeDispatcher = computeRecorder
            )
            assertNotNull(previewFromBytes)
            assertTrue(previewFromBytes!!.width <= 256)
            assertFalse(computeRecorder.ranOnMainThread.get())

            // Verify safeRecycle recycles temporary bitmaps idempotently without throwing.
            ContactPhotoProcessor.safeRecycle(decoded)
            ContactPhotoProcessor.safeRecycle(decoded)
            assertTrue(decoded.isRecycled)

            ContactPhotoProcessor.safeRecycle(cropped.previewBitmap)
            ContactPhotoProcessor.safeRecycle(previewFromBytes)
        } finally {
            imageFile.delete()
        }
    }

    // -------------------------------------------------------------------------
    // 5. InCallActivity call-note reads & writes
    // -------------------------------------------------------------------------

    @Test
    fun inCallActivityAndRepository_callNoteReadWriteRunsOffMainThreadAndSurvivesDestroy() {
        val trackingContext = MainThreadTrackingContext(context)
        val ioRecorder = ThreadRecordingDispatcher(Dispatchers.IO)
        val repo = DialerRepository(trackingContext)

        val loaded = runBlocking {
            repo.saveCallNoteAsync("+15551234567", "Discuss project timeline", ioDispatcher = ioRecorder)
            repo.loadCallNoteAsync("+15551234567", ioDispatcher = ioRecorder)
        }

        assertEquals("Discuss project timeline", loaded)
        assertFalse("Call note I/O must not execute on Main thread", ioRecorder.ranOnMainThread.get())
        assertEquals(0, trackingContext.mainThreadPrefAccessCount.get())

        // Launch InCallActivity with an active call and verify it starts & destroys cleanly without stalling on I/O.
        CallStateManager.setActiveCallUiStateForTesting(
            ActiveCallUiState(
                callId = "call_p2_3_active",
                number = "+15551234567",
                displayName = "Kiran Shah",
                state = Call.STATE_ACTIVE,
                isIncoming = false,
                connectTimeMillis = System.currentTimeMillis() - 5_000L
            )
        )
        val intent = Intent(context, InCallActivity::class.java).apply {
            action = InCallActivity.ACTION_OPEN_ACTIVE_CALL
            putExtra(InCallActivity.EXTRA_FORCE_FULL_ACTIVE_UI, true)
        }
        val controller = Robolectric.buildActivity(InCallActivity::class.java, intent)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        assertFalse("Active InCallActivity should remain open during active call", activity.isFinishing)

        // Destroy while background coroutines may be in flight — lifecycleScope cancels cleanly without crashing.
        controller.pause().stop().destroy()
        assertTrue(activity.isDestroyed)
    }

    // -------------------------------------------------------------------------
    // 6. CallRecordingManager initialization & async operations
    // -------------------------------------------------------------------------

    @Test
    fun callRecordingManager_asyncInitializeCapabilitiesRenameAndDelete_runOffMainThread() = runBlocking {
        val trackingContext = MainThreadTrackingContext(context)

        // Fast snapshot for initial Compose render must not perform SharedPreferences disk I/O.
        val fastSnapshot = CallRecordingManager.inspectDeviceCapabilitiesFastSnapshot(trackingContext)
        assertNotNull(fastSnapshot)
        assertEquals(0, trackingContext.mainThreadPrefAccessCount.get())

        // Full initializeAsync and inspectDeviceCapabilitiesAsync run on Dispatchers.IO.
        CallRecordingManager.initializeAsync(trackingContext)
        CallRecordingManager.setFeatureEnabledAsync(trackingContext, true)
        CallRecordingManager.setAutoRecordEnabledAsync(trackingContext, true)
        val capabilityReport = CallRecordingManager.inspectDeviceCapabilitiesAsync(trackingContext)
        assertTrue(capabilityReport.storageDirectoryPath.isNotBlank())

        // Seed a verified internal recording file and test renameRecordingAsync + deleteRecordingAsync.
        val saved = withContext(Dispatchers.IO) {
            CallRecordingManager.saveVerifiedInternalRecordingFile(
                context = trackingContext,
                phoneNumber = "+15559990000",
                displayName = "Initial Title",
                isIncoming = false,
                durationSeconds = 18L,
                audioFormat = CallRecordingAudioFormat.M4A_AAC
            )
        }
        assertNotNull(saved)
        val recId = saved!!.id
        val audioFile = File(saved.filePath)
        assertTrue(audioFile.exists())

        CallRecordingManager.renameRecordingAsync(trackingContext, recId, "Renamed Async Call")
        assertEquals(
            "Renamed Async Call",
            CallRecordingManager.sessionState.value.savedRecordings.firstOrNull { it.id == recId }?.title
        )

        CallRecordingManager.deleteRecordingAsync(trackingContext, recId)
        assertFalse(audioFile.exists())
        assertTrue(
            CallRecordingManager.sessionState.value.savedRecordings.none { it.id == recId }
        )
        assertEquals(
            "Async CallRecordingManager operations must not read/write SharedPreferences on Main",
            0,
            trackingContext.mainThreadPrefAccessCount.get()
        )
    }

    // -------------------------------------------------------------------------
    // 7. Coroutine cancellation & lifecycle cleanup
    // -------------------------------------------------------------------------

    @Test
    fun cancelledCoroutineScopes_abortInFlightIoCleanlyWithoutStaleStateUpdates() = runBlocking {
        val trackingContext = MainThreadTrackingContext(context)
        val repo = DialerRepository(trackingContext)
        val staleUiValue = AtomicReference("initial")
        val cancellationObserved = AtomicBoolean(false)

        val scopedSupervisor = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val job = scopedSupervisor.launch {
            try {
                delay(250L)
                val note = repo.loadCallNoteAsync("+15550001")
                staleUiValue.set(note)
            } catch (e: CancellationException) {
                cancellationObserved.set(true)
                throw e
            }
        }

        delay(25L)
        scopedSupervisor.cancel()
        job.join()

        assertTrue("Cancelling scope should propagate CancellationException cleanly", cancellationObserved.get())
        assertEquals("Cancelled coroutine must not overwrite UI state", "initial", staleUiValue.get())

        // Verify cancelling ContactPhotoProcessor work also respects coroutine cancellation.
        val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val byteStream = ByteArrayOutputStream().apply {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, this)
        }.toByteArray()
        bmp.recycle()

        val decodeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        decodeScope.cancel()
        val cancelledResult = decodeScope.launch {
            ContactPhotoProcessor.decodePreviewBitmapFromBytes(byteStream)
        }
        cancelledResult.join()
        assertTrue(cancelledResult.isCancelled)
    }

    // -------------------------------------------------------------------------
    // 8. Preference update consistency
    // -------------------------------------------------------------------------

    @Test
    fun rapidPreferenceUpdates_andAppIconSwitch_convergeConsistentlyWithoutRaceCorruption() {
        val viewModel = DialerViewModel(app)
        waitUntil { viewModel.uiState.value.ringtones.isNotEmpty() || viewModel.uiState.value.vibrationEnabled }

        // Fire rapid sequential updates to theme, vibration, ringtone, and profile.
        viewModel.setThemeMode(AppThemeMode.LIGHT)
        viewModel.setThemeMode(AppThemeMode.DARK)
        viewModel.setThemeMode(AppThemeMode.FOLLOW_SYSTEM)
        viewModel.setThemeMode(AppThemeMode.DARK)

        viewModel.setVibrationEnabled(false)
        viewModel.setVibrationEnabled(true)
        viewModel.setVibrationEnabled(false)

        val customRingtone = RingtoneOption(
            title = "Studio Chime",
            uriString = "content://media/internal/audio/media/99"
        )
        viewModel.selectRingtone(customRingtone)

        val profile = ContactFormData(
            name = "Het Patel",
            number = "+919876543210",
            email = "het@example.com"
        )
        viewModel.saveMyProfile(profile)

        // UI state reflects latest values immediately without waiting for disk flush.
        assertEquals(AppThemeMode.DARK, viewModel.uiState.value.themeMode)
        assertFalse(viewModel.uiState.value.vibrationEnabled)
        assertEquals("Studio Chime", viewModel.uiState.value.selectedRingtoneTitle)
        assertEquals("Het Patel", viewModel.uiState.value.myProfile.name)

        // Verify persisted storage converges to the exact final values in strict FIFO order.
        val verifyRepo = DialerRepository(context)
        waitUntil {
            verifyRepo.getThemeMode() == AppThemeMode.DARK &&
                !verifyRepo.isVibrationEnabled() &&
                verifyRepo.getSelectedRingtoneTitle() == "Studio Chime"
        }
        val persistedProfile = runBlocking { verifyRepo.loadMyProfile() }
        assertEquals("Het Patel", persistedProfile.name)
        assertEquals("+919876543210", persistedProfile.number)

        // Verify AppIconManager async switch & reset persist consistently off-main-thread using apply().
        val trackingContext = MainThreadTrackingContext(context)
        val (applyResult, resetResult) = runBlocking {
            AppIconManager.ensureInitializedAndRecoverAsync(trackingContext, isDebugBuild = false)
            val applied = AppIconManager.applyIconAsync(
                context = trackingContext,
                targetIcon = AppIconOption.LIQUID_GLASS,
                isDebugBuild = false
            )
            assertEquals(AppIconOption.LIQUID_GLASS, AppIconManager.state.value.activeIcon)

            val reset = AppIconManager.resetToDefaultAsync(
                context = trackingContext,
                isDebugBuild = false
            )
            applied to reset
        }
        assertTrue(
            applyResult is AppIconSwitchResult.Applied ||
                applyResult is AppIconSwitchResult.AlreadyActive
        )
        assertTrue(
            resetResult is AppIconSwitchResult.Applied ||
                resetResult is AppIconSwitchResult.AlreadyActive
        )
        assertEquals(AppIconOption.DEFAULT, AppIconManager.state.value.activeIcon)
        assertEquals(
            "AppIconManager async init/apply/reset must not touch SharedPreferences on Main",
            0,
            trackingContext.mainThreadPrefAccessCount.get()
        )
    }

    // -------------------------------------------------------------------------
    // 9. Existing call-state responsiveness
    // -------------------------------------------------------------------------

    @Test
    fun activeCallControls_remainImmediatelyResponsiveWhileBackgroundIoRuns() = runBlocking {
        CallStateManager.setActiveCallUiStateForTesting(
            ActiveCallUiState(
                callId = "call_p2_3_ringing",
                number = "+15557778888",
                displayName = "Responsive Caller",
                state = Call.STATE_RINGING,
                isIncoming = true
            )
        )

        // Start concurrent background I/O jobs (wallpaper init, personalization init, note saves, recording init).
        val bgJobs = listOf(
            async(Dispatchers.IO) { PersonalizationManager.ensureInitializedAsync(context) },
            async(Dispatchers.IO) { CallScreenWallpaperManager.ensureInitializedAsync(context) },
            async(Dispatchers.IO) { CallRecordingManager.initializeAsync(context) },
            async(Dispatchers.IO) {
                DialerRepository(context).saveCallNoteAsync("+15557778888", "Urgent callback note")
            }
        )

        // Call-state transitions must execute immediately on Main without waiting on background I/O.
        val startNanos = System.nanoTime()
        CallStateManager.setActiveCallUiStateForTesting(
            ActiveCallUiState(
                callId = "call_p2_3_ringing",
                number = "+15557778888",
                displayName = "Responsive Caller",
                state = Call.STATE_ACTIVE,
                isIncoming = true,
                isMuted = true,
                isOnHold = false,
                connectTimeMillis = System.currentTimeMillis()
            )
        )
        val activeState = CallStateManager.activeCallUiState.value
        assertNotNull(activeState)
        assertEquals(Call.STATE_ACTIVE, activeState?.state)
        assertTrue(activeState?.isMuted == true)

        CallStateManager.setActiveCallUiStateForTesting(null)
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
        assertEquals(null, CallStateManager.activeCallUiState.value)
        assertTrue("Call state updates must be immediate (took ${elapsedMs}ms)", elapsedMs < 500L)

        // Ensure all background I/O jobs complete cleanly with zero errors.
        bgJobs.awaitAll()
        assertEquals(
            "Urgent callback note",
            DialerRepository(context).loadCallNoteAsync("+15557778888")
        )
    }
}
