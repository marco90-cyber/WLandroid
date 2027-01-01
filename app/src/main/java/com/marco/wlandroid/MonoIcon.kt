package com.marco.wlandroid

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.abs

/** Lato in pixel delle icone: abbastanza grandi da restare nitide sulle tile medie. */
const val ICON_PX = 192

/** Disegna un livello di un'icona adattiva: la parte visibile sono i 72dp centrali su 108. */
private fun drawLayer(d: Drawable, c: Canvas) {
    val m = ICON_PX / 4
    d.setBounds(-m, -m, ICON_PX + m, ICON_PX + m)
    d.draw(c)
}

/**
 * Icona bianca in stile Windows Phone. Usa il livello monocromatico dell'app (Android 13+);
 * se non c'è, ricava il simbolo da ciò che si stacca dallo sfondo dell'icona.
 * null = non si ottiene un simbolo leggibile, si tiene l'icona a colori.
 */
fun monoIcon(d: Drawable): ImageBitmap? = try {
    val a = d as? AdaptiveIconDrawable
    val own = if (Build.VERSION.SDK_INT >= 33) a?.monochrome else null
    when {
        own != null -> {
            val b = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
            val layer = own.mutate()
            layer.setTint(Color.WHITE)
            drawLayer(layer, Canvas(b))
            b.asImageBitmap()
        }
        a?.foreground != null && a.background != null -> {
            val b = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val n = ICON_PX * ICON_PX
            val back = IntArray(n)
            val full = IntArray(n)
            drawLayer(a.background, c)
            b.getPixels(back, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
            drawLayer(a.foreground, c)
            b.getPixels(full, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
            if (glyphMask(full, back)) {
                b.setPixels(full, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
                b.asImageBitmap()
            } else {
                null
            }
        }
        else -> null
    }
} catch (e: Exception) {
    null
}

/**
 * Trasforma [full] in un simbolo bianco la cui opacità è la differenza dallo sfondo [back].
 * Restituisce false se il simbolo è quasi vuoto o riempie quasi tutta l'icona.
 */
internal fun glyphMask(full: IntArray, back: IntArray): Boolean {
    val diff = IntArray(full.size)
    var max = 0
    for (i in full.indices) {
        val p = full[i]
        val q = back[i]
        val v = maxOf(
            abs((p shr 16 and 255) - (q shr 16 and 255)),
            abs((p shr 8 and 255) - (q shr 8 and 255)),
            abs((p and 255) - (q and 255))
        )
        diff[i] = v
        if (v > max) max = v
    }
    if (max < 40) return false
    val low = max * 0.15f // sotto questa soglia sono ombre leggere
    val high = max * 0.6f
    var covered = 0
    for (i in full.indices) {
        val al = (((diff[i] - low) / (high - low)).coerceIn(0f, 1f) * 255f).toInt()
        if (al > 128) covered++
        full[i] = (al shl 24) or 0xFFFFFF
    }
    val share = covered.toFloat() / full.size
    return share in 0.03f..0.62f
}
