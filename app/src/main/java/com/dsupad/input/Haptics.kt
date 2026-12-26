package com.dsupad.input

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator

enum class HapticStrength { OFF, LIGHT, MEDIUM, STRONG }

/**
 * Short clicks from the vibration motor. They are sent as game vibration, so they work with Android's own touch
 * feedback switched off, and are kept short so they hardly shake the gyroscope.
 */
class Haptics(context: Context) {
    private val vibrator = context.getSystemService(Vibrator::class.java)
    val available get() = vibrator.hasVibrator()
    var strength = HapticStrength.MEDIUM

    /** A button went down. */
    fun press() = play(strength)

    /** A stick reached its edge. */
    fun edge() = play(if (strength == HapticStrength.OFF) HapticStrength.OFF else HapticStrength.LIGHT)

    private fun play(level: HapticStrength) {
        if (level == HapticStrength.OFF || !available) return
        val effect = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(
            when (level) {
                HapticStrength.LIGHT -> VibrationEffect.EFFECT_TICK
                HapticStrength.STRONG -> VibrationEffect.EFFECT_HEAVY_CLICK
                else -> VibrationEffect.EFFECT_CLICK
            },
        ) else when (level) {
            HapticStrength.LIGHT -> VibrationEffect.createOneShot(10, 80)
            HapticStrength.STRONG -> VibrationEffect.createOneShot(25, 255)
            else -> VibrationEffect.createOneShot(16, 160)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
        }
    }
}
