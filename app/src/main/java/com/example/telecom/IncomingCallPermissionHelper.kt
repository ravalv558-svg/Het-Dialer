package com.example.telecom

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot of Android incoming-call notification and Android 14+ full-screen intent
 * permission/availability states for HET Dialer.
 */
data class IncomingCallPermissionStatus(
    val hasPostNotificationsPermission: Boolean = true,
    val areNotificationsEnabled: Boolean = true,
    val isIncomingCallChannelBlocked: Boolean = false,
    val canUseFullScreenIntent: Boolean = true
) {
    val canPostIncomingCallNotifications: Boolean
        get() = hasPostNotificationsPermission && areNotificationsEnabled && !isIncomingCallChannelBlocked

    val requiresNotificationRecovery: Boolean
        get() = !canPostIncomingCallNotifications

    val requiresFullScreenIntentRecovery: Boolean
        get() = canPostIncomingCallNotifications && !canUseFullScreenIntent

    val hasFullIncomingCallReliability: Boolean
        get() = canPostIncomingCallNotifications && canUseFullScreenIntent
}

/**
 * Evaluates Android 13+ notification permissions, app/channel notification state, and
 * Android 14+ `USE_FULL_SCREEN_INTENT` access, and provides safe, strictly user-initiated
 * recovery intents to system Settings screens.
 */
object IncomingCallPermissionHelper {

    private val _lastObservedStatus = MutableStateFlow(IncomingCallPermissionStatus())
    val lastObservedStatus: StateFlow<IncomingCallPermissionStatus> = _lastObservedStatus.asStateFlow()

    fun hasPostNotificationsPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return try {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun areAppNotificationsEnabled(context: Context): Boolean {
        return try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Throwable) {
            true
        }
    }

    fun isIncomingCallChannelBlocked(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            val baseChannel = nm.getNotificationChannel(ColorInCallService.CHANNEL_INCOMING_CALL_ID)
            if (baseChannel != null && baseChannel.importance == NotificationManager.IMPORTANCE_NONE) {
                return true
            }
            val activeChannelId = CallSettingsController.resolveActiveIncomingCallChannelId(context)
            if (activeChannelId != ColorInCallService.CHANNEL_INCOMING_CALL_ID) {
                val activeChannel = nm.getNotificationChannel(activeChannelId)
                if (activeChannel != null && activeChannel.importance == NotificationManager.IMPORTANCE_NONE) {
                    return true
                }
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Checks whether the app is permitted to send full-screen incoming-call intents:
     * - API 34+ (Android 14+): delegates to [NotificationManager.canUseFullScreenIntent].
     * - API 24–33: returns `true` (install-time permission).
     */
    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            nm.canUseFullScreenIntent()
        } catch (_: Throwable) {
            false
        }
    }

    fun evaluate(context: Context): IncomingCallPermissionStatus {
        val status = IncomingCallPermissionStatus(
            hasPostNotificationsPermission = hasPostNotificationsPermission(context),
            areNotificationsEnabled = areAppNotificationsEnabled(context),
            isIncomingCallChannelBlocked = isIncomingCallChannelBlocked(context),
            canUseFullScreenIntent = canUseFullScreenIntent(context)
        )
        _lastObservedStatus.value = status
        return status
    }

    fun notificationDisabledRecoveryMessage(status: IncomingCallPermissionStatus): String {
        return when {
            !status.hasPostNotificationsPermission ->
                "Notifications permission is denied. Reliable incoming-call notification presentation cannot be guaranteed until notifications are allowed."
            status.isIncomingCallChannelBlocked ->
                "The Incoming Calls notification channel is blocked. Reliable incoming-call alerts cannot be guaranteed until it is re-enabled in Notification Settings."
            else ->
                "App notifications are turned off. Reliable incoming-call notification presentation cannot be guaranteed until notifications are enabled in Settings."
        }
    }

    fun fullScreenIntentDeniedRecoveryMessage(): String {
        return "Full-screen incoming call permission is off. Locked-screen incoming calls may only appear as a notification until you enable Full-screen notifications in Settings."
    }

    /**
     * Builds the best supported user-initiated Intent to open App Notification Settings.
     */
    fun buildAppNotificationSettingsIntent(context: Context): Intent {
        val notificationIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            null
        }

        if (notificationIntent != null && isResolvable(context, notificationIntent)) {
            return notificationIntent
        }

        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Builds a user-initiated Intent to Android 14+'s `ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`
     * settings screen when supported by the device, falling back cleanly to App Notification
     * Settings if the OEM/device does not expose the dedicated activity.
     */
    fun buildFullScreenIntentSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val manageFsiIntent = Intent(
                Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Uri.fromParts("package", context.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (isResolvable(context, manageFsiIntent)) {
                return manageFsiIntent
            }
        }

        val fallback = buildAppNotificationSettingsIntent(context)
        return if (isResolvable(context, fallback)) fallback else null
    }

    /**
     * Launches App Notification Settings strictly from an explicit user action.
     * Never crashes on unsupported devices; returns `true` only if an activity was launched.
     */
    fun openAppNotificationSettings(context: Context): Boolean {
        return try {
            val intent = buildAppNotificationSettingsIntent(context)
            if (!isResolvable(context, intent)) return false
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Launches Android 14+ Full-Screen Intent Settings (or supported notification settings fallback)
     * strictly from an explicit user action. Never crashes on unsupported devices.
     */
    fun openFullScreenIntentSettings(context: Context): Boolean {
        return try {
            val intent = buildFullScreenIntentSettingsIntent(context) ?: return false
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return try {
            intent.resolveActivity(context.packageManager) != null
        } catch (_: Throwable) {
            false
        }
    }
}
