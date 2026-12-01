package com.bxb.core.crypto

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import java.io.File

data class DeviceTamperReport(
    val isRooted: Boolean,
    val isEmulator: Boolean,
    val isDebuggerAttached: Boolean,
    val hasInternetPermissionInManifest: Boolean,
    val isFridaSuspected: Boolean
) {
    val hasAnyRisk: Boolean
        get() = isRooted || isDebuggerAttached || isFridaSuspected || hasInternetPermissionInManifest
}

/**
 * Local-only integrity posture check surfaced as a transparent user status warning
 * (does not hard-block app execution).
 */
class DeviceSecurityScanner(private val context: Context) {

    fun scan(): DeviceTamperReport {
        val suPaths = listOf(
            "/system/app/Superuser.apk",
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su",
            "/data/adb/magisk"
        )
        val hasSu = suPaths.any { File(it).exists() }
        val testKeys = Build.TAGS?.contains("test-keys") == true

        val isEmulator = Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.startsWith("unknown") ||
            Build.MODEL.contains("google_sdk") ||
            Build.MODEL.contains("Emulator") ||
            Build.MODEL.contains("Android SDK built for x86") ||
            Build.HARDWARE.contains("goldfish") ||
            Build.HARDWARE.contains("ranchu")

        val debugger = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
        val fridaSuspected = runCatching {
            File("/proc/self/maps").bufferedReader().useLines { lines ->
                lines.any { it.contains("frida", ignoreCase = true) || it.contains("gadget", ignoreCase = true) }
            }
        }.getOrDefault(false)

        val hasInternetPermission = runCatching {
            val info = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_PERMISSIONS
            )
            info.requestedPermissions?.contains(android.Manifest.permission.INTERNET) == true
        }.getOrDefault(false)

        return DeviceTamperReport(
            isRooted = hasSu || testKeys,
            isEmulator = isEmulator,
            isDebuggerAttached = debugger,
            hasInternetPermissionInManifest = hasInternetPermission,
            isFridaSuspected = fridaSuspected
        )
    }
}
