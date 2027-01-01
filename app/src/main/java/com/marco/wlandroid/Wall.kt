package com.marco.wlandroid

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

// =====================================================================
//  Sfondo gestito da MLauncher
// =====================================================================

/**
 * Come è disegnato lo sfondo sullo schermo: serve agli elementi in vetro per sapere
 * quale pezzo di immagine c'è dietro di loro.
 */
class WallRender(
    val bmp: ImageBitmap,
    val screenW: Float,
    val screenH: Float,
    val parallax: Boolean,
    /** l'immagine si vede solo dentro le tile, come su Windows Phone 8.1 */
    val tilesOnly: Boolean = false,
    private val scrollOf: () -> Float
) {
    /** posizione (nella finestra) dell'angolo in alto a sinistra dell'area dove è disegnato lo sfondo */
    var origin by mutableStateOf(Offset.Zero)
    private val tall = if (tilesOnly && parallax) 1.14f else 1f
    val scale = max(screenW * (if (parallax) WALL_WIDE else 1f) / bmp.width, screenH * tall / bmp.height)
    val dw = bmp.width * scale
    val dh = bmp.height * scale

    /** quanto è scorsa la Start, da 0 a 1 */
    var startScroll: () -> Float = { 0f }

    fun offY(): Float {
        val slack = dh - screenH
        if (tall == 1f) return -slack / 2f
        val travel = minOf(slack, screenH * (tall - 1f))
        return -(slack - travel) / 2f - travel * startScroll().coerceIn(0f, 1f)
    }

    private val blurs = HashMap<Int, ImageBitmap>()

    /**
     * Lo sfondo già sfocato, in piccolo (1/8 dello schermo): le tile di vetro ne disegnano un pezzo, invece di rifare
     * la sfocatura ognuna a ogni fotogramma mentre la Start scorre.
     */
    fun blurred(radiusPx: Int): ImageBitmap = blurs.getOrPut(radiusPx) {
        if (blurs.size > 3) blurs.clear()
        smallBlur(bmp.asAndroidBitmap(), (dw / 8f).roundToInt().coerceAtLeast(1), (dh / 8f).roundToInt().coerceAtLeast(1), radiusPx / 8f)
    }

    fun offX(): Float = -(dw - screenW) * (if (parallax) scrollOf().coerceIn(0f, 1f) else 0.5f)
}

/** Rimpicciolisce [src] a [w] x [h] e lo sfoca con tre passate di media: in pratica una sfocatura gaussiana. */
private fun smallBlur(src: Bitmap, w: Int, h: Int, radius: Float): ImageBitmap {
    var b = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
    // si dimezza a passi, così l'immagine piccola non è sgranata
    while (b.width > w * 2 && b.height > h * 2) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
    b = Bitmap.createScaledBitmap(b, w, h, true)
    val px = IntArray(w * h)
    b.getPixels(px, 0, w, 0, 0, w, h)
    val sigma = 0.57735f * radius + 0.5f
    val r = ((sqrt(4f * sigma * sigma + 1f) - 1f) / 2f).roundToInt().coerceAtLeast(1)
    val tmp = IntArray(px.size)
    repeat(3) {
        boxBlur(px, tmp, w, h, r)
        boxBlur(tmp, px, h, w, r)
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(px, 0, w, 0, 0, w, h)
    return out.asImageBitmap()
}

/** Media mobile sulle righe di [a]; il risultato va in [o] con righe e colonne scambiate. */
private fun boxBlur(a: IntArray, o: IntArray, w: Int, h: Int, r: Int) {
    val n = 2 * r + 1
    for (y in 0 until h) {
        var sr = 0
        var sg = 0
        var sb = 0
        val row = y * w
        for (i in -r..r) {
            val p = a[row + i.coerceIn(0, w - 1)]
            sr += p shr 16 and 255
            sg += p shr 8 and 255
            sb += p and 255
        }
        for (x in 0 until w) {
            o[x * h + y] = (255 shl 24) or (sr / n shl 16) or (sg / n shl 8) or (sb / n)
            val p = a[row + (x + r + 1).coerceAtMost(w - 1)]
            val q = a[row + (x - r).coerceAtLeast(0)]
            sr += (p shr 16 and 255) - (q shr 16 and 255)
            sg += (p shr 8 and 255) - (q shr 8 and 255)
            sb += (p and 255) - (q and 255)
        }
    }
}

/** Sfondo corrente (null = sfondo di Android, che il Launcher non può leggere). */
val LocalWall = staticCompositionLocalOf<WallRender?> { null }

fun wallFile(ctx: android.content.Context) = File(ctx.filesDir, "wallpaper.jpg")

/** Immagine originale dello sfondo, per poterla ritagliare di nuovo. */
fun wallSrcFile(ctx: android.content.Context) = File(ctx.filesDir, "wallpaper_src.jpg")

/** Lo sfondo è più largo dello schermo per la parallasse. */
const val WALL_WIDE = 1.22f

/** Decodifica un'immagine ridimensionandola alla misura utile per lo schermo. */
fun decodeScaled(open: () -> java.io.InputStream?, maxSide: Int): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, o) }
    if (o.outWidth <= 0 || o.outHeight <= 0) return null
    var sample = 1
    while (max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val bm = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    val big = max(bm.width, bm.height)
    if (big <= maxSide) return bm
    val k = maxSide.toFloat() / big
    return Bitmap.createScaledBitmap(bm, (bm.width * k).roundToInt(), (bm.height * k).roundToInt(), true)
}

/** Sfondi inclusi, disegnati al volo (niente immagini nell'APK). */
val BUILTIN_WALLS = listOf(
    "aurora" to "Aurora",
    "ocean" to "Oceano",
    "sunset" to "Tramonto",
    "night" to "Notte",
    "mint" to "Menta",
    "candy" to "Pastello"
)

fun builtinWall(key: String, w: Int, h: Int): Bitmap {
    val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bm)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val (bg, blobs) = when (key) {
        "ocean" -> intArrayOf(0xFF03224C.toInt(), 0xFF0B5FA5.toInt()) to listOf(
            Triple(0.2f, 0.25f, 0xFF19C3E6.toInt()), Triple(0.85f, 0.55f, 0xFF2A6CFF.toInt()), Triple(0.35f, 0.9f, 0xFF00E0B0.toInt())
        )
        "sunset" -> intArrayOf(0xFF3B0A45.toInt(), 0xFFFF6A3D.toInt()) to listOf(
            Triple(0.25f, 0.3f, 0xFFFF2E7E.toInt()), Triple(0.8f, 0.65f, 0xFFFFB347.toInt()), Triple(0.4f, 0.95f, 0xFFFF7A00.toInt())
        )
        "night" -> intArrayOf(0xFF05060F.toInt(), 0xFF1A1440.toInt()) to listOf(
            Triple(0.3f, 0.2f, 0xFF4B2BFF.toInt()), Triple(0.75f, 0.6f, 0xFF8E2DE2.toInt()), Triple(0.2f, 0.85f, 0xFF0B3D91.toInt())
        )
        "mint" -> intArrayOf(0xFFE8FFF6.toInt(), 0xFF9BE7C4.toInt()) to listOf(
            Triple(0.2f, 0.3f, 0xFF4FD1A5.toInt()), Triple(0.85f, 0.5f, 0xFFB6F2FF.toInt()), Triple(0.5f, 0.9f, 0xFF2BB673.toInt())
        )
        "candy" -> intArrayOf(0xFFFFF1F7.toInt(), 0xFFE7E3FF.toInt()) to listOf(
            Triple(0.25f, 0.25f, 0xFFFFA8D2.toInt()), Triple(0.8f, 0.55f, 0xFFA8C8FF.toInt()), Triple(0.35f, 0.9f, 0xFFC9A8FF.toInt())
        )
        else -> intArrayOf(0xFF061423.toInt(), 0xFF0E3B3A.toInt()) to listOf(
            Triple(0.25f, 0.3f, 0xFF27F5A6.toInt()), Triple(0.8f, 0.45f, 0xFF3A7BFF.toInt()), Triple(0.45f, 0.85f, 0xFFB14BFF.toInt())
        )
    }
    p.shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), bg[0], bg[1], Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    for ((x, y, col) in blobs) {
        val r = max(w, h) * 0.55f
        p.shader = RadialGradient(w * x, h * y, r, col, col and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(w * x, h * y, r, p)
    }
    return bm
}

/** Il pezzo di sfondo che sta dietro a un elemento con l'angolo in [at] (sullo schermo); [soft]: la versione sfocata. */
fun DrawScope.wallPiece(w: WallRender, at: Offset, soft: ImageBitmap?, dim: Float) {
    val b = soft ?: w.bmp
    clipRect {
        withTransform({
            translate(w.origin.x + w.offX() - at.x, w.origin.y + w.offY() - at.y)
            scale(w.dw / b.width, w.dh / b.height, Offset.Zero)
        }) { drawImage(b) }
    }
    if (dim > 0f) drawRect(Color.Black.copy(alpha = dim.coerceAtMost(1f)))
}

/** Lo sfondo disegnato dietro la Home: parallasse, sfocatura e oscuramento. */
@Composable
fun WallpaperLayer(w: WallRender, dim: Float, blur: Dp) {
    Canvas(Modifier.fillMaxSize().then(if (blur > 0.dp) Modifier.blur(blur) else Modifier)) {
        drawImage(
            w.bmp,
            dstOffset = IntOffset(w.offX().roundToInt(), w.offY().roundToInt()),
            dstSize = IntSize(w.dw.roundToInt(), w.dh.roundToInt())
        )
        if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
    }
}

// =====================================================================
//  Liquid Glass
// =====================================================================

/** Lente sui bordi con leggera dispersione dei colori (AGSL, Android 13+). */
private const val LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float depth;

float sdRound(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fc) {
    float2 c = size * 0.5;
    float2 p = fc - c;
    float d = sdRound(p, c, radius);
    float band = min(min(size.x, size.y) * 0.5, radius * 1.4 + 10.0);
    float t = clamp(1.0 + d / band, 0.0, 1.0);
    float2 g = float2(
        sdRound(p + float2(1.0, 0.0), c, radius) - sdRound(p - float2(1.0, 0.0), c, radius),
        sdRound(p + float2(0.0, 1.0), c, radius) - sdRound(p - float2(0.0, 1.0), c, radius)
    );
    float2 n = g / max(length(g), 0.0001);
    float2 off = -n * depth * t * t;
    half4 col;
    col.r = content.eval(fc + off).r;
    col.g = content.eval(fc + off * 0.9).g;
    col.b = content.eval(fc + off * 0.8).b;
    col.a = 1.0;
    return col;
}
"""

/**
 * Vetro: dietro l'elemento si vede lo sfondo sfocato (e, con [lens], piegato ai bordi come da una lente).
 * Va messo come primo figlio di un Box: riempie il Box e sta sotto al contenuto.
 * Senza sfondo (o prima di Android 12) è un vetro imitato con velature e bordo.
 */
@Composable
fun GlassLayer(
    corner: Dp,
    shape: Shape,
    modifier: Modifier = Modifier.fillMaxSize(),
    tint: Color = Color.Unspecified,
    tintAlpha: Float = 0.18f,
    blurDp: Float = 14f,
    lens: Boolean = true,
    veil: Float = 0.08f,
    rim: Boolean = true
) {
    val wall = LocalWall.current
    val dark = GlassUi.darkText
    val density = LocalDensity.current
    var pos by remember { mutableStateOf(Offset.Zero) }
    val shader = remember {
        if (Build.VERSION.SDK_INT >= 33) try { android.graphics.RuntimeShader(LENS_AGSL) } catch (e: Exception) { null } else null
    }
    val cornerPx = with(density) { corner.toPx() }
    val blurPx = with(density) { blurDp.dp.toPx() }.coerceAtLeast(0.1f)
    val depthPx = with(density) { 10.dp.toPx() }
    val rimPx = with(density) { 1.2.dp.toPx() }
    Box(modifier.onGloballyPositioned { pos = it.positionInRoot() }) {
        // 1) pezzo di sfondo sfocato / piegato
        if (wall != null) {
            val soft = remember(wall, blurPx.roundToInt()) { wall.blurred(blurPx.roundToInt()) }
            val bend = lens && shader != null && Build.VERSION.SDK_INT >= 33
            Canvas(
                Modifier.fillMaxSize().graphicsLayer {
                    clip = true
                    this.shape = shape
                    if (bend && shader != null && Build.VERSION.SDK_INT >= 33 && size.width > 1f) {
                        shader.setFloatUniform("size", size.width, size.height)
                        shader.setFloatUniform("radius", cornerPx.coerceAtMost(size.minDimension / 2f))
                        shader.setFloatUniform("depth", depthPx)
                        renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
                    }
                }
            ) {
                withTransform({
                    translate(wall.origin.x + wall.offX() - pos.x, wall.origin.y + wall.offY() - pos.y)
                    scale(wall.dw / soft.width, wall.dh / soft.height, Offset.Zero)
                }) { drawImage(soft) }
            }
        }
        // 2) velatura, tinta, riflesso e bordo luminoso (non sfocati)
        Canvas(Modifier.fillMaxSize().graphicsLayer { clip = true; this.shape = shape }) {
            if (wall != null) {
                drawRect((if (dark) Color.White else Color.Black).copy(alpha = veil))
            } else {
                drawRect(Color.White.copy(alpha = 0.16f))
            }
            if (tint != Color.Unspecified) drawRect(tint.copy(alpha = tintAlpha))
            drawRect(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.26f),
                    0.45f to Color.White.copy(alpha = 0.04f),
                    1f to Color.White.copy(alpha = 0.10f)
                )
            )
        }
        if (rim) Canvas(Modifier.fillMaxSize()) {
            val r = cornerPx.coerceAtMost(size.minDimension / 2f)
            val outline = Path().apply {
                when (val o = shape.createOutline(size, androidx.compose.ui.unit.LayoutDirection.Ltr, density)) {
                    is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(o.rect)
                    is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(o.roundRect)
                    is androidx.compose.ui.graphics.Outline.Generic -> addPath(o.path)
                }
            }
            drawPath(
                outline,
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.85f),
                    0.35f to Color.White.copy(alpha = 0.12f),
                    0.7f to Color.White.copy(alpha = 0.08f),
                    1f to Color.White.copy(alpha = 0.55f),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                ),
                style = Stroke(rimPx)
            )
        }
    }
}
