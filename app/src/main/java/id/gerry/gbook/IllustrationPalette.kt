package id.gerry.gbook

import kotlin.math.pow

/**
 * Colour and typography tokens for illustrations and illustration captions.
 *
 * Kept free of Compose so JVM tests can prove the contrast claims. The reader resolves these
 * long ARGB values once at the edge of the UI layer.
 */
internal object IllustrationPalette {

    /**
     * Low-glare warm stone behind transparent dark-ink artwork on the true-black page.
     *
     * The old wash was a bright near-white card: fine for contrast, but on an AMOLED page it lit
     * up every chapter ornament like a light box. This muted tone still clears 7:1 against dark
     * ink while sitting far closer to the page's luminance, so a black-ink ornament stays legible
     * without flashing.
     */
    const val ALPHA_BACKDROP_ARGB = 0xFFA8A297L

    /** Breathing room between the artwork and the edge of its low-glare wash. */
    const val ALPHA_BACKDROP_PADDING_DP = 14f

    /** Corner radius of the wash. Small and quiet; plain plates are not clipped at all. */
    const val ALPHA_BACKDROP_CORNER_DP = 6f

    /** Brightness multiplier applied to a harsh all-white opaque plate in dark mode. */
    const val WHITE_PLATE_BRIGHTNESS = 0.86f

    /** A plate is "harsh white" when its opaque pixels average this bright... */
    const val WHITE_PLATE_MEAN_LUMINANCE = 0.72f

    /** ...and at least this share of its opaque pixels are near white. */
    const val WHITE_PLATE_WHITE_SHARE = 0.55f

    /** Opaque pixels averaging below this luminance count as dark ink. */
    const val DARK_INK_LUMINANCE = 0.42f

    /** A transparent PNG whose opaque samples cover at least this much of the grid is a plate. */
    const val OPAQUE_PLATE_COVERAGE = 0.75f

    /** A sampled pixel at or above this luminance counts as near white. */
    const val NEAR_WHITE_LUMINANCE = 0.80f

    /** Muted ink on the true-black AMOLED page. Well above WCAG AA for small caption type. */
    const val CAPTION_INK_ARGB = 0xFFB9B3A9L

    /** Muted ink on the white high-contrast page. */
    const val CAPTION_INK_CONTRAST_ARGB = 0xFF45454DL

    /** Caption type is about 85% of body size, quieter without becoming hard to read. */
    const val CAPTION_SIZE_SCALE = 0.85f

    /** Caption hugs the image above it: tighter top gap, ordinary gap below. */
    const val CAPTION_TOP_SPACE_SCALE = 0.08f
    const val CAPTION_BOTTOM_SPACE_SCALE = 0.26f

    fun captionInkArgb(highContrast: Boolean): Long =
        if (highContrast) CAPTION_INK_CONTRAST_ARGB else CAPTION_INK_ARGB

    /**
     * How one illustration should be drawn on the current paper.
     *
     *  - [InlineImageTreatment.PLAIN]: draw the artwork untouched, with no box and no clip.
     *  - [InlineImageTreatment.SOFTENED_WHITE_PLATE]: an opaque all-white plate in dark mode is
     *    dimmed slightly so it does not glare against the black page.
     *  - [InlineImageTreatment.LOW_GLARE_BACKDROP]: transparent dark-ink artwork gets the muted
     *    stone wash, because black lines would otherwise disappear into the black page.
     *
     * High contrast paper is always [InlineImageTreatment.PLAIN]: ink on white stays faithful.
     */
    fun treatment(
        highContrast: Boolean,
        hasTransparency: Boolean,
        tone: ImageTone
    ): InlineImageTreatment {
        if (highContrast) return InlineImageTreatment.PLAIN
        val harshWhite = tone.meanLuminance >= WHITE_PLATE_MEAN_LUMINANCE &&
            tone.whiteShare >= WHITE_PLATE_WHITE_SHARE
        if (hasTransparency) {
            if (tone.meanLuminance <= DARK_INK_LUMINANCE) return InlineImageTreatment.LOW_GLARE_BACKDROP
            return if (harshWhite && tone.coverage >= OPAQUE_PLATE_COVERAGE) {
                InlineImageTreatment.SOFTENED_WHITE_PLATE
            } else {
                InlineImageTreatment.PLAIN
            }
        }
        return if (harshWhite) InlineImageTreatment.SOFTENED_WHITE_PLATE else InlineImageTreatment.PLAIN
    }

    /** WCAG 2.x contrast ratio between two opaque ARGB colours, in the range 1..21. */
    fun contrastRatio(foregroundArgb: Long, backgroundArgb: Long): Double {
        val fg = luminance(foregroundArgb)
        val bg = luminance(backgroundArgb)
        val light = maxOf(fg, bg)
        val dark = minOf(fg, bg)
        return (light + 0.05) / (dark + 0.05)
    }

    /** Relative luminance of an opaque ARGB colour, 0..1. */
    fun luminance(argb: Long): Double {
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

/** What a sampled illustration looks like: how bright, how white and how opaque. */
internal data class ImageTone(
    /** Mean relative luminance of opaque samples, 0..1. */
    val meanLuminance: Float,
    /** Share of opaque samples that are near white, 0..1. */
    val whiteShare: Float,
    /** Share of the sampled grid that was opaque, 0..1. */
    val coverage: Float
) {
    companion object {
        /** Neutral tone used before the bitmap has loaded: plain, no wash, no dimming. */
        val UNKNOWN = ImageTone(meanLuminance = 1f, whiteShare = 0f, coverage = 0f)
    }
}

/** How an inline illustration is presented on the reading page. */
internal enum class InlineImageTreatment { PLAIN, SOFTENED_WHITE_PLATE, LOW_GLARE_BACKDROP }
