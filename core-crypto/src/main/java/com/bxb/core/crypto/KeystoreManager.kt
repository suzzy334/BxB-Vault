package com.bxb.core.crypto

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Abstraction for the device hardware secret S_hw (32 bytes wrapped under a non-exportable
 * Keystore key so an extracted database cannot be brute-forced offline off-device).
 */
interface HardwareSecretProvider {
    suspend fun getOrCreateSecret(): ByteArray
    suspend fun unwrapExistingSecret(): ByteArray?
    suspend fun clearSecret()
}

/**
 * Hardware-backed Android Keystore manager (TEE / StrongBox).
 *
 * - Biometric slot key (`BIOMETRIC_KEY_ALIAS`): `BIOMETRIC_STRONG`, requires fresh auth per use,
 *   and enforces `setInvalidatedByBiometricEnrollment(true)` so newly added fingerprints cannot
 *   silently unlock the hardware slot.
 * - Device hardware secret key (`DEVICE_HW_KEY_ALIAS`): non-exportable AES-256-GCM key with
 *   `setUnlockedDeviceRequired(true)` (API 28+) and StrongBox when available, protecting `S_hw`
 *   without invalidating Slot P or `K_cards` when biometrics change.
 */
class KeystoreManager(private val context: Context?) {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val BIOMETRIC_KEY_ALIAS = "bxb_sigil_biometric_slot_v1"
        private const val DEVICE_HW_KEY_ALIAS = "bxb_hw_device_secret_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private val HW_SECRET_AAD = "bxb.hw.secret.v3".toByteArray(Charsets.UTF_8)
    }

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    fun hasStrongBoxSupport(): Boolean {
        val ctx = context ?: return false
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    }

    fun hasBiometricKey(): Boolean = runCatching {
        keyStore.containsAlias(BIOMETRIC_KEY_ALIAS)
    }.getOrDefault(false)

    fun ensureBiometricKeyExists(): SecretKey =
        getExistingKey(BIOMETRIC_KEY_ALIAS) ?: generateAesKey(BIOMETRIC_KEY_ALIAS) {
            setUserAuthenticationRequired(true)
            setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            }
        }

    fun regenerateBiometricKey(): SecretKey {
        deleteEntry(BIOMETRIC_KEY_ALIAS)
        return ensureBiometricKeyExists()
    }

    fun deleteBiometricKey() = deleteEntry(BIOMETRIC_KEY_ALIAS)

    fun ensureDeviceHwKeyExists(): SecretKey =
        getExistingKey(DEVICE_HW_KEY_ALIAS) ?: generateAesKey(DEVICE_HW_KEY_ALIAS) {
            setUserAuthenticationRequired(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                setUnlockedDeviceRequired(true)
            }
        }

    fun deleteDeviceHwKey() = deleteEntry(DEVICE_HW_KEY_ALIAS)

    fun sealDeviceHwSecret(plainSecret: ByteArray): SealedBox {
        val key = ensureDeviceHwKeyExists()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(HW_SECRET_AAD)
        val encrypted = cipher.doFinal(plainSecret)
        return SealedBox(cipher.iv, encrypted)
    }

    fun unwrapDeviceHwSecret(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val key = getExistingKey(DEVICE_HW_KEY_ALIAS)
            ?: throw IllegalStateException("Hardware key missing from AndroidKeyStore.")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(HW_SECRET_AAD)
        return cipher.doFinal(ciphertext)
    }

    @Throws(KeyPermanentlyInvalidatedException::class)
    fun getBiometricEncryptCipher(): Cipher {
        val key = ensureBiometricKeyExists()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher
    }

    @Throws(KeyPermanentlyInvalidatedException::class)
    fun getBiometricDecryptCipher(iv: ByteArray): Cipher {
        val key = ensureBiometricKeyExists()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher
    }

    private fun getExistingKey(alias: String): SecretKey? =
        keyStore.getKey(alias, null) as? SecretKey

    private fun deleteEntry(alias: String) {
        if (context == null) return
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }

    private fun generateAesKey(
        alias: String,
        configure: KeyGenParameterSpec.Builder.() -> Unit
    ): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        fun buildSpec(useStrongBox: Boolean): KeyGenParameterSpec {
            val builder = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
            builder.configure()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && useStrongBox) {
                builder.setIsStrongBoxBacked(true)
            }
            return builder.build()
        }

        if (hasStrongBoxSupport()) {
            try {
                keyGenerator.init(buildSpec(useStrongBox = true))
                return keyGenerator.generateKey()
            } catch (_: Exception) {
                // Fall back to hardware TEE if StrongBox key generation is unsupported/full
            }
        }
        keyGenerator.init(buildSpec(useStrongBox = false))
        return keyGenerator.generateKey()
    }
}

/**
 * Persists the Keystore-wrapped 256-bit `S_hw` secret inside encrypted preferences.
 */
class KeystoreHardwareSecretProvider(
    private val keystoreManager: KeystoreManager,
    private val metadataStore: SecurityMetadataStore
) : HardwareSecretProvider {

    fun sealNewSecret(): SealedHardwareSecret {
        val raw = AesGcmCipher.generateRandomKey256()
        val sealed = keystoreManager.sealDeviceHwSecret(raw)
        val enc = Base64.getEncoder()
        return SealedHardwareSecret(
            plainSecret = raw,
            ivB64 = enc.encodeToString(sealed.iv),
            cipherB64 = enc.encodeToString(sealed.ciphertext)
        )
    }

    override suspend fun getOrCreateSecret(): ByteArray {
        unwrapExistingSecret()?.let { return it }
        val fresh = sealNewSecret()
        metadataStore.updateMetadata {
            it.copy(
                hwSecretIvB64 = fresh.ivB64,
                hwSecretCipherB64 = fresh.cipherB64
            )
        }
        return fresh.plainSecret
    }

    override suspend fun unwrapExistingSecret(): ByteArray? {
        val meta = metadataStore.loadMetadata()
        val ivB64 = meta.hwSecretIvB64 ?: return null
        val cipherB64 = meta.hwSecretCipherB64 ?: return null
        return runCatching {
            val dec = Base64.getDecoder()
            keystoreManager.unwrapDeviceHwSecret(dec.decode(ivB64), dec.decode(cipherB64))
        }.getOrNull()
    }

    override suspend fun clearSecret() {
        keystoreManager.deleteDeviceHwKey()
        metadataStore.updateMetadata {
            it.copy(hwSecretIvB64 = null, hwSecretCipherB64 = null)
        }
    }
}

data class SealedHardwareSecret(
    val plainSecret: ByteArray,
    val ivB64: String,
    val cipherB64: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SealedHardwareSecret) return false
        return plainSecret.contentEquals(other.plainSecret) &&
            ivB64 == other.ivB64 &&
            cipherB64 == other.cipherB64
    }

    override fun hashCode(): Int =
        31 * plainSecret.contentHashCode() + ivB64.hashCode() + cipherB64.hashCode()
}
