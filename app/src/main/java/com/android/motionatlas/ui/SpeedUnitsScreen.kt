package com.android.motionatlas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.ui.theme.LocalDarkTheme

@Composable
internal fun SpeedUnitsScreen(preferences: SpeedUnitPreferences) {
    val unitOverrides by preferences.units.collectAsState()
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.speed_units_distance_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (mode in com.android.motionatlas.domain.TransportMode.entries) {
            val options = transportOptions.getValue(mode)
            val units = options.map { preferences.unitFor(mode, it.id, unitOverrides) }
            // A whole-mode control; it shows the shared unit, or "Mixed" when subtypes differ.
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(mode.icon(), contentDescription = null, tint = routeColor(mode.id, LocalDarkTheme.current))
                Text(
                    stringResource(mode.label),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                ResourceDropdown(
                    selected = units.distinct().singleOrNull()?.let { stringResource(R.string.speed_units_all, stringResource(it.shortLabel)) }
                        ?: stringResource(R.string.speed_units_mixed),
                    options = SpeedUnit.entries.map { it to it.fullLabel },
                    onSelect = { unit -> options.forEach { preferences.setUnit(mode, it.id, unit) } },
                    modifier = Modifier.width(UNIT_SELECTOR_WIDTH),
                    testTag = "unit_${mode.id}_all",
                )
            }
            for (option in options) {
                val unit = preferences.unitFor(mode, option.id, unitOverrides)
                Row(
                    Modifier.fillMaxWidth().padding(start = 36.dp, top = 2.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(option.label),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    ResourceDropdown(
                        selected = unit.shortLabel,
                        options = SpeedUnit.entries.map { it to it.fullLabel },
                        onSelect = { preferences.setUnit(mode, option.id, it) },
                        modifier = Modifier.width(UNIT_SELECTOR_WIDTH),
                        testTag = "unit_${mode.id}_${option.id}",
                    )
                }
            }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** Fixed so the subtype label keeps the remaining row width; fits "All: km/h" at large font scales. */
private val UNIT_SELECTOR_WIDTH = 156.dp
