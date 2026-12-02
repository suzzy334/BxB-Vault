package com.bxb.blackbox.security

import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.Window
import android.view.WindowManager

object WindowSecurityConfigurator {
    fun apply(@Suppress("UNUSED_PARAMETER") context: Context, window: Window, @Suppress("UNUSED_PARAMETER") intent: Intent?) {
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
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
    fun initialize() = Unit
}
