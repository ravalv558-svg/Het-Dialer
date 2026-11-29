package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppIconEntitlementPolicy
import com.example.data.AppIconManager
import com.example.data.AppIconOption
import com.example.data.AppIconSwitchResult
import com.example.data.DefaultRewardedIconUnlockProvider
import com.example.data.PersonalizationManager
import com.example.data.RewardedIconUnlockProvider
import com.example.model.CallButtonCustomizationPolicy
import com.example.model.DialpadCallButtonStyle
import com.example.model.PersonalizationCategory
import com.example.model.PersonalizationConfig
import com.example.ui.personalization.AppIconSectionCard
import com.example.ui.personalization.PersonalizationStudioHost
import com.example.ui.theme.MyApplicationTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Regression suite for P0-4: App Icon & Call Button Customization Release Dead-End Fix.
 *
 * Ensures that until a genuine Rewarded Ads system is integrated in the future:
 * - All 8 App Icons and all 8 Call Button styles are freely accessible in both Debug and Release.
 * - Zero lock badges, non-functional Watch Ad prompts, or fake rewarded-ad flows appear.
 * - Selection, persistence across restarts, default reset, and single-alias launcher safety work.
 * - Developer Ad-Free Mode (BuildConfig.DEBUG) remains intact.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class P0CustomizationReleaseAccessRobolectricTest {

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }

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

        val pm = context.packageManager
        val pkg = context.packageName
        AppIconOption.entries.forEach { option ->
            pm.setComponentEnabledSetting(
                option.componentName(pkg),
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP
            )
        }
        AppIconManager.ensureInitializedAndRecover(context, isDebugBuild = false)
        PersonalizationManager.reloadFromStorage(context)
    }

    @After
    fun tearDown() {
        AppIconManager.rewardedUnlockProvider = DefaultRewardedIconUnlockProvider
    }

    @Test
    fun allEightAppIconsAreFreelyAccessibleSelectablePersistedAndResettableInReleaseMode() {
        assertEquals(8, AppIconOption.entries.size)
        assertFalse(AppIconEntitlementPolicy.IS_REWARDED_ADS_SYSTEM_ACTIVE)

        // Every icon must be unlocked in Release configuration without any prior ad unlocks
        AppIconOption.entries.forEach { option ->
            assertTrue(
                "Icon ${option.displayName} must be marked free in public release",
                option.isFreeInPublicRelease
            )
            assertTrue(
                "Icon ${option.displayName} must be unlocked in Release mode",
                AppIconEntitlementPolicy.isIconUnlocked(
                    icon = option,
                    unlockedIconIds = emptySet(),
                    isDebugBuild = false
                )
            )
            assertFalse(
                "Icon ${option.displayName} must not offer rewarded ad unlock in Release mode",
                AppIconEntitlementPolicy.shouldOfferOptionalRewardedUnlock(
                    icon = option,
                    unlockedIconIds = emptySet(),
                    isDebugBuild = false
                )
            )
        }

        // Apply every single one of the 8 icons in Release mode, verifying single-alias invariant & persistence
        val orderedTargets = AppIconOption.entries.filterNot { it.isDefault } + AppIconOption.DEFAULT
        orderedTargets.forEach { target ->
            val result = AppIconManager.applyIcon(
                context = context,
                targetIcon = target,
                isDebugBuild = false
            )
            assertTrue(
                "Expected Applied for ${target.displayName} in Release mode, got $result",
                result is AppIconSwitchResult.Applied
            )
            assertEquals(
                "Exactly one launcher alias must be enabled to prevent duplicate icons",
                listOf(target),
                AppIconManager.getEnabledAliases(context)
            )
            assertEquals(target, AppIconManager.state.value.activeIcon)

            // MainActivity must never be disabled during alias switches
            val mainState = context.packageManager.getComponentEnabledSetting(
                ComponentName(context.packageName, MainActivity::class.java.name)
            )
            assertFalse(mainState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED)

            // Simulated app restart in Release mode retains selected icon
            val reloaded = AppIconManager.ensureInitializedAndRecover(context, isDebugBuild = false)
            assertEquals(target, reloaded.activeIcon)
            assertEquals(listOf(target), AppIconManager.getEnabledAliases(context))
        }

        // Switch to Dark Premium, then verify free default reset restores Classic Blue Phone and persists
        assertTrue(
            AppIconManager.applyIcon(context, AppIconOption.DARK_PREMIUM, isDebugBuild = false)
                is AppIconSwitchResult.Applied
        )
        val resetResult = AppIconManager.resetToDefault(context, isDebugBuild = false)
        assertTrue(resetResult is AppIconSwitchResult.Applied)
        assertEquals(AppIconOption.CLASSIC_BLUE, AppIconManager.state.value.activeIcon)
        assertEquals(listOf(AppIconOption.CLASSIC_BLUE), AppIconManager.getEnabledAliases(context))

        val reloadedAfterReset = AppIconManager.ensureInitializedAndRecover(context, isDebugBuild = false)
        assertEquals(AppIconOption.CLASSIC_BLUE, reloadedAfterReset.activeIcon)
    }

    @Test
    fun appIconSectionUiInReleaseModeShowsNoLocksNoAdPromptsAndAppliesDirectly() {
        val statusMessages = mutableListOf<String>()

        composeTestRule.setContent {
            val applied by PersonalizationManager.appliedConfig.collectAsStateWithLifecycle()
            MyApplicationTheme(themeMode = applied.themeMode, personalization = applied) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    AppIconSectionCard(
                        config = applied,
                        onShowMessage = { statusMessages.add(it) },
                        isDebugBuild = false
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // No icon displays a locked badge, lock prompt, or Watch Rewarded Ad label
        AppIconOption.entries.forEach { option ->
            composeTestRule.onNodeWithTag("app_icon_option_${option.id}")
                .performScrollTo()
                .assertIsDisplayed()
            composeTestRule.onAllNodesWithTag("app_icon_locked_badge_${option.id}", useUnmergedTree = true)
                .assertCountEquals(0)
        }
        composeTestRule.onAllNodesWithText("Optional Rewarded Ad", substring = true, ignoreCase = true)
            .assertCountEquals(0)
        composeTestRule.onAllNodesWithText("Unlock & Apply", substring = true, ignoreCase = true)
            .assertCountEquals(0)
        composeTestRule.onAllNodesWithText("Watch Rewarded Ad", substring = true, ignoreCase = true)
            .assertCountEquals(0)

        // Selecting a previously release-locked icon (Dark Premium) and tapping Apply works immediately
        composeTestRule.onNodeWithTag("app_icon_option_dark_premium")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("app_icon_apply_btn")
            .performScrollTo()
            .assertTextContains("Apply")
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            AppIconManager.state.value.activeIcon == AppIconOption.DARK_PREMIUM &&
                statusMessages.any { it.contains("Dark Premium", ignoreCase = true) }
        }
        composeTestRule.waitForIdle()

        // No rewarded-ad unlock dialog ever appears
        composeTestRule.onAllNodesWithTag("app_icon_rewarded_unlock_confirm_btn")
            .assertCountEquals(0)
        assertEquals(AppIconOption.DARK_PREMIUM, AppIconManager.state.value.activeIcon)
        assertEquals(listOf(AppIconOption.DARK_PREMIUM), AppIconManager.getEnabledAliases(context))
        assertTrue(statusMessages.any { it.contains("Dark Premium", ignoreCase = true) })

        // Reset to Default button restores Classic Blue Phone cleanly
        composeTestRule.onNodeWithTag("app_icon_reset_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            AppIconManager.state.value.activeIcon == AppIconOption.CLASSIC_BLUE
        }
        composeTestRule.waitForIdle()

        assertEquals(AppIconOption.CLASSIC_BLUE, AppIconManager.state.value.activeIcon)
        assertEquals(listOf(AppIconOption.CLASSIC_BLUE), AppIconManager.getEnabledAliases(context))
    }

    @Test
    fun allCallButtonStylesAreFreelyAccessiblePersistAcrossRestartsAndResetToClassicGreen() {
        assertEquals(9, DialpadCallButtonStyle.entries.size)
        assertFalse(CallButtonCustomizationPolicy.IS_REWARDED_ADS_SYSTEM_ACTIVE)

        // Every Call Button style must be unlocked in both Debug and Release builds
        listOf(true, false).forEach { isDebug ->
            DialpadCallButtonStyle.entries.forEach { style ->
                assertFalse(
                    "Style ${style.label} must not be gated as premium in release",
                    style.isPremiumTierInRelease
                )
                assertTrue(
                    "Style ${style.label} must be unlocked when isDebugBuild=$isDebug",
                    CallButtonCustomizationPolicy.isStyleUnlocked(
                        style = style,
                        unlockedReleaseIds = emptySet(),
                        isDebugBuild = isDebug
                    )
                )
                assertFalse(
                    "Style ${style.label} must not require rewarded ads when isDebugBuild=$isDebug",
                    CallButtonCustomizationPolicy.shouldOfferRewardedAdForStyle(
                        style = style,
                        unlockedReleaseIds = emptySet(),
                        isDebugBuild = isDebug
                    )
                )
            }
        }

        // Verify persistence across simulated app restarts for every Call Button style
        DialpadCallButtonStyle.entries.forEach { style ->
            PersonalizationManager.updateDraft {
                it.copy(homeDialer = it.homeDialer.copy(callButtonStyle = style))
            }
            PersonalizationManager.applyEverywhere(context)
            val reloaded = PersonalizationManager.reloadFromStorage(context)
            assertEquals(style, reloaded.homeDialer.callButtonStyle)
        }

        // Verify Studio UI allows selecting, applying, and resetting a formerly release-gated style (Neon Blue)
        composeTestRule.setContent {
            val applied by PersonalizationManager.appliedConfig.collectAsStateWithLifecycle()
            MyApplicationTheme(themeMode = applied.themeMode, personalization = applied) {
                PersonalizationStudioHost(
                    onBackToApp = {},
                    onOpenSettings = {}
                )
            }
        }

        composeTestRule.onNodeWithTag(PersonalizationCategory.HOME_DIALER.testTag)
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("call_button_style_option_neon_blue")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            DialpadCallButtonStyle.NEON_BLUE,
            PersonalizationManager.draftConfig.value.homeDialer.callButtonStyle
        )

        composeTestRule.onNodeWithTag("call_button_apply_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitUntil(3_000L) {
            PersonalizationManager.appliedConfig.value.homeDialer.callButtonStyle == DialpadCallButtonStyle.NEON_BLUE
        }
        assertEquals(
            DialpadCallButtonStyle.NEON_BLUE,
            PersonalizationManager.reloadFromStorage(context).homeDialer.callButtonStyle
        )

        composeTestRule.onNodeWithTag("home_pick_wallpaper_photo_btn").performScrollTo()
        composeTestRule.onNodeWithTag("call_button_reset_btn")
            .performScrollTo()
            .performClick()
        composeTestRule.waitUntil(3_000L) {
            PersonalizationManager.appliedConfig.value.homeDialer.callButtonStyle == DialpadCallButtonStyle.DEVASHISH_PHOTO
        }
        val resetReloaded = PersonalizationManager.reloadFromStorage(context)
        assertEquals(DialpadCallButtonStyle.DEVASHISH_PHOTO, resetReloaded.homeDialer.callButtonStyle)
        assertEquals(DialpadCallButtonStyle.DEVASHISH_PHOTO, PersonalizationConfig().homeDialer.callButtonStyle)
    }

    @Test
    fun noRewardedAdProviderRequiredAndDefaultProviderNeverFakesAdSuccess() {
        var providerCallCount = 0
        AppIconManager.rewardedUnlockProvider = object : RewardedIconUnlockProvider {
            override fun requestRewardedUnlock(
                context: Context,
                icon: AppIconOption,
                onResult: (granted: Boolean, message: String) -> Unit
            ) {
                providerCallCount++
                onResult(false, "Inactive")
            }
        }

        // Applying every icon and invoking requestOptionalRewardedUnlock never touches the ad provider
        AppIconOption.entries.forEach { icon ->
            var unlocked = false
            AppIconManager.requestOptionalRewardedUnlock(
                context = context,
                icon = icon,
                isDebugBuild = false
            ) { granted, _ ->
                unlocked = granted
            }
            assertTrue("Icon ${icon.id} must be freely ready without ad provider", unlocked)
            val switchRes = AppIconManager.applyIcon(context, icon, isDebugBuild = false)
            assertTrue(
                switchRes is AppIconSwitchResult.Applied || switchRes is AppIconSwitchResult.AlreadyActive
            )
        }
        assertEquals("Rewarded ad provider must never be called", 0, providerCallCount)

        // DefaultRewardedIconUnlockProvider itself stays safe/inactive and never grants fake ad rewards
        var defaultGranted = true
        var defaultMessage = ""
        DefaultRewardedIconUnlockProvider.requestRewardedUnlock(
            context = context,
            icon = AppIconOption.LIQUID_GLASS
        ) { granted, message ->
            defaultGranted = granted
            defaultMessage = message
        }
        assertFalse("DefaultRewardedIconUnlockProvider must never fake rewarded ad success", defaultGranted)
        assertTrue(defaultMessage.contains("inactive", ignoreCase = true))
    }

    @Test
    fun developerAdFreeModeAndManifestActivityAliasesRemainIntact() {
        // Developer Ad-Free Mode continues to reflect BuildConfig.DEBUG accurately
        assertTrue(AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild = true))
        assertFalse(AppIconEntitlementPolicy.isAdFreeDeveloperMode(isDebugBuild = false))
        assertEquals(BuildConfig.DEBUG, AppIconEntitlementPolicy.isAdFreeDeveloperMode())

        assertTrue(CallButtonCustomizationPolicy.isAdFreeDeveloperMode(isDebugBuild = true))
        assertFalse(CallButtonCustomizationPolicy.isAdFreeDeveloperMode(isDebugBuild = false))
        assertEquals(BuildConfig.DEBUG, CallButtonCustomizationPolicy.isAdFreeDeveloperMode())

        // Verify all 8 <activity-alias> declarations in AndroidManifest.xml remain intact
        val manifestFile = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.exists() }
            ?: throw AssertionError("Could not locate AndroidManifest.xml")

        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifestFile)

        val aliasNodes = doc.getElementsByTagName("activity-alias")
        val aliasesByName = LinkedHashMap<String, Pair<String, Boolean>>()
        for (i in 0 until aliasNodes.length) {
            val el = aliasNodes.item(i) as? Element ?: continue
            val name = el.getAttributeNS(ANDROID_NS, "name").ifBlank { el.getAttribute("android:name") }
            val target = el.getAttributeNS(ANDROID_NS, "targetActivity")
                .ifBlank { el.getAttribute("android:targetActivity") }
            val enabledRaw = el.getAttributeNS(ANDROID_NS, "enabled")
                .ifBlank { el.getAttribute("android:enabled") }
            val enabled = enabledRaw.isBlank() || enabledRaw.equals("true", ignoreCase = true)
            aliasesByName[name] = target to enabled
        }

        assertEquals("Expected all 8 launcher activity-aliases in manifest", 8, aliasesByName.size)
        AppIconOption.entries.forEach { option ->
            val entry = aliasesByName[option.aliasClassName]
            assertTrue("Missing activity-alias ${option.aliasClassName}", entry != null)
            assertEquals(".MainActivity", entry!!.first)
            assertEquals(
                "Only ClassicBlueIconAlias should be enabled by default in manifest",
                option.isDefault,
                entry.second
            )
        }
    }
}
