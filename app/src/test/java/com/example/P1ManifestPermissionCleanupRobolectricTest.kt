package com.example

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.CallAudioState
import androidx.test.core.app.ApplicationProvider
import com.example.model.CallAudioEndpointType
import com.example.telecom.CallActionReceiver
import com.example.telecom.CallAudioEndpointRouter
import com.example.telecom.CallSmartIslandManager
import com.example.telecom.ColorInCallService
import com.example.telecom.InCallActivity
import com.example.telecom.SmartIslandOverlayWindowController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Automated regression suite for P1-1 Android Manifest Permission Cleanup.
 *
 * Verifies:
 * 1. SYSTEM_ALERT_WINDOW is absent (Smart Island overlay is disabled; no active feature needs it).
 * 2. MANAGE_OWN_CALLS is absent (no self-managed ConnectionService exists).
 * 3. Legacy android.permission.BLUETOOTH has android:maxSdkVersion="30".
 * 4. android.permission.BLUETOOTH_CONNECT remains declared without an upper SDK cap.
 * 5. Required Telecom, calling, contacts, call-log, notification, FGS, recording, and network
 *    permissions remain intact.
 * 6. Existing P0 security component restrictions remain unchanged.
 * 7. Bluetooth routing compatibility across Android 7–8 (API 24/26), Android 11 (API 30),
 *    and Android 14 (API 34) remains intact, and overlay helpers fail safely without overlay permission.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P1ManifestPermissionCleanupRobolectricTest {

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }

    private fun resolveSourceManifestFile(): File {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError(
                "Could not locate AndroidManifest.xml from working directory ${System.getProperty("user.dir")}"
            )
    }

    private fun parseSourceManifestPermissions(): Map<String, String?> {
        val manifestFile = resolveSourceManifestFile()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val doc = factory.newDocumentBuilder().parse(manifestFile)
        val nodes = doc.getElementsByTagName("uses-permission")
        val result = LinkedHashMap<String, String?>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val name = el.getAttributeNS(ANDROID_NS, "name").ifBlank {
                el.getAttribute("android:name")
            }
            val maxSdk = el.getAttributeNS(ANDROID_NS, "maxSdkVersion")
                .ifBlank { el.getAttribute("android:maxSdkVersion") }
                .ifBlank { null }
            if (name.isNotBlank()) {
                result[name] = maxSdk
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun getMergedRequestedPermissions(context: Context): Set<String> {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        return pkgInfo.requestedPermissions?.toSet().orEmpty()
    }

    @Test
    fun `source manifest removes SYSTEM_ALERT_WINDOW and MANAGE_OWN_CALLS and scopes BLUETOOTH to maxSdkVersion 30`() {
        val declared = parseSourceManifestPermissions()

        assertFalse(
            "SYSTEM_ALERT_WINDOW must be absent when no active production feature requires overlay",
            declared.containsKey(Manifest.permission.SYSTEM_ALERT_WINDOW)
        )
        assertFalse(
            "MANAGE_OWN_CALLS must be absent when no self-managed ConnectionService exists",
            declared.containsKey(Manifest.permission.MANAGE_OWN_CALLS)
        )

        assertTrue(
            "Legacy android.permission.BLUETOOTH must remain declared for Android 7-11 compatibility",
            declared.containsKey(Manifest.permission.BLUETOOTH)
        )
        assertEquals(
            "Legacy android.permission.BLUETOOTH must declare android:maxSdkVersion=\"30\"",
            "30",
            declared[Manifest.permission.BLUETOOTH]
        )

        assertTrue(
            "android.permission.BLUETOOTH_CONNECT must remain declared for Android 12+ HFP routing",
            declared.containsKey(Manifest.permission.BLUETOOTH_CONNECT)
        )
        assertNull(
            "android.permission.BLUETOOTH_CONNECT must not have a maxSdkVersion cap",
            declared[Manifest.permission.BLUETOOTH_CONNECT]
        )
    }

    @Test
    fun `merged manifest on API 34 excludes removed permissions and retains required Telecom and notification permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val requested = getMergedRequestedPermissions(context)

        assertFalse(
            "Merged manifest must not request SYSTEM_ALERT_WINDOW",
            requested.contains(Manifest.permission.SYSTEM_ALERT_WINDOW)
        )
        assertFalse(
            "Merged manifest must not request MANAGE_OWN_CALLS",
            requested.contains(Manifest.permission.MANAGE_OWN_CALLS)
        )

        val requiredPermissions = listOf(
            // Contacts & Call Log
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            // Telecom, Phone, Audio & Proximity
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.MODIFY_AUDIO_SETTINGS,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.WAKE_LOCK,
            Manifest.permission.VIBRATE,
            // Incoming/Ongoing Call Notification & Foreground Service
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.USE_FULL_SCREEN_INTENT,
            Manifest.permission.FOREGROUND_SERVICE,
            Manifest.permission.FOREGROUND_SERVICE_PHONE_CALL,
            Manifest.permission.FOREGROUND_SERVICE_MICROPHONE,
            // Call Recording, SpeechRecognizer & Firebase AI Logic
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.INTERNET,
            Manifest.permission.ACCESS_NETWORK_STATE
        )

        for (perm in requiredPermissions) {
            assertTrue(
                "Required permission $perm must remain declared in merged manifest",
                requested.contains(perm)
            )
        }
    }

    @Test
    @Config(sdk = [30])
    fun `merged manifest on API 30 retains legacy BLUETOOTH permission for Android 11 and below`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val requested = getMergedRequestedPermissions(context)

        assertTrue(
            "android.permission.BLUETOOTH must be active on API 30 (Android 11)",
            requested.contains(Manifest.permission.BLUETOOTH)
        )
        assertFalse(
            "SYSTEM_ALERT_WINDOW must remain absent on API 30",
            requested.contains(Manifest.permission.SYSTEM_ALERT_WINDOW)
        )
        assertFalse(
            "MANAGE_OWN_CALLS must remain absent on API 30",
            requested.contains(Manifest.permission.MANAGE_OWN_CALLS)
        )
    }

    @Test
    fun `no self-managed ConnectionService is declared while default-dialer InCallService and P0 restrictions remain intact`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        // Verify no ConnectionService in source manifest
        val manifestText = resolveSourceManifestFile().readText()
        assertFalse(
            "Manifest must not declare a self-managed ConnectionService",
            manifestText.contains("android.telecom.ConnectionService") ||
                manifestText.contains("BIND_TELECOM_CONNECTION_SERVICE")
        )

        // Verify P0 security component restrictions remain unchanged
        val receiverInfo = pm.getReceiverInfo(
            ComponentName(context, CallActionReceiver::class.java),
            PackageManager.GET_META_DATA
        )
        assertFalse("CallActionReceiver must remain android:exported=\"false\"", receiverInfo.exported)

        val inCallActivityInfo = pm.getActivityInfo(
            ComponentName(context, InCallActivity::class.java),
            PackageManager.GET_META_DATA
        )
        assertFalse("InCallActivity must remain android:exported=\"false\"", inCallActivityInfo.exported)

        val serviceInfo = pm.getServiceInfo(
            ComponentName(context, ColorInCallService::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue("ColorInCallService must remain exported for Android Telecom", serviceInfo.exported)
        assertEquals(
            "ColorInCallService must remain protected by BIND_INCALL_SERVICE",
            Manifest.permission.BIND_INCALL_SERVICE,
            serviceInfo.permission
        )
    }

    @Test
    @Config(sdk = [24])
    @Suppress("DEPRECATION")
    fun `bluetooth routing on Android 7 API 24 remains intact with scoped BLUETOOTH permission`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val router = CallAudioEndpointRouter(
            onStateChanged = {},
            onRoutingError = {}
        )
        val audioState = CallAudioState(
            false,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        )

        router.onCallAudioStateChanged(context, audioState, null)
        val snap = router.getSnapshot()

        assertEquals(CallAudioEndpointType.BLUETOOTH, snap.activeEndpoint.type)
        assertTrue(snap.isBluetoothActive)
        assertTrue(snap.isBluetoothAvailable)
    }

    @Test
    @Config(sdk = [30])
    @Suppress("DEPRECATION")
    fun `bluetooth routing on Android 11 API 30 remains intact with maxSdkVersion 30 BLUETOOTH permission`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val router = CallAudioEndpointRouter(
            onStateChanged = {},
            onRoutingError = {}
        )
        val audioState = CallAudioState(
            false,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        )

        router.onCallAudioStateChanged(context, audioState, null)
        val snap = router.getSnapshot()

        assertEquals(CallAudioEndpointType.BLUETOOTH, snap.activeEndpoint.type)
        assertTrue(snap.isBluetoothActive)
        assertTrue(snap.isBluetoothAvailable)
    }

    @Test
    @Config(sdk = [34])
    @Suppress("DEPRECATION")
    fun `bluetooth routing on Android 14 API 34 handles BLUETOOTH_CONNECT state safely without crash`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val router = CallAudioEndpointRouter(
            onStateChanged = {},
            onRoutingError = {}
        )
        val audioState = CallAudioState(
            false,
            CallAudioState.ROUTE_BLUETOOTH,
            CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        )

        router.onCallAudioStateChanged(context, audioState, null)
        val snap = router.getSnapshot()

        assertNotNull(snap.activeEndpoint)
        assertEquals(CallAudioEndpointType.BLUETOOTH, snap.activeEndpoint.type)
        assertTrue(snap.isBluetoothActive)
        assertTrue(snap.isBluetoothAvailable)
    }

    @Test
    fun `disabled Smart Island overlay controller fails safely without SYSTEM_ALERT_WINDOW permission`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = SmartIslandOverlayWindowController(context)

        // Must never throw SecurityException or WindowManager.BadTokenException
        CallSmartIslandManager.refreshOverlayPermissionState(context)
        controller.syncOverlayVisibility(false)
        controller.detachOverlay()

        assertFalse(
            "Cross-app Smart Island overlay must remain detached when disabled",
            CallSmartIslandManager.uiState.value.isSystemOverlayShowing
        )
    }
}
