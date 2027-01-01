package com.marco.wlandroid

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Tile che ogni tanto si gira (asse orizzontale, come Windows Phone) mostrando il retro. */
@Composable
fun FlipTile(
    canFlip: Boolean,
    periodMs: Long,
    seed: Int,
    front: @Composable () -> Unit,
    back: @Composable () -> Unit
) {
    var showBack by remember { mutableStateOf(false) }
    LaunchedEffect(canFlip, periodMs) {
        if (canFlip) {
            delay(1500L + (seed and 0xFF) * 40L)
            while (true) {
                showBack = !showBack
                delay(periodMs)
            }
        } else {
            showBack = false
        }
    }
    // l'angolo si legge solo in fase di disegno: la tile si ricompone una volta sola, a metà giro
    val rot = animateFloatAsState(
        if (showBack) 180f else 0f,
        tween(750, easing = CubicBezierEasing(0.5f, 0f, 0.15f, 1f)),
        label = "flip"
    )
    val onBack by remember { derivedStateOf { rot.value > 90f } }
    val dens = LocalDensity.current.density
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                rotationX = rot.value
                cameraDistance = 14f * dens
            }
    ) {
        if (!onBack) {
            front()
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationX = 180f }
            ) { back() }
        }
    }
}

// ---------- Tile app ----------

@Composable
fun AppTile(app: AppInfo, size: TileSize, notif: NotifInfo?) {
    val canFlip = notif != null && size != TileSize.SMALL
    FlipTile(
        canFlip = canFlip,
        periodMs = 6000L,
        seed = app.key.hashCode(),
        front = { AppFront(app, size, notif) },
        back = { NotifBack(app.label, notif) }
    )
}

/** Icona dell'app sulle tile: bianca in stile Windows Phone, oppure a colori. */
@Composable
fun AppIcon(app: AppInfo, modifier: Modifier) {
    val mono = if (TileUi.mono) app.mono else null
    Image(bitmap = mono ?: app.icon, contentDescription = app.label, modifier = modifier)
}

/** Nome in basso: centrato sulle tile piccole, a sinistra sulle altre come su Windows Phone. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.TileName(text: String, small: Boolean) {
    if (small && !TileUi.smallNames) return
    Text(
        text,
        color = Color.White,
        fontSize = if (small) 11.sp else 13.sp,
        lineHeight = if (small) 14.sp else 17.sp,
        maxLines = 1,
        textAlign = if (small) TextAlign.Center else TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(
                start = if (small) 3.dp else 8.dp,
                end = if (small) 3.dp else 30.dp,
                bottom = if (small) 4.dp else 6.dp
            )
    )
}

/** Spostamento del simbolo verso l'alto, per lasciare posto al nome. */
private fun glyphLift(small: Boolean) = if (!small) (-5).dp else if (TileUi.smallNames) (-7).dp else 0.dp

/** Simbolo bianco al centro con il nome in basso. */
@Composable
fun TileGlyph(icon: ImageVector, label: String?, size: TileSize) {
    val small = size == TileSize.SMALL
    Box(Modifier.fillMaxSize()) {
        Icon(
            icon, label, tint = Color.White,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = if (small) 0.dp else (-5).dp)
                .size(if (small) 32.dp else 42.dp)
        )
        if (!small && label != null) TileName(label, false)
    }
}

@Composable
private fun AppFront(app: AppInfo, size: TileSize, notif: NotifInfo?) {
    Box(Modifier.fillMaxSize()) {
        val small = size == TileSize.SMALL
        val fraction = if (!small) 0.5f else if (TileUi.smallNames) 0.52f else 0.62f
        AppIcon(
            app,
            Modifier
                .align(Alignment.Center)
                .offset(y = glyphLift(small))
                .fillMaxSize(fraction)
        )
        TileName(app.label, small)
        if (notif != null) {
            // contatore bianco: accanto al simbolo sulle piccole, in basso a destra sulle altre
            Text(
                if (notif.count > 99) "99+" else "${notif.count}",
                color = Color.White,
                fontSize = if (small) 14.sp else 18.sp,
                lineHeight = if (small) 16.sp else 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(if (small) Alignment.TopEnd else Alignment.BottomEnd)
                    .padding(horizontal = if (small) 6.dp else 9.dp, vertical = if (small) 4.dp else 5.dp)
            )
        }
    }
}

@Composable
private fun NotifBack(label: String, notif: NotifInfo?) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                notif?.title.orEmpty(),
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                notif?.text.orEmpty(),
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            if ((notif?.count ?: 0) > 1) "$label · ${notif?.count}" else label,
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 12.sp,
            lineHeight = 15.sp,
            maxLines = 1
        )
    }
}

// ---------- Orologio ----------

/** Ora attuale, aggiornata allo scoccare di ogni minuto. */
@Composable
fun rememberNow(): LocalDateTime {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 20L)
        }
    }
    return now
}

@Composable
fun ClockTile(size: TileSize) {
    val now = rememberNow()
    val time = now.format(DateTimeFormatter.ofPattern("HH:mm"))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))
    if (size == TileSize.SMALL) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(time, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Light)
        }
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                time,
                color = Color.White,
                fontSize = if (size == TileSize.MEDIUM) 34.sp else 54.sp,
                fontWeight = FontWeight.Light
            )
            Text(date, color = Color.White, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2)
        }
    }
}

// ---------- Meteo ----------

@Composable
fun WeatherTile(weather: Weather?, status: String?, size: TileSize) {
    if (weather == null) {
        Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
            Text(status ?: "Meteo…", color = Color.White, fontSize = 14.sp)
        }
    } else {
        FlipTile(
            canFlip = size != TileSize.SMALL,
            periodMs = 7000L,
            seed = 3,
            front = { WeatherFront(weather, size) },
            back = { WeatherBack(weather) }
        )
    }
}

/** Simboli meteo bianchi e piatti, come sulle tile di Windows Phone. */
private fun weatherIcon(code: Int): ImageVector = when (code) {
    0 -> Icons.Filled.WbSunny
    1, 2 -> Icons.Filled.CloudQueue
    in 51..57 -> Icons.Filled.Grain
    in 61..67, in 80..82 -> Icons.Filled.WaterDrop
    in 71..77, 85, 86 -> Icons.Filled.AcUnit
    in 95..99 -> Icons.Filled.Thunderstorm
    else -> Icons.Filled.Cloud
}

@Composable
private fun WeatherFront(w: Weather, size: TileSize) {
    if (size == TileSize.SMALL) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(weatherIcon(w.code), weatherText(w.code), tint = Color.White, modifier = Modifier.size(26.dp))
            Text("${w.temp}°", color = Color.White, fontSize = 14.sp)
        }
    } else {
        Row(
            Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                weatherIcon(w.code), null, tint = Color.White,
                modifier = Modifier.size(if (size == TileSize.MEDIUM) 42.dp else 60.dp)
            )
            Column(Modifier.padding(start = 10.dp)) {
                Text(
                    "${w.temp}°",
                    color = Color.White,
                    fontSize = if (size == TileSize.MEDIUM) 30.sp else 44.sp,
                    fontWeight = FontWeight.Light
                )
                Text(weatherText(w.code), color = Color.White, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WeatherBack(w: Weather) {
    val names = listOf("Oggi", "Domani", "Dopodomani")
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        w.days.take(3).forEachIndexed { i, d ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(names.getOrElse(i) { "" }, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1)
                Text("${d.first}° / ${d.second}°", color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1)
            }
        }
    }
}

// ---------- Foto ----------

@Composable
fun PhotoTile(photos: List<ImageBitmap>, size: TileSize, hint: String) {
    if (photos.isEmpty()) {
        TileGlyph(Icons.Filled.Photo, hint, size)
    } else {
        var index by remember { mutableIntStateOf(0) }
        LaunchedEffect(photos.size) {
            index = 0
            while (photos.size > 1) {
                delay(6000L)
                index = (index + 1) % photos.size
            }
        }
        Crossfade(targetState = index, animationSpec = tween(1200), label = "photos") { i ->
            val pan = remember { Animatable(if (i % 2 == 0) 1f else -1f) }
            LaunchedEffect(Unit) { pan.animateTo(-pan.value, tween(7400, easing = LinearEasing)) }
            Image(
                bitmap = photos[i.coerceIn(0, photos.size - 1)],
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // la foto scorre piano, come l'hub Foto di Windows Phone
                        scaleX = 1.16f
                        scaleY = 1.16f
                        translationY = this.size.height * 0.08f * pan.value
                    }
            )
        }
    }
}

// ---------- Riepilogo notifiche ----------

@Composable
fun NotifSummaryTile(
    connected: Boolean,
    notifs: Map<String, NotifInfo>,
    appsByPkg: Map<String, AppInfo>,
    size: TileSize
) {
    if (!connected) {
        TileGlyph(Icons.Filled.Notifications, "Tocca per attivare le notifiche", size)
    } else {
        val total = notifs.values.sumOf { it.count }
        val latestEntry = notifs.entries.maxByOrNull { it.value.time }
        FlipTile(
            canFlip = latestEntry != null && size != TileSize.SMALL,
            periodMs = 6000L,
            seed = 5,
            front = {
                val small = size == TileSize.SMALL
                Box(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.align(Alignment.Center).offset(y = if (small) 0.dp else (-5).dp),
                        horizontalArrangement = Arrangement.spacedBy(if (small) 4.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Notifications, null, tint = Color.White, modifier = Modifier.size(if (small) 24.dp else 34.dp))
                        Text(
                            "$total",
                            color = Color.White,
                            fontSize = if (small) 20.sp else 36.sp,
                            lineHeight = if (small) 22.sp else 40.sp,
                            fontWeight = FontWeight.Light
                        )
                    }
                    if (!small) TileName("Notifiche", false)
                }
            },
            back = {
                NotifBack(
                    label = latestEntry?.let { appsByPkg[it.key]?.label ?: it.key }.orEmpty(),
                    notif = latestEntry?.value
                )
            }
        )
    }
}

// ---------- Tile fissa "+" ----------

@Composable
fun AddTile(size: TileSize, corner: Int = 0) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val r = corner.dp.toPx()
            val stroke = 7.dp.toPx().coerceAtMost(this@Canvas.size.minDimension / 4f)
            val outer = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        0f, 0f, this@Canvas.size.width, this@Canvas.size.height,
                        androidx.compose.ui.geometry.CornerRadius(r, r)
                    )
                )
            }
            val ri = (r - stroke).coerceAtLeast(0f)
            val inner = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        stroke, stroke, this@Canvas.size.width - stroke, this@Canvas.size.height - stroke,
                        androidx.compose.ui.geometry.CornerRadius(ri, ri)
                    )
                )
            }
            val ring = androidx.compose.ui.graphics.Path.combine(
                androidx.compose.ui.graphics.PathOperation.Difference, outer, inner
            )
            clipPath(ring) {
                val gap = 5.dp.toPx()
                val w = this@Canvas.size.width
                val h = this@Canvas.size.height
                var x = -h
                while (x < w) {
                    drawLine(
                        Color(0xFFF0A30A),
                        androidx.compose.ui.geometry.Offset(x, h),
                        androidx.compose.ui.geometry.Offset(x + h, 0f),
                        strokeWidth = 2.dp.toPx()
                    )
                    x += gap
                }
            }
        }
        Text(
            "+",
            color = Color.White,
            fontSize = if (size == TileSize.SMALL) 34.sp else 56.sp,
            fontWeight = FontWeight.Light
        )
    }
}

// ---------- Tile "Applicazioni" (apre l'elenco app) ----------

@Composable
fun AppsTile(size: TileSize, label: String? = null) {
    val small = size == TileSize.SMALL
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.Center)
                .offset(y = glyphLift(small)),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            repeat(3) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(3) {
                        Box(
                            Modifier
                                .size(if (small) 8.dp else 10.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }
        }
        TileName(label ?: "Applicazioni", small)
    }
}

// ---------- Etichetta di sezione ----------

@Composable
fun HeaderLabel(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        Text(
            text,
            color = Color.White,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

// ---------- Azione del launcher ----------

@Composable
fun ActionTile(action: LAction?, size: TileSize, label: String? = null) {
    val small = size == TileSize.SMALL
    Box(Modifier.fillMaxSize()) {
        if (action != null) {
            Icon(
                action.icon,
                contentDescription = action.label,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = glyphLift(small))
                    .size(if (small) 32.dp else 44.dp)
            )
        TileName(label ?: action.label, small)
        }
    }
}

// ---------- Collegamento ----------

@Composable
fun LinkTile(name: String, icon: ImageBitmap?, size: TileSize) {
    if (icon != null) {
        AppFront(AppInfo(name, "", "", icon), size, null)
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                name.take(1).uppercase(),
                color = Color.White,
                fontSize = if (size == TileSize.SMALL) 28.sp else 48.sp,
                fontWeight = FontWeight.Light
            )
        }
    }
}

// ---------- Contatto ----------

@Composable
fun ContactTile(name: String, photo: ImageBitmap?, size: TileSize) {
    Box(Modifier.fillMaxSize()) {
        if (photo != null) {
            Image(
                bitmap = photo,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                name.take(1).uppercase(),
                color = Color.White,
                fontSize = if (size == TileSize.SMALL) 28.sp else 56.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Text(
            name,
            color = Color.White,
            fontSize = if (size == TileSize.SMALL) 11.sp else 13.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 4.dp, vertical = 4.dp)
        )
    }
}

// ---------- Gruppo di tile ----------

@Composable
fun GroupTile(
    name: String,
    apps: List<AppInfo>,
    size: TileSize,
    color: Color,
    expanded: Boolean,
    icon: ImageBitmap?,
    image: ImageBitmap?,
    showLabel: Boolean
) {
    val label = showLabel && name.isNotBlank()
    @Composable
    fun content(mod: Modifier) {
        BoxWithConstraints(mod.background(color)) {
            if (image != null) {
                Image(
                    image, null, Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
            } else if (icon != null) {
                Image(
                    icon, null,
                    Modifier
                        .align(Alignment.Center)
                        .size(minOf(maxWidth, maxHeight) * 0.5f)
                )
            } else {
                // cartella stile Windows Phone: griglia 2x2 di mini icone
                val side = minOf(maxWidth.value, maxHeight.value - (if (label) 14f else 0f)) * 0.68f
                val mini = (side - 4f) / 2f
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = ((maxHeight.value - (if (label) 14f else 0f) - side) / 2f).coerceAtLeast(2f).dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    apps.take(4).chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { a -> AppIcon(a, Modifier.size(mini.dp)) }
                        }
                    }
                }
            }
            if (label) {
                Text(
                    name,
                    color = Color.White,
                    fontSize = 11.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Start,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.8f)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        content(Modifier.fillMaxSize())
        androidx.compose.material3.Icon(
            if (expanded) androidx.compose.material.icons.Icons.Outlined.KeyboardArrowUp
            else androidx.compose.material.icons.Icons.Outlined.KeyboardArrowDown,
            null,
            tint = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).size(22.dp)
        )
    }
}

// ---------- Cubo: le app ruotano in 3D una dopo l'altra ----------

@Composable
fun CubeTile(apps: List<AppInfo>, index: Int, onIndex: (Int) -> Unit, size: TileSize) {
    if (apps.isEmpty()) return
    var shown by remember { mutableIntStateOf(index.coerceIn(0, apps.size - 1)) }
    val rot = remember { Animatable(0f) }
    val dens = LocalDensity.current.density
    LaunchedEffect(apps.size) {
        delay(1500)
        while (apps.size > 1) {
            delay(3500)
            rot.animateTo(90f, tween(350))
            shown = (shown + 1) % apps.size
            onIndex(shown)
            rot.snapTo(-90f)
            rot.animateTo(0f, tween(350))
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                rotationY = rot.value
                cameraDistance = 16f * dens
            }
    ) {
        AppFront(apps[shown.coerceIn(0, apps.size - 1)], size, null)
    }
}
