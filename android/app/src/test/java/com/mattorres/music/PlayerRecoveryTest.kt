package com.mattorres.music

import com.mattorres.music.playback.PlayerRecovery
import java.io.IOException
import java.util.concurrent.ExecutionException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PlayerRecoveryTest {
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
        assertEquals("Unknown player error.", PlayerRecovery.describe(null))
        assertEquals("IllegalStateException", PlayerRecovery.describe(IllegalStateException()))
    }

    @Test
    fun filePlaybackErrorNamesTheSongAndTheRealReason() {
        val detail = PlayerRecovery.describePlayback(
            errorCodeName = "ERROR_CODE_IO_FILE_NOT_FOUND",
            message = "Source error",
            cause = IOException("No such file"),
            title = "Testify",
        )
        assertEquals(
            "Couldn't play Testify. ERROR_CODE_IO_FILE_NOT_FOUND: Source error",
            detail,
        )
        assertFalse(detail.contains("Player didn't start"))
    }

    @Test
    fun playbackErrorFallsBackToTheCauseWhenTheMessageIsBlank() {
        assertEquals(
            "IOException: Permission denied",
            PlayerRecovery.describePlayback(
                errorCodeName = null,
                message = "  ",
                cause = IOException("Permission denied"),
                title = null,
            ),
        )
    }
}
