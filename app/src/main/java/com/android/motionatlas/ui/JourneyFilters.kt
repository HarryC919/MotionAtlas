package com.android.motionatlas.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.domain.TransportMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

internal data class JourneyWindow(val sinceUtcMillis: Long, val untilUtcMillis: Long)

internal enum class JourneyPeriod(@get:StringRes val label: Int) {
    ALL(R.string.atlas_all_dates),
    WEEK(R.string.atlas_past_week),
    MONTH(R.string.atlas_past_month),
    YEAR(R.string.atlas_this_year);

    fun window(nowUtcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): JourneyWindow = when (this) {
        ALL -> JourneyWindow(Long.MIN_VALUE, Long.MAX_VALUE)
        WEEK -> JourneyWindow(nowUtcMillis - Duration.ofDays(7).toMillis(), nowUtcMillis)
        MONTH -> JourneyWindow(nowUtcMillis - Duration.ofDays(30).toMillis(), nowUtcMillis)
        // Calendar year in the user's time zone, so "This year" starts on 1 January.
        YEAR -> {
            val start = Instant.ofEpochMilli(nowUtcMillis).atZone(zone).toLocalDate().withDayOfYear(1).atStartOfDay(zone)
            JourneyWindow(start.toInstant().toEpochMilli(), nowUtcMillis)
        }
    }
}

@Composable
internal fun JourneyFilters(
    mode: TransportMode?,
    period: JourneyPeriod,
    onMode: (TransportMode?) -> Unit,
    onPeriod: (JourneyPeriod) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ResourceDropdown(
            selected = mode?.label ?: R.string.atlas_all_modes,
            options = listOf(null to R.string.atlas_all_modes) + TransportMode.entries.map { it to it.label },
            onSelect = onMode,
            modifier = Modifier.weight(1f),
            testTag = "filter_mode",
            optionTag = { "filter_mode_${it?.id ?: "all"}" },
        )
        ResourceDropdown(
            selected = period.label,
            options = JourneyPeriod.entries.map { it to it.label },
            onSelect = onPeriod,
            modifier = Modifier.weight(1f),
            testTag = "filter_period",
            optionTag = { "filter_period_${it.name.lowercase()}" },
        )
    }
}

@Composable
internal fun <T> ResourceDropdown(
    @StringRes selected: Int,
    options: List<Pair<T, Int>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null,
    optionTag: ((T) -> String)? = null,
) = ResourceDropdown(stringResource(selected), options, onSelect, modifier, enabled, testTag, optionTag)

/** An outlined dropdown field: the current choice, a caret, and a menu of resource-backed options. */
@Composable
internal fun <T> ResourceDropdown(
    selected: String,
    options: List<Pair<T, Int>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null,
    optionTag: ((T) -> String)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            contentPadding = PaddingValues(start = 12.dp, end = 8.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (testTag == null) Modifier else Modifier.testTag(testTag)),
        ) {
            Text(selected, modifier = Modifier.weight(1f), maxLines = 2)
            Icon(AppIcons.dropdown, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }) {
            for ((value, label) in options) {
                DropdownMenuItem(
                    modifier = Modifier.then(optionTag?.let { Modifier.testTag(it(value)) } ?: Modifier),
                    text = { Text(stringResource(label)) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}
