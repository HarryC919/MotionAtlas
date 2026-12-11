package com.android.motionatlas.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.ATLAS_ROUTE_LIMIT
import com.android.motionatlas.data.AtlasRoutes
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.MapCornerButton
import com.android.motionatlas.map.MapRoute
import com.android.motionatlas.map.RouteMap
import com.android.motionatlas.tracking.LiveRecording
import java.text.DateFormat
import java.util.Date
import com.android.motionatlas.ui.theme.LocalDarkTheme

@Composable
internal fun AtlasScreen(
    live: LiveRecording,
    consent: MapConsent,
    speedUnitPreferences: SpeedUnitPreferences,
    onOpenJourney: (String) -> Unit,
    fullscreen: Boolean = false,
    onFullscreenChanged: (Boolean) -> Unit = {},
) {
    val unitOverrides by speedUnitPreferences.units.collectAsState()
    var mode by rememberSaveable { mutableStateOf<TransportMode?>(null) }
    var period by rememberSaveable { mutableStateOf(JourneyPeriod.ALL) }
    var retry by remember { mutableIntStateOf(0) }
    val result = observeHistory(live, listOf(mode, period, retry)) {
        val window = period.window(System.currentTimeMillis())
        live.recentRoutes(mode, window.sinceUtcMillis, window.untilUtcMillis)
    }

    AtlasContent(
        result = result,
        consent = consent,
        onOpenJourney = onOpenJourney,
        mode = mode,
        period = period,
        onMode = { mode = it },
        onPeriod = { period = it },
        fullscreen = fullscreen,
        onFullscreenChanged = onFullscreenChanged,
        onRetry = { retry++ },
        distanceUnit = { journeyDistanceUnit(it, speedUnitPreferences, unitOverrides) },
    )
}

@Composable
internal fun AtlasContent(
    result: Result<AtlasRoutes>?,
    consent: MapConsent,
    onOpenJourney: (String) -> Unit,
    mode: TransportMode?,
    period: JourneyPeriod,
    onMode: (TransportMode?) -> Unit,
    onPeriod: (JourneyPeriod) -> Unit,
    modifier: Modifier = Modifier,
    fullscreen: Boolean = false,
    onFullscreenChanged: (Boolean) -> Unit = {},
    onRetry: () -> Unit = {},
    distanceUnit: (JourneyEntity) -> DistanceUnit = { DistanceUnit.KILOMETER },
) {
    val darkTheme = LocalDarkTheme.current
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val atlas = result?.getOrNull()
    val routes = atlas?.routes.orEmpty()
    val mapRoutes = remember(routes, darkTheme) { routes.map { it.mapRoute(darkTheme) } }

    val scrollState = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Tall screens keep the map fixed and scroll only the route list, so map drags never scroll the page.
        // Short or font-scaled screens scroll as a whole while the map keeps a usable height.
        // Keeping one AtlasMap call site across fullscreen toggles avoids recreating TextureMapView.
        val tall = maxHeight >= 560.dp
        val listMaxHeight = maxHeight * 0.32f
        val mapHeight = (maxHeight * 0.55f).coerceAtLeast(260.dp)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!fullscreen && !tall) Modifier.verticalScroll(scrollState) else Modifier)
                .then(if (fullscreen) Modifier else Modifier.padding(horizontal = 16.dp, vertical = 8.dp)),
            verticalArrangement = if (fullscreen) Arrangement.Top else Arrangement.spacedBy(8.dp),
        ) {
            if (!fullscreen) {
                JourneyFilters(mode, period, onMode = onMode, onPeriod = onPeriod)
                AtlasLegend(mode, darkTheme)
            }
            AtlasMap(
                routes = mapRoutes,
                consent = consent,
                onOpenJourney = onOpenJourney,
                fullscreen = fullscreen,
                onToggleFullscreen = { onFullscreenChanged(!fullscreen) },
                modifier = if (fullscreen || tall) {
                    Modifier.weight(1f).then(if (fullscreen) Modifier else Modifier.heightIn(min = 280.dp))
                } else {
                    Modifier.height(mapHeight)
                },
            )
            if (!fullscreen) {
                AtlasStatus(result, routes.isEmpty(), atlas?.hasMore == true, routes.any { it.simplified }, onRetry)
                if (tall) {
                    if (routes.isNotEmpty()) {
                        LazyColumn(
                            Modifier.fillMaxWidth().heightIn(max = listMaxHeight),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(routes, key = { it.journey.id }) { route ->
                                AtlasRouteRow(route.journey, dateFormat, distanceUnit(route.journey), darkTheme) { onOpenJourney(route.journey.id) }
                            }
                        }
                    }
                } else {
                    for (route in routes) {
                        AtlasRouteRow(route.journey, dateFormat, distanceUnit(route.journey), darkTheme) { onOpenJourney(route.journey.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AtlasMap(
    routes: List<MapRoute>,
    consent: MapConsent,
    onOpenJourney: (String) -> Unit,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier,
) {
    RouteMap(
        routes = routes,
        consent = consent,
        modifier = modifier.fillMaxWidth().testTag("atlas_map"),
        onRouteClick = onOpenJourney,
        fullscreen = fullscreen,
        resident = true,
        topEndAction = {
            MapCornerButton(
                icon = if (fullscreen) AppIcons.fullscreenExit else AppIcons.fullscreenEnter,
                contentDescription = stringResource(if (fullscreen) R.string.map_exit_fullscreen else R.string.map_enter_fullscreen),
                onClick = onToggleFullscreen,
                modifier = Modifier.testTag(if (fullscreen) "map_exit_fullscreen" else "atlas_map_fullscreen"),
            )
        },
    )
}

@Composable
private fun AtlasLegend(mode: TransportMode?, darkTheme: Boolean) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        for (item in TransportMode.entries.filter { mode == null || it == mode }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(item.icon(), contentDescription = null, modifier = Modifier.size(18.dp), tint = routeColor(item.id, darkTheme))
                Text(stringResource(item.label), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun AtlasStatus(
    result: Result<AtlasRoutes>?,
    empty: Boolean,
    hasMore: Boolean,
    simplified: Boolean,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().heightIn(min = 24.dp)) {
        when {
            result == null -> AtlasMessage(stringResource(R.string.atlas_loading_routes))
            result.isFailure -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.journeys_load_failed),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onRetry) { Text(stringResource(R.string.history_retry)) }
            }
            empty -> AtlasMessage(stringResource(R.string.atlas_empty))
            else -> {
                if (hasMore) AtlasMessage(pluralStringResource(R.plurals.atlas_route_limit, ATLAS_ROUTE_LIMIT, ATLAS_ROUTE_LIMIT))
                if (simplified) AtlasMessage(stringResource(R.string.map_trace_simplified))
            }
        }
    }
}

@Composable
private fun AtlasRouteRow(
    journey: JourneyEntity,
    dateFormat: DateFormat,
    distanceUnit: DistanceUnit,
    darkTheme: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val mode = transportModeOf(journey.modeId)
            Icon(
                mode?.icon() ?: AppIcons.journeys,
                contentDescription = mode?.let { stringResource(it.label) },
                tint = routeColor(journey.modeId, darkTheme),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(journeyShortTitle(journey), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    remember(journey.startedAtUtcMillis) { dateFormat.format(Date(journey.startedAtUtcMillis)) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                journeyPlaceSummary(journey.startPlace, journey.endPlace)?.let { places ->
                    PlaceSummaryRow(places, maxLines = 1)
                }
                if (journey.status == JourneyStatus.INTERRUPTED) {
                    StatusBadge(stringResource(R.string.recording_interrupted), StatusTone.WARNING)
                }
            }
            Text(
                measuredDistanceLabel(journey.measuredDistanceMeters, journey.observedDurationNanos, distanceUnit),
                style = MaterialTheme.typography.titleSmall,
            )
            Icon(AppIcons.chevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun AtlasMessage(message: String) {
    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun JourneyRoute.mapRoute(darkTheme: Boolean = false) =
    MapRoute(journey.id, routeColor(journey.modeId, darkTheme), points)
