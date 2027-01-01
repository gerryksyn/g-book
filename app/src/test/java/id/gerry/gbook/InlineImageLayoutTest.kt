package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Inline illustration layout maths and dark-mode presentation rules.
 *
 * The numbers mirror a 1080x2400 phone at 420 dpi: a reading column of roughly 360 dp and a
 * viewport about 914 dp tall, so the portrait cap is around 640 dp.
 */
class InlineImageLayoutTest {

    private val column = 360f
    private val cap = ImageSampling.inlineHeightCap(914f)

    @Test
    fun portraitCapIsAboutSeventyPercentOfTheViewport() {
        assertEquals(639.8f, cap, 0.5f)
        assertTrue(ImageSampling.MAX_PORTRAIT_VIEWPORT_FRACTION in 0.65f..0.75f)
        assertEquals(1f, ImageSampling.inlineHeightCap(0f), 0f)
    }

    @Test
    fun wideBannerFillsTheColumnAtItsNaturalRatioWithZeroClipping() {
        val ratio = 3.0f
        val (width, height) = ImageSampling.fitInline(ratio, column, cap, intrinsicWidthDp = 1200f)

        assertEquals(column, width, 0.01f)
        assertEquals(column / ratio, height, 0.01f)
        assertEquals(ratio, width / height, 0.001f)
        assertTrue("banner must stay below the portrait cap", height < cap)
    }

    @Test
    fun smallOrnamentIsNotUpscaledBeyondItsIntrinsicWidth() {
        val (width, height) = ImageSampling.fitInline(ratio = 2f, maxWidth = column, maxHeight = cap, intrinsicWidthDp = 48f)

        assertEquals(48f, width, 0.01f)
        assertEquals(24f, height, 0.01f)
        assertTrue(width < column)
    }

    @Test
    fun tinyDividerKeepsItsOwnSizeInsteadOfBeingBlownUp() {
        val (width, height) = ImageSampling.fitInline(ratio = 8f, maxWidth = column, maxHeight = cap, intrinsicWidthDp = 20f)

        assertEquals(20f, width, 0.01f)
        assertEquals(2.5f, height, 0.01f)
        assertEquals(8f, width / height, 0.001f)
    }

    @Test
    fun tallFullPagePlateIsBoundedByTheViewportCapWithoutCropping() {
        val ratio = 0.5f
        val (width, height) = ImageSampling.fitInline(ratio, column, cap, intrinsicWidthDp = 1600f)

        assertEquals(cap, height, 0.01f)
        assertEquals(cap * ratio, width, 0.01f)
        assertEquals(ratio, width / height, 0.001f)
        assertTrue("width must shrink so the whole plate fits", width < column)
    }

    @Test
    fun ordinaryPortraitWithinTheCapStillFillsTheColumn() {
        val ratio = 0.75f
        val (width, height) = ImageSampling.fitInline(ratio, column, cap, intrinsicWidthDp = 900f)

        assertEquals(column, width, 0.01f)
        assertEquals(column / ratio, height, 0.01f)
        assertTrue(height < cap)
    }

    @Test
    fun unknownIntrinsicWidthFallsBackToTheColumnWidth() {
        val (width, height) = ImageSampling.fitInline(1.5f, column, cap, intrinsicWidthDp = 0f)

        assertEquals(column, width, 0.01f)
        assertEquals(column / 1.5f, height, 0.01f)
    }

    @Test
    fun degenerateRatiosAndTinyBoundsStillReturnPositiveSizes() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, -2f, 0.001f).forEach { ratio ->
            val (width, height) = ImageSampling.fitInline(ratio, column, cap)
            assertTrue("width must stay positive for $ratio", width > 0f && width <= column)
            assertTrue("height must stay positive for $ratio", height > 0f && height <= cap)
        }
        val (minWidth, minHeight) = ImageSampling.fitInline(1f, 0f, 0f)
        assertTrue(minWidth > 0f && minHeight > 0f)
    }

    @Test
    fun everyFitKeepsTheWholeImageInsideItsBoxAtTheNaturalRatio() {
        val ratios = listOf(0.2f, 0.4f, 0.75f, 1f, 1.5f, 2.4f, 4f)
        val intrinsics = listOf(0f, 24f, 90f, 240f, 360f, 900f)
        ratios.forEach { ratio ->
            intrinsics.forEach { intrinsic ->
                val (width, height) = ImageSampling.fitInline(ratio, column, cap, intrinsic)
                assertTrue(width <= column + 0.001f)
                assertTrue(height <= cap + 0.001f)
                assertEquals(ratio, width / height, 0.001f)
                if (intrinsic > 0f) assertTrue(width <= intrinsic + 0.001f)
            }
        }
    }

    // ---- dark-mode presentation ---------------------------------------------------------

    private val whitePlate = ImageTone(meanLuminance = 0.95f, whiteShare = 0.92f, coverage = 1f)
    private val photo = ImageTone(meanLuminance = 0.38f, whiteShare = 0.05f, coverage = 1f)
    private val darkInkOnAlpha = ImageTone(meanLuminance = 0.12f, whiteShare = 0.0f, coverage = 0.35f)
    private val lightInkOnAlpha = ImageTone(meanLuminance = 0.88f, whiteShare = 0.40f, coverage = 0.20f)

    @Test
    fun highContrastPaperAlwaysDrawsArtworkFaithfully() {
        listOf(whitePlate, photo, darkInkOnAlpha, lightInkOnAlpha).forEach { tone ->
            listOf(true, false).forEach { transparency ->
                assertEquals(
                    InlineImageTreatment.PLAIN,
                    IllustrationPalette.treatment(highContrast = true, hasTransparency = transparency, tone = tone)
                )
            }
        }
    }

    @Test
    fun harshWhiteOpaquePlateIsSoftenedInDarkMode() {
        assertEquals(
            InlineImageTreatment.SOFTENED_WHITE_PLATE,
            IllustrationPalette.treatment(highContrast = false, hasTransparency = false, tone = whitePlate)
        )
        assertTrue(IllustrationPalette.WHITE_PLATE_BRIGHTNESS in 0.80f..0.95f)
    }

    @Test
    fun ordinaryOpaquePhotographGetsNoBoxNoFilter() {
        assertEquals(
            InlineImageTreatment.PLAIN,
            IllustrationPalette.treatment(highContrast = false, hasTransparency = false, tone = photo)
        )
    }

    @Test
    fun transparentDarkInkArtGetsTheLowGlareWash() {
        assertEquals(
            InlineImageTreatment.LOW_GLARE_BACKDROP,
            IllustrationPalette.treatment(highContrast = false, hasTransparency = true, tone = darkInkOnAlpha)
        )
        // Dark ink stays readable on the wash while the wash itself stays far from white.
        assertTrue(IllustrationPalette.contrastRatio(0xFF17171AL, IllustrationPalette.ALPHA_BACKDROP_ARGB) >= 4.5)
        assertTrue(IllustrationPalette.luminance(IllustrationPalette.ALPHA_BACKDROP_ARGB) < 0.45)
        assertTrue(IllustrationPalette.luminance(IllustrationPalette.ALPHA_BACKDROP_ARGB) > 0.25)
    }

    @Test
    fun transparentLightInkNeedsNoBackdropAtAll() {
        assertEquals(
            InlineImageTreatment.PLAIN,
            IllustrationPalette.treatment(highContrast = false, hasTransparency = true, tone = lightInkOnAlpha)
        )
    }

    @Test
    fun anOpaqueWhitePngIsSoftenedRatherThanBoxed() {
        val opaqueWhitePng = ImageTone(meanLuminance = 0.94f, whiteShare = 0.9f, coverage = 1f)
        assertEquals(
            InlineImageTreatment.SOFTENED_WHITE_PLATE,
            IllustrationPalette.treatment(highContrast = false, hasTransparency = true, tone = opaqueWhitePng)
        )
    }

    @Test
    fun unknownToneBeforeDecodeNeverAddsAWashOrFilter() {
        assertEquals(
            InlineImageTreatment.PLAIN,
            IllustrationPalette.treatment(highContrast = false, hasTransparency = true, tone = ImageTone.UNKNOWN)
        )
        assertEquals(
            InlineImageTreatment.PLAIN,
            IllustrationPalette.treatment(highContrast = false, hasTransparency = false, tone = ImageTone.UNKNOWN)
        )
    }
}
