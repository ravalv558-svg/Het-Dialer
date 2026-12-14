package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.model.AppThemeMode
import com.example.ui.components.DialerBottomTab
import com.example.ui.components.RainbowBorderSpectrum
import com.example.ui.components.RainbowGlowBottomNavigationBar
import com.example.ui.components.RainbowSelectedPillSpectrum
import com.example.ui.components.selectBottomTabState
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V140BottomNavAndReleaseUnitTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveAppFile(relativeToApp: String): File {
        val candidates = listOf(
            File(relativeToApp),
            File("app/$relativeToApp")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("Could not locate $relativeToApp")
    }

    @Test
    fun versionConstantsAndPackageMatchV140ReleaseSpec() {
        assertEquals("1.4.0", BuildConfig.VERSION_NAME)
        assertEquals(5, BuildConfig.VERSION_CODE)
        assertEquals("com.het.colordialer", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun releaseBuildTypeIsNonDebuggableMinifiedAndShrunk() {
        val gradleText = resolveAppFile("build.gradle.kts").readText()
        assertTrue(gradleText.contains("""applicationId = "com.het.colordialer""""))
        assertTrue(gradleText.contains("versionCode = 5"))
        assertTrue(gradleText.contains("""versionName = "1.4.0""""))

        val releaseBlockRegex = Regex("""release\s*\{[\s\S]*?proguardFiles\([\s\S]*?\)[\s\S]*?\}""")
        val releaseBlock = releaseBlockRegex.find(gradleText)?.value
        assertNotNull("release block must exist", releaseBlock)
        assertTrue(
            "release buildType must explicitly set isDebuggable = false",
            Regex("""isDebuggable\s*=\s*false""").containsMatchIn(releaseBlock!!)
        )
        assertTrue(
            "release buildType must keep isMinifyEnabled = true",
            Regex("""isMinifyEnabled\s*=\s*true""").containsMatchIn(releaseBlock)
        )
        assertTrue(
            "release buildType must keep isShrinkResources = true",
            Regex("""isShrinkResources\s*=\s*true""").containsMatchIn(releaseBlock)
        )
    }

    @Test
    fun bottomTabSelectionLogicClampsAndTracksDirection() {
        assertEquals(DialerBottomTab.PHONE, DialerBottomTab.fromIndex(0))
        assertEquals(DialerBottomTab.CONTACTS, DialerBottomTab.fromIndex(1))
        assertEquals(DialerBottomTab.PHONE, DialerBottomTab.fromIndex(-1))
        assertEquals(DialerBottomTab.PHONE, DialerBottomTab.fromIndex(99))
        assertEquals(0, DialerBottomTab.clampIndex(-5))
        assertEquals(1, DialerBottomTab.clampIndex(1))
        assertEquals(0, DialerBottomTab.clampIndex(42))

        val forward = selectBottomTabState(currentIndex = 0, requestedIndex = 1)
        assertEquals(DialerBottomTab.CONTACTS, forward.selectedTab)
        assertEquals(DialerBottomTab.PHONE, forward.previousTab)
        assertEquals(1, forward.direction)
        assertTrue(forward.didChange)

        val backward = selectBottomTabState(currentIndex = 1, requestedIndex = 0)
        assertEquals(DialerBottomTab.PHONE, backward.selectedTab)
        assertEquals(DialerBottomTab.CONTACTS, backward.previousTab)
        assertEquals(-1, backward.direction)
        assertTrue(backward.didChange)

        val same = selectBottomTabState(currentIndex = 1, requestedIndex = 1)
        assertEquals(0, same.direction)
        assertFalse(same.didChange)
    }

    @Test
    fun bottomTabMetadataAndRainbowSpectrumAreValid() {
        assertEquals(2, DialerBottomTab.all.size)
        DialerBottomTab.all.forEach { tab ->
            assertTrue("Tab label must not be blank", tab.label.isNotBlank())
            assertTrue("Tab contentDescription must not be blank", tab.contentDescription.isNotBlank())
            assertTrue("Tab testTag must not be blank", tab.testTag.isNotBlank())
        }

        // Seamless rainbow spectrum (6 colors + wrap to first)
        assertEquals(7, RainbowBorderSpectrum.size)
        assertEquals(RainbowBorderSpectrum.first(), RainbowBorderSpectrum.last())
        assertTrue(RainbowSelectedPillSpectrum.size >= 5)
        assertEquals(RainbowSelectedPillSpectrum.first(), RainbowSelectedPillSpectrum.last())
    }

    @Test
    fun rainbowGlowBottomBarSwitchesTabsAndMeetsTouchTargetSize() {
        val selectedEvents = mutableListOf<Int>()
        composeRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.LIGHT) {
                var selectedTab by remember { mutableIntStateOf(0) }
                RainbowGlowBottomNavigationBar(
                    selectedTab = selectedTab,
                    onSelectTab = { index ->
                        selectedTab = index
                        selectedEvents.add(index)
                    }
                )
            }
        }

        composeRule.onNodeWithTag("rainbow_bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("rainbow_nav_sliding_indicator").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_calls")
            .assertIsDisplayed()
            .assertIsSelected()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)

        composeRule.onNodeWithTag("nav_tab_contacts")
            .assertIsDisplayed()
            .assertIsNotSelected()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)

        composeRule.onNodeWithText("Phone").assertIsDisplayed()
        composeRule.onNodeWithText("Contacts").assertIsDisplayed()

        // Tap Contacts tab
        composeRule.onNodeWithTag("nav_tab_contacts").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1), selectedEvents)
        composeRule.onNodeWithTag("nav_tab_contacts").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_calls").assertIsNotSelected()

        // Tap Phone tab back
        composeRule.onNodeWithTag("nav_tab_calls").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1, 0), selectedEvents)
        composeRule.onNodeWithTag("nav_tab_calls").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_contacts").assertIsNotSelected()
    }

    @Test
    fun rainbowGlowBottomBarRendersCleanlyInDarkTheme() {
        composeRule.setContent {
            MyApplicationTheme(themeMode = AppThemeMode.DARK) {
                RainbowGlowBottomNavigationBar(
                    selectedTab = 1,
                    onSelectTab = {}
                )
            }
        }

        composeRule.onNodeWithTag("rainbow_bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_contacts").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_calls").assertIsNotSelected()
    }
}
