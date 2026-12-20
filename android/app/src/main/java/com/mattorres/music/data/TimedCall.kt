package com.mattorres.music.data

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs a blocking call with a deadline. A hung MediaMetadataRetriever must not
 * freeze the rest of the library scan.
 */
object TimedCall {
    private val seq = AtomicInteger()
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "music-timed-${seq.incrementAndGet()}").apply { isDaemon = true }
    }

    fun <T> get(timeoutMs: Long, block: () -> T): T? {
        val future = executor.submit(Callable { block() })
        return try {
            future.get(timeoutMs.coerceAtLeast(1L), TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            null
        } catch (_: Exception) {
            null
        }
    }
}
