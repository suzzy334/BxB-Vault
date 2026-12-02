package com.bxb.blackbox.security

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StrictMode
import android.view.Window
import android.view.WindowManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Debug-only override of FLAG_SECURE enabling adb screenshots/screenrecord and emulator UI tests.
 * Excluded from release builds via Android debug/release source sets.
 */
object DebugSecureWindowOverride {
    const val EXTRA_ALLOW_CAPTURE = "bxb_debug_allow_capture"
    private const val MARKER_FILE = ".bxb_debug_allow_capture"

    fun isBypassActive(context: Context, intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(EXTRA_ALLOW_CAPTURE, false) == true) return true
        return false
    }

    fun hasMarkerFile(context: Context): Boolean =
        File(context.noBackupFilesDir, MARKER_FILE).exists()
}

object WindowSecurityConfigurator {
    fun apply(context: Context, window: Window, intent: Intent?) {
        if (DebugSecureWindowOverride.isBypassActive(context, intent)) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                if (DebugSecureWindowOverride.hasMarkerFile(appCtx)) {
                    withContext(Dispatchers.Main) {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                window.setHideOverlayWindows(true)
            } catch (_: SecurityException) {
                window.decorView.filterTouchesWhenObscured = true
            }
        }
    }
}

object RuntimePolicyInitializer {
    fun initialize() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectAll()
                .penaltyLog()
                .build()
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedRegistrationObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build()
        )
    }
}
