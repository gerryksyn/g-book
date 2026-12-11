package id.gerry.gbook

import kotlin.math.pow

/**
 * Colour and typography tokens for illustrations and illustration captions.
 *
 * Kept free of Compose so JVM tests can prove the contrast claims. The reader resolves these
 * long ARGB values once at the edge of the UI layer.
 */
internal object IllustrationPalette {

    /** Warm, muted wash behind transparent line art. Opaque photographs get no wash at all. */
    const val ALPHA_BACKDROP_ARGB = 0xFFDCD7CEL

    /** Muted ink on the true-black AMOLED page. Well above WCAG AA for small caption type. */
    const val CAPTION_INK_ARGB = 0xFFB9B3A9L

    /** Muted ink on the white high-contrast page. */
    const val CAPTION_INK_CONTRAST_ARGB = 0xFF45454DL

    /** Caption type is a shade quieter than body type, but never small enough to strain. */
    const val CAPTION_SIZE_SCALE = 0.86f

    /** Caption hugs the image above it: tighter top gap, ordinary gap below. */
    const val CAPTION_TOP_SPACE_SCALE = 0.08f
    const val CAPTION_BOTTOM_SPACE_SCALE = 0.26f

    fun backdropArgb(hasTransparency: Boolean): Long? =
        if (hasTransparency) ALPHA_BACKDROP_ARGB else null

    fun captionInkArgb(highContrast: Boolean): Long =
        if (highContrast) CAPTION_INK_CONTRAST_ARGB else CAPTION_INK_ARGB

    /** WCAG 2.x contrast ratio between two opaque ARGB colours, in the range 1..21. */
    fun contrastRatio(foregroundArgb: Long, backgroundArgb: Long): Double {
        val fg = luminance(foregroundArgb)
        val bg = luminance(backgroundArgb)
        val light = maxOf(fg, bg)
        val dark = minOf(fg, bg)
        return (light + 0.05) / (dark + 0.05)
    }

    private fun luminance(argb: Long): Double {
        fun channel(value: Int): Double {
            val normalized = (value and 0xFF) / 255.0
            return if (normalized <= 0.03928) {
                normalized / 12.92
            } else {
                ((normalized + 0.055) / 1.055).pow(2.4)
            }
        }
        val red = channel((argb shr 16).toInt())
        val green = channel((argb shr 8).toInt())
        val blue = channel(argb.toInt())
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue
    }
}
