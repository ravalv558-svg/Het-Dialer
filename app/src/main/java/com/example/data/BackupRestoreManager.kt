package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.AppThemeMode
import com.example.model.BlockedNumberEntry
import com.example.model.ContactSortOrder
import com.example.model.PersonalizationConfig
import com.example.model.PinnedFavoriteEntry
import com.example.model.RingtoneOption
import com.example.model.SavedCustomTheme
import com.example.model.SpeedDialEntry
import com.example.telecom.CallSettingsController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

data class AppBackupSummary(
    val blockedCount: Int,
    val savedThemesCount: Int,
    val speedDialCount: Int,
    val favoritesCount: Int,
    val restoredThemeName: String
)

/**
 * Local JSON Backup & Restore manager for HET Dialer.
 * Uses Android Storage Access Framework (SAF) document URIs so zero broad storage
 * permissions are required.
 */
object BackupRestoreManager {

    private const val BACKUP_SCHEMA_VERSION = 1
    private const val BACKUP_FORMAT_ID = "het_dialer_backup"

    suspend fun exportBackupToUri(
        context: Context,
        repository: DialerRepository,
        uri: Uri
    ): Result<AppBackupSummary> = withContext(Dispatchers.IO) {
        try {
            val appContext = context.applicationContext
            PersonalizationManager.ensureInitialized(appContext)
            val personalization = PersonalizationManager.appliedConfig.value
            val savedThemes = PersonalizationManager.savedThemes.value
            val blockedNumbers = repository.loadBlockedNumbers()
            val speedDial = repository.loadSpeedDialEntries()
            val pinnedFavorites = repository.loadPinnedFavorites()

            val root = JSONObject().apply {
                put("format", BACKUP_FORMAT_ID)
                put("schemaVersion", BACKUP_SCHEMA_VERSION)
                put("appVersion", com.example.BuildConfig.VERSION_NAME)
                put("exportedAt", System.currentTimeMillis())

                put("personalization", personalization.toJson())

                val themesArr = JSONArray()
                savedThemes.forEach { themesArr.put(it.toJson()) }
                put("savedThemes", themesArr)

                put("settings", JSONObject().apply {
                    put("themeMode", repository.getThemeMode().name)
                    put("vibrationEnabled", repository.isVibrationEnabled())
                    put("selectedRingtoneTitle", repository.getSelectedRingtoneTitle())
                    put("selectedRingtoneUri", repository.getSelectedRingtoneUri())
                    put("contactSortOrder", repository.getContactSortOrder().name)
                    put("blockUnknownPrivate", repository.isBlockUnknownPrivateEnabled())
                    put("edgeLightingEnabled", CallSettingsController.isEdgeLightingEnabled(appContext))
                    put("edgeLightingColorLabel", CallSettingsController.getEdgeLightingColorLabel(appContext))
                    put("vibrateOnAnswer", CallSettingsController.isVibrateOnAnswerEnabled(appContext))
                    put("vibrateOnEnd", CallSettingsController.isVibrateOnEndEnabled(appContext))
                })

                val blockedArr = JSONArray()
                blockedNumbers.forEach { entry ->
                    blockedArr.put(
                        JSONObject().apply {
                            put("id", entry.id)
                            put("number", entry.number)
                            put("label", entry.label)
                            put("timestamp", entry.addedTimestamp)
                        }
                    )
                }
                put("blockedNumbers", blockedArr)

                val speedDialArr = JSONArray()
                speedDial.values.forEach { entry ->
                    speedDialArr.put(
                        JSONObject().apply {
                            put("digit", entry.digit)
                            put("phoneNumber", entry.phoneNumber)
                            put("contactName", entry.contactName)
                            entry.contactId?.let { put("contactId", it) }
                            entry.photoUri?.let { put("photoUri", it) }
                        }
                    )
                }
                put("speedDial", speedDialArr)

                val favArr = JSONArray()
                pinnedFavorites.forEach { entry ->
                    favArr.put(
                        JSONObject().apply {
                            put("id", entry.id)
                            entry.contactId?.let { put("contactId", it) }
                            put("displayName", entry.displayName)
                            put("phoneNumber", entry.phoneNumber)
                            entry.photoUri?.let { put("photoUri", it) }
                        }
                    )
                }
                put("pinnedFavorites", favArr)
            }

            val outputStream = appContext.contentResolver.openOutputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open destination file."))

            OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                writer.write(root.toString(2))
            }

            repository.setLastAppBackupTimestamp(System.currentTimeMillis())

            Result.success(
                AppBackupSummary(
                    blockedCount = blockedNumbers.size,
                    savedThemesCount = savedThemes.size,
                    speedDialCount = speedDial.size,
                    favoritesCount = pinnedFavorites.size,
                    restoredThemeName = personalization.activeThemeName
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackupFromUri(
        context: Context,
        repository: DialerRepository,
        uri: Uri
    ): Result<AppBackupSummary> = withContext(Dispatchers.IO) {
        try {
            val appContext = context.applicationContext
            val inputStream = appContext.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open backup file."))

            val rawJson = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                reader.readText()
            }
            if (rawJson.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Backup file is empty."))
            }

            val root = JSONObject(rawJson)
            val format = root.optString("format", "")
            val hasKnownSections = root.has("personalization") || root.has("settings") || root.has("blockedNumbers")
            if (format.isNotEmpty() && format != BACKUP_FORMAT_ID && !hasKnownSections) {
                return@withContext Result.failure(IllegalArgumentException("Unsupported backup file format."))
            }
            if (!hasKnownSections) {
                return@withContext Result.failure(IllegalArgumentException("File does not contain HET Dialer backup data."))
            }

            // 1. Restore settings
            val settingsObj = root.optJSONObject("settings")
            if (settingsObj != null) {
                runCatching {
                    val mode = AppThemeMode.valueOf(
                        settingsObj.optString("themeMode", AppThemeMode.FOLLOW_SYSTEM.name)
                    )
                    repository.setThemeMode(mode)
                }
                if (settingsObj.has("vibrationEnabled")) {
                    repository.setVibrationEnabled(settingsObj.optBoolean("vibrationEnabled", true))
                }
                val ringtoneTitle = settingsObj.optString("selectedRingtoneTitle", "").trim()
                val ringtoneUri = settingsObj.optString("selectedRingtoneUri", "").trim()
                if (ringtoneTitle.isNotEmpty()) {
                    repository.setSelectedRingtone(RingtoneOption(ringtoneTitle, ringtoneUri))
                }
                runCatching {
                    val sortOrder = ContactSortOrder.valueOf(
                        settingsObj.optString("contactSortOrder", ContactSortOrder.NAME_ASC.name)
                    )
                    repository.setContactSortOrder(sortOrder)
                }
                if (settingsObj.has("blockUnknownPrivate")) {
                    repository.setBlockUnknownPrivateEnabled(
                        settingsObj.optBoolean("blockUnknownPrivate", false)
                    )
                }
                if (settingsObj.has("edgeLightingEnabled")) {
                    CallSettingsController.setEdgeLightingEnabled(
                        appContext,
                        settingsObj.optBoolean("edgeLightingEnabled", false)
                    )
                }
                val edgeColor = settingsObj.optString("edgeLightingColorLabel", "").trim()
                if (edgeColor.isNotEmpty()) {
                    CallSettingsController.setEdgeLightingColorLabel(appContext, edgeColor)
                }
                if (settingsObj.has("vibrateOnAnswer")) {
                    CallSettingsController.setVibrateOnAnswerEnabled(
                        appContext,
                        settingsObj.optBoolean("vibrateOnAnswer", true)
                    )
                }
                if (settingsObj.has("vibrateOnEnd")) {
                    CallSettingsController.setVibrateOnEndEnabled(
                        appContext,
                        settingsObj.optBoolean("vibrateOnEnd", true)
                    )
                }
            }

            // 2. Restore Personalization & Saved Themes
            val restoredSavedThemes = mutableListOf<SavedCustomTheme>()
            val savedThemesArr = root.optJSONArray("savedThemes")
            if (savedThemesArr != null) {
                for (i in 0 until savedThemesArr.length()) {
                    SavedCustomTheme.fromJson(savedThemesArr.optJSONObject(i))?.let {
                        restoredSavedThemes.add(it)
                    }
                }
            }
            val personalizationObj = root.optJSONObject("personalization")
            val restoredConfig = if (personalizationObj != null) {
                PersonalizationConfig.fromJson(personalizationObj)
            } else {
                PersonalizationManager.appliedConfig.value
            }
            PersonalizationManager.restoreFromBackup(appContext, restoredConfig, restoredSavedThemes)

            // 3. Restore Blocked Numbers
            val blockedArr = root.optJSONArray("blockedNumbers")
            val restoredBlocked = mutableListOf<BlockedNumberEntry>()
            if (blockedArr != null) {
                for (i in 0 until blockedArr.length()) {
                    val obj = blockedArr.optJSONObject(i) ?: continue
                    val num = obj.optString("number", "").trim()
                    if (num.isNotEmpty()) {
                        restoredBlocked.add(
                            BlockedNumberEntry(
                                id = obj.optLong("id", System.currentTimeMillis() + i),
                                number = num,
                                formattedNumber = repository.formatPhoneNumber(num),
                                label = obj.optString("label", "").trim(),
                                addedTimestamp = obj.optLong("timestamp", System.currentTimeMillis())
                            )
                        )
                    }
                }
                repository.replaceLocalBlockedNumbers(restoredBlocked)
                // Also sync each entry with BlockedNumberContract if allowed
                restoredBlocked.forEach { entry ->
                    repository.blockNumber(entry.number, entry.label)
                }
            }

            // 4. Restore Speed Dial entries
            val speedDialArr = root.optJSONArray("speedDial")
            val restoredSpeedDial = linkedMapOf<Int, SpeedDialEntry>()
            if (speedDialArr != null) {
                for (i in 0 until speedDialArr.length()) {
                    val obj = speedDialArr.optJSONObject(i) ?: continue
                    val digit = obj.optInt("digit", -1)
                    val phone = obj.optString("phoneNumber", "").trim()
                    if (digit in 1..9 && phone.isNotEmpty()) {
                        restoredSpeedDial[digit] = SpeedDialEntry(
                            digit = digit,
                            phoneNumber = phone,
                            contactName = obj.optString("contactName", "").trim(),
                            contactId = if (obj.has("contactId") && !obj.isNull("contactId")) {
                                obj.optLong("contactId", -1L).takeIf { it > 0L }
                            } else {
                                null
                            },
                            photoUri = obj.optString("photoUri", "").takeIf { it.isNotBlank() }
                        )
                    }
                }
                repository.replaceSpeedDialEntries(restoredSpeedDial)
            }

            // 5. Restore Pinned Favorites
            val favArr = root.optJSONArray("pinnedFavorites")
            val restoredFavs = mutableListOf<PinnedFavoriteEntry>()
            if (favArr != null) {
                for (i in 0 until favArr.length()) {
                    val obj = favArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val phone = obj.optString("phoneNumber", "").trim()
                    if (id.isNotEmpty() && phone.isNotEmpty()) {
                        restoredFavs.add(
                            PinnedFavoriteEntry(
                                id = id,
                                contactId = if (obj.has("contactId") && !obj.isNull("contactId")) {
                                    obj.optLong("contactId", -1L).takeIf { it > 0L }
                                } else {
                                    null
                                },
                                displayName = obj.optString("displayName", phone).ifBlank { phone },
                                phoneNumber = phone,
                                photoUri = obj.optString("photoUri", "").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                repository.savePinnedFavorites(restoredFavs)
            }

            Result.success(
                AppBackupSummary(
                    blockedCount = restoredBlocked.size,
                    savedThemesCount = restoredSavedThemes.size,
                    speedDialCount = restoredSpeedDial.size,
                    favoritesCount = restoredFavs.size,
                    restoredThemeName = restoredConfig.activeThemeName
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
