package com.android.motionatlas.data

import java.io.Writer
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class ExportFormat(val extension: String, val mimeType: String) {
    GPX("gpx", "application/gpx+xml"),
    CSV("csv", "text/csv"),
}

/**
 * Streams a persisted journey to GPX 1.1 or RFC 4180 CSV.
 * Preserves segment boundaries, WGS84 coordinates, SI units and missing readings.
 */
internal object JourneyExporter {
    private val filenameTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", Locale.ROOT)
        .withZone(ZoneOffset.UTC)

    fun suggestedFilename(journey: JourneyEntity, format: ExportFormat): String {
        val stem = journey.name?.trim()?.takeIf { it.isNotEmpty() }
            ?.replace(Regex("[^A-Za-z0-9._-]+"), "_")
            ?.trim('_')
            ?.take(40)
            ?.ifEmpty { null }
            ?: "${journey.modeId}_${journey.subtypeId}"
        val stamp = filenameTimeFormatter.format(Instant.ofEpochMilli(journey.startedAtUtcMillis))
        return "MotionAtlas_${stem}_$stamp.${format.extension}"
    }

    fun write(
        journey: JourneyEntity,
        format: ExportFormat,
        writer: Writer,
        forEachPage: ((List<TrackPointEntity>) -> Unit) -> Unit,
    ) {
        when (format) {
            ExportFormat.GPX -> writeGpx(journey, writer, forEachPage)
            ExportFormat.CSV -> writeCsv(writer, forEachPage)
        }
        writer.flush()
    }

    fun writeGpx(
        journey: JourneyEntity,
        writer: Writer,
        forEachPage: ((List<TrackPointEntity>) -> Unit) -> Unit,
    ) {
        val displayName = journey.name?.trim()?.ifEmpty { null } ?: "${journey.modeId}/${journey.subtypeId}"
        val startIso = Instant.ofEpochMilli(journey.startedAtUtcMillis).toString()
        val description = buildString {
            append("WGS84 coordinates; GPS altitude above WGS84 ellipsoid when present; speeds in m/s; ")
            append("transport mode ").append(journey.modeId).append('/').append(journey.subtypeId).append('.')
            journey.startPlace?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append(" Start: ").append(it).append('.')
            }
            journey.endPlace?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append(" End: ").append(it).append('.')
            }
            journey.notes?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append(' ').append(it)
            }
        }
        writer.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        writer.append("<gpx version=\"1.1\" creator=\"MotionAtlas\" ")
        writer.append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        writer.append("xmlns:ma=\"https://motionatlas.local/ns/1\">\n")
        writer.append("  <metadata>\n")
        writer.append("    <name>").append(escapeXml(displayName)).append("</name>\n")
        writer.append("    <desc>").append(escapeXml(description)).append("</desc>\n")
        writer.append("    <time>").append(startIso).append("</time>\n")
        writer.append("  </metadata>\n")
        writer.append("  <trk>\n")
        writer.append("    <name>").append(escapeXml(displayName)).append("</name>\n")
        writer.append("    <type>").append(escapeXml("${journey.modeId}/${journey.subtypeId}")).append("</type>\n")

        var openSegment: Int? = null
        forEachPage { points ->
            for (point in points) {
                if (openSegment != point.segmentOrdinal) {
                    if (openSegment != null) writer.append("    </trkseg>\n")
                    writer.append("    <trkseg>\n")
                    openSegment = point.segmentOrdinal
                }
                val lat = String.format(Locale.ROOT, "%.7f", point.latitudeDegrees)
                val lon = String.format(Locale.ROOT, "%.7f", point.longitudeDegrees)
                writer.append("      <trkpt lat=\"").append(lat).append("\" lon=\"").append(lon).append("\">\n")
                point.altitudeMeters?.takeIf { it.isFinite() }?.let { ele ->
                    writer.append("        <ele>").append(String.format(Locale.ROOT, "%.2f", ele)).append("</ele>\n")
                }
                writer.append("        <time>").append(Instant.ofEpochMilli(point.utcTimeMillis).toString()).append("</time>\n")
                val hasExtensions = point.speedMetersPerSecond != null || point.courseDegrees != null ||
                    point.horizontalAccuracyMeters != null || point.altitudeDatumId != null ||
                    point.boundary != null || point.sourceKind != null
                if (hasExtensions) {
                    writer.append("        <extensions>\n")
                    point.sourceKind?.let { src ->
                        writer.append("          <ma:location_source>").append(src.name.lowercase(Locale.ROOT)).append("</ma:location_source>\n")
                    }
                    point.speedMetersPerSecond?.takeIf { it.isFinite() }?.let { spd ->
                        writer.append("          <ma:speed_mps>").append(String.format(Locale.ROOT, "%.3f", spd)).append("</ma:speed_mps>\n")
                    }
                    point.speedSource?.let { src ->
                        writer.append("          <ma:speed_source>").append(src.name.lowercase(Locale.ROOT)).append("</ma:speed_source>\n")
                    }
                    point.courseDegrees?.takeIf { it.isFinite() }?.let { course ->
                        writer.append("          <ma:course_deg>").append(String.format(Locale.ROOT, "%.2f", course)).append("</ma:course_deg>\n")
                    }
                    point.horizontalAccuracyMeters?.takeIf { it.isFinite() }?.let { acc ->
                        writer.append("          <ma:horizontal_accuracy_m>").append(String.format(Locale.ROOT, "%.2f", acc)).append("</ma:horizontal_accuracy_m>\n")
                    }
                    point.altitudeDatumId?.let { datum ->
                        writer.append("          <ma:altitude_datum>").append(escapeXml(datum)).append("</ma:altitude_datum>\n")
                    }
                    point.boundary?.let { boundary ->
                        writer.append("          <ma:segment_boundary>").append(boundary.name.lowercase(Locale.ROOT)).append("</ma:segment_boundary>\n")
                    }
                    writer.append("        </extensions>\n")
                }
                writer.append("      </trkpt>\n")
            }
        }
        if (openSegment != null) writer.append("    </trkseg>\n")
        writer.append("  </trk>\n")
        writer.append("</gpx>\n")
    }

    fun writeCsv(
        writer: Writer,
        forEachPage: ((List<TrackPointEntity>) -> Unit) -> Unit,
    ) {
        writer.append(CSV_HEADER).append("\r\n")
        forEachPage { points ->
            for (point in points) {
                writer.append(point.sequence.toString()).append(',')
                writer.append(point.segmentOrdinal.toString()).append(',')
                writer.append(point.boundary?.name?.lowercase(Locale.ROOT).orEmpty()).append(',')
                writer.append(Instant.ofEpochMilli(point.utcTimeMillis).toString()).append(',')
                writer.append(point.elapsedRealtimeNanos.toString()).append(',')
                writer.append(String.format(Locale.ROOT, "%.7f", point.latitudeDegrees)).append(',')
                writer.append(String.format(Locale.ROOT, "%.7f", point.longitudeDegrees)).append(',')
                writer.append(formatOptional(point.horizontalAccuracyMeters, "%.2f")).append(',')
                writer.append(formatOptional(point.speedMetersPerSecond, "%.3f")).append(',')
                writer.append(point.speedSource?.name?.lowercase(Locale.ROOT).orEmpty()).append(',')
                writer.append(formatOptional(point.speedAccuracyMetersPerSecond, "%.3f")).append(',')
                writer.append(formatOptional(point.courseDegrees, "%.2f")).append(',')
                writer.append(formatOptional(point.altitudeMeters, "%.2f")).append(',')
                writer.append(escapeCsv(point.altitudeDatumId.orEmpty())).append(',')
                writer.append(point.sourceKind?.name?.lowercase(Locale.ROOT).orEmpty()).append("\r\n")
            }
        }
    }

    private fun formatOptional(value: Double?, pattern: String): String =
        value?.takeIf { it.isFinite() }?.let { String.format(Locale.ROOT, pattern, it) }.orEmpty()

    private fun escapeXml(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun escapeCsv(text: String): String =
        if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"${text.replace("\"", "\"\"")}\""
        } else {
            text
        }

    internal const val CSV_HEADER =
        "sequence,segment_ordinal,boundary_reason,utc_time_iso,elapsed_realtime_ns," +
            "latitude_wgs84_deg,longitude_wgs84_deg,horizontal_accuracy_m,speed_mps," +
            "speed_source,speed_accuracy_mps,course_deg,altitude_m,altitude_datum,location_source"
}
