package com.example.midnightlandnavigation

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import mil.nga.grid.Hemisphere
import mil.nga.grid.features.Point
import mil.nga.mgrs.MGRS
import mil.nga.mgrs.MGRSConstants
import mil.nga.mgrs.utm.UTM

internal enum class DeclinationMode(val label: Int) {
    MAGNETIC(R.string.magnetic),
    MANUAL(R.string.manual),
    GPS(R.string.automatic_gps),
}

internal enum class Direction(val label: Int) {
    NORTH(R.string.north),
    NORTHEAST(R.string.northeast),
    EAST(R.string.east),
    SOUTHEAST(R.string.southeast),
    SOUTH(R.string.south),
    SOUTHWEST(R.string.southwest),
    WEST(R.string.west),
    NORTHWEST(R.string.northwest),
}

/** Keeps the unrounded azimuth for the dial and exposes whole degrees for both readouts. */
internal data class Heading(val azimuth: Float, val direction: Direction) {
    val degrees: Int get() = azimuth.roundToInt() % 360
    val backAzimuth: Int get() = (degrees + 180) % 360
}

/** Unsigned fields from the manual dialog. West applies a minus sign when the fields are saved. */
internal data class DeclinationParts(val degrees: Int, val minutes: Float) {
    companion object {
        fun fromDecimalDegrees(value: Float): DeclinationParts {
            // Round the whole angle before splitting it so a minute carry advances the degrees field.
            val thousandthsOfMinute = (abs(value.toDouble()) * 60_000).roundToInt()
            return DeclinationParts(thousandthsOfMinute / 60_000, thousandthsOfMinute % 60_000 / 1000f)
        }
    }

    fun toDecimalDegrees(west: Boolean): Float? {
        if (degrees !in 0..180 || minutes !in 0f..<60f || (degrees == 180 && minutes != 0f)) {
            return null
        }
        val magnitude = degrees + minutes / 60f
        return if (west && magnitude != 0f) -magnitude else magnitude
    }
}

internal fun heading(magneticDegrees: Float, declination: Float?): Heading {
    // East is positive and west is negative. A missing correction leaves the magnetic reference in use.
    val degrees = (magneticDegrees + (declination ?: 0f)).mod(360f)
    val direction = Direction.entries[(degrees / 45f).roundToInt() % Direction.entries.size]
    return Heading(degrees, direction)
}

private const val WMM_END = 1_893_456_000_000L // 2030-01-01T00:00:00Z, exclusive.

/** Evaluates the bundled model using an ellipsoid altitude in meters and a UTC fix timestamp. */
internal fun gpsDeclination(
    latitude: Double,
    longitude: Double,
    altitudeMeters: Double,
    timeMillis: Long,
): Float? {
    // Return no correction for an altitude or date outside the model's supported range.
    if (timeMillis !in Wmm2025.BASE_TIME until WMM_END || altitudeMeters !in -1000.0..850_000.0) {
        return null
    }

    val field = Wmm2025(latitude.toFloat(), longitude.toFloat(), altitudeMeters.toFloat(), timeMillis)
    // NOAA's Blackout Zone threshold is 2,000 nT of horizontal field strength.
    return field.declination.takeIf { field.horizontalStrength >= 2000f }
}

internal enum class CoordinateFormat(val label: Int) {
    DECIMAL_DEGREES(R.string.decimal_degrees),
    DEGREES_DECIMAL_MINUTES(R.string.degrees_decimal_minutes),
    DEGREES_MINUTES_SECONDS(R.string.degrees_minutes_seconds),
    MGRS(R.string.mgrs),
    UTM(R.string.utm),
}

/** Formats one WGS 84 position. A null result means the selected grid cannot represent it here. */
internal fun CoordinateFormat.format(latitude: Double, longitude: Double): String? {
    return when (this) {
        CoordinateFormat.DECIMAL_DEGREES ->
            String.format(Locale.ROOT, "%.6f°, %.6f°", latitude, longitude)

        CoordinateFormat.DEGREES_DECIMAL_MINUTES ->
            "${decimalMinutes(latitude)} ${hemisphere(latitude, "N", "S")}\n" +
                "${decimalMinutes(longitude)} ${hemisphere(longitude, "E", "W")}"

        CoordinateFormat.DEGREES_MINUTES_SECONDS ->
            "${degreesMinutesSeconds(latitude)} ${hemisphere(latitude, "N", "S")}\n" +
                "${degreesMinutesSeconds(longitude)} ${hemisphere(longitude, "E", "W")}"

        CoordinateFormat.MGRS -> {
            // Guard the UTM latitude bounds before calling the NGA converter. Its point API takes longitude first.
            if (latitude !in MGRSConstants.MIN_LAT..MGRSConstants.MAX_LAT) return null

            val grid = MGRS.from(longitude, latitude)
            String.format(
                Locale.ROOT, "%d%c %c%c %05d %05d",
                grid.zone, grid.band, grid.column, grid.row, grid.easting, grid.northing,
            )
        }

        CoordinateFormat.UTM -> {
            if (latitude !in MGRSConstants.MIN_LAT..MGRSConstants.MAX_LAT) return null

            val grid = UTM.from(Point.degrees(longitude, latitude))
            val hemisphere = if (grid.hemisphere == Hemisphere.NORTH) "N" else "S"
            String.format(
                Locale.ROOT, "%d%s\n%.0f m E\n%.0f m N",
                grid.zone, hemisphere, grid.easting, grid.northing,
            )
        }
    }
}

private fun decimalMinutes(value: Double): String {
    // Round before splitting so the display carries 60.000 minutes into the next degree.
    val thousandths = (abs(value) * 60_000).roundToInt()
    return String.format(Locale.ROOT, "%d° %06.3f′", thousandths / 60_000, thousandths % 60_000 / 1000.0)
}

private fun degreesMinutesSeconds(value: Double): String {
    // Do the same for seconds: 60.00 seconds carries into the next minute (and possibly degree).
    val hundredths = (abs(value) * 360_000).roundToInt()
    return String.format(
        Locale.ROOT, "%d° %02d′ %05.2f″",
        hundredths / 360_000, hundredths % 360_000 / 6000, hundredths % 6000 / 100.0,
    )
}

private fun hemisphere(value: Double, positive: String, negative: String): String =
    if (value < 0) negative else positive
