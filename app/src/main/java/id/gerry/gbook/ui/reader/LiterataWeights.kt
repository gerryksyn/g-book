package id.gerry.gbook.ui.reader

/**
 * Weight maths for the bundled Literata variable font.
 *
 * Kept free of Compose and resource references so every stop of the Bold slider can be checked on
 * the JVM. The font exposes a continuous `wght` axis from 200 to 900; g-book uses a calm reading
 * band for body prose and steps headings and eyebrows up from whatever the reader chose, so a
 * heading still stands out at Bold 0.75 or 1.00.
 *
 * Every value lands on a 20-unit step. [LiterataFont] registers a font entry for each step, so a
 * requested weight always matches a real variation setting and never relies on synthetic bold.
 */
internal object LiterataWeights {

    /** Spacing of the weights registered in the font family. */
    const val AXIS_STEP = 20
    const val MIN_AXIS_WEIGHT = 300
    const val MAX_AXIS_WEIGHT = 900

    /** Optical size for reading text on a phone page (Literata's `opsz` axis runs 7 to 72). */
    const val READING_OPSZ = 18f

    /** Body weight band mapped across the Bold slider from 0.00 to 1.00. */
    const val BODY_MIN = 380
    const val BODY_MAX = 620

    /** Step above the body weight for a headline or subheading. */
    const val HEADING_STEP = 200

    /** Step above the body weight for the small eyebrow label above a title. */
    const val EYEBROW_STEP = 140

    /** Step above the body weight for a mid-chapter subheading. */
    const val SUBHEADING_STEP = 100

    /** Step above the body weight for `<strong>` / `<b>` prose. */
    const val INLINE_BOLD_STEP = 200

    /** Step above a heading's own weight for bold markup inside a heading. */
    const val INLINE_BOLD_IN_HEADING_STEP = 80

    /** Every weight the font family registers, ascending. */
    val axisWeights: List<Int> = (MIN_AXIS_WEIGHT..MAX_AXIS_WEIGHT step AXIS_STEP).toList()

    /** Body weight for the Bold slider value (0.00, 0.25, 0.50, 0.75, 1.00 -> 380..620). */
    fun bodyWeight(fontWeight: Float): Int {
        val fraction = if (fontWeight.isFinite()) fontWeight.coerceIn(0f, 1f) else 0f
        return snap(BODY_MIN + fraction * (BODY_MAX - BODY_MIN))
    }

    /** Headline weight: always [HEADING_STEP] above the reader's body weight. */
    fun headingWeight(fontWeight: Float): Int = snap(bodyWeight(fontWeight) + HEADING_STEP)

    /** Eyebrow weight: a clear but quieter step above the body weight. */
    fun eyebrowWeight(fontWeight: Float): Int = snap(bodyWeight(fontWeight) + EYEBROW_STEP)

    /** Subheading weight: between body and headline. */
    fun subheadingWeight(fontWeight: Float): Int = snap(bodyWeight(fontWeight) + SUBHEADING_STEP)

    /** Bold markup inside body prose, stepped from the reader's chosen body weight. */
    fun inlineBoldWeight(fontWeight: Float): Int = snap(bodyWeight(fontWeight) + INLINE_BOLD_STEP)

    /** Bold markup inside a heading, stepped from the heading's own weight. */
    fun inlineBoldWeightFor(paragraphWeight: Int): Int =
        snap(paragraphWeight + INLINE_BOLD_IN_HEADING_STEP)

    /** Rounds to the registered 20-unit grid and clamps to Literata's usable range. */
    fun snap(weight: Float): Int {
        if (!weight.isFinite()) return BODY_MIN
        val stepped = Math.round(weight / AXIS_STEP) * AXIS_STEP
        return stepped.coerceIn(MIN_AXIS_WEIGHT, MAX_AXIS_WEIGHT)
    }

    /** Integer convenience for weights already computed from [snap]. */
    fun snap(weight: Int): Int = snap(weight.toFloat())
}
