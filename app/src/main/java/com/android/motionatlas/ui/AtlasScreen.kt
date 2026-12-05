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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.ATLAS_ROUTE_LIMIT
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.MapRoute
import com.android.motionatlas.map.RouteMap
import com.android.motionatlas.tracking.LiveRecording
import java.text.DateFormat
import java.util.Date

@Composable
internal fun AtlasScreen(live: LiveRecording, consent: MapConsent, onOpenJourney: (String) -> Unit) {
    var mode by rememberSaveable { mutableStateOf<TransportMode?>(null) }
    var period by rememberSaveable { mutableStateOf(JourneyPeriod.ALL) }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val result = observeHistory(live, mode to period) {
        val window = period.window(System.currentTimeMillis())
        live.recentRoutes(mode, window.sinceUtcMillis, window.untilUtcMillis)
    }

    val atlas = result?.getOrNull()
    val routes = atlas?.routes.orEmpty()
    val mapRoutes = remember(routes) { routes.map(JourneyRoute::mapRoute) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        JourneyFilters(mode, period, onMode = { mode = it }, onPeriod = { period = it })
        RouteMap(mapRoutes, consent, Modifier.weight(1f).fillMaxWidth(), onRouteClick = onOpenJourney)

        when {
            result == null -> AtlasMessage(R.string.atlas_loading_routes)
            result.isFailure -> AtlasMessage(R.string.journeys_load_failed)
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
                                if (journey.name != null) Text(journeyTransport(journey), style = MaterialTheme.typography.bodySmall)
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
private fun AtlasMessage(@StringRes message: Int) {
    Text(stringResource(message), style = MaterialTheme.typography.bodySmall)
}

internal fun JourneyRoute.mapRoute() = MapRoute(journey.id, routeColor(journey.modeId), points)
