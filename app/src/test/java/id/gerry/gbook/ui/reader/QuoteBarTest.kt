package id.gerry.gbook.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import id.gerry.gbook.ui.theme.GBookColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The block quote accent bar is a pure drawing concern, so everything that decides how it looks
 * is asserted here instead of on a phone. The v1.2.6 bar was invisible because it was laid out
 * with `fillMaxHeight()` inside a lazy item and collapsed to zero height; that class of bug cannot
 * happen now, because the bar has no layout at all and takes its height from the draw scope.
 */
class QuoteBarTest {

    // ---- geometry -----------------------------------------------------------------

    @Test
    fun theBarIsThreeDpWideWithHalfWidthRoundedEnds() {
        assertEquals(3f, QuoteBar.WIDTH_DP, 0f)
        assertEquals(1.5f, QuoteBar.CORNER_DP, 0f)
    }

    @Test
    fun theIndentLeavesARealGutterBetweenBarAndText() {
        // The text keeps the full 16dp it had before the bar existed, so nothing moved on upgrade.
        assertEquals(16f, QuoteBar.INDENT_DP, 0f)
        // Whatever the indent is, the bar plus the gap has to add up to it exactly.
        val gutter = QuoteBar.INDENT_DP - QuoteBar.WIDTH_DP
        assertEquals(13f, gutter, 0f)
        assertTrue("the gutter must be wider than the bar", gutter > QuoteBar.WIDTH_DP)
    }

    @Test
    fun pixelsScaleWithDensityAndStayAboveAHairline() {
        assertEquals(3f, QuoteBar.widthPx(1f), 0.001f)
        assertEquals(9f, QuoteBar.widthPx(3f), 0.001f)
        assertEquals(1.5f, QuoteBar.cornerRadiusPx(1f), 0.001f)
        assertEquals(4.5f, QuoteBar.cornerRadiusPx(3f), 0.001f)

        // At the lowest density Android still ships (ldpi, 0.75x) the bar must not vanish.
        assertTrue("bar must stay at least a pixel wide", QuoteBar.widthPx(0.75f) >= 2f)
    }

    @Test
    fun theCornerRadiusNeverExceedsHalfTheBar() {
        // A larger radius would bulge the bar and read as a blob rather than a rule.
        assertTrue(QuoteBar.CORNER_DP <= QuoteBar.WIDTH_DP / 2f)
    }

    // ---- palette ------------------------------------------------------------------

    @Test
    fun theDarkPageBarIsBrighterThanTheSelectionWash() {
        // The bar has to be distinguishable from the selection highlight it can sit beside.
        assertTrue(
            "quote accent must be brighter than the selection wash",
            luminance(GBookColors.ReaderQuoteAccent) > luminance(GBookColors.ReaderSelection)
        )
    }

    @Test
    fun theDarkPageBarStaysCalmerThanTheReadingInk() {
        // A bar as bright as the text would pull the eye off the words it frames.
        assertTrue(
            "quote accent must be dimmer than the reading ink",
            luminance(GBookColors.ReaderQuoteAccent) < luminance(GBookColors.ReaderInk)
        )
    }

    @Test
    fun theDarkPageBarIsVisibleOnTrueBlack() {
        val contrast = contrastRatio(GBookColors.ReaderQuoteAccent, GBookColors.ReaderPaper)
        assertTrue("accent contrast on black was $contrast, expected at least 3:1", contrast >= 3f)
    }

    @Test
    fun theHighContrastBarIsVisibleOnWhitePaper() {
        val contrast = contrastRatio(GBookColors.ReaderQuoteAccentContrast, Color.White)
        assertTrue("contrast bar on white was $contrast, expected at least 4.5:1", contrast >= 4.5f)
    }

    @Test
    fun theTwoPalettesDoNotShareABarColour() {
        // The dark-page violet is a smudge on white; the paper tone is too dim on black.
        assertTrue(GBookColors.ReaderQuoteAccent != GBookColors.ReaderQuoteAccentContrast)
    }

    // ---- helpers ------------------------------------------------------------------

    private fun luminance(color: Color): Float = color.luminance()

    /** WCAG relative contrast, the same measure the theme comments quote. */
    private fun contrastRatio(a: Color, b: Color): Float {
        val la = luminance(a) + 0.05f
        val lb = luminance(b) + 0.05f
        return if (la > lb) la / lb else lb / la
    }
}
