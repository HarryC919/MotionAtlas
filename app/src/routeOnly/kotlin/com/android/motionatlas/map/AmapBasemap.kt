@file:Suppress("UNUSED_PARAMETER")

package com.android.motionatlas.map

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal fun AmapBasemap(
    routes: List<MapRoute>,
    onRouteClick: ((String) -> Unit)?,
    darkTheme: Boolean,
    onStatus: (BasemapStatus) -> Unit,
    modifier: Modifier,
) = Unit

internal fun revokeAmapConsent(context: Context) = Unit
