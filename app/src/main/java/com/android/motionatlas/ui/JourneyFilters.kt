package com.android.motionatlas.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.domain.TransportMode
import java.time.Duration

internal data class JourneyWindow(val sinceUtcMillis: Long, val untilUtcMillis: Long)

internal enum class JourneyPeriod(@get:StringRes val label: Int, private val days: Long? = null) {
    ALL(R.string.atlas_all_dates),
    WEEK(R.string.atlas_past_week, 7),
    MONTH(R.string.atlas_past_month, 30);

    fun window(nowUtcMillis: Long): JourneyWindow = if (days == null) {
        JourneyWindow(Long.MIN_VALUE, Long.MAX_VALUE)
    } else {
        JourneyWindow(nowUtcMillis - Duration.ofDays(days).toMillis(), nowUtcMillis)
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
        Filter(
            selected = mode?.label ?: R.string.atlas_all_modes,
            options = listOf(null to R.string.atlas_all_modes) + TransportMode.entries.map { it to it.label },
            onSelect = onMode,
        )
        Filter(period.label, JourneyPeriod.entries.map { it to it.label }, onPeriod)
    }
}

@Composable
private fun <T> Filter(@StringRes selected: Int, options: List<Pair<T, Int>>, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text(stringResource(selected)) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            for ((value, label) in options) {
                DropdownMenuItem(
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
