package id.gerry.gbook.ui.reader.model

/**
 * User-configurable reading surface options, persisted through [ReaderSettingsPrefs].
 *
 * Source Serif 4 is the one reading typeface and prose is always left-aligned, so there is no font
 * family or alignment switch. The remaining controls are the ones that actually tune comfort:
 * text size, weight, line spacing, side margins and paper contrast.
 */
data class ReaderSettings(
    // Regular comfortable reading size. The reader draws body text at a FIXED physical size that
    // ignores the device's dynamic system font-size (accessibility) setting, so this base value is
    // what actually appears on screen regardless of the phone's font-scale preference.
    val textSizeSp: Float = 23f,
    val fontWeight: Float = 0f,          // 0 = regular (320 on Source Serif 4's wght axis), 1 = bold (560)
    val lineSpacing: Float = 1.5f,
    val sideMarginsDp: Float = DEFAULT_SIDE_MARGINS_DP,
    val highContrast: Boolean = false    // ink-on-paper vs. AMOLED black
) {
    val fontSizeStep = textSizeSp.coerceIn(16f, 44f)
    fun withSize(sp: Float) = copy(textSizeSp = sp.nearestQuarter().coerceIn(16f, 44f))
    fun withFontWeight(weight: Float) = copy(fontWeight = weight.nearestQuarter().coerceIn(0f, 1f))
    fun withSpacing(s: Float) = copy(lineSpacing = s.nearestQuarter().coerceIn(1f, 3f))
    fun withSideMargins(dp: Float) = copy(sideMarginsDp = snapSideMargins(dp))
}

/** TTS player options (rate, pitch + selected engine voice). Persisted alongside settings. */
data class TtsSettings(
    val rate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val voiceName: String? = null
) {
    fun withRate(next: Float) = copy(rate = next.nearestQuarter().coerceIn(0.5f, 2f))
    fun withPitch(next: Float) = copy(pitch = next.nearestQuarter().coerceIn(0.5f, 2f))
}

/** Horizontal reading padding: a stepped range so line length is predictable at every text size. */
const val MIN_SIDE_MARGINS_DP = 12f
const val MAX_SIDE_MARGINS_DP = 36f
const val SIDE_MARGIN_STEP_DP = 4f
const val DEFAULT_SIDE_MARGINS_DP = 20f

/** Snaps any value to the 12..36 dp range on a 4 dp step; non-finite input falls back to default. */
internal fun snapSideMargins(dp: Float): Float {
    if (!dp.isFinite()) return DEFAULT_SIDE_MARGINS_DP
    val steps = kotlin.math.round((dp - MIN_SIDE_MARGINS_DP) / SIDE_MARGIN_STEP_DP)
    return (MIN_SIDE_MARGINS_DP + steps * SIDE_MARGIN_STEP_DP)
        .coerceIn(MIN_SIDE_MARGINS_DP, MAX_SIDE_MARGINS_DP)
}

/**
 * Pure mapping between [ReaderSettings] and the preference keys stored in SharedPreferences.
 *
 * Retired keys from earlier releases (`reader_serif`, `reader_centered`, and the older
 * `serifFont` / `centerParagraphs` spellings that may appear in old backup manifests) are never
 * read, so updating or restoring an older backup cannot reset or crash the saved text size, bold,
 * line spacing, side margins, high contrast paper or TTS settings.
 */
internal object ReaderSettingsPrefs {
    const val KEY_TEXT_SIZE = "reader_text_size"
    const val KEY_FONT_WEIGHT = "reader_font_weight"
    const val KEY_LINE_SPACING = "reader_line_spacing"
    const val KEY_SIDE_MARGINS = "reader_side_margins"
    const val KEY_HIGH_CONTRAST = "reader_high_contrast"

    /** Keys that belong to removed controls. Ignored on read and dropped on restore. */
    val LEGACY_KEYS: Set<String> = setOf(
        "reader_serif",
        "reader_centered",
        "serifFont",
        "centerParagraphs",
        "reader_font_family"
    )

    fun decode(values: Map<String, *>): ReaderSettings {
        val defaults = ReaderSettings()
        return ReaderSettings(
            textSizeSp = floatOf(values[KEY_TEXT_SIZE], defaults.textSizeSp)
                .nearestQuarter().coerceIn(16f, 44f),
            fontWeight = floatOf(values[KEY_FONT_WEIGHT], defaults.fontWeight)
                .nearestQuarter().coerceIn(0f, 1f),
            lineSpacing = floatOf(values[KEY_LINE_SPACING], defaults.lineSpacing)
                .nearestQuarter().coerceIn(1f, 3f),
            sideMarginsDp = snapSideMargins(floatOf(values[KEY_SIDE_MARGINS], defaults.sideMarginsDp)),
            highContrast = values[KEY_HIGH_CONTRAST] as? Boolean ?: defaults.highContrast
        )
    }

    fun encode(settings: ReaderSettings): Map<String, Any> = mapOf(
        KEY_TEXT_SIZE to settings.textSizeSp.nearestQuarter().coerceIn(16f, 44f),
        KEY_FONT_WEIGHT to settings.fontWeight.nearestQuarter().coerceIn(0f, 1f),
        KEY_LINE_SPACING to settings.lineSpacing.nearestQuarter().coerceIn(1f, 3f),
        KEY_SIDE_MARGINS to snapSideMargins(settings.sideMarginsDp),
        KEY_HIGH_CONTRAST to settings.highContrast
    )

    private fun floatOf(value: Any?, fallback: Float): Float = when (value) {
        is Float -> if (value.isFinite()) value else fallback
        is Number -> value.toFloat().takeIf { it.isFinite() } ?: fallback
        is String -> value.toFloatOrNull()?.takeIf { it.isFinite() } ?: fallback
        else -> fallback
    }
}

private fun Float.nearestQuarter(): Float = kotlin.math.round(this * 4f) / 4f
