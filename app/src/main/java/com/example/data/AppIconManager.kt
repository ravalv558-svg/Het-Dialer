package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.example.BuildConfig
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * The 8 professionally designed launcher icons available in HET Dialer.
 * Each icon maps 1:1 to a dedicated `<activity-alias>` targeting `.MainActivity`
 * with both adaptive (API 26+) and multi-density fallback (API 24-25) launcher assets.
 */
enum class AppIconOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val aliasClassName: String,
    @DrawableRes val backgroundDrawableRes: Int,
    @DrawableRes val foregroundDrawableRes: Int,
    @DrawableRes val mipmapRes: Int,
    @DrawableRes val roundMipmapRes: Int,
    val isDefault: Boolean,
    val isFreeInPublicRelease: Boolean,
    val previewAccentArgb: Long
) {
    CLASSIC_BLUE(
        id = "classic_blue",
        displayName = "Classic Blue Phone",
        subtitle = "Signature HET royal blue",
        aliasClassName = "com.example.launcher.ClassicBlueIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_classic_blue_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_classic_blue_fg,
        mipmapRes = R.mipmap.ic_launcher_classic_blue,
        roundMipmapRes = R.mipmap.ic_launcher_classic_blue_round,
        isDefault = true,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFF0E63E6L
    ),
    LIQUID_GLASS(
        id = "liquid_glass",
        displayName = "Liquid Glass",
        subtitle = "Frosted cerulean sheen",
        aliasClassName = "com.example.launcher.LiquidGlassIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_liquid_glass_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_liquid_glass_fg,
        mipmapRes = R.mipmap.ic_launcher_liquid_glass,
        roundMipmapRes = R.mipmap.ic_launcher_liquid_glass_round,
        isDefault = false,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFF1BB7F5L
    ),
    MIDNIGHT_SAPPHIRE(
        id = "midnight_sapphire",
        displayName = "Midnight Sapphire",
        subtitle = "Deep royal indigo night",
        aliasClassName = "com.example.launcher.MidnightSapphireIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_midnight_sapphire_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_midnight_sapphire_fg,
        mipmapRes = R.mipmap.ic_launcher_midnight_sapphire,
        roundMipmapRes = R.mipmap.ic_launcher_midnight_sapphire_round,
        isDefault = false,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFF3B82F6L
    ),
    NEON_BLUE(
        id = "neon_blue",
        displayName = "Neon Blue",
        subtitle = "Electric cyan halo",
        aliasClassName = "com.example.launcher.NeonBlueIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_neon_blue_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_neon_blue_fg,
        mipmapRes = R.mipmap.ic_launcher_neon_blue,
        roundMipmapRes = R.mipmap.ic_launcher_neon_blue_round,
        isDefault = false,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFF00D9FFL
    ),
    PREMIUM_3D(
        id = "premium_3d",
        displayName = "Premium 3D",
        subtitle = "Sculpted cobalt bevel",
        aliasClassName = "com.example.launcher.Premium3dIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_premium_3d_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_premium_3d_fg,
        mipmapRes = R.mipmap.ic_launcher_premium_3d,
        roundMipmapRes = R.mipmap.ic_launcher_premium_3d_round,
        isDefault = false,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFF2E5BFFL
    ),
    AURORA_GRADIENT(
        id = "aurora_gradient",
        displayName = "Aurora Gradient",
        subtitle = "Northern lights prism",
        aliasClassName = "com.example.launcher.AuroraGradientIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_aurora_gradient_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_aurora_gradient_fg,
        mipmapRes = R.mipmap.ic_launcher_aurora_gradient,
        roundMipmapRes = R.mipmap.ic_launcher_aurora_gradient_round,
        isDefault = false,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFF00D4C8L
    ),
    MINIMAL_WHITE(
        id = "minimal_white",
        displayName = "Minimal White",
        subtitle = "Pure porcelain & azure",
        aliasClassName = "com.example.launcher.MinimalWhiteIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_minimal_white_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_minimal_white_fg,
        mipmapRes = R.mipmap.ic_launcher_minimal_white,
        roundMipmapRes = R.mipmap.ic_launcher_minimal_white_round,
        isDefault = false,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFF0A66E8L
    ),
    DARK_PREMIUM(
        id = "dark_premium",
        displayName = "Dark Premium",
        subtitle = "Obsidian & champagne gold",
        aliasClassName = "com.example.launcher.DarkPremiumIconAlias",
        backgroundDrawableRes = R.drawable.ic_app_icon_dark_premium_bg,
        foregroundDrawableRes = R.drawable.ic_app_icon_dark_premium_fg,
        mipmapRes = R.mipmap.ic_launcher_dark_premium,
        roundMipmapRes = R.mipmap.ic_launcher_dark_premium_round,
        isDefault = false,
        isFreeInPublicRelease = true,
        previewAccentArgb = 0xFFE2C47AL
    );

    fun componentName(packageName: String): ComponentName =
        ComponentName(packageName, aliasClassName)

    companion object {
        val DEFAULT: AppIconOption = CLASSIC_BLUE

        fun fromId(id: String?): AppIconOption =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DEFAULT
    }
}

/**
 * Entitlement and ad policy for Custom App Icons.
 * - Until a real, verified Rewarded Ads system is implemented in a future release,
 *   [IS_REWARDED_ADS_SYSTEM_ACTIVE] remains `false` and all 8 app icons are freely
 *   available to every user in both Debug and Release builds.
 * - Developer/debug builds run in Developer Ad-Free Mode based on [BuildConfig.DEBUG]
 *   without using device identifiers or account tracking.
 */
object AppIconEntitlementPolicy {
    const val IS_REWARDED_ADS_SYSTEM_ACTIVE: Boolean = false

    fun isAdFreeDeveloperMode(isDebugBuild: Boolean = BuildConfig.DEBUG): Boolean = isDebugBuild

    fun isIconUnlocked(
        icon: AppIconOption,
        unlockedIconIds: Set<String> = emptySet(),
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): Boolean {
        if (isAdFreeDeveloperMode(isDebugBuild)) return true
        if (!IS_REWARDED_ADS_SYSTEM_ACTIVE) return true
        if (icon.isDefault || icon.isFreeInPublicRelease) return true
        return unlockedIconIds.contains(icon.id)
    }

    fun shouldOfferOptionalRewardedUnlock(
        icon: AppIconOption,
        unlockedIconIds: Set<String> = emptySet(),
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): Boolean {
        if (isAdFreeDeveloperMode(isDebugBuild)) return false
        if (!IS_REWARDED_ADS_SYSTEM_ACTIVE) return false
        if (icon.isDefault || icon.isFreeInPublicRelease) return false
        return !unlockedIconIds.contains(icon.id)
    }

    /** Interstitial ads are strictly prohibited during icon selection and application. */
    fun areInterstitialAdsPermitted(): Boolean = false
}

/**
 * Safe placeholder abstraction for a future rewarded-ad integration.
 * Remains inactive while [AppIconEntitlementPolicy.IS_REWARDED_ADS_SYSTEM_ACTIVE] is `false`
 * and never shows simulated ads or fake reward grants.
 */
interface RewardedIconUnlockProvider {
    fun requestRewardedUnlock(
        context: Context,
        icon: AppIconOption,
        onResult: (granted: Boolean, message: String) -> Unit
    )
}

object DefaultRewardedIconUnlockProvider : RewardedIconUnlockProvider {
    override fun requestRewardedUnlock(
        context: Context,
        icon: AppIconOption,
        onResult: (granted: Boolean, message: String) -> Unit
    ) {
        onResult(
            false,
            "Rewarded ads are inactive in this build. All app icons are freely available without watching ads."
        )
    }
}

data class AppIconState(
    val activeIcon: AppIconOption = AppIconOption.DEFAULT,
    val unlockedIconIds: Set<String> = AppIconOption.entries.map { it.id }.toSet(),
    val isDeveloperAdFreeMode: Boolean = BuildConfig.DEBUG,
    val lastStatusMessage: String? = null,
    val wasRecoveredToDefault: Boolean = false
)

sealed class AppIconSwitchResult {
    data class Applied(val icon: AppIconOption, val message: String) : AppIconSwitchResult()
    data class AlreadyActive(val icon: AppIconOption, val message: String) : AppIconSwitchResult()
    data class RequiresUnlock(val icon: AppIconOption, val message: String) : AppIconSwitchResult()
    data class Failed(
        val icon: AppIconOption,
        val message: String,
        val recoveredToDefault: Boolean
    ) : AppIconSwitchResult()
}

/**
 * Safely manages dynamic Android launcher icon switching via `<activity-alias>` components.
 *
 * Safety invariants:
 * 1. MainActivity is never disabled (preserving ROLE_DIALER, incoming/outgoing call intents,
 *    explicit launches, and notification PendingIntents).
 * 2. When switching icons, the target alias is enabled and verified BEFORE disabling any
 *    other aliases so the app can never be left with zero launchable components.
 * 3. Startup and studio initialization run [ensureInitializedAndRecover] to detect and fix
 *    zero-alias or duplicate-alias states automatically.
 */
object AppIconManager {

    private const val PREFS_NAME = "het_app_icon_prefs_v1"
    private const val KEY_ACTIVE_ICON_ID = "active_app_icon_id"
    private const val KEY_UNLOCKED_ICON_IDS = "unlocked_app_icon_ids"

    private val _state = MutableStateFlow(AppIconState())
    val state: StateFlow<AppIconState> = _state.asStateFlow()

    @Volatile
    var rewardedUnlockProvider: RewardedIconUnlockProvider = DefaultRewardedIconUnlockProvider

    fun isAliasEffectivelyEnabled(context: Context, icon: AppIconOption): Boolean {
        val pm = context.applicationContext.packageManager
        val stateCode = try {
            pm.getComponentEnabledSetting(icon.componentName(context.applicationContext.packageName))
        } catch (_: Exception) {
            return false
        }
        return when (stateCode) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon.isDefault
            else -> false
        }
    }

    fun getEnabledAliases(context: Context): List<AppIconOption> =
        AppIconOption.entries.filter { isAliasEffectivelyEnabled(context, it) }

    private val persistenceLock = Any()

    /**
     * Loads persisted icon selection and unlocks, inspects live PackageManager alias states,
     * and automatically recovers from zero-enabled or duplicate-enabled launcher alias states.
     */
    fun ensureInitializedAndRecover(
        context: Context,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): AppIconState = synchronized(persistenceLock) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedId = prefs.getString(KEY_ACTIVE_ICON_ID, null)
        val persistedIcon = AppIconOption.fromId(storedId)
        val unlockedIds = loadUnlockedIds(prefs)

        val enabledAliases = getEnabledAliases(ctx)
        var resolvedIcon = persistedIcon
        var recovered = false
        var statusNote: String? = null

        val targetIsAllowed = AppIconEntitlementPolicy.isIconUnlocked(
            icon = persistedIcon,
            unlockedIconIds = unlockedIds,
            isDebugBuild = isDebugBuild
        )
        val safeDesiredIcon = if (targetIsAllowed) persistedIcon else AppIconOption.DEFAULT

        when {
            // Case 1: Zero launcher aliases enabled -> recover immediately so app stays launchable
            enabledAliases.isEmpty() -> {
                val switched = switchAliasesSafely(ctx, safeDesiredIcon)
                resolvedIcon = if (switched) safeDesiredIcon else AppIconOption.DEFAULT
                if (!switched) {
                    switchAliasesSafely(ctx, AppIconOption.DEFAULT)
                }
                persistActiveIcon(prefs, resolvedIcon)
                recovered = true
                statusNote = "Launcher icon state recovered to ${resolvedIcon.displayName}."
            }
            // Case 2: Duplicate launcher aliases enabled -> enforce exactly one active alias
            enabledAliases.size > 1 -> {
                val chosen = if (enabledAliases.contains(safeDesiredIcon)) {
                    safeDesiredIcon
                } else {
                    AppIconOption.DEFAULT
                }
                switchAliasesSafely(ctx, chosen)
                resolvedIcon = chosen
                persistActiveIcon(prefs, resolvedIcon)
                recovered = true
                statusNote = "Resolved duplicate launcher icons to ${resolvedIcon.displayName}."
            }
            // Case 3: Exactly one alias enabled -> reconcile with persisted preference if needed
            else -> {
                val currentEnabled = enabledAliases.first()
                if (storedId == null) {
                    resolvedIcon = currentEnabled
                    persistActiveIcon(prefs, resolvedIcon)
                } else if (currentEnabled != safeDesiredIcon) {
                    val switched = switchAliasesSafely(ctx, safeDesiredIcon)
                    resolvedIcon = if (switched) safeDesiredIcon else currentEnabled
                    persistActiveIcon(prefs, resolvedIcon)
                } else {
                    resolvedIcon = currentEnabled
                }
            }
        }

        val next = AppIconState(
            activeIcon = resolvedIcon,
            unlockedIconIds = unlockedIds,
            isDeveloperAdFreeMode = AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild),
            lastStatusMessage = statusNote,
            wasRecoveredToDefault = recovered
        )
        _state.value = next
        next
    }

    suspend fun ensureInitializedAndRecoverAsync(
        context: Context,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): AppIconState = withContext(Dispatchers.IO) {
        ensureInitializedAndRecover(context, isDebugBuild)
    }

    /**
     * Applies [targetIcon] as the sole enabled launcher alias and persists the choice asynchronously.
     */
    fun applyIcon(
        context: Context,
        targetIcon: AppIconOption,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): AppIconSwitchResult = synchronized(persistenceLock) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val unlockedIds = loadUnlockedIds(prefs)

        if (!AppIconEntitlementPolicy.isIconUnlocked(targetIcon, unlockedIds, isDebugBuild)) {
            val msg = "${targetIcon.displayName} is locked. Watch an optional rewarded ad to unlock it, or use Classic Blue Phone for free."
            _state.update {
                it.copy(
                    unlockedIconIds = unlockedIds,
                    isDeveloperAdFreeMode = AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild),
                    lastStatusMessage = msg
                )
            }
            return@synchronized AppIconSwitchResult.RequiresUnlock(targetIcon, msg)
        }

        val enabledNow = getEnabledAliases(ctx)
        if (enabledNow.size == 1 && enabledNow.first() == targetIcon) {
            persistActiveIcon(prefs, targetIcon)
            val msg = "\"${targetIcon.displayName}\" is already your active app icon."
            _state.update {
                it.copy(
                    activeIcon = targetIcon,
                    unlockedIconIds = unlockedIds,
                    isDeveloperAdFreeMode = AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild),
                    lastStatusMessage = msg,
                    wasRecoveredToDefault = false
                )
            }
            return@synchronized AppIconSwitchResult.AlreadyActive(targetIcon, msg)
        }

        val switched = switchAliasesSafely(ctx, targetIcon)
        if (!switched) {
            val recoveredDefault = recoverToDefaultInternal(ctx, prefs, unlockedIds, isDebugBuild)
            val msg = if (recoveredDefault) {
                "Could not activate \"${targetIcon.displayName}\". Restored default Classic Blue Phone icon to keep HET Dialer launchable."
            } else {
                "Could not update launcher icon on this device."
            }
            _state.update { it.copy(lastStatusMessage = msg) }
            return@synchronized AppIconSwitchResult.Failed(
                icon = targetIcon,
                message = msg,
                recoveredToDefault = recoveredDefault
            )
        }

        persistActiveIcon(prefs, targetIcon)
        val msg = "Applied \"${targetIcon.displayName}\" app icon. Your launcher may take a few seconds to refresh."
        _state.value = AppIconState(
            activeIcon = targetIcon,
            unlockedIconIds = unlockedIds,
            isDeveloperAdFreeMode = AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild),
            lastStatusMessage = msg,
            wasRecoveredToDefault = false
        )
        AppIconSwitchResult.Applied(targetIcon, msg)
    }

    suspend fun applyIconAsync(
        context: Context,
        targetIcon: AppIconOption,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): AppIconSwitchResult = withContext(Dispatchers.IO) {
        applyIcon(context, targetIcon, isDebugBuild)
    }

    /**
     * Resets the launcher icon cleanly back to the default [AppIconOption.CLASSIC_BLUE].
     */
    fun resetToDefault(
        context: Context,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): AppIconSwitchResult = synchronized(persistenceLock) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val unlockedIds = loadUnlockedIds(prefs)

        val enabledNow = getEnabledAliases(ctx)
        val alreadyDefault = enabledNow.size == 1 && enabledNow.first() == AppIconOption.DEFAULT
        if (!alreadyDefault) {
            val switched = switchAliasesSafely(ctx, AppIconOption.DEFAULT)
            if (!switched) {
                val msg = "Unable to reset app icon on this device."
                _state.update { it.copy(lastStatusMessage = msg) }
                return@synchronized AppIconSwitchResult.Failed(AppIconOption.DEFAULT, msg, recoveredToDefault = false)
            }
        }

        persistActiveIcon(prefs, AppIconOption.DEFAULT)
        val msg = "App icon reset to default (Classic Blue Phone). Your launcher may take a few seconds to refresh."
        _state.value = AppIconState(
            activeIcon = AppIconOption.DEFAULT,
            unlockedIconIds = unlockedIds,
            isDeveloperAdFreeMode = AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild),
            lastStatusMessage = msg,
            wasRecoveredToDefault = false
        )
        if (alreadyDefault) {
            AppIconSwitchResult.AlreadyActive(AppIconOption.DEFAULT, msg)
        } else {
            AppIconSwitchResult.Applied(AppIconOption.DEFAULT, msg)
        }
    }

    suspend fun resetToDefaultAsync(
        context: Context,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): AppIconSwitchResult = withContext(Dispatchers.IO) {
        resetToDefault(context, isDebugBuild)
    }

    /**
     * Persists a rewarded-ad unlock for [icon] (used in public release builds after reward grant).
     */
    fun markIconUnlocked(
        context: Context,
        icon: AppIconOption,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): Set<String> = synchronized(persistenceLock) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nextUnlocked = loadUnlockedIds(prefs) + icon.id + AppIconOption.DEFAULT.id
        prefs.edit()
            .putStringSet(KEY_UNLOCKED_ICON_IDS, nextUnlocked)
            .apply()
        _state.update {
            it.copy(
                unlockedIconIds = nextUnlocked,
                isDeveloperAdFreeMode = AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild),
                lastStatusMessage = "Unlocked \"${icon.displayName}\" icon."
            )
        }
        nextUnlocked
    }

    /**
     * Safe inactive hook for a future rewarded-ad provider.
     * While all icons are freely unlocked, marks the icon ready immediately without invoking
     * any ad provider.
     */
    fun requestOptionalRewardedUnlock(
        context: Context,
        icon: AppIconOption,
        isDebugBuild: Boolean = BuildConfig.DEBUG,
        onComplete: (unlocked: Boolean, message: String) -> Unit
    ) {
        if (AppIconEntitlementPolicy.isIconUnlocked(icon, emptySet(), isDebugBuild)) {
            markIconUnlocked(context, icon, isDebugBuild)
            onComplete(true, "\"${icon.displayName}\" is freely available and ready to apply.")
            return
        }

        rewardedUnlockProvider.requestRewardedUnlock(context, icon) { granted, message ->
            if (granted) {
                markIconUnlocked(context, icon, isDebugBuild)
                onComplete(true, message)
            } else {
                _state.update { it.copy(lastStatusMessage = message) }
                onComplete(false, message)
            }
        }
    }

    /**
     * Safe two-phase switch:
     * 1. Enable the target alias first and verify it is enabled.
     * 2. Only after verification, disable every other alias to prevent duplicate icons.
     */
    private fun switchAliasesSafely(context: Context, targetIcon: AppIconOption): Boolean {
        val pm = context.packageManager
        val pkg = context.packageName
        return try {
            pm.setComponentEnabledSetting(
                targetIcon.componentName(pkg),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            // Confirm target alias is actually enabled before disabling any previous alias
            if (!isAliasEffectivelyEnabled(context, targetIcon)) {
                return false
            }

            AppIconOption.entries
                .filter { it != targetIcon }
                .forEach { other ->
                    if (isAliasEffectivelyEnabled(context, other)) {
                        pm.setComponentEnabledSetting(
                            other.componentName(pkg),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }

            // Final sanity invariant: exactly one alias enabled and it is targetIcon
            val enabledAfter = getEnabledAliases(context)
            enabledAfter.size == 1 && enabledAfter.first() == targetIcon
        } catch (_: Exception) {
            false
        }
    }

    private fun recoverToDefaultInternal(
        context: Context,
        prefs: android.content.SharedPreferences,
        unlockedIds: Set<String>,
        isDebugBuild: Boolean
    ): Boolean {
        val ok = switchAliasesSafely(context, AppIconOption.DEFAULT)
        if (ok) {
            persistActiveIcon(prefs, AppIconOption.DEFAULT)
            _state.value = AppIconState(
                activeIcon = AppIconOption.DEFAULT,
                unlockedIconIds = unlockedIds,
                isDeveloperAdFreeMode = AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild),
                wasRecoveredToDefault = true
            )
        }
        return ok
    }

    private fun persistActiveIcon(
        prefs: android.content.SharedPreferences,
        icon: AppIconOption
    ) {
        prefs.edit()
            .putString(KEY_ACTIVE_ICON_ID, icon.id)
            .apply()
    }

    private fun loadUnlockedIds(prefs: android.content.SharedPreferences): Set<String> {
        val saved = prefs.getStringSet(KEY_UNLOCKED_ICON_IDS, emptySet()).orEmpty()
        return if (!AppIconEntitlementPolicy.IS_REWARDED_ADS_SYSTEM_ACTIVE) {
            saved + AppIconOption.entries.map { it.id }
        } else {
            saved + AppIconOption.DEFAULT.id
        }
    }
}
