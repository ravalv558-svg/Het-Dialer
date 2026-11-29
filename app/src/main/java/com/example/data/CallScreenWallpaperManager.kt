package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.example.model.OngoingButtonVisualStyle
import com.example.model.WaveformAccentStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

enum class CallWallpaperType(val label: String) {
    SYSTEM_DEFAULT("System Default"),
    BUILT_IN("Built-in Wallpapers"),
    PHOTO("Photo from Gallery"),
    VIDEO("Video from Gallery");

    companion object {
        fun fromName(value: String?): CallWallpaperType {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM_DEFAULT
        }
    }
}

data class BuiltInCallWallpaper(
    val id: String,
    val title: String,
    val subtitle: String,
    val gradientStops: List<Color>,
    val primaryGlow: Color,
    val secondaryGlow: Color,
    val tertiaryGlow: Color
)

data class OngoingCallThemePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val accentColor: Color,
    val swatchColors: List<Color>,
    val wallpaperConfig: CallWallpaperConfig,
    val buttonStyle: OngoingButtonVisualStyle,
    val waveformAccentStyle: WaveformAccentStyle
)

data class CallWallpaperConfig(
    val type: CallWallpaperType = CallWallpaperType.SYSTEM_DEFAULT,
    val mediaUri: String = "",
    val builtInId: String = CallScreenWallpaperManager.DEFAULT_BUILT_IN_ID,
    val blurRadiusDp: Float = 0f,
    val darkenAlpha: Float = 0.20f
) {
    fun summarySubtitle(): String {
        val base = when (type) {
            CallWallpaperType.SYSTEM_DEFAULT -> "System Default"
            CallWallpaperType.BUILT_IN -> {
                val preset = CallScreenWallpaperManager.findBuiltInWallpaper(builtInId)
                "Built-in · ${preset.title}"
            }
            CallWallpaperType.PHOTO -> "Photo from Gallery"
            CallWallpaperType.VIDEO -> "Video from Gallery"
        }
        val adjustments = buildList {
            if (blurRadiusDp >= 0.5f) add("Blur ${blurRadiusDp.toInt()}dp")
            if (darkenAlpha > 0.01f) add("Darken ${(darkenAlpha * 100).toInt()}%")
        }
        return if (adjustments.isEmpty()) {
            "$base · Applied to all calls"
        } else {
            "$base (${adjustments.joinToString(", ")}) · Applied to all calls"
        }
    }
}

/**
 * Persistent manager for HET Phone's Call Screen Wallpaper Customization feature.
 *
 * - Persists the applied wallpaper configuration across app restarts and device reboots.
 * - Retains URI read permissions via [android.content.ContentResolver.takePersistableUriPermission]
 *   and mirrors picked gallery media into app-private storage so URIs never expire.
 * - Automatically applies the saved wallpaper configuration to all incoming, outgoing,
 *   and ongoing call screens via [appliedConfig].
 */
object CallScreenWallpaperManager {

    private const val PREFS_NAME = "color_dialer_prefs_v1"
    private const val KEY_WALLPAPER_TYPE = "pref_call_wallpaper_type"
    private const val KEY_WALLPAPER_MEDIA_URI = "pref_call_wallpaper_media_uri"
    private const val KEY_WALLPAPER_BUILTIN_ID = "pref_call_wallpaper_builtin_id"
    private const val KEY_WALLPAPER_BLUR_DP = "pref_call_wallpaper_blur_dp"
    private const val KEY_WALLPAPER_DARKEN_ALPHA = "pref_call_wallpaper_darken_alpha"
    private const val KEY_ONGOING_CALL_THEME_ID = "pref_ongoing_call_theme_id"
    private const val WALLPAPER_DIR_NAME = "call_wallpapers"

    const val DEFAULT_BUILT_IN_ID = "builtin_emerald_aurora"
    const val DEFAULT_ONGOING_THEME_ID = "classic_coloros"
    const val MIN_BLUR_DP = 0f
    const val MAX_BLUR_DP = 25f
    const val MIN_DARKEN_ALPHA = 0f
    const val MAX_DARKEN_ALPHA = 0.85f
    const val DEFAULT_DARKEN_ALPHA = 0.20f

    val SUPPORTED_PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    val SUPPORTED_PHOTO_MIMES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp"
    )

    val SUPPORTED_VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "3gp", "mov", "m4v")
    val SUPPORTED_VIDEO_MIMES = setOf(
        "video/mp4",
        "video/webm",
        "video/x-matroska",
        "video/3gpp",
        "video/quicktime",
        "video/x-m4v"
    )

    val BUILT_IN_WALLPAPERS: List<BuiltInCallWallpaper> = listOf(
        BuiltInCallWallpaper(
            id = "builtin_emerald_aurora",
            title = "Emerald Aurora",
            subtitle = "Lush emerald & jade light ribbons",
            gradientStops = listOf(
                Color(0xFF041712),
                Color(0xFF092C22),
                Color(0xFF0B3B2D),
                Color(0xFF03100C)
            ),
            primaryGlow = Color(0xFF2AD66C),
            secondaryGlow = Color(0xFF00B8A9),
            tertiaryGlow = Color(0xFF126E51)
        ),
        BuiltInCallWallpaper(
            id = "builtin_cosmic_nebula",
            title = "Cosmic Nebula",
            subtitle = "Deep violet, magenta & starlight glow",
            gradientStops = listOf(
                Color(0xFF0B071E),
                Color(0xFF1E103D),
                Color(0xFF2B124C),
                Color(0xFF060411)
            ),
            primaryGlow = Color(0xFF9D4EDD),
            secondaryGlow = Color(0xFFF72585),
            tertiaryGlow = Color(0xFF4361EE)
        ),
        BuiltInCallWallpaper(
            id = "builtin_golden_dusk",
            title = "Golden Dusk",
            subtitle = "Warm sunset amber & obsidian horizon",
            gradientStops = listOf(
                Color(0xFF170B06),
                Color(0xFF2E150B),
                Color(0xFF241118),
                Color(0xFF0A0506)
            ),
            primaryGlow = Color(0xFFFF8C42),
            secondaryGlow = Color(0xFFE84855),
            tertiaryGlow = Color(0xFFD99B26)
        ),
        BuiltInCallWallpaper(
            id = "builtin_ocean_abyss",
            title = "Ocean Abyss",
            subtitle = "Bioluminescent sapphire & cyan depths",
            gradientStops = listOf(
                Color(0xFF030D1A),
                Color(0xFF08203E),
                Color(0xFF0A2E52),
                Color(0xFF020812)
            ),
            primaryGlow = Color(0xFF00BBF9),
            secondaryGlow = Color(0xFF00F5D4),
            tertiaryGlow = Color(0xFF274C77)
        ),
        BuiltInCallWallpaper(
            id = "builtin_crimson_velvet",
            title = "Crimson Velvet",
            subtitle = "Rich ruby silk & dark charcoal bloom",
            gradientStops = listOf(
                Color(0xFF180509),
                Color(0xFF2D0A14),
                Color(0xFF210814),
                Color(0xFF090204)
            ),
            primaryGlow = Color(0xFFE63946),
            secondaryGlow = Color(0xFFFF758F),
            tertiaryGlow = Color(0xFF800F2F)
        )
    )

    val ONGOING_CALL_THEMES: List<OngoingCallThemePreset> = listOf(
        OngoingCallThemePreset(
            id = DEFAULT_ONGOING_THEME_ID,
            title = "HET Classic",
            subtitle = "Deep violet bloom & original glass",
            accentColor = Color(0xFF9D7BFF),
            swatchColors = listOf(Color(0xFF1A1133), Color(0xFF9C4B22), Color(0xFF07050E)),
            wallpaperConfig = CallWallpaperConfig(
                type = CallWallpaperType.SYSTEM_DEFAULT,
                mediaUri = "",
                builtInId = DEFAULT_BUILT_IN_ID,
                blurRadiusDp = 0f,
                darkenAlpha = DEFAULT_DARKEN_ALPHA
            ),
            buttonStyle = OngoingButtonVisualStyle.DEFAULT_PURPLE_GLASS,
            waveformAccentStyle = WaveformAccentStyle.BLUE_CYAN
        ),
        OngoingCallThemePreset(
            id = "liquid_ocean",
            title = "Liquid Ocean",
            subtitle = "Sapphire abyss & liquid blue glass",
            accentColor = Color(0xFF00BBF9),
            swatchColors = listOf(Color(0xFF030D1A), Color(0xFF00BBF9), Color(0xFF00F5D4)),
            wallpaperConfig = CallWallpaperConfig(
                type = CallWallpaperType.BUILT_IN,
                mediaUri = "",
                builtInId = "builtin_ocean_abyss",
                blurRadiusDp = 4f,
                darkenAlpha = 0.18f
            ),
            buttonStyle = OngoingButtonVisualStyle.LIQUID_GLASS,
            waveformAccentStyle = WaveformAccentStyle.BLUE_CYAN
        ),
        OngoingCallThemePreset(
            id = "emerald_aurora",
            title = "Emerald Aurora",
            subtitle = "Jade mist & luminous rim controls",
            accentColor = Color(0xFF2AD66C),
            swatchColors = listOf(Color(0xFF041712), Color(0xFF2AD66C), Color(0xFF00B8A9)),
            wallpaperConfig = CallWallpaperConfig(
                type = CallWallpaperType.BUILT_IN,
                mediaUri = "",
                builtInId = "builtin_emerald_aurora",
                blurRadiusDp = 2f,
                darkenAlpha = 0.16f
            ),
            buttonStyle = OngoingButtonVisualStyle.NEON_RIM,
            waveformAccentStyle = WaveformAccentStyle.AURORA_SPECTRUM
        ),
        OngoingCallThemePreset(
            id = "cosmic_nebula",
            title = "Cosmic Nebula",
            subtitle = "Magenta starlight & frosted glass",
            accentColor = Color(0xFFF72585),
            swatchColors = listOf(Color(0xFF0B071E), Color(0xFF9D4EDD), Color(0xFFF72585)),
            wallpaperConfig = CallWallpaperConfig(
                type = CallWallpaperType.BUILT_IN,
                mediaUri = "",
                builtInId = "builtin_cosmic_nebula",
                blurRadiusDp = 2f,
                darkenAlpha = 0.16f
            ),
            buttonStyle = OngoingButtonVisualStyle.LIQUID_GLASS,
            waveformAccentStyle = WaveformAccentStyle.AURORA_SPECTRUM
        ),
        OngoingCallThemePreset(
            id = "golden_dusk",
            title = "Golden Dusk",
            subtitle = "Warm amber horizon & classic glass",
            accentColor = Color(0xFFFF8C42),
            swatchColors = listOf(Color(0xFF170B06), Color(0xFFFF8C42), Color(0xFFE84855)),
            wallpaperConfig = CallWallpaperConfig(
                type = CallWallpaperType.BUILT_IN,
                mediaUri = "",
                builtInId = "builtin_golden_dusk",
                blurRadiusDp = 0f,
                darkenAlpha = 0.18f
            ),
            buttonStyle = OngoingButtonVisualStyle.DEFAULT_PURPLE_GLASS,
            waveformAccentStyle = WaveformAccentStyle.MATCH_THEME_ACCENT
        ),
        OngoingCallThemePreset(
            id = "frosted_crystal",
            title = "Frosted Crystal",
            subtitle = "Soft diffused ice & crisp crystal buttons",
            accentColor = Color(0xFF80D8FF),
            swatchColors = listOf(Color(0xFF08203E), Color(0xFF80D8FF), Color(0xFFEAF3FF)),
            wallpaperConfig = CallWallpaperConfig(
                type = CallWallpaperType.BUILT_IN,
                mediaUri = "",
                builtInId = "builtin_ocean_abyss",
                blurRadiusDp = 12f,
                darkenAlpha = 0.24f
            ),
            buttonStyle = OngoingButtonVisualStyle.FROSTED_SOLID,
            waveformAccentStyle = WaveformAccentStyle.AURORA_SPECTRUM
        ),
        OngoingCallThemePreset(
            id = "crimson_velvet",
            title = "Crimson Velvet",
            subtitle = "Ruby silk & luminous metallic rim",
            accentColor = Color(0xFFFF4D6D),
            swatchColors = listOf(Color(0xFF180509), Color(0xFFE63946), Color(0xFFFF758F)),
            wallpaperConfig = CallWallpaperConfig(
                type = CallWallpaperType.BUILT_IN,
                mediaUri = "",
                builtInId = "builtin_crimson_velvet",
                blurRadiusDp = 2f,
                darkenAlpha = 0.20f
            ),
            buttonStyle = OngoingButtonVisualStyle.NEON_RIM,
            waveformAccentStyle = WaveformAccentStyle.MATCH_THEME_ACCENT
        )
    )

    @Volatile
    private var isInitialized = false

    private val _appliedConfig = MutableStateFlow(CallWallpaperConfig())
    val appliedConfig: StateFlow<CallWallpaperConfig> = _appliedConfig.asStateFlow()

    private val _selectedOngoingThemeId = MutableStateFlow(DEFAULT_ONGOING_THEME_ID)
    val selectedOngoingThemeId: StateFlow<String> = _selectedOngoingThemeId.asStateFlow()

    fun findBuiltInWallpaper(id: String?): BuiltInCallWallpaper {
        return BUILT_IN_WALLPAPERS.firstOrNull { it.id == id } ?: BUILT_IN_WALLPAPERS.first()
    }

    fun findOngoingCallTheme(id: String?): OngoingCallThemePreset {
        return ONGOING_CALL_THEMES.firstOrNull { it.id == id } ?: ONGOING_CALL_THEMES.first()
    }

    fun ensureInitialized(context: Context): CallWallpaperConfig {
        if (!isInitialized) {
            synchronized(this) {
                if (!isInitialized) {
                    _appliedConfig.value = loadSavedConfig(context.applicationContext)
                    isInitialized = true
                }
            }
        }
        return _appliedConfig.value
    }

    /**
     * Resolves a persisted app-private `file://` media URI after device-to-device restore.
     * If the original absolute path points to a different user/device prefix (e.g. `/data/user/10/...`),
     * safely re-bases only the validated filename into `context.filesDir/<expectedDirName>/` without
     * copying or duplicating the media file.
     */
    fun resolveRestorableLocalMediaUri(
        context: Context,
        rawUri: String,
        expectedDirName: String
    ): String {
        val trimmed = rawUri.trim()
        if (trimmed.isBlank()) return ""
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
        if (!"file".equals(parsed.scheme, ignoreCase = true)) {
            return trimmed
        }
        val path = parsed.path?.takeIf { it.isNotBlank() } ?: return trimmed
        val directFile = File(path)
        if (directFile.exists() && directFile.isFile && directFile.length() > 0L) {
            return trimmed
        }
        val parentName = directFile.parentFile?.name
        val normalizedPath = path.replace('\\', '/')
        val matchesExpectedDir = parentName == expectedDirName ||
            normalizedPath.contains("/$expectedDirName/")
        if (!matchesExpectedDir) {
            return trimmed
        }
        val fileName = directFile.name
        if (fileName.isBlank() || fileName.contains("..") || fileName.contains('/') || fileName.contains('\\')) {
            return trimmed
        }
        val rebasedFile = File(File(context.applicationContext.filesDir, expectedDirName), fileName)
        return if (rebasedFile.exists() && rebasedFile.isFile && rebasedFile.length() > 0L) {
            Uri.fromFile(rebasedFile).toString()
        } else {
            trimmed
        }
    }

    fun loadSavedConfig(context: Context): CallWallpaperConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawType = CallWallpaperType.fromName(prefs.getString(KEY_WALLPAPER_TYPE, null))
        val storedUri = prefs.getString(KEY_WALLPAPER_MEDIA_URI, "").orEmpty().trim()
        val rawUri = resolveRestorableLocalMediaUri(context, storedUri, WALLPAPER_DIR_NAME)
        val rawBuiltInId = prefs.getString(KEY_WALLPAPER_BUILTIN_ID, DEFAULT_BUILT_IN_ID)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_BUILT_IN_ID
        val blurDp = prefs.getFloat(KEY_WALLPAPER_BLUR_DP, 0f).coerceIn(MIN_BLUR_DP, MAX_BLUR_DP)
        val darkenAlpha = prefs.getFloat(KEY_WALLPAPER_DARKEN_ALPHA, DEFAULT_DARKEN_ALPHA)
            .coerceIn(MIN_DARKEN_ALPHA, MAX_DARKEN_ALPHA)

        val validatedType = when (rawType) {
            CallWallpaperType.PHOTO, CallWallpaperType.VIDEO -> {
                if (rawUri.isNotBlank() && isMediaUriAccessible(context, rawUri)) {
                    if (rawUri != storedUri) {
                        prefs.edit().putString(KEY_WALLPAPER_MEDIA_URI, rawUri).apply()
                    }
                    rawType
                } else {
                    CallWallpaperType.SYSTEM_DEFAULT
                }
            }
            CallWallpaperType.BUILT_IN -> CallWallpaperType.BUILT_IN
            CallWallpaperType.SYSTEM_DEFAULT -> CallWallpaperType.SYSTEM_DEFAULT
        }

        val resolvedConfig = CallWallpaperConfig(
            type = validatedType,
            mediaUri = if (validatedType == CallWallpaperType.PHOTO || validatedType == CallWallpaperType.VIDEO) {
                rawUri
            } else {
                ""
            },
            builtInId = findBuiltInWallpaper(rawBuiltInId).id,
            blurRadiusDp = blurDp,
            darkenAlpha = darkenAlpha
        )
        val savedOngoingThemeId = prefs.getString(KEY_ONGOING_CALL_THEME_ID, null)
            ?.takeIf { id -> ONGOING_CALL_THEMES.any { it.id == id } }
            ?: inferOngoingThemeId(resolvedConfig)
        _appliedConfig.value = resolvedConfig
        _selectedOngoingThemeId.value = savedOngoingThemeId
        isInitialized = true
        return resolvedConfig
    }

    private fun inferOngoingThemeId(config: CallWallpaperConfig): String {
        return when (config.type) {
            CallWallpaperType.SYSTEM_DEFAULT -> DEFAULT_ONGOING_THEME_ID
            CallWallpaperType.BUILT_IN -> {
                ONGOING_CALL_THEMES.firstOrNull {
                    it.wallpaperConfig.type == CallWallpaperType.BUILT_IN &&
                        it.wallpaperConfig.builtInId == config.builtInId
                }?.id ?: DEFAULT_ONGOING_THEME_ID
            }
            else -> DEFAULT_ONGOING_THEME_ID
        }
    }

    fun sanitizeConfig(config: CallWallpaperConfig): CallWallpaperConfig {
        val sanitizedType = when (config.type) {
            CallWallpaperType.PHOTO, CallWallpaperType.VIDEO -> {
                if (config.mediaUri.isNotBlank()) config.type else CallWallpaperType.SYSTEM_DEFAULT
            }
            else -> config.type
        }
        return CallWallpaperConfig(
            type = sanitizedType,
            mediaUri = if (sanitizedType == CallWallpaperType.PHOTO || sanitizedType == CallWallpaperType.VIDEO) {
                config.mediaUri.trim()
            } else {
                ""
            },
            builtInId = findBuiltInWallpaper(config.builtInId).id,
            blurRadiusDp = config.blurRadiusDp.coerceIn(MIN_BLUR_DP, MAX_BLUR_DP),
            darkenAlpha = config.darkenAlpha.coerceIn(MIN_DARKEN_ALPHA, MAX_DARKEN_ALPHA)
        )
    }

    suspend fun ensureInitializedAsync(context: Context): CallWallpaperConfig =
        withContext(Dispatchers.IO) {
            ensureInitialized(context)
        }

    private val persistenceLock = Any()

    /**
     * Persists and applies the given [config] to all incoming, outgoing, and ongoing call screens,
     * and cleans up obsolete local wallpaper files no longer referenced by active or studio configs.
     */
    fun applyWallpaperToAllCalls(
        context: Context,
        config: CallWallpaperConfig,
        additionalProtectedUris: Set<String> = emptySet()
    ): CallWallpaperConfig = synchronized(persistenceLock) {
        val appContext = context.applicationContext
        val sanitized = sanitizeConfig(config)

        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_WALLPAPER_TYPE, sanitized.type.name)
            .putString(KEY_WALLPAPER_MEDIA_URI, sanitized.mediaUri)
            .putString(KEY_WALLPAPER_BUILTIN_ID, sanitized.builtInId)
            .putFloat(KEY_WALLPAPER_BLUR_DP, sanitized.blurRadiusDp)
            .putFloat(KEY_WALLPAPER_DARKEN_ALPHA, sanitized.darkenAlpha)
            .apply()

        _appliedConfig.value = sanitized
        _selectedOngoingThemeId.value = inferOngoingThemeId(sanitized)
        isInitialized = true
        cleanupObsoleteWallpaperFiles(appContext, additionalProtectedUris)
        sanitized
    }

    suspend fun applyWallpaperToAllCallsAsync(
        context: Context,
        config: CallWallpaperConfig,
        additionalProtectedUris: Set<String> = emptySet()
    ): CallWallpaperConfig = withContext(Dispatchers.IO) {
        applyWallpaperToAllCalls(context, config, additionalProtectedUris)
    }

    /**
     * Applies and persists an [OngoingCallThemePreset] across both [CallScreenWallpaperManager]
     * and [PersonalizationManager] so ongoing call backdrops, button glass styles, and waveform
     * accents update immediately and survive app restarts.
     */
    fun applyOngoingCallTheme(
        context: Context,
        preset: OngoingCallThemePreset
    ): OngoingCallThemePreset = synchronized(persistenceLock) {
        val appContext = context.applicationContext
        val sanitizedWallpaper = applyWallpaperToAllCalls(appContext, preset.wallpaperConfig)
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ONGOING_CALL_THEME_ID, preset.id)
            .apply()
        _selectedOngoingThemeId.value = preset.id

        PersonalizationManager.ensureInitialized(appContext)
        val currentPersonalization = PersonalizationManager.appliedConfig.value
        val updatedPersonalization = currentPersonalization.copy(
            ongoingCall = currentPersonalization.ongoingCall.copy(
                buttonStyle = preset.buttonStyle,
                waveformAccentStyle = preset.waveformAccentStyle
            )
        )
        PersonalizationManager.applyEverywhere(appContext, updatedPersonalization)
        _appliedConfig.value = sanitizedWallpaper
        preset
    }

    suspend fun applyOngoingCallThemeAsync(
        context: Context,
        preset: OngoingCallThemePreset
    ): OngoingCallThemePreset = withContext(Dispatchers.IO) {
        applyOngoingCallTheme(context, preset)
    }

    /**
     * Resets the call screen wallpaper back to System Default, clears custom adjustments,
     * and deletes obsolete call wallpaper files that are no longer referenced.
     */
    fun resetToDefault(context: Context): CallWallpaperConfig {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ONGOING_CALL_THEME_ID, DEFAULT_ONGOING_THEME_ID)
            .apply()
        _selectedOngoingThemeId.value = DEFAULT_ONGOING_THEME_ID
        val defaultConfig = CallWallpaperConfig(
            type = CallWallpaperType.SYSTEM_DEFAULT,
            mediaUri = "",
            builtInId = DEFAULT_BUILT_IN_ID,
            blurRadiusDp = 0f,
            darkenAlpha = DEFAULT_DARKEN_ALPHA
        )
        return applyWallpaperToAllCalls(appContext, defaultConfig)
    }

    suspend fun resetToDefaultAsync(context: Context): CallWallpaperConfig =
        withContext(Dispatchers.IO) {
            resetToDefault(context)
        }

    /**
     * Removes orphaned wallpaper files inside app-private `call_wallpapers/` while strictly
     * preserving any file currently referenced by the active call wallpaper, active/draft
     * personalization studio background, or [additionalProtectedUris].
     */
    fun cleanupObsoleteWallpaperFiles(
        context: Context,
        additionalProtectedUris: Set<String> = emptySet()
    ): Int {
        val appContext = context.applicationContext
        val dir = File(appContext.filesDir, WALLPAPER_DIR_NAME)
        if (!dir.exists() || !dir.isDirectory) return 0

        val protectedPaths = buildSet {
            resolveLocalFileCanonicalPath(_appliedConfig.value.mediaUri)?.let { add(it) }
            resolveLocalFileCanonicalPath(
                PersonalizationManager.appliedConfig.value.homeDialer.customBackgroundPhotoUri
            )?.let { add(it) }
            resolveLocalFileCanonicalPath(
                PersonalizationManager.draftConfig.value.homeDialer.customBackgroundPhotoUri
            )?.let { add(it) }
            for (saved in PersonalizationManager.savedThemes.value) {
                resolveLocalFileCanonicalPath(saved.config.homeDialer.customBackgroundPhotoUri)
                    ?.let { add(it) }
            }
            for (uriStr in additionalProtectedUris) {
                resolveLocalFileCanonicalPath(uriStr)?.let { add(it) }
            }
        }

        var deletedCount = 0
        val files = dir.listFiles().orEmpty()
        for (file in files) {
            if (!file.isFile) continue
            val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
            if (canonical !in protectedPaths) {
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    deletedCount++
                }
            }
        }
        return deletedCount
    }

    private fun resolveLocalFileCanonicalPath(rawUri: String?): String? {
        if (rawUri.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(rawUri.trim())
            if (uri.scheme.equals("file", ignoreCase = true)) {
                val path = uri.path ?: return null
                val f = File(path)
                runCatching { f.canonicalPath }.getOrElse { f.absolutePath }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun importAndPersistPhotoUriAsync(context: Context, sourceUri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            importAndPersistPhotoUri(context, sourceUri)
        }

    /**
     * Retains URI read permission and copies the selected gallery photo (JPG, JPEG, PNG, WebP)
     * into app-private storage under a unique filename so draft previews never clobber active files.
     */
    fun importAndPersistPhotoUri(context: Context, sourceUri: Uri): Result<String> {
        val appContext = context.applicationContext
        takePersistableReadPermissionSafely(appContext, sourceUri)

        val mimeType = runCatching {
            appContext.contentResolver.getType(sourceUri)?.lowercase(Locale.US)
        }.getOrNull()
        val extFromUri = extractExtension(sourceUri.toString())

        val isMimeValid = mimeType != null && SUPPORTED_PHOTO_MIMES.contains(mimeType)
        val isExtValid = extFromUri.isNotEmpty() && SUPPORTED_PHOTO_EXTENSIONS.contains(extFromUri)

        if (mimeType != null && mimeType.startsWith("video/")) {
            return Result.failure(
                IllegalArgumentException("Unsupported photo format ($mimeType). Please select a JPG, JPEG, PNG, or WebP image.")
            )
        }

        val resolvedExt = when {
            mimeType == "image/png" || extFromUri == "png" -> "png"
            mimeType == "image/webp" || extFromUri == "webp" -> "webp"
            mimeType == "image/jpeg" || mimeType == "image/jpg" || extFromUri == "jpg" || extFromUri == "jpeg" -> "jpg"
            isMimeValid || isExtValid -> extFromUri.ifEmpty { "jpg" }
            else -> "jpg"
        }

        return try {
            val dir = File(appContext.filesDir, WALLPAPER_DIR_NAME).apply { mkdirs() }
            val uniqueSuffix = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val targetFile = File(dir, "call_wallpaper_photo_$uniqueSuffix.$resolvedExt")
            val copiedBytes = appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: 0L

            if (copiedBytes > 0L && targetFile.exists()) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(targetFile.absolutePath, options)
                val outMime = options.outMimeType?.lowercase(Locale.US)
                if (options.outWidth <= 0 || options.outHeight <= 0) {
                    targetFile.delete()
                    return Result.failure(
                        IllegalArgumentException("Selected file is not a valid JPG, JPEG, PNG, or WebP image.")
                    )
                }
                if (outMime != null && !SUPPORTED_PHOTO_MIMES.contains(outMime)) {
                    targetFile.delete()
                    return Result.failure(
                        IllegalArgumentException("Unsupported image format ($outMime). Supported formats: JPG, JPEG, PNG, WebP.")
                    )
                }
                Result.success(Uri.fromFile(targetFile).toString())
            } else {
                if (targetFile.exists()) targetFile.delete()
                if ((isMimeValid || isExtValid) && isMediaUriAccessible(appContext, sourceUri.toString())) {
                    Result.success(sourceUri.toString())
                } else {
                    Result.failure(
                        IllegalArgumentException("Unable to read the selected photo. Please choose a JPG, JPEG, PNG, or WebP image.")
                    )
                }
            }
        } catch (e: Exception) {
            if ((isMimeValid || isExtValid) && isMediaUriAccessible(appContext, sourceUri.toString())) {
                Result.success(sourceUri.toString())
            } else {
                Result.failure(
                    IllegalArgumentException(
                        e.localizedMessage ?: "Failed to load selected photo."
                    )
                )
            }
        }
    }

    suspend fun importAndPersistVideoUriAsync(context: Context, sourceUri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            importAndPersistVideoUri(context, sourceUri)
        }

    /**
     * Retains URI read permission and copies the selected gallery video into app-private storage
     * under a unique filename so draft previews never clobber active files.
     */
    fun importAndPersistVideoUri(context: Context, sourceUri: Uri): Result<String> {
        val appContext = context.applicationContext
        takePersistableReadPermissionSafely(appContext, sourceUri)

        val mimeType = runCatching {
            appContext.contentResolver.getType(sourceUri)?.lowercase(Locale.US)
        }.getOrNull()
        val extFromUri = extractExtension(sourceUri.toString())

        if (mimeType != null && !mimeType.startsWith("video/")) {
            return Result.failure(
                IllegalArgumentException("Unsupported video format ($mimeType). Please select a valid video file.")
            )
        }
        if (mimeType == null && extFromUri.isNotEmpty() && !SUPPORTED_VIDEO_EXTENSIONS.contains(extFromUri)) {
            return Result.failure(
                IllegalArgumentException("Unsupported video file (.$extFromUri). Please select an MP4, WebM, or 3GP video.")
            )
        }

        val resolvedExt = when {
            extFromUri.isNotEmpty() && SUPPORTED_VIDEO_EXTENSIONS.contains(extFromUri) -> extFromUri
            mimeType == "video/webm" -> "webm"
            mimeType == "video/3gpp" -> "3gp"
            else -> "mp4"
        }

        return try {
            val dir = File(appContext.filesDir, WALLPAPER_DIR_NAME).apply { mkdirs() }
            val uniqueSuffix = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val targetFile = File(dir, "call_wallpaper_video_$uniqueSuffix.$resolvedExt")
            val copiedBytes = appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: 0L

            if (copiedBytes > 0L && targetFile.exists()) {
                Result.success(Uri.fromFile(targetFile).toString())
            } else {
                if (targetFile.exists()) targetFile.delete()
                if (isMediaUriAccessible(appContext, sourceUri.toString())) {
                    Result.success(sourceUri.toString())
                } else {
                    Result.failure(
                        IllegalArgumentException("Unable to read the selected video file.")
                    )
                }
            }
        } catch (e: Exception) {
            if (isMediaUriAccessible(appContext, sourceUri.toString())) {
                Result.success(sourceUri.toString())
            } else {
                Result.failure(
                    IllegalArgumentException(e.localizedMessage ?: "Failed to load selected video.")
                )
            }
        }
    }

    private fun takePersistableReadPermissionSafely(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Android Photo Picker URIs on some OS builds are already granted or copied locally below
        } catch (_: Throwable) {
        }
    }

    fun isMediaUriAccessible(context: Context, rawUri: String): Boolean {
        if (rawUri.isBlank()) return false
        return try {
            val uri = Uri.parse(rawUri.trim())
            when (uri.scheme?.lowercase(Locale.US)) {
                "file" -> {
                    val path = uri.path ?: return false
                    val file = File(path)
                    file.exists() && file.isFile && file.canRead()
                }
                "content", "android.resource" -> {
                    val afd = try {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")
                    } catch (_: FileNotFoundException) {
                        return false
                    } catch (_: SecurityException) {
                        return false
                    } catch (_: IllegalArgumentException) {
                        return false
                    }
                    if (afd != null) {
                        afd.use { true }
                    } else {
                        context.contentResolver.openInputStream(uri)?.use { true } ?: false
                    }
                }
                else -> false
            }
        } catch (_: SecurityException) {
            false
        } catch (_: FileNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun extractExtension(uriString: String): String {
        val clean = uriString.substringBefore('?').substringBefore('#')
        val lastDot = clean.lastIndexOf('.')
        if (lastDot < 0 || lastDot == clean.length - 1) return ""
        return clean.substring(lastDot + 1).lowercase(Locale.US)
    }
}
