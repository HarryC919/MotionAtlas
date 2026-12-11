package com.android.motionatlas.map

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.ui.AppIcons
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.android.motionatlas.BuildConfig
import com.android.motionatlas.R
import com.android.motionatlas.data.TrackCoordinate
import com.android.motionatlas.ui.theme.LocalDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

internal data class MapRoute(val id: String, val color: Color, val points: List<TrackCoordinate>)
internal data class LiveMapPosition(val latitude: Double, val longitude: Double, val accuracyMeters: Double? = null)
internal data class MapConsent(val enabled: Boolean, val setEnabled: (Boolean) -> Unit)
internal enum class BasemapStatus { LOADING, READY, UNAVAILABLE }
internal val LocalResidentMapPool = staticCompositionLocalOf<ResidentMapPool?> { null }

/**
 * Pre-warms the resident Live AMap view once on app startup when AMap consent is enabled and
 * another view (such as Live Gauge/Data) is initially shown, then pauses it as soon as it is ready.
 */
@Composable
internal fun ResidentLiveMapPrewarmer(
    consent: MapConsent,
    defaultZoom: Float,
    initialPosition: LiveMapPosition?,
    activeLiveMapVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val mapPool = LocalResidentMapPool.current ?: return
    val configured = BuildConfig.AMAP_CONFIGURED
    if (!configured || !consent.enabled || activeLiveMapVisible || mapPool.isLiveReady) return
    val context = LocalContext.current
    val online = networkAvailable(context)
    if (!online) return
    val darkTheme = LocalDarkTheme.current
    var failed by remember { mutableStateOf(false) }
    if (failed) return

    AmapLiveBasemap(
        trail = emptyList(),
        trailColor = MaterialTheme.colorScheme.primary,
        currentPosition = initialPosition,
        defaultZoom = defaultZoom,
        followUser = true,
        recenterRequest = 0,
        resetNorthRequest = 0,
        darkTheme = darkTheme,
        onUserPan = {},
        onBearingChanged = {},
        onStatus = { status -> if (status == BasemapStatus.UNAVAILABLE) failed = true },
        modifier = modifier.alpha(0f).clearAndSetSemantics {},
        residentPool = mapPool,
    )
}

internal fun mapTrace(event: String) {
    if (BuildConfig.DEBUG) Log.d("MotionAtlasMap", event)
}

/** Default AMap zoom level by transport mode (~200 m Road, ~500 m Rail/Water, ~5-10 km Air). */
internal fun defaultLiveMapZoom(mode: TransportMode): Float = when (mode) {
    TransportMode.ROAD -> 15.5f
    TransportMode.RAIL -> 14.5f
    TransportMode.WATER -> 14.5f
    TransportMode.AIR -> 11.0f
}

@Composable
internal fun MapCornerButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 4.dp,
        shadowElevation = 3.dp,
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
internal fun MapCompassButton(
    bearingDegrees: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val northColor = Color(0xFFE53935)
    val southColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val pivotColor = MaterialTheme.colorScheme.surface
    val description = stringResource(R.string.map_reset_north)
    Surface(
        modifier = modifier.testTag("map_compass"),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f),
        tonalElevation = 4.dp,
        shadowElevation = 3.dp,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(44.dp).semantics { contentDescription = description },
        ) {
            Canvas(Modifier.size(22.dp)) {
                rotate(degrees = -bearingDegrees) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val halfWidth = size.width * 0.2f
                    val northPath = Path().apply {
                        moveTo(cx, 1.dp.toPx())
                        lineTo(cx + halfWidth, cy)
                        lineTo(cx - halfWidth, cy)
                        close()
                    }
                    val southPath = Path().apply {
                        moveTo(cx, size.height - 1.dp.toPx())
                        lineTo(cx + halfWidth, cy)
                        lineTo(cx - halfWidth, cy)
                        close()
                    }
                    drawPath(northPath, color = northColor)
                    drawPath(southPath, color = southColor)
                    drawCircle(pivotColor, radius = 1.6.dp.toPx(), center = Offset(cx, cy))
                }
            }
        }
    }
}

@Composable
internal fun RouteMap(
    routes: List<MapRoute>,
    consent: MapConsent,
    modifier: Modifier = Modifier,
    onRouteClick: ((String) -> Unit)? = null,
    fullscreen: Boolean = false,
    resident: Boolean = false,
    topEndAction: (@Composable () -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val darkTheme = LocalDarkTheme.current
    val mapPool = if (resident) LocalResidentMapPool.current else null
    val configured = BuildConfig.AMAP_CONFIGURED
    val online = if (configured && consent.enabled) networkAvailable(context) else false
    var showConsent by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(online, attempt) {
        mutableStateOf(
            if (online && attempt == 0 && mapPool?.isAtlasReady == true) BasemapStatus.READY else BasemapStatus.LOADING,
        )
    }
    var bearing by remember { mutableFloatStateOf(0f) }
    var resetNorthRequest by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle, online, attempt, status) {
        if (online && status == BasemapStatus.LOADING) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                delay(15_000)
                mapTrace("Basemap load timed out")
                status = BasemapStatus.UNAVAILABLE
            }
        }
    }

    val shape = if (fullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp)
    val showFooter = !(fullscreen && configured && consent.enabled && online && status == BasemapStatus.READY)
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(shape)) {
            if (online && status != BasemapStatus.UNAVAILABLE) {
                key(attempt) {
                    AmapBasemap(
                        routes, onRouteClick,
                        darkTheme = darkTheme,
                        resetNorthRequest = resetNorthRequest,
                        onBearingChanged = { bearing = it },
                        onStatus = { if (status != BasemapStatus.UNAVAILABLE) status = it },
                        modifier = Modifier.fillMaxSize(),
                        residentPool = mapPool,
                        forceRecreate = attempt > 0,
                    )
                }
            }
            if (!online || status != BasemapStatus.READY) {
                RouteOnlyPreview(routes, Modifier.fillMaxSize())
            }
            overlay()
            val showCompass = online && status == BasemapStatus.READY
            if (topEndAction != null || showCompass) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .then(if (fullscreen) Modifier.statusBarsPadding().padding(12.dp) else Modifier.padding(10.dp)),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    topEndAction?.invoke()
                    if (showCompass) {
                        MapCompassButton(
                            bearingDegrees = bearing,
                            onClick = { resetNorthRequest++ },
                        )
                    }
                }
            }
        }
        if (showFooter) {
            Row(
                Modifier.fillMaxWidth().then(if (fullscreen) Modifier.navigationBarsPadding().padding(horizontal = 12.dp) else Modifier.padding(start = 4.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val label = when {
                    !configured -> R.string.map_no_configuration
                    !consent.enabled -> R.string.map_route_only
                    !online -> R.string.map_offline
                    status == BasemapStatus.READY -> R.string.map_amap_ready
                    status == BasemapStatus.UNAVAILABLE -> R.string.map_unavailable
                    else -> R.string.map_loading
                }
                Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                if (configured && !consent.enabled) {
                    TextButton(onClick = { showConsent = true }) { Text(stringResource(R.string.map_enable)) }
                }
                // Turning AMap off lives in Settings, away from map gestures where it was easy to hit by accident.
                if (configured && consent.enabled && online && status == BasemapStatus.UNAVAILABLE) {
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.map_retry)) }
                }
            }
        }
    }
    if (showConsent && configured) {
        AmapConsentDialog(
            onAccept = {
                showConsent = false
                consent.setEnabled(true)
            },
            onDismiss = { showConsent = false },
        )
    }
}

/** Explains what the AMap SDK can learn before the user opts in. Shared by maps and Settings. */
@Composable
internal fun AmapConsentDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.map_privacy_title)) },
        text = {
            Column {
                Text(stringResource(R.string.map_privacy_summary))
                TextButton(onClick = { uriHandler.openUri("https://lbs.amap.com/pages/privacy/") }) {
                    Text(stringResource(R.string.map_privacy_link))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept) { Text(stringResource(R.string.map_privacy_accept)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.map_privacy_decline)) }
        },
    )
}

@Composable
private fun networkAvailable(context: Context): Boolean {
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) } ?: return false
    fun NetworkCapabilities.isOnline(): Boolean =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    fun hasNetwork(): Boolean = manager.activeNetwork?.let(manager::getNetworkCapabilities)?.isOnline() == true

    val online by produceState(hasNetwork(), manager) {
        callbackFlow {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) { trySend(false) }
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    trySend(capabilities.isOnline())
                }
            }
            manager.registerDefaultNetworkCallback(callback)
            trySend(hasNetwork())
            awaitClose { manager.unregisterNetworkCallback(callback) }
        }.conflate().collect { value = it }
    }
    return online
}

private data class RoutePreview(
    val paths: List<Pair<Color, List<RouteCoordinate>>>,
    val projection: RouteProjection?,
)

@Composable
private fun RouteOnlyPreview(routes: List<MapRoute>, modifier: Modifier) {
    val preview by produceState<RoutePreview?>(null, routes) {
        value = withContext(Dispatchers.Default) {
            val paths = routes.flatMap { route -> routePaths(route.points).map { route.color to it } }
            RoutePreview(paths, RouteProjection.fit(paths.map { it.second }))
        }
    }
    val description = stringResource(R.string.map_trace_description)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val background = MaterialTheme.colorScheme.surfaceContainer
    Canvas(modifier.background(background).semantics { contentDescription = description }) {
        val grid = 32.dp.toPx()
        for (column in 1..(size.width / grid).toInt()) {
            val x = column * grid
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height))
        }
        for (row in 1..(size.height / grid).toInt()) {
            val y = row * grid
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y))
        }
        val geometry = preview ?: return@Canvas
        val projection = geometry.projection ?: return@Canvas
        val inset = 20.dp.toPx()
        val scale = minOf(
            (size.width - 2 * inset).coerceAtLeast(0f) / projection.width.coerceAtLeast(0.000001),
            (size.height - 2 * inset).coerceAtLeast(0f) / projection.height.coerceAtLeast(0.000001),
        )
        val left = (size.width - projection.width * scale) / 2
        val top = (size.height - projection.height * scale) / 2
        val stroke = 3.dp.toPx()
        for ((color, path) in geometry.paths) {
            val offsets = path.map { Offset((left + projection.x(it) * scale).toFloat(), (top + projection.y(it) * scale).toFloat()) }
            if (offsets.all { it == offsets.first() }) {
                drawCircle(color, radius = stroke * 1.4f, center = offsets.first())
            } else {
                for (index in 1 until offsets.size) {
                    drawLine(color, offsets[index - 1], offsets[index], strokeWidth = stroke, cap = StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
internal fun LiveRouteMap(
    trail: List<TrackCoordinate>,
    trailColor: Color,
    currentPosition: LiveMapPosition?,
    consent: MapConsent,
    modifier: Modifier = Modifier,
    defaultZoom: Float = 15.5f,
    fullscreen: Boolean = false,
    topEndAction: (@Composable () -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val darkTheme = LocalDarkTheme.current
    val mapPool = LocalResidentMapPool.current
    val configured = BuildConfig.AMAP_CONFIGURED
    val online = if (configured && consent.enabled) networkAvailable(context) else false
    var showConsent by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(online, attempt) {
        mutableStateOf(
            if (online && attempt == 0 && mapPool?.isLiveReady == true) BasemapStatus.READY else BasemapStatus.LOADING,
        )
    }
    var followUser by rememberSaveable { mutableStateOf(true) }
    var recenterRequest by remember { mutableIntStateOf(0) }
    var bearing by remember { mutableFloatStateOf(0f) }
    var resetNorthRequest by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle, online, attempt, status) {
        if (online && status == BasemapStatus.LOADING) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                delay(15_000)
                mapTrace("Live basemap load timed out")
                status = BasemapStatus.UNAVAILABLE
            }
        }
    }

    val shape = if (fullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp)
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(shape)) {
            if (online && status != BasemapStatus.UNAVAILABLE) {
                key(attempt) {
                    AmapLiveBasemap(
                        trail = trail,
                        trailColor = trailColor,
                        currentPosition = currentPosition,
                        defaultZoom = defaultZoom,
                        followUser = followUser,
                        recenterRequest = recenterRequest,
                        resetNorthRequest = resetNorthRequest,
                        darkTheme = darkTheme,
                        onUserPan = { followUser = false },
                        onBearingChanged = { bearing = it },
                        onStatus = { if (status != BasemapStatus.UNAVAILABLE) status = it },
                        modifier = Modifier.fillMaxSize(),
                        residentPool = mapPool,
                        forceRecreate = attempt > 0,
                    )
                }
            }
            if (!online || status != BasemapStatus.READY) {
                LiveRouteOnlyPreview(trail, trailColor, currentPosition, Modifier.fillMaxSize())
            }
            overlay()
            val showCompass = online && status == BasemapStatus.READY
            if (topEndAction != null || showCompass) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .then(if (fullscreen) Modifier.statusBarsPadding().padding(12.dp) else Modifier.padding(10.dp)),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    topEndAction?.invoke()
                    if (showCompass) {
                        MapCompassButton(
                            bearingDegrees = bearing,
                            onClick = { resetNorthRequest++ },
                        )
                    }
                }
            }
            if (online && status == BasemapStatus.READY && currentPosition != null) {
                val recenterModifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(if (fullscreen) Modifier.navigationBarsPadding() else Modifier)
                    .padding(12.dp)
                    .testTag("live_map_recenter")
                Surface(
                    modifier = recenterModifier,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    contentColor = if (followUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    tonalElevation = 4.dp,
                    shadowElevation = 3.dp,
                ) {
                    IconButton(
                        onClick = {
                            followUser = true
                            recenterRequest++
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(AppIcons.myLocation, contentDescription = stringResource(R.string.map_recenter))
                    }
                }
            }
        }
        val showFooter = !(configured && consent.enabled && online && status == BasemapStatus.READY)
        if (showFooter) {
            Row(
                Modifier.fillMaxWidth().then(if (fullscreen) Modifier.navigationBarsPadding().padding(horizontal = 12.dp) else Modifier.padding(start = 4.dp, top = 2.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val label = when {
                    !configured -> R.string.map_no_configuration
                    !consent.enabled -> R.string.map_route_only
                    !online -> R.string.map_offline
                    status == BasemapStatus.UNAVAILABLE -> R.string.map_unavailable
                    else -> R.string.map_loading
                }
                Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                if (configured && !consent.enabled) {
                    TextButton(onClick = { showConsent = true }) { Text(stringResource(R.string.map_enable)) }
                }
                if (configured && consent.enabled && online && status == BasemapStatus.UNAVAILABLE) {
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.map_retry)) }
                }
            }
        }
    }
    if (showConsent && configured) {
        AmapConsentDialog(
            onAccept = {
                showConsent = false
                consent.setEnabled(true)
            },
            onDismiss = { showConsent = false },
        )
    }
}

private data class LiveRoutePreviewGeometry(
    val paths: List<List<RouteCoordinate>>,
    val current: RouteCoordinate?,
    val projection: RouteProjection?,
)

@Composable
private fun LiveRouteOnlyPreview(
    trail: List<TrackCoordinate>,
    trailColor: Color,
    currentPosition: LiveMapPosition?,
    modifier: Modifier,
) {
    val geometry by produceState<LiveRoutePreviewGeometry?>(null, trail, currentPosition) {
        value = withContext(Dispatchers.Default) {
            val paths = routePaths(trail)
            val current = currentPosition?.let { RouteCoordinate(it.latitude, it.longitude) }
            val fitPaths = buildList {
                addAll(paths)
                if (current != null) add(listOf(current))
            }
            LiveRoutePreviewGeometry(paths, current, RouteProjection.fit(fitPaths))
        }
    }
    val description = stringResource(R.string.map_live_trace_description)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val background = MaterialTheme.colorScheme.surfaceContainer
    val puckColor = MaterialTheme.colorScheme.primary
    val puckBorder = MaterialTheme.colorScheme.surface
    Canvas(modifier.background(background).semantics { contentDescription = description }) {
        val grid = 32.dp.toPx()
        for (column in 1..(size.width / grid).toInt()) {
            val x = column * grid
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height))
        }
        for (row in 1..(size.height / grid).toInt()) {
            val y = row * grid
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y))
        }
        val state = geometry ?: return@Canvas
        val projection = state.projection ?: return@Canvas
        val inset = 24.dp.toPx()
        val topInset = 64.dp.toPx().coerceAtMost(size.height * 0.25f)
        val availableWidth = (size.width - 2 * inset).coerceAtLeast(1f)
        val availableHeight = (size.height - topInset - inset).coerceAtLeast(1f)
        val isSinglePoint = projection.width < 1e-7 && projection.height < 1e-7
        val scale = if (isSinglePoint) {
            0.0
        } else {
            minOf(
                availableWidth / projection.width.coerceAtLeast(1e-6),
                availableHeight / projection.height.coerceAtLeast(1e-6),
            )
        }
        val left = inset + (availableWidth - projection.width * scale) / 2.0
        val top = topInset + (availableHeight - projection.height * scale) / 2.0
        fun toOffset(point: RouteCoordinate): Offset = if (isSinglePoint) {
            Offset(size.width / 2f, topInset + availableHeight / 2f)
        } else {
            Offset((left + projection.x(point) * scale).toFloat(), (top + projection.y(point) * scale).toFloat())
        }
        val stroke = 3.5.dp.toPx()
        for (path in state.paths) {
            val offsets = path.map(::toOffset)
            if (offsets.all { it == offsets.first() }) {
                drawCircle(trailColor, radius = stroke * 1.3f, center = offsets.first())
            } else {
                for (index in 1 until offsets.size) {
                    drawLine(trailColor, offsets[index - 1], offsets[index], strokeWidth = stroke, cap = StrokeCap.Round)
                }
            }
        }
        state.current?.let { current ->
            val center = toOffset(current)
            drawCircle(puckColor.copy(alpha = 0.2f), radius = 16.dp.toPx(), center = center)
            drawCircle(puckBorder, radius = 8.dp.toPx(), center = center)
            drawCircle(puckColor, radius = 5.5.dp.toPx(), center = center)
        }
    }
}
