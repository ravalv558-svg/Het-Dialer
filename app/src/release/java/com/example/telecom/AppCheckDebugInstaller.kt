package com.example.telecom

import android.content.Context
import android.content.Intent

/**
 * Release-variant stub for Firebase App Check debug installation.
 * Release builds never include `firebase-appcheck-debug`, never read debug token extras,
 * and never install `DebugAppCheckProviderFactory`.
 */
internal object AppCheckDebugInstaller {
    fun installDebugProviderIfAllowed(context: Context, intent: Intent?): Boolean = false
}
