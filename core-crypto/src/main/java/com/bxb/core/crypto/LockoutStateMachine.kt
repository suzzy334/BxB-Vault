package com.bxb.core.crypto

/**
 * Pure Kotlin monotonic brute-force lockout state machine.
 * Uses SystemClock.elapsedRealtime() + OS boot counter rather than mutable wall clock time.
 */
data class LockoutState(
    val failedAttempts: Int = 0,
    val anchorElapsedMs: Long = 0L,
    val lockoutDurationMs: Long = 0L,
    val bootCount: Int = 0
)

sealed class LockoutDecision {
    data class LockedOut(val remainingSeconds: Long) : LockoutDecision()
    data class Allowed(val updatedState: LockoutState) : LockoutDecision()
}

data class LockoutFailureResult(
    val updatedState: LockoutState,
    val lockoutSeconds: Long,
    val shouldSelfDestructWipe: Boolean
)

object LockoutStateMachine {

    const val SELF_DESTRUCT_THRESHOLD = 10

    fun remainingLockoutMs(
        state: LockoutState,
        currentElapsedMs: Long,
        currentBootCount: Int
    ): Long {
        if (state.lockoutDurationMs <= 0L) return 0L
        // If phone rebooted or elapsedRealtime reset, preserve the full lockout penalty safely
        if (currentBootCount != state.bootCount || currentElapsedMs < state.anchorElapsedMs) {
            return state.lockoutDurationMs
        }
        val elapsedSinceLock = currentElapsedMs - state.anchorElapsedMs
        return (state.lockoutDurationMs - elapsedSinceLock).coerceAtLeast(0L)
    }

    fun normalizeOnResume(
        state: LockoutState,
        currentElapsedMs: Long,
        currentBootCount: Int
    ): LockoutState {
        val rem = remainingLockoutMs(state, currentElapsedMs, currentBootCount)
        return if (rem <= 0L) {
            state.copy(lockoutDurationMs = 0L, anchorElapsedMs = 0L, bootCount = currentBootCount)
        } else if (currentBootCount != state.bootCount || currentElapsedMs < state.anchorElapsedMs) {
            state.copy(
                anchorElapsedMs = currentElapsedMs,
                lockoutDurationMs = rem,
                bootCount = currentBootCount
            )
        } else {
            state
        }
    }

    fun recordFailure(
        current: LockoutState,
        currentElapsedMs: Long,
        currentBootCount: Int,
        selfDestructEnabled: Boolean,
        selfDestructThreshold: Int = SELF_DESTRUCT_THRESHOLD
    ): LockoutFailureResult {
        val nextAttempts = current.failedAttempts + 1
        if (selfDestructEnabled && nextAttempts >= selfDestructThreshold) {
            return LockoutFailureResult(
                updatedState = LockoutState(),
                lockoutSeconds = 0L,
                shouldSelfDestructWipe = true
            )
        }

        val lockoutSeconds = when {
            nextAttempts >= 8 -> 300L
            nextAttempts >= 5 -> 30L
            else -> 0L
        }
        val durationMs = lockoutSeconds * 1000L
        return LockoutFailureResult(
            updatedState = LockoutState(
                failedAttempts = nextAttempts,
                anchorElapsedMs = if (durationMs > 0L) currentElapsedMs else 0L,
                lockoutDurationMs = durationMs,
                bootCount = currentBootCount
            ),
            lockoutSeconds = lockoutSeconds,
            shouldSelfDestructWipe = false
        )
    }

    fun resetOnSuccess(currentBootCount: Int): LockoutState =
        LockoutState(failedAttempts = 0, anchorElapsedMs = 0L, lockoutDurationMs = 0L, bootCount = currentBootCount)
}
