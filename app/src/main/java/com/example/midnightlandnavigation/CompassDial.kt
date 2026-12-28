package com.example.midnightlandnavigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

private val majorTicks = (0 until 360 step 20).toList()
private val compassPoints = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

/** Draws a moving compass card below fixed forward and reciprocal indices. */
@Composable
internal fun CompassDial(azimuth: Float?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val numberStyle = typography.labelMedium.copy(
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = colors.onSurface,
    )
    val directionStyle = typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = colors.onSurface)
    // Font metrics change with the theme or system font size, so cache the text layouts by style.
    val numbers = remember(measurer, numberStyle) {
        majorTicks.map { measurer.measure("$it", style = numberStyle) }
    }
    val directions = remember(measurer, directionStyle) {
        compassPoints.map { measurer.measure(it, style = directionStyle) }
    }

    Canvas(modifier.fillMaxWidth().aspectRatio(1f)) {
        val radius = size.minDimension / 2f
        val rotation = azimuth ?: 0f
        drawCircle(colors.outline, radius * 0.93f, style = Stroke(2.dp.toPx()))
        drawCircle(colors.outlineVariant, radius * 0.60f, style = Stroke(1.dp.toPx()))

        // Offset each bearing by the current azimuth so the heading is aligned with the fixed top index.
        for (bearing in 0 until 360 step 5) {
            val angle = bearing - rotation
            val major = bearing % 20 == 0
            drawLine(
                color = if (major) colors.onSurface else colors.outline,
                start = dialPoint(angle, radius * if (major) 0.79f else 0.84f),
                end = dialPoint(angle, radius * 0.90f),
                strokeWidth = if (major) 3.dp.toPx() else 1.5.dp.toPx(),
            )
        }
        numbers.forEachIndexed { index, label ->
            val point = dialPoint(majorTicks[index] - rotation, radius * 0.70f)
            drawText(label, topLeft = point - Offset(label.size.width / 2f, label.size.height / 2f))
        }
        directions.forEachIndexed { index, label ->
            val point = dialPoint(index * 45f - rotation, radius * 0.46f)
            drawText(label, topLeft = point - Offset(label.size.width / 2f, label.size.height / 2f))
        }

        if (azimuth != null) {
            // Solid and hollow indices distinguish the two directions in both monochrome themes.
            drawIndex(0f, radius, foreground = colors.onSurface, fill = colors.onSurface)
            drawIndex(180f, radius, foreground = colors.onSurface, fill = colors.surface)
        }
    }
}

private fun DrawScope.dialPoint(angle: Float, distance: Float): Offset {
    // Canvas Y increases downward, so this maps 0° to the top and 90° to the right.
    val radians = Math.toRadians(angle.toDouble())
    return center + Offset(sin(radians).toFloat() * distance, -cos(radians).toFloat() * distance)
}

private fun DrawScope.drawIndex(angle: Float, radius: Float, foreground: Color, fill: Color) {
    val tip = dialPoint(angle, radius * 0.81f)
    val firstCorner = dialPoint(angle - 3f, radius * 0.99f)
    val secondCorner = dialPoint(angle + 3f, radius * 0.99f)
    val marker = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(firstCorner.x, firstCorner.y)
        lineTo(secondCorner.x, secondCorner.y)
        close()
    }
    drawPath(marker, fill)
    drawPath(marker, foreground, style = Stroke(2.dp.toPx()))
}
