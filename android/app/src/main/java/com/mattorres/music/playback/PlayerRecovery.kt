package com.mattorres.music.playback

/**
 * Retry policy for MediaController connections. A single failed bind must not
 * leave the player dead until the user force-stops the app.
 */
object PlayerRecovery {
    const val MAX_BURST_ATTEMPTS = 6

    fun delayMs(attempt: Int): Long {
        val step = attempt.coerceAtLeast(0)
        return when {
            step <= 0 -> 0L
            step == 1 -> 350L
            step == 2 -> 900L
            step == 3 -> 1_800L
            step == 4 -> 3_200L
            step < MAX_BURST_ATTEMPTS -> 5_000L
            else -> 8_000L
        }
    }

    fun describe(error: Throwable?): String {
        if (error == null) return "Player didn't start."
        val root = rootCause(error)
        val type = root.javaClass.simpleName.ifBlank { "Error" }
        val message = root.message?.trim().orEmpty()
            .replace('\n', ' ')
            .take(180)
        return if (message.isEmpty()) type else "$type: $message"
    }

    fun rootCause(error: Throwable): Throwable {
        var current = error
        val seen = HashSet<Throwable>()
        while (current.cause != null && seen.add(current)) {
            current = current.cause!!
        }
        return current
    }
}
