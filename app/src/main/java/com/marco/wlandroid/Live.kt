package com.marco.wlandroid

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.MediaStore
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

// ---------- Notifiche ----------

data class NotifInfo(val count: Int, val title: String, val text: String, val time: Long)

object NotificationHub {
    val state = MutableStateFlow<Map<String, NotifInfo>>(emptyMap())
    val connected = MutableStateFlow(false)
}

class WLNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        NotificationHub.connected.value = true
        MediaHub.start(this)
        refresh()
    }

    override fun onListenerDisconnected() {
        NotificationHub.connected.value = false
        MediaHub.stop()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refresh()
    }

    private fun refresh() {
        val list: List<StatusBarNotification> = try {
            activeNotifications?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        val map = list
            .filter { it.packageName != applicationContext.packageName }
            .filter { !it.isOngoing } // musica, download e servizi non sono notifiche da contare
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .groupBy { it.packageName }
            .mapValues { entry ->
                val l = entry.value
                val latest = l.maxByOrNull { it.postTime } ?: l.first()
                val ex = latest.notification.extras
                NotifInfo(
                    count = l.size,
                    title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    text = (ex.getCharSequence(Notification.EXTRA_TEXT)
                        ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty(),
                    time = latest.postTime
                )
            }
        NotificationHub.state.value = map
    }
}

// ---------- Meteo (Open-Meteo, senza chiave API) ----------

/** days = lista di (min, max) per oggi, domani, dopodomani. */
data class Weather(val temp: Int, val code: Int, val days: List<Pair<Int, Int>>, val updated: Long)

fun Weather.toJson(): String {
    val d = JSONArray()
    days.forEach { d.put(JSONArray().put(it.first).put(it.second)) }
    return JSONObject().put("t", temp).put("c", code).put("u", updated).put("d", d).toString()
}

fun parseWeather(s: String?): Weather? {
    if (s.isNullOrEmpty()) return null
    return try {
        val o = JSONObject(s)
        val a = o.getJSONArray("d")
        val days = (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getInt(0) to p.getInt(1) } }
        Weather(o.getInt("t"), o.getInt("c"), days, o.getLong("u"))
    } catch (e: Exception) {
        null
    }
}

suspend fun fetchWeather(lat: Double, lon: Double): Weather? = withContext(Dispatchers.IO) {
    try {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=3"
        )
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 10000
        val body = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        val o = JSONObject(body)
        val cur = o.getJSONObject("current")
        val d = o.getJSONObject("daily")
        val mx = d.getJSONArray("temperature_2m_max")
        val mn = d.getJSONArray("temperature_2m_min")
        val days = (0 until mx.length()).map {
            Math.round(mn.getDouble(it)).toInt() to Math.round(mx.getDouble(it)).toInt()
        }
        Weather(
            Math.round(cur.getDouble("temperature_2m")).toInt(),
            cur.getInt("weather_code"),
            days,
            System.currentTimeMillis()
        )
    } catch (e: Exception) {
        null
    }
}

fun weatherText(code: Int): String = when (code) {
    0 -> "Sereno"
    1, 2 -> "Poco nuvoloso"
    3 -> "Nuvoloso"
    45, 48 -> "Nebbia"
    in 51..57 -> "Pioggerella"
    in 61..67 -> "Pioggia"
    in 71..77 -> "Neve"
    in 80..82 -> "Rovesci"
    85, 86 -> "Neve"
    in 95..99 -> "Temporale"
    else -> ""
}

fun hasLocationPermission(ctx: Context): Boolean =
    ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
fun lastLocation(ctx: Context): Pair<Double, Double>? {
    if (!hasLocationPermission(ctx)) return null
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val best = lm.getProviders(true)
        .mapNotNull {
            try {
                lm.getLastKnownLocation(it)
            } catch (e: Exception) {
                null
            }
        }
        .maxByOrNull { it.time }
    return best?.let { it.latitude to it.longitude }
}

/** Ultima posizione nota o, se il telefono non ne ha una, una rilevata adesso (al massimo 15 secondi). */
@SuppressLint("MissingPermission")
suspend fun findLocation(ctx: Context): Pair<Double, Double>? {
    lastLocation(ctx)?.let { return it }
    if (!hasLocationPermission(ctx)) return null
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .firstOrNull { it in lm.getProviders(true) } ?: return null
    return withTimeoutOrNull(15_000L) {
        suspendCancellableCoroutine { cont ->
            val cancel = CancellationSignal()
            cont.invokeOnCancellation { cancel.cancel() }
            try {
                lm.getCurrentLocation(provider, cancel, ctx.mainExecutor) { l ->
                    if (cont.isActive) cont.resume(l?.let { it.latitude to it.longitude })
                }
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }
}

// ---------- Foto ----------

/** Permessi per leggere le foto; da Android 14 basta anche l'accesso alle sole foto scelte. */
val PHOTO_PERMISSIONS: Array<String> = when {
    Build.VERSION.SDK_INT >= 34 ->
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

fun hasPhotoPermission(ctx: Context): Boolean =
    PHOTO_PERMISSIONS.any { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** Le ultime foto scattate (cartella della fotocamera, senza schermate); se non ce ne sono, le ultime immagini. */
suspend fun recentPhotos(ctx: Context, max: Int = 12): List<ImageBitmap> = withContext(Dispatchers.IO) {
    fun query(where: String?, args: Array<String>?): List<Uri> = try {
        val q = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, where)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Images.Media.DATE_ADDED))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(ContentResolver.QUERY_ARG_LIMIT, max)
        }
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        ctx.contentResolver.query(base, arrayOf(MediaStore.Images.Media._ID), q, null)?.use { c ->
            val l = ArrayList<Uri>()
            while (c.moveToNext()) l.add(ContentUris.withAppendedId(base, c.getLong(0)))
            l
        } ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }
    val path = MediaStore.Images.Media.RELATIVE_PATH
    query("$path LIKE ? AND $path NOT LIKE ?", arrayOf("DCIM/%", "%creenshot%"))
        .ifEmpty { query(null, null) }
        .mapNotNull { u ->
            try {
                ctx.contentResolver.loadThumbnail(u, Size(720, 720), null).asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
}

fun loadThumb(ctx: Context, uri: Uri, max: Int = 600): ImageBitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var s = 1
        while (bounds.outWidth / s > max * 2 || bounds.outHeight / s > max * 2) s *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = s }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}
