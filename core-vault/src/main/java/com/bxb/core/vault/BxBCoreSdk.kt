package com.bxb.core.vault

import android.content.Context
import com.bxb.core.crypto.BiometricAuthHelper
import com.bxb.core.crypto.CardsPinManager
import com.bxb.core.crypto.DeviceSecurityScanner
import com.bxb.core.crypto.KeystoreHardwareSecretProvider
import com.bxb.core.crypto.KeystoreManager
import com.bxb.core.crypto.SecureClipboardHelper
import com.bxb.core.crypto.TinkPreferencesStore
import com.bxb.core.crypto.VaultSecurityRepository

/**
 * Documented public API entry point for third parties licensing BxB Core (AAR bundle).
 */
class BxBCoreSdk(context: Context) {
    private val appContext = context.applicationContext
    val keystoreManager = KeystoreManager(appContext)
    val biometricAuthHelper = BiometricAuthHelper(appContext)
    val preferencesStore = TinkPreferencesStore(appContext)
    val hwSecretProvider = KeystoreHardwareSecretProvider(keystoreManager, preferencesStore)
    val securityRepository = VaultSecurityRepository(
        context = appContext,
        keystoreManager = keystoreManager,
        preferencesStore = preferencesStore,
        hwSecretProvider = hwSecretProvider
    )
    val cardsPinManager = CardsPinManager(
        metadataStore = preferencesStore,
        hwSecretProvider = hwSecretProvider,
        bootCountProvider = { securityRepository.currentBootCount() }
    )
    val vaultRepository = VaultRepository(appContext)
    val binIndexManager = BinIndexManager(appContext)
    val securityScanner = DeviceSecurityScanner(appContext)
    val clipboardHelper = SecureClipboardHelper(appContext)

    companion object {
        const val CORE_API_VERSION = "2.0.0"

        fun loadNativeSqlCipher(): Boolean {
            return runCatching {
                System.loadLibrary("sqlcipher")
                true
            }.getOrDefault(false)
        }
    }
}
