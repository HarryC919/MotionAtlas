package com.android.motionatlas.ui

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.android.motionatlas.R
import com.android.motionatlas.domain.AltitudeDatum
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.MAX_SPEED_METERS_PER_SECOND
import com.android.motionatlas.domain.SpeedSource
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.LiveRecordingState
import com.android.motionatlas.tracking.LocationAccess
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSnapshot
import com.android.motionatlas.ui.theme.NumericTextStyle
import java.util.Locale

internal enum class LiveViewMode(
    val id: String,
    @param:StringRes @get:StringRes val label: Int,
    @param:StringRes @get:StringRes val title: Int,
) {
    GAUGE("gauge", R.string.live_view_gauge, R.string.live_title_gauge),
    DATA("data", R.string.live_view_data, R.string.live_title_data),
    MAP("map", R.string.live_view_map, R.string.live_title_map),
}

internal fun liveViewModeOf(id: String?): LiveViewMode =
    LiveViewMode.entries.firstOrNull { it.id == id } ?: LiveViewMode.GAUGE

internal fun LiveViewMode.icon(): ImageVector = when (this) {
    LiveViewMode.GAUGE -> AppIcons.live
    LiveViewMode.DATA -> AppIcons.dataGrid
    LiveViewMode.MAP -> AppIcons.atlas
}

private const val KEY_LIVE_VIEW_MODE = "view_mode"

internal fun SharedPreferences.savedLiveViewMode(): LiveViewMode = liveViewModeOf(getString(KEY_LIVE_VIEW_MODE, null))

internal fun SharedPreferences.saveLiveViewMode(viewMode: LiveViewMode) {
    edit { putString(KEY_LIVE_VIEW_MODE, viewMode.id) }
}

@Composable
internal fun LiveViewTitleDropdown(
    viewMode: LiveViewMode,
    onSelect: (LiveViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val switchDescription = stringResource(R.string.live_view_switch_description)
    Box(modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = true }
                .semantics {
                    role = Role.DropdownList
                    contentDescription = switchDescription
                }
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .testTag("live_view_picker"),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(viewMode.title),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = AppIcons.dropdown,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in LiveViewMode.entries) {
                DropdownMenuItem(
                    text = { Text(stringResource(option.label)) },
                    leadingIcon = { Icon(option.icon(), contentDescription = null, modifier = Modifier.size(20.dp)) },
                    trailingIcon = if (option == viewMode) {
                        { Icon(AppIcons.check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                    modifier = Modifier.testTag("live_view_${option.id}"),
                )
            }
        }
    }
}

@Composable
internal fun LiveDataDashboard(
    mode: TransportMode,
    subtypeId: String,
    device: DeviceLocationSettings,
    fix: LocationSample?,
    speed: Double?,
    acceleration: Double?,
    accepted: Boolean,
    now: Long,
    unit: SpeedUnit,
    paused: Boolean = false,
    speedSource: SpeedSource? = null,
) {
    val good = gpsFixIsGood(fix, now, mode)
    val readingsAvailable = device.access == LocationAccess.PRECISE && device.providerEnabled && good && accepted
    val availableSpeed = speed?.takeIf { readingsAvailable && it in 0.0..MAX_SPEED_METERS_PER_SECOND }
    val unavailable = stringResource(R.string.location_value_unavailable)
    val speedDigits = availableSpeed?.let { formatGaugeValue(it, unit) } ?: unavailable
    val unitShort = stringResource(unit.shortLabel)
    val speedLabelText = when (mode) {
        TransportMode.AIR -> stringResource(R.string.location_ground_speed)
        TransportMode.WATER -> stringResource(R.string.location_speed_over_ground)
        else -> stringResource(R.string.location_speed_label)
    }

    // Hero digital speed card.
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("live_data_speed_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = speedLabelText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = speedDigits,
                    modifier = Modifier.testTag("live_data_speed_value"),
                    style = NumericTextStyle.copy(fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = unitShort,
                    modifier = Modifier.padding(bottom = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (usesPace(mode, subtypeId)) {
                val pace = availableSpeed?.let { formatPace(it, distanceUnitFor(unit)) }?.let { measurementText(it) } ?: unavailable
                Text(
                    text = "${stringResource(R.string.location_current_pace_label)}: $pace",
                    modifier = Modifier.testTag("live_data_pace_value"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (availableSpeed != null && speedSource == SpeedSource.DERIVED) {
                Text(
                    text = stringResource(R.string.location_speed_estimated_hint),
                    modifier = Modifier.testTag("live_data_speed_estimated"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (paused) {
                Text(
                    text = stringResource(R.string.location_paused_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (device.access == LocationAccess.APPROXIMATE) {
                Text(
                    text = stringResource(R.string.location_permission_approximate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (device.access != LocationAccess.PRECISE) return

    val course = fix?.courseDegrees?.takeIf { readingsAvailable && it in 0.0..<360.0 }
    val altitude = fix?.altitude?.takeIf { readingsAvailable && it.meters.isFinite() }
    val availableAcceleration = acceleration?.takeIf { readingsAvailable && it.isFinite() }
    val accuracy = fix?.horizontalAccuracyMeters?.takeIf { readingsAvailable && it.isFinite() && it >= 0.0 }
    val speedAccuracy = fix?.speedAccuracyMetersPerSecond?.takeIf { readingsAvailable && it.isFinite() && it >= 0.0 }
    var explainAltitude by rememberSaveable { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DataTelemetryPanel(
            label = stringResource(R.string.location_course_label),
            value = course?.let { stringResource(R.string.location_course_value, it, stringResource(cardinalDirection(it))) } ?: unavailable,
            valueTestTag = "live_data_course_value",
            cardTestTag = "live_data_course_card",
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        DataTelemetryPanel(
            label = stringResource(R.string.location_altitude_label),
            value = altitude?.let { altitudeLabel(it.meters) } ?: unavailable,
            subtitle = altitude?.let {
                stringResource(
                    if (it.datum == AltitudeDatum.MEAN_SEA_LEVEL) {
                        R.string.location_altitude_datum_msl
                    } else {
                        R.string.location_altitude_datum_wgs84
                    },
                )
            },
            valueTestTag = "live_data_altitude_value",
            cardTestTag = "live_data_altitude_card",
            modifier = Modifier.weight(1f).fillMaxHeight(),
            trailing = {
                IconButton(onClick = { explainAltitude = !explainAltitude }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        AppIcons.info,
                        contentDescription = stringResource(R.string.location_altitude_info),
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )
    }
    if (explainAltitude) {
        Text(
            text = stringResource(R.string.location_altitude_explanation),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DataTelemetryPanel(
            label = stringResource(R.string.location_acceleration_label),
            value = availableAcceleration?.let { measurementText(formatAcceleration(it)) } ?: unavailable,
            valueTestTag = "live_data_acceleration_value",
            cardTestTag = "live_data_acceleration_card",
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        DataTelemetryPanel(
            label = stringResource(R.string.location_accuracy_label),
            value = accuracy?.let { stringResource(R.string.location_accuracy_value, it) } ?: unavailable,
            subtitle = speedAccuracy?.let {
                stringResource(R.string.location_speed_accuracy_value, convertSpeed(it, unit), unitShort)
            },
            valueTestTag = "live_data_accuracy_value",
            cardTestTag = "live_data_accuracy_card",
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }

    val latitude = fix?.latitudeDegrees?.takeIf { readingsAvailable && it in -90.0..90.0 }
    val longitude = fix?.longitudeDegrees?.takeIf { readingsAvailable && it in -180.0..180.0 }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("live_data_coordinates_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.location_coordinates_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sideBySide = maxWidth / LocalDensity.current.fontScale >= 260.dp
                val latText = latitude?.let { coordinateText(formatLatitude(it)) } ?: unavailable
                val lonText = longitude?.let { coordinateText(formatLongitude(it)) } ?: unavailable
                if (sideBySide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CoordinateColumn(
                            label = stringResource(R.string.location_latitude_label),
                            value = latText,
                            valueTestTag = "live_data_latitude_value",
                            modifier = Modifier.weight(1f),
                        )
                        CoordinateColumn(
                            label = stringResource(R.string.location_longitude_label),
                            value = lonText,
                            valueTestTag = "live_data_longitude_value",
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CoordinateColumn(
                            label = stringResource(R.string.location_latitude_label),
                            value = latText,
                            valueTestTag = "live_data_latitude_value",
                        )
                        CoordinateColumn(
                            label = stringResource(R.string.location_longitude_label),
                            value = lonText,
                            valueTestTag = "live_data_longitude_value",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DataTelemetryPanel(
    label: String,
    value: String,
    valueTestTag: String,
    modifier: Modifier = Modifier,
    cardTestTag: String? = null,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier.then(cardTestTag?.let { Modifier.testTag(it) } ?: Modifier),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxHeight().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                trailing?.invoke()
            }
            Text(
                text = value,
                modifier = Modifier.testTag(valueTestTag),
                style = NumericTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CoordinateColumn(
    label: String,
    value: String,
    valueTestTag: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            modifier = Modifier.testTag(valueTestTag),
            style = NumericTextStyle.copy(fontSize = 16.sp, lineHeight = 22.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Vertical floating telemetry card anchored at top-left of Live Map: speed, altitude, and (when recording) distance and duration. */
@Composable
internal fun LiveMapTelemetryCard(
    mode: TransportMode,
    state: LiveRecordingState,
    device: DeviceLocationSettings,
    fix: LocationSample?,
    speed: Double?,
    accepted: Boolean,
    now: Long,
    unit: SpeedUnit,
    modifier: Modifier = Modifier,
) {
    val good = gpsFixIsGood(fix, now, mode)
    val readingsAvailable = device.access == LocationAccess.PRECISE && device.providerEnabled && good && accepted
    val availableSpeed = speed?.takeIf { readingsAvailable && it in 0.0..MAX_SPEED_METERS_PER_SECOND }
    val altitude = fix?.altitude?.meters?.takeIf { readingsAvailable && it.isFinite() }
    val unavailable = stringResource(R.string.location_value_unavailable)
    val speedDigits = availableSpeed?.let { formatGaugeValue(it, unit) } ?: unavailable
    val unitShort = stringResource(unit.shortLabel)
    val speedLabelText = when (mode) {
        TransportMode.AIR -> stringResource(R.string.location_ground_speed)
        TransportMode.WATER -> stringResource(R.string.location_speed_over_ground)
        else -> stringResource(R.string.location_speed_label)
    }
    val altitudeText = altitude?.let { altitudeLabel(it) } ?: unavailable

    val snapshot = state.snapshot
    val metrics = snapshot.metrics?.takeIf { state.occupied && snapshot.phase != RecordingPhase.ERROR }
    val sinceUpdate = remember(snapshot) { android.os.SystemClock.elapsedRealtimeNanos() }
    val displayedDurationNanos = liveRecordedDurationNanos(snapshot, now, sinceUpdate)
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

    Surface(
        modifier = modifier
            .width(IntrinsicSize.Max)
            .widthIn(min = 104.dp)
            .testTag("live_map_telemetry_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MapSpeedSlot(speedLabelText, speedDigits, unitShort)
            MapMetricSlot(
                label = stringResource(R.string.location_altitude_label),
                value = altitudeText,
                valueTestTag = "live_map_altitude_value",
            )
            if (metrics != null) {
                HorizontalDivider(color = dividerColor)
                MapMetricSlot(
                    label = stringResource(R.string.recording_distance_label),
                    value = measuredDistanceLabel(
                        metrics.measuredDistanceMeters,
                        metrics.observedDurationNanos,
                        distanceUnitFor(unit),
                    ),
                    valueTestTag = "live_map_distance_value",
                )
                MapMetricSlot(
                    label = stringResource(R.string.recording_duration_label),
                    value = durationLabel(displayedDurationNanos),
                    valueTestTag = "live_map_duration_value",
                )
            }
        }
    }
}

@Composable
private fun MapSpeedSlot(
    label: String,
    digits: String,
    unit: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = digits,
                modifier = Modifier.testTag("live_map_speed_value"),
                style = NumericTextStyle.copy(fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = unit,
                modifier = Modifier.padding(bottom = 1.dp),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun MapMetricSlot(
    label: String,
    value: String,
    valueTestTag: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            modifier = Modifier.testTag(valueTestTag),
            style = NumericTextStyle.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun altitudeLabel(meters: Double): String =
    stringResource(
        R.string.measurement_value,
        String.format(Locale.getDefault(), "%,.0f", meters),
        stringResource(R.string.unit_m_short),
    )
