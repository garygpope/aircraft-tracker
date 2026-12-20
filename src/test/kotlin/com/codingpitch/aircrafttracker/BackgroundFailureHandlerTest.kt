package com.codingpitch.aircrafttracker

import com.codingpitch.aircrafttracker.config.backgroundFailureHandler
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.*

class BackgroundFailureHandlerTest {
    @Test fun `fatal background failures request a process restart including direct memory exhaustion`() {
        for (error in listOf(OutOfMemoryError("direct buffer memory"), IllegalStateException("recorder stopped"))) {
            var exitCode: Int? = null
            backgroundFailureHandler { exitCode = it }.handleException(EmptyCoroutineContext, error)
            assertEquals(1, exitCode)
        }
    }
    @Test fun `normal cancellation does not restart the service`() {
        var terminated = false
        backgroundFailureHandler { terminated = true }.handleException(EmptyCoroutineContext, CancellationException())
        assertFalse(terminated)
    }
}
