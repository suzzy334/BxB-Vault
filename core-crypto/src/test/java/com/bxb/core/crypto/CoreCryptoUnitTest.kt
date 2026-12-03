package com.bxb.core.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import javax.crypto.AEADBadTagException

class CoreCryptoUnitTest {

    private val deterministicTestEngine = object : Argon2Engine {
        override fun hashEncoded(
            passwordUtf8: ByteArray,
            salt: ByteArray,
            params: Argon2Params,
            hashLenBytes: Int
        ): String {
            val digest = deriveRawKey(passwordUtf8, salt, params, hashLenBytes)
            val sHex = salt.joinToString("") { "%02x".format(it) }
            val hHex = digest.joinToString("") { "%02x".format(it) }
            return "\$argon2id\$v=19\$m=${params.memoryKib},t=${params.iterations},p=${params.parallelism}\$$sHex\$$hHex"
        }

        override fun verifyEncoded(encodedHash: String, passwordUtf8: ByteArray): Boolean {
            val parts = encodedHash.split("$")
            if (parts.size < 6) return false
            val paramPairs = parts[3].split(",").associate {
                val kv = it.split("=")
                kv[0] to (kv.getOrNull(1)?.toIntOrNull() ?: 0)
            }
            val parsedParams = Argon2Params(
                memoryKib = paramPairs["m"] ?: Argon2Params.DEFAULT_MEMORY_KIB,
                iterations = paramPairs["t"] ?: Argon2Params.DEFAULT_ITERATIONS,
                parallelism = paramPairs["p"] ?: Argon2Params.DEFAULT_PARALLELISM
            )
            val saltHex = parts[4]
            val salt = saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val expectedHex = parts[5]
            val recomputed = deriveRawKey(passwordUtf8, salt, parsedParams, 32)
            return recomputed.joinToString("") { "%02x".format(it) } == expectedHex
        }

        override fun deriveRawKey(
            passwordUtf8: ByteArray,
            salt: ByteArray,
            params: Argon2Params,
            hashLenBytes: Int
        ): ByteArray {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(passwordUtf8)
            md.update(salt)
            md.update(params.memoryKib.toString().toByteArray())
            md.update(params.iterations.toString().toByteArray())
            return md.digest().copyOf(hashLenBytes)
        }
    }

    @Test
    fun `AES-256-GCM roundtrip succeeds and rejects single-bit tampering`() {
        val key = AesGcmCipher.generateRandomKey256()
        val plaintext = "Secret seed phrase & card CVV".toByteArray(Charsets.UTF_8)
        val aad = "bxb.tier2.aad".toByteArray(Charsets.UTF_8)

        val sealed = AesGcmCipher.encrypt(key, plaintext, aad)
        val decoded = AesGcmCipher.decrypt(key, sealed.iv, sealed.ciphertext, aad)
        assertArrayEquals(plaintext, decoded)

        // Flip 1 bit in ciphertext -> must fail AEAD auth tag
        val tampered = sealed.ciphertext.copyOf()
        tampered[0] = (tampered[0].toInt() xor 0x01).toByte()
        var failed = false
        try {
            AesGcmCipher.decrypt(key, sealed.iv, tampered, aad)
        } catch (_: AEADBadTagException) {
            failed = true
        }
        assertTrue("Tampered ciphertext must fail AEAD verification", failed)

        // Wrong AAD must also fail
        var wrongAadFailed = false
        try {
            AesGcmCipher.decrypt(key, sealed.iv, sealed.ciphertext, "wrong.aad".toByteArray())
        } catch (_: AEADBadTagException) {
            wrongAadFailed = true
        }
        assertTrue(wrongAadFailed)
    }

    @Test
    fun `HKDF separates Tier 2 field keys and combines Maximum dual-factor keys`() {
        val vmk = ByteArray(32) { (it + 1).toByte() }
        val keyCvv = HkdfSha256.deriveTier2FieldKey(vmk, "item_1_cvv")
        val keyPin = HkdfSha256.deriveTier2FieldKey(vmk, "item_1_pin")
        val keySeed = HkdfSha256.deriveTier2FieldKey(vmk, "item_2_seed")

        assertFalse(keyCvv.contentEquals(keyPin))
        assertFalse(keyCvv.contentEquals(keySeed))

        val kekPw = ByteArray(32) { 0x11 }
        val hwSecret = ByteArray(32) { 0x22 }
        val compSalt = ByteArray(16) { 0x33 }
        val comp1 = HkdfSha256.combineDualFactors(kekPw, hwSecret, compSalt)
        val wrongHw = ByteArray(32) { 0x99.toByte() }
        val compWrong = HkdfSha256.combineDualFactors(kekPw, wrongHw, compSalt)
        assertFalse(comp1.contentEquals(compWrong))
    }

    @Test
    fun `BxBStreamCipher supports multi-chunk encryption, random seek, and tamper detection`() {
        val fileKey = AesGcmCipher.generateRandomKey256()
        val id16 = BxBStreamCipher.attachmentIdTo16Bytes("att-video-001")
        // 150 KB (~3 chunks at 64 KB) to exercise chunk boundaries and random-access seek
        val plain = ByteArray(150_000) { ((it * 31) and 0xFF).toByte() }

        val dir = Files.createTempDirectory("bxb_stream_test").toFile()
        try {
            val encFile = File(dir, "sample.bxba")
            val written = BxBStreamCipher.encryptStreamToFile(
                fileKey = fileKey,
                attachmentId16 = id16,
                input = ByteArrayInputStream(plain),
                destFile = encFile,
                chunkPlainSize = 65_536
            )
            assertEquals(plain.size.toLong(), written)

            // Random seek across chunk 0 -> chunk 1 boundary
            val slice = ByteArray(500)
            val got = BxBStreamCipher.readRangeFromFile(fileKey, id16, encFile, 65_300L, slice, 0, 500)
            assertEquals(500, got)
            assertArrayEquals(plain.copyOfRange(65_300, 65_800), slice)

            // Full stream decrypt check
            val out = ByteArrayOutputStream()
            BxBStreamCipher.decryptFileToStream(fileKey, id16, encFile, out)
            assertArrayEquals(plain, out.toByteArray())

            // Flip 1 byte in encrypted file chunk 1 -> must fail
            val corruptedBytes = encFile.readBytes()
            corruptedBytes[BxBStreamCipher.HEADER_SIZE_BYTES + 20] =
                (corruptedBytes[BxBStreamCipher.HEADER_SIZE_BYTES + 20].toInt() xor 0xFF).toByte()
            encFile.writeBytes(corruptedBytes)

            var tamperedFailed = false
            try {
                BxBStreamCipher.decryptFileToBytes(fileKey, id16, encFile)
            } catch (_: AEADBadTagException) {
                tamperedFailed = true
            }
            assertTrue("Tampered stream chunk must fail GCM check", tamperedFailed)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `Argon2Calibrator steps within 400 to 800 ms bounds safely`() {
        val fastCpuParams = Argon2Calibrator.calibrate { p -> p.iterations * 100L }
        assertTrue(fastCpuParams.iterations in 5..6)
        assertTrue(fastCpuParams.memoryKib >= Argon2Params.DEFAULT_MEMORY_KIB)

        val slowCpuParams = Argon2Calibrator.calibrate { p ->
            when {
                p.iterations >= 3 && p.memoryKib >= 65_536 -> 1200L
                p.iterations == 2 && p.memoryKib >= 65_536 -> 950L
                else -> 500L
            }
        }
        assertEquals(Argon2Params.MIN_MEMORY_KIB, slowCpuParams.memoryKib)
    }

    @Test
    fun `LockoutStateMachine enforces monotonic penalty across reboots and wipe threshold`() {
        var state = LockoutState(bootCount = 4)
        repeat(4) { i ->
            val res = LockoutStateMachine.recordFailure(state, 1000L + i * 100, 4, false)
            assertEquals(0L, res.lockoutSeconds)
            state = res.updatedState
        }
        // 5th failure triggers 30s lockout
        val fail5 = LockoutStateMachine.recordFailure(state, 5000L, 4, false)
        assertEquals(30L, fail5.lockoutSeconds)
        state = fail5.updatedState

        // Clock rebooted / elapsedRealtime went backwards: must retain penalty!
        val afterReboot = LockoutStateMachine.normalizeOnResume(state, 100L, currentBootCount = 5)
        assertEquals(30_000L, LockoutStateMachine.remainingLockoutMs(afterReboot, 100L, 5))

        // After 31 seconds on same boot: unlocked
        assertEquals(0L, LockoutStateMachine.remainingLockoutMs(afterReboot, 31_100L, 5))

        // 10th failure with self-destruct enabled triggers wipe
        var high = LockoutState(failedAttempts = 9, bootCount = 5)
        val fail10 = LockoutStateMachine.recordFailure(high, 40_000L, 5, selfDestructEnabled = true)
        assertTrue(fail10.shouldSelfDestructWipe)
    }

    @Test
    fun `VaultFormatV1 roundtrips armored container and rejects wrong password or corrupt bytes`() {
        val kdf = Argon2KeyDeriver(deterministicTestEngine)
        val payload = """{"version":2,"items":[{"title":"Travel Card"}]}""".toByteArray(Charsets.UTF_8)
        val params = Argon2Params(memoryKib = 65_536, iterations = 4, parallelism = 1)

        val armored = VaultFormatV1.encryptToArmoredString(
            plaintext = payload,
            passphrase = "CorrectHorse99".toCharArray(),
            params = params,
            kdf = kdf
        )
        assertTrue(armored.startsWith("BxBV1:"))

        val restored = VaultFormatV1.decryptFromArmoredString(
            armored = armored,
            passphrase = "CorrectHorse99".toCharArray(),
            kdf = kdf
        )
        assertArrayEquals(payload, restored)

        // Wrong password fails
        var wrongPwdFailed = false
        try {
            VaultFormatV1.decryptFromArmoredString(armored, "WrongPassword".toCharArray(), kdf)
        } catch (_: Exception) {
            wrongPwdFailed = true
        }
        assertTrue(wrongPwdFailed)

        // Corrupted header/salt bit flip fails AAD verification
        val raw = VaultFormatV1.encryptToBytes(payload, "CorrectHorse99".toCharArray(), params, kdf)
        val mutatedHeader = raw.copyOf()
        mutatedHeader[19] = (mutatedHeader[19].toInt() xor 0x01).toByte()
        var headerTamperFailed = false
        try {
            VaultFormatV1.decryptFromBytes(mutatedHeader, "CorrectHorse99".toCharArray(), kdf)
        } catch (_: Exception) {
            headerTamperFailed = true
        }
        assertTrue(headerTamperFailed)

        assertNotEquals(payload.decodeToString(), armored)
    }

    @Test
    fun `SensitiveBuffer zeroes byte and char arrays`() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val chars = charArrayOf('a', 'b', 'c')
        SensitiveBuffer.wipe(bytes)
        SensitiveBuffer.wipe(chars)
        assertTrue(bytes.all { it == 0.toByte() })
        assertTrue(chars.all { it == '\u0000' })
    }

    private class InMemorySecurityMetadataStore(
        var stored: VaultSecurityMetadata = VaultSecurityMetadata()
    ) : SecurityMetadataStore {
        override suspend fun loadMetadataResult(): MetadataLoadResult = MetadataLoadResult.Loaded(stored)
        override suspend fun loadMetadata(): VaultSecurityMetadata = stored
        override suspend fun saveMetadata(metadata: VaultSecurityMetadata) {
            stored = metadata
        }
        override suspend fun updateMetadata(transform: (VaultSecurityMetadata) -> VaultSecurityMetadata): VaultSecurityMetadata {
            stored = transform(stored)
            return stored
        }
        override suspend fun wipeAll() {
            stored = VaultSecurityMetadata()
        }
    }

    private class FakeHardwareSecretProvider(
        var secret: ByteArray? = ByteArray(32) { (it + 0x41).toByte() }
    ) : HardwareSecretProvider {
        override suspend fun getOrCreateSecret(): ByteArray {
            val s = secret ?: ByteArray(32) { (it + 0x41).toByte() }.also { secret = it }
            return s.copyOf()
        }

        override suspend fun unwrapExistingSecret(): ByteArray? = secret?.copyOf()

        override suspend fun clearSecret() {
            secret = null
        }
    }

    private fun testKeyGenCipherPair(): Pair<javax.crypto.SecretKey, javax.crypto.Cipher> {
        val rawKey = AesGcmCipher.generateRandomKey256()
        val keySpec = javax.crypto.spec.SecretKeySpec(rawKey, "AES")
        val enc = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        enc.init(javax.crypto.Cipher.ENCRYPT_MODE, keySpec)
        return keySpec to enc
    }

    private fun decryptCipher(key: javax.crypto.SecretKey, ivB64: String): javax.crypto.Cipher {
        val iv = java.util.Base64.getDecoder().decode(ivB64)
        return javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(javax.crypto.Cipher.DECRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv))
        }
    }

    @Test
    fun `CardsPinManager derives K_cards with S_hw, rejects 4-digit and login-matching PINs, and persists lockout`() {
        var nowMs = 1_000L
        var bootCount = 1
        val fakeStore = InMemorySecurityMetadataStore(
            VaultSecurityMetadata(
                pinVerifierHash = Argon2KeyDeriver(deterministicTestEngine)
                    .hashSecretForStorage("135791".toCharArray(), Argon2Params(memoryKib = 32_768, iterations = 2, parallelism = 1))
            )
        )
        val fakeHw = FakeHardwareSecretProvider()
        val manager = CardsPinManager(
            metadataStore = fakeStore,
            hwSecretProvider = fakeHw,
            argon2Engine = deterministicTestEngine,
            elapsedRealtimeMs = { nowMs },
            bootCountProvider = { bootCount }
        )
        val vmk = AesGcmCipher.generateRandomKey256()

        kotlinx.coroutines.test.runTest {
            assertFalse(manager.hasPin())

            // Rejects 4-digit PIN (A10/A17 require 6 digits)
            var shortRejected = false
            try {
                manager.setupPin("4829".toCharArray(), vmk)
            } catch (_: IllegalArgumentException) {
                shortRejected = true
            }
            assertTrue("Cards PIN under 6 digits must be rejected", shortRejected)

            // Rejects PIN identical to Login PIN
            var sameAsLoginRejected = false
            try {
                manager.setupPin("135791".toCharArray(), vmk)
            } catch (_: IllegalArgumentException) {
                sameAsLoginRejected = true
            }
            assertTrue("Cards PIN equal to Login PIN must be rejected", sameAsLoginRejected)

            val setupKey = manager.setupPin("482913".toCharArray(), vmk)
            assertEquals(32, setupKey.size)
            assertTrue(manager.hasPin())

            // Valid 6-digit PIN unwraps identical CardsSectionMasterKey
            val ok = manager.verifyPin("482913".toCharArray(), vmk)
            assertTrue(ok is CardsPinUnlockOutcome.Unlocked)
            assertArrayEquals(setupKey, (ok as CardsPinUnlockOutcome.Unlocked).cardsSectionKey)

            // Different S_hw (offline DB extraction off-device) cannot unwrap K_cards
            val savedSecret = fakeHw.secret!!.copyOf()
            fakeHw.secret = ByteArray(32) { 0x7E }
            var wrongHwFailed = false
            try {
                manager.verifyPin("482913".toCharArray(), vmk)
            } catch (_: javax.crypto.AEADBadTagException) {
                wrongHwFailed = true
            }
            assertTrue("Extracted vault without phone S_hw must fail K_cards unwrap", wrongHwFailed)
            fakeHw.secret = savedSecret

            // 1st, 2nd, 3rd invalid PIN triggers 30s monotonic lockout
            val f1 = manager.verifyPin("000000".toCharArray(), vmk)
            val f2 = manager.verifyPin("111111".toCharArray(), vmk)
            val f3 = manager.verifyPin("222222".toCharArray(), vmk)
            assertTrue(f1 is CardsPinUnlockOutcome.InvalidPin && f1.lockoutSeconds == 0L)
            assertTrue(f2 is CardsPinUnlockOutcome.InvalidPin && f2.lockoutSeconds == 0L)
            assertTrue(f3 is CardsPinUnlockOutcome.InvalidPin && f3.lockoutSeconds == 30L)

            val blocked = manager.verifyPin("482913".toCharArray(), vmk)
            assertTrue(blocked is CardsPinUnlockOutcome.LockedOut)

            nowMs += 31_000L
            val recovered = manager.verifyPin("482913".toCharArray(), vmk)
            assertTrue(recovered is CardsPinUnlockOutcome.Unlocked)
            assertArrayEquals(setupKey, (recovered as CardsPinUnlockOutcome.Unlocked).cardsSectionKey)
        }
    }

    @Test
    fun `A17 Fast mode wraps Slots P, B, R with S_hw, survives bio invalidation via PIN, and enforces lockout`() {
        var nowMs = 5_000L
        var bootCount = 2
        val store = InMemorySecurityMetadataStore()
        val hw = FakeHardwareSecretProvider()
        val deriver = Argon2KeyDeriver(deterministicTestEngine)
        val repo = VaultSecurityRepository(
            context = null,
            keystoreManager = KeystoreManager(null),
            preferencesStore = store,
            argon2 = deriver,
            hwSecretProvider = hw,
            elapsedRealtimeMs = { nowMs },
            bootCountProvider = { bootCount }
        )

        kotlinx.coroutines.test.runTest {
            val (bioKey, bioEncCipher) = testKeyGenCipherPair()
            val vmk = repo.setupVaultWithPin(
                pin = "246813".toCharArray(),
                securityMode = AuthSecurityMode.STANDARD,
                biometricEncryptCipher = bioEncCipher,
                recoveryCode = "ABCD-EFGH-JKLM-NPQR".toCharArray(),
                calibrateKdf = false
            )

            // Slot P unlocks VMK
            val pinUnlock = repo.unlockWithPin("246813".toCharArray())
            assertTrue(pinUnlock is PinUnlockResult.UnlockedReal)
            assertArrayEquals(vmk, (pinUnlock as PinUnlockResult.UnlockedReal).vaultMasterKey)

            // Slot B unlocks VMK directly in Fast mode
            val bioDec = decryptCipher(bioKey, store.loadMetadata().biometricSlotIvB64!!)
            val bioUnlock = repo.unwrapBiometricSlot(bioDec)
            assertTrue(bioUnlock is BiometricUnlockResult.UnlockedReal)
            assertArrayEquals(vmk, (bioUnlock as BiometricUnlockResult.UnlockedReal).vaultMasterKey)

            // Biometric invalidation refuses Slot B while Slot P PIN still unlocks VMK
            val (_, rogueBioEnc) = testKeyGenCipherPair()
            val rogueKeySpec = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 0x55 }, "AES")
            val rogueDec = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(
                    javax.crypto.Cipher.DECRYPT_MODE,
                    rogueKeySpec,
                    javax.crypto.spec.GCMParameterSpec(128, java.util.Base64.getDecoder().decode(store.loadMetadata().biometricSlotIvB64!!))
                )
            }
            val invalidated = repo.unwrapBiometricSlot(rogueDec)
            assertTrue(invalidated is BiometricUnlockResult.BiometricInvalidated)
            assertTrue(store.loadMetadata().biometricInvalidated)

            val pinAfterInvalidation = repo.unlockWithPin("246813".toCharArray())
            assertTrue(pinAfterInvalidation is PinUnlockResult.UnlockedReal)
            assertArrayEquals(vmk, (pinAfterInvalidation as PinUnlockResult.UnlockedReal).vaultMasterKey)

            // Re-enable Slot B in Fast mode restores biometric unlock
            repo.reenableFastBiometricSlot(vmk, rogueBioEnc)
            assertFalse(store.loadMetadata().biometricInvalidated)
            assertTrue(store.loadMetadata().biometricEnabled)

            // Slot R unwraps VMK cleanly
            val recUnlock = repo.recoverVmkWithRecoveryCode("ABCD-EFGH-JKLM-NPQR".toCharArray())
            assertTrue(recUnlock is RecoveryUnlockResult.UnlockedReal)
            assertArrayEquals(vmk, (recUnlock as RecoveryUnlockResult.UnlockedReal).vaultMasterKey)

            // Missing S_hw rejects Slot P cleanly
            val backupHw = hw.secret!!.copyOf()
            hw.secret = null
            assertTrue(repo.unlockWithPin("246813".toCharArray()) is PinUnlockResult.HardwareSecretUnavailable)
            hw.secret = backupHw

            // Lockout: 30s after 5 wrong PINs, 300s after 8 wrong PINs across reboots
            repeat(4) {
                val r = repo.unlockWithPin("000000".toCharArray())
                assertTrue(r is PinUnlockResult.Failed && r.lockoutSeconds == 0L)
            }
            val fail5 = repo.unlockWithPin("000000".toCharArray())
            assertTrue(fail5 is PinUnlockResult.Failed && fail5.lockoutSeconds == 30L)
            bootCount++
            nowMs = 1_000L // monotonic clock reset after reboot
            assertTrue(repo.unlockWithPin("246813".toCharArray()) is PinUnlockResult.LockedOut)

            nowMs += 31_000L
            assertTrue(repo.unlockWithPin("246813".toCharArray()) is PinUnlockResult.UnlockedReal)
            // Failures reset on success, 8 fresh failures reach 300s cooldown
            repeat(7) {
                if (repo.currentLockoutRemainingSeconds() > 0) nowMs += 31_000L
                repo.unlockWithPin("000000".toCharArray())
            }
            if (repo.currentLockoutRemainingSeconds() > 0) nowMs += 31_000L
            val fail8 = repo.unlockWithPin("000000".toCharArray())
            assertTrue(fail8 is PinUnlockResult.Failed && fail8.lockoutSeconds == 300L)
        }
    }

    @Test
    fun `A17 Strict mode requires both PIN and Biometric, supports Ghost PIN and legacy password migration`() {
        var nowMs = 2_000L
        val store = InMemorySecurityMetadataStore()
        val hw = FakeHardwareSecretProvider()
        val deriver = Argon2KeyDeriver(deterministicTestEngine)
        val repo = VaultSecurityRepository(
            context = null,
            keystoreManager = KeystoreManager(null),
            preferencesStore = store,
            argon2 = deriver,
            hwSecretProvider = hw,
            elapsedRealtimeMs = { nowMs },
            bootCountProvider = { 1 }
        )

        kotlinx.coroutines.test.runTest {
            val (bioKey, bioEncCipher) = testKeyGenCipherPair()
            val vmk = repo.setupVaultWithPin(
                pin = "975310".toCharArray(),
                securityMode = AuthSecurityMode.MAXIMUM,
                biometricEncryptCipher = bioEncCipher,
                recoveryCode = "WXYZ-2345-6789-ABCD".toCharArray(),
                calibrateKdf = false
            )

            // PIN alone or Biometric alone cannot unwrap VMK in Strict mode
            assertTrue(repo.unlockWithPin("975310".toCharArray()) is PinUnlockResult.NeedBiometricSecondFactor)
            val bioStep = repo.unwrapBiometricSlot(decryptCipher(bioKey, store.loadMetadata().biometricSlotIvB64!!))
            assertTrue(bioStep is BiometricUnlockResult.NeedPinSecondFactor)
            val bioSecret = (bioStep as BiometricUnlockResult.NeedPinSecondFactor).bioFactorSecret

            val combinedUnlock = repo.unlockWithPin("975310".toCharArray(), bioSecret)
            assertTrue(combinedUnlock is PinUnlockResult.UnlockedReal)
            assertArrayEquals(vmk, (combinedUnlock as PinUnlockResult.UnlockedReal).vaultMasterKey)

            // 6-digit Ghost vault PIN opens isolated Ghost DB key cleanly
            repo.configureGhostVault("654321".toCharArray())
            val ghostRes = repo.unlockWithPin("654321".toCharArray())
            assertTrue(ghostRes is PinUnlockResult.UnlockedGhost)
            assertFalse((ghostRes as PinUnlockResult.UnlockedGhost).ghostVaultKey.contentEquals(vmk))

            // Legacy v2 password vault migration unwraps VMK cleanly and upgrades to v3 Slot P/B
            val legacySalt = deriver.generateSalt(16)
            val legacyParams = Argon2Params(32_768, 2, 1)
            val legacyKek = deriver.deriveKey256("LegacyPass#99".toCharArray(), legacySalt, legacyParams)
            val legacySealed = AesGcmCipher.encrypt(legacyKek, vmk, "bxb.std.v2".toByteArray())
            store.saveMetadata(
                VaultSecurityMetadata(
                    schemaVersion = 2,
                    isOnboarded = true,
                    authSecurityMode = AuthSecurityMode.STANDARD,
                    argon2Params = legacyParams,
                    gate1PinHash = deriver.hashSecretForStorage("111222".toCharArray(), legacyParams),
                    gate2SaltB64 = java.util.Base64.getEncoder().encodeToString(legacySalt),
                    gate2SlotIvB64 = java.util.Base64.getEncoder().encodeToString(legacySealed.iv),
                    gate2SlotCipherB64 = java.util.Base64.getEncoder().encodeToString(legacySealed.ciphertext),
                    pinVerifierHash = null
                )
            )
            val unwrappedLegacyVmk = repo.unwrapLegacyPasswordVmk("LegacyPass#99".toCharArray())
            assertTrue(unwrappedLegacyVmk != null && unwrappedLegacyVmk.contentEquals(vmk))
            val (_, newBioEnc) = testKeyGenCipherPair()
            repo.updatePinAndBiometricSlots(unwrappedLegacyVmk!!, "314159".toCharArray(), AuthSecurityMode.STANDARD, newBioEnc)
            assertEquals(3, store.loadMetadata().schemaVersion)
            assertEquals(null, store.loadMetadata().gate2SlotCipherB64)
            val v3Unlock = repo.unlockWithPin("314159".toCharArray())
            assertTrue(v3Unlock is PinUnlockResult.UnlockedReal)
            assertArrayEquals(vmk, (v3Unlock as PinUnlockResult.UnlockedReal).vaultMasterKey)
        }
    }

    @Test
    fun `TransferHandshake computes identical 3-word SAS and session key across both peers`() {
        val alice = TransferHandshake.generateEphemeralPair()
        val bob = TransferHandshake.generateEphemeralPair()
        val sid = TransferHandshake.generateSessionId()

        val qrOffer = TransferHandshake.buildPairingQrPayload(sid, alice.publicKey32, itemCount = 85, payloadBytes = 2_400_000L)
        val parsed = TransferHandshake.parsePairingQrPayload(qrOffer)
        assertTrue(parsed != null && parsed.sessionId == sid && parsed.itemCount == 85)

        val aliceSess = TransferHandshake.deriveSessionAndSas(alice.privateKey32, alice.publicKey32, bob.publicKey32, sid)
        val bobSess = TransferHandshake.deriveSessionAndSas(bob.privateKey32, bob.publicKey32, alice.publicKey32, sid)

        assertEquals(3, aliceSess.sasWords.size)
        assertEquals(aliceSess.formattedSas(), bobSess.formattedSas())
        assertArrayEquals(aliceSess.transportKey256, bobSess.transportKey256)

        val payload = "BxBV1:TestTransferPayload".toByteArray(Charsets.UTF_8)
        val sealed = TransferHandshake.encryptSessionEnvelope(aliceSess.transportKey256, payload, sid)
        val decrypted = TransferHandshake.decryptSessionEnvelope(bobSess.transportKey256, sealed, sid)
        assertArrayEquals(payload, decrypted)

        // Different rogue key yields different SAS
        val eve = TransferHandshake.generateEphemeralPair()
        val eveSess = TransferHandshake.deriveSessionAndSas(eve.privateKey32, eve.publicKey32, alice.publicKey32, sid)
        assertNotEquals(aliceSess.formattedSas(), eveSess.formattedSas())

        alice.wipe(); bob.wipe(); eve.wipe()
        aliceSess.wipe(); bobSess.wipe(); eveSess.wipe()
    }
}
