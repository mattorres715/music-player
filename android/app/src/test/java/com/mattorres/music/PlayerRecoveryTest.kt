package com.mattorres.music

import com.mattorres.music.playback.PlayerRecovery
import java.util.concurrent.ExecutionException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerRecoveryTest {
    @Test
    fun reconnectBackoffStartsImmediatelyThenCaps() {
        assertEquals(0L, PlayerRecovery.delayMs(0))
        assertEquals(350L, PlayerRecovery.delayMs(1))
        assertTrue(PlayerRecovery.delayMs(3) > PlayerRecovery.delayMs(2))
        assertEquals(8_000L, PlayerRecovery.delayMs(PlayerRecovery.MAX_BURST_ATTEMPTS))
        assertEquals(8_000L, PlayerRecovery.delayMs(40))
    }

    @Test
    fun connectionFailureSurfacesTheRealCause() {
        val nested = ExecutionException(
            "controller",
            SecurityException("Session rejected the connection request."),
        )
        assertEquals(
            "SecurityException: Session rejected the connection request.",
            PlayerRecovery.describe(nested),
        )
        assertEquals("Player didn't start.", PlayerRecovery.describe(null))
        assertEquals("IllegalStateException", PlayerRecovery.describe(IllegalStateException()))
    }
}
