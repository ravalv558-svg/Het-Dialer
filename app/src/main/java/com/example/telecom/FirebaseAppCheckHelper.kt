package com.example.telecom

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Configures Firebase App Check for Firebase AI Logic (`Firebase.ai`):
 * - **Debug builds (`BuildConfig.DEBUG == true`):** Delegates strictly to the debug-only
 *   [AppCheckDebugInstaller] (`src/debug`), which uses `DebugAppCheckProviderFactory`.
 * - **Release builds (`BuildConfig.DEBUG == false`):** Never reads external debug-token extras,
 *   purges any legacy persisted `app_check` debug token, never installs a debug provider, and
 *   installs [RecaptchaAppCheckProviderFactory] using `R.string.recaptcha_site_key`.
 *
 * Guarded with an [AtomicBoolean] and defensive error handling so calling it from both
 * [com.example.MainActivity] and [InCallActivity] is idempotent and safe in unit tests.
 */
object FirebaseAppCheckHelper {
    private const val TAG = "FirebaseAppCheckHelper"
    internal const val LEGACY_APP_CHECK_PREFS = "app_check"
    internal const val LEGACY_DEBUG_TOKEN_KEY = "debug_token"
    internal const val LEGACY_DEBUG_TOKEN_EXTRA = "app_check_debug_token"
    internal const val OFFICIAL_DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
    private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

    enum class ConfiguredProviderMode {
        NONE,
        DEBUG,
        RECAPTCHA_PRODUCTION
    }

    private val isConfigured = AtomicBoolean(false)

    @Volatile
    var lastConfiguredMode: ConfiguredProviderMode = ConfiguredProviderMode.NONE
        private set

    fun configureAppCheck(context: Context, intent: Intent?) {
        configureAppCheckInternal(
            context = context,
            intent = intent,
            isDebugBuild = BuildConfig.DEBUG
        )
    }

    internal fun configureAppCheckInternal(
        context: Context,
        intent: Intent?,
        isDebugBuild: Boolean = BuildConfig.DEBUG,
        initializeFirebase: (Context) -> Unit = { appCtx ->
            if (FirebaseApp.getApps(appCtx).isEmpty()) {
                FirebaseApp.initializeApp(appCtx)
            }
        },
        installDebugProvider: (Context, Intent?) -> Boolean = { appCtx, launchIntent ->
            AppCheckDebugInstaller.installDebugProviderIfAllowed(appCtx, launchIntent)
        },
        installProductionRecaptchaProvider: (Context, String) -> Unit = { _, siteKey ->
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
        }
    ): ConfiguredProviderMode {
        val appContext = context.applicationContext ?: context

        // In release builds, unconditionally purge any legacy persisted debug-token state
        // and never read debug token extras from external intents.
        if (!isDebugBuild) {
            clearLegacyPersistedDebugToken(appContext)
        }

        if (!isConfigured.compareAndSet(false, true)) {
            return lastConfiguredMode
        }

        return try {
            initializeFirebase(appContext)

            if (isDebugBuild && BuildConfig.DEBUG) {
                val installedDebug = installDebugProvider(appContext, intent)
                if (installedDebug) {
                    lastConfiguredMode = ConfiguredProviderMode.DEBUG
                    return lastConfiguredMode
                }
            }

            val siteKey = resolveRecaptchaSiteKey(appContext)
            if (!siteKey.isNullOrBlank()) {
                installProductionRecaptchaProvider(appContext, siteKey)
                lastConfiguredMode = ConfiguredProviderMode.RECAPTCHA_PRODUCTION
            } else {
                Log.e(TAG, "recaptcha_site_key string resource is missing or blank.")
                lastConfiguredMode = ConfiguredProviderMode.NONE
            }
            lastConfiguredMode
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase / AppCheck initialization skipped or unavailable in current environment: ${t.message}")
            lastConfiguredMode = ConfiguredProviderMode.NONE
            lastConfiguredMode
        }
    }

    internal fun clearLegacyPersistedDebugToken(context: Context) {
        try {
            val prefs = context.getSharedPreferences(LEGACY_APP_CHECK_PREFS, Context.MODE_PRIVATE)
            if (prefs.contains(LEGACY_DEBUG_TOKEN_KEY)) {
                prefs.edit().remove(LEGACY_DEBUG_TOKEN_KEY).apply()
            }
        } catch (_: Throwable) {
        }
    }

    private fun resolveRecaptchaSiteKey(context: Context): String? {
        return try {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                context.getString(resId).trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    internal fun resetForTesting() {
        isConfigured.set(false)
        lastConfiguredMode = ConfiguredProviderMode.NONE
    }
}
