package id.gerry.gbook.ui.reader

/**
 * Geometry for the block quote accent bar.
 *
 * The bar is drawn with `Modifier.drawBehind`, so it never participates in layout and can never
 * change the height of a paragraph. Its size still has to be one shared decision, because a bar
 * that is thinner than a hairline disappears on a 3x display and one that is too wide reads as a
 * border rather than a quotation mark. Keeping the numbers here makes them unit testable without
 * inflating a Compose tree.
 *
 * All values are in dp and converted at the call site, so nothing here needs a [Density].
 */
internal object QuoteBar {
    /** Bar thickness. Three dp survives a 3x display as a nine pixel line. */
    const val WIDTH_DP = 3f

    /** Rounded ends, exactly half the thickness, so the bar reads as a soft mark, not a rule. */
    const val CORNER_DP = WIDTH_DP / 2f

    /**
     * Total left indent of a quoted paragraph.
     *
     * The bar occupies the first [WIDTH_DP], then leaves a gutter, then the text starts. Sixteen dp
     * in total is the value the indent alone used to be, so the text does not move on upgrade.
     */
    const val INDENT_DP = 16f

    /** Corner radius in pixels for a given density scale. */
    fun cornerRadiusPx(density: Float): Float = CORNER_DP * density

    /** Bar width in pixels for a given density scale. */
    fun widthPx(density: Float): Float = WIDTH_DP * density
}
