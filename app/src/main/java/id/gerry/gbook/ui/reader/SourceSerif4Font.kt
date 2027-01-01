package id.gerry.gbook.ui.reader

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import id.gerry.gbook.R

/**
 * Official Source Serif 4 Variable as g-book's one reading typeface.
 *
 * The two bundled files are the upstream variable fonts (SIL OFL 1.1, Adobe /
 * github.com/adobe-fonts/source-serif, fetched from google/fonts `ofl/sourceserif4`):
 * `SourceSerif4[opsz,wght].ttf` and `SourceSerif4-Italic[opsz,wght].ttf`. They cover the full
 * Latin set, so curly quotes, em dashes and accented letters draw from the font itself rather
 * than falling back to a system face.
 *
 * Each registered entry pins its own `wght` and `opsz` variation settings on the Compose font
 * descriptor. Requesting [FontWeight] 500 therefore resolves to the entry whose variation is
 * literally 500 on Source Serif 4's weight axis, with a real italic for italic spans.
 *
 * The family is a top-level constant built once for the process. Recomposition and scrolling never
 * reload or rebuild it.
 */
internal object SourceSerif4Font {

    /**
     * Every weight and both styles are real entries in [Family], so the reader turns synthesis off:
     * a synthetic bold or oblique would smear Source Serif 4's outlines and flatten its italics.
     */
    val Synthesis: FontSynthesis = FontSynthesis.None

    private fun settings(weight: Int): FontVariation.Settings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.Setting("opsz", SourceSerif4Weights.READING_OPSZ)
    )

    @OptIn(ExperimentalTextApi::class)
    val Family: FontFamily = FontFamily(
        *SourceSerif4Weights.axisWeights.map { weight ->
            Font(
                resId = R.font.source_serif4_variable,
                weight = FontWeight(weight),
                style = FontStyle.Normal,
                variationSettings = settings(weight)
            )
        }.toTypedArray(),
        *SourceSerif4Weights.axisWeights.map { weight ->
            Font(
                resId = R.font.source_serif4_italic_variable,
                weight = FontWeight(weight),
                style = FontStyle.Italic,
                variationSettings = settings(weight)
            )
        }.toTypedArray()
    )
}
