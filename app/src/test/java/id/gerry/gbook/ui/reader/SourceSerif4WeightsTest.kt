package id.gerry.gbook.ui.reader

import androidx.compose.ui.text.font.FontSynthesis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Bold-slider mapping onto Source Serif 4's wght axis, heading contrast and bundled font files. */
class SourceSerif4WeightsTest {

    private val stops = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

    @Test
    fun boldSliderStopsMapOntoTheLighterReadingBand() {
        assertEquals(listOf(320, 380, 440, 500, 560), stops.map { SourceSerif4Weights.bodyWeight(it) })
    }

    @Test
    fun boldZeroPointSevenFiveIsFiveHundredAndStaysCrisp() {
        assertEquals(500, SourceSerif4Weights.bodyWeight(0.75f))
        assertEquals(700, SourceSerif4Weights.headingWeight(0.75f))
        assertEquals(640, SourceSerif4Weights.eyebrowWeight(0.75f))
        assertEquals(600, SourceSerif4Weights.subheadingWeight(0.75f))
        assertEquals(700, SourceSerif4Weights.inlineBoldWeight(0.75f))
    }

    @Test
    fun everyComputedWeightIsRegisteredInTheFontFamily() {
        val registered = SourceSerif4Weights.axisWeights.toSet()
        assertTrue(registered.containsAll(listOf(200, 320, 500, 560, 880, 900)))
        stops.forEach { stop ->
            listOf(
                SourceSerif4Weights.bodyWeight(stop),
                SourceSerif4Weights.headingWeight(stop),
                SourceSerif4Weights.eyebrowWeight(stop),
                SourceSerif4Weights.subheadingWeight(stop),
                SourceSerif4Weights.inlineBoldWeight(stop)
            ).forEach { weight ->
                assertTrue("weight $weight must be registered", weight in registered)
                assertEquals(0, weight % SourceSerif4Weights.AXIS_STEP)
            }
            val heading = SourceSerif4Weights.headingWeight(stop)
            assertTrue(SourceSerif4Weights.inlineBoldWeightFor(heading) in registered)
        }
    }

    @Test
    fun headingsStepTwoHundredAboveBodyAndCapBelowNineHundred() {
        stops.forEach { stop ->
            val body = SourceSerif4Weights.bodyWeight(stop)
            val heading = SourceSerif4Weights.headingWeight(stop)
            val eyebrow = SourceSerif4Weights.eyebrowWeight(stop)
            val subheading = SourceSerif4Weights.subheadingWeight(stop)
            assertEquals(200, heading - body)
            assertTrue("heading must cap at or below 900", heading <= 900)
            assertTrue(heading <= SourceSerif4Weights.MAX_HEADING_WEIGHT)
            assertEquals(140, eyebrow - body)
            assertEquals(100, subheading - body)
            assertTrue(eyebrow > body && eyebrow < heading)
            assertTrue(subheading > body && subheading < heading)
        }
    }

    @Test
    fun headingWeightStaysCappedEvenForAnOutOfRangeBody() {
        assertEquals(760, SourceSerif4Weights.headingWeight(10f))
        assertEquals(760, SourceSerif4Weights.headingWeight(1f))
        assertTrue(SourceSerif4Weights.headingWeight(10f) <= SourceSerif4Weights.MAX_HEADING_WEIGHT)
    }

    @Test
    fun inlineBoldIsSteppedTwoHundredFromTheChosenBodyWeight() {
        assertEquals(520, SourceSerif4Weights.inlineBoldWeight(0f))
        assertEquals(760, SourceSerif4Weights.inlineBoldWeight(1f))
        stops.forEach { stop ->
            assertEquals(200, SourceSerif4Weights.inlineBoldWeight(stop) - SourceSerif4Weights.bodyWeight(stop))
        }
    }

    @Test
    fun boldMarkupInsideAHeadingNeverFallsLighterThanTheHeading() {
        assertEquals(840, SourceSerif4Weights.inlineBoldWeightFor(760))
        assertTrue(SourceSerif4Weights.inlineBoldWeightFor(520) > 520)
        assertTrue(SourceSerif4Weights.inlineBoldWeightFor(880) <= 900)
    }

    @Test
    fun outOfRangeAndNonFiniteInputsAreClamped() {
        assertEquals(320, SourceSerif4Weights.bodyWeight(-1f))
        assertEquals(560, SourceSerif4Weights.bodyWeight(2f))
        assertEquals(320, SourceSerif4Weights.bodyWeight(Float.NaN))
        assertEquals(900, SourceSerif4Weights.snap(1200f))
        assertEquals(200, SourceSerif4Weights.snap(100f))
        assertEquals(320, SourceSerif4Weights.snap(Float.POSITIVE_INFINITY))
    }

    @Test
    fun readingOpticalSizeSitsInTheSturdyPhoneRange() {
        assertTrue(SourceSerif4Weights.READING_OPSZ in 16f..18f)
    }

    @Test
    fun fontSynthesisIsDisabled() {
        assertEquals(FontSynthesis.None, SourceSerif4Font.Synthesis)
    }

    @Test
    fun bundledFontsAreTrueTypeVariableFilesWithWeightAndOpticalSizeAxes() {
        val dir = listOf(File("src/main/res/font"), File("app/src/main/res/font")).firstOrNull { it.isDirectory }
        assertNotNull("font resource directory must be reachable from the test", dir)
        val names = dir!!.listFiles()!!.map { it.name }.sorted()
        assertEquals(
            listOf("source_serif4_italic_variable.ttf", "source_serif4_variable.ttf"),
            names
        )
        names.forEach { name ->
            val bytes = File(dir, name).readBytes()
            // TrueType outlines start with 0x00010000; CFF2-flavoured OpenType starts with "OTTO".
            assertEquals(0x00010000, readInt(bytes, 0))
            val axes = fvarAxes(bytes)
            assertEquals(listOf("opsz", "wght"), axes.map { it.first }.sorted())
            val wght = axes.first { it.first == "wght" }
            assertEquals(200f, wght.second, 0.01f)
            assertEquals(400f, wght.third, 0.01f)
            assertEquals(900f, wght.fourth, 0.01f)
            val opsz = axes.first { it.first == "opsz" }
            assertTrue(SourceSerif4Weights.READING_OPSZ in opsz.second..opsz.fourth)
        }
    }

    @Test
    fun oflLicenceShipsWithTheFont() {
        val assets = listOf(File("src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }
        val licences = File(assets, "licenses").listFiles()!!.map { it.name }.sorted()
        assertEquals(listOf("SourceSerif4-OFL.txt"), licences)
        val text = File(assets, "licenses/SourceSerif4-OFL.txt").readText()
        assertTrue(text.contains("SIL Open Font License"))
        assertTrue(text.contains("Source Serif 4"))
    }

    private fun fvarAxes(bytes: ByteArray): List<Axis> {
        val tableCount = readShort(bytes, 4)
        var fvar = -1
        for (i in 0 until tableCount) {
            val base = 12 + i * 16
            val tag = String(bytes, base, 4, Charsets.US_ASCII)
            if (tag == "fvar") fvar = readInt(bytes, base + 8)
        }
        assertTrue("fvar table must exist", fvar >= 0)
        val axesOffset = readShort(bytes, fvar + 4)
        val axisCount = readShort(bytes, fvar + 8)
        val axisSize = readShort(bytes, fvar + 10)
        return (0 until axisCount).map { i ->
            val base = fvar + axesOffset + i * axisSize
            val tag = String(bytes, base, 4, Charsets.US_ASCII)
            Axis(
                tag,
                fixed(bytes, base + 4),
                fixed(bytes, base + 8),
                fixed(bytes, base + 12)
            )
        }
    }

    private data class Axis(val first: String, val second: Float, val third: Float, val fourth: Float)

    private fun readShort(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)

    private fun readInt(bytes: ByteArray, at: Int): Int =
        (readShort(bytes, at) shl 16) or readShort(bytes, at + 2)

    private fun fixed(bytes: ByteArray, at: Int): Float = readInt(bytes, at) / 65536f
}
