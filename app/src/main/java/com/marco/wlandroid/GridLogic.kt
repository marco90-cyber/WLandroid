package com.marco.wlandroid

import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Le regole della Start, senza interfaccia: dove stanno le tile, chi si sposta per fare posto e dove torna.
 * Sono coperte dai test in app/src/test.
 */

enum class TileSize(val w: Int, val h: Int) {
    SMALL(1, 1), MEDIUM(2, 2), WIDE(4, 2), LARGE(4, 4)
}


/** key = "pkg/class" for apps, "live:clock" for the live clock tile. */
data class Tile(
    val key: String,
    val w: Int,
    val h: Int,
    val color: Int? = null,
    val label: String? = null,
    /** Posizione sulla griglia (colonna, riga). -1 = da assegnare. */
    val col: Int = -1,
    val row: Int = -1,
    /**
     * Posto "di casa" di una tile spinta via da un'altra: ci torna appena si libera. -1 = è già a casa.
     * La riga è contata come se nessun divisore sopra di lei fosse stato spinto.
     */
    val homeCol: Int = -1,
    val homeRow: Int = -1
) {
    /** Classe di dimensione usata dai contenuti per scegliere font e layout. */
    val size: TileSize
        get() = when {
            w == 1 && h == 1 -> TileSize.SMALL
            w * h <= 4 -> TileSize.MEDIUM
            else -> TileSize.WIDE
        }

    /** Etichetta di sezione a tutta larghezza (key = "hdr:Titolo"). */
    val isHeader: Boolean get() = key.startsWith("hdr:")
}

const val BASE_COLUMNS = 4

/** Colonne attualmente disponibili: 4 in verticale, di più in orizzontale a tutto schermo. */
var COLUMNS = 4

fun isSpecialKey(k: String): Boolean =
    listOf("sys:", "hdr:", "live:", "widget:", "act:", "link:", "contact:", "cube:", "group:").any { k.startsWith(it) }

/** Nome visibile di un divisore: key = "hdr:<uid>|<nome>" oppure "hdr:<nome>". */
fun headerName(key: String): String {
    val r = key.removePrefix("hdr:")
    return if (r.contains('|')) r.substringAfter('|') else r
}

const val ADD_KEY = "sys:add"

/** Assegna le posizioni mancanti e garantisce che la tile "+" sia sempre presente. */
fun withAddTile(l: List<Tile>): List<Tile> {
    val a = if (l.any { it.col < 0 || it.row < 0 }) autoPlace(l) else l
    if (a.any { it.key == ADD_KEY }) return a
    val bottom = a.maxOfOrNull { it.row + it.h } ?: 0
    return a + Tile(ADD_KEY, 1, 1, col = 0, row = bottom)
}

// ---------- Griglia libera: ogni tile ha la propria posizione ----------

private fun isFree(others: List<Tile>, col: Int, row: Int, w: Int, h: Int): Boolean =
    others.none { it.col < col + w && col < it.col + it.w && it.row < row + h && row < it.row + it.h }

/** Primo spazio libero (colonna, riga), cercando per righe a partire da (fromCol, fromRow). */
fun findFree(others: List<Tile>, w: Int, h: Int, fromRow: Int, fromCol: Int, cols: Int = COLUMNS): Pair<Int, Int> {
    var r = fromRow
    var c = fromCol
    while (true) {
        if (c + w > cols && c > 0) {
            r++
            c = 0
            continue
        }
        if (isFree(others, c, r, w, h)) return c to r
        c++
    }
}

fun overlaps(a: Tile, b: Tile): Boolean =
    a.col < b.col + b.w && b.col < a.col + a.w && a.row < b.row + b.h && b.row < a.row + a.h

/**
 * Assegna una posizione alle tile che non ce l'hanno, nell'ordine della lista (come il vecchio
 * impilamento): un divisore va su una riga nuova e le tile successive ripartono sotto di esso.
 */
fun autoPlace(tiles: List<Tile>): List<Tile> {
    val out = ArrayList<Tile>(tiles.size)
    val occ = ArrayList<Tile>()
    var baseRow = 0
    for (t in tiles) {
        val placed = when {
            t.col >= 0 && t.row >= 0 -> t
            t.isHeader -> {
                val bottom = occ.maxOfOrNull { it.row + it.h } ?: 0
                val (c, r) = findFree(occ, t.w, t.h, maxOf(bottom, baseRow), 0)
                t.copy(col = c, row = r)
            }
            else -> {
                val (c, r) = findFree(occ, t.w, t.h, baseRow, 0)
                t.copy(col = c, row = r)
            }
        }
        if (placed.isHeader) baseRow = placed.row + 1
        out.add(placed)
        occ.add(placed)
    }
    return out
}

// ---------- Spostamenti ----------

private val byPlace = compareBy<Tile>({ it.row }, { it.col })

private val Tile.wantCol get() = if (homeCol >= 0) homeCol else col
private val Tile.wantRow get() = if (homeRow >= 0) homeRow else row

/** La tile in un altro punto, ricordando dove vuole stare davvero. */
private fun Tile.to(c: Int, r: Int, wc: Int = wantCol, wr: Int = wantRow): Tile =
    if (wc == c && wr == r) copy(col = c, row = r, homeCol = -1, homeRow = -1)
    else copy(col = c, row = r, homeCol = wc, homeRow = wr)

/** Di quante righe è stato spinto in basso il divisore della sezione che contiene la riga [row]. */
private fun sectionShift(tiles: List<Tile>, row: Int): Int =
    tiles.filter { it.isHeader && it.row < row }.maxByOrNull { it.row }?.let { it.row - it.wantRow } ?: 0

/** [moved] ha la precedenza: le tile che la sovrappongono scendono, e con un divisore scende la sua sezione. */
private fun pushAround(others: List<Tile>, moved: Tile): List<Tile> {
    val settled = ArrayList<Tile>(others.size + 1)
    settled.add(moved)
    var shift = 0
    for (x in others.sortedWith(byPlace)) {
        var cur = x.copy(row = x.row + shift)
        while (true) {
            val hit = settled.firstOrNull { overlaps(cur, it) } ?: break
            cur = cur.copy(row = hit.row + hit.h)
        }
        if (x.isHeader) shift = maxOf(shift, cur.row - x.row)
        settled.add(x.to(x.col, cur.row))
    }
    return settled
}

/** Riporta verso casa le tile spinte via, per quanto c'è posto: un divisore non scavalca la sezione che ha sopra. */
private fun settleBack(tiles: List<Tile>, cols: Int, fixed: String? = null): List<Tile> {
    if (tiles.none { it.homeRow >= 0 }) return tiles
    var cur = tiles
    repeat(12) {
        val l = cur.sortedWith(byPlace).toMutableList()
        var shift = 0
        var minRow = 0
        var bottom = 0
        var changed = false
        for (i in l.indices) {
            val t = l[i]
            var n = t
            if (t.homeRow >= 0 && t.key != fixed) {
                val c = if (t.homeCol in 0..(cols - t.w)) t.homeCol else t.col
                var r = maxOf(t.homeRow + shift, if (t.isHeader) bottom else minRow)
                while (r < t.row || (r == t.row && c != t.col)) {
                    if (l.indices.none { it != i && overlaps(l[it], t.copy(col = c, row = r)) }) {
                        n = t.to(c, r)
                        changed = true
                        break
                    }
                    r++
                }
            }
            l[i] = n
            bottom = maxOf(bottom, n.row + n.h)
            if (n.isHeader) {
                shift = n.row - n.wantRow
                minRow = n.row + 1
            }
        }
        cur = l
        if (!changed) return cur
    }
    return cur
}

/**
 * Disposizione da mostrare con [cols] colonne: nessuna sovrapposizione (ha la precedenza la prima della lista),
 * divisori a tutta larghezza, tile spinte via il più vicino possibile a casa loro.
 */
fun shownLayout(tiles: List<Tile>, cols: Int = COLUMNS): List<Tile> {
    if (tiles.isEmpty()) return tiles
    val fit = tiles.map { t ->
        if (t.isHeader) {
            t.copy(col = 0, w = cols)
        } else {
            val w = minOf(t.w, cols)
            val c = t.col.coerceIn(0, cols - w)
            if (c == t.col) t.copy(w = w) else t.copy(w = w).to(c, t.row)
        }
    }
    val clash = fit.indices.any { i -> (0 until i).any { overlaps(fit[i], fit[it]) } }
    return settleBack(if (clash) pushAround(fit.drop(1), fit[0]) else fit, cols)
}

/** La disposizione senza la tile [key]: chi era stato spinto da lei torna a posto; la riga di un divisore si chiude. */
fun liftTile(shown: List<Tile>, key: String, cols: Int = COLUMNS): List<Tile> {
    val t = shown.firstOrNull { it.key == key } ?: return shown
    val others = shown.filter { it.key != key }
    if (!t.isHeader) return settleBack(others, cols)
    // chi stava sotto questo divisore ora dipende da quello prima: stessa distanza, una riga più su
    val d = (t.row - t.wantRow) - sectionShift(others, t.row) - 1
    return settleBack(
        others.map { if (it.row > t.row) it.to(it.col, it.row - 1, it.wantCol, maxOf(0, it.wantRow + d)) else it },
        cols
    )
}

/** Mette [t] (con la posizione e la misura volute) in una disposizione che non la contiene: le altre le fanno spazio. */
fun placeTile(base: List<Tile>, t: Tile, cols: Int = COLUMNS): List<Tile> {
    val s = sectionShift(base, t.row)
    val moved = t.to(t.col, t.row, t.col, t.row - s)
    // un divisore si apre una riga tutta sua
    val others = if (!t.isHeader) base
    else base.map { if (it.row >= t.row) it.to(it.col, it.row + 1, it.wantCol, it.wantRow + 1) else it }
    return settleBack(pushAround(others, moved), cols, fixed = t.key)
}

/** True se lasciando [t] lì qualche altra tile deve spostarsi. */
fun needsRoom(base: List<Tile>, t: Tile): Boolean = base.any { it.key != t.key && overlaps(it, t) }

/**
 * Riporta nelle tile salvate la disposizione mostrata. Le misure ridotte solo per stare nello schermo di adesso
 * non si salvano, tranne quella di [changed]; le tile di app non disponibili restano come sono.
 */
fun commitLayout(saved: List<Tile>, shown: List<Tile>, changed: String? = null): List<Tile> {
    val by = shown.associateBy { it.key }
    return saved.map { s ->
        val n = by[s.key] ?: return@map s
        if (n.key == changed && !n.isHeader) n else n.copy(w = s.w)
    }
}

/** Toglie una tile: chi era stato spinto da lei torna al suo posto. [visible]: quelle che si vedono adesso. */
fun withoutTile(tiles: List<Tile>, key: String, visible: List<Tile> = tiles): List<Tile> =
    commitLayout(tiles.filter { it.key != key }, liftTile(shownLayout(visible), key))

/** Aggiunge una nuova tile nel primo spazio libero a partire dal "+", poi sposta il "+" dopo di essa. */
fun placeNew(tiles: List<Tile>, t: Tile, visible: List<Tile> = tiles): List<Tile> {
    val shown = shownLayout(visible)
    val plus = shown.firstOrNull { it.key == ADD_KEY }
    val base = shown.filter { it.key != ADD_KEY }
    val bottom = base.maxOfOrNull { it.row + it.h } ?: 0
    val (sc, sr) = if (plus != null && plus.col >= 0) plus.col to plus.row else 0 to bottom
    fun put(x: Tile, c: Int, r: Int) = x.to(c, r, c, r - sectionShift(base, r))
    val (c, r) = findFree(base, t.w, t.h, sr, sc)
    val placed = put(t, c, r)
    val (pc, pr) = findFree(base + placed, 1, 1, r, c + t.w)
    val others = commitLayout(tiles.filter { it.key != ADD_KEY && it.key != placed.key }, base)
    return listOf(placed) + others + put(plus ?: Tile(ADD_KEY, 1, 1), pc, pr)
}

// ---------- Gruppi ----------

/** L'app [app] entra nella tile [target]: sparisce dalla Start e [target] diventa (o resta) il gruppo [group]. */
fun mergeTiles(tiles: List<Tile>, app: String, target: String, group: String, visible: List<Tile> = tiles): List<Tile> =
    withoutTile(tiles, app, visible).map { if (it.key == target && target != group) it.copy(key = group, label = null) else it }

/** Un gruppo rimasto con una sola app torna a essere la tile di quell'app; se è già sulla Start, il gruppo sparisce. */
fun dissolveGroup(tiles: List<Tile>, group: String, last: String?, visible: List<Tile> = tiles): List<Tile> =
    if (last != null && tiles.none { it.key == last }) tiles.map { if (it.key == group) it.copy(key = last, label = null) else it }
    else withoutTile(tiles, group, visible)

// ---------- Numero di colonne ----------

/** Posto (e, per i widget, misura) di una tile con un certo numero di colonne. */
data class Spot(val col: Int, val row: Int, val homeCol: Int, val homeRow: Int, val w: Int, val h: Int)

private val Tile.isWidget get() = key.startsWith("widget:")

/**
 * Ridispone la Start passando da [from] a [cols] colonne, riempiendo la larghezza sezione per sezione nello stesso
 * ordine. I widget occupano più caselle se queste diventano più piccole, così sullo schermo restano grandi uguali.
 */
fun reflow(tiles: List<Tile>, from: Int, cols: Int, visible: List<Tile> = tiles): List<Tile> {
    val out = ArrayList<Tile>()
    var start = 0
    for (t in shownLayout(visible, from).sortedWith(byPlace)) {
        if (t.isHeader) {
            val row = out.maxOfOrNull { it.row + it.h } ?: 0
            out.add(t.copy(col = 0, row = row, w = cols, homeCol = -1, homeRow = -1))
            start = row + 1
        } else {
            fun scale(n: Int) = if (t.isWidget) maxOf(1, (n * cols + from - 1) / from) else n
            val w = minOf(scale(t.w), cols)
            val h = scale(t.h)
            val (c, r) = findFree(out, w, h, start, 0, cols)
            out.add(t.copy(col = c, row = r, w = w, h = h, homeCol = -1, homeRow = -1))
        }
    }
    return keepSizes(tiles, out)
}

/** Come [commitLayout], ma i widget tengono la misura nuova. */
private fun keepSizes(saved: List<Tile>, shown: List<Tile>): List<Tile> {
    val by = shown.associateBy { it.key }
    return commitLayout(saved, shown).map { if (it.isWidget) by[it.key] ?: it else it }
}

/** Rimette le tile dove stavano l'ultima volta con [cols] colonne; quelle arrivate dopo vanno in fondo. */
fun restoreSpots(tiles: List<Tile>, spots: Map<String, Spot>, cols: Int, visible: List<Tile> = tiles): List<Tile> {
    val (known, fresh) = visible.partition { it.key in spots }
    val back = known.map { t ->
        val s = spots.getValue(t.key)
        val moved = t.copy(col = s.col, row = s.row, homeCol = s.homeCol, homeRow = s.homeRow)
        if (t.isWidget) moved.copy(w = s.w, h = s.h) else moved
    }
    val out = shownLayout(back, cols).toMutableList()
    val bottom = out.maxOfOrNull { it.row + it.h } ?: 0
    for (t in fresh) {
        val w = if (t.isHeader) cols else minOf(t.w, cols)
        val (c, r) = findFree(out, w, t.h, bottom, 0, cols)
        out.add(t.copy(col = c, row = r, w = w, homeCol = -1, homeRow = -1))
    }
    return keepSizes(tiles, out)
}

/** Misura successiva toccando il pallino di ridimensionamento: piccola, media, larga, come su Windows Phone. */
fun nextSize(t: Tile, cols: Int = COLUMNS): Tile {
    val s = listOf(TileSize.SMALL, TileSize.MEDIUM, TileSize.WIDE).firstOrNull { it.w * it.h > t.w * t.h } ?: TileSize.SMALL
    return t.copy(w = s.w, h = s.h, col = t.col.coerceIn(0, cols - s.w))
}

// ---------- Misure sullo schermo ----------

/** Geometria della griglia in pixel: celle quadrate, righe dei divisori sottili. */
data class Grid(val cols: Int, val cell: Float, val gap: Float, val pad: Float, val left: Float, val header: Float) {
    val step: Float get() = cell + gap

    /** Bordo alto di ogni riga (l'ultimo valore è il fondo), con [extra] righe vuote in più. */
    fun tops(layout: List<Tile>, extra: Int = 0): FloatArray {
        val n = (layout.maxOfOrNull { it.row + it.h } ?: 0) + extra
        val thin = BooleanArray(n + 1)
        for (t in layout) if (t.isHeader && t.row in 0..n) thin[t.row] = true
        val top = FloatArray(n + 1)
        top[0] = pad
        for (r in 0 until n) top[r + 1] = top[r] + (if (thin[r]) header else cell) + gap
        return top
    }

    fun rect(top: FloatArray, t: Tile): Rect {
        val x = left + pad + t.col * step
        val y = top[t.row.coerceIn(0, top.size - 1)]
        return Rect(x, y, x + t.w * step - gap, top[(t.row + t.h).coerceIn(0, top.size - 1)] - gap)
    }

    /** Casella (colonna, riga) più vicina all'angolo in alto a sinistra di una tile larga [w] e alta [h]. */
    fun cellAt(top: FloatArray, x: Float, y: Float, w: Int, h: Int): Pair<Int, Int> {
        var best = 0
        for (r in top.indices) if (abs(top[r] - y) < abs(top[best] - y)) best = r
        val col = ((x - left - pad) / step).roundToInt().coerceIn(0, (cols - w).coerceAtLeast(0))
        return col to best.coerceAtMost((top.size - 1 - h).coerceAtLeast(0))
    }
}
