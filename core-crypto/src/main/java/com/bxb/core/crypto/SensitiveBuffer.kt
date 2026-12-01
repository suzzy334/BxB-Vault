package com.bxb.core.crypto

import java.util.Arrays

/**
 * Explicit zeroing helpers for short-lived secret material in RAM.
 */
object SensitiveBuffer {
    fun wipe(bytes: ByteArray?) {
        if (bytes != null) {
            Arrays.fill(bytes, 0.toByte())
        }
    }

    fun wipe(chars: CharArray?) {
        if (chars != null) {
            Arrays.fill(chars, '\u0000')
        }
    }

    inline fun <T> useBytes(bytes: ByteArray, block: (ByteArray) -> T): T {
        return try {
            block(bytes)
        } finally {
            wipe(bytes)
        }
    }

    inline fun <T> useChars(chars: CharArray, block: (CharArray) -> T): T {
        return try {
            block(chars)
        } finally {
            wipe(chars)
        }
    }
}
