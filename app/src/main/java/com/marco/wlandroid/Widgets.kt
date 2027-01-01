package com.marco.wlandroid

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.os.Build
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap

const val REQ_BIND = 4241
const val REQ_CONFIG = 4242

class WidgetController(private val activity: Activity) {
    val host = AppWidgetHost(activity, 1024)
    val awm: AppWidgetManager = AppWidgetManager.getInstance(activity)
    private var callback: ((Boolean) -> Unit)? = null

    fun providers(): List<AppWidgetProviderInfo> =
        awm.installedProviders.sortedBy { it.loadLabel(activity.packageManager).lowercase() }

    /** Alloca, collega (chiedendo il permesso se serve) e configura un widget. done(null) = annullato. */
    fun begin(provider: AppWidgetProviderInfo, done: (Int?) -> Unit) {
        val id = host.allocateAppWidgetId()

        fun configureOrFinish() {
            val info = awm.getAppWidgetInfo(id)
            // configurazione facoltativa: il widget si aggiunge subito, come negli altri launcher
            val features = info?.widgetFeatures ?: 0
            val optional = features and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0 &&
                features and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
            if (info?.configure != null && !optional) {
                callback = { ok ->
                    if (ok) {
                        done(id)
                    } else {
                        remove(id)
                        done(null)
                    }
                }
                try {
                    // da Android 14 va detto esplicitamente che la schermata del widget si può aprire, altrimenti viene bloccata
                    val options = if (Build.VERSION.SDK_INT >= 34) {
                        ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                            .toBundle()
                    } else {
                        null
                    }
                    host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIG, options)
                } catch (e: Exception) {
                    callback = null
                    remove(id)
                    done(null)
                }
            } else {
                done(id)
            }
        }

        if (awm.bindAppWidgetIdIfAllowed(id, provider.provider)) {
            configureOrFinish()
        } else {
            callback = { ok ->
                if (ok) {
                    configureOrFinish()
                } else {
                    remove(id)
                    done(null)
                }
            }
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
            try {
                @Suppress("DEPRECATION")
                activity.startActivityForResult(i, REQ_BIND)
            } catch (e: Exception) {
                callback = null
                remove(id)
                done(null)
            }
        }
    }

    fun handleResult(requestCode: Int, resultCode: Int) {
        if (requestCode == REQ_BIND || requestCode == REQ_CONFIG) {
            val cb = callback
            callback = null
            cb?.invoke(resultCode == Activity.RESULT_OK)
        }
    }

    fun remove(id: Int) {
        try {
            host.deleteAppWidgetId(id)
        } catch (e: Exception) {
        }
    }

    fun start() {
        try {
            host.startListening()
        } catch (e: Exception) {
        }
    }

    fun stop() {
        try {
            host.stopListening()
        } catch (e: Exception) {
        }
    }
}

/** Dimensione iniziale della tile in base alla dimensione minima richiesta dal widget. */
fun sizeForProvider(info: AppWidgetProviderInfo, density: Float): Pair<Int, Int> {
    val wDp = info.minWidth / density
    val hDp = info.minHeight / density
    val cw = ((wDp + 30) / 70).toInt().coerceIn(1, maxOf(4, COLUMNS))
    val ch = ((hDp + 30) / 70).toInt().coerceIn(1, 8)
    return cw to ch
}

@Composable
fun WidgetTile(ctl: WidgetController, id: Int, widthDp: Int, heightDp: Int) {
    val info = remember(id) { ctl.awm.getAppWidgetInfo(id) }
    if (info == null) {
        Text("Widget non disponibile", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(10.dp))
    } else {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> ctl.host.createView(ctx, id, info) },
            update = { v ->
                // avvisa il widget solo quando la misura cambia davvero
                val size = widthDp to heightDp
                if (v.tag != size) {
                    v.tag = size
                    v.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp)
                }
            }
        )
    }
}

@Composable
fun WidgetPickerDialog(
    ctl: WidgetController,
    builtins: List<Pair<String, String>>,
    onBuiltin: (String) -> Unit,
    onPick: (AppWidgetProviderInfo) -> Unit,
    onDismiss: () -> Unit,
    allowCustom: Boolean = true
) {
    val ctx = LocalContext.current
    val entries = remember {
        (if (allowCustom) ctl.providers() else emptyList()).map { p ->
            Triple(
                p,
                p.loadLabel(ctx.packageManager).toString(),
                try {
                    p.loadIcon(ctx, ctx.resources.displayMetrics.densityDpi).toBitmap(96, 96).asImageBitmap()
                } catch (e: Exception) {
                    null
                }
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
        title = { Text("Aggiungi widget") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(builtins) { (bKey, bLabel) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onBuiltin(bKey) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(bLabel, fontSize = 16.sp)
                    }
                }
                items(entries) { (p, label, icon) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(p) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (icon != null) Image(icon, label, Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(label, fontSize = 16.sp)
                    }
                }
            }
        }
    )
}
