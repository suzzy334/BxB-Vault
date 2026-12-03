package com.bxb.core.crypto

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.SecureRandom

@Serializable
data class Argon2Params(
    val memoryKib: Int = DEFAULT_MEMORY_KIB,
    val iterations: Int = DEFAULT_ITERATIONS,
    val parallelism: Int = DEFAULT_PARALLELISM
) {
    init {
        require(memoryKib in MIN_MEMORY_KIB..MAX_MEMORY_KIB) {
            "Argon2 memoryKiB out of safe bounds: $memoryKib"
        }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "Argon2 iterations out of safe bounds: $iterations"
        }
        require(parallelism in 1..4) {
            "Argon2 parallelism out of bounds: $parallelism"
        }
    }

    companion object {
        const val MIN_MEMORY_KIB = 32_768
        const val DEFAULT_MEMORY_KIB = 65_536 // 64 MiB baseline
        const val MAX_MEMORY_KIB = 262_144
        const val MIN_ITERATIONS = 2
        const val DEFAULT_ITERATIONS = 3
        const val MAX_ITERATIONS = 8
        const val DEFAULT_PARALLELISM = 1
    }
}

interface Argon2Engine {
    fun hashEncoded(passwordUtf8: ByteArray, salt: ByteArray, params: Argon2Params, hashLenBytes: Int = 32): String
    fun verifyEncoded(encodedHash: String, passwordUtf8: ByteArray): Boolean
    fun deriveRawKey(passwordUtf8: ByteArray, salt: ByteArray, params: Argon2Params, hashLenBytes: Int = 32): ByteArray
}

object AndroidArgon2Engine : Argon2Engine {
    private val argon2Kt by lazy { Argon2Kt() }

    override fun hashEncoded(
        passwordUtf8: ByteArray,
        salt: ByteArray,
        params: Argon2Params,
        hashLenBytes: Int
    ): String {
        val result = argon2Kt.hash(
            mode = Argon2Mode.ARGON2_ID,
            password = passwordUtf8,
            salt = salt,
            tCostInIterations = params.iterations,
            mCostInKibibyte = params.memoryKib,
            parallelism = params.parallelism,
            hashLengthInBytes = hashLenBytes
        )
        return result.encodedOutputAsString()
    }

    override fun verifyEncoded(encodedHash: String, passwordUtf8: ByteArray): Boolean {
        return runCatching {
            argon2Kt.verify(
                mode = Argon2Mode.ARGON2_ID,
                encoded = encodedHash,
                password = passwordUtf8
            )
        }.getOrDefault(false)
    }

    override fun deriveRawKey(
        passwordUtf8: ByteArray,
        salt: ByteArray,
        params: Argon2Params,
        hashLenBytes: Int
    ): ByteArray {
        val result = argon2Kt.hash(
            mode = Argon2Mode.ARGON2_ID,
            password = passwordUtf8,
            salt = salt,
            tCostInIterations = params.iterations,
            mCostInKibibyte = params.memoryKib,
            parallelism = params.parallelism,
            hashLengthInBytes = hashLenBytes
        )
        return result.rawHashAsByteArray()
    }
}

/**
 * Calibrates Argon2id parameters toward ~600–900 ms on the target hardware (A17),
 * starting at 64 MiB / 3 iterations / parallelism 1.
 */
object Argon2Calibrator {
    const val TARGET_MIN_MS = 600L
    const val TARGET_MAX_MS = 900L

    fun calibrate(
        measureMs: (Argon2Params) -> Long
    ): Argon2Params {
        var current = Argon2Params(
            memoryKib = Argon2Params.DEFAULT_MEMORY_KIB,
            iterations = Argon2Params.DEFAULT_ITERATIONS,
            parallelism = Argon2Params.DEFAULT_PARALLELISM
        )
        val baselineElapsed = measureMs(current)
        if (baselineElapsed in TARGET_MIN_MS..TARGET_MAX_MS) return current

        if (baselineElapsed < TARGET_MIN_MS) {
            // Fast CPU: raise iterations first up to 6, keeping memory responsive
            var nextIter = current.iterations
            var measured = baselineElapsed
            while (nextIter < 6) {
                nextIter++
                val candidate = current.copy(iterations = nextIter)
                measured = measureMs(candidate)
                current = candidate
                if (measured >= TARGET_MIN_MS) break
            }
            if (measured < TARGET_MIN_MS && current.memoryKib * 2 <= 131_072) {
                val steppedMem = current.copy(memoryKib = current.memoryKib * 2)
                if (measureMs(steppedMem) <= TARGET_MAX_MS + 150L) {
                    current = steppedMem
                }
            }
            return current
        }

        // Slow hardware (> 900 ms): reduce iterations down to MIN_ITERATIONS before halving memory to 32 MiB
        if (current.iterations > Argon2Params.MIN_ITERATIONS) {
            val reducedIter = current.copy(iterations = Argon2Params.MIN_ITERATIONS)
            if (measureMs(reducedIter) <= TARGET_MAX_MS) return reducedIter
            current = reducedIter
        }
        return current.copy(memoryKib = Argon2Params.MIN_MEMORY_KIB)
    }
}

class Argon2KeyDeriver(
    private val engine: Argon2Engine = AndroidArgon2Engine
) {
    private val secureRandom = SecureRandom()

    fun generateSalt(bytes: Int = 16): ByteArray =
        ByteArray(bytes).also { secureRandom.nextBytes(it) }

    fun calibrateOnDevice(): Argon2Params {
        val samplePwd = "BxB_Calibrate_Sample".toByteArray(Charsets.UTF_8)
        val sampleSalt = ByteArray(16) { it.toByte() }
        return try {
            Argon2Calibrator.calibrate { params ->
                val startNs = System.nanoTime()
                val out = engine.deriveRawKey(samplePwd, sampleSalt, params, 32)
                SensitiveBuffer.wipe(out)
                (System.nanoTime() - startNs) / 1_000_000L
            }
        } finally {
            SensitiveBuffer.wipe(samplePwd)
        }
    }

    fun hashSecretForStorage(secret: CharArray, params: Argon2Params = Argon2Params()): String {
        val salt = generateSalt(16)
        val passwordBytes = charsToUtf8Bytes(secret)
        return try {
            engine.hashEncoded(passwordBytes, salt, params, 32)
        } finally {
            SensitiveBuffer.wipe(passwordBytes)
            SensitiveBuffer.wipe(salt)
        }
    }

    fun verifyStoredHash(encodedHash: String, secret: CharArray): Boolean {
        if (encodedHash.isBlank() || secret.isEmpty()) return false
        val passwordBytes = charsToUtf8Bytes(secret)
        return try {
            engine.verifyEncoded(encodedHash, passwordBytes)
        } finally {
            SensitiveBuffer.wipe(passwordBytes)
        }
    }

    fun deriveKey256(secret: CharArray, salt: ByteArray, params: Argon2Params = Argon2Params()): ByteArray {
        val passwordBytes = charsToUtf8Bytes(secret)
        return try {
            engine.deriveRawKey(passwordBytes, salt, params, 32)
        } finally {
            SensitiveBuffer.wipe(passwordBytes)
        }
    }

    companion object {
        fun charsToUtf8Bytes(chars: CharArray): ByteArray {
            val charBuffer = CharBuffer.wrap(chars)
            val encoder = Charsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
            val byteBuffer: ByteBuffer = encoder.encode(charBuffer)
            val bytes = ByteArray(byteBuffer.remaining())
            byteBuffer.get(bytes)
            if (byteBuffer.hasArray()) {
                SensitiveBuffer.wipe(byteBuffer.array())
            }
            return bytes
        }
    }
}
