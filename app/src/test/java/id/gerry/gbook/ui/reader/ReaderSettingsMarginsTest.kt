package id.gerry.gbook.ui.reader

import id.gerry.gbook.ui.reader.model.DEFAULT_SIDE_MARGINS_DP
import id.gerry.gbook.ui.reader.model.MAX_SIDE_MARGINS_DP
import id.gerry.gbook.ui.reader.model.MIN_SIDE_MARGINS_DP
import id.gerry.gbook.ui.reader.model.ReaderSettings
import id.gerry.gbook.ui.reader.model.ReaderSettingsPrefs
import id.gerry.gbook.ui.reader.model.TtsSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Side margins bounds, persistence and backward compatibility of the reader settings keys. */
class ReaderSettingsMarginsTest {

    @Test
    fun sideMarginsDefaultToTwentyAndStepByFourBetweenTwelveAndThirtySix() {
        val defaults = ReaderSettings()
        assertEquals(DEFAULT_SIDE_MARGINS_DP, defaults.sideMarginsDp, 0f)
        assertEquals(20f, defaults.sideMarginsDp, 0f)
        assertEquals(12f, MIN_SIDE_MARGINS_DP, 0f)
        assertEquals(36f, MAX_SIDE_MARGINS_DP, 0f)

        val stepped = listOf(12f, 16f, 20f, 24f, 28f, 32f, 36f)
        stepped.forEach { dp ->
            assertEquals(dp, defaults.withSideMargins(dp).sideMarginsDp, 0f)
        }
        assertEquals(12f, defaults.withSideMargins(0f).sideMarginsDp, 0f)
        assertEquals(12f, defaults.withSideMargins(-40f).sideMarginsDp, 0f)
        assertEquals(36f, defaults.withSideMargins(100f).sideMarginsDp, 0f)
        assertEquals(20f, defaults.withSideMargins(Float.NaN).sideMarginsDp, 0f)
        assertEquals(24f, defaults.withSideMargins(25.6f).sideMarginsDp, 0f)
    }

    @Test
    fun resetRestoresEveryDefaultIncludingSideMargins() {
        val changed = ReaderSettings(
            textSizeSp = 30f,
            fontWeight = 0.75f,
            lineSpacing = 2f,
            sideMarginsDp = 36f,
            highContrast = true
        )
        val reset = ReaderSettings()
        assertEquals(23f, reset.textSizeSp, 0f)
        assertEquals(0f, reset.fontWeight, 0f)
        assertEquals(1.5f, reset.lineSpacing, 0f)
        assertEquals(20f, reset.sideMarginsDp, 0f)
        assertFalse(reset.highContrast)
        assertTrue(changed.sideMarginsDp > reset.sideMarginsDp)
    }

    @Test
    fun sideMarginsRoundTripThroughPreferences() {
        val saved = ReaderSettings(
            textSizeSp = 30f,
            fontWeight = 0.75f,
            lineSpacing = 1.75f,
            sideMarginsDp = 36f,
            highContrast = true
        )
        val encoded = ReaderSettingsPrefs.encode(saved)
        assertEquals(36f, encoded[ReaderSettingsPrefs.KEY_SIDE_MARGINS])
        assertEquals(saved, ReaderSettingsPrefs.decode(encoded))
    }

    @Test
    fun decodeClampsOutOfRangeAndToleratesWrongTypes() {
        assertEquals(
            36f,
            ReaderSettingsPrefs.decode(mapOf(ReaderSettingsPrefs.KEY_SIDE_MARGINS to 99f)).sideMarginsDp,
            0f
        )
        assertEquals(
            12f,
            ReaderSettingsPrefs.decode(mapOf(ReaderSettingsPrefs.KEY_SIDE_MARGINS to -3f)).sideMarginsDp,
            0f
        )
        assertEquals(
            24f,
            ReaderSettingsPrefs.decode(mapOf(ReaderSettingsPrefs.KEY_SIDE_MARGINS to "24")).sideMarginsDp,
            0f
        )
        assertEquals(
            20f,
            ReaderSettingsPrefs.decode(mapOf(ReaderSettingsPrefs.KEY_SIDE_MARGINS to true)).sideMarginsDp,
            0f
        )
        assertEquals(
            20f,
            ReaderSettingsPrefs.decode(mapOf(ReaderSettingsPrefs.KEY_SIDE_MARGINS to Float.NaN)).sideMarginsDp,
            0f
        )
        val corrupt = ReaderSettingsPrefs.decode(
            mapOf(
                ReaderSettingsPrefs.KEY_TEXT_SIZE to "not a number",
                ReaderSettingsPrefs.KEY_FONT_WEIGHT to true,
                ReaderSettingsPrefs.KEY_HIGH_CONTRAST to "yes"
            )
        )
        assertEquals(ReaderSettings(), corrupt)
    }

    @Test
    fun legacySerifAndCenterKeysAreIgnoredWithoutTouchingSavedSettings() {
        val stored: Map<String, Any> = mapOf(
            ReaderSettingsPrefs.KEY_TEXT_SIZE to 30f,
            ReaderSettingsPrefs.KEY_FONT_WEIGHT to 0.75f,
            ReaderSettingsPrefs.KEY_LINE_SPACING to 2f,
            ReaderSettingsPrefs.KEY_SIDE_MARGINS to 28f,
            ReaderSettingsPrefs.KEY_HIGH_CONTRAST to true,
            // Values an upgraded install or an older backup manifest can still carry.
            "reader_serif" to true,
            "reader_centered" to true,
            "serifFont" to true,
            "centerParagraphs" to "true"
        )
        val decoded = ReaderSettingsPrefs.decode(stored)
        assertEquals(30f, decoded.textSizeSp, 0f)
        assertEquals(0.75f, decoded.fontWeight, 0f)
        assertEquals(2f, decoded.lineSpacing, 0f)
        assertEquals(28f, decoded.sideMarginsDp, 0f)
        assertTrue(decoded.highContrast)
    }

    @Test
    fun encodeNeverWritesRetiredKeysAndNeverTouchesTts() {
        val encoded = ReaderSettingsPrefs.encode(ReaderSettings())
        for (legacy in listOf("reader_serif", "reader_centered", "serifFont", "centerParagraphs")) {
            assertFalse(legacy in encoded)
            assertTrue(legacy in ReaderSettingsPrefs.LEGACY_KEYS)
        }
        assertTrue(encoded.keys.none { it.startsWith("tts_") })
        // TTS options keep their own independent contract.
        assertEquals(TtsSettings(1f, 1f, null), TtsSettings().withRate(1f).withPitch(1f))
    }
}
