package com.android.motionatlas.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.amap.apis.utils.core.api.AMapUtilCoreApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.sinh
import kotlin.math.tan

@Composable
internal fun AmapBasemap(
    routes: List<MapRoute>,
    onRouteClick: ((String) -> Unit)?,
    darkTheme: Boolean,
    onStatus: (BasemapStatus) -> Unit,
    modifier: Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val report by rememberUpdatedState(onStatus)
    val selectRoute by rememberUpdatedState(onRouteClick)
    var session by remember { mutableStateOf<AmapSession?>(null) }

    AndroidView(
        factory = { context ->
            val opened = mapCall({ report(BasemapStatus.UNAVAILABLE) }) {
                check(Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" })
                AmapSession.open(
                    context,
                    darkTheme = darkTheme,
                    ready = { report(BasemapStatus.READY) },
                    unavailable = { report(BasemapStatus.UNAVAILABLE) },
                    onRouteClick = { selectRoute?.invoke(it) },
                )
            }
            session = opened
            opened?.view ?: View(context)
        },
        modifier = modifier,
        onRelease = { session?.close() },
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

private data class AmapRoute(val id: String, val color: Int, val paths: List<List<LatLng>>)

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

private class AmapSession private constructor(
    val view: TextureMapView,
    private val map: AMap,
    private val ready: () -> Unit,
    private val unavailable: () -> Unit,
) {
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

    private fun installListeners(onRouteClick: (String) -> Unit) {
        map.addOnMapLoadedListener {
            view.post {
                if (!closed) {
                    mapTrace("Map engine ready")
                    engineReady = mapCall(unavailable) { map.showBuildings(true) } != null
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
        map.setOnPolylineClickListener { line -> overlayJourneys[line.id]?.let(onRouteClick) }
        map.setOnMarkerClickListener { marker ->
            overlayJourneys[marker.id]?.let(onRouteClick)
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
                unavailable()
            }
        }
    }

    private fun reportReady(reason: String) {
        if (reportedReady) return
        reportedReady = true
        view.removeCallbacks(checkRenderedMap)
        mapTrace(reason)
        ready()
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
        mapCall(unavailable) {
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
        mapCall(unavailable) { view.onResume() }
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

    fun drawRoutes(routes: List<AmapRoute>) {
        if (closed || geometry == routes) return
        geometry = routes
        if (engineReady) paintRoutes(routes)
    }

    private fun paintRoutes(routes: List<AmapRoute>) {
        mapCall(unavailable) {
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
                if (!closed && geometry === routes) mapCall(unavailable) { fitCamera(routes) }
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
                val session = AmapSession(view, map, ready, unavailable)
                session.installListeners(onRouteClick)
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
