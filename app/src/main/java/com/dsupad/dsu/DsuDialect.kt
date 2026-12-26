package com.dsupad.dsu

/**
 * DSU programs disagree about the order of the face buttons and about which way the sensor axes point, so the player
 * picks the one they use. The names are what Settings stores.
 */
enum class DsuDialect {
    /**
     * Native game ports with DSU input. They read the face buttons, from the highest bit, as top, right, bottom,
     * left, and the motion axes as right, forward, up.
     */
    NATIVE,

    /** Most emulators: left, bottom, right, top, with up on the second axis. */
    STANDARD;

    /** Puts [buttons] (bits from [Button]) in the order this kind of program reads. */
    fun wire(buttons: Int): Int = if (this == STANDARD) buttons else
        buttons and FACE.inv() or
            swap(buttons, Button.A, Button.B) or swap(buttons, Button.X, Button.Y)

    private fun swap(buttons: Int, a: Button, b: Button) =
        (if (buttons and a.bit != 0) b.bit else 0) or (if (buttons and b.bit != 0) a.bit else 0)

    private companion object {
        val FACE = Button.A.bit or Button.B.bit or Button.X.bit or Button.Y.bit
    }
}
