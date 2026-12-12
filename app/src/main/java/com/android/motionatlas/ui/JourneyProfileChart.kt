package com.android.motionatlas.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.ProfileSample
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

internal data class ChartPoint(val fractionX: Float, val value: Double)

internal data class ProfileSeries(
    val segments: List<List<ChartPoint>>,
    val minValue: Double,
    val maxValue: Double,
    val axisMin: Double,
    val axisMax: Double,
    val spanNanos: Long,
    val hasGaps: Boolean,
) {
    val pointCount: Int get() = segments.sumOf { it.size }
}

/**
 * Splits ordered profile samples into continuous chart segments.
 * Never bridges across a segment boundary or a missing reading.
 */
internal fun buildProfileSeries(
    samples: List<ProfileSample>,
    zeroBaseline: Boolean,
    minimumSpan: Double,
    continuityKey: ((ProfileSample) -> Int)? = null,
    extract: (ProfileSample) -> Double?,
): ProfileSeries? {
    if (samples.isEmpty()) return null
    val resolvedContinuityKey = continuityKey ?: inferContinuityKey(extract)
    val startNanos = samples.first().elapsedRealtimeNanos
    val endNanos = samples.last().elapsedRealtimeNanos
    val spanNanos = (endNanos - startNanos).coerceAtLeast(0L)

    val segments = mutableListOf<List<ChartPoint>>()
    var current = mutableListOf<ChartPoint>()
    var currentContinuityKey: Int? = null
    var minVal = Double.POSITIVE_INFINITY
    var maxVal = Double.NEGATIVE_INFINITY
    var sawMissing = false
    val distinctSegments = HashSet<Int>()
    val distinctContinuityKeys = HashSet<Int>()

    for (sample in samples) {
        distinctSegments.add(sample.segmentOrdinal)
        val raw = extract(sample)?.takeIf { it.isFinite() }
        if (raw == null) {
            sawMissing = true
            if (current.isNotEmpty()) {
                segments.add(current)
                current = mutableListOf()
            }
            currentContinuityKey = null
            continue
        }
        val key = resolvedContinuityKey(sample)
        distinctContinuityKeys.add(key)
        if (currentContinuityKey != null && key != currentContinuityKey && current.isNotEmpty()) {
            segments.add(current)
            current = mutableListOf()
        }
        currentContinuityKey = key
        val fractionX = if (spanNanos > 0L) {
            ((sample.elapsedRealtimeNanos - startNanos).toDouble() / spanNanos.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0.5f
        }
        current.add(ChartPoint(fractionX, raw))
        if (raw < minVal) minVal = raw
        if (raw > maxVal) maxVal = raw
    }
    if (current.isNotEmpty()) segments.add(current)
    if (segments.isEmpty()) return null

    val axisMin: Double
    val axisMax: Double
    if (zeroBaseline) {
        axisMin = 0.0
        axisMax = maxOf(maxVal * 1.12, minimumSpan)
    } else {
        val rawSpan = maxVal - minVal
        val pad = if (rawSpan < minimumSpan) (minimumSpan - rawSpan) / 2.0 else rawSpan * 0.15
        axisMin = floor(minVal - pad)
        axisMax = ceil(maxVal + pad).coerceAtLeast(axisMin + minimumSpan)
    }
    val hasGaps = distinctSegments.size > 1 || distinctContinuityKeys.size > 1 || sawMissing || segments.size > 1
    return ProfileSeries(segments, minVal, maxVal, axisMin, axisMax, spanNanos, hasGaps)
}

private fun inferContinuityKey(extract: (ProfileSample) -> Double?): (ProfileSample) -> Int {
    val speedProbe = extract(
        ProfileSample(
            segmentOrdinal = 0,
            elapsedRealtimeNanos = 0L,
            speedMetersPerSecond = 1.0,
            altitudeMeters = null,
        ),
    ) != null
    val altitudeProbe = extract(
        ProfileSample(
            segmentOrdinal = 0,
            elapsedRealtimeNanos = 0L,
            speedMetersPerSecond = null,
            altitudeMeters = 1.0,
        ),
    ) != null
    return when {
        speedProbe && !altitudeProbe -> ProfileSample::speedContinuousRun
        altitudeProbe && !speedProbe -> ProfileSample::altitudeContinuousRun
        else -> ProfileSample::segmentOrdinal
    }
}

@Composable
internal fun JourneyProfileCharts(
    samples: List<ProfileSample>,
    speedUnit: SpeedUnit,
    distanceUnit: DistanceUnit,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    if (samples.isEmpty()) return
    val speedSeries = remember(samples, speedUnit) {
        buildProfileSeries(
            samples = samples,
            zeroBaseline = true,
            minimumSpan = 1.0,
            continuityKey = ProfileSample::speedContinuousRun,
        ) { sample ->
            sample.speedMetersPerSecond?.let { convertSpeed(it, speedUnit) }
        }
    }
    val useFeet = distanceUnit == DistanceUnit.MILE
    val altitudeSeries = remember(samples, useFeet) {
        val factor = if (useFeet) 1.0 / 0.3048 else 1.0
        val minSpan = if (useFeet) 30.0 else 10.0
        buildProfileSeries(
            samples = samples,
            zeroBaseline = false,
            minimumSpan = minSpan,
            continuityKey = ProfileSample::altitudeContinuousRun,
        ) { sample ->
            sample.altitudeMeters?.let { it * factor }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (speedSeries != null) {
            val unitLabel = stringResource(speedUnit.shortLabel)
            val peakText = stringResource(
                R.string.chart_speed_peak,
                formatChartNumber(speedSeries.maxValue),
                unitLabel,
            )
            ProfileChartCard(
                title = stringResource(R.string.chart_speed_title),
                summary = peakText,
                series = speedSeries,
                accentColor = accentColor,
                topAxisLabel = "${formatChartNumber(speedSeries.axisMax)} $unitLabel",
                midAxisLabel = "${formatChartNumber((speedSeries.axisMax + speedSeries.axisMin) / 2.0)} $unitLabel",
                bottomAxisLabel = "0 $unitLabel",
                accessibilityDescription = pluralStringResource(
                    R.plurals.chart_speed_accessibility,
                    speedSeries.segments.size,
                    formatChartNumber(speedSeries.maxValue),
                    unitLabel,
                    speedSeries.segments.size,
                ),
                testTag = "journey_speed_chart",
            )
        }
        if (altitudeSeries != null) {
            val unitLabel = stringResource(if (useFeet) R.string.unit_ft_short else R.string.unit_m_short)
            val rangeText = stringResource(
                R.string.chart_altitude_range,
                formatAltitudeAxis(altitudeSeries.minValue),
                formatAltitudeAxis(altitudeSeries.maxValue),
                unitLabel,
            )
            ProfileChartCard(
                title = stringResource(R.string.chart_altitude_title),
                summary = rangeText,
                series = altitudeSeries,
                accentColor = accentColor,
                topAxisLabel = "${formatAltitudeAxis(altitudeSeries.axisMax)} $unitLabel",
                midAxisLabel = "${formatAltitudeAxis((altitudeSeries.axisMax + altitudeSeries.axisMin) / 2.0)} $unitLabel",
                bottomAxisLabel = "${formatAltitudeAxis(altitudeSeries.axisMin)} $unitLabel",
                accessibilityDescription = pluralStringResource(
                    R.plurals.chart_altitude_accessibility,
                    altitudeSeries.segments.size,
                    formatAltitudeAxis(altitudeSeries.minValue),
                    formatAltitudeAxis(altitudeSeries.maxValue),
                    unitLabel,
                    altitudeSeries.segments.size,
                ),
                testTag = "journey_altitude_chart",
            )
        }
    }
}

@Composable
private fun ProfileChartCard(
    title: String,
    summary: String,
    series: ProfileSeries,
    accentColor: Color,
    topAxisLabel: String,
    midAxisLabel: String,
    bottomAxisLabel: String,
    accessibilityDescription: String,
    testTag: String,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .semantics(mergeDescendants = true) { contentDescription = accessibilityDescription },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(summary, style = MaterialTheme.typography.labelMedium, color = labelColor)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    Modifier.height(128.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(topAxisLabel, style = MaterialTheme.typography.labelSmall, color = labelColor)
                    Text(midAxisLabel, style = MaterialTheme.typography.labelSmall, color = labelColor)
                    Text(bottomAxisLabel, style = MaterialTheme.typography.labelSmall, color = labelColor)
                }
                Canvas(Modifier.weight(1f).height(128.dp)) {
                    val topPad = 6.dp.toPx()
                    val bottomPad = 6.dp.toPx()
                    val plotHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                    val range = (series.axisMax - series.axisMin).coerceAtLeast(1e-6)
                    val strokeWidth = 2.4.dp.toPx()
                    val dotRadius = 3.2.dp.toPx()

                    for (step in 0..2) {
                        val y = topPad + plotHeight * (step / 2f)
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    }

                    fun toOffset(point: ChartPoint): Offset {
                        val x = point.fractionX * size.width
                        val normalized = ((point.value - series.axisMin) / range).toFloat().coerceIn(0f, 1f)
                        val y = topPad + plotHeight * (1f - normalized)
                        return Offset(x, y)
                    }

                    val fillBrush = Brush.verticalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.24f), accentColor.copy(alpha = 0.02f)),
                        startY = topPad,
                        endY = topPad + plotHeight,
                    )

                    for (segment in series.segments) {
                        val offsets = segment.map(::toOffset)
                        if (offsets.size == 1) {
                            drawCircle(accentColor, radius = dotRadius, center = offsets.first())
                            continue
                        }
                        val linePath = Path().apply {
                            moveTo(offsets.first().x, offsets.first().y)
                            for (index in 1 until offsets.size) {
                                lineTo(offsets[index].x, offsets[index].y)
                            }
                        }
                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(offsets.last().x, topPad + plotHeight)
                            lineTo(offsets.first().x, topPad + plotHeight)
                            close()
                        }
                        drawPath(fillPath, brush = fillBrush)
                        drawPath(
                            linePath,
                            color = accentColor,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(durationLabel(0L), style = MaterialTheme.typography.labelSmall, color = labelColor)
                if (series.spanNanos > 0L) {
                    Text(durationLabel(series.spanNanos), style = MaterialTheme.typography.labelSmall, color = labelColor)
                }
            }
            if (series.hasGaps) {
                Text(
                    stringResource(R.string.chart_gaps_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = labelColor,
                )
            }
        }
    }
}

private fun formatChartNumber(value: Double): String = when {
    value >= 100.0 -> String.format(Locale.getDefault(), "%,.0f", value)
    else -> String.format(Locale.getDefault(), "%.1f", value).removeSuffix(".0")
}

private fun formatAltitudeAxis(value: Double): String =
    String.format(Locale.getDefault(), "%,.0f", value)
