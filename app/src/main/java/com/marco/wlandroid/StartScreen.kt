package com.marco.wlandroid

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Righe vuote in fondo mentre si sposta o si ingrandisce una tile. */
private const val EXTRA_ROWS = 3

/** Dati mostrati dalle tile. Sono stati: quando ne cambia uno si ricompone solo la tile che lo usa. */
@Stable
internal class TileEnv(val data: TileData, val widgets: WidgetController) {
    var apps by mutableStateOf<Map<String, AppInfo>>(emptyMap())
    var notifs by mutableStateOf<Map<String, NotifInfo>>(emptyMap())
    var notifConnected by mutableStateOf(false)
    var weather by mutableStateOf<Weather?>(null)
    var weatherStatus by mutableStateOf<String?>(null)
    var event by mutableStateOf<CalEvent?>(null)
    var calendarAllowed by mutableStateOf(false)
    var photos by mutableStateOf<List<ImageBitmap>>(emptyList())
    var photoHint by mutableStateOf("")

    /** cambia quando si modificano i dati extra di una tile (gruppi, icone, immagini) */
    var tick by mutableIntStateOf(0)

    val byPkg by derivedStateOf { apps.values.associateBy { it.pkg } }

    /** app mostrata adesso da ogni cubo */
    val cube = mutableStateMapOf<String, Int>()

    fun appsOf(key: String): List<AppInfo> =
        data.extra(key)?.optJSONArray("apps")?.let { a ->
            (0 until a.length()).mapNotNull { apps[a.optString(it)] }
        } ?: emptyList()
}

/** Aspetto comune a tutte le tile. */
private data class TileLook(
    val accent: Color, val fx: Int, val fxStrength: Float, val corner: Int, val locked: Boolean,
    /** immagine dentro le tile: oscuramento e sfocatura in pixel */
    val wallDim: Float, val wallBlur: Int,
    /** caselle piccole (6 colonne): anche testi e simboli si riducono */
    val compact: Boolean
) {
    val shape: Shape get() = if (corner > 0) RoundedCornerShape(corner.dp) else RectangleShape
}

@Composable
fun StartScreen(
    tiles: List<Tile>,
    apps: Map<String, AppInfo>,
    accent: Color,
    editing: Boolean,
    locked: Boolean,
    moveMode: Boolean,
    onPlusMenu: () -> Unit,
    fill: Boolean,
    tick: Int,
    active: Boolean = true,
    enterTick: Int = 0,
    homeTick: Int = 0,
    event: CalEvent? = null,
    calendarAllowed: Boolean = false,
    fx: Int = 0,
    fxStrength: Float = 0.5f,
    corner: Int,
    notifs: Map<String, NotifInfo>,
    notifConnected: Boolean,
    weather: Weather?,
    weatherStatus: String?,
    photos: List<ImageBitmap>,
    photoHint: String = "",
    columns: Int = BASE_COLUMNS,
    wallDim: Float = 0f,
    wallBlur: Int = 0,
    onPullOut: (List<Tile>, String, String) -> Unit,
    onMerge: (String, String, String?) -> String,
    widgets: WidgetController,
    onEdit: (Boolean) -> Unit,
    onTiles: (List<Tile>) -> Unit,
    onRemove: (Tile) -> Unit,
    onOpen: (AppInfo) -> Unit,
    data: TileData,
    onLiveClick: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenContact: (String) -> Unit,
    onOptions: (Tile) -> Unit,
    onAddMenu: () -> Unit,
    arrowTint: Color = Color.White,
    onAllApps: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val ctl = remember { StartCtl(scroll, scope, view) }
    val env = remember { TileEnv(data, widgets) }
    env.apps = apps
    env.notifs = notifs
    env.notifConnected = notifConnected
    env.weather = weather
    env.weatherStatus = weatherStatus
    env.event = event
    env.calendarAllowed = calendarAllowed
    env.photos = photos
    env.photoHint = photoHint
    env.tick = tick

    var expandedGroup by remember { mutableStateOf<String?>(null) }
    val firstHome = remember { homeTick }
    LaunchedEffect(homeTick) {
        if (homeTick != firstHome) {
            expandedGroup = null
            scroll.animateScrollTo(0, tween(450, easing = FastOutSlowInEasing))
        }
    }
    BackHandler(active && expandedGroup != null && !editing) { expandedGroup = null }
    LaunchedEffect(editing) { if (!editing) ctl.selected = null }

    // all'uscita le tile ruotano via (turnstile) e poi parte l'app; al ritorno rientrano
    val leave = remember { Animatable(0f) }
    LaunchedEffect(enterTick) { leave.snapTo(0f) }
    val leaveThen: (() -> Unit) -> Unit = { action ->
        scope.launch {
            leave.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            action()
            // se l'app non parte (o si apre a fianco) le tile tornano da sole
            delay(1200)
            leave.snapTo(0f)
        }
    }
    val tapNow by rememberUpdatedState<(String) -> Unit> { k ->
        val app = apps[if (k.startsWith("gx|")) k.substringAfterLast('|') else k]
        when {
            k == ADD_KEY -> if (!locked) onAddMenu()
            app != null -> leaveThen { onOpen(app) }
            k.startsWith("link:") -> leaveThen { onOpenLink(k) }
            k.startsWith("contact:") -> leaveThen { onOpenContact(k) }
            k.startsWith("cube:") -> env.appsOf(k).getOrNull(env.cube[k] ?: 0)?.let { a -> leaveThen { onOpen(a) } }
            k.startsWith("group:") -> expandedGroup = if (expandedGroup == k) null else k
            k.startsWith("gx|") -> Unit
            else -> onLiveClick(k)
        }
    }
    val onTap: (String) -> Unit = remember { { k -> tapNow(k) } }

    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(ctl) { startGestures(ctl) }) {
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        // le tile hanno sempre la dimensione che avrebbero in verticale (lato corto dello schermo)
        val grid = remember(screenW, density, fill, columns) {
            val dm = ctx.resources.displayMetrics
            val dense = columns > BASE_COLUMNS
            val pad = with(density) { (if (dense) 10.dp else 12.dp).toPx() }
            val gap = with(density) { (if (dense) 4.dp else 6.dp).toPx() }
            val baseW = minOf(screenW, minOf(dm.widthPixels, dm.heightPixels).toFloat())
            val cell = (baseW - 2 * pad - (columns - 1) * gap) / columns
            val cols = if (!fill) columns else maxOf(columns, ((screenW - 2 * pad + gap) / (cell + gap)).toInt())
            val gridW = 2 * pad + cols * (cell + gap) - gap
            Grid(cols, cell, gap, pad, ((screenW - gridW) / 2f).coerceAtLeast(0f), with(density) { 26.dp.toPx() })
        }
        COLUMNS = grid.cols
        val look = TileLook(
            accent, fx, fxStrength, corner, locked, wallDim, wallBlur,
            compact = grid.cell < with(density) { 78.dp.toPx() }
        )
        // immagine dentro le tile: scorre più piano delle tile, come su Windows Phone
        val wall = LocalWall.current
        val inset = Offset(
            WindowInsets.navigationBars.getLeft(density, LayoutDirection.Ltr).toFloat(),
            WindowInsets.statusBars.getTop(density).toFloat()
        )

        // finché le app non sono caricate ogni tile tiene il suo posto, così niente salta all'avvio
        val visible = remember(tiles, apps.keys) { tiles.filter { apps.isEmpty() || isSpecialKey(it.key) || it.key in apps } }
        val rest = remember(visible, grid.cols) { shownLayout(visible, grid.cols) }

        val held = ctl.held
        val sizing = ctl.sizing
        val busyKey = held?.tile?.key ?: sizing?.tile?.key
        // la Start senza la tile in mano: chi era stato spinto da lei è già tornato a posto
        val base = remember(rest, busyKey, grid.cols) { if (busyKey == null) rest else liftTile(rest, busyKey, grid.cols) }
        val baseTops = remember(base, grid) { grid.tops(base, EXTRA_ROWS) }

        // Dove cadrebbe la tile adesso. Cambia solo passando da una casella all'altra: muovere il dito dentro la stessa
        // casella non ricompone la Start.
        val aim by remember(held, baseTops, grid) {
            derivedStateOf(structuralEqualityPolicy()) {
                held?.let { h ->
                    val p = h.aim(scroll.value)
                    grid.cellAt(baseTops, p.x, p.y, h.tile.w, h.tile.h)
                }
            }
        }
        val sized by remember(sizing, base, grid) {
            derivedStateOf(structuralEqualityPolicy()) {
                sizing?.let { s ->
                    val floor = base.filter { it.isHeader && it.row < s.tile.row }.maxOfOrNull { it.row + 1 } ?: 0
                    s.now(scroll.value, grid, floor)
                }
            }
        }
        fun withTile(t: Tile) = placeTile(base, t, grid.cols)
        // portando fuori un'app, il gruppo si chiude e non si riapre da solo
        LaunchedEffect(held) { if (held?.group != null) expandedGroup = null }
        val homeless = held != null && rest.none { it.key == held.tile.key }

        // come MLauncher: il gruppo si crea solo vicino al centro dell'altra tile, sul bordo la tile si mette tra le altre
        val shownRects = remember { arrayOf<Map<String, Rect>>(emptyMap()) }
        val over by remember(held, apps, grid) {
            derivedStateOf(structuralEqualityPolicy()) {
                held?.takeIf { it.tile.key in apps }?.let { h ->
                    val p = Offset(h.finger.x, h.finger.y + scroll.value)
                    shownRects[0].entries.firstOrNull { (k, r) ->
                        // una tile più grande dell'altra la sposta: così riordinando non nascono gruppi per sbaglio
                        k != h.tile.key && (k in apps || k.startsWith("group:")) &&
                            h.size.width * h.size.height <= r.width * r.height * 1.05f &&
                            (p - r.center).getDistance() < minOf(0.34f * minOf(r.width, r.height), 0.42f * grid.cell)
                    }?.key
                }
            }
        }
        // Come MLauncher: su un posto libero la sagoma arriva subito; su un posto occupato prima un accenno, e solo se
        // il dito resta lì le altre tile si spostano. Passando veloci sopra le tile, così, non si muove niente.
        LaunchedEffect(held, aim, over) {
            val h = held ?: return@LaunchedEffect
            val a = aim ?: return@LaunchedEffect
            ctl.hint = null
            if (h.sink.isRunning) return@LaunchedEffect
            ctl.over = over
            // vicino al centro di un'app o di un gruppo: anteprima del gruppo, le altre tile restano ferme
            if (over != null) {
                Haptics.tick(view)
                return@LaunchedEffect
            }
            val home = h.tile.col to h.tile.row
            val shownAt = ctl.spot ?: home
            if (a == shownAt) return@LaunchedEffect
            val crowded = a != home && needsRoom(base, h.tile.copy(col = a.first, row = a.second))
            if (crowded) {
                if (shownAt != home) {
                    delay(130)
                } else {
                    delay(90)
                    ctl.hint = a
                    delay(160)
                }
                ctl.hint = null
                Haptics.tick(view)
            }
            ctl.spot = a
        }
        LaunchedEffect(sized) {
            val s = ctl.sizing
            if (s != null && sized != s.tile) Haptics.tick(view)
        }

        val expanded = expandedGroup.takeIf { !editing && !moveMode && busyKey == null && ctl.selected == null }
        val spot = ctl.spot
        val scene = remember(rest, base, held, spot, sizing, sized, expanded, apps, tick) {
            when {
                held != null ->
                    // un'app appena tolta da un gruppo segue il dito anche prima di avere un posto
                    if (spot == null && homeless) rest + held.tile.copy(col = 0, row = 0)
                    else if (spot == null || (spot.first == held.tile.col && spot.second == held.tile.row)) rest
                    else withTile(held.tile.copy(col = spot.first, row = spot.second))
                sizing != null -> sized?.takeIf { it != sizing.tile }?.let { withTile(it) } ?: rest
                expanded != null -> withGroupOpen(rest, expanded, env.appsOf(expanded), grid.cols)
                else -> rest
            }
        }
        val tops = remember(scene, grid) { grid.tops(scene) }
        // accenno: chi sta per fare posto si muove appena nella sua direzione
        val hint = ctl.hint
        val nudged = remember(scene, held, hint) {
            if (held == null || hint == null) emptyMap()
            else {
                val now = scene.associateBy { it.key }
                withTile(held.tile.copy(col = hint.first, row = hint.second)).mapNotNull { n ->
                    val o = now[n.key]
                    if (o == null || n.key == held.tile.key || n.row == o.row) null else n.key to (if (n.row > o.row) 1f else -1f)
                }.toMap()
            }
        }
        val rects = remember(scene, tops, nudged) {
            scene.associate { t ->
                val r = grid.rect(tops, t)
                t.key to (nudged[t.key]?.let { r.translate(0f, it * Motion.HINT * grid.step) } ?: r)
            }
        }
        shownRects[0] = rects
        val selected = ctl.selected
        val selTile = remember(scene, selected) { scene.firstOrNull { it.key == selected } }

        SideEffect {
            ctl.moveMode = moveMode
            ctl.locked = locked
            ctl.viewport = Size(screenW, screenH)
            ctl.grid = grid
            ctl.tiles = scene.associateBy { it.key }
            ctl.rects = rects
            ctl.button = with(density) { 44.dp.toPx() }
            ctl.inset = inset
            wall?.startScroll = { if (scroll.maxValue in 1 until Int.MAX_VALUE) scroll.value.toFloat() / scroll.maxValue else 0f }
            ctl.overNow = { over }
            ctl.onMerge = onMerge
            ctl.canInfo = selected != null && selected in apps
            ctl.canDelete = selected != ADD_KEY
            ctl.onEdit = onEdit
            ctl.onPlus = onPlusMenu
            ctl.aim = { aim }
            ctl.sized = { sized }
            ctl.onMove = { t, group ->
                val all = if (tiles.any { it.key == t.key }) tiles else tiles + t
                val next = commitLayout(all, placeTile(liftTile(rest, t.key, grid.cols), t, grid.cols), t.key)
                if (group != null) onPullOut(next, group, t.key) else onTiles(next)
            }
        }

        // la sagoma scivola di casella in casella
        val ghostTo = held?.takeIf { spot != null || !homeless }?.let { rects[it.tile.key] }
        LaunchedEffect(held, ghostTo) { if (held != null && ghostTo != null) held.ghost.animateTo(ghostTo, Motion.slide) }

        // vicino ai bordi la Start scorre da sola
        val busy = held != null || sizing != null
        LaunchedEffect(busy) {
            if (!busy) return@LaunchedEffect
            val zone = with(density) { 84.dp.toPx() }
            val slop = with(density) { 12.dp.toPx() }
            val speed = with(density) { 820.dp.toPx() }
            val startY = ctl.held?.finger?.y ?: ctl.sizing?.finger?.y ?: 0f
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                val pull = ctl.edgePull(startY, zone, slop)
                if (pull != 0f) scroll.dispatchRawDelta(pull * speed * dt)
            }
        }

        // altezza animata: se la Start si accorcia, lo scorrimento rientra piano invece di saltare
        val footer = with(density) { 64.dp.toPx() }
        val height = animateFloatAsState(
            tops[tops.size - 1] - grid.gap + grid.pad + footer + (if (busy) EXTRA_ROWS * grid.step else 0f),
            tween(260, easing = Motion.Standard), label = "height"
        )
        val bandTiles = scene.filter { it.key.startsWith("gx|") }
        val band = if (bandTiles.isEmpty()) null else {
            val top = grid.rect(tops, bandTiles.first()).top - grid.gap / 2f
            top to grid.rect(tops, bandTiles.last()).bottom + grid.gap / 2f
        }
        val bandOpen = animateFloatAsState(if (band != null) 1f else 0f, tween(260, easing = Motion.Standard), label = "band")
        val bandLast = remember { arrayOf(0f to 0f) }
        if (band != null) bandLast[0] = band

        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { m, c ->
                        val h = height.value.roundToInt().coerceAtLeast(0)
                        val p = m.measure(c.copy(minHeight = h, maxHeight = h))
                        layout(p.width, h) { p.place(0, 0) }
                    }
                    .drawBehind {
                        // fascia del gruppo aperto, dietro alle sue app
                        val open = bandOpen.value
                        if (open > 0f) {
                            val (top, bottom) = bandLast[0]
                            val h = (bottom - top) * open
                            val line = 3.dp.toPx()
                            drawRect(accent.copy(alpha = 0.22f), Offset(0f, top), Size(size.width, h))
                            drawRect(accent.copy(alpha = open), Offset(0f, top), Size(size.width, line))
                            drawRect(accent.copy(alpha = open), Offset(0f, top + h - line), Size(size.width, line))
                        }
                        // sagoma: dove cadrà la tile in mano
                        ctl.held?.takeIf { ctl.over == null && (ctl.spot != null || !it.isNew) }?.let { h ->
                            val g = h.ghost.value
                            val c = h.tile.color?.let { Color(it) } ?: if (h.tile.isHeader) Color(0xFF2E2E2E) else accent
                            val r = CornerRadius(corner.dp.toPx())
                            drawRoundRect(c.copy(alpha = 0.28f), g.topLeft, g.size, r)
                            drawRoundRect(Color.White.copy(alpha = 0.5f), g.topLeft, g.size, r, style = Stroke(1.5.dp.toPx()))
                        }
                    }
            ) {
                scene.forEachIndexed { i, t ->
                    key(t.key) {
                        TileSlot(t, rects.getValue(t.key), i, ctl, env, look, t.key == expanded, moveMode, enterTick, leave, onTap)
                    }
                }

                // freccia "Tutte le app" dopo l'ultima tile, come su Windows Phone: scorre con la Start e non copre nulla
                if (!editing && !moveMode) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .border(2.dp, arrowTint, CircleShape)
                            .clickable(onClick = onAllApps),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Tutte le app", tint = arrowTint)
                    }
                }

                // cornice del ridimensionamento: segue il dito senza scatti, poi scivola sul bordo della tile
                Box(
                    Modifier.fillMaxSize().zIndex(4f).drawBehind {
                        fun frame(f: Rect, a: Float) {
                            val r = CornerRadius(corner.dp.toPx())
                            drawRoundRect(Color.White.copy(alpha = 0.16f * a), f.topLeft, f.size, r)
                            drawRoundRect(Color.White.copy(alpha = a), f.topLeft, f.size, r, style = Stroke(2.dp.toPx()))
                        }
                        ctl.sizing?.let { frame(it.frame(scroll.value, ctl.grid), 1f) }
                        ctl.fading?.let { frame(lerp(it.from, it.to, it.p.value), 1f - it.p.value) }
                    }
                )

                if (selTile != null && held == null) {
                    key(selTile.key) {
                        Knobs(
                            tile = selTile,
                            ctl = ctl,
                            fallback = rects.getValue(selTile.key),
                            app = apps[selTile.key],
                            onInfo = { openAppInfo(ctx, it) },
                            onDelete = { ctl.selected = null; onEdit(false); onRemove(selTile) },
                            onOptions = { onOptions(selTile) }
                        )
                    }
                }
            }
        }
    }
}

/** La Start con il gruppo [key] aperto: le sue app compaiono sotto di lui e il resto scende. */
private fun withGroupOpen(l: List<Tile>, key: String, list: List<AppInfo>, cols: Int): List<Tile> {
    val g = l.firstOrNull { it.key == key } ?: return l
    val need = (list.size + cols - 1) / cols
    // sotto il gruppo, ma senza tagliare a metà le tile alte che ha accanto
    var below = g.row + g.h
    while (true) below = l.filter { it.row < below && it.row + it.h > below }.maxOfOrNull { it.row + it.h } ?: break
    return l.map { if (it.row >= below) it.copy(row = it.row + need) else it } + list.mapIndexed { i, a -> Tile("gx|$key|${a.key}", 1, 1, col = i % cols, row = below + i / cols) }
}

/** Una tile al suo posto: posizione e misura animate, inclinazione al tocco, ingresso "turnstile". */
@Composable
private fun TileSlot(
    t: Tile,
    r: Rect,
    index: Int,
    ctl: StartCtl,
    env: TileEnv,
    look: TileLook,
    expanded: Boolean,
    moveMode: Boolean,
    enterTick: Int,
    leave: Animatable<Float, AnimationVector1D>,
    onTap: (String) -> Unit
) {
    val isGx = t.key.startsWith("gx|")
    val held by remember(t.key) { derivedStateOf { ctl.held?.tile?.key == t.key } }
    val flying by remember(t.key) { derivedStateOf { ctl.dropped == t.key } }
    val dimmed by remember(t.key) { derivedStateOf { ctl.selected.let { it != null && it != t.key } } }
    val editing by remember { derivedStateOf { ctl.selected != null } }
    val merging by remember(t.key) { derivedStateOf { ctl.over == t.key } }
    val entering by remember(t.key) { derivedStateOf { ctl.held?.tile?.key == t.key && ctl.over != null } }
    val pops by remember(t.key) { derivedStateOf { ctl.popped?.takeIf { it.first == t.key }?.second ?: 0 } }

    val place = remember { Animatable(r, Rect.VectorConverter) }
    DisposableEffect(place) {
        ctl.places[t.key] = place
        onDispose { if (ctl.places[t.key] === place) ctl.places.remove(t.key) }
    }
    LaunchedEffect(r, held) {
        when {
            held -> Unit
            ctl.dropped == t.key -> {
                // lasciata: vola al suo posto
                place.animateTo(r, tween(Motion.dropMs((r.topLeft - place.value.topLeft).getDistance()), easing = Motion.Decelerate15))
                if (ctl.dropped == t.key) ctl.dropped = null
            }
            place.value == r -> Unit
            ctl.sizing?.tile?.key == t.key -> place.animateTo(r, tween(Motion.REORDER, easing = Motion.Standard))
            else -> place.animateTo(r, Motion.slide)
        }
    }
    // la misura si rilegge solo quando cambia davvero: durante uno spostamento il contenuto non si rimisura
    val size by remember { derivedStateOf { IntSize(place.value.width.roundToInt(), place.value.height.roundToInt()) } }

    val lift = animateFloatAsState(if (held) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 520f), label = "lift")
    val back = animateFloatAsState(
        if (dimmed && !merging) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "back"
    )
    // anteprima del gruppo: chi riceve si stringe con un bordo bianco, chi entra rimpicciolisce
    val take = animateFloatAsState(if (merging) 1f else 0f, tween(Motion.REORDER, easing = Motion.Standard), label = "take")
    val into = animateFloatAsState(if (entering) 1f else 0f, tween(Motion.REORDER, easing = Motion.Standard), label = "into")
    val bump = remember { Animatable(1f) }
    LaunchedEffect(pops) {
        if (pops > 0) {
            bump.snapTo(0.86f)
            bump.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f))
        }
    }
    var pressed by remember { mutableStateOf(false) }
    var pressAt by remember { mutableStateOf(Offset.Zero) }
    val press = animateFloatAsState(
        if (pressed && !editing && !moveMode) 1f else 0f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "press"
    )
    val born = remember { ctl.born == t.key }
    val firstTick = remember { enterTick }
    val enter = remember { Animatable(if (born) 1f else 0f) }
    val order = remember { index }
    LaunchedEffect(enterTick) {
        if (born && enterTick == firstTick) return@LaunchedEffect
        enter.snapTo(0f)
        delay(if (isGx) ((t.col + t.row) * 30L).coerceAtMost(240L) else (order * 28L).coerceAtMost(420L))
        enter.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
    }

    val shape = look.shape
    val bg = t.color?.let { Color(it) } ?: when {
        t.isHeader -> Color(0xFF2E2E2E)
        t.key == ADD_KEY -> if (look.locked) Color.Transparent else Color.Black
        expanded -> Color.Transparent
        else -> look.accent
    }
    val plain = !t.isHeader && t.key != ADD_KEY && !expanded
    // immagine dentro le tile (quelle con un colore scelto lo tengono); il vetro se la disegna da sé
    val picture = LocalWall.current?.takeIf {
        it.tilesOnly && plain && t.color == null && look.fx != Fx.FROSTED && look.fx != Fx.LIQUID
    }
    val soft = remember(picture, look.wallBlur) { if (picture != null && look.wallBlur > 0) picture.blurred(look.wallBlur) else null }
    val fxOn = look.fx != Fx.NONE && plain && (picture == null || look.fx == Fx.TRANSPARENT || look.fx == Fx.OUTLINE)

    Box(
        Modifier
            .zIndex(if (held || flying) 3f else 0f)
            .offset {
                val p = (if (held) ctl.held?.topLeft(ctl.scroll.value) else null) ?: place.value.topLeft
                IntOffset(p.x.roundToInt(), p.y.roundToInt())
            }
            .layout { m, _ ->
                val s = size
                val p = m.measure(Constraints.fixed(s.width.coerceAtLeast(0), s.height.coerceAtLeast(0)))
                layout(p.width, p.height) { p.place(0, 0) }
            }
            .graphicsLayer {
                val up = lift.value
                val pk = press.value
                val e = enter.value
                val lv = (leave.value * 1.5f - order * 0.025f).coerceIn(0f, 1f)
                val sink = if (held) ctl.held?.sink?.value ?: 0f else 0f
                var sc = (1f + 0.05f * up) * (1f - 0.06f * back.value) * (1f - 0.06f * pk) *
                    (1f - 0.12f * take.value) * (1f - 0.3f * into.value) * (1f - 0.7f * sink) * bump.value
                cameraDistance = 14f * this.density
                if (pk != 0f && this.size.width > 0f) {
                    rotationY = ((pressAt.x - this.size.width / 2f) / (this.size.width / 2f)).coerceIn(-1f, 1f) * 9f * pk
                    rotationX = -((pressAt.y - this.size.height / 2f) / (this.size.height / 2f)).coerceIn(-1f, 1f) * 9f * pk
                }
                if (isGx) {
                    // le app di un gruppo escono dalla cartella ingrandendosi
                    sc *= 0.55f + 0.45f * e
                } else if ((e < 1f || lv > 0f) && this.size.width > 0f) {
                    // le tile ruotano come una porta ancorata al bordo sinistro dello schermo
                    transformOrigin = TransformOrigin(-r.left / this.size.width, 0.5f)
                    rotationY = (1f - e) * 62f + lv * 72f
                }
                scaleX = sc
                scaleY = sc
                alpha = e.coerceIn(0f, 1f) * (1f - 0.9f * lv) * (1f - sink * sink)
                shadowElevation = 14.dp.toPx() * up.coerceIn(0f, 1f)
                this.shape = shape
                clip = true
            }
            .then(
                if (picture != null) Modifier.drawBehind {
                    val p = (if (held) ctl.held?.topLeft(ctl.scroll.value) else null) ?: place.value.topLeft
                    wallPiece(picture, Offset(ctl.inset.x + p.x, ctl.inset.y + p.y - ctl.scroll.value), soft, 0.16f + look.wallDim)
                } else if (fxOn) Modifier else Modifier.background(bg)
            )
            .drawWithContent {
                drawContent()
                val k = back.value
                if (k > 0f) drawRect(Color.Black.copy(alpha = (0.55f * k).coerceIn(0f, 1f)))
                if (take.value > 0f) {
                    val w = 4.dp.toPx()
                    drawRoundRect(
                        Color.White.copy(alpha = take.value), Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w),
                        CornerRadius(look.corner.dp.toPx()), style = Stroke(w)
                    )
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    pressAt = down.position
                    pressed = true
                    do {
                        // se parte lo scorrimento o uno spostamento, la tile si raddrizza subito
                        val ev = awaitPointerEvent(PointerEventPass.Final)
                        if (ev.changes.any { it.isConsumed && it.pressed && it.previousPressed }) pressed = false
                    } while (ev.changes.any { it.pressed })
                    pressed = false
                }
            }
            .semantics {
                if (ctl.canMove(t.key) && !isGx) onLongClick("Modifica") { if (t.key == ADD_KEY) ctl.onPlus() else ctl.pick(t.key); true }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !editing && !moveMode
            ) { onTap(t.key) }
    ) {
        if (fxOn) TileFxLayer(look.fx, look.fxStrength, bg, shape, look.corner.dp)
        // con le caselle piccole il contenuto si riduce in proporzione; divisori, "+" e widget restano come sono
        val k = when {
            !look.compact || t.isHeader || t.key == ADD_KEY || t.key.startsWith("widget:") -> 1f
            t.h == 1 && t.w > 1 -> 0.72f
            else -> 0.85f
        }
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides if (k == 1f) d else Density(d.density * k, d.fontScale)) {
            TileContent(t, r.width.roundToInt(), r.height.roundToInt(), env, look, expanded)
        }
    }
}

/** Quello che si vede dentro la tile. */
@Composable
private fun TileContent(t: Tile, widthPx: Int, heightPx: Int, env: TileEnv, look: TileLook, expanded: Boolean) {
    val k = t.key
    val data = env.data
    // i dati extra (gruppi, collegamenti, contatti) si rileggono solo quando cambiano
    val extra = remember(k, env.tick) {
        if (k.startsWith("group:") || k.startsWith("link:") || k.startsWith("contact:")) data.extra(k) else null
    }
    val name = t.label ?: extra?.optString("name").orEmpty()
    when {
        t.isHeader -> HeaderLabel(headerName(k))
        k == ADD_KEY -> if (!look.locked) AddTile(t.size, look.corner)
        k.startsWith("sys:apps") -> AppsTile(t.size, t.label)
        k.startsWith("act:") -> ActionTile(actionById(k.removePrefix("act:").substringBefore('#')), t.size, t.label)
        k.startsWith("link:") -> LinkTile(name, data.bitmap(extra?.optString("icon")), t.size)
        k.startsWith("contact:") -> ContactTile(name, data.bitmap(extra?.optString("photo")), t.size)
        k.startsWith("cube:") -> {
            val list = remember(k, env.tick, env.apps) { env.appsOf(k) }
            CubeTile(list, env.cube[k] ?: 0, { env.cube[k] = it }, t.size)
        }
        k.startsWith("group:") -> GroupTile(
            name = name,
            apps = remember(k, env.tick, env.apps) { env.appsOf(k) },
            size = t.size,
            // chiuso: il fondo (anche con gli effetti) lo disegna già la tile
            color = if (expanded) t.color?.let { Color(it) } ?: look.accent else Color.Transparent,
            expanded = expanded,
            icon = data.bitmap(extra?.optString("icon")),
            image = data.bitmap(extra?.optString("image")),
            showLabel = extra?.optBoolean("hideLabel", false) != true
        )
        k == "live:clock" -> ClockTile(t.size)
        k == "live:weather" -> WeatherTile(env.weather, env.weatherStatus, t.size)
        k == "live:calendar" -> CalendarTile(env.event, env.calendarAllowed, t.size)
        k == "live:music" -> MusicTile(env.notifConnected, t.size)
        k == "live:photos" -> PhotoTile(env.photos, t.size, env.photoHint)
        k == "live:notif" -> NotifSummaryTile(env.notifConnected, env.notifs, env.byPkg, t.size)
        k.startsWith("widget:") -> k.removePrefix("widget:").toIntOrNull()?.let { id ->
            val d = LocalDensity.current.density
            WidgetTile(env.widgets, id, (widthPx / d).toInt(), (heightPx / d).toInt())
        }
        else -> {
            val app = env.apps[if (k.startsWith("gx|")) k.substringAfterLast('|') else k]
            val shown = remember(app, t.label) { if (app != null && t.label != null) app.copy(label = t.label) else app }
            if (shown != null) AppTile(shown, t.size, env.notifs[shown.pkg])
        }
    }
}

/** I pallini della tile selezionata: pulsanti agli angoli e, a metà dei lati, le prese per ridimensionarla. */
@Composable
private fun Knobs(
    tile: Tile,
    ctl: StartCtl,
    fallback: Rect,
    app: AppInfo?,
    onInfo: (String) -> Unit,
    onDelete: () -> Unit,
    onOptions: () -> Unit
) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 600f)) }
    val sizing = ctl.sizing?.grip
    // sulle caselle piccole anche i pallini sono un po' più piccoli
    val small = if (ctl.grid.cell < with(LocalDensity.current) { 78.dp.toPx() }) 0.8f else 1f
    // seguono la tile mentre si muove o cambia misura; quello in uso sta sulla cornice, sotto il dito
    fun Modifier.at(x: Float, y: Float) = zIndex(5f).offset {
        val c = ctl.knob(ctl.sizing?.frame(ctl.scroll.value, ctl.grid) ?: ctl.places[tile.key]?.value ?: fallback, x, y)
        IntOffset((c.x - 22.dp.toPx()).roundToInt(), (c.y - 22.dp.toPx()).roundToInt())
    }.graphicsLayer { scaleX = pop.value * small; scaleY = pop.value * small }

    @Composable
    fun round(icon: ImageVector, name: String, tint: Color, x: Float, y: Float, onClick: (() -> Unit)?) {
        Box(
            Modifier.at(x, y).size(44.dp)
                .then(
                    if (onClick == null) Modifier
                    else Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(32.dp).shadow(4.dp, CircleShape).background(Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) { Icon(icon, name, tint = tint, modifier = Modifier.size(18.dp)) }
        }
    }

    if (sizing == null) {
        if (app != null) round(Icons.Outlined.Info, "Info app", Color.Black, 0f, 0f) { onInfo(app.pkg) }
        if (tile.key != ADD_KEY) round(Icons.Outlined.Delete, "Togli dalla Start", Color(0xFFD32F2F), 1f, 0f, onDelete)
        round(Icons.Outlined.Settings, "Opzioni", Color.Black, 0f, 1f, onOptions)
    }
    if (!tile.isHeader) {
        for (g in Grip.entries) {
            if (sizing != null && sizing != g) continue
            if (g == Grip.CORNER) {
                round(Icons.Outlined.Fullscreen, "Ridimensiona", Color.Black, 1f, 1f, null)
            } else {
                // sul bordo dello schermo niente gesto Indietro mentre si tira il pallino
                Box(Modifier.at(g.x, g.y).size(44.dp).systemGestureExclusion(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(16.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape).border(3.dp, Color(0xFF2E2E2E), CircleShape))
                }
            }
        }
    }
}
