package com.android.motionatlas.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.android.motionatlas.ui.theme.NumericTextStyle
import com.android.motionatlas.ui.theme.OnSuccessContainerDark
import com.android.motionatlas.ui.theme.OnSuccessContainerLight
import com.android.motionatlas.ui.theme.OnWarningContainerDark
import com.android.motionatlas.ui.theme.OnWarningContainerLight
import com.android.motionatlas.ui.theme.SuccessContainerDark
import com.android.motionatlas.ui.theme.SuccessContainerLight
import com.android.motionatlas.ui.theme.WarningContainerDark
import com.android.motionatlas.ui.theme.WarningContainerLight
import com.android.motionatlas.ui.theme.LocalDarkTheme

internal enum class StatusTone { NEUTRAL, ACTIVE, SUCCESS, WARNING, ERROR }

@Composable
internal fun MetricPanel(label: String, value: String, modifier: Modifier = Modifier, valueTestTag: String? = null) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                modifier = Modifier.then(valueTestTag?.let { Modifier.testTag(it) } ?: Modifier),
                style = NumericTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun StatusBadge(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val dark = LocalDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        StatusTone.NEUTRAL -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        StatusTone.ACTIVE -> scheme.primaryContainer to scheme.onPrimaryContainer
        StatusTone.SUCCESS -> if (dark) SuccessContainerDark to OnSuccessContainerDark else SuccessContainerLight to OnSuccessContainerLight
        StatusTone.WARNING -> if (dark) WarningContainerDark to OnWarningContainerDark else WarningContainerLight to OnWarningContainerLight
        StatusTone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
    }
    Surface(modifier = modifier, shape = CircleShape, color = container, contentColor = content) {
        Row(
            Modifier.padding(
                horizontal = if (compact) 8.dp else 11.dp,
                vertical = if (compact) 5.dp else 7.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(if (compact) 6.dp else 7.dp).background(content, CircleShape))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = if (compact) 1 else Int.MAX_VALUE,
                softWrap = !compact,
            )
        }
    }
}

@Composable
internal fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
    )
}

@Composable
internal fun ContextualActions(
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(actionLabel) }
            if (secondaryLabel != null && onSecondary != null) {
                TextButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) { Text(secondaryLabel) }
            }
        }
    }
}

@Composable
internal fun StateMessage(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (body != null) {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}
