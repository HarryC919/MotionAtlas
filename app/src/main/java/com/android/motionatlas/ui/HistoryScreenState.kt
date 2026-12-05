package com.android.motionatlas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.android.motionatlas.tracking.LiveRecording
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun <T> observeHistory(live: LiveRecording, key: Any? = null, request: suspend () -> T): Result<T>? {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentRequest by rememberUpdatedState(request)
    var result by remember(live, key) { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(live, lifecycle, key) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            live.historyChanges.collectLatest { result = runHistoryRequest(currentRequest) }
        }
    }
    return result
}

internal suspend fun <T> runHistoryRequest(request: suspend () -> T): Result<T> = try {
    Result.success(request())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}
