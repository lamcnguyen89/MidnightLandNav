package com.example.midnightlandnavigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavigationReadingsTest {
    @Test
    fun headingWrapsAcrossNorthAndAppliesDeclinationInBothDirections() {
        assertEquals(Heading(359.7f, Direction.NORTH), heading(359.7f, null))
        assertEquals(Heading(10f, Direction.NORTH), heading(350f, 20f))
        assertEquals(Heading(315f, Direction.NORTHWEST), heading(5f, -50f))
        assertEquals(Heading(180f, Direction.SOUTH), heading(-180f, null))
    }

    @Test
    fun backAzimuthUsesTheCorrectedHeadingToTheNearestDegree() {
        assertEquals(180, heading(359.7f, null).backAzimuth)
        assertEquals(0, heading(179.7f, null).backAzimuth)
        assertEquals(359, heading(179.4f, null).backAzimuth)
        val corrected = heading(56.2f, -12.5f)
        assertEquals(44, corrected.degrees)
        assertEquals(224, corrected.backAzimuth)
    }

    @Test
    fun manualDeclinationConvertsPreviouslySavedValuesAndAppliesTheSign() {
        val parts = DeclinationParts.fromDecimalDegrees(-12.25f)
        assertEquals(DeclinationParts(12, 15f), parts)
        assertEquals(-12.25f, parts.toDecimalDegrees(west = true)!!, 0f)
        assertEquals(12.25f, parts.toDecimalDegrees(west = false)!!, 0f)
        assertEquals(DeclinationParts(13, 0f), DeclinationParts.fromDecimalDegrees(12.999999f))
        assertEquals(-0.125f, DeclinationParts(0, 7.5f).toDecimalDegrees(west = true)!!, 0f)
    }

    @Test
    fun manualDeclinationRejectsOutOfRangeDegreesAndMinutes() {
        assertEquals(-180f, DeclinationParts(180, 0f).toDecimalDegrees(west = true)!!, 0f)
        assertNull(DeclinationParts(181, 0f).toDecimalDegrees(west = false))
        assertNull(DeclinationParts(180, 1f).toDecimalDegrees(west = false))
        assertNull(DeclinationParts(12, 60f).toDecimalDegrees(west = false))
        assertNull(DeclinationParts(12, Float.NaN).toDecimalDegrees(west = false))
    }

    @Test
    fun coordinateFormatsUseOneLocationAndPreserveHemispheres() {
        val latitude = 40.74990
        val longitude = -73.98485
        assertEquals("40.749900°, -73.984850°", CoordinateFormat.DECIMAL_DEGREES.format(latitude, longitude))
        assertEquals("40° 44.994′ N\n73° 59.091′ W", CoordinateFormat.DEGREES_DECIMAL_MINUTES.format(latitude, longitude))
        assertEquals("40° 44′ 59.64″ N\n73° 59′ 05.46″ W", CoordinateFormat.DEGREES_MINUTES_SECONDS.format(latitude, longitude))
    }

    @Test
    fun coordinateRoundingCarriesIntoTheNextDegree() {
        val latitude = -12.9999999
        val longitude = 179.9999999
        assertEquals("13° 00.000′ S\n180° 00.000′ E", CoordinateFormat.DEGREES_DECIMAL_MINUTES.format(latitude, longitude))
        assertEquals("13° 00′ 00.00″ S\n180° 00′ 00.00″ E", CoordinateFormat.DEGREES_MINUTES_SECONDS.format(latitude, longitude))
    }

    @Test
    fun gridFormatsUseZoneAndCorrectAxisOrder() {
        // On the equator at the central meridian of zone 31.
        assertEquals("31N EA 00000 00000", CoordinateFormat.MGRS.format(0.0, 3.0))
        assertEquals("31N\n500000 m E\n0 m N", CoordinateFormat.UTM.format(0.0, 3.0))
        assertNull(CoordinateFormat.MGRS.format(85.0, 0.0))
        assertNull(CoordinateFormat.UTM.format(-81.0, 0.0))
    }

    @Test
    fun gpsDeclinationMatchesNoaaWmm2025ReferenceValues() {
        val startOf2025 = 1_735_689_600_000L
        val startOf2025PlusHalfYear = startOf2025 + 15_778_800_000L
        assertEquals(-5.49f, gpsDeclination(-33.0, 109.0, 51_000.0, startOf2025)!!, 0.02f)
        assertEquals(20.28f, gpsDeclination(-36.0, -137.0, 6_000.0, startOf2025PlusHalfYear)!!, 0.02f)
        assertNull(gpsDeclination(89.0, -121.0, 28_000.0, startOf2025))
        assertNull(gpsDeclination(40.0, -74.0, 0.0, 1_893_456_000_000L))
    }
}
