package com.android.motionatlas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.motionatlas.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
internal fun SpeedGauge(
    metersPerSecond: Double?,
    scale: GaugeScale,
    unit: SpeedUnit,
    modifier: Modifier = Modifier,
) {
    val fraction = gaugeFraction(metersPerSecond, scale)
    val maximum = formatGaugeValue(scale.maximumMetersPerSecond, unit)
    val unitLabel = stringResource(unit.shortLabel)
    val scaleDescription = stringResource(R.string.speed_gauge_scale_description, maximum, unitLabel)
    val reading = if (fraction == null) "—" else formatGaugeValue(requireNotNull(metersPerSecond), unit)
    val aboveScale = metersPerSecond != null && metersPerSecond.isFinite() && metersPerSecond > scale.maximumMetersPerSecond
    val description = when {
        fraction == null -> stringResource(
            R.string.speed_gauge_unavailable_description,
            stringResource(R.string.location_speed_unavailable),
            scaleDescription,
        )
        aboveScale -> stringResource(
            R.string.speed_gauge_above_scale_description,
            reading,
            unitLabel,
            stringResource(R.string.speed_above_scale),
            scaleDescription,
        )
        else -> stringResource(R.string.speed_gauge_reading_description, reading, unitLabel, scaleDescription)
    }
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val progressColor = MaterialTheme.colorScheme.primary
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val middle = formatGaugeValue(scale.maximumMetersPerSecond / 2.0, unit)
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = tickColor)

    Column(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            // Mirrors the Canvas geometry so the reading can sit in the arc's hollow, close to the scale.
            val radius = minOf(
                (maxWidth - GAUGE_SIDE_PADDING * 2 - GAUGE_STROKE * 2) / 2,
                GAUGE_HEIGHT - GAUGE_BASELINE_INSET - GAUGE_STROKE,
            )
            val hollowWidth = (radius - 16.dp) * 2
            val hollowHeight = radius - 36.dp - UNIT_LINE_HEIGHT * fontScale
            val widthLimit = hollowWidth.value / (reading.length * 0.7f * fontScale)
            val heightLimit = hollowHeight.value / (READING_LINE_FACTOR * fontScale)
            val insideSize = minOf(widthLimit, heightLimit, 64f)
            val inside = insideSize >= 36f
            // Too small an arc for the reading: it goes below, sized to the available width.
            val belowSize = (maxWidth.value / (reading.length * 0.7f * fontScale)).coerceIn(28f, 64f)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(GAUGE_HEIGHT)) {
                    // Scale labels sit beside their ticks: 0 and the maximum under the arc ends, the midpoint under the top tick.
                    Canvas(Modifier.matchParentSize().padding(horizontal = GAUGE_SIDE_PADDING)) {
                        val strokeWidth = GAUGE_STROKE.toPx()
                        val center = Offset(size.width / 2f, size.height - GAUGE_BASELINE_INSET.toPx())
                        val radius = min((size.width - strokeWidth * 2) / 2f, center.y - strokeWidth)
                        val bounds = Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius)
                        drawArc(
                            color = trackColor,
                            startAngle = 180f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = bounds.topLeft,
                            size = bounds.size,
                            style = Stroke(strokeWidth, cap = StrokeCap.Round),
                        )
                        if (fraction != null && fraction > 0f) {
                            drawArc(
                                color = progressColor,
                                startAngle = 180f,
                                sweepAngle = 180f * fraction,
                                useCenter = false,
                                topLeft = bounds.topLeft,
                                size = bounds.size,
                                style = Stroke(strokeWidth, cap = StrokeCap.Round),
                            )
                        }
                        for (quarter in 0..4) {
                            val angle = Math.toRadians((180 + quarter * 45).toDouble())
                            val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                            drawLine(
                                color = tickColor,
                                start = center + direction * (radius - 13.dp.toPx()),
                                end = center + direction * (radius - 5.dp.toPx()),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                        val endLabelTop = center.y + strokeWidth / 2f + 4.dp.toPx()
                        val overhang = 12.dp.toPx()
                        fun drawLabel(text: String, centerX: Float, top: Float) {
                            val layout = textMeasurer.measure(text, labelStyle)
                            val left = (centerX - layout.size.width / 2f).coerceIn(-overhang, size.width + overhang - layout.size.width)
                            drawText(layout, topLeft = Offset(left, top))
                        }
                        drawLabel("0", center.x - radius, endLabelTop)
                        drawLabel(middle, center.x, center.y - radius + 17.dp.toPx())
                        drawLabel(maximum, center.x + radius, endLabelTop)
                    }
                    if (inside) {
                        Column(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = GAUGE_BASELINE_INSET + 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            SpeedReading(reading, insideSize.sp)
                            Text(unitLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (!inside) {
                    SpeedReading(reading, belowSize.sp)
                    Text(unitLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (aboveScale) {
            Text(
                stringResource(R.string.speed_above_scale),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
            )
        } else if (fraction == null) {
            Text(
                stringResource(R.string.location_speed_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SpeedReading(reading: String, size: TextUnit) {
    Text(
        text = reading,
        modifier = Modifier.testTag("speed_gauge_value"),
        style = MaterialTheme.typography.displayLarge.copy(fontSize = size, lineHeight = size * READING_LINE_FACTOR),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
    )
}

private val GAUGE_HEIGHT = 166.dp
private val GAUGE_SIDE_PADDING = 12.dp
private val GAUGE_STROKE = 10.dp

/** Space below the arc's centre line for the zero and maximum labels. */
private val GAUGE_BASELINE_INSET = 24.dp
private val UNIT_LINE_HEIGHT = 22.dp
private const val READING_LINE_FACTOR = 1.1f
