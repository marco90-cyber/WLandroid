package com.marco.wlandroid

import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Selawik: il font aperto di Microsoft con le stesse proporzioni del Segoe di Windows Phone. */
val Selawik = FontFamily(
    Font(R.font.selawik_light, FontWeight.Light),
    Font(R.font.selawik_semilight, FontWeight(350)),
    Font(R.font.selawik_regular, FontWeight.Normal),
    Font(R.font.selawik_semibold, FontWeight.SemiBold)
)

private fun TextStyle.wp() = copy(fontFamily = Selawik, letterSpacing = 0.sp)

/** Tipografia di Material con il font di Windows Phone (Start, lista app e finestre). */
val WpTypography: Typography = Typography().let { t ->
    Typography(
        t.displayLarge.wp(), t.displayMedium.wp(), t.displaySmall.wp(),
        t.headlineLarge.wp(), t.headlineMedium.wp(), t.headlineSmall.wp(),
        t.titleLarge.wp(), t.titleMedium.wp(), t.titleSmall.wp(),
        t.bodyLarge.wp(), t.bodyMedium.wp(), t.bodySmall.wp(),
        t.labelLarge.wp(), t.labelMedium.wp(), t.labelSmall.wp()
    )
}

/** Scelte di stile delle tile, valide per tutta la Start. */
object TileUi {
    private var store: Store? = null

    /** icone bianche a tinta unita sulle tile, come su Windows Phone */
    var mono by mutableStateOf(true)
        private set

    /** nome dell'app anche sulle tile piccole */
    var smallNames by mutableStateOf(true)
        private set

    fun init(s: Store) {
        store = s
        mono = s.monoIcons
        smallNames = s.smallNames
    }

    fun updateMono(v: Boolean) { mono = v; store?.monoIcons = v }
    fun updateSmallNames(v: Boolean) { smallNames = v; store?.smallNames = v }
}
