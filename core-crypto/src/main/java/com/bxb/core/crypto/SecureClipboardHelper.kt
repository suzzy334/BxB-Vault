package com.bxb.core.crypto

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clipboard protector that marks copied values with Android's sensitive flag (API 33+)
 * and automatically clears the primary clipboard after [autoWipeSeconds].
 */
class SecureClipboardHelper(context: Context) {

    private val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wipeJob: Job? = null

    fun copySensitive(
        label: String,
        secret: String,
        // v4 spec: default clipboard auto-wipe is 15 seconds.
        // Note: IME_FLAG_NO_PERSONALIZED_LEARNING should be set on any EditText
        // that accepts sensitive input to prevent keyboard learning.
        autoWipeSeconds: Long = 15L,
        onWiped: (() -> Unit)? = null
    ) {
        val clip = ClipData.newPlainText(label, secret).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)

        wipeJob?.cancel()
        wipeJob = scope.launch {
            delay(autoWipeSeconds * 1000L)
            wipeNow()
            onWiped?.invoke()
        }
    }

    fun wipeNow() {
        wipeJob?.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }
}
