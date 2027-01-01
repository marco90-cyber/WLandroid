package com.marco.wlandroid

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// ---------- Musica in riproduzione ----------

data class NowPlaying(val pkg: String, val title: String, val artist: String, val art: ImageBitmap?, val playing: Boolean)

/** Segue le sessioni multimediali attive (serve l'accesso alle notifiche). */
object MediaHub {
    val state = MutableStateFlow<NowPlaying?>(null)
    private var manager: MediaSessionManager? = null
    private var controller: MediaController? = null

    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it.orEmpty()) }
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = pick(emptyList())
    }

    fun start(ctx: Context) {
        try {
            val m = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val me = ComponentName(ctx, WLNotificationListener::class.java)
            m.addOnActiveSessionsChangedListener(onSessions, me, Handler(Looper.getMainLooper()))
            manager = m
            pick(m.getActiveSessions(me))
        } catch (e: Exception) {
        }
    }

    fun stop() {
        try {
            manager?.removeOnActiveSessionsChangedListener(onSessions)
        } catch (e: Exception) {
        }
        manager = null
        pick(emptyList())
    }

    private fun pick(list: List<MediaController>) {
        controller?.unregisterCallback(callback)
        controller = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        controller?.registerCallback(callback, Handler(Looper.getMainLooper()))
        publish()
    }

    private fun publish() {
        val c = controller
        val md = c?.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (c == null || title.isNullOrBlank()) {
            state.value = null
            return
        }
        val bmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        state.value = NowPlaying(
            c.packageName, title,
            md?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
            bmp?.asImageBitmap(),
            c.playbackState?.state == PlaybackState.STATE_PLAYING
        )
    }

    fun toggle() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }
}

@Composable
fun MusicTile(connected: Boolean, size: TileSize) {
    val np by MediaHub.state.collectAsState()
    val m = np
    val small = size == TileSize.SMALL
    if (m == null) {
        TileGlyph(
            Icons.Filled.MusicNote,
            if (connected) "Musica" else "Tocca per attivare la musica",
            size
        )
        return
    }
    Box(Modifier.fillMaxSize()) {
        if (m.art != null) {
            Image(m.art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (!small) Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.2f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))
                )
            )
        } else if (small) {
            TileGlyph(Icons.Filled.MusicNote, null, size)
        }
        if (!small) {
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 8.dp, end = 44.dp, bottom = 6.dp)) {
                Text(m.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (m.artist.isNotBlank()) {
                    Text(m.artist, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(48.dp).clickable { MediaHub.toggle() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (m.playing) "Pausa" else "Riproduci",
                    tint = Color.White, modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

// ---------- Calendario ----------

data class CalEvent(val title: String, val begin: Long, val allDay: Boolean, val place: String)

fun hasCalendarPermission(ctx: Context): Boolean =
    ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

/** Il primo appuntamento non ancora finito nei prossimi 7 giorni. */
suspend fun nextEvent(ctx: Context): CalEvent? = withContext(Dispatchers.IO) {
    if (!hasCalendarPermission(ctx)) return@withContext null
    try {
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, now + 7 * 24 * 3600 * 1000L)
        }.build()
        ctx.contentResolver.query(
            uri,
            arrayOf(
                CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION
            ),
            "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { c ->
            if (c.moveToFirst()) {
                CalEvent(c.getString(0) ?: "Senza titolo", c.getLong(1), c.getInt(2) == 1, c.getString(3).orEmpty())
            } else {
                null
            }
        }
    } catch (e: Exception) {
        null
    }
}

private fun eventWhen(e: CalEvent, today: LocalDate): String {
    // gli eventi di tutto il giorno sono salvati in UTC
    val z = Instant.ofEpochMilli(e.begin).atZone(if (e.allDay) ZoneOffset.UTC else ZoneId.systemDefault())
    val day = when (z.toLocalDate()) {
        today -> "Oggi"
        today.plusDays(1) -> "Domani"
        else -> if (z.toLocalDate().isBefore(today)) "In corso" else z.format(DateTimeFormatter.ofPattern("EEEE d"))
    }
    return if (e.allDay) day else "$day, ${z.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}

@Composable
fun CalendarTile(event: CalEvent?, allowed: Boolean, size: TileSize) {
    val today = rememberNow().toLocalDate()
    val dow = today.format(DateTimeFormatter.ofPattern("EEE"))
    if (size == TileSize.SMALL) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(dow, color = Color.White, fontSize = 12.sp, lineHeight = 14.sp)
            Text("${today.dayOfMonth}", color = Color.White, fontSize = 30.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light)
        }
        return
    }
    Box(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)) {
        Column(Modifier.align(Alignment.TopStart)) {
            Text(
                event?.title ?: if (allowed) "Nessun impegno" else "Tocca per il calendario",
                color = Color.White, fontSize = 15.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (event != null) {
                Text(eventWhen(event, today), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
            }
        }
        Text(
            "$dow ${today.dayOfMonth}", color = Color.White, fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.Light,
            modifier = Modifier.align(Alignment.BottomEnd)
        )
    }
}

fun openCalendar(ctx: Context) {
    val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also {
        ContentUris.appendId(it, System.currentTimeMillis())
    }.build()
    openIntent(ctx, Intent(Intent.ACTION_VIEW, uri))
}

fun openAlarms(ctx: Context) = openIntent(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS))

fun openPackage(ctx: Context, pkg: String) {
    ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { openIntent(ctx, it) }
}

/** Apre la galleria del telefono. */
fun openGallery(ctx: Context) = openIntent(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY))

private fun openIntent(ctx: Context, i: Intent) {
    try {
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
    }
}
