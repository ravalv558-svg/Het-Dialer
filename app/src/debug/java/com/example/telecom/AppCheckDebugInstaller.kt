package com.example.telecom

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug-variant-only Firebase App Check installer.
 * Compiled exclusively into `debug` builds via `src/debug` and `debugImplementation`.
 * Uses the official Firebase App Check debug SharedPreferences store with synchronous `.commit()`
 * (no Java reflection) and only executes when [BuildConfig.DEBUG] is true.
 */
internal object AppCheckDebugInstaller {
    private const val TAG = "AppCheckDebugInstaller"
    private const val OFFICIAL_DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
    private const val LEGACY_DEBUG_TOKEN_EXTRA = "app_check_debug_token"
    private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
    private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

    fun installDebugProviderIfAllowed(context: Context, intent: Intent?): Boolean {
        if (!BuildConfig.DEBUG) return false

        val appContext = context.applicationContext
        val debugToken = intent?.getStringExtra(OFFICIAL_DEBUG_TOKEN_EXTRA)
            ?.takeIf { it.isNotBlank() }
            ?: intent?.getStringExtra(LEGACY_DEBUG_TOKEN_EXTRA)
                ?.takeIf { it.isNotBlank() }

        return try {
            if (!debugToken.isNullOrBlank()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val debugStorePrefs = appContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit ensures DebugAppCheckProviderFactory reads the token immediately.
                debugStorePrefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install DebugAppCheckProviderFactory in debug build", t)
            false
        }
    }
}
