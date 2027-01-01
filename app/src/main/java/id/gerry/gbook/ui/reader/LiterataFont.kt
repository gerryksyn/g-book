package id.gerry.gbook.ui.reader

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import id.gerry.gbook.R

/**
 * Official Literata Variable as g-book's one reading typeface.
 *
 * The two bundled files are the upstream variable fonts (SIL OFL 1.1, TypeTogether /
 * github.com/googlefonts/literata): `Literata[opsz,wght].ttf` and
 * `Literata-Italic[opsz,wght].ttf`. They cover the full Latin set, so curly quotes, em dashes and
 * accented letters draw from the font itself rather than falling back to a system face.
 *
 * Each registered entry pins its own `wght` and `opsz` variation settings on the Compose font
 * descriptor. Requesting [FontWeight] 560 therefore resolves to the entry whose variation is
 * literally 560 on Literata's weight axis, with a real calligraphic italic for italic spans.
 *
 * The family is a top-level constant built once for the process. Recomposition and scrolling never
 * reload or rebuild it.
 */
internal object LiterataFont {

    private fun settings(weight: Int): FontVariation.Settings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.Setting("opsz", LiterataWeights.READING_OPSZ)
    )

    @OptIn(ExperimentalTextApi::class)
    val Family: FontFamily = FontFamily(
        *LiterataWeights.axisWeights.map { weight ->
            Font(
                resId = R.font.literata_variable,
                weight = FontWeight(weight),
                style = FontStyle.Normal,
                variationSettings = settings(weight)
            )
        }.toTypedArray(),
        *LiterataWeights.axisWeights.map { weight ->
            Font(
                resId = R.font.literata_italic_variable,
                weight = FontWeight(weight),
                style = FontStyle.Italic,
                variationSettings = settings(weight)
            )
        }.toTypedArray()
    )
}
