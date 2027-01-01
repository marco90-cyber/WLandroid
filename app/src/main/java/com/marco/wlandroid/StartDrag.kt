package com.marco.wlandroid

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Spostamento e ridimensionamento delle tile, con il comportamento di MLauncher: un gesto solo (pressione lunga e via),
 * la tile resta attaccata al dito, al rilascio vola al suo posto, la cornice di ridimensionamento segue il dito.
 * Le posizioni si leggono solo in fase di disposizione o disegno: muovere il dito non ricompone la Start.
 */

/** Tile in mano. [finger] è il dito nella parte visibile della Start, [grab] il punto in cui la tiene. */
@Stable
internal class Held(val tile: Tile, from: Rect, finger: Offset, scroll: Int) {
    var finger by mutableStateOf(finger)
    val size = Size(from.width, from.height)
    private val grab = Offset(
        (finger.x - from.left).coerceIn(0f, from.width),
        (finger.y + scroll - from.top).coerceIn(0f, from.height)
    )

    /** se la tile non era già sotto il dito (si stava muovendo) ci arriva in un attimo, senza scatti */
    private val gap = Offset(from.left - (finger.x - grab.x), from.top - (finger.y + scroll - grab.y))
    val reach = Animatable(0f)

    /** sagoma che mostra dove cadrà */
    val ghost = Animatable(from, Rect.VectorConverter)

    fun aim(scroll: Int) = Offset(finger.x - grab.x, finger.y + scroll - grab.y)
    fun topLeft(scroll: Int) = aim(scroll) + gap * (1f - reach.value)
}

/** Lati che si muovono trascinando un pallino. */
internal enum class Grip(val x: Float, val y: Float) {
    LEFT(0f, 0.5f), TOP(0.5f, 0f), RIGHT(1f, 0.5f), BOTTOM(0.5f, 1f), CORNER(1f, 1f);

    val movesLeft get() = this == LEFT
    val movesTop get() = this == TOP
    val movesRight get() = this == RIGHT || this == CORNER
    val movesBottom get() = this == BOTTOM || this == CORNER
}

/** Ridimensionamento in corso: la cornice segue il dito, la tile si aggancia alle caselle. */
@Stable
internal class Sizing(val tile: Tile, val rect: Rect, val grip: Grip, private val start: Offset, finger: Offset) {
    var finger by mutableStateOf(finger)

    private fun delta(scroll: Int) = Offset(finger.x - start.x, finger.y + scroll - start.y)

    fun frame(scroll: Int, grid: Grid): Rect {
        val d = delta(scroll)
        val min = grid.cell * 0.6f
        return Rect(
            if (grip.movesLeft) (rect.left + d.x).coerceAtMost(rect.right - min) else rect.left,
            if (grip.movesTop) (rect.top + d.y).coerceAtMost(rect.bottom - min) else rect.top,
            if (grip.movesRight) (rect.right + d.x).coerceAtLeast(rect.left + min) else rect.right,
            if (grip.movesBottom) (rect.bottom + d.y).coerceAtLeast(rect.top + min) else rect.bottom
        )
    }

    /** La tile nella misura di adesso; [minRow]: in alto non si scavalca il divisore della sezione. */
    fun now(scroll: Int, grid: Grid, minRow: Int): Tile {
        val d = delta(scroll)
        val dx = (d.x / grid.step).roundToInt()
        val dy = (d.y / grid.step).roundToInt()
        val t = tile
        val left = if (grip.movesLeft) dx.coerceIn(-t.col, t.w - 1) else 0
        val top = if (grip.movesTop) dy.coerceIn(minOf(0, minRow - t.row), t.h - 1) else 0
        val right = if (grip.movesRight) dx.coerceIn(1 - t.w, maxOf(0, grid.cols - t.col - t.w)) else 0
        val bottom = if (grip.movesBottom) dy.coerceIn(1 - t.h, maxOf(0, MAX_TILE_ROWS - t.h)) else 0
        return t.copy(col = t.col + left, row = t.row + top, w = t.w - left + right, h = t.h - top + bottom)
    }
}

internal const val MAX_TILE_ROWS = 12

/** Cornice appena lasciata: scivola sul bordo della tile e svanisce. */
@Stable
internal class FadingFrame(val from: Rect, val to: Rect) {
    val p = Animatable(0f)
}

/** Stato dei gesti della Start. I campi senza stato sono aggiornati a ogni composizione. */
@Stable
internal class StartCtl(val scroll: ScrollState, private val scope: CoroutineScope, val view: View) {
    /** tile selezionata: le altre si oscurano e compaiono i pallini */
    var selected by mutableStateOf<String?>(null)
    var held by mutableStateOf<Held?>(null)
        private set
    var sizing by mutableStateOf<Sizing?>(null)
        private set
    var fading by mutableStateOf<FadingFrame?>(null)
        private set

    /** tile appena lasciata, in volo verso il suo posto */
    var dropped by mutableStateOf<String?>(null)

    /** casella mostrata durante lo spostamento (le altre tile le hanno già fatto posto) e quella solo accennata */
    var spot by mutableStateOf<Pair<Int, Int>?>(null)
    var hint by mutableStateOf<Pair<Int, Int>?>(null)

    /** posizione e misura sullo schermo di ogni tile, animate */
    val places = HashMap<String, Animatable<Rect, AnimationVector4D>>()

    var moveMode = false
    var locked = false
    var viewport = Size.Zero
    var grid = Grid(BASE_COLUMNS, 1f, 0f, 0f, 0f, 1f)
    var rects: Map<String, Rect> = emptyMap()
    var tiles: Map<String, Tile> = emptyMap()
    var button = 1f
    var canInfo = false
    var canDelete = false
    var onEdit: (Boolean) -> Unit = {}
    var onPlus: () -> Unit = {}
    var onMove: (Tile) -> Unit = {}
    var aim: () -> Pair<Int, Int>? = { null }
    var sized: () -> Tile? = { null }

    val editing: Boolean get() = selected != null || moveMode

    fun content(p: Offset) = Offset(p.x, p.y + scroll.value)

    fun tileAt(p: Offset): String? = rects.entries.lastOrNull { it.value.contains(p) }?.key

    fun canMove(k: String) = !locked && !k.startsWith("gx|")

    /** Centro di un pallino, senza uscire dallo schermo. */
    fun knob(r: Rect, x: Float, y: Float): Offset {
        val m = button * 0.37f
        return Offset(
            (r.left + r.width * x).coerceIn(m, maxOf(m, viewport.width - m)),
            (r.top + r.height * y).coerceAtLeast(m)
        )
    }

    private fun near(p: Offset, c: Offset, size: Float) = abs(p.x - c.x) <= size / 2 && abs(p.y - c.y) <= size / 2

    fun selectedRect(): Rect? = selected?.let { rects[it] }

    /** True se il dito è su uno dei pulsanti (info, elimina, opzioni): ci pensano loro. */
    fun onButton(p: Offset): Boolean {
        val r = selectedRect() ?: return false
        return (canInfo && near(p, knob(r, 0f, 0f), button)) || (canDelete && near(p, knob(r, 1f, 0f), button)) ||
            near(p, knob(r, 0f, 1f), button)
    }

    fun gripAt(p: Offset): Grip? {
        val r = selectedRect() ?: return null
        if (tiles[selected]?.isHeader != false) return null
        return Grip.entries.reversed().firstOrNull {
            near(p, knob(r, it.x, it.y), if (it == Grip.CORNER) button * 1.1f else button * 0.9f)
        }
    }

    // ---------- selezione ----------

    fun pick(k: String) {
        Haptics.press(view)
        selected = k
        onEdit(true)
    }

    fun tap(k: String?) {
        if (moveMode) return
        if (k == null || k == selected) {
            selected = null
            onEdit(false)
        } else {
            Haptics.tick(view)
            selected = k
        }
    }

    // ---------- spostamento ----------

    fun lift(k: String, finger: Offset) {
        val t = tiles[k] ?: return
        val r = rects[k] ?: return
        // parte da dov'è adesso, anche se si stava ancora muovendo; la misura è già quella giusta
        val at = places[k]?.value ?: r
        dropped = null
        fading = null
        val h = Held(t, Rect(at.topLeft, Size(r.width, r.height)), finger, scroll.value)
        spot = null
        hint = null
        held = h
        scope.launch { h.reach.animateTo(1f, tween(Motion.REORDER, easing = Motion.Standard)) }
    }

    fun drop() {
        val h = held ?: return
        val to = aim() ?: (h.tile.col to h.tile.row)
        Haptics.confirm(view)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            places[h.tile.key]?.snapTo(Rect(h.topLeft(scroll.value), h.size))
            dropped = h.tile.key
            if (to.first != h.tile.col || to.second != h.tile.row) onMove(h.tile.copy(col = to.first, row = to.second))
            hint = null
            spot = null
            held = null
        }
    }

    // ---------- ridimensionamento ----------

    fun grab(g: Grip, from: Offset, finger: Offset): Boolean {
        val k = selected ?: return false
        val t = tiles[k] ?: return false
        val r = rects[k] ?: return false
        fading = null
        sizing = Sizing(t, r, g, content(from), finger)
        return true
    }

    fun release() {
        val s = sizing ?: return
        val n = sized() ?: s.tile
        val frame = s.frame(scroll.value, grid)
        if (n != s.tile) {
            Haptics.confirm(view)
            onMove(n)
        }
        sizing = null
        val x = s.rect.left + (n.col - s.tile.col) * grid.step
        val y = s.rect.top + (n.row - s.tile.row) * grid.step
        val f = FadingFrame(frame, Rect(x, y, x + n.w * grid.step - grid.gap, y + n.h * grid.step - grid.gap))
        fading = f
        scope.launch {
            f.p.animateTo(1f, tween(Motion.REORDER, easing = Motion.Standard))
            if (fading === f) fading = null
        }
    }

    /** Tocco sul pallino d'angolo: la misura successiva, come su Windows Phone. */
    fun cycle() {
        val t = selected?.let { tiles[it] } ?: return
        Haptics.tick(view)
        onMove(nextSize(t, grid.cols))
    }

    // ---------- bordi ----------

    /**
     * Quanto tirare la Start verso l'alto (negativo) o il basso mentre il dito è vicino al bordo, da -1 a 1.
     * Conta solo se il dito è andato verso quel bordo: prendendo una tile già in fondo la Start non scappa.
     */
    fun edgePull(startY: Float, zone: Float, slop: Float): Float {
        val y = held?.finger?.y ?: sizing?.takeIf { it.grip.movesTop || it.grip.movesBottom }?.finger?.y ?: return 0f
        val up = (zone - y) / zone
        val down = (y - (viewport.height - zone)) / zone
        return when {
            up > 0f && y < startY - slop -> -up.coerceAtMost(1f)
            down > 0f && y > startY + slop -> down.coerceAtMost(1f)
            else -> 0f
        }
    }
}

private enum class First { TAP, MOVE, LOST }

/**
 * Tutti i gesti di modifica, in un posto solo che non si muove con le tile. Letti nel primo passaggio: quando una tile
 * è presa, i movimenti non arrivano più ai widget, allo scorrimento né alle pagine.
 */
internal suspend fun PointerInputScope.startGestures(ctl: StartCtl) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val at = ctl.content(down.position)
    if (ctl.onButton(at)) return@awaitEachGesture
    val grip = ctl.gripAt(at)
    if (grip != null) {
        down.consume()
        resize(ctl, down, grip)
        return@awaitEachGesture
    }
    val hit = ctl.tileAt(at)
    val editing = ctl.editing
    // in modifica i tocchi non arrivano alle tile (e ai widget), ma lo scorrimento sì
    if (editing && hit != null) down.consume()
    val ready = hit != null && ctl.canMove(hit) && (ctl.moveMode || hit == ctl.selected)
    val slop = viewConfiguration.touchSlop
    var last = down.position
    val first = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var r: First? = null
        while (r == null) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull { it.id == down.id }
            if (c == null || ev.changes.count { it.pressed } > 1) {
                r = First.LOST
            } else {
                last = c.position
                if (!c.pressed) {
                    if (editing) c.consume()
                    r = First.TAP
                } else if ((c.position - down.position).getDistance() > slop) {
                    if (ready) c.consume()
                    r = First.MOVE
                }
            }
        }
        r
    }
    when (first) {
        First.TAP -> if (editing) ctl.tap(hit)
        First.MOVE -> if (ready && hit != null) carry(ctl, down.id, hit, last, 0f)
        First.LOST -> Unit
        // pressione lunga
        null -> if (hit != null) {
            val movable = ctl.canMove(hit)
            if (!editing && hit == ADD_KEY) {
                ctl.onPlus()
            } else if (movable) {
                if (ctl.moveMode || hit == ctl.selected) Haptics.press(ctl.view) else ctl.pick(hit)
            }
            // senza alzare il dito: se si muove, la tile parte con lui
            carry(ctl, down.id, hit.takeIf { movable && (editing || it != ADD_KEY) }, last, slop)
        }
    }
}

/** Segue il dito fino a quando si alza; oltre [slop] la tile [key] si solleva. */
private suspend fun AwaitPointerEventScope.carry(ctl: StartCtl, id: PointerId, key: String?, from: Offset, slop: Float) {
    var lifted = false
    if (key != null && slop == 0f) {
        ctl.lift(key, from)
        lifted = true
    }
    try {
        while (true) {
            val c = next(id) ?: break
            c.consume()
            if (!c.pressed) break
            if (!lifted && key != null && (c.position - from).getDistance() > slop) {
                ctl.lift(key, c.position)
                lifted = true
            }
            if (lifted) ctl.held?.finger = c.position
        }
    } finally {
        if (lifted) ctl.drop()
    }
}

private suspend fun AwaitPointerEventScope.resize(ctl: StartCtl, down: PointerInputChange, grip: Grip) {
    var started = false
    var tapped = false
    try {
        while (true) {
            val c = next(down.id) ?: break
            c.consume()
            if (!c.pressed) {
                tapped = !started
                break
            }
            if (!started && (c.position - down.position).getDistance() > viewConfiguration.touchSlop / 2) {
                started = ctl.grab(grip, down.position, c.position)
            }
            if (started) ctl.sizing?.finger = c.position
        }
    } finally {
        if (started) ctl.release()
    }
    if (tapped && grip == Grip.CORNER) ctl.cycle()
}

private suspend fun AwaitPointerEventScope.next(id: PointerId): PointerInputChange? =
    awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id }
