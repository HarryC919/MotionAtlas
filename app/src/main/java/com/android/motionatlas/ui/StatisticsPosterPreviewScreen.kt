package com.android.motionatlas.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.DayTotals
import com.android.motionatlas.tracking.LiveRecording
import com.android.motionatlas.ui.theme.LocalDarkTheme
import com.android.motionatlas.ui.theme.OnSuccessContainerDark
import com.android.motionatlas.ui.theme.OnSuccessContainerLight
import com.android.motionatlas.ui.theme.SuccessContainerDark
import com.android.motionatlas.ui.theme.SuccessContainerLight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PosterBusyAction { SAVING, SHARING }

private data class PosterFeedback(val message: String, val isError: Boolean)

@Composable
internal fun StatisticsPosterPreviewScreen(
    snapshot: StatisticsPosterSnapshot,
    live: LiveRecording? = null,
    onSnapshotUpdated: (StatisticsPosterSnapshot) -> Unit = {},
    renderPoster: suspend (Context, StatisticsPosterSnapshot, Boolean) -> Bitmap = { context, snap, includeCal ->
        withContext(Dispatchers.Default) {
            StatisticsPosterRenderer.render(context, snap, includeCal)
        }
    },
    savePoster: suspend (Context, Bitmap, String) -> Unit = { context, bitmap, fileName ->
        withContext(Dispatchers.IO) {
            StatisticsPosterStorage.saveToGallery(context, bitmap, fileName)
        }
    },
    sharePoster: suspend (Context, Bitmap, String, String, String) -> Unit = { context, bitmap, fileName, subject, chooserTitle ->
        val uri = withContext(Dispatchers.IO) {
            StatisticsPosterStorage.writeForShare(context, bitmap, fileName)
        }
        val chooser = StatisticsPosterStorage.buildShareChooserIntent(uri, subject, chooserTitle)
        context.startActivity(chooser)
    },
    loadCalendar: (suspend (StatisticsPosterSnapshot) -> Map<Long, DayTotals>)? = live?.let { recording ->
        { snap ->
            val ranges = monthRanges(snap.calendar.yearMonth, snap.zone, snap.window, snap.calendar.today)
            recording.calendarDays(snap.selectedMode?.id, ranges)
        }
    },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var includeCalendar by rememberSaveable { mutableStateOf(false) }
    var currentSnapshot by remember(snapshot) { mutableStateOf(snapshot) }
    var calendarError by remember { mutableStateOf(false) }
    var renderRetry by remember { mutableIntStateOf(0) }
    var calendarRetry by remember { mutableIntStateOf(0) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderedCalendar by remember { mutableStateOf(false) }
    var rendering by remember { mutableStateOf(true) }
    var renderFailed by remember { mutableStateOf(false) }
    var busyAction by remember { mutableStateOf<PosterBusyAction?>(null) }
    var feedback by remember { mutableStateOf<PosterFeedback?>(null) }

    // Clean up stale shared cache files off the main thread when opening the preview.
    LaunchedEffect(context) {
        withContext(Dispatchers.IO) {
            runCatching { StatisticsPosterStorage.cleanupStaleCache(context) }
        }
    }

    // If the user tapped Share before TravelCalendar scrolled into view, load its frozen month once off-main.
    LaunchedEffect(currentSnapshot.calendar.loaded, calendarRetry, loadCalendar) {
        if (currentSnapshot.calendar.loaded || loadCalendar == null) return@LaunchedEffect
        calendarError = false
        try {
            val totals = loadCalendar(currentSnapshot)
            val counts = totals
                .filterKeys { it in currentSnapshot.calendar.enabledEpochDays }
                .mapValues { it.value.count }
            val updated = currentSnapshot.copy(
                calendar = currentSnapshot.calendar.copy(
                    dayJourneyCounts = counts,
                    loaded = true,
                ),
            )
            currentSnapshot = updated
            onSnapshotUpdated(updated)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            calendarError = true
        }
    }

    // Render the 1080 px poster off the main thread whenever the frozen snapshot or calendar toggle changes.
    val waitingForCalendar = includeCalendar && !currentSnapshot.calendar.loaded
    LaunchedEffect(includeCalendar, waitingForCalendar, renderRetry) {
        if (waitingForCalendar) return@LaunchedEffect
        rendering = true
        renderFailed = false
        try {
            val bitmap = renderPoster(context, currentSnapshot, includeCalendar)
            renderedCalendar = includeCalendar
            renderedBitmap = bitmap
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            renderedBitmap = null
            renderFailed = true
        } finally {
            rendering = false
        }
    }

    val savedMessage = stringResource(R.string.poster_saved_to_gallery)
    val saveFailedMessage = stringResource(R.string.poster_save_failed)
    val shareFailedMessage = stringResource(R.string.poster_share_failed)
    val shareSubject = stringResource(R.string.poster_share_subject)
    val shareChooserTitle = stringResource(R.string.poster_share_chooser_title)
    val calendarFailedMessage = stringResource(R.string.poster_calendar_load_failed)

    fun canExport() = renderedCalendar == includeCalendar && !rendering && !renderFailed && renderedBitmap != null && busyAction == null &&
        (!includeCalendar || currentSnapshot.calendar.loaded)
    val canAct = canExport()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                renderFailed -> {
                    StateMessage(
                        title = stringResource(R.string.poster_generate_failed),
                        icon = AppIcons.warning,
                        actionLabel = stringResource(R.string.history_retry),
                        onAction = {
                            feedback = null
                            renderRetry++
                        },
                        modifier = Modifier.testTag("poster_render_error"),
                    )
                }
                renderedBitmap == null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.testTag("poster_loading"),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.poster_generating),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    val bitmap = requireNotNull(renderedBitmap)
                    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                    val aspectRatio = remember(bitmap) {
                        (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()).coerceAtLeast(0.1f)
                    }
                    val previewDescription = stringResource(R.string.poster_preview_description)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("poster_preview_frame"),
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = 4.dp,
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = previewDescription,
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(aspectRatio)
                                        .clip(RoundedCornerShape(18.dp))
                                        .testTag("poster_preview_image"),
                                )
                                if (rendering && !(waitingForCalendar && calendarError)) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.25f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val activeFeedback = feedback ?: if (includeCalendar && calendarError && !currentSnapshot.calendar.loaded) {
                        PosterFeedback(calendarFailedMessage, isError = true)
                    } else {
                        null
                    }
                    if (activeFeedback != null) {
                        PosterFeedbackBanner(activeFeedback)
                    }

                    val calendarLabel = stringResource(R.string.poster_include_calendar)
                    val toggleEnabled = busyAction == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .toggleable(
                                value = includeCalendar,
                                enabled = toggleEnabled,
                                role = Role.Switch,
                                onValueChange = { checked ->
                                    includeCalendar = checked
                                    feedback = null
                                    if (checked && calendarError && !currentSnapshot.calendar.loaded) {
                                        calendarRetry++
                                    }
                                },
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .testTag("poster_calendar_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = calendarLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.poster_include_calendar_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = includeCalendar,
                            onCheckedChange = null,
                            enabled = toggleEnabled,
                            modifier = Modifier.testTag("poster_calendar_switch"),
                        )
                    }

                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stackButtons = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.25f
                        val saveAction: () -> Unit = {
                            val bitmapToSave = renderedBitmap
                            if (canExport() && bitmapToSave != null) {
                                busyAction = PosterBusyAction.SAVING
                                feedback = null
                                scope.launch {
                                    try {
                                        val fileName = posterFileName(System.currentTimeMillis(), currentSnapshot.zone)
                                        savePoster(context, bitmapToSave, fileName)
                                        feedback = PosterFeedback(savedMessage, isError = false)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        feedback = PosterFeedback(saveFailedMessage, isError = true)
                                    } finally {
                                        busyAction = null
                                    }
                                }
                            }
                        }
                        val shareAction: () -> Unit = {
                            val bitmapToShare = renderedBitmap
                            if (canExport() && bitmapToShare != null) {
                                busyAction = PosterBusyAction.SHARING
                                feedback = null
                                scope.launch {
                                    try {
                                        val fileName = posterFileName(System.currentTimeMillis(), currentSnapshot.zone)
                                        sharePoster(context, bitmapToShare, fileName, shareSubject, shareChooserTitle)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: ActivityNotFoundException) {
                                        feedback = PosterFeedback(shareFailedMessage, isError = true)
                                    } catch (_: Exception) {
                                        feedback = PosterFeedback(shareFailedMessage, isError = true)
                                    } finally {
                                        busyAction = null
                                    }
                                }
                            }
                        }

                        if (stackButtons) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SharePosterButton(
                                    busy = busyAction == PosterBusyAction.SHARING,
                                    enabled = canAct,
                                    onClick = shareAction,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                SavePosterButton(
                                    busy = busyAction == PosterBusyAction.SAVING,
                                    enabled = canAct,
                                    onClick = saveAction,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SavePosterButton(
                                    busy = busyAction == PosterBusyAction.SAVING,
                                    enabled = canAct,
                                    onClick = saveAction,
                                    modifier = Modifier.weight(1f),
                                )
                                SharePosterButton(
                                    busy = busyAction == PosterBusyAction.SHARING,
                                    enabled = canAct,
                                    onClick = shareAction,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavePosterButton(
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("poster_save_button"),
    ) {
        Icon(AppIcons.download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (busy) R.string.poster_saving_image else R.string.poster_save_image))
    }
}

@Composable
private fun SharePosterButton(
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("poster_share_button"),
    ) {
        Icon(AppIcons.share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (busy) R.string.poster_preparing_share else R.string.poster_share))
    }
}

@Composable
private fun PosterFeedbackBanner(feedback: PosterFeedback) {
    val dark = LocalDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    val container = if (feedback.isError) {
        scheme.errorContainer
    } else if (dark) {
        SuccessContainerDark
    } else {
        SuccessContainerLight
    }
    val content = if (feedback.isError) {
        scheme.onErrorContainer
    } else if (dark) {
        OnSuccessContainerDark
    } else {
        OnSuccessContainerLight
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("poster_feedback_banner"),
        shape = RoundedCornerShape(12.dp),
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (feedback.isError) AppIcons.warning else AppIcons.success,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = feedback.message,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
