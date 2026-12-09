@file:Suppress("UNUSED_PARAMETER")

package com.android.motionatlas.map

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.android.motionatlas.data.TrackCoordinate

@Composable
internal fun AmapBasemap(
    routes: List<MapRoute>,
    onRouteClick: ((String) -> Unit)?,
    darkTheme: Boolean,
    resetNorthRequest: Int = 0,
    onBearingChanged: (Float) -> Unit = {},
    onStatus: (BasemapStatus) -> Unit,
    modifier: Modifier,
) = Unit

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
) = Unit

internal fun revokeAmapConsent(context: Context) = Unit
