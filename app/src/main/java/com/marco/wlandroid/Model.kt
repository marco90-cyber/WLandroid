package com.marco.wlandroid

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AppInfo(val label: String, val pkg: String, val cls: String, val icon: ImageBitmap, val mono: ImageBitmap? = null) {
    val key: String get() = "$pkg/$cls"
}

/** True se il tile ha un'etichetta testuale che si può rinominare. */
fun supportsLabel(key: String, isApp: Boolean): Boolean =
    isApp || key.startsWith("act:") || key.startsWith("link:") || key.startsWith("contact:") ||
        key.startsWith("group:") || key.startsWith("sys:apps") || key.startsWith("hdr:")

fun newUid(): String = java.lang.Long.toString(System.nanoTime(), 36)

// ---------- Start predefinita ----------

private fun pickApp(ctx: Context, apps: List<AppInfo>, pkgs: List<String>, intent: Intent?): AppInfo? {
    for (p in pkgs) apps.firstOrNull { it.pkg == p }?.let { return it }
    if (intent != null) {
        val list = try {
            ctx.packageManager.queryIntentActivities(intent, 0)
        } catch (e: Exception) {
            emptyList()
        }
        for (ri in list) apps.firstOrNull { it.pkg == ri.activityInfo.packageName }?.let { return it }
    }
    return null
}

private fun mainCat(cat: String) = Intent(Intent.ACTION_MAIN).addCategory(cat)

/** Layout iniziale: meteo + orologio, poi le sezioni Contact, Camera & Photos e Apps. */
fun defaultTiles(ctx: Context, apps: List<AppInfo>): List<Tile> {
    val phone = pickApp(ctx, apps, listOf("com.google.android.dialer"), Intent(Intent.ACTION_DIAL, Uri.parse("tel:")))
    val messages = pickApp(ctx, apps, listOf("com.google.android.apps.messaging"), mainCat(Intent.CATEGORY_APP_MESSAGING))
    val gmail = pickApp(ctx, apps, listOf("com.google.android.gm"), mainCat(Intent.CATEGORY_APP_EMAIL))
    val contacts = pickApp(ctx, apps, listOf("com.google.android.contacts"), mainCat(Intent.CATEGORY_APP_CONTACTS))
    val camera = pickApp(ctx, apps, emptyList(), Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
    val photos = pickApp(ctx, apps, listOf("com.google.android.apps.photos"), mainCat(Intent.CATEGORY_APP_GALLERY))
    val chrome = pickApp(ctx, apps, listOf("com.android.chrome"), mainCat(Intent.CATEGORY_APP_BROWSER))
    val play = pickApp(ctx, apps, listOf("com.android.vending"), null)
    val calc = pickApp(ctx, apps, listOf("com.google.android.calculator"), mainCat(Intent.CATEGORY_APP_CALCULATOR))

    val out = mutableListOf<Tile>()
    val used = mutableSetOf<String>()
    out.add(Tile("live:weather", 2, 1))
    out.add(Tile("live:clock", 2, 1))

    fun section(title: String, vararg items: Pair<AppInfo?, Int>) {
        val found = items.filter { it.first != null }
        if (found.isEmpty()) return
        out.add(Tile("hdr:$title", BASE_COLUMNS, 1))
        for ((a, w) in found) {
            if (a != null && used.add(a.key)) out.add(Tile(a.key, w, 1))
        }
    }
    section("Contact", phone to 1, messages to 1, gmail to 1, contacts to 1)
    section("Camera & Photos", camera to 2, photos to 2)

    out.add(Tile("hdr:Apps", BASE_COLUMNS, 1))
    for (a in listOf(chrome, play)) if (a != null && used.add(a.key)) out.add(Tile(a.key, 1, 1))
    out.add(Tile("sys:apps", 1, 1))
    out.add(Tile(ADD_KEY, 1, 1))
    if (calc != null && used.add(calc.key)) out.add(Tile(calc.key, 1, 1))
    return out
}

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("wl", Context.MODE_PRIVATE)

    /** True se la Start è già stata salvata almeno una volta (installazione esistente). */
    fun hasSavedTiles(): Boolean = p.contains("tiles")

    fun extra(key: String): JSONObject? {
        val s = p.getString("x:$key", null) ?: return null
        return try {
            JSONObject(s)
        } catch (e: Exception) {
            null
        }
    }

    fun putExtra(key: String, o: JSONObject) = p.edit().putString("x:$key", o.toString()).apply()

    fun removeExtra(key: String) = p.edit().remove("x:$key").apply()

    fun loadTiles(): List<Tile> {
        val s = p.getString("tiles", null) ?: return withAddTile(emptyList())
        return try {
            val a = JSONArray(s)
            withAddTile((0 until a.length()).map {
                val o = a.getJSONObject(it)
                if (o.has("w")) {
                    Tile(
                        o.getString("k"),
                        o.getInt("w").coerceIn(1, 12),
                        o.getInt("h").coerceIn(1, 12),
                        if (o.has("c")) o.getInt("c") else null,
                        if (o.has("l")) o.getString("l") else null,
                        o.optInt("x", -1),
                        o.optInt("y", -1),
                        o.optInt("hx", -1),
                        o.optInt("hy", -1)
                    )
                } else {
                    val sz = TileSize.valueOf(o.getString("s"))
                    Tile(o.getString("k"), sz.w, sz.h)
                }
            })
        } catch (e: Exception) {
            withAddTile(emptyList())
        }
    }

    fun saveTiles(list: List<Tile>) {
        val a = JSONArray()
        list.forEach { t ->
            val o = JSONObject().put("k", t.key).put("w", t.w).put("h", t.h).put("x", t.col).put("y", t.row)
            t.color?.let { o.put("c", it) }
            t.label?.let { o.put("l", it) }
            if (t.homeRow >= 0) o.put("hx", t.homeCol).put("hy", t.homeRow)
            a.put(o)
        }
        p.edit().putString("tiles", a.toString()).apply()
    }

    var accent: Int
        get() = p.getInt("accent", 0xFF1BA1E2.toInt())
        set(v) = p.edit().putInt("accent", v).apply()

    var dark: Boolean
        get() = p.getBoolean("dark", true)
        set(v) = p.edit().putBoolean("dark", v).apply()

    var locked: Boolean
        get() = p.getBoolean("locked", false)
        set(v) = p.edit().putBoolean("locked", v).apply()

    var pinch: Boolean
        get() = p.getBoolean("pinch", true)
        set(v) = p.edit().putBoolean("pinch", v).apply()

    /** 0 = sistema, 1 = verticale, 2 = orizzontale */
    var orientation: Int
        get() = p.getInt("orientation", 1)
        set(v) = p.edit().putInt("orientation", v).apply()

    var landscapeFill: Boolean
        get() = p.getBoolean("landscapeFill", true)
        set(v) = p.edit().putBoolean("landscapeFill", v).apply()

    var appGrid: Boolean
        get() = p.getBoolean("appGrid", false)
        set(v) = p.edit().putBoolean("appGrid", v).apply()

    /** icone bianche sulle tile (stile Windows Phone) */
    var monoIcons: Boolean
        get() = p.getBoolean("monoIcons", true)
        set(v) = p.edit().putBoolean("monoIcons", v).apply()

    var smallNames: Boolean
        get() = p.getBoolean("smallNames", true)
        set(v) = p.edit().putBoolean("smallNames", v).apply()

    /** immagine di sfondo visibile solo dentro le tile */
    var wallTiles: Boolean
        get() = p.getBoolean("wallTiles", false)
        set(v) = p.edit().putBoolean("wallTiles", v).apply()

    /** colonne in verticale: 4, oppure 6 con "Mostra più riquadri" */
    var columns: Int
        get() = if (p.getInt("columns", BASE_COLUMNS) == 6) 6 else BASE_COLUMNS
        set(v) = p.edit().putInt("columns", v).apply()

    /** la tile Foto mostra da sola le ultime foto scattate */
    var photoAuto: Boolean
        get() = p.getBoolean("photoAuto", true)
        set(v) = p.edit().putBoolean("photoAuto", v).apply()

    /** dove stavano le tile l'ultima volta con [cols] colonne */
    fun spots(cols: Int): Map<String, Spot> = try {
        val o = JSONObject(p.getString("spots$cols", null) ?: "{}")
        o.keys().asSequence().associateWith { k ->
            val a = o.getJSONArray(k)
            Spot(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3), a.getInt(4), a.getInt(5))
        }
    } catch (e: Exception) {
        emptyMap()
    }

    fun saveSpots(cols: Int, tiles: List<Tile>) {
        val o = JSONObject()
        for (t in tiles) o.put(t.key, JSONArray(listOf(t.col, t.row, t.homeCol, t.homeRow, t.w, t.h)))
        p.edit().putString("spots$cols", o.toString()).apply()
    }

    fun clearSpots() = p.edit().remove("spots4").remove("spots6").apply()

    var wallDim: Int
        get() = p.getInt("wallDim", 0)
        set(v) = p.edit().putInt("wallDim", v).apply()

    var wallBlur: Int
        get() = p.getInt("wallBlur", 0)
        set(v) = p.edit().putInt("wallBlur", v).apply()

    var wallParallax: Boolean
        get() = p.getBoolean("wallParallax", true)
        set(v) = p.edit().putBoolean("wallParallax", v).apply()

    /** effetto delle tile (vedi Fx) */
    var tileFx: Int
        get() = p.getInt("tileFx", 0)
        set(v) = p.edit().putInt("tileFx", v).apply()

    var fxStrength: Int
        get() = p.getInt("fxStrength", 50)
        set(v) = p.edit().putInt("fxStrength", v).apply()

    /** angoli arrotondati delle tile */
    var rounded: Boolean
        get() = p.getBoolean("rounded", false)
        set(v) = p.edit().putBoolean("rounded", v).apply()

    /** 0 = piccola, 1 = media, 2 = grande */
    var radius: Int
        get() = p.getInt("radius", 0)
        set(v) = p.edit().putInt("radius", v).apply()

    var weather: Weather?
        get() = parseWeather(p.getString("weather", null))
        set(v) = p.edit().putString("weather", v?.toJson()).apply()

    var photos: List<String>
        get() = (p.getString("photos", "") ?: "").split("\n").filter { it.isNotBlank() }
        set(v) = p.edit().putString("photos", v.joinToString("\n")).apply()
}

/** Elenco delle app con le icone, caricate in parallelo; [only]: solo queste (quelle sulla Start, per mostrarle subito). */
suspend fun loadApps(ctx: Context, only: Set<String>? = null): List<AppInfo> = withContext(Dispatchers.Default) {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
        .filter { only == null || "${it.activityInfo.packageName}/${it.activityInfo.name}" in only }
        .map { r ->
            async {
                try {
                    val d = r.loadIcon(pm)
                    val icon = d.toBitmap(ICON_PX, ICON_PX).asImageBitmap()
                    AppInfo(
                        label = r.loadLabel(pm).toString(),
                        pkg = r.activityInfo.packageName,
                        cls = r.activityInfo.name,
                        icon = icon,
                        mono = monoIcon(d)
                    )
                } catch (e: Exception) {
                    null // app rimossa proprio adesso
                }
            }
        }
        .awaitAll()
        .filterNotNull()
        .sortedBy { it.label.lowercase() }
}

fun launchApp(ctx: Context, app: AppInfo) {
    val i = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setClassName(app.pkg, app.cls)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    try {
        ctx.startActivity(i)
    } catch (_: Exception) {
    }
}
