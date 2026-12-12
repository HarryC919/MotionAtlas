package com.android.motionatlas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.data.PassportStamp
import com.android.motionatlas.data.StatisticsSnapshot
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.ui.theme.LocalDarkTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun distanceLeader(rows: List<JourneyModeTotals>): JourneyModeTotals? {
    val max = rows.mapNotNull { it.measuredDistanceMeters }.maxOrNull() ?: return null
    return rows.singleOrNull { max > 0 && it.measuredDistanceMeters == max }
}

@Composable
private fun modeName(id: String) = transportModeOf(id)?.let { stringResource(it.label) } ?: id

@Composable
internal fun Highlights(data: StatisticsSnapshot, unit: DistanceUnit) {
    val rows = data.totals
    val count = rows.sumOf { it.journeyCount }
    val most = rows.singleOrNull { it.journeyCount == rows.maxOf { row -> row.journeyCount } }
    val far = distanceLeader(rows)?.takeIf { rows.all { row -> row.measuredDistanceMeters != null } }
    val total = rows.sumOf { it.measuredDistanceMeters ?: 0.0 }
    val single = rows.singleOrNull()
    val text = when {
        rows.size > 1 && most != null && far != null && most != far -> stringResource(
            R.string.stats_split, modeName(most.modeId), journeyCount(most.journeyCount), modeName(far.modeId),
            statisticsDistance(far.measuredDistanceMeters, unit), distanceText(total, unit),
        )
        rows.size > 1 && most != null && far == most -> stringResource(
            R.string.stats_leader, modeName(most.modeId), most.journeyCount, journeyCount(count),
            statisticsDistance(most.measuredDistanceMeters, unit),
        )
        single != null && count > 1 && total > 0 && single.longestDistanceMeters != null -> stringResource(
            R.string.stats_single, modeName(single.modeId).lowercase(),
            distanceText(single.longestDistanceMeters, unit), distanceText(total, unit),
        )
        single != null && count == 1L && data.stamps.find { it.modeId == single.modeId }?.firstId == data.duration?.id ->
            stringResource(R.string.stats_first, modeName(single.modeId).lowercase())
        else -> return
    }
    val dark = LocalDarkTheme.current
    val names = rows.associate { modeName(it.modeId) to routeColor(it.modeId, dark) }
    Column {
        SectionHeader(stringResource(R.string.stats_highlights))
        Text(buildAnnotatedString {
            append(text)
            names.forEach { (name, color) ->
                val index = text.indexOf(name, ignoreCase = true)
                if (index >= 0) addStyle(SpanStyle(color, fontWeight = FontWeight.Bold), index, index + name.length)
            }
        }, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun Passport(stamps: List<PassportStamp>, filtered: Boolean, zone: ZoneId, open: (String) -> Unit) {
    var active by rememberSaveable { mutableStateOf<TransportMode?>(null) }
    val modes = TransportMode.entries
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader(stringResource(R.string.stats_passport))
        Text(
            listOfNotNull(
                stringResource(R.string.stats_stamp_count, modes.count { m -> stamps.any { it.modeId == m.id } }, modes.size),
                if (filtered) stringResource(R.string.stats_lifetime) else null,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 328.dp && LocalDensity.current.fontScale <= 1.1f) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                modes.chunked(columns).forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (mode in group) {
                            val earned = stamps.any { it.modeId == mode.id }
                            Stamp(mode, earned, Modifier.weight(1f)) { active = mode }
                        }
                    }
                }
            }
        }
    }
    active?.let { mode ->
        val stamp = stamps.find { it.modeId == mode.id }
        AlertDialog(
            onDismissRequest = { active = null },
            icon = { Icon(mode.icon(), null) },
            title = { Text(stringResource(mode.label)) },
            text = {
                if (stamp == null) {
                    Text(stringResource(R.string.stats_unlock, stringResource(mode.label)))
                } else {
                    val date = Instant.ofEpochMilli(stamp.firstStart).atZone(zone)
                    Column {
                        Text(stringResource(R.string.stats_stamp_date, date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))))
                        Text(journeyCount(stamp.count))
                    }
                }
            },
            confirmButton = {
                if (stamp != null) TextButton(onClick = { active = null; open(stamp.firstId) }) {
                    Text(stringResource(R.string.stats_open_first))
                }
            },
            dismissButton = { TextButton(onClick = { active = null }) { Text(stringResource(R.string.stats_close)) } },
        )
    }
}

@Composable
private fun Stamp(mode: TransportMode, earned: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = if (earned) routeColor(mode.id, LocalDarkTheme.current) else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.medium,
        color = tint.copy(alpha = if (earned) .09f else .04f), contentColor = tint,
    ) {
        Box {
            Canvas(Modifier.matchParentSize().padding(5.dp)) {
                val stroke = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
                drawRoundRect(tint.copy(alpha = .65f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()), style = stroke)
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(mode.icon(), null, Modifier.size(32.dp))
                Text(stringResource(mode.label), style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (earned) Icon(AppIcons.check, null, Modifier.size(13.dp))
                    else Canvas(Modifier.size(12.dp)) {
                        val u = size.width / 12
                        val stroke = Stroke(1.3f * u)
                        drawArc(tint, 180f, 180f, false, Offset(3*u, u), Size(6*u, 8*u), style = stroke)
                        drawRect(tint, Offset(2*u, 5*u), Size(8*u, 6*u), style = stroke)
                    }
                    Text(stringResource(if (earned) R.string.stats_earned else R.string.stats_locked), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
internal fun PersonalRecords(
    data: StatisticsSnapshot,
    filtered: Boolean,
    selectedMode: TransportMode?,
    unit: DistanceUnit,
    preferences: SpeedUnitPreferences,
    overrides: Map<String, SpeedUnit>,
    open: (String) -> Unit,
) {
    val empty = data.totals.isEmpty()
    Column {
        SectionHeader(stringResource(R.string.stats_records))
        if (filtered) Text(stringResource(R.string.stats_selection), style = MaterialTheme.typography.bodySmall)
        Surface(shape = MaterialTheme.shapes.large) {
            Column {
                Record(AppIcons.atlas, stringResource(R.string.statistics_longest), data.longest,
                    if (empty) distanceText(0.0, unit) else data.longest?.measuredDistanceMeters?.let { distanceText(it, unit) }, open)
                HorizontalDivider()
                val fastest = data.fastest
                val speed = if (empty) {
                    speedLabel(0.0, selectedMode?.let(::defaultSpeedUnit) ?: SpeedUnit.KMH)
                } else fastest?.maxSpeedMetersPerSecond?.let { value ->
                    val mode = transportModeOf(fastest.modeId)
                    speedLabel(value, mode?.let { preferences.unitFor(it, fastest.subtypeId, overrides) } ?: SpeedUnit.KMH)
                }
                Record(AppIcons.live, stringResource(R.string.recording_top_speed_label), fastest, speed, open)
                HorizontalDivider()
                Record(AppIcons.journeys, stringResource(R.string.stats_duration), data.duration,
                    if (empty) durationLabel(0) else data.duration?.let { durationLabel(it.recordedDurationNanos) }, open)
            }
        }
    }
}

@Composable
private fun Record(icon: ImageVector, title: String, row: JourneyEntity?, value: String?, open: (String) -> Unit) {
    val action = if (row != null && value != null) Modifier.clickable { open(row.id) } else Modifier
    Row(
        Modifier.fillMaxWidth().then(action).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (row != null) Text(modeName(row.modeId), color = routeColor(row.modeId, LocalDarkTheme.current),
                style = MaterialTheme.typography.bodySmall)
        }
        Text(value ?: stringResource(R.string.statistics_distance_unavailable), style = MaterialTheme.typography.titleSmall)
        if (row != null && value != null) Icon(AppIcons.chevronRight, null, Modifier.size(18.dp))
    }
}
