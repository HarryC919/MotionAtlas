package com.android.motionatlas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.tracking.LiveRecording
import kotlinx.coroutines.launch

@Composable
internal fun SettingsScreen(live: LiveRecording, onHistoryCleared: () -> Unit) {
    val recordingState = live.state.collectAsState()
    val recording by remember(recordingState) { derivedStateOf { recordingState.value.occupied } }
    var confirm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Int?>(null) }
    var cleared by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.settings_history), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.settings_history_storage), style = MaterialTheme.typography.bodyMedium)
        TextButton(
            enabled = !recording && !deleting,
            onClick = {
                cleared = false
                failure = null
                confirm = true
            },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.history_clear)) }
        if (recording) Text(stringResource(R.string.history_clear_blocked), style = MaterialTheme.typography.bodySmall)
        if (cleared) Text(stringResource(R.string.history_cleared), style = MaterialTheme.typography.bodySmall)
        SettingsReplayLink()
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
