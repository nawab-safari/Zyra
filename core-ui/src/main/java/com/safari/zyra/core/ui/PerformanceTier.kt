package com.safari.zyra.core.ui

import android.app.ActivityManager
import android.content.Context
import android.os.Build

enum class PerformanceTier {
    BASIC, MID, HIGH;

    val allowsBlur: Boolean get() = this != BASIC
    val allowsParticles: Boolean get() = this == HIGH
    val usesSimpleMotion: Boolean get() = this == BASIC

    companion object {
        fun current(context: Context): PerformanceTier {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (manager?.isLowRamDevice == true) return BASIC
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> HIGH
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> MID
                else -> BASIC
            }
        }
    }
}
