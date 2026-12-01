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
        assertTrue(fastCpuParams.iterations in 4..6)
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

    @Test
    fun `CardsPinManager derives K_cards, unwraps section key, and persists lockout`() {
        var nowMs = 1_000L
        var bootCount = 1
        var stored = VaultSecurityMetadata()
        val fakeStore = object : SecurityMetadataStore {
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
        val manager = CardsPinManager(
            metadataStore = fakeStore,
            argon2Engine = deterministicTestEngine,
            elapsedRealtimeMs = { nowMs },
            bootCountProvider = { bootCount }
        )
        val vmk = AesGcmCipher.generateRandomKey256()

        kotlinx.coroutines.test.runTest {
            assertFalse(manager.hasPin())
            val setupKey = manager.setupPin("4829".toCharArray(), vmk)
            assertEquals(32, setupKey.size)
            assertTrue(manager.hasPin())

            // Valid PIN unwraps identical CardsSectionMasterKey
            val ok = manager.verifyPin("4829".toCharArray(), vmk)
            assertTrue(ok is CardsPinUnlockOutcome.Unlocked)
            assertArrayEquals(setupKey, (ok as CardsPinUnlockOutcome.Unlocked).cardsSectionKey)

            // 1st, 2nd, 3rd invalid PIN triggers 30s monotonic lockout
            val f1 = manager.verifyPin("0000".toCharArray(), vmk)
            val f2 = manager.verifyPin("1111".toCharArray(), vmk)
            val f3 = manager.verifyPin("2222".toCharArray(), vmk)
            assertTrue(f1 is CardsPinUnlockOutcome.InvalidPin && f1.lockoutSeconds == 0L)
            assertTrue(f2 is CardsPinUnlockOutcome.InvalidPin && f2.lockoutSeconds == 0L)
            assertTrue(f3 is CardsPinUnlockOutcome.InvalidPin && f3.lockoutSeconds == 30L)

            // Correct PIN is still blocked during lockout
            val blocked = manager.verifyPin("4829".toCharArray(), vmk)
            assertTrue(blocked is CardsPinUnlockOutcome.LockedOut)

            // Advancing clock past 30s clears lockout cleanly
            nowMs += 31_000L
            val recovered = manager.verifyPin("4829".toCharArray(), vmk)
            assertTrue(recovered is CardsPinUnlockOutcome.Unlocked)
            assertArrayEquals(setupKey, (recovered as CardsPinUnlockOutcome.Unlocked).cardsSectionKey)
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
