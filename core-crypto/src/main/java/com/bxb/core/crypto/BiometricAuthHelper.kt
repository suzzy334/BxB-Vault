package com.bxb.core.crypto

import android.content.Context
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher

sealed class BiometricHardwareStatus {
    data object Ready : BiometricHardwareStatus()
    data object NoneEnrolled : BiometricHardwareStatus()
    data object Unavailable : BiometricHardwareStatus()
}

/**
 * Class 3 (BIOMETRIC_STRONG) biometric helper strictly paired with CryptoObject ciphers.
 */
class BiometricAuthHelper(private val context: Context) {

    fun checkStrongBiometricStatus(): BiometricHardwareStatus {
        val manager = BiometricManager.from(context)
        return when (manager.canAuthenticate(BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricHardwareStatus.Ready
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricHardwareStatus.NoneEnrolled
            else -> BiometricHardwareStatus.Unavailable
        }
    }

    fun authenticateWithCrypto(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        cipher: Cipher,
        onSuccess: (Cipher) -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val unlockedCipher = result.cryptoObject?.cipher
                    if (unlockedCipher != null) {
                        onSuccess(unlockedCipher)
                    } else {
                        onError("Hardware crypto object unavailable after biometric verification.")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        onError("Cancelled")
                    } else {
                        onError(errString.toString())
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setConfirmationRequired(true)
            .build()

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    fun tryPrepareEncryptCipher(keystoreManager: KeystoreManager): Result<Cipher> {
        return try {
            Result.success(keystoreManager.getBiometricEncryptCipher())
        } catch (invalidated: KeyPermanentlyInvalidatedException) {
            Result.failure(invalidated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun tryPrepareDecryptCipher(keystoreManager: KeystoreManager, iv: ByteArray): Result<Cipher> {
        return try {
            Result.success(keystoreManager.getBiometricDecryptCipher(iv))
        } catch (invalidated: KeyPermanentlyInvalidatedException) {
            Result.failure(invalidated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
