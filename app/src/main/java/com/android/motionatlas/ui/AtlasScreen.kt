package com.android.motionatlas.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.android.motionatlas.R
import com.android.motionatlas.data.ATLAS_ROUTE_LIMIT
import com.android.motionatlas.data.AtlasRoutes
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.MapRoute
import com.android.motionatlas.map.RouteMap
import com.android.motionatlas.tracking.LiveRecording
import java.text.DateFormat
import java.time.Duration
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private enum class AtlasPeriod(@get:StringRes val label: Int, val days: Long? = null) {
    ALL(R.string.atlas_all_dates),
    WEEK(R.string.atlas_past_week, 7),
    MONTH(R.string.atlas_past_month, 30),
}

@Composable
internal fun AtlasScreen(live: LiveRecording, consent: MapConsent, onOpenJourney: (String) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var mode by rememberSaveable { mutableStateOf<TransportMode?>(null) }
    var period by rememberSaveable { mutableStateOf(AtlasPeriod.ALL) }
    var result by remember(live, mode, period) { mutableStateOf<Result<AtlasRoutes>?>(null) }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    LaunchedEffect(live, lifecycle, mode, period) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            live.state.map { it.occupied }.distinctUntilChanged().collectLatest {
                val now = System.currentTimeMillis()
                val since = period.days?.let { now - Duration.ofDays(it).toMillis() }
                result = try {
                    Result.success(live.recentRoutes(mode, since ?: Long.MIN_VALUE, if (since == null) Long.MAX_VALUE else now))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Result.failure(failure)
                }
            }
        }
    }

    val atlas = result?.getOrNull()
    val routes = atlas?.routes.orEmpty()
    val mapRoutes = remember(routes) { routes.map(JourneyRoute::mapRoute) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AtlasFilter(
                selected = mode?.label ?: R.string.atlas_all_modes,
                options = listOf(null to R.string.atlas_all_modes) + TransportMode.entries.map { it to it.label },
                onSelect = { mode = it },
            )
            AtlasFilter(period.label, AtlasPeriod.entries.map { it to it.label }) { period = it }
        }
        RouteMap(mapRoutes, consent, Modifier.weight(1f).fillMaxWidth(), onRouteClick = onOpenJourney)

        when {
            result == null -> AtlasMessage(R.string.atlas_loading_routes)
            result?.isFailure == true -> AtlasMessage(R.string.journeys_load_failed)
            routes.isEmpty() -> AtlasMessage(R.string.atlas_empty)
            else -> {
                if (atlas?.hasMore == true) {
                    Text(
                        pluralStringResource(R.plurals.atlas_route_limit, ATLAS_ROUTE_LIMIT, ATLAS_ROUTE_LIMIT),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (routes.any { it.simplified }) AtlasMessage(R.string.map_trace_simplified)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 148.dp)) {
                    items(routes, key = { it.journey.id }) { route ->
                        val journey = route.journey
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpenJourney(journey.id) }.padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).background(routeColor(journey.modeId), CircleShape))
                            Column {
                                Text(journeyTitle(journey), style = MaterialTheme.typography.titleSmall)
                                Text(dateFormat.format(Date(journey.startedAtUtcMillis)), style = MaterialTheme.typography.bodySmall)
                                if (journey.status == JourneyStatus.INTERRUPTED) AtlasMessage(R.string.recording_interrupted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> AtlasFilter(@StringRes selected: Int, options: List<Pair<T, Int>>, onSelect: (T) -> Unit) {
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

@Composable
private fun AtlasMessage(@StringRes message: Int) {
    Text(stringResource(message), style = MaterialTheme.typography.bodySmall)
}

internal fun JourneyRoute.mapRoute() = MapRoute(journey.id, routeColor(journey.modeId), points)

private fun routeColor(modeId: String): Color = when (modeId) {
    TransportMode.ROAD.id -> Color(0xFF16804B)
    TransportMode.RAIL.id -> Color(0xFF2868D5)
    TransportMode.AIR.id -> Color(0xFF8B4BCD)
    TransportMode.WATER.id -> Color(0xFFBC6B05)
    else -> Color(0xFF6C727F)
}
