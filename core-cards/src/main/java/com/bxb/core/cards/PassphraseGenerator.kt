package com.bxb.core.cards

import java.security.SecureRandom

/**
 * Pure Kotlin offline memorable passphrase generator using a clean 128-word curated
 * vault vocabulary (zero network, avoids ambiguous homophones).
 */
object PassphraseGenerator {

    private val words = listOf(
        "amber", "anchor", "arch", "ash", "atlas", "axis", "badge", "basin",
        "beacon", "bevel", "birch", "blade", "bond", "brass", "brick", "bridge",
        "cairn", "calm", "cedar", "chain", "chalk", "chamber", "cipher", "clasp",
        "cliff", "clock", "cobalt", "copper", "core", "craft", "crest", "crown",
        "delta", "denim", "dial", "dock", "draft", "dune", "dusk", "earth",
        "ebony", "edge", "ember", "enclave", "epoch", "facet", "field", "flint",
        "folio", "forge", "fort", "frame", "frost", "gauge", "glade", "grain",
        "granite", "grid", "grove", "guard", "harbor", "haven", "hearth", "hedge",
        "hinge", "iron", "ivory", "jade", "keel", "key", "knoll", "lantern",
        "latch", "ledge", "linen", "lock", "loom", "maple", "marble", "mason",
        "matte", "meadow", "metal", "miter", "moss", "nickel", "north", "notch",
        "oak", "ochre", "olive", "orbit", "paper", "path", "pebble", "pillar",
        "pine", "plinth", "pocket", "porch", "press", "prism", "quarry", "quill",
        "rail", "ridge", "rivet", "rock", "rope", "rune", "saddle", "sage",
        "sand", "scale", "seal", "shale", "shelf", "shield", "slate", "soil",
        "solid", "spire", "spoke", "stamp", "steel", "still", "stone", "vault"
    )

    private val random = SecureRandom()

    fun generate(wordCount: Int = 5, separator: String = "-"): String {
        val count = wordCount.coerceIn(4, 8)
        return (1..count).joinToString(separator) {
            words[random.nextInt(words.size)]
        }
    }

    fun evaluateStrengthScore(password: String): Int {
        if (password.isEmpty()) return 0
        var score = 0
        if (password.length >= 8) score += 25
        if (password.length >= 14) score += 25
        if (password.any { it.isUpperCase() } && password.any { it.isLowerCase() }) score += 20
        if (password.any { it.isDigit() }) score += 15
        if (password.any { !it.isLetterOrDigit() }) score += 15
        return score.coerceIn(0, 100)
    }
}
