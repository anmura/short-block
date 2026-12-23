package io.github.anmura.shortblock

import android.content.res.AssetManager
import android.graphics.Typeface

/** A bundled display font and how to set the shame phrase in it. */
data class ShameFont(
    val assetPath: String,
    /** Weight for variable fonts; null for fonts with a single style. */
    val variableWeight: Int? = null,
    val allCaps: Boolean = false,
    val lineSpacing: Float = 1.05f,
    /** Upper bound for the auto-sized phrase; wide fonts need a smaller one. */
    val maxPhraseSp: Int = 48,
    val counterSp: Float = 15f,
)

/** The fonts in `assets/fonts`, all from Google Fonts under the SIL Open Font License. */
object ShameFonts {

    val all = listOf(
        ShameFont("fonts/rubik_mono_one.ttf", maxPhraseSp = 34, counterSp = 12f),
        ShameFont("fonts/oswald.ttf", variableWeight = 700, allCaps = true, lineSpacing = 1.0f, maxPhraseSp = 60, counterSp = 17f),
        ShameFont("fonts/russo_one.ttf", maxPhraseSp = 44),
        ShameFont("fonts/unbounded.ttf", variableWeight = 900, maxPhraseSp = 38, counterSp = 13f),
        ShameFont("fonts/dela_gothic_one.ttf", maxPhraseSp = 40, counterSp = 14f),
        ShameFont("fonts/seymour_one.ttf", maxPhraseSp = 30, counterSp = 11f),
        ShameFont("fonts/press_start_2p.ttf", lineSpacing = 1.5f, maxPhraseSp = 24, counterSp = 10f),
        ShameFont("fonts/rubik_glitch.ttf", maxPhraseSp = 44),
        ShameFont("fonts/rubik_wet_paint.ttf", maxPhraseSp = 44),
        ShameFont("fonts/ruslan_display.ttf", maxPhraseSp = 48, counterSp = 17f),
    )

    private val cache = mutableMapOf<String, Typeface>()

    /** A random font, different from [previous] when there is a choice. */
    fun random(previous: ShameFont? = null): ShameFont = all.filter { it != previous }.ifEmpty { all }.random()

    fun typeface(assets: AssetManager, font: ShameFont): Typeface = cache.getOrPut(font.assetPath) {
        val builder = Typeface.Builder(assets, font.assetPath)
        font.variableWeight?.let { builder.setFontVariationSettings("'wght' $it") }
        // A broken font file should not break the shame screen.
        builder.build() ?: Typeface.DEFAULT_BOLD
    }
}
