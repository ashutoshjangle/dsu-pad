package com.dsupad.dsu

/**
 * Turns the phone's motion timestamps into the ones a [DsuDialect.NATIVE] game gets, which run a little behind.
 *
 * The game ties the phone's clock to its own at the first packet. A timestamp ahead of that gives it no motion for a
 * frame, one 5 ms ahead makes it start motion over (the aim re-centres), and it ignores motion that is 200 ms behind.
 * A first packet that was late, or a phone clock that runs fast, would put every later one ahead. So:
 * - For [SETTLE_US] timestamps are true, and each faster packet makes the game tie the clocks again, more closely.
 * - Then they fall [trailUs] behind, which leaves room for the clocks to drift apart.
 * - After [renewUs] the tie is made again, at a moment when nothing is pressed and the phone is still.
 */
class ClientClock(private val trailUs: Long = 20_000, private val renewUs: Long = 300_000_000) {
    private var tiedUs = 0L
    private var backUs = 0L
    private var restarts = 0
    private var lastUs = 0L
    private var lastOut = 0L

    /** Motion starts over in the game when [restarts] changes, and may do so when [idle]. 0 (no motion) stays 0. */
    fun map(timestampUs: Long, restarts: Int, idle: Boolean): Long {
        if (timestampUs == 0L) return 0
        if (timestampUs == lastUs) return lastOut
        if (tiedUs == 0L) tiedUs = timestampUs
        else if (restarts != this.restarts || idle && timestampUs - tiedUs >= renewUs) {
            // Going back in time is how the game recognises a new clock.
            tiedUs = timestampUs
            backUs += trailUs + STEP_BACK_US
        }
        this.restarts = restarts
        lastUs = timestampUs
        lastOut = timestampUs - backUs - ((timestampUs - tiedUs - SETTLE_US) / RAMP).coerceIn(0, trailUs)
        return lastOut
    }

    private companion object {
        const val STEP_BACK_US = 1_000_000L
        const val SETTLE_US = 500_000L
        const val RAMP = 20
    }
}
