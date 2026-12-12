package com.android.motionatlas.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.JourneyEntity
import kotlinx.coroutines.launch

internal data class JourneyDetailsEdit(
    val name: String,
    val notes: String,
    val startPlace: String,
    val endPlace: String,
    val updateStartPlace: Boolean = true,
    val updateEndPlace: Boolean = true,
)

@Composable
internal fun EditJourneyDialog(
    journey: JourneyEntity,
    busy: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onDetectPlaces: (suspend () -> Pair<String?, String?>)? = null,
    onSave: (JourneyDetailsEdit) -> Unit,
) {
    var name by rememberSaveable(journey.id) { mutableStateOf(journey.name.orEmpty()) }
    var startPlace by rememberSaveable(journey.id) { mutableStateOf(journey.startPlace.orEmpty()) }
    var endPlace by rememberSaveable(journey.id) { mutableStateOf(journey.endPlace.orEmpty()) }
    var startPlaceEdited by rememberSaveable(journey.id) { mutableStateOf(false) }
    var endPlaceEdited by rememberSaveable(journey.id) { mutableStateOf(false) }
    var notes by rememberSaveable(journey.id) { mutableStateOf(journey.notes.orEmpty()) }
    var detecting by remember(journey.id) { mutableStateOf(false) }
    var detectFailed by remember(journey.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val fieldsEnabled = !busy && !detecting

    // Sync background place resolution into untouched fields so saving a name never erases them.
    LaunchedEffect(journey.id, journey.startPlace) {
        if (!startPlaceEdited && journey.startPlace != null) {
            startPlace = journey.startPlace
        }
    }
    LaunchedEffect(journey.id, journey.endPlace) {
        if (!endPlaceEdited && journey.endPlace != null) {
            endPlace = journey.endPlace
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.journey_edit_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth().testTag("edit_journey_name"),
                    enabled = fieldsEnabled,
                    label = { Text(stringResource(R.string.journey_name_field)) },
                    placeholder = { Text(journeyTransport(journey)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = startPlace,
                    onValueChange = {
                        startPlace = it
                        startPlaceEdited = true
                        detectFailed = false
                    },
                    modifier = Modifier.fillMaxWidth().testTag("edit_journey_start_place"),
                    enabled = fieldsEnabled,
                    label = { Text(stringResource(R.string.journey_start_place_field)) },
                    placeholder = { Text(stringResource(R.string.journey_place_placeholder)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = endPlace,
                    onValueChange = {
                        endPlace = it
                        endPlaceEdited = true
                        detectFailed = false
                    },
                    modifier = Modifier.fillMaxWidth().testTag("edit_journey_end_place"),
                    enabled = fieldsEnabled,
                    label = { Text(stringResource(R.string.journey_end_place_field)) },
                    placeholder = { Text(stringResource(R.string.journey_place_placeholder)) },
                    singleLine = true,
                )
                if (journey.acceptedPoints > 0L && onDetectPlaces != null) {
                    TextButton(
                        enabled = fieldsEnabled,
                        modifier = Modifier.testTag("edit_journey_detect_places"),
                        onClick = {
                            if (detecting) return@TextButton
                            detecting = true
                            detectFailed = false
                            scope.launch {
                                try {
                                    val detected = runHistoryRequest(onDetectPlaces).getOrNull()
                                    val detectedStart = detected?.first
                                    val detectedEnd = detected?.second
                                    if (detectedStart != null) {
                                        startPlace = detectedStart
                                        startPlaceEdited = true
                                    }
                                    if (detectedEnd != null) {
                                        endPlace = detectedEnd
                                        endPlaceEdited = true
                                    }
                                    if (detectedStart == null && detectedEnd == null) detectFailed = true
                                } finally {
                                    detecting = false
                                }
                            }
                        },
                    ) {
                        Icon(AppIcons.location, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(
                            stringResource(
                                if (detecting) R.string.journey_detecting_places else R.string.journey_detect_places,
                            ),
                        )
                    }
                    if (detectFailed) {
                        Text(
                            stringResource(R.string.journey_detect_places_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth().testTag("edit_journey_notes"),
                    enabled = fieldsEnabled,
                    label = { Text(stringResource(R.string.journey_notes)) },
                    minLines = 2,
                    maxLines = 5,
                )
                if (failed) Text(stringResource(R.string.journey_edit_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = fieldsEnabled,
                onClick = {
                    onSave(
                        JourneyDetailsEdit(
                            name = name,
                            notes = notes,
                            startPlace = startPlace,
                            endPlace = endPlace,
                            updateStartPlace = startPlaceEdited,
                            updateEndPlace = endPlaceEdited,
                        ),
                    )
                },
            ) {
                Text(stringResource(if (busy) R.string.journey_saving_details else R.string.journey_save_details))
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun ConfirmJourneyDeletion(
    @StringRes title: Int,
    @StringRes message: Int,
    @StringRes failure: Int?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(message))
                if (failure != null) Text(stringResource(failure), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(if (busy) R.string.journey_deleting else R.string.journey_delete_confirm)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
