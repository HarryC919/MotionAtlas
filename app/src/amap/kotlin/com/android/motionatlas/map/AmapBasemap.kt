package com.android.motionatlas.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.AMapOptions
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.CoordinateConverter
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptor
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.CameraPosition
import com.amap.api.maps.model.Circle
import com.amap.api.maps.model.CircleOptions
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.Polyline
import com.amap.api.maps.model.PolylineOptions
import com.amap.apis.utils.core.api.AMapUtilCoreApi
import com.android.motionatlas.data.TrackCoordinate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Holds Activity-scoped resident AMap [TextureMapView] sessions so switching Live views or tabs
 * pauses rendering without destroying or reloading map tiles and camera state.
 */
internal class ResidentMapPool : AutoCloseable {
    private var liveSession: AmapLiveSession? = null
    private var atlasSession: AmapSession? = null
    private var liveReadyState = mutableStateOf(false)
    private var atlasReadyState = mutableStateOf(false)

    val isLiveReady: Boolean get() = liveReadyState.value
    val isAtlasReady: Boolean get() = atlasReadyState.value

    internal fun acquireLive(
        context: Context,
        darkTheme: Boolean,
        defaultZoom: Float,
        forceRecreate: Boolean,
        ready: () -> Unit,
        unavailable: () -> Unit,
        onUserPan: () -> Unit,
        onBearingChanged: (Float) -> Unit,
    ): AmapLiveSession? {
        if (forceRecreate) resetLive()
        val existing = liveSession?.takeIf { !it.isClosed }
        if (existing != null) {
            existing.updateCallbacks(
                ready = {
                    liveReadyState.value = true
                    ready()
                },
                unavailable = {
                    liveReadyState.value = false
                    unavailable()
                },
                onUserPan = onUserPan,
                onBearingChanged = onBearingChanged,
            )
            (existing.view.parent as? ViewGroup)?.removeView(existing.view)
            if (existing.isReady) {
                liveReadyState.value = true
                ready()
            }
            return existing
        }
        val opened = mapCall({
            liveReadyState.value = false
            unavailable()
        }) {
            check(Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" })
            AmapLiveSession.open(
                context,
                darkTheme = darkTheme,
                defaultZoom = defaultZoom,
                ready = {
                    liveReadyState.value = true
                    ready()
                },
                unavailable = {
                    liveReadyState.value = false
                    unavailable()
                },
                onUserPan = onUserPan,
                onBearingChanged = onBearingChanged,
            )
        }
        liveSession = opened
        return opened
    }

    internal fun acquireAtlas(
        context: Context,
        darkTheme: Boolean,
        forceRecreate: Boolean,
        ready: () -> Unit,
        unavailable: () -> Unit,
        onRouteClick: (String) -> Unit,
        onBearingChanged: (Float) -> Unit,
    ): AmapSession? {
        if (forceRecreate) resetAtlas()
        val existing = atlasSession?.takeIf { !it.isClosed }
        if (existing != null) {
            existing.updateCallbacks(
                ready = {
                    atlasReadyState.value = true
                    ready()
                },
                unavailable = {
                    atlasReadyState.value = false
                    unavailable()
                },
                onRouteClick = onRouteClick,
                onBearingChanged = onBearingChanged,
            )
            (existing.view.parent as? ViewGroup)?.removeView(existing.view)
            if (existing.isReady) {
                atlasReadyState.value = true
                ready()
            }
            return existing
        }
        val opened = mapCall({
            atlasReadyState.value = false
            unavailable()
        }) {
            check(Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" })
            AmapSession.open(
                context,
                darkTheme = darkTheme,
                ready = {
                    atlasReadyState.value = true
                    ready()
                },
                unavailable = {
                    atlasReadyState.value = false
                    unavailable()
                },
                onRouteClick = onRouteClick,
                onBearingChanged = onBearingChanged,
            )
        }
        atlasSession = opened
        return opened
    }

    fun resetLive() {
        liveReadyState.value = false
        liveSession?.close()
        liveSession = null
    }

    fun resetAtlas() {
        atlasReadyState.value = false
        atlasSession?.close()
        atlasSession = null
    }

    override fun close() {
        resetLive()
        resetAtlas()
    }
}

@Composable
internal fun AmapBasemap(
    routes: List<MapRoute>,
    onRouteClick: ((String) -> Unit)?,
    darkTheme: Boolean,
    resetNorthRequest: Int = 0,
    onBearingChanged: (Float) -> Unit = {},
    onStatus: (BasemapStatus) -> Unit,
    modifier: Modifier,
    residentPool: ResidentMapPool? = null,
    forceRecreate: Boolean = false,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val report by rememberUpdatedState(onStatus)
    val selectRoute by rememberUpdatedState(onRouteClick)
    val reportBearing by rememberUpdatedState(onBearingChanged)
    var session by remember { mutableStateOf<AmapSession?>(null) }

    AndroidView(
        factory = { context ->
            val opened = if (residentPool != null) {
                residentPool.acquireAtlas(
                    context = context,
                    darkTheme = darkTheme,
                    forceRecreate = forceRecreate,
                    ready = { report(BasemapStatus.READY) },
                    unavailable = { report(BasemapStatus.UNAVAILABLE) },
                    onRouteClick = { selectRoute?.invoke(it) },
                    onBearingChanged = { reportBearing(it) },
                )
            } else {
                mapCall({ report(BasemapStatus.UNAVAILABLE) }) {
                    check(Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" })
                    AmapSession.open(
                        context,
                        darkTheme = darkTheme,
                        ready = { report(BasemapStatus.READY) },
                        unavailable = { report(BasemapStatus.UNAVAILABLE) },
                        onRouteClick = { selectRoute?.invoke(it) },
                        onBearingChanged = { reportBearing(it) },
                    )
                }
            }
            session = opened
            opened?.view ?: View(context)
        },
        modifier = modifier,
        onRelease = {
            if (residentPool != null) {
                session?.pause()
            } else {
                session?.close()
            }
        },
    )

    val open = session ?: return
    DisposableEffect(lifecycle, open) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> open.resume()
                Lifecycle.Event.ON_PAUSE -> open.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            open.pause()
        }
    }
    LaunchedEffect(open, darkTheme) {
        open.setDarkTheme(darkTheme)
    }
    LaunchedEffect(open, resetNorthRequest) {
        if (resetNorthRequest > 0) open.resetNorth()
    }
    LaunchedEffect(open, routes) {
        val geometry = withContext(Dispatchers.Default) {
            mapCall({}) { toAmapRoutes(open.view.context.applicationContext, routes) }
        }
        if (geometry == null) report(BasemapStatus.UNAVAILABLE) else open.drawRoutes(geometry)
    }
}

internal fun revokeAmapConsent(context: Context) {
    mapCall({}) { MapsInitializer.updatePrivacyAgree(context.applicationContext, false) }
}

@Composable
internal fun AmapLiveBasemap(
    trail: List<TrackCoordinate>,
    trailColor: Color,
    currentPosition: LiveMapPosition?,
    defaultZoom: Float,
    followUser: Boolean,
    recenterRequest: Int,
    resetNorthRequest: Int,
    darkTheme: Boolean,
    onUserPan: () -> Unit,
    onBearingChanged: (Float) -> Unit,
    onStatus: (BasemapStatus) -> Unit,
    modifier: Modifier,
    residentPool: ResidentMapPool? = null,
    forceRecreate: Boolean = false,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val report by rememberUpdatedState(onStatus)
    val userPan by rememberUpdatedState(onUserPan)
    val reportBearing by rememberUpdatedState(onBearingChanged)
    var session by remember { mutableStateOf<AmapLiveSession?>(null) }

    AndroidView(
        factory = { context ->
            val opened = if (residentPool != null) {
                residentPool.acquireLive(
                    context = context,
                    darkTheme = darkTheme,
                    defaultZoom = defaultZoom,
                    forceRecreate = forceRecreate,
                    ready = { report(BasemapStatus.READY) },
                    unavailable = { report(BasemapStatus.UNAVAILABLE) },
                    onUserPan = { userPan() },
                    onBearingChanged = { reportBearing(it) },
                )
            } else {
                mapCall({ report(BasemapStatus.UNAVAILABLE) }) {
                    check(Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" })
                    AmapLiveSession.open(
                        context,
                        darkTheme = darkTheme,
                        defaultZoom = defaultZoom,
                        ready = { report(BasemapStatus.READY) },
                        unavailable = { report(BasemapStatus.UNAVAILABLE) },
                        onUserPan = { userPan() },
                        onBearingChanged = { reportBearing(it) },
                    )
                }
            }
            session = opened
            opened?.view ?: View(context)
        },
        modifier = modifier,
        onRelease = {
            if (residentPool != null) {
                session?.pause()
            } else {
                session?.close()
            }
        },
    )

    val open = session ?: return
    DisposableEffect(lifecycle, open) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> open.resume()
                Lifecycle.Event.ON_PAUSE -> open.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            open.pause()
        }
    }
    LaunchedEffect(open, darkTheme) {
        open.setDarkTheme(darkTheme)
    }
    LaunchedEffect(open, defaultZoom) {
        open.setDefaultZoom(defaultZoom)
    }
    LaunchedEffect(open, resetNorthRequest) {
        if (resetNorthRequest > 0) open.resetNorth()
    }
    LaunchedEffect(open, trail, trailColor) {
        val paths = withContext(Dispatchers.Default) {
            mapCall({}) { toAmapLiveTrail(open.view.context.applicationContext, trail) }
        }
        if (paths == null) report(BasemapStatus.UNAVAILABLE) else open.updateTrail(paths, trailColor.toArgb())
    }
    LaunchedEffect(open, currentPosition, followUser, recenterRequest) {
        val converted = withContext(Dispatchers.Default) {
            if (currentPosition == null) {
                null
            } else {
                mapCall({}) { toAmapLivePosition(open.view.context.applicationContext, currentPosition) }
            }
        }
        open.updatePosition(converted, followUser = followUser, recenterRequest = recenterRequest)
    }
}

internal data class AmapLivePosition(val latLng: LatLng, val accuracyMeters: Double?)

private fun toAmapLiveTrail(context: Context, points: List<TrackCoordinate>): List<List<LatLng>> {
    if (points.isEmpty()) return emptyList()
    val converter = CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS)
    return routePaths(points) { point ->
        if (CoordinateConverter.isAMapDataAvailable(point.latitude, point.longitude)) {
            val converted = converter.coord(LatLng(point.latitude, point.longitude)).convert()
            if (converted == null) point else RouteCoordinate(converted.latitude, converted.longitude)
        } else {
            point
        }
    }.map { path -> path.map { LatLng(it.latitude, it.longitude, false) } }
}

private fun toAmapLivePosition(context: Context, position: LiveMapPosition): AmapLivePosition {
    val latLng = if (CoordinateConverter.isAMapDataAvailable(position.latitude, position.longitude)) {
        val converter = CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS)
        converter.coord(LatLng(position.latitude, position.longitude)).convert()
            ?: LatLng(position.latitude, position.longitude, false)
    } else {
        LatLng(position.latitude, position.longitude, false)
    }
    return AmapLivePosition(latLng, position.accuracyMeters)
}

private const val LIVE_PUCK_COLOR = 0xFF1A73E8.toInt()
private const val LIVE_PUCK_HALO_FILL = 0x261A73E8
private const val LIVE_PUCK_HALO_STROKE = 0x661A73E8

internal class AmapLiveSession private constructor(
    val view: TextureMapView,
    private val map: AMap,
    private var defaultZoom: Float,
    ready: () -> Unit,
    unavailable: () -> Unit,
    onUserPan: () -> Unit,
    onBearingChanged: (Float) -> Unit,
) {
    private var readyCallback: () -> Unit = ready
    private var unavailableCallback: () -> Unit = unavailable
    private var onUserPanCallback: () -> Unit = onUserPan
    private var onBearingChangedCallback: (Float) -> Unit = onBearingChanged
    private val trailPolylines = mutableListOf<Polyline>()
    private val trailMarkers = mutableListOf<Marker>()
    private val fixIcons = mutableMapOf<Int, BitmapDescriptor>()
    private var puckIcon: BitmapDescriptor? = null
    private var positionMarker: Marker? = null
    private var accuracyCircle: Circle? = null
    private var running = false
    private var closed = false
    private var engineReady = false
    private var tileLoaded = false
    private var reportedReady = false
    private var firstTileFailureAt: Long? = null
    private var renderChecks = 0
    private var trailPaths: List<List<LatLng>> = emptyList()
    private var trailColor: Int = LIVE_PUCK_COLOR
    private var latestPosition: AmapLivePosition? = null
    private var follow = true
    private var hasCenteredOnUser = false
    private var lastRecenterRequest = 0
    private val checkRenderedMap = Runnable { confirmRenderedMap() }

    val isClosed: Boolean get() = closed
    val isReady: Boolean get() = reportedReady

    fun updateCallbacks(
        ready: () -> Unit,
        unavailable: () -> Unit,
        onUserPan: () -> Unit,
        onBearingChanged: (Float) -> Unit,
    ) {
        readyCallback = ready
        unavailableCallback = unavailable
        onUserPanCallback = onUserPan
        onBearingChangedCallback = onBearingChanged
    }

    private fun reportUnavailable() {
        unavailableCallback()
    }

    private fun installListeners() {
        val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
        var downX = 0f
        var downY = 0f
        var multiTouch = false
        var panReported = false
        map.addOnMapLoadedListener {
            view.post {
                if (!closed) {
                    mapTrace("Live map engine ready")
                    engineReady = mapCall(::reportUnavailable) { map.showBuildings(true) } != null
                    if (engineReady) {
                        paintTrail()
                        paintPosition(animateCamera = false)
                        if (tileLoaded) reportReady("Live tile loaded") else scheduleRenderCheck()
                    }
                }
            }
        }
        map.setTileLoadCallback { success, _, _ ->
            view.post { onTileResult(success) }
        }
        map.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
            override fun onCameraChange(position: CameraPosition?) {
                if (!closed && position != null) onBearingChangedCallback(position.bearing)
            }

            override fun onCameraChangeFinish(position: CameraPosition?) {
                if (!closed && position != null) onBearingChangedCallback(position.bearing)
            }
        })
        map.setOnMapTouchListener { event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    multiTouch = false
                    panReported = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    multiTouch = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!multiTouch && !panReported && event.pointerCount == 1) {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        if (dx * dx + dy * dy > touchSlop * touchSlop) {
                            panReported = true
                            view.post { if (!closed) onUserPanCallback() }
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    multiTouch = false
                    panReported = false
                }
            }
        }
    }

    private fun onTileResult(success: Boolean) {
        if (closed) return
        if (success) {
            tileLoaded = true
            firstTileFailureAt = null
            if (engineReady) reportReady("Live tile loaded")
        } else if (reportedReady) {
            val now = SystemClock.elapsedRealtime()
            val failureStartedAt = firstTileFailureAt ?: now.also { firstTileFailureAt = it }
            if (now - failureStartedAt >= 8_000) {
                mapTrace("Live basemap tile requests are failing")
                reportUnavailable()
            }
        }
    }

    private fun reportReady(reason: String) {
        if (reportedReady) return
        reportedReady = true
        view.removeCallbacks(checkRenderedMap)
        mapTrace(reason)
        readyCallback()
    }

    private fun scheduleRenderCheck() {
        if (running && engineReady && !reportedReady && renderChecks < 3) {
            view.removeCallbacks(checkRenderedMap)
            view.postDelayed(checkRenderedMap, 1_000)
        }
    }

    private fun confirmRenderedMap() {
        if (closed || !running || reportedReady) return
        renderChecks++
        mapCall(::reportUnavailable) {
            map.getMapScreenShot(object : AMap.OnMapScreenShotListener {
                override fun onMapScreenShot(bitmap: Bitmap?) = Unit

                override fun onMapScreenShot(bitmap: Bitmap?, status: Int) {
                    val complete = bitmap != null && status == 1
                    view.post {
                        if (!closed) {
                            if (complete) reportReady("Live map frame complete") else scheduleRenderCheck()
                        }
                    }
                }
            })
        }
    }

    fun resume() {
        if (closed || running) return
        running = true
        mapCall(::reportUnavailable) { view.onResume() }
        scheduleRenderCheck()
    }

    fun pause() {
        if (closed || !running) return
        running = false
        view.removeCallbacks(checkRenderedMap)
        mapCall({}) { view.onPause() }
    }

    fun close() {
        if (closed) return
        pause()
        closed = true
        mapCall({}) { view.onDestroy() }
        fixIcons.clear()
        puckIcon = null
    }

    fun setDarkTheme(darkTheme: Boolean) {
        if (closed) return
        mapCall({}) { map.mapType = if (darkTheme) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL }
    }

    fun setDefaultZoom(zoom: Float) {
        if (closed || defaultZoom == zoom) return
        defaultZoom = zoom
        val current = latestPosition
        if (engineReady && follow && hasCenteredOnUser && current != null) {
            mapCall(::reportUnavailable) { map.animateCamera(CameraUpdateFactory.newLatLngZoom(current.latLng, zoom)) }
        }
    }

    fun resetNorth() {
        if (closed || !engineReady) return
        mapCall({}) { map.animateCamera(CameraUpdateFactory.changeBearing(0f)) }
    }

    fun updateTrail(paths: List<List<LatLng>>, color: Int) {
        if (closed) return
        if (trailPaths == paths && trailColor == color) return
        trailPaths = paths
        trailColor = color
        if (engineReady) paintTrail()
    }

    fun updatePosition(position: AmapLivePosition?, followUser: Boolean, recenterRequest: Int) {
        if (closed) return
        latestPosition = position
        follow = followUser
        val recenterRequested = recenterRequest != lastRecenterRequest
        lastRecenterRequest = recenterRequest
        if (engineReady) paintPosition(animateCamera = hasCenteredOnUser || recenterRequested)
    }

    private fun paintTrail() {
        mapCall(::reportUnavailable) {
            trailPolylines.forEach { it.remove() }
            trailPolylines.clear()
            trailMarkers.forEach { it.remove() }
            trailMarkers.clear()
            val stroke = 5f * view.resources.displayMetrics.density
            for (path in trailPaths) {
                if (path.isEmpty()) continue
                if (path.all { it == path.first() }) {
                    val marker = map.addMarker(
                        MarkerOptions().position(path.first()).anchor(0.5f, 0.5f)
                            .icon(trailDotIcon(trailColor)).infoWindowEnable(false).zIndex(2f),
                    )
                    if (marker != null) trailMarkers.add(marker)
                } else {
                    val line = map.addPolyline(
                        PolylineOptions().addAll(path).color(trailColor).width(stroke).zIndex(2f),
                    )
                    if (line != null) trailPolylines.add(line)
                }
            }
        }
    }

    private fun paintPosition(animateCamera: Boolean) {
        mapCall(::reportUnavailable) {
            val current = latestPosition
            if (current == null) {
                positionMarker?.remove()
                positionMarker = null
                accuracyCircle?.remove()
                accuracyCircle = null
                return@mapCall
            }
            val marker = positionMarker
            if (marker == null) {
                positionMarker = map.addMarker(
                    MarkerOptions()
                        .position(current.latLng)
                        .anchor(0.5f, 0.5f)
                        .icon(livePuckIcon())
                        .infoWindowEnable(false)
                        .zIndex(10f),
                )
            } else {
                marker.position = current.latLng
            }
            val radius = current.accuracyMeters?.takeIf { it.isFinite() && it > 0.0 }?.coerceAtMost(500.0)
            if (radius != null) {
                val circle = accuracyCircle
                if (circle == null) {
                    accuracyCircle = map.addCircle(
                        CircleOptions()
                            .center(current.latLng)
                            .radius(radius)
                            .fillColor(LIVE_PUCK_HALO_FILL)
                            .strokeColor(LIVE_PUCK_HALO_STROKE)
                            .strokeWidth(1.5f * view.resources.displayMetrics.density)
                            .zIndex(5f),
                    )
                } else {
                    circle.center = current.latLng
                    circle.radius = radius
                }
            } else {
                accuracyCircle?.remove()
                accuracyCircle = null
            }
            if (follow) {
                if (!hasCenteredOnUser) {
                    hasCenteredOnUser = true
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(current.latLng, defaultZoom))
                } else {
                    val update = CameraUpdateFactory.newLatLng(current.latLng)
                    if (animateCamera) map.animateCamera(update) else map.moveCamera(update)
                }
            }
        }
    }

    private fun trailDotIcon(color: Int): BitmapDescriptor = fixIcons.getOrPut(color) {
        val diameter = (9 * view.resources.displayMetrics.density).toInt().coerceAtLeast(4)
        val bitmap = Bitmap.createBitmap(diameter, diameter, Bitmap.Config.ARGB_8888)
        val center = diameter / 2f
        Canvas(bitmap).drawCircle(center, center, center - 1f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        checkNotNull(BitmapDescriptorFactory.fromBitmap(bitmap))
    }

    private fun livePuckIcon(): BitmapDescriptor = puckIcon ?: run {
        val density = view.resources.displayMetrics.density
        val diameter = (20 * density).toInt().coerceAtLeast(12)
        val bitmap = Bitmap.createBitmap(diameter, diameter, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val center = diameter / 2f
        canvas.drawCircle(center, center, center - density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
        canvas.drawCircle(center, center, center - 3.5f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LIVE_PUCK_COLOR })
        checkNotNull(BitmapDescriptorFactory.fromBitmap(bitmap)).also { puckIcon = it }
    }

    companion object {
        fun open(
            context: Context,
            darkTheme: Boolean,
            defaultZoom: Float,
            ready: () -> Unit,
            unavailable: () -> Unit,
            onUserPan: () -> Unit,
            onBearingChanged: (Float) -> Unit,
        ): AmapLiveSession {
            val app = context.applicationContext
            MapsInitializer.updatePrivacyShow(app, true, true)
            MapsInitializer.updatePrivacyAgree(app, true)
            AMapUtilCoreApi.setCollectInfoEnable(false)
            MapsInitializer.setProtocol(MapsInitializer.HTTPS)
            MapsInitializer.setTileRequestLogLevel(MapsInitializer.TILE_REQUEST_LOG_OFF)
            val view = TextureMapView(context, AMapOptions().camera(chinaOverview).scaleControlsEnabled(true).zoomControlsEnabled(false))
            var opened = false
            try {
                view.onCreate(null)
                val map = checkNotNull(view.map)
                map.mapType = if (darkTheme) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                val session = AmapLiveSession(view, map, defaultZoom, ready, unavailable, onUserPan, onBearingChanged)
                session.installListeners()
                opened = true
                return session
            } finally {
                if (!opened) mapCall({}) { view.onDestroy() }
            }
        }
    }
}

internal data class AmapRoute(val id: String, val color: Int, val paths: List<List<LatLng>>)

private fun toAmapRoutes(context: Context, routes: List<MapRoute>): List<AmapRoute> {
    val converter = CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS)
    return routes.map { route ->
        val paths = routePaths(route.points) { point ->
            if (CoordinateConverter.isAMapDataAvailable(point.latitude, point.longitude)) {
                val converted = converter.coord(LatLng(point.latitude, point.longitude)).convert()
                if (converted == null) point else RouteCoordinate(converted.latitude, converted.longitude)
            } else {
                point
            }
        }
        AmapRoute(route.id, route.color.toArgb(), paths.map { path -> path.map { LatLng(it.latitude, it.longitude, false) } })
    }
}

private val chinaOverview = CameraPosition(LatLng(35.0, 104.0), 3.8f, 0f, 0f)

internal class AmapSession private constructor(
    val view: TextureMapView,
    private val map: AMap,
    ready: () -> Unit,
    unavailable: () -> Unit,
    onRouteClick: (String) -> Unit,
    onBearingChanged: (Float) -> Unit,
) {
    private var readyCallback: () -> Unit = ready
    private var unavailableCallback: () -> Unit = unavailable
    private var onRouteClickCallback: (String) -> Unit = onRouteClick
    private var onBearingChangedCallback: (Float) -> Unit = onBearingChanged
    private val overlayJourneys = mutableMapOf<String, String>()
    private val fixIcons = mutableMapOf<Int, BitmapDescriptor>()
    private var running = false
    private var closed = false
    private var engineReady = false
    private var tileLoaded = false
    private var reportedReady = false
    private var firstTileFailureAt: Long? = null
    private var renderChecks = 0
    private var geometry: List<AmapRoute> = emptyList()
    private var hasDrawnRoutes = false
    private val checkRenderedMap = Runnable { confirmRenderedMap() }

    val isClosed: Boolean get() = closed
    val isReady: Boolean get() = reportedReady

    fun updateCallbacks(
        ready: () -> Unit,
        unavailable: () -> Unit,
        onRouteClick: (String) -> Unit,
        onBearingChanged: (Float) -> Unit,
    ) {
        readyCallback = ready
        unavailableCallback = unavailable
        onRouteClickCallback = onRouteClick
        onBearingChangedCallback = onBearingChanged
    }

    private fun reportUnavailable() {
        unavailableCallback()
    }

    private fun installListeners() {
        map.addOnMapLoadedListener {
            view.post {
                if (!closed) {
                    mapTrace("Map engine ready")
                    engineReady = mapCall(::reportUnavailable) { map.showBuildings(true) } != null
                    if (engineReady) {
                        paintRoutes(geometry)
                        if (tileLoaded) reportReady("Tile loaded") else scheduleRenderCheck()
                    }
                }
            }
        }
        map.setTileLoadCallback { success, _, _ ->
            view.post { onTileResult(success) }
        }
        map.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
            override fun onCameraChange(position: CameraPosition?) {
                if (!closed && position != null) onBearingChangedCallback(position.bearing)
            }

            override fun onCameraChangeFinish(position: CameraPosition?) {
                if (!closed && position != null) onBearingChangedCallback(position.bearing)
            }
        })
        map.setOnPolylineClickListener { line -> overlayJourneys[line.id]?.let { onRouteClickCallback(it) } }
        map.setOnMarkerClickListener { marker ->
            overlayJourneys[marker.id]?.let { onRouteClickCallback(it) }
            true
        }
    }

    private fun onTileResult(success: Boolean) {
        if (closed) return
        if (success) {
            tileLoaded = true
            firstTileFailureAt = null
            if (engineReady) reportReady("Tile loaded")
        } else if (reportedReady) {
            val now = SystemClock.elapsedRealtime()
            val failureStartedAt = firstTileFailureAt ?: now.also { firstTileFailureAt = it }
            if (now - failureStartedAt >= 8_000) {
                mapTrace("Basemap tile requests are failing")
                reportUnavailable()
            }
        }
    }

    private fun reportReady(reason: String) {
        if (reportedReady) return
        reportedReady = true
        view.removeCallbacks(checkRenderedMap)
        mapTrace(reason)
        readyCallback()
    }

    private fun scheduleRenderCheck() {
        if (running && engineReady && !reportedReady && renderChecks < 3) {
            view.removeCallbacks(checkRenderedMap)
            view.postDelayed(checkRenderedMap, 1_000)
        }
    }

    private fun confirmRenderedMap() {
        if (closed || !running || reportedReady) return
        renderChecks++
        // A cached viewport can render without a tile request. Read the SDK's frame status.
        mapCall(::reportUnavailable) {
            map.getMapScreenShot(object : AMap.OnMapScreenShotListener {
                override fun onMapScreenShot(bitmap: Bitmap?) = Unit

                override fun onMapScreenShot(bitmap: Bitmap?, status: Int) {
                    val complete = bitmap != null && status == 1
                    view.post {
                        if (!closed) {
                            if (complete) reportReady("Map frame complete") else scheduleRenderCheck()
                        }
                    }
                }
            })
        }
    }

    fun resume() {
        if (closed || running) return
        running = true
        mapTrace("Map view resumed")
        mapCall(::reportUnavailable) { view.onResume() }
        scheduleRenderCheck()
    }

    fun pause() {
        if (closed || !running) return
        running = false
        view.removeCallbacks(checkRenderedMap)
        mapCall({}) { view.onPause() }
    }

    fun close() {
        if (closed) return
        pause()
        closed = true
        mapTrace("Map view destroyed")
        mapCall({}) { view.onDestroy() }
        fixIcons.clear()
    }

    fun setDarkTheme(darkTheme: Boolean) {
        if (closed) return
        mapCall({}) { map.mapType = if (darkTheme) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL }
    }

    fun resetNorth() {
        if (closed || !engineReady) return
        mapCall({}) { map.animateCamera(CameraUpdateFactory.changeBearing(0f)) }
    }

    fun drawRoutes(routes: List<AmapRoute>) {
        if (closed || geometry == routes) return
        geometry = routes
        if (engineReady) paintRoutes(routes)
    }

    private fun paintRoutes(routes: List<AmapRoute>) {
        mapCall(::reportUnavailable) {
            map.clear()
            overlayJourneys.clear()
            val stroke = 5f * view.resources.displayMetrics.density
            for (route in routes) {
                for (path in route.paths) {
                    if (path.all { it == path.first() }) {
                        val marker = checkNotNull(map.addMarker(
                            MarkerOptions().position(path.first()).anchor(0.5f, 0.5f)
                                .icon(fixIcon(route.color)).infoWindowEnable(false),
                        ))
                        overlayJourneys[marker.id] = route.id
                    } else {
                        val line = checkNotNull(map.addPolyline(PolylineOptions().addAll(path).color(route.color).width(stroke)))
                        overlayJourneys[line.id] = route.id
                    }
                }
            }
            view.doOnLayout {
                if (!closed && geometry === routes) mapCall(::reportUnavailable) { fitCamera(routes) }
            }
        }
    }

    private fun fixIcon(color: Int): BitmapDescriptor = fixIcons.getOrPut(color) {
        val diameter = (9 * view.resources.displayMetrics.density).toInt().coerceAtLeast(4)
        val bitmap = Bitmap.createBitmap(diameter, diameter, Bitmap.Config.ARGB_8888)
        val center = diameter / 2f
        Canvas(bitmap).drawCircle(center, center, center - 1f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        checkNotNull(BitmapDescriptorFactory.fromBitmap(bitmap))
    }

    private fun fitCamera(routes: List<AmapRoute>) {
        val points = routes.flatMap { it.paths.flatten() }
        val first = points.firstOrNull()
        if (first == null) {
            if (hasDrawnRoutes) map.moveCamera(CameraUpdateFactory.newCameraPosition(chinaOverview))
            return
        }
        hasDrawnRoutes = true
        val maxPadding = (minOf(view.width, view.height) / 4).coerceAtLeast(0)
        val padding = (32 * view.resources.displayMetrics.density).toInt().coerceAtMost(maxPadding)
        val update = if (points.all { it == first }) {
            CameraUpdateFactory.newLatLngZoom(first, 17f)
        } else {
            val bounds = LatLngBounds.builder()
            for (point in points) bounds.include(point)
            val sdkBounds = bounds.build()
            val span = sdkBounds.northeast.longitude - sdkBounds.southwest.longitude
            val wrapped = if (span > 180.0) longitudeExtent(points.map { it.longitude }) else null
            if (wrapped != null && wrapped.span + 0.000001 < span) {
                // The SDK builder sorts across the date line. Fit the shorter wrapped arc explicitly.
                val density = view.resources.displayMetrics.density
                val widthDp = (view.width - 2 * padding).coerceAtLeast(1) / density
                val heightDp = (view.height - 2 * padding).coerceAtLeast(1) / density
                val south = mercatorLatitude(sdkBounds.southwest.latitude)
                val north = mercatorLatitude(sdkBounds.northeast.latitude)
                val horizontalTiles = (wrapped.span / 360.0).coerceAtLeast(1e-9) * 256.0
                val verticalTiles = ((north - south) / (2 * Math.PI)).coerceAtLeast(1e-9) * 256.0
                val zoom = log2(minOf(widthDp / horizontalTiles, heightDp / verticalTiles)).toFloat()
                    .coerceIn(map.minZoomLevel, map.maxZoomLevel)
                val center = LatLng(Math.toDegrees(atan(sinh((south + north) / 2))), wrapped.center)
                CameraUpdateFactory.newLatLngZoom(center, zoom)
            } else {
                CameraUpdateFactory.newLatLngBounds(sdkBounds, view.width, view.height, padding)
            }
        }
        map.moveCamera(update)
    }

    companion object {
        fun open(
            context: Context,
            darkTheme: Boolean,
            ready: () -> Unit,
            unavailable: () -> Unit,
            onRouteClick: (String) -> Unit,
            onBearingChanged: (Float) -> Unit,
        ): AmapSession {
            val app = context.applicationContext
            MapsInitializer.updatePrivacyShow(app, true, true)
            MapsInitializer.updatePrivacyAgree(app, true)
            AMapUtilCoreApi.setCollectInfoEnable(false)
            MapsInitializer.setProtocol(MapsInitializer.HTTPS)
            MapsInitializer.setTileRequestLogLevel(MapsInitializer.TILE_REQUEST_LOG_OFF)
            val view = TextureMapView(context, AMapOptions().camera(chinaOverview).scaleControlsEnabled(true).zoomControlsEnabled(false))
            var opened = false
            try {
                view.onCreate(null)
                mapTrace("Map view created")
                val map = checkNotNull(view.map)
                map.mapType = if (darkTheme) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                val session = AmapSession(view, map, ready, unavailable, onRouteClick, onBearingChanged)
                session.installListeners()
                opened = true
                return session
            } finally {
                if (!opened) mapCall({}) { view.onDestroy() }
            }
        }
    }
}

private fun mercatorLatitude(latitude: Double): Double =
    ln(tan(Math.PI / 4 + Math.toRadians(latitude.coerceIn(-85.0, 85.0)) / 2))

private inline fun <T> mapCall(onFailure: () -> Unit, block: () -> T): T? = try {
    block()
} catch (failure: RuntimeException) {
    mapTrace("Map API failure: ${failure.javaClass.simpleName}")
    onFailure()
    null
} catch (failure: LinkageError) {
    mapTrace("Map linkage failure: ${failure.javaClass.simpleName}")
    onFailure()
    null
}
