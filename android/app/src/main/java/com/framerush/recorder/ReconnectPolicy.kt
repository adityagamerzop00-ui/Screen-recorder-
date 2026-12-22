package com.framerush.recorder

/** Limits retries for the entire capture session; null means stop and report an error. */
class ReconnectPolicy(private val maxAttempts: Int = 3) {
    private var attempts = 0
    fun nextDelay(reason: String): Long? {
        val permanent = listOf("malformed", "BadName", "Rejected", "auth").any { reason.contains(it, ignoreCase = true) }
        if (permanent || attempts >= maxAttempts) return null
        return 2000L shl attempts++
    }
}
