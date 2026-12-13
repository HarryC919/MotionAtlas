package com.android.motionatlas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.DayTotals
import com.android.motionatlas.tracking.LiveRecording
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.TimeZone

// Each day is a half-open interval in the same zone as the active history filter.
internal fun monthRanges(month: YearMonth, zone: ZoneId, window: JourneyWindow, today: LocalDate) = buildMap {
    fun midnight(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    for (number in 1..month.lengthOfMonth()) {
        val day = month.atDay(number)
        if (day > today) break
        val start = maxOf(midnight(day), window.sinceUtcMillis)
        val end = minOf(midnight(day.plusDays(1)), window.untilUtcMillis)
        if (start < end) put(day.toEpochDay(), start until end)
    }
}

internal data class CalendarMonthBounds(
    val today: LocalDate,
    val first: YearMonth,
    val last: YearMonth,
    val defaultMonth: YearMonth,
)

internal fun resolveCalendarMonthBounds(span: com.android.motionatlas.data.JourneySpan, nowUtcMillis: Long, zone: ZoneId): CalendarMonthBounds {
    fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = local(nowUtcMillis)
    val first = YearMonth.from(local(span.earliest ?: nowUtcMillis).coerceAtMost(today))
    val last = YearMonth.from(today)
    val defaultMonth = YearMonth.from(local(span.latest ?: nowUtcMillis)).coerceIn(first, last)
    return CalendarMonthBounds(today = today, first = first, last = last, defaultMonth = defaultMonth)
}

@Composable
internal fun TravelCalendar(
    live: LiveRecording,
    selection: StatisticsSelection,
    mode: String?,
    unit: DistanceUnit,
    open: (String) -> Unit,
    onMonthSnapshot: (YearMonth, Map<Long, DayTotals>?) -> Unit = { _, _ -> },
) {
    val zone = selection.zone
    val bounds = remember(selection.snapshot.span, selection.now, zone) {
        resolveCalendarMonthBounds(selection.snapshot.span, selection.now, zone)
    }
    val today = bounds.today
    val first = bounds.first
    val last = bounds.last
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val month = (shown?.let { YearMonth.parse(it) } ?: bounds.defaultMonth).coerceIn(first, last)
    val days = remember(month, zone, selection.window, today) { monthRanges(month, zone, selection.window, today) }
    val result = observeHistory(live, Triple(days, mode, retry)) { live.calendarDays(mode, days) }
    val counts = result?.getOrNull().orEmpty()
    LaunchedEffect(month, result) {
        onMonthSnapshot(month, result?.getOrNull())
    }
    val selected = chosen?.takeIf { it in days }
        ?: counts.filterValues { it.count > 0 }.keys.maxOrNull()
        ?: days.keys.maxOrNull()
    val totals = counts[selected]
    LaunchedEffect(result, selected) {
        if (result?.isSuccess == true && (totals == null || totals.count == 0L)) sheet = false
    }
    fun changeMonth(delta: Long) {
        shown = month.plusMonths(delta).toString()
        chosen = null
        sheet = false
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader(stringResource(R.string.stats_calendar), Modifier.fillMaxWidth())
        // Borrow at most 8 dp from each page margin before allowing horizontal scrolling.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gridWidth = calendarCellSize() * 7
            val panelWidth = gridWidth.coerceIn(maxWidth, maxWidth + 16.dp)
            Surface(Modifier.requiredWidth(panelWidth), shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { changeMonth(-1) }, enabled = month > first) {
                            Icon(AppIcons.chevronRight, stringResource(R.string.stats_prev_month), Modifier.rotate(180f))
                        }
                        Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy")), style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { changeMonth(1) }, enabled = month < last) {
                            Icon(AppIcons.chevronRight, stringResource(R.string.stats_next_month))
                        }
                    }
                    CalendarGrid(month, today, days.keys, counts, selected) {
                        shown = month.toString()
                        chosen = it
                    }
                    Text(stringResource(R.string.stats_legend), style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider(Modifier.padding(top = 10.dp))
                    when {
                        result == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        result.isFailure -> CalendarRetry { retry++ }
                        selected == null || totals == null -> Text(stringResource(R.string.stats_no_month), Modifier.padding(16.dp))
                        else -> {
                            val date = LocalDate.ofEpochDay(selected).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                            val populated = totals.count > 0
                            val action = if (populated) Modifier.clickable {
                                chosen = selected
                                shown = month.toString()
                                sheet = true
                            } else Modifier
                            Row(Modifier.fillMaxWidth().then(action).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(date, style = MaterialTheme.typography.titleSmall)
                                    Text(journeyCount(totals.count))
                                }
                                Text(statisticsDistance(if (populated) totals.distance else 0.0, unit))
                                if (populated) Icon(AppIcons.chevronRight, null)
                            }
                            if (sheet && populated) {
                                DaySheet(live, mode, days.getValue(selected), zone, date, totals.count, unit, open) { sheet = false }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun calendarCellSize() = (48 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp

@Composable
internal fun CalendarGrid(
    month: YearMonth,
    today: LocalDate,
    enabled: Set<Long>,
    totals: Map<Long, DayTotals>,
    selectedDay: Long?,
    choose: (Long) -> Unit,
) {
    val locale = Locale.getDefault()
    val start = WeekFields.of(locale).firstDayOfWeek
    val offset = (month.atDay(1).dayOfWeek.value - start.value + 7) % 7
    val colors = MaterialTheme.colorScheme
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
    val cell = calendarCellSize()
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Row {
            repeat(7) {
                Box(Modifier.width(cell), contentAlignment = Alignment.Center) {
                    Text(start.plus(it.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
            Row {
                repeat(7) { column ->
                    val number = week * 7 + column - offset + 1
                    if (number !in 1..month.lengthOfMonth()) {
                        Spacer(Modifier.size(cell))
                    } else {
                        val day = month.atDay(number)
                        val key = day.toEpochDay()
                        val active = key in enabled
                        val count = totals[key]?.count ?: 0L
                        val label = if (active) stringResource(R.string.stats_day_label, day.format(dateFormat), journeyCount(count))
                            else day.format(dateFormat)
                        val chosen = key == selectedDay
                        val ink = when {
                            !active -> colors.onSurface.copy(alpha = .38f)
                            chosen -> colors.onPrimary
                            else -> colors.onSurface
                        }
                        Box(Modifier.size(cell).clickable(enabled = active) { choose(key) }
                            .clearAndSetSemantics {
                                contentDescription = label
                                selected = chosen
                                role = Role.Button
                                if (active) onClick { choose(key); true } else disabled()
                            }, contentAlignment = Alignment.Center) {
                            val outline = if (day == today) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier
                            Column(
                                Modifier.size(cell - 2.dp).then(outline).padding(3.dp)
                                    .background(if (chosen) colors.primary else Color.Transparent, CircleShape),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(number.toString(), color = ink, style = MaterialTheme.typography.labelLarge)
                                val dots = count.coerceAtMost(3).toInt()
                                Canvas(Modifier.size(24.dp, 5.dp)) {
                                    repeat(dots) {
                                        drawCircle(if (chosen) ink else colors.primary, 1.7.dp.toPx(),
                                            Offset(center.x + (it - (dots - 1) / 2f) * 6.dp.toPx(), center.y))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarRetry(retry: () -> Unit) {
    Text(stringResource(R.string.statistics_load_failed))
    TextButton(onClick = retry) { Text(stringResource(R.string.history_retry)) }
}

private const val PAGE_SIZE = 20

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaySheet(
    live: LiveRecording,
    mode: String?,
    range: LongRange,
    zone: ZoneId,
    date: String,
    count: Long,
    unit: DistanceUnit,
    open: (String) -> Unit,
    dismiss: () -> Unit,
) {
    var page by rememberSaveable(range) { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    val offset = minOf(page, ((count - 1) / PAGE_SIZE).toInt()) * PAGE_SIZE
    val result = observeHistory(live, listOf(range, mode, offset, retry)) {
        live.calendarPage(mode, range, offset, PAGE_SIZE)
    }
    val context = LocalContext.current
    val time = remember(zone, context) {
        android.text.format.DateFormat.getTimeFormat(context).apply { timeZone = TimeZone.getTimeZone(zone) }
    }
    val state = rememberLazyListState()
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SectionHeader(date)
            if (count > PAGE_SIZE) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(enabled = offset > 0, onClick = { page = offset / PAGE_SIZE - 1; state.requestScrollToItem(0) }) {
                        Text(stringResource(R.string.stats_later))
                    }
                    TextButton(enabled = offset + PAGE_SIZE < count, onClick = { page++; state.requestScrollToItem(0) }) {
                        Text(stringResource(R.string.stats_earlier))
                    }
                }
            }
            when {
                result == null -> LinearProgressIndicator()
                result.isFailure -> CalendarRetry { retry++ }
                else -> LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(result.getOrThrow(), key = { it.id }) { journey ->
                        JourneyRow(journey, time, unit) { open(journey.id) }
                    }
                }
            }
        }
    }
}
