package com.dsupad

import android.os.Process
import android.os.SystemClock
import com.dsupad.dsu.DsuMotion
import com.dsupad.dsu.DsuServer
import com.dsupad.dsu.PadReport
import com.dsupad.input.MotionSource
import com.dsupad.input.PadState
import kotlin.concurrent.thread

/** A running server with the thread that feeds it. [motion] is null when motion is off or missing. */
class PadSession(
    private val server: DsuServer,
    private val state: PadState,
    private val motion: MotionSource?,
) : AutoCloseable {
    val clientCount get() = server.clientCount

    @Volatile private var running = true
    private val sender = thread(name = "dsu-send") {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
        motion?.start()
        var last = MotionSource.Sample(DsuMotion.NONE, 0, 0)
        var held = false
        while (running) {
            // With motion, packets follow the gyro readings. Without it (or if readings stop) they keep a steady rate,
            // and the unchanged timestamp tells the client there is no new motion.
            if (motion != null) motion.await(MOTION_WAIT_MS)?.let { last = it }
            else SystemClock.sleep(BUTTON_PERIOD_MS)
            val pad = state.take()
            if (!held && pad.buttons != 0) {
                // The first press shows how the player holds the phone.
                held = true
                motion?.reset()
            }
            server.send(
                PadReport(
                    pad.buttons, pad.leftX, pad.leftY, pad.rightX, pad.rightY, last.motion, last.timestampUs, last.restarts,
                ),
            )
        }
    }

    override fun close() {
        running = false
        sender.join(500)
        motion?.stop()
        server.close()
    }

    private companion object {
        const val MOTION_WAIT_MS = 50L
        const val BUTTON_PERIOD_MS = 8L
    }
}
