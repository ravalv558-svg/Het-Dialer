package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.BackupRestoreManager
import com.example.data.DialerRepository
import com.example.data.PersonalizationManager
import com.example.model.AppThemeMode
import com.example.model.BlockedNumberEntry
import com.example.model.BuiltInPersonalizationPresets
import com.example.model.CallDirection
import com.example.model.CallLogItem
import com.example.model.DialpadCallButtonStyle
import com.example.model.HomeDialerConfig
import com.example.model.PersonalizationConfig
import com.example.model.PinnedFavoriteEntry
import com.example.model.SpeedDialEntry
import com.example.ui.screens.computeCallHistoryInsights
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V130UpgradeUnitTest {

    private lateinit var context: Context
    private lateinit var repository: DialerRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = DialerRepository(context)
    }

    @Test
    fun defaultCallButtonIsClassicPhoneAndDevashishPhotoRemainsOptional() {
        assertEquals(DialpadCallButtonStyle.CLASSIC_PHONE, DialpadCallButtonStyle.DEFAULT)
        assertEquals(DialpadCallButtonStyle.CLASSIC_PHONE, HomeDialerConfig().callButtonStyle)
        assertEquals(DialpadCallButtonStyle.CLASSIC_PHONE, PersonalizationConfig().homeDialer.callButtonStyle)
        assertTrue(DialpadCallButtonStyle.entries.contains(DialpadCallButtonStyle.DEVASHISH_PHOTO))

        // Select Devashish Photo and apply -> persists
        PersonalizationManager.ensureInitialized(context)
        PersonalizationManager.updateDraft { current ->
            current.copy(
                homeDialer = current.homeDialer.copy(
                    callButtonStyle = DialpadCallButtonStyle.DEVASHISH_PHOTO
                )
            )
        }
        PersonalizationManager.applyEverywhere(context)
        assertEquals(
            DialpadCallButtonStyle.DEVASHISH_PHOTO,
            PersonalizationManager.reloadFromStorage(context).homeDialer.callButtonStyle
        )

        // Reset Default returns to Classic Phone
        val reset = PersonalizationManager.resetToDefault(context)
        assertEquals(DialpadCallButtonStyle.CLASSIC_PHONE, reset.homeDialer.callButtonStyle)
    }

    @Test
    fun curatedThemesAndCustomDialpadAccentPersistThroughJson() {
        assertTrue("Expected at least 10 curated themes", BuiltInPersonalizationPresets.all.size >= 10)

        val customConfig = PersonalizationConfig(
            homeDialer = HomeDialerConfig(
                callButtonStyle = DialpadCallButtonStyle.LIQUID_GLASS,
                useCustomDialerAccent = true,
                customDialpadAccentArgb = 0xFFFF2D55L,
                customCallButtonColorArgb = 0xFF7C3AEDL
            )
        )
        val roundTripped = PersonalizationConfig.fromJson(customConfig.toJson())
        assertTrue(roundTripped.homeDialer.useCustomDialerAccent)
        assertEquals(0xFFFF2D55L, roundTripped.homeDialer.customDialpadAccentArgb)
        assertEquals(0xFF7C3AEDL, roundTripped.homeDialer.customCallButtonColorArgb)
        assertEquals(DialpadCallButtonStyle.LIQUID_GLASS, roundTripped.homeDialer.callButtonStyle)
    }

    @Test
    fun callHistoryInsightsComputesBreakdownAndTopContactedPeople() {
        val now = System.currentTimeMillis()
        val logs = listOf(
            CallLogItem(
                id = 1L,
                number = "+15551110001",
                formattedNumber = "+1 555-111-0001",
                cachedName = "Alice",
                contactId = 10L,
                timestamp = now,
                durationSeconds = 120L,
                direction = CallDirection.INCOMING,
                isHd = true,
                geocodedLocation = null,
                simLabel = "SIM 1",
                phoneAccountId = "sub_1"
            ),
            CallLogItem(
                id = 2L,
                number = "+15551110001",
                formattedNumber = "+1 555-111-0001",
                cachedName = "Alice",
                contactId = 10L,
                timestamp = now - 60_000L,
                durationSeconds = 180L,
                direction = CallDirection.OUTGOING,
                isHd = false,
                geocodedLocation = null,
                simLabel = "SIM 1",
                phoneAccountId = "sub_1"
            ),
            CallLogItem(
                id = 3L,
                number = "+15551110001",
                formattedNumber = "+1 555-111-0001",
                cachedName = "Alice",
                contactId = 10L,
                timestamp = now - 120_000L,
                durationSeconds = 0L,
                direction = CallDirection.MISSED,
                isHd = false,
                geocodedLocation = null,
                simLabel = "SIM 1",
                phoneAccountId = "sub_1"
            ),
            CallLogItem(
                id = 4L,
                number = "+15552220002",
                formattedNumber = "+1 555-222-0002",
                cachedName = "Bob",
                contactId = 20L,
                timestamp = now - 180_000L,
                durationSeconds = 60L,
                direction = CallDirection.OUTGOING,
                isHd = false,
                geocodedLocation = null,
                simLabel = "SIM 1",
                phoneAccountId = "sub_1"
            ),
            CallLogItem(
                id = 5L,
                number = "+15553330003",
                formattedNumber = "+1 555-333-0003",
                cachedName = "Spam",
                contactId = null,
                timestamp = now - 240_000L,
                durationSeconds = 0L,
                direction = CallDirection.BLOCKED,
                isHd = false,
                geocodedLocation = null,
                simLabel = "SIM 1",
                phoneAccountId = "sub_1",
                isBlockedOrSpam = true
            )
        )

        val insights = computeCallHistoryInsights(logs)
        assertEquals(5, insights.totalCalls)
        assertEquals(1, insights.incomingCount)
        assertEquals(2, insights.outgoingCount)
        assertEquals(1, insights.missedCount)
        assertEquals(1, insights.blockedCount)
        assertEquals(360L, insights.totalTalkDurationSeconds)
        assertTrue(insights.topContacted.isNotEmpty())
        assertEquals("Alice", insights.topContacted.first().displayName)
        assertEquals(3, insights.topContacted.first().totalCalls)
    }

    @Test
    fun backupAndRestoreRoundTripsSettingsThemesBlocklistAndFavorites() = runBlocking {
        // Seed state
        repository.setThemeMode(AppThemeMode.DARK)
        repository.setBlockUnknownPrivateEnabled(true)
        repository.replaceLocalBlockedNumbers(
            listOf(
                BlockedNumberEntry(
                    id = 1L,
                    number = "+15559998888",
                    formattedNumber = "+1 555-999-8888",
                    label = "Telemarketer",
                    addedTimestamp = System.currentTimeMillis()
                )
            )
        )
        repository.pinFavoriteEntry(
            PinnedFavoriteEntry(
                id = "fav_mom",
                contactId = 42L,
                displayName = "Mom",
                phoneNumber = "+15554443333"
            )
        )
        repository.replaceSpeedDialEntries(
            mapOf(
                2 to SpeedDialEntry(
                    digit = 2,
                    phoneNumber = "+15554443333",
                    contactName = "Mom",
                    contactId = 42L
                )
            )
        )
        PersonalizationManager.ensureInitialized(context)
        PersonalizationManager.updateDraft { current ->
            current.copy(
                themeMode = AppThemeMode.DARK,
                homeDialer = current.homeDialer.copy(
                    callButtonStyle = DialpadCallButtonStyle.NEON_BLUE,
                    useCustomDialerAccent = true,
                    customDialpadAccentArgb = 0xFF0A84FFL,
                    customCallButtonColorArgb = 0xFF10B981L
                )
            )
        }
        PersonalizationManager.applyEverywhere(context)

        // Export to local temp JSON file URI
        val backupFile = File(context.cacheDir, "test_het_dialer_backup.json")
        val backupUri = Uri.fromFile(backupFile)
        val exportResult = BackupRestoreManager.exportBackupToUri(context, repository, backupUri)
        assertTrue("Export failed: ${exportResult.exceptionOrNull()}", exportResult.isSuccess)
        assertTrue(backupFile.exists() && backupFile.length() > 0L)

        // Wipe / mutate state
        repository.setThemeMode(AppThemeMode.LIGHT)
        repository.setBlockUnknownPrivateEnabled(false)
        repository.replaceLocalBlockedNumbers(emptyList())
        repository.savePinnedFavorites(emptyList())
        repository.replaceSpeedDialEntries(emptyMap())
        PersonalizationManager.resetToDefault(context)

        assertFalse(repository.isBlockUnknownPrivateEnabled())
        assertTrue(repository.loadLocalBlockedNumbersPublic().isEmpty())

        // Restore from local JSON file URI
        val importResult = BackupRestoreManager.importBackupFromUri(context, repository, backupUri)
        assertTrue("Import failed: ${importResult.exceptionOrNull()}", importResult.isSuccess)
        val summary = importResult.getOrThrow()
        assertEquals(1, summary.blockedCount)
        assertEquals(1, summary.favoritesCount)
        assertEquals(1, summary.speedDialCount)
        assertTrue(repository.isBlockUnknownPrivateEnabled())
        assertEquals(AppThemeMode.DARK, repository.getThemeMode())
        assertEquals("+15559998888", repository.loadLocalBlockedNumbersPublic().first().number)
        assertEquals("Mom", repository.loadPinnedFavorites().first().displayName)

        val restoredConfig = PersonalizationManager.reloadFromStorage(context)
        assertEquals(DialpadCallButtonStyle.NEON_BLUE, restoredConfig.homeDialer.callButtonStyle)
        assertTrue(restoredConfig.homeDialer.useCustomDialerAccent)
        assertEquals(0xFF0A84FFL, restoredConfig.homeDialer.customDialpadAccentArgb)
        assertEquals(0xFF10B981L, restoredConfig.homeDialer.customCallButtonColorArgb)
    }

    @Test
    fun onboardingFlagStartsIncompleteAndPersistsCompletion() {
        assertFalse(repository.hasCompletedOnboarding())
        repository.markOnboardingCompleted()
        assertTrue(repository.hasCompletedOnboarding())
    }
}
