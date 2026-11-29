package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppIconEntitlementPolicy
import com.example.data.AppIconManager
import com.example.data.AppIconOption
import com.example.data.AppIconSwitchResult
import com.example.data.DefaultRewardedIconUnlockProvider
import com.example.data.PersonalizationManager
import com.example.data.RewardedIconUnlockProvider
import com.example.ui.personalization.PersonalizationStudioHost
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CustomAppIconSystemRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("het_app_icon_prefs_v1", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context.getSharedPreferences("het_personalization_studio_v1", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        AppIconManager.rewardedUnlockProvider = DefaultRewardedIconUnlockProvider

        // Reset all aliases back to manifest default state before each test
        val pm = context.packageManager
        val pkg = context.packageName
        AppIconOption.entries.forEach { option ->
            pm.setComponentEnabledSetting(
                option.componentName(pkg),
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP
            )
        }
        AppIconManager.ensureInitializedAndRecover(context)
        PersonalizationManager.reloadFromStorage(context)
    }

    @After
    fun tearDown() {
        AppIconManager.rewardedUnlockProvider = DefaultRewardedIconUnlockProvider
    }

    @Test
    fun allEightAppIconsExistWithValidResourcesAndSingleDefaultLauncherAlias() {
        val expectedNames = listOf(
            "Classic Blue Phone",
            "Liquid Glass",
            "Midnight Sapphire",
            "Neon Blue",
            "Premium 3D",
            "Aurora Gradient",
            "Minimal White",
            "Dark Premium"
        )
        assertEquals(expectedNames, AppIconOption.entries.map { it.displayName })

        // Verify all background, foreground, square mipmap, and round mipmap resources resolve
        AppIconOption.entries.forEach { option ->
            assertNotNull(
                "Missing bg drawable for ${option.id}",
                ContextCompat.getDrawable(context, option.backgroundDrawableRes)
            )
            assertNotNull(
                "Missing fg drawable for ${option.id}",
                ContextCompat.getDrawable(context, option.foregroundDrawableRes)
            )
            assertNotNull(
                "Missing mipmap for ${option.id}",
                ContextCompat.getDrawable(context, option.mipmapRes)
            )
            assertNotNull(
                "Missing round mipmap for ${option.id}",
                ContextCompat.getDrawable(context, option.roundMipmapRes)
            )
        }

        // Only Classic Blue Phone alias is enabled by default; zero duplicate launcher icons
        val enabledAliases = AppIconManager.getEnabledAliases(context)
        assertEquals(listOf(AppIconOption.CLASSIC_BLUE), enabledAliases)

        // MainActivity itself must remain enabled (never disabled during alias switching)
        val mainActivityState = context.packageManager.getComponentEnabledSetting(
            ComponentName(context.packageName, MainActivity::class.java.name)
        )
        assertTrue(
            mainActivityState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
                mainActivityState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        )
    }

    @Test
    fun switchingIconsEnforcesSingleActiveAliasPersistsAcrossRestartsAndResetsToDefault() {
        val sequence = listOf(
            AppIconOption.LIQUID_GLASS,
            AppIconOption.NEON_BLUE,
            AppIconOption.DARK_PREMIUM
        )

        sequence.forEach { target ->
            val result = AppIconManager.applyIcon(context, target, isDebugBuild = true)
            assertTrue("Expected Applied for $target but got $result", result is AppIconSwitchResult.Applied)

            // Exactly one launcher alias enabled at a time -> no duplicate icons
            val enabled = AppIconManager.getEnabledAliases(context)
            assertEquals(listOf(target), enabled)
            assertEquals(target, AppIconManager.state.value.activeIcon)

            // MainActivity stays enabled so ROLE_DIALER, shortcuts & notifications remain intact
            val mainState = context.packageManager.getComponentEnabledSetting(
                ComponentName(context.packageName, MainActivity::class.java.name)
            )
            assertFalse(mainState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        }

        // Simulate app restart / device reboot by re-initializing from SharedPreferences + PackageManager
        val reloaded = AppIconManager.ensureInitializedAndRecover(context, isDebugBuild = true)
        assertEquals(AppIconOption.DARK_PREMIUM, reloaded.activeIcon)
        assertEquals(listOf(AppIconOption.DARK_PREMIUM), AppIconManager.getEnabledAliases(context))

        // Reset to Default -> restores Classic Blue Phone cleanly
        val resetResult = AppIconManager.resetToDefault(context, isDebugBuild = true)
        assertTrue(resetResult is AppIconSwitchResult.Applied)
        assertEquals(AppIconOption.CLASSIC_BLUE, AppIconManager.state.value.activeIcon)
        assertEquals(listOf(AppIconOption.CLASSIC_BLUE), AppIconManager.getEnabledAliases(context))
    }

    @Test
    fun recoveryFixesZeroEnabledAliasesAndDuplicateEnabledAliases() {
        val pm = context.packageManager
        val pkg = context.packageName

        // Scenario A: Corrupted state where ZERO launcher aliases are enabled
        AppIconOption.entries.forEach { option ->
            pm.setComponentEnabledSetting(
                option.componentName(pkg),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        assertTrue(AppIconManager.getEnabledAliases(context).isEmpty())

        val recoveredFromZero = AppIconManager.ensureInitializedAndRecover(context, isDebugBuild = true)
        assertTrue(recoveredFromZero.wasRecoveredToDefault)
        assertEquals(AppIconOption.CLASSIC_BLUE, recoveredFromZero.activeIcon)
        assertEquals(listOf(AppIconOption.CLASSIC_BLUE), AppIconManager.getEnabledAliases(context))

        // Scenario B: Duplicate launcher icons (3 aliases enabled simultaneously)
        listOf(
            AppIconOption.CLASSIC_BLUE,
            AppIconOption.LIQUID_GLASS,
            AppIconOption.AURORA_GRADIENT
        ).forEach { option ->
            pm.setComponentEnabledSetting(
                option.componentName(pkg),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        assertEquals(3, AppIconManager.getEnabledAliases(context).size)

        val recoveredFromDuplicates = AppIconManager.ensureInitializedAndRecover(context, isDebugBuild = true)
        assertTrue(recoveredFromDuplicates.wasRecoveredToDefault)
        assertEquals(1, AppIconManager.getEnabledAliases(context).size)
        assertEquals(
            listOf(recoveredFromDuplicates.activeIcon),
            AppIconManager.getEnabledAliases(context)
        )
    }

    @Test
    fun developerModeIsAdFreeAndPublicReleaseAllowsFreeAccessToAllIconsWithoutAds() {
        // Interstitial ads are strictly forbidden
        assertFalse(AppIconEntitlementPolicy.areInterstitialAdsPermitted())
        assertFalse(AppIconEntitlementPolicy.IS_REWARDED_ADS_SYSTEM_ACTIVE)

        // Developer Ad-Free Mode tracks BuildConfig.DEBUG accurately
        assertTrue(AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild = true))
        assertFalse(AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild = false))

        // Both Debug and Release builds keep all 8 app icons freely unlocked without ads
        listOf(true, false).forEach { isDebug ->
            AppIconOption.entries.forEach { option ->
                assertTrue(
                    "Expected ${option.id} unlocked when isDebugBuild=$isDebug",
                    AppIconEntitlementPolicy.isIconUnlocked(option, emptySet(), isDebugBuild = isDebug)
                )
                assertFalse(
                    "Expected no rewarded ad prompt for ${option.id} when isDebugBuild=$isDebug",
                    AppIconEntitlementPolicy.shouldOfferOptionalRewardedUnlock(
                        option,
                        emptySet(),
                        isDebugBuild = isDebug
                    )
                )
            }
        }

        // Rewarded-ad provider is never invoked when applying icons in Release mode
        var adProviderInvoked = false
        AppIconManager.rewardedUnlockProvider = object : RewardedIconUnlockProvider {
            override fun requestRewardedUnlock(
                context: Context,
                icon: AppIconOption,
                onResult: (granted: Boolean, message: String) -> Unit
            ) {
                adProviderInvoked = true
                onResult(false, "Should not be invoked")
            }
        }

        val appliedInRelease = AppIconManager.applyIcon(
            context = context,
            targetIcon = AppIconOption.PREMIUM_3D,
            isDebugBuild = false
        )
        assertTrue(
            "Expected Applied in Release mode without ads, got $appliedInRelease",
            appliedInRelease is AppIconSwitchResult.Applied
        )
        assertFalse("Rewarded ad provider must not be invoked", adProviderInvoked)

        val reloadedRelease = AppIconManager.ensureInitializedAndRecover(context, isDebugBuild = false)
        assertEquals(AppIconOption.PREMIUM_3D, reloadedRelease.activeIcon)
        assertEquals(listOf(AppIconOption.PREMIUM_3D), AppIconManager.getEnabledAliases(context))
        assertFalse(reloadedRelease.isDeveloperAdFreeMode)
    }

    @Test
    fun personalizationStudioAppIconSectionDisplaysGridActiveIndicatorApplyResetAndStatus() {
        composeTestRule.setContent {
            val applied by PersonalizationManager.appliedConfig.collectAsStateWithLifecycle()
            MyApplicationTheme(themeMode = applied.themeMode, personalization = applied) {
                PersonalizationStudioHost(
                    onBackToApp = {},
                    onOpenSettings = {}
                )
            }
        }

        // App Icon section is embedded inside Personalization Studio (no standalone screen)
        composeTestRule.onNodeWithTag("app_icon_section_title")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("App Icon")

        // Verify all 8 icon cards are rendered inside the grid
        AppIconOption.entries.forEach { option ->
            composeTestRule.onNodeWithTag("app_icon_option_${option.id}")
                .performScrollTo()
                .assertIsDisplayed()
        }

        // Currently active default icon badge is visible
        composeTestRule.onNodeWithTag("app_icon_option_classic_blue").performScrollTo()
        composeTestRule.onNodeWithTag("app_icon_active_badge_classic_blue", useUnmergedTree = true)
            .assertIsDisplayed()

        // Select Aurora Gradient and tap Apply
        composeTestRule.onNodeWithTag("app_icon_option_aurora_gradient")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("app_icon_selected_name")
            .performScrollTo()
            .assertTextContains("Aurora Gradient")

        composeTestRule.onNodeWithTag("app_icon_apply_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(AppIconOption.AURORA_GRADIENT, AppIconManager.state.value.activeIcon)
        assertEquals(listOf(AppIconOption.AURORA_GRADIENT), AppIconManager.getEnabledAliases(context))
        composeTestRule.onNodeWithTag("app_icon_option_aurora_gradient").performScrollTo()
        composeTestRule.onNodeWithTag("app_icon_active_badge_aurora_gradient", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_icon_status_message")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Aurora Gradient", substring = true)

        // Tap Reset to Default and confirm Classic Blue Phone is restored
        composeTestRule.onNodeWithTag("app_icon_reset_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(AppIconOption.CLASSIC_BLUE, AppIconManager.state.value.activeIcon)
        assertEquals(listOf(AppIconOption.CLASSIC_BLUE), AppIconManager.getEnabledAliases(context))
        composeTestRule.onNodeWithTag("app_icon_option_classic_blue").performScrollTo()
        composeTestRule.onNodeWithTag("app_icon_active_badge_classic_blue", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_icon_status_message")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("reset to default", substring = true, ignoreCase = true)
    }

    @Test
    @Config(sdk = [24])
    fun android7MinSdk24LoadsAllEightFallbackMipmapsAndSwitchesAliasesSafely() {
        val api24Context = ApplicationProvider.getApplicationContext<Context>()
        AppIconOption.entries.forEach { option ->
            assertNotNull(
                "API 24 fallback mipmap missing for ${option.id}",
                ContextCompat.getDrawable(api24Context, option.mipmapRes)
            )
            assertNotNull(
                "API 24 round fallback mipmap missing for ${option.id}",
                ContextCompat.getDrawable(api24Context, option.roundMipmapRes)
            )
            assertNotNull(
                "API 24 vector bg missing for ${option.id}",
                ContextCompat.getDrawable(api24Context, option.backgroundDrawableRes)
            )
            assertNotNull(
                "API 24 vector fg missing for ${option.id}",
                ContextCompat.getDrawable(api24Context, option.foregroundDrawableRes)
            )
        }

        val result = AppIconManager.applyIcon(api24Context, AppIconOption.MINIMAL_WHITE, isDebugBuild = true)
        assertTrue(result is AppIconSwitchResult.Applied)
        assertEquals(listOf(AppIconOption.MINIMAL_WHITE), AppIconManager.getEnabledAliases(api24Context))
    }
}
