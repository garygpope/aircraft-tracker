package com.codingpitch.aircrafttracker.config

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import org.slf4j.LoggerFactory

/** Never leave the HTTP server looking healthy after an essential background task dies. */
internal fun backgroundFailureHandler(terminate: (Int) -> Unit = { Runtime.getRuntime().halt(it) }) =
    CoroutineExceptionHandler { _, failure ->
        if (failure !is CancellationException) {
            try {
                LoggerFactory.getLogger("BackgroundTasks").error(
                    "Essential background task stopped; exiting so the service manager can restart the tracker", failure)
            } finally {
                // Avoid shutdown-hook locks or further memory allocation after a VM error.
                terminate(1)
            }
        }
    }
