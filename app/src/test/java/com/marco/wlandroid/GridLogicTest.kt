package com.marco.wlandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Regole dello spostamento e del ridimensionamento delle tile, provate anche su Start casuali. */
class GridLogicTest {
    private fun t(k: String, c: Int, r: Int, w: Int = 1, h: Int = 1) = Tile(k, w, h, col = c, row = r)
    private fun hdr(k: String, r: Int) = t("hdr:$k", 0, r, 4)
    private fun List<Tile>.at(k: String) = first { it.key == k }.let { it.col to it.row }
    private fun List<Tile>.spots() = associate { it.key to listOf(it.col, it.row, it.w, it.h) }

    private fun check(l: List<Tile>, what: String) {
        for (i in l.indices) for (j in 0 until i) assertTrue("$what: ${l[i]} sopra ${l[j]}", !overlaps(l[i], l[j]))
        for (x in l) assertTrue("$what: fuori $x", x.col >= 0 && x.col + x.w <= 4 && x.row >= 0)
        assertEquals("$what: la disposizione non è stabile", l.spots(), shownLayout(l, 4).spots())
    }

    private fun sections(l: List<Tile>): List<String> {
        val out = ArrayList<String>()
        var cur = ""
        for (x in l.sortedWith(compareBy({ it.row }, { it.col }))) if (x.isHeader) cur = x.key else out.add("$cur>${x.key}")
        return out.sorted()
    }

    private fun move(l: List<Tile>, k: String, c: Int, r: Int): List<Tile> =
        placeTile(liftTile(l, k, 4), l.first { it.key == k }.copy(col = c, row = r), 4)

    private fun size(l: List<Tile>, k: String, w: Int, h: Int): List<Tile> =
        placeTile(liftTile(l, k, 4), l.first { it.key == k }.copy(w = w, h = h), 4)

    /** Start casuale con tre sezioni e qualche buco. */
    private fun random(rnd: Random): List<Tile> {
        val l = ArrayList<Tile>()
        var row = 0
        for (s in 0..2) {
            l.add(hdr("$s", row))
            row++
            val sec = ArrayList<Tile>()
            repeat(rnd.nextInt(2, 7)) { i ->
                val w = rnd.nextInt(1, 4)
                val h = rnd.nextInt(1, 3)
                repeat(30) {
                    val x = t("s$s.$i", rnd.nextInt(0, 5 - w), row + rnd.nextInt(0, 5), w, h)
                    if (sec.none { it.key == x.key } && sec.none { overlaps(it, x) }) sec.add(x)
                }
            }
            l.addAll(sec)
            row = sec.maxOf { it.row + it.h }
        }
        return l
    }

    @Test fun ingrandire_e_rimpicciolire_rimette_tutto_a_posto() {
        repeat(3000) { n ->
            val rnd = Random(n)
            val l = random(rnd)
            check(l, "inizio $n")
            val k = l.filter { !it.isHeader }.random(rnd)
            val w = rnd.nextInt(k.w, 5 - k.col).coerceAtLeast(k.w)
            val big = size(l, k.key, w, k.h + rnd.nextInt(0, 4))
            check(big, "grande $n")
            assertEquals("sezioni $n", sections(l), sections(big))
            assertEquals("ritorno $n", l.spots(), size(big, k.key, k.w, k.h).spots())
        }
    }

    @Test fun portare_via_una_tile_e_rimetterla_non_cambia_niente() {
        repeat(3000) { n ->
            val rnd = Random(n)
            val l = random(rnd)
            val k = l.random(rnd)
            assertEquals("$n ${k.key}", l.spots(), move(l, k.key, k.col, k.row).spots())
        }
    }

    @Test fun molti_spostamenti_restano_ordinati_e_toccano_solo_chi_serve() {
        repeat(400) { n ->
            val rnd = Random(n)
            var l = random(rnd)
            repeat(25) { step ->
                val k = l.random(rnd)
                val base = liftTile(l, k.key, 4)
                val bottom = base.maxOf { it.row + it.h }
                val to = k.copy(
                    w = if (k.isHeader) 4 else rnd.nextInt(1, 5),
                    h = if (k.isHeader) 1 else rnd.nextInt(1, 4)
                ).let { it.copy(col = rnd.nextInt(0, 5 - it.w), row = rnd.nextInt(0, bottom + 2)) }
                val next = placeTile(base, to, 4)
                check(next, "$n/$step")
                assertEquals("dove l'ho lasciata $n/$step", to.col to to.row, next.at(k.key))
                // lasciata in uno spazio vuoto: nessun altro si muove
                if (!k.isHeader && !needsRoom(base, to)) {
                    assertEquals("posto libero $n/$step", base.spots(), (next.filter { it.key != k.key }).spots())
                }
                l = next
            }
        }
    }

    @Test fun una_tile_gia_sistemata_non_si_sposta_muovendone_un_altra() {
        // A grande spinge la seconda sezione; C viene sistemata lì; poi si muove D in un posto vuoto
        var l = listOf(t("A", 0, 0), hdr("x", 1), t("B", 0, 2), t("C", 1, 2), t("D", 2, 2))
        l = size(l, "A", 2, 3)
        assertEquals(0 to 4, l.at("B"))
        l = move(l, "C", 3, 5)
        l = move(l, "D", 3, 0)
        assertEquals(3 to 5, l.at("C"))
        assertEquals(0 to 4, l.at("B"))
        // tornando piccola A, la sezione risale tutta insieme
        l = size(l, "A", 1, 1)
        assertEquals(1, l.first { it.isHeader }.row)
        assertEquals(0 to 2, l.at("B"))
        assertEquals(3 to 3, l.at("C"))
    }

    @Test fun togliere_un_divisore_chiude_la_sua_riga() {
        val l = listOf(t("A", 0, 0), hdr("x", 1), t("B", 0, 2))
        assertEquals(0 to 1, withoutTile(l, "hdr:x").at("B"))
    }

    @Test fun in_verticale_le_colonne_in_piu_non_si_perdono() {
        val l = listOf(t("A", 0, 0), t("B", 6, 0, 2, 2))
        val v = shownLayout(l, 4)
        assertEquals(2 to 0, v.at("B"))
        assertEquals(6 to 0, shownLayout(commitLayout(l, v), 8).at("B"))
    }

    @Test fun passare_a_6_colonne_e_tornare_a_4() {
        repeat(1500) { n ->
            val rnd = Random(n)
            val l = shownLayout(random(rnd) + t("widget:1", 0, 40, 3, 2), 4)
            val six = reflow(l, 4, 6)
            for (i in six.indices) for (j in 0 until i) assertTrue("$n", !overlaps(shownLayout(six, 6)[i], shownLayout(six, 6)[j]))
            assertEquals("stabile $n", six.associate { it.key to (it.col to it.row) }, shownLayout(six, 6).associate { it.key to (it.col to it.row) })
            assertEquals("sezioni $n", sections(l), sections(six))
            assertEquals("widget $n", 5 to 3, six.first { it.key == "widget:1" }.let { it.w to it.h })
            val spots = l.associate { it.key to Spot(it.col, it.row, it.homeCol, it.homeRow, it.w, it.h) }
            assertEquals("ritorno $n", l.spots(), shownLayout(restoreSpots(six, spots, 4), 4).spots())
            // una tile aggiunta nel frattempo non copre le altre
            val more = shownLayout(restoreSpots(six + t("N", 5, 0), spots, 4), 4)
            check(more, "aggiunta $n")
            assertTrue(more.any { it.key == "N" })
        }
    }

    @Test fun creare_e_sciogliere_un_gruppo() {
        repeat(1500) { n ->
            val rnd = Random(n)
            val l = random(rnd)
            val (a, b) = l.filter { !it.isHeader }.shuffled(rnd)
            val m = mergeTiles(l, a.key, b.key, "group:g")
            check(shownLayout(m, 4), "gruppo $n")
            assertEquals(l.size - 1, m.size)
            val g = m.first { it.key == "group:g" }
            assertEquals("misura $n", b.w to b.h, g.w to g.h)
            assertEquals("posto $n", shownLayout(withoutTile(l, a.key), 4).at(b.key), shownLayout(m, 4).at("group:g"))
            val d = dissolveGroup(m, "group:g", b.key)
            assertTrue(d.any { it.key == b.key } && d.none { it.key == "group:g" })
            assertTrue(dissolveGroup(d + t("group:h", 0, 50), "group:h", b.key).none { it.key == "group:h" })
        }
    }

    @Test fun nuova_tile_dal_piu() {
        COLUMNS = 4
        val l = placeNew(listOf(t("A", 0, 0), t(ADD_KEY, 1, 0)), Tile("N", 1, 1))
        assertEquals(1 to 0, l.at("N"))
        assertEquals(2 to 0, l.at(ADD_KEY))
    }

    @Test fun la_misura_gira_come_su_windows_phone() {
        val s = generateSequence(t("A", 3, 0)) { nextSize(it, 4) }.take(4).map { it.w to it.h }.toList()
        assertEquals(listOf(1 to 1, 2 to 2, 4 to 2, 1 to 1), s)
    }

    @Test fun la_casella_segue_le_righe_sottili_dei_divisori() {
        val g = Grid(4, 100f, 10f, 20f, 0f, 30f)
        val top = g.tops(listOf(t("A", 0, 0), hdr("x", 1), t("B", 0, 2)), 1)
        assertEquals(listOf(20f, 130f, 170f, 280f, 390f), top.toList())
        assertEquals(1 to 2, g.cellAt(top, 125f, 175f, 1, 1))
        assertEquals(3 to 3, g.cellAt(top, 900f, 900f, 1, 1))
    }
}
