package com.bxb.core.crypto

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

private val Context.bxbKeepPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "bxb_keep_secure_prefs")

@Serializable
enum class AuthSecurityMode {
    /** Strict mode: 6-digit PIN AND Class 3 Biometric CryptoObject required. */
    MAXIMUM,
    /** Fast mode (default): 6-digit PIN OR Class 3 Biometric unlocks VMK. */
    STANDARD
}

@Serializable
enum class AutoLockTimeout(val durationMs: Long, val label: String) {
    IMMEDIATE(0L, "Immediate"),
    SECONDS_15(15_000L, "15 seconds"),
    MINUTE_1(60_000L, "1 minute"),
    MINUTES_5(300_000L, "5 minutes")
}

@Serializable
enum class StillThemeMode(val label: String) {
    SYSTEM("Archival Paper"),
    LIGHT("Archival Paper"),
    DARK("Archival Paper")
}

@Serializable
data class VaultSecurityMetadata(
    val schemaVersion: Int = 3,
    val isOnboarded: Boolean = false,
    val authSecurityMode: AuthSecurityMode = AuthSecurityMode.STANDARD,
    val argon2Params: Argon2Params = Argon2Params(memoryKib = 65_536, iterations = 3, parallelism = 1),
    // Hardware-bound secret S_hw sealed under non-exportable Keystore key (A17)
    val hwSecretIvB64: String? = null,
    val hwSecretCipherB64: String? = null,
    // Slot P: 6-digit Login PIN verifier + HKDF(Argon2id(PIN) || S_hw) wrapped VMK
    val pinVerifierHash: String? = null,
    val pinSaltB64: String? = null,
    val pinSlotIvB64: String? = null,
    val pinSlotCipherB64: String? = null,
    val pinCompositeSaltB64: String? = null,
    // Legacy v1/v2 slots retained strictly for one-time migration to v3 PIN+Biometric slots
    val gate1PinHash: String? = null,
    val gate2SaltB64: String? = null,
    val gate2SlotIvB64: String? = null,
    val gate2SlotCipherB64: String? = null,
    val compositeSaltB64: String? = null,
    // Slot B: Class 3 Hardware Biometric CryptoObject slot
    val biometricEnabled: Boolean = false,
    val biometricSlotIvB64: String? = null,
    val biometricSlotCipherB64: String? = null,
    val biometricInvalidated: Boolean = false,
    // Slot R: 20-char offline Recovery Code slot
    val recoverySaltB64: String? = null,
    val recoverySlotIvB64: String? = null,
    val recoverySlotCipherB64: String? = null,
    // Dedicated 6-digit Cards-Only Section PIN Gate (K_cards with S_hw + VMK, must differ from login PIN)
    val cardsPinHash: String? = null,
    val cardsPinSaltB64: String? = null,
    val cardsKeySlotIvB64: String? = null,
    val cardsKeySlotCipherB64: String? = null,
    val cardsKeyFormatVersion: Int = 2,
    val cardsPinFailedAttempts: Int = 0,
    val cardsPinLockoutAnchorMs: Long = 0L,
    val cardsPinLockoutDurationMs: Long = 0L,
    val cardsPinLockoutBootCount: Int = 0,
    // Decoy Vault & Protection Settings
    val ghostEnabled: Boolean = false,
    val ghostPinHash: String? = null,
    val ghostDbSaltB64: String? = null,
    val ghostDbSlotIvB64: String? = null,
    val ghostDbSlotCipherB64: String? = null,
    val ghostUsesHwSecret: Boolean = false,
    val stillThemeMode: StillThemeMode = StillThemeMode.LIGHT,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.IMMEDIATE,
    val lockOnScreenOff: Boolean = true,
    val optionalShimmerEnabled: Boolean = false,
    val intruderPhotoEnabled: Boolean = false,
    val isProUnlocked: Boolean = false,
    val selfDestructEnabled: Boolean = false,
    val sensorShieldEnabled: Boolean = true,
    val remindersEnabled: Boolean = false,
    val lastBackupEpochMs: Long = 0L,
    val lastBackupReminderDismissedMs: Long = 0L,
    val failedAttempts: Int = 0,
    val lockoutAnchorElapsedMs: Long = 0L,
    val lockoutDurationMs: Long = 0L,
    val lockoutBootCount: Int = 0
)

sealed class MetadataLoadResult {
    data object Empty : MetadataLoadResult()
    data class Loaded(val metadata: VaultSecurityMetadata) : MetadataLoadResult()
    data class Corrupted(val cause: Throwable) : MetadataLoadResult()
}

interface SecurityMetadataStore {
    suspend fun loadMetadataResult(): MetadataLoadResult
    suspend fun loadMetadata(): VaultSecurityMetadata
    suspend fun saveMetadata(metadata: VaultSecurityMetadata)
    suspend fun updateMetadata(transform: (VaultSecurityMetadata) -> VaultSecurityMetadata): VaultSecurityMetadata
    suspend fun wipeAll()
}

/**
 * Encrypted preferences host backed by Jetpack DataStore + Google Tink Keystore AEAD.
 */
class TinkPreferencesStore(private val context: Context) : SecurityMetadataStore {

    companion object {
        private const val TINK_KEYSET_NAME = "bxb_keep_keyset_v1"
        private const val TINK_PREF_FILE = "bxb_tink_keyset_prefs"
        private const val MASTER_KEY_URI = "android-keystore://bxb_tink_master_key_v1"
        private val AAD = "bxb_keep_metadata_v1".toByteArray(Charsets.UTF_8)
        private val KEY_ENCRYPTED_METADATA = stringPreferencesKey("encrypted_security_metadata_v1")
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context.applicationContext, TINK_KEYSET_NAME, TINK_PREF_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override suspend fun loadMetadataResult(): MetadataLoadResult {
        val prefs = context.bxbKeepPrefsStore.data.first()
        val encoded = prefs[KEY_ENCRYPTED_METADATA] ?: return MetadataLoadResult.Empty
        return try {
            val cipherBytes = Base64.getDecoder().decode(encoded)
            val plainJson = aead.decrypt(cipherBytes, AAD).toString(Charsets.UTF_8)
            val parsed = json.decodeFromString<VaultSecurityMetadata>(plainJson)
            MetadataLoadResult.Loaded(parsed)
        } catch (t: Throwable) {
            MetadataLoadResult.Corrupted(t)
        }
    }

    override suspend fun loadMetadata(): VaultSecurityMetadata {
        return when (val res = loadMetadataResult()) {
            MetadataLoadResult.Empty -> VaultSecurityMetadata()
            is MetadataLoadResult.Loaded -> res.metadata
            is MetadataLoadResult.Corrupted -> VaultSecurityMetadata()
        }
    }

    override suspend fun saveMetadata(metadata: VaultSecurityMetadata) {
        val plainBytes = json.encodeToString(metadata).toByteArray(Charsets.UTF_8)
        val cipherBytes = aead.encrypt(plainBytes, AAD)
        val encoded = Base64.getEncoder().encodeToString(cipherBytes)
        context.bxbKeepPrefsStore.edit { prefs ->
            prefs[KEY_ENCRYPTED_METADATA] = encoded
        }
    }

    override suspend fun updateMetadata(transform: (VaultSecurityMetadata) -> VaultSecurityMetadata): VaultSecurityMetadata {
        val current = loadMetadata()
        val updated = transform(current)
        saveMetadata(updated)
        return updated
    }

    override suspend fun wipeAll() {
        context.bxbKeepPrefsStore.edit { it.clear() }
        context.getSharedPreferences(TINK_PREF_FILE, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
