package com.example

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.os.Build
import android.telecom.Call
import androidx.test.core.app.ApplicationProvider
import com.example.model.ActiveCallUiState
import com.example.telecom.CallActionReceiver
import com.example.telecom.CallStateManager
import com.example.telecom.ColorInCallService
import com.example.telecom.FirebaseAppCheckHelper
import com.example.telecom.InCallActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class P0SecurityAndCompatibilityRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FirebaseAppCheckHelper.resetForTesting()
    }

    @After
    fun tearDown() {
        FirebaseAppCheckHelper.resetForTesting()
    }

    @Test
    fun callActionReceiverAndInCallActivityAreNotExportedWhileTelecomServiceRemainsProtected() {
        val pm = context.packageManager

        val receiverInfo = pm.getReceiverInfo(
            ComponentName(context, CallActionReceiver::class.java),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
        assertFalse(
            "CallActionReceiver must not be externally exported",
            receiverInfo.exported
        )

        val inCallActivityInfo = pm.getActivityInfo(
            ComponentName(context, InCallActivity::class.java),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
        assertFalse(
            "InCallActivity must not be externally exported",
            inCallActivityInfo.exported
        )

        val telecomServiceInfo = pm.getServiceInfo(
            ComponentName(context, ColorInCallService::class.java),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )
        assertTrue(
            "ColorInCallService must remain exported for Android Telecom binding",
            telecomServiceInfo.exported
        )
        assertEquals(
            "ColorInCallService must require BIND_INCALL_SERVICE permission",
            Manifest.permission.BIND_INCALL_SERVICE,
            telecomServiceInfo.permission
        )
    }

    @Test
    fun releaseModeRejectsExternalDebugTokenInjectionAndNeverInstallsDebugAppCheckProvider() {
        // Seed a legacy persisted debug token to verify production handling clears it.
        val legacyPrefs = context.getSharedPreferences(
            FirebaseAppCheckHelper.LEGACY_APP_CHECK_PREFS,
            Context.MODE_PRIVATE
        )
        legacyPrefs.edit()
            .putString(FirebaseAppCheckHelper.LEGACY_DEBUG_TOKEN_KEY, "stale-persisted-token")
            .commit()

        val maliciousExternalIntent = Intent().apply {
            putExtra(FirebaseAppCheckHelper.LEGACY_DEBUG_TOKEN_EXTRA, "attacker-injected-legacy-token")
            putExtra(FirebaseAppCheckHelper.OFFICIAL_DEBUG_TOKEN_EXTRA, "attacker-injected-official-token")
        }

        var debugInstallerInvoked = false
        var installedRecaptchaSiteKey: String? = null

        val mode = FirebaseAppCheckHelper.configureAppCheckInternal(
            context = context,
            intent = maliciousExternalIntent,
            isDebugBuild = false,
            initializeFirebase = { /* no-op in JVM test */ },
            installDebugProvider = { _, _ ->
                debugInstallerInvoked = true
                true
            },
            installProductionRecaptchaProvider = { _, siteKey ->
                installedRecaptchaSiteKey = siteKey
            }
        )

        assertFalse(
            "DebugAppCheckProviderFactory installer must never be called in release builds",
            debugInstallerInvoked
        )
        assertEquals(
            "Release build must install production reCAPTCHA App Check provider",
            FirebaseAppCheckHelper.ConfiguredProviderMode.RECAPTCHA_PRODUCTION,
            mode
        )
        assertFalse(
            "Production reCAPTCHA site key should be resolved",
            installedRecaptchaSiteKey.isNullOrBlank()
        )
        assertNull(
            "Release build must purge legacy persisted debug token and never persist external tokens",
            legacyPrefs.getString(FirebaseAppCheckHelper.LEGACY_DEBUG_TOKEN_KEY, null)
        )
        assertFalse(
            "Legacy debug_token key must be removed in release mode",
            legacyPrefs.contains(FirebaseAppCheckHelper.LEGACY_DEBUG_TOKEN_KEY)
        )
    }

    @Test
    fun debugModeDelegatesToDebugProviderOnlyWhenDebugFlagEnabled() {
        val debugIntent = Intent().apply {
            putExtra(FirebaseAppCheckHelper.OFFICIAL_DEBUG_TOKEN_EXTRA, "valid-debug-token-123")
        }

        var receivedDebugToken: String? = null
        var recaptchaInvoked = false

        val mode = FirebaseAppCheckHelper.configureAppCheckInternal(
            context = context,
            intent = debugIntent,
            isDebugBuild = true,
            initializeFirebase = { /* no-op in JVM test */ },
            installDebugProvider = { _, launchIntent ->
                receivedDebugToken = launchIntent?.getStringExtra(
                    FirebaseAppCheckHelper.OFFICIAL_DEBUG_TOKEN_EXTRA
                )
                true
            },
            installProductionRecaptchaProvider = { _, _ ->
                recaptchaInvoked = true
            }
        )

        assertEquals(FirebaseAppCheckHelper.ConfiguredProviderMode.DEBUG, mode)
        assertEquals("valid-debug-token-123", receivedDebugToken)
        assertFalse(recaptchaInvoked)
    }

    @Test
    @Config(sdk = [24])
    fun androidApi24CallerNameResolutionDoesNotTouchApi30ContactDisplayNameAndFallsBackSafely() {
        var api30AccessorCalled = false

        // On API 24, contactDisplayNameProvider simulates NoSuchMethodError if ever called
        val resolvedFromCallerDisplayName = CallStateManager.resolveCallerDisplayNameCompat(
            cachedDisplayName = null,
            contactDisplayNameProvider = {
                api30AccessorCalled = true
                throw NoSuchMethodError("getContactDisplayName requires API 30")
            },
            callerDisplayNameProvider = { "Aarav Patel" },
            sdkInt = Build.VERSION.SDK_INT
        )
        assertFalse("API 30 contactDisplayName must never be accessed on API 24", api30AccessorCalled)
        assertEquals("Aarav Patel", resolvedFromCallerDisplayName)

        // When both cached name and callerDisplayName are absent, falls back safely to null (UI shows number)
        val resolvedNull = CallStateManager.resolveCallerDisplayNameCompat(
            cachedDisplayName = "   ",
            contactDisplayNameProvider = {
                api30AccessorCalled = true
                throw NoSuchMethodError("getContactDisplayName requires API 30")
            },
            callerDisplayNameProvider = { "" },
            sdkInt = Build.VERSION.SDK_INT
        )
        assertFalse(api30AccessorCalled)
        assertNull(resolvedNull)

        // Verify incoming call title safely falls back to the phone number when displayName is null
        val fallbackState = ActiveCallUiState(
            callId = "api24-call",
            number = "+91 98765 43210",
            displayName = resolvedNull,
            state = Call.STATE_RINGING
        )
        assertEquals(
            "+91 98765 43210",
            com.example.ui.screens.resolveCompactIncomingCallerTitle(fallbackState)
        )
    }

    @Test
    @Config(sdk = [29])
    fun androidApi29CallerNameResolutionDoesNotCrashAndPrefersCachedContactName() {
        var api30AccessorCalled = false

        val resolvedCached = CallStateManager.resolveCallerDisplayNameCompat(
            cachedDisplayName = "Cached Contact",
            contactDisplayNameProvider = {
                api30AccessorCalled = true
                throw NoSuchMethodError("getContactDisplayName requires API 30")
            },
            callerDisplayNameProvider = { "CNAP Name" },
            sdkInt = Build.VERSION.SDK_INT
        )
        assertFalse("API 30 contactDisplayName must never be accessed on API 29", api30AccessorCalled)
        assertEquals("Cached Contact", resolvedCached)

        val resolvedDetailsNull = CallStateManager.resolveCallerDisplayNameCompat(
            cachedDisplayName = null,
            details = null,
            sdkInt = Build.VERSION.SDK_INT
        )
        assertNull(resolvedDetailsNull)
    }

    @Test
    @Config(sdk = [30])
    fun androidApi30AndAbovePreservesContactDisplayNameIdentification() {
        var api30AccessorCalled = false

        val resolvedApi30 = CallStateManager.resolveCallerDisplayNameCompat(
            cachedDisplayName = null,
            contactDisplayNameProvider = {
                api30AccessorCalled = true
                "Priya Sharma"
            },
            callerDisplayNameProvider = { "Fallback Caller" },
            sdkInt = Build.VERSION.SDK_INT
        )

        assertTrue("API 30+ must read Call.Details.contactDisplayName when cached name is absent", api30AccessorCalled)
        assertEquals("Priya Sharma", resolvedApi30)
    }

    @Test
    fun backupRulesAndDataExtractionRulesExcludeSensitiveRecordingsAndPreferences() {
        val sensitivePaths = setOf(
            "file" to "CallRecordings",
            "external" to "Music/CallRecordings",
            "sharedpref" to "color_dialer_call_recording_prefs.xml",
            "sharedpref" to "color_dialer_prefs.xml",
            "sharedpref" to "coloros_ai_call_assistant_prefs.xml",
            "sharedpref" to "app_check.xml"
        )
        val safeTransferablePrefs = setOf(
            "sharedpref" to "color_dialer_prefs_v1.xml",
            "sharedpref" to "het_personalization_studio_v1.xml",
            "sharedpref" to "het_app_icon_prefs_v1.xml"
        )

        fun assertEffectivelyExcluded(
            label: String,
            includes: Set<Pair<String, String>>,
            excludes: Set<Pair<String, String>>
        ) {
            // Either strict allowlist mode (non-empty explicit includes with no wildcard '.')
            // or explicit <exclude> when wildcard/empty includes apply.
            assertTrue("$label must declare explicit allowlist includes", includes.isNotEmpty())
            assertFalse("$label must not include wildcard '.' path", includes.any { it.second == "." })
            sensitivePaths.forEach { (domain, path) ->
                val isIncluded = includes.contains(domain to path)
                val isExplicitlyExcluded = excludes.contains(domain to path)
                assertTrue(
                    "$label must effectively exclude domain=$domain path=$path",
                    !isIncluded || isExplicitlyExcluded
                )
            }
            safeTransferablePrefs.forEach { safePref ->
                assertTrue("$label must include safe preference $safePref", includes.contains(safePref))
                assertFalse("$label must not exclude safe preference $safePref", excludes.contains(safePref))
            }
        }

        val (fullIncludes, fullExcludes) = parseBackupRules(context.resources.getXml(R.xml.backup_rules), sectionTag = null)
        assertEffectivelyExcluded("backup_rules.xml", fullIncludes, fullExcludes)

        val (cloudIncludes, cloudExcludes) = parseBackupRules(
            context.resources.getXml(R.xml.data_extraction_rules),
            sectionTag = "cloud-backup"
        )
        assertEffectivelyExcluded("data_extraction_rules.xml <cloud-backup>", cloudIncludes, cloudExcludes)

        val (transferIncludes, transferExcludes) = parseBackupRules(
            context.resources.getXml(R.xml.data_extraction_rules),
            sectionTag = "device-transfer"
        )
        assertEffectivelyExcluded("data_extraction_rules.xml <device-transfer>", transferIncludes, transferExcludes)
        assertNotNull(fullExcludes)
    }

    private fun parseBackupRules(
        parser: XmlResourceParser,
        sectionTag: String?
    ): Pair<Set<Pair<String, String>>, Set<Pair<String, String>>> {
        val includes = mutableSetOf<Pair<String, String>>()
        val exclusions = mutableSetOf<Pair<String, String>>()
        var inSection = sectionTag == null
        parser.use { xml ->
            var eventType = xml.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = xml.name
                        if (sectionTag != null && tag == sectionTag) {
                            inSection = true
                        } else if (inSection && (tag == "include" || tag == "exclude")) {
                            val domain = xml.getAttributeValue(null, "domain").orEmpty()
                            val path = xml.getAttributeValue(null, "path").orEmpty()
                            if (domain.isNotEmpty() && path.isNotEmpty()) {
                                if (tag == "include") includes.add(domain to path)
                                else exclusions.add(domain to path)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (sectionTag != null && xml.name == sectionTag) {
                            inSection = false
                        }
                    }
                }
                eventType = xml.next()
            }
        }
        return includes to exclusions
    }
}
