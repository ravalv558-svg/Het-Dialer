package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppIconOption
import com.example.data.CallWallpaperType
import com.example.model.AnimationMotionStyle
import com.example.model.AppBackgroundStyle
import com.example.model.AppThemeMode
import com.example.model.ButtonShapeStyle
import com.example.model.ButtonSizeScale
import com.example.model.CallDirectionIconStyle
import com.example.model.CallHistoryLayoutStyle
import com.example.model.ContactHeaderStyle
import com.example.model.ContactSortOrder
import com.example.model.DialpadButtonVisualStyle
import com.example.model.DialpadCallButtonStyle
import com.example.model.IncomingCallLayoutStyle
import com.example.model.OngoingButtonVisualStyle
import com.example.model.OutgoingCallLayoutStyle
import com.example.model.PersonalizationConfig
import com.example.model.StudioFontFamily
import com.example.model.WaveformAccentStyle
import com.example.telecom.AutoCleanupPolicy
import com.example.telecom.AutoRecordingRule
import com.example.telecom.CallRecordingAudioFormat
import com.example.telecom.CallRecordingQuality
import com.example.telecom.CallRecordingStorageLocation
import com.example.viewmodel.DialerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Automated regression suite for P1-2 Release R8 Code Shrinking, Optimization & Obfuscation.
 *
 * Verifies:
 * 1. app/build.gradle.kts enables isMinifyEnabled = true and isShrinkResources = true for release
 *    while leaving debug and signingConfigs untouched.
 * 2. res/raw/keep.xml protects @string/recaptcha_site_key from resource shrinking and the runtime
 *    getIdentifier("recaptcha_site_key", "string", packageName) lookup resolves cleanly.
 * 3. proguard-rules.pro avoids overly broad wildcard keeps and preserves all required manifest,
 *    Telecom, ViewModel, and persisted enum symbols.
 * 4. Reflective DialerViewModel(Application) instantiation works as expected by AndroidViewModelFactory.
 * 5. Persisted enum and PersonalizationConfig JSON round-trips preserve every enum constant.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P1ReleaseR8ConfigurationRobolectricTest {

    private fun resolveAppFile(relativeToApp: String): File {
        val candidates = listOf(
            File(relativeToApp),
            File("app/$relativeToApp")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError(
                "Could not locate $relativeToApp from working directory ${System.getProperty("user.dir")}"
            )
    }

    @Test
    fun `release buildType enables R8 minification and resource shrinking without altering debug`() {
        val gradleText = resolveAppFile("build.gradle.kts").readText()

        val releaseBlockRegex = Regex("""release\s*\{[\s\S]*?proguardFiles\([\s\S]*?\)[\s\S]*?\}""")
        val releaseMatch = releaseBlockRegex.find(gradleText)
        assertNotNull("release buildType block must exist in app/build.gradle.kts", releaseMatch)
        val releaseBlock = releaseMatch!!.value

        assertTrue(
            "release buildType must set isMinifyEnabled = true",
            Regex("""isMinifyEnabled\s*=\s*true""").containsMatchIn(releaseBlock)
        )
        assertTrue(
            "release buildType must set isShrinkResources = true",
            Regex("""isShrinkResources\s*=\s*true""").containsMatchIn(releaseBlock)
        )
        assertTrue(
            "release buildType must include proguard-android-optimize.txt",
            releaseBlock.contains("proguard-android-optimize.txt")
        )
        assertTrue(
            "release buildType must include proguard-rules.pro",
            releaseBlock.contains("proguard-rules.pro")
        )
        assertTrue(
            "release buildType must preserve signingConfigs.getByName(\"release\")",
            releaseBlock.contains("""signingConfigs.getByName("release")""")
        )

        val debugBlockRegex = Regex("""debug\s*\{[^}]*\}""")
        val debugMatch = debugBlockRegex.find(gradleText)
        assertNotNull("debug buildType block must exist in app/build.gradle.kts", debugMatch)
        val debugBlock = debugMatch!!.value
        assertFalse(
            "debug buildType must not enable minification",
            debugBlock.contains("isMinifyEnabled = true")
        )
        assertFalse(
            "debug buildType must not enable resource shrinking",
            debugBlock.contains("isShrinkResources = true")
        )
    }

    @Test
    fun `keep xml protects dynamically resolved recaptcha_site_key string resource`() {
        val keepXmlText = resolveAppFile("src/main/res/raw/keep.xml").readText()
        assertTrue(
            "keep.xml must declare tools:keep attribute",
            keepXmlText.contains("tools:keep=")
        )
        assertTrue(
            "keep.xml must retain @string/recaptcha_site_key for FirebaseAppCheckHelper.getIdentifier",
            keepXmlText.contains("@string/recaptcha_site_key")
        )

        val context = ApplicationProvider.getApplicationContext<Application>()
        val resId = context.resources.getIdentifier(
            "recaptcha_site_key",
            "string",
            context.packageName
        )
        assertTrue(
            "Dynamic getIdentifier lookup for recaptcha_site_key must resolve a valid resource ID",
            resId != 0
        )
        assertTrue(
            "Resolved recaptcha_site_key string must not be blank",
            context.getString(resId).isNotBlank()
        )
    }

    @Test
    fun `proguard rules are targeted and retain manifest components ViewModel constructor and persisted enums`() {
        val rules = resolveAppFile("proguard-rules.pro").readText()

        // Ensure no overly broad global keep / disable flags.
        assertFalse(
            "proguard-rules.pro must not contain broad wildcard -keep class ** { *; }",
            Regex("""-keep\s+class\s+\*\*\s*\{\s*\*\s*;\s*\}""").containsMatchIn(rules)
        )
        assertFalse(
            "proguard-rules.pro must not disable obfuscation globally",
            rules.contains("-dontobfuscate")
        )
        assertFalse(
            "proguard-rules.pro must not disable shrinking globally",
            rules.contains("-dontshrink")
        )

        // Required manifest & Telecom entry points
        val requiredEntryPoints = listOf(
            "com.example.MainActivity",
            "com.example.telecom.InCallActivity",
            "com.example.telecom.ColorInCallService",
            "com.example.telecom.CallActionReceiver",
            "androidx.core.content.FileProvider"
        )
        requiredEntryPoints.forEach { className ->
            assertTrue(
                "proguard-rules.pro must explicitly keep $className",
                rules.contains("-keep class $className")
            )
        }

        // Reflective ViewModel constructor
        assertTrue(
            "proguard-rules.pro must keep DialerViewModel(Application) constructor",
            rules.contains("com.example.viewmodel.DialerViewModel") &&
                rules.contains("public <init>(android.app.Application);")
        )

        // All 23 persisted & option enums
        val requiredEnums = listOf(
            "com.example.model.AppThemeMode",
            "com.example.model.ContactSortOrder",
            "com.example.model.AppBackgroundStyle",
            "com.example.model.ButtonShapeStyle",
            "com.example.model.DialpadButtonVisualStyle",
            "com.example.model.DialpadCallButtonStyle",
            "com.example.model.ButtonSizeScale",
            "com.example.model.ContactHeaderStyle",
            "com.example.model.CallHistoryLayoutStyle",
            "com.example.model.CallDirectionIconStyle",
            "com.example.model.IncomingCallLayoutStyle",
            "com.example.model.OutgoingCallLayoutStyle",
            "com.example.model.OngoingButtonVisualStyle",
            "com.example.model.WaveformAccentStyle",
            "com.example.model.StudioFontFamily",
            "com.example.model.AnimationMotionStyle",
            "com.example.data.CallWallpaperType",
            "com.example.data.AppIconOption",
            "com.example.telecom.CallRecordingQuality",
            "com.example.telecom.CallRecordingStorageLocation",
            "com.example.telecom.CallRecordingAudioFormat",
            "com.example.telecom.AutoRecordingRule",
            "com.example.telecom.AutoCleanupPolicy"
        )
        requiredEnums.forEach { enumClass ->
            assertTrue(
                "proguard-rules.pro must keep persisted enum $enumClass",
                rules.contains("-keep enum $enumClass")
            )
        }
    }

    @Test
    fun `DialerViewModel public Application constructor is reflectively accessible`() {
        val constructor = DialerViewModel::class.java.getConstructor(Application::class.java)
        assertNotNull("DialerViewModel(Application) constructor must be reflectively resolvable", constructor)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = constructor.newInstance(app)
        assertNotNull("Reflectively constructed DialerViewModel must not be null", vm)
    }

    @Test
    fun `persisted enums and PersonalizationConfig JSON round trip survive exact name resolution`() {
        // Direct valueOf enums
        AppThemeMode.entries.forEach { assertEquals(it, AppThemeMode.valueOf(it.name)) }
        ContactSortOrder.entries.forEach { assertEquals(it, ContactSortOrder.valueOf(it.name)) }

        // Name-persisted personalization & wallpaper enums
        AppBackgroundStyle.entries.forEach { assertEquals(it, AppBackgroundStyle.fromName(it.name)) }
        ButtonShapeStyle.entries.forEach { assertEquals(it, ButtonShapeStyle.fromName(it.name)) }
        DialpadButtonVisualStyle.entries.forEach { assertEquals(it, DialpadButtonVisualStyle.fromName(it.name)) }
        assertEquals(9, DialpadCallButtonStyle.entries.size)
        DialpadCallButtonStyle.entries.forEach { assertEquals(it, DialpadCallButtonStyle.fromName(it.name)) }
        ButtonSizeScale.entries.forEach { assertEquals(it, ButtonSizeScale.fromName(it.name)) }
        ContactHeaderStyle.entries.forEach { assertEquals(it, ContactHeaderStyle.fromName(it.name)) }
        CallHistoryLayoutStyle.entries.forEach { assertEquals(it, CallHistoryLayoutStyle.fromName(it.name)) }
        CallDirectionIconStyle.entries.forEach { assertEquals(it, CallDirectionIconStyle.fromName(it.name)) }
        IncomingCallLayoutStyle.entries.forEach { assertEquals(it, IncomingCallLayoutStyle.fromName(it.name)) }
        OutgoingCallLayoutStyle.entries.forEach { assertEquals(it, OutgoingCallLayoutStyle.fromName(it.name)) }
        OngoingButtonVisualStyle.entries.forEach { assertEquals(it, OngoingButtonVisualStyle.fromName(it.name)) }
        WaveformAccentStyle.entries.forEach { assertEquals(it, WaveformAccentStyle.fromName(it.name)) }
        StudioFontFamily.entries.forEach { assertEquals(it, StudioFontFamily.fromName(it.name)) }
        AnimationMotionStyle.entries.forEach { assertEquals(it, AnimationMotionStyle.fromName(it.name)) }
        CallWallpaperType.entries.forEach { assertEquals(it, CallWallpaperType.fromName(it.name)) }

        // ID-persisted app icon & call recording enums
        assertEquals(8, AppIconOption.entries.size)
        AppIconOption.entries.forEach { assertEquals(it, AppIconOption.fromId(it.id)) }
        CallRecordingQuality.entries.forEach { assertEquals(it, CallRecordingQuality.fromId(it.id)) }
        CallRecordingStorageLocation.entries.forEach { assertEquals(it, CallRecordingStorageLocation.fromId(it.id)) }
        CallRecordingAudioFormat.entries.forEach { assertEquals(it, CallRecordingAudioFormat.fromId(it.id)) }
        AutoRecordingRule.entries.forEach { assertEquals(it, AutoRecordingRule.fromId(it.id)) }
        AutoCleanupPolicy.entries.forEach { assertEquals(it, AutoCleanupPolicy.fromId(it.id)) }

        // Full PersonalizationConfig JSON round-trip with non-default enum values
        val defaults = PersonalizationConfig()
        val customConfig = defaults.copy(
            themeMode = AppThemeMode.DARK,
            homeDialer = defaults.homeDialer.copy(
                backgroundStyle = AppBackgroundStyle.DEEP_SAPPHIRE,
                dialpadButtonShape = ButtonShapeStyle.ROUNDED_SQUIRCLE,
                dialpadButtonStyle = DialpadButtonVisualStyle.LIQUID_GLASS,
                callButtonStyle = DialpadCallButtonStyle.AURORA_GLASS,
                dialpadButtonSize = ButtonSizeScale.LARGE
            ),
            contacts = defaults.contacts.copy(
                profileHeaderStyle = ContactHeaderStyle.HERO_GLASS_CARD
            ),
            callHistory = defaults.callHistory.copy(
                layoutStyle = CallHistoryLayoutStyle.GLASS_CARDS,
                directionIconStyle = CallDirectionIconStyle.BADGE_PILLS
            ),
            incomingCall = defaults.incomingCall.copy(
                layoutStyle = IncomingCallLayoutStyle.LIQUID_GLASS_CARD
            ),
            outgoingCall = defaults.outgoingCall.copy(
                layoutStyle = OutgoingCallLayoutStyle.GLASS_HERO_CARD
            ),
            ongoingCall = defaults.ongoingCall.copy(
                buttonStyle = OngoingButtonVisualStyle.NEON_RIM,
                waveformAccentStyle = WaveformAccentStyle.AURORA_SPECTRUM
            ),
            typography = defaults.typography.copy(
                fontFamily = StudioFontFamily.SPACE_GROTESK
            ),
            animations = defaults.animations.copy(
                style = AnimationMotionStyle.CRISP_EASE
            )
        )
        val restored = PersonalizationConfig.fromJson(customConfig.toJson())
        assertEquals(customConfig, restored)
    }
}
