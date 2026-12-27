package com.mattorres.music.playback

/**
 * Formats player and file errors for the snackbar and Settings diagnostics.
 * Playback itself no longer waits on a MediaController bind.
 */
object PlayerRecovery {
    fun describe(error: Throwable?): String {
        if (error == null) return "Unknown player error."
        val root = rootCause(error)
        val type = root.javaClass.simpleName.ifBlank { "Error" }
        val message = root.message?.trim().orEmpty()
            .replace('\n', ' ')
            .take(180)
        return if (message.isEmpty()) type else "$type: $message"
    }

    fun describePlayback(
        errorCodeName: String?,
        message: String?,
        cause: Throwable?,
        title: String?,
    ): String {
        val code = errorCodeName?.trim().orEmpty()
        val detail = message?.trim().orEmpty()
            .replace('\n', ' ')
            .ifBlank { cause?.let { describe(it) }.orEmpty() }
            .take(180)
        val reason = when {
            code.isNotEmpty() && detail.isNotEmpty() && !detail.contains(code) -> "$code: $detail"
            code.isNotEmpty() -> code
            detail.isNotEmpty() -> detail
            else -> "Unknown playback error."
        }
        val song = title?.trim().orEmpty()
        return if (song.isEmpty()) reason else "Couldn't play $song. $reason"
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
