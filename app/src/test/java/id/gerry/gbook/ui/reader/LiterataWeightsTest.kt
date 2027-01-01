package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bold-slider mapping onto Literata's wght axis and the heading contrast guarantees. */
class LiterataWeightsTest {

    private val stops = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

    @Test
    fun boldSliderStopsMapOntoTheReadingBand() {
        assertEquals(listOf(380, 440, 500, 560, 620), stops.map { LiterataWeights.bodyWeight(it) })
    }

    @Test
    fun everyComputedWeightIsRegisteredInTheFontFamily() {
        val registered = LiterataWeights.axisWeights.toSet()
        stops.forEach { stop ->
            listOf(
                LiterataWeights.bodyWeight(stop),
                LiterataWeights.headingWeight(stop),
                LiterataWeights.eyebrowWeight(stop),
                LiterataWeights.subheadingWeight(stop),
                LiterataWeights.inlineBoldWeight(stop)
            ).forEach { weight ->
                assertTrue("weight $weight must be registered", weight in registered)
                assertEquals(0, weight % LiterataWeights.AXIS_STEP)
            }
            assertTrue(LiterataWeights.inlineBoldWeightFor(LiterataWeights.headingWeight(stop)) in registered)
        }
    }

    @Test
    fun headingsStayDistinctlyHeavierThanBoldProseAtEveryStop() {
        stops.forEach { stop ->
            val body = LiterataWeights.bodyWeight(stop)
            val heading = LiterataWeights.headingWeight(stop)
            val eyebrow = LiterataWeights.eyebrowWeight(stop)
            val subheading = LiterataWeights.subheadingWeight(stop)
            assertEquals(200, heading - body)
            assertTrue("heading must cap at or below 900", heading <= 900)
            assertTrue("heading must stay at least 180 above body", heading - body >= 180)
            assertTrue(eyebrow > body && eyebrow < heading)
            assertTrue(subheading > body && subheading < heading)
        }
    }

    @Test
    fun boldZeroPointSevenFiveStillLeavesRoomForHeadings() {
        val body = LiterataWeights.bodyWeight(0.75f)
        val heading = LiterataWeights.headingWeight(0.75f)
        assertEquals(560, body)
        assertEquals(760, heading)
        assertTrue(heading - body >= 180)
        assertTrue(heading <= 900)
    }

    @Test
    fun inlineBoldIsSteppedFromTheChosenBodyWeight() {
        assertEquals(580, LiterataWeights.inlineBoldWeight(0f))
        assertEquals(820, LiterataWeights.inlineBoldWeight(1f))
        assertTrue(LiterataWeights.inlineBoldWeight(0.5f) > LiterataWeights.bodyWeight(0.5f))
    }

    @Test
    fun boldMarkupInsideAHeadingNeverFallsLighterThanTheHeading() {
        assertEquals(900, LiterataWeights.inlineBoldWeightFor(820))
        assertTrue(LiterataWeights.inlineBoldWeightFor(580) > 580)
    }

    @Test
    fun outOfRangeAndNonFiniteInputsAreClamped() {
        assertEquals(380, LiterataWeights.bodyWeight(-1f))
        assertEquals(620, LiterataWeights.bodyWeight(2f))
        assertEquals(380, LiterataWeights.bodyWeight(Float.NaN))
        assertEquals(900, LiterataWeights.snap(1200f))
        assertEquals(300, LiterataWeights.snap(100f))
        assertEquals(380, LiterataWeights.snap(Float.POSITIVE_INFINITY))
    }
}
