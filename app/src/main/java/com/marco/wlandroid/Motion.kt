package com.marco.wlandroid

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Rect
import kotlin.math.pow

/** Curve e durate di MLauncher, prese a loro volta da Launcher3 / Lawnchair (Apache 2.0). */
internal object Motion {
    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Decelerate15 = Easing { 1f - (1f - it).pow(3f) }

    const val REORDER = 150

    /** Quanto si sposta chi sta per fare posto, in frazione di casella. */
    const val HINT = 0.08f

    /** Molla delle tile che scivolano nel posto nuovo: se la meta cambia a metà, il movimento continua. */
    val slide = spring(dampingRatio = 0.78f, stiffness = 520f, visibilityThreshold = Rect.VisibilityThreshold)

    /** Durata del volo di una tile lasciata, in base alla distanza. */
    fun dropMs(distancePx: Float): Int =
        (500 * Decelerate15.transform((distancePx / 800f).coerceIn(0f, 1f))).toInt().coerceAtLeast(100)
}

/** Vibrazioni leggere, come in MLauncher (seguono l'impostazione di sistema). */
internal object Haptics {
    fun press(v: View) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    fun tick(v: View) { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun confirm(v: View) { v.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
}
