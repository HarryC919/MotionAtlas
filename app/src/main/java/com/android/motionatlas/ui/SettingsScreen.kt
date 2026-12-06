package com.android.motionatlas.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.motionatlas.BuildConfig
import com.android.motionatlas.R
import com.android.motionatlas.map.AmapConsentDialog
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.tracking.LiveRecording
import kotlinx.coroutines.launch

@Composable
internal fun SettingsScreen(
    live: LiveRecording,
    mapConsent: MapConsent,
    appearancePreferences: AppearancePreferences,
    onOpenSpeedUnits: () -> Unit,
    onHistoryCleared: () -> Unit,
) {
    val context = LocalContext.current
    val recordingState = live.state.collectAsState()
    val recording by remember(recordingState) { derivedStateOf { recordingState.value.occupied } }
    var confirm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Int?>(null) }
    var cleared by rememberSaveable { mutableStateOf(false) }
    var showMapConsent by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SectionHeader(stringResource(R.string.settings_display))
        AppearanceSetting(appearancePreferences)
        SettingsRow(
            title = stringResource(R.string.speed_units),
            summary = stringResource(R.string.speed_units_summary),
            onClick = onOpenSpeedUnits,
        ) { Icon(AppIcons.chevronRight, contentDescription = null) }

        SectionHeader(stringResource(R.string.settings_map))
        val configured = BuildConfig.AMAP_CONFIGURED
        SettingsRow(
            title = stringResource(R.string.settings_amap),
            summary = stringResource(
                when {
                    !configured -> R.string.settings_amap_unconfigured
                    mapConsent.enabled -> R.string.settings_amap_on
                    else -> R.string.settings_amap_off
                },
            ),
            onClick = if (configured) {
                { if (mapConsent.enabled) mapConsent.setEnabled(false) else showMapConsent = true }
            } else {
                null
            },
            role = Role.Switch,
            modifier = Modifier.testTag("settings_amap"),
        ) {
            Switch(checked = configured && mapConsent.enabled, onCheckedChange = null, enabled = configured)
        }

        SectionHeader(stringResource(R.string.settings_permissions))
        SettingsRow(
            title = stringResource(R.string.settings_permissions_title),
            summary = stringResource(R.string.settings_permissions_summary),
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            },
        ) { Icon(AppIcons.chevronRight, contentDescription = null) }

        SectionHeader(stringResource(R.string.settings_history))
        Text(stringResource(R.string.settings_history_storage), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            enabled = !recording && !deleting,
            onClick = {
                cleared = false
                failure = null
                confirm = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        ) { Text(stringResource(if (deleting) R.string.journey_deleting else R.string.history_clear)) }
        if (recording) {
            StatusBadge(stringResource(R.string.history_clear_blocked), StatusTone.WARNING)
        }
        if (cleared) StatusBadge(stringResource(R.string.history_cleared), StatusTone.SUCCESS)
        if (failure != null && !confirm) {
            Text(stringResource(requireNotNull(failure)), color = MaterialTheme.colorScheme.error)
        }

        SectionHeader(stringResource(R.string.settings_about))
        Text(
            stringResource(R.string.settings_about_version, stringResource(R.string.app_name), BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.settings_about_privacy),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.settings_about_disclaimer),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (BuildConfig.DEBUG) {
            SectionHeader(stringResource(R.string.settings_developer))
            SettingsReplayLink()
        }
    }

    if (showMapConsent) {
        AmapConsentDialog(
            onAccept = {
                showMapConsent = false
                mapConsent.setEnabled(true)
            },
            onDismiss = { showMapConsent = false },
        )
    }

    if (confirm) {
        ConfirmJourneyDeletion(
            title = R.string.history_clear_title,
            message = R.string.history_clear_message,
            failure = failure,
            busy = deleting,
            onDismiss = { confirm = false },
            onDelete = {
                if (!deleting) {
                    deleting = true
                    failure = null
                    scope.launch {
                        try {
                            val result = runHistoryRequest(live::clearJourneys)
                            when (result.getOrNull()) {
                                true -> {
                                    cleared = true
                                    confirm = false
                                    onHistoryCleared()
                                }
                                false -> failure = R.string.history_clear_blocked
                                null -> failure = R.string.history_clear_failed
                            }
                        } finally {
                            deleting = false
                        }
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSetting(preferences: AppearancePreferences) {
    val appearance by preferences.appearance.collectAsState()
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.appearance_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Appearance.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = option == appearance,
                        onClick = { preferences.setAppearance(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, Appearance.entries.size),
                        modifier = Modifier.testTag("appearance_${option.name.lowercase()}"),
                        label = { Text(stringResource(option.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    title: String,
    summary: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    role: Role = Role.Button,
    trailing: @Composable () -> Unit,
) {
    val content: @Composable () -> Unit = {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing()
        }
    }
    val shape = RoundedCornerShape(16.dp)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth().semanticsRole(role),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = border,
            content = content,
        )
    } else {
        Surface(modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surface, border = border, content = content)
    }
}

private fun Modifier.semanticsRole(role: Role): Modifier =
    this.then(Modifier.semantics { this.role = role })
