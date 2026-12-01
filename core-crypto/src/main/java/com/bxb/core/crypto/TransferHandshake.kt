package com.bxb.core.crypto

import com.google.crypto.tink.subtle.X25519
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64

data class PairingOffer(
    val sessionId: String,
    val itemCount: Int,
    val payloadBytes: Long,
    val publicKey32: ByteArray
)

class EphemeralX25519Pair(
    val privateKey32: ByteArray,
    val publicKey32: ByteArray
) {
    fun wipe() {
        SensitiveBuffer.wipe(privateKey32)
    }
}

class DerivedTransferSession(
    val sasWords: List<String>,
    val transportKey256: ByteArray
) {
    fun formattedSas(): String = sasWords.joinToString(" · ")
    fun wipe() {
        SensitiveBuffer.wipe(transportKey256)
    }
}

/**
 * Offline X25519 ephemeral QR handshake + deterministic 3-word Short Authentication String (SAS)
 * and AES-256-GCM transport encryption for air-gapped device-to-device vault transfer.
 */
object TransferHandshake {

    private const val OFFER_PREFIX = "BxBP1:"
    private const val SESSION_ENVELOPE_MAGIC = "BxBT1:"

    private val SAS_VOCAB = arrayOf(
        "ACORN", "ALDER", "AMBER", "ANCHOR", "ANVIL", "APEX", "ARCH", "ASHEN",
        "ATLAS", "ATTIC", "BADGE", "BASALT", "BEACON", "BEECH", "BENCH", "BIRCH",
        "BLADE", "BLOCK", "BLUFF", "BOARD", "BOLT", "BOND", "BOUND", "BRACE",
        "BRIAR", "BRICK", "BRIDGE", "BRONZE", "BROOK", "BRUSH", "CABIN", "CAIRN",
        "CANAL", "CANVAS", "CANYON", "CAPE", "CARBON", "CARD", "CARVE", "CASE",
        "CAST", "CEDAR", "CELL", "CHALK", "CHAMFER", "CHART", "CHECK", "CHEST",
        "CHISEL", "CHROME", "CIPHER", "CLAMP", "CLAY", "CLEAR", "CLIFF", "CLIP",
        "CLOAK", "CLOCK", "CLOTH", "CLOUD", "CLOVER", "COAST", "COBALT", "CODE",
        "COIL", "COIN", "COLUMN", "COMB", "COMPASS", "COPPER", "CORAL", "CORE",
        "CORK", "CORNER", "COTTON", "COURT", "COVE", "CRAFT", "CRAG", "CRANE",
        "CREST", "CRISP", "CROSS", "CROWN", "CRUST", "CRYPT", "CUBE", "CURB",
        "CURL", "CURVE", "CYCLE", "CYPRESS", "DAGGER", "DALE", "DAMASK", "DAWN",
        "DECK", "DEED", "DELTA", "DENSE", "DEPOT", "DESK", "DIAL", "DICE",
        "DISK", "DOCK", "DOME", "DOOR", "DOT", "DOWEL", "DRAFT", "DRAIN",
        "DRAW", "DRIFT", "DRILL", "DROP", "DRUM", "DUNE", "DUSK", "EAGLE",
        "EASEL", "EAST", "EDGE", "ELDER", "EMBER", "EMBLEM", "ENAMEL", "EPOCH",
        "ETCH", "FABLE", "FACET", "FALCON", "FIELD", "FILE", "FILM", "FINCH",
        "FIR", "FIRM", "FJORD", "FLAG", "FLANK", "FLARE", "FLASK", "FLAT",
        "FLAX", "FLINT", "FLOAT", "FLOOR", "FLUTE", "FOLIO", "FORGE", "FORM",
        "FORT", "FOSSIL", "FRAME", "FROND", "FROST", "FUSE", "GABLE", "GATE",
        "GAUGE", "GAVEL", "GEAR", "GEM", "GLASS", "GLADE", "GLEAM", "GLEN",
        "GLIDE", "GLINT", "GLOBE", "GORGE", "GRAIN", "GRANITE", "GRAPH", "GRATE",
        "GRAVEL", "GRID", "GRIP", "GROVE", "GUARD", "GUIDE", "GULL", "HARBOR",
        "HAWK", "HAZEL", "HEARTH", "HEATH", "HELM", "HEMLOCK", "HERON", "HINGE",
        "HOLLOW", "HONE", "HOOK", "HORN", "HOUND", "HULL", "INDEX", "INDIGO",
        "INGOT", "INLAY", "INLET", "IRON", "ISLE", "IVORY", "JADE", "JASPER",
        "JETTY", "JOINT", "JOURNAL", "KESTREL", "KEY", "KILN", "KITE", "KNOB",
        "KNOT", "LACE", "LAKE", "LAMP", "LANCE", "LAND", "LARCH", "LATCH",
        "LATHE", "LATTICE", "LAUREL", "LAYER", "LEAD", "LEAF", "LEDGER", "LENS",
        "LEVEL", "LEVER", "LIGHT", "LILAC", "LIME", "LINE", "LINEN", "LINK",
        "LINT", "LION", "LOCK", "LODGE", "LOFT", "LOG", "LOOM", "LOOP",
        "MAPLE", "MARBLE", "MARK", "MARSH", "MASON", "MAST", "MATTE", "MEADOW",
        "MEDAL", "MESH", "METAL", "METER", "MICA", "MILL", "MINT", "MIRROR"
    )

    fun generateEphemeralPair(): EphemeralX25519Pair {
        val priv = X25519.generatePrivateKey()
        val pub = X25519.publicFromPrivate(priv)
        return EphemeralX25519Pair(priv, pub)
    }

    fun generateSessionId(): String {
        val bytes = ByteArray(6).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02X".format(it) }
    }

    fun buildPairingQrPayload(
        sessionId: String,
        publicKey32: ByteArray,
        itemCount: Int,
        payloadBytes: Long
    ): String {
        val pubB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(publicKey32)
        return "$OFFER_PREFIX$sessionId:$itemCount:$payloadBytes:$pubB64"
    }

    fun parsePairingQrPayload(qrText: String): PairingOffer? {
        if (!qrText.startsWith(OFFER_PREFIX)) return null
        val parts = qrText.removePrefix(OFFER_PREFIX).split(':')
        if (parts.size != 4) return null
        val sessionId = parts[0].takeIf { it.isNotBlank() } ?: return null
        val itemCount = parts[1].toIntOrNull() ?: return null
        val payloadBytes = parts[2].toLongOrNull() ?: return null
        val pub = runCatching { Base64.getUrlDecoder().decode(parts[3]) }.getOrNull() ?: return null
        if (pub.size != 32) return null
        return PairingOffer(sessionId, itemCount, payloadBytes, pub)
    }

    /**
     * Computes identical transport key and 3-word Short Authentication String on both peers
     * regardless of which device acted as initiator or responder.
     */
    fun deriveSessionAndSas(
        myPrivateKey32: ByteArray,
        myPublicKey32: ByteArray,
        peerPublicKey32: ByteArray,
        sessionId: String
    ): DerivedTransferSession {
        val sharedSecret = X25519.computeSharedSecret(myPrivateKey32, peerPublicKey32)
        try {
            val (firstPub, secondPub) = if (compareBytesUnsigned(myPublicKey32, peerPublicKey32) <= 0) {
                myPublicKey32 to peerPublicKey32
            } else {
                peerPublicKey32 to myPublicKey32
            }
            val salt = ByteArray(firstPub.size + secondPub.size).apply {
                System.arraycopy(firstPub, 0, this, 0, firstPub.size)
                System.arraycopy(secondPub, 0, this, firstPub.size, secondPub.size)
            }
            val sasBytes = HkdfSha256.deriveKey(
                ikm = sharedSecret,
                salt = salt,
                info = "bxb.transfer.sas.v1|$sessionId",
                lengthBytes = 6
            )
            val words = listOf(
                SAS_VOCAB[(((sasBytes[0].toInt() and 0xFF) shl 8) or (sasBytes[1].toInt() and 0xFF)) % SAS_VOCAB.size],
                SAS_VOCAB[(((sasBytes[2].toInt() and 0xFF) shl 8) or (sasBytes[3].toInt() and 0xFF)) % SAS_VOCAB.size],
                SAS_VOCAB[(((sasBytes[4].toInt() and 0xFF) shl 8) or (sasBytes[5].toInt() and 0xFF)) % SAS_VOCAB.size]
            )
            val transportKey = HkdfSha256.deriveKey(
                ikm = sharedSecret,
                salt = salt,
                info = "bxb.transfer.key.v1|$sessionId",
                lengthBytes = 32
            )
            SensitiveBuffer.wipe(sasBytes)
            return DerivedTransferSession(words, transportKey)
        } finally {
            SensitiveBuffer.wipe(sharedSecret)
        }
    }

    fun encryptSessionEnvelope(
        transportKey256: ByteArray,
        plaintext: ByteArray,
        sessionId: String
    ): ByteArray {
        val sealed = AesGcmCipher.encrypt(
            key256 = transportKey256,
            plaintext = plaintext,
            aad = "$SESSION_ENVELOPE_MAGIC$sessionId".toByteArray(Charsets.UTF_8)
        )
        return ByteBuffer.allocate(sealed.iv.size + sealed.ciphertext.size + 4).apply {
            putInt(sealed.iv.size)
            put(sealed.iv)
            put(sealed.ciphertext)
        }.array()
    }

    fun decryptSessionEnvelope(
        transportKey256: ByteArray,
        packedEnvelope: ByteArray,
        sessionId: String
    ): ByteArray {
        require(packedEnvelope.size > 20) { "Corrupted session envelope" }
        val buf = ByteBuffer.wrap(packedEnvelope)
        val ivLen = buf.getInt()
        require(ivLen in 12..32 && buf.remaining() > ivLen) { "Invalid envelope IV length" }
        val iv = ByteArray(ivLen).also { buf.get(it) }
        val cipher = ByteArray(buf.remaining()).also { buf.get(it) }
        return AesGcmCipher.decrypt(
            key256 = transportKey256,
            iv = iv,
            ciphertext = cipher,
            aad = "$SESSION_ENVELOPE_MAGIC$sessionId".toByteArray(Charsets.UTF_8)
        )
    }

    private fun compareBytesUnsigned(a: ByteArray, b: ByteArray): Int {
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            val av = a[i].toInt() and 0xFF
            val bv = b[i].toInt() and 0xFF
            if (av != bv) return av - bv
        }
        return a.size - b.size
    }
}
