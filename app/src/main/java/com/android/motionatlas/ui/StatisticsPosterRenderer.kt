package com.android.motionatlas.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import com.android.motionatlas.R
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.ui.theme.DarkColorScheme
import com.android.motionatlas.ui.theme.LightColorScheme
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

internal const val POSTER_WIDTH_PX = 1080
internal const val MAX_POSTER_HEIGHT_PX = 4096
private const val POSTER_SCALE = 3f // 360 dp logical width at 3.0 px/dp

/**
 * Renders a standalone, social-ready 1080 px vertical PNG poster from an immutable
 * [StatisticsPosterSnapshot]. Designed to execute off the main thread (e.g. Dispatchers.Default)
 * without touching View hierarchies or screen capture APIs.
 */
internal object StatisticsPosterRenderer {
    fun render(
        context: Context,
        snapshot: StatisticsPosterSnapshot,
        includeCalendar: Boolean,
        locale: Locale = Locale.getDefault(),
    ): Bitmap {
        val resources = context.resources
        val scheme = if (snapshot.darkTheme) DarkColorScheme else LightColorScheme
        val brandBg = ContextCompat.getDrawable(context, R.drawable.ic_launcher_background)?.mutate()
        val brandFg = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)?.mutate()
        val session = PosterDrawSession(
            resources = resources,
            scheme = scheme,
            snapshot = snapshot,
            includeCalendar = includeCalendar,
            locale = locale,
            brandBg = brandBg,
            brandFg = brandFg,
        )
        val contentHeight = session.layoutAndDraw(canvas = null)
        val measuredHeight = contentHeight.coerceIn(dp(240f).toInt(), MAX_POSTER_HEIGHT_PX)
        val bitmap = try {
            createBitmap(POSTER_WIDTH_PX, measuredHeight, Bitmap.Config.ARGB_8888)
        } catch (oom: OutOfMemoryError) {
            throw IllegalStateException("Insufficient memory to allocate statistics poster bitmap.", oom)
        }
        try {
            val canvas = Canvas(bitmap)
            if (contentHeight > measuredHeight) {
                // Fit the entire layout, including the footer, inside the bitmap budget.
                val scale = measuredHeight.toFloat() / contentHeight
                canvas.scale(scale, scale, POSTER_WIDTH_PX / 2f, 0f)
            }
            session.layoutAndDraw(canvas = canvas)
            return bitmap
        } catch (failure: Throwable) {
            bitmap.recycle()
            throw failure
        }
    }
}

private class PosterDrawSession(
    private val resources: android.content.res.Resources,
    private val scheme: ColorScheme,
    private val snapshot: StatisticsPosterSnapshot,
    private val includeCalendar: Boolean,
    private val locale: Locale,
    private val brandBg: Drawable?,
    private val brandFg: Drawable?,
) {
    private val dark = snapshot.darkTheme
    private val marginX = dp(24f)
    private val contentWidth = POSTER_WIDTH_PX - marginX * 2f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val normalTypeface = Typeface.create(Typeface.DEFAULT, 400, false)
    private val mediumTypeface = Typeface.create(Typeface.DEFAULT, 500, false)
    private val semiBoldTypeface = Typeface.create(Typeface.DEFAULT, 600, false)
    private val boldTypeface = Typeface.create(Typeface.DEFAULT, 700, false)

    fun layoutAndDraw(canvas: Canvas?): Int {
        if (canvas != null) {
            canvas.drawColor(scheme.background.toArgb())
        }
        var y = dp(28f)
        y = drawBrandHeader(canvas, y)
        y += dp(14f)
        y = drawFilterPills(canvas, y)
        y += dp(16f)
        y = drawHeroDistanceCard(canvas, y)
        y += dp(12f)
        y = drawSummaryMetricsRow(canvas, y)
        if (snapshot.incompleteCount > 0L) {
            y += dp(10f)
            y = drawIncompleteCoverageNote(canvas, y)
        }
        y = drawHighlightsOrEmpty(canvas, y)
        y += dp(20f)
        y = drawPassportSection(canvas, y)
        y += dp(20f)
        y = drawPersonalRecordsSection(canvas, y)
        if (includeCalendar) {
            y += dp(20f)
            y = drawCalendarSection(canvas, y)
        }
        if (snapshot.selectedMode == null && snapshot.modeRows.isNotEmpty()) {
            y += dp(20f)
            y = drawByTransportModeSection(canvas, y)
        }
        y += dp(22f)
        y = drawFooter(canvas, y)
        y += dp(26f)
        return ceil(y).toInt()
    }

    private fun drawBrandHeader(canvas: Canvas?, top: Float): Float {
        val badgeSize = dp(38f)
        val titlePaint = textPaint(sp(20f), semiBoldTypeface, scheme.onBackground)
        val subtitlePaint = textPaint(sp(12.5f), mediumTypeface, scheme.onSurfaceVariant)
        val textLeft = marginX + badgeSize + dp(12f)
        val textWidth = (contentWidth - badgeSize - dp(12f)).toInt()
        val titleLayout = staticLayout(resources.getString(R.string.app_name), titlePaint, textWidth)
        val subtitleLayout = staticLayout(resources.getString(R.string.poster_subtitle), subtitlePaint, textWidth)
        val textHeight = titleLayout.height + dp(2f) + subtitleLayout.height
        val rowHeight = max(badgeSize, textHeight)

        if (canvas != null) {
            val badgeTop = top + (rowHeight - badgeSize) / 2f
            drawBrandBadge(canvas, RectF(marginX, badgeTop, marginX + badgeSize, badgeTop + badgeSize), dp(10f))
            val textTop = top + (rowHeight - textHeight) / 2f
            drawLayout(canvas, titleLayout, textLeft, textTop)
            drawLayout(canvas, subtitleLayout, textLeft, textTop + titleLayout.height + dp(2f))
        }
        return top + rowHeight
    }

    private fun drawFilterPills(canvas: Canvas?, top: Float): Float {
        val modeLabel = snapshot.selectedMode?.let { resources.getString(it.label) }
            ?: resources.getString(R.string.atlas_all_modes)
        val periodLabel = resources.getString(snapshot.period.label)
        val dateRange = formatPosterDateRange(
            period = snapshot.period,
            window = snapshot.window,
            span = snapshot.span,
            nowUtcMillis = snapshot.capturedAtUtcMillis,
            zone = snapshot.zone,
            locale = locale,
        )
        val periodPillText = if (dateRange != null) {
            resources.getString(R.string.poster_period_with_dates, periodLabel, dateRange)
        } else {
            periodLabel
        }

        val pillPaint = textPaint(sp(12f), mediumTypeface, scheme.onSurface)
        val padH = dp(12f)
        val padV = dp(6f)
        val iconSize = dp(14f)
        val iconGap = dp(6f)
        val pillGap = dp(8f)

        val modeTextW = pillPaint.measureText(modeLabel)
        val modePillW = min(contentWidth, padH * 2f + iconSize + iconGap + modeTextW)
        val periodMaxTextW = (contentWidth - padH * 2f).toInt()
        val singleLinePeriodW = padH * 2f + pillPaint.measureText(periodPillText)
        val fitsSameLine = modePillW + pillGap + singleLinePeriodW <= contentWidth

        val modeTextLayout = staticLayout(
            modeLabel,
            pillPaint,
            (modePillW - padH * 2f - iconSize - iconGap).toInt().coerceAtLeast(1),
        )
        val modePillH = max(iconSize, modeTextLayout.height.toFloat()) + padV * 2f

        val periodPillW = if (fitsSameLine) singleLinePeriodW else min(contentWidth, singleLinePeriodW)
        val periodTextLayout = staticLayout(
            periodPillText,
            pillPaint,
            if (fitsSameLine) (periodPillW - padH * 2f).toInt().coerceAtLeast(1) else periodMaxTextW,
        )
        val periodPillH = periodTextLayout.height + padV * 2f

        val modeRect = RectF(marginX, top, marginX + modePillW, top + modePillH)
        val periodRect = if (fitsSameLine) {
            val h = max(modePillH, periodPillH)
            modeRect.bottom = top + h
            RectF(modeRect.right + pillGap, top, modeRect.right + pillGap + periodPillW, top + h)
        } else {
            val secondTop = modeRect.bottom + pillGap
            RectF(marginX, secondTop, marginX + periodPillW, secondTop + periodPillH)
        }

        if (canvas != null) {
            val pillBg = scheme.surfaceContainerHigh.toArgb()
            val pillBorder = scheme.outlineVariant.toArgb()
            drawRoundedCard(canvas, modeRect, modeRect.height() / 2f, pillBg, pillBorder)
            val modeTint = snapshot.selectedMode?.let { routeColor(it.id, dark) } ?: scheme.primary
            val iconTop = modeRect.centerY() - iconSize / 2f
            drawIcon(
                canvas = canvas,
                icon = snapshot.selectedMode?.toPosterIcon() ?: PosterIcon.STATISTICS,
                bounds = RectF(modeRect.left + padH, iconTop, modeRect.left + padH + iconSize, iconTop + iconSize),
                color = modeTint.toArgb(),
            )
            drawLayout(
                canvas,
                modeTextLayout,
                modeRect.left + padH + iconSize + iconGap,
                modeRect.centerY() - modeTextLayout.height / 2f,
            )

            drawRoundedCard(canvas, periodRect, dp(14f), pillBg, pillBorder)
            drawLayout(
                canvas,
                periodTextLayout,
                periodRect.left + padH,
                periodRect.centerY() - periodTextLayout.height / 2f,
            )
        }
        return periodRect.bottom
    }

    private fun drawHeroDistanceCard(canvas: Canvas?, top: Float): Float {
        val pad = dp(20f)
        val leftColumnWidth = contentWidth * 0.54f
        val textMaxWidth = (leftColumnWidth - pad - dp(4f)).toInt().coerceAtLeast(1)

        val labelText = resources.getString(R.string.statistics_distance)
        val distanceText = formatDistanceResource(resources, snapshot.measuredDistanceMeters, snapshot.distanceUnit, locale)
        val countText = formatJourneyCountResource(resources, snapshot.journeyCount)

        val labelPaint = textPaint(sp(13.5f), mediumTypeface, scheme.onPrimaryContainer.copy(alpha = 0.85f))
        val distancePaint = fitSingleLinePaint(
            text = distanceText,
            maxWidthPx = textMaxWidth.toFloat(),
            preferredSp = 31f,
            minSp = 20f,
            typeface = semiBoldTypeface,
            color = scheme.onPrimaryContainer,
            tabular = true,
        )
        val countPaint = textPaint(sp(15.5f), mediumTypeface, scheme.onPrimaryContainer)

        val labelLayout = staticLayout(labelText, labelPaint, textMaxWidth)
        val distanceLayout = staticLayout(distanceText, distancePaint, textMaxWidth)
        val countLayout = staticLayout(countText, countPaint, textMaxWidth)

        val textBlockHeight = labelLayout.height + dp(6f) + distanceLayout.height + dp(8f) + countLayout.height
        val sceneWidth = contentWidth * 0.46f
        val sceneHeight = sceneWidth * 0.75f // 4:3 aspect ratio matching JourneyScene
        val cardHeight = max(textBlockHeight + pad * 2f, sceneHeight + dp(12f))
        val rect = RectF(marginX, top, marginX + contentWidth, top + cardHeight)

        if (canvas != null) {
            val radius = dp(18f)
            val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
            canvas.withClip(clipPath) {
                fillPaint.color = scheme.primaryContainer.toArgb()
                drawRect(rect, fillPaint)

                // Draw static JourneyScene in trailing 46% aligned bottom-end.
                val sceneLeft = rect.right - sceneWidth
                val sceneTop = rect.bottom - sceneHeight
                drawJourneyScene(
                    canvas = this,
                    mode = snapshot.sceneMode,
                    night = dark,
                    left = sceneLeft,
                    top = sceneTop,
                    width = sceneWidth,
                )

                val textStartY = rect.top + (cardHeight - textBlockHeight) / 2f
                drawLayout(this, labelLayout, rect.left + pad, textStartY)
                drawLayout(this, distanceLayout, rect.left + pad, textStartY + labelLayout.height + dp(6f))
                drawLayout(
                    this,
                    countLayout,
                    rect.left + pad,
                    textStartY + labelLayout.height + dp(6f) + distanceLayout.height + dp(8f),
                )
            }
        }
        return rect.bottom
    }

    private fun drawSummaryMetricsRow(canvas: Canvas?, top: Float): Float {
        val gap = dp(12f)
        val cardWidth = (contentWidth - gap) / 2f
        val pad = dp(16f)
        val textWidth = (cardWidth - pad * 2f).toInt().coerceAtLeast(1)

        val timeLabel = resources.getString(R.string.statistics_total_time)
        val timeValue = formatDurationResource(resources, snapshot.recordedDurationNanos)
        val longestLabel = resources.getString(R.string.statistics_longest)
        val longestValue = formatDistanceResource(resources, snapshot.longestDistanceMeters, snapshot.distanceUnit, locale)

        val labelPaint = textPaint(sp(12f), mediumTypeface, scheme.onSurfaceVariant)
        val timeValuePaint = fitSingleLinePaint(timeValue, textWidth.toFloat(), 22f, 15f, semiBoldTypeface, scheme.onSurface, tabular = true)
        val longestValuePaint = fitSingleLinePaint(longestValue, textWidth.toFloat(), 22f, 15f, semiBoldTypeface, scheme.onSurface, tabular = true)

        val timeLabelLayout = staticLayout(timeLabel, labelPaint, textWidth)
        val timeValueLayout = staticLayout(timeValue, timeValuePaint, textWidth)
        val longestLabelLayout = staticLayout(longestLabel, labelPaint, textWidth)
        val longestValueLayout = staticLayout(longestValue, longestValuePaint, textWidth)

        val leftContentH = timeLabelLayout.height + dp(6f) + timeValueLayout.height
        val rightContentH = longestLabelLayout.height + dp(6f) + longestValueLayout.height
        val cardHeight = max(leftContentH, rightContentH) + pad * 2f

        val leftRect = RectF(marginX, top, marginX + cardWidth, top + cardHeight)
        val rightRect = RectF(leftRect.right + gap, top, marginX + contentWidth, top + cardHeight)

        if (canvas != null) {
            drawRoundedCard(canvas, leftRect, dp(16f), scheme.surface.toArgb(), scheme.outlineVariant.toArgb())
            drawLayout(canvas, timeLabelLayout, leftRect.left + pad, leftRect.top + pad)
            drawLayout(canvas, timeValueLayout, leftRect.left + pad, leftRect.top + pad + timeLabelLayout.height + dp(6f))

            drawRoundedCard(canvas, rightRect, dp(16f), scheme.surface.toArgb(), scheme.outlineVariant.toArgb())
            drawLayout(canvas, longestLabelLayout, rightRect.left + pad, rightRect.top + pad)
            drawLayout(canvas, longestValueLayout, rightRect.left + pad, rightRect.top + pad + longestLabelLayout.height + dp(6f))
        }
        return top + cardHeight
    }

    private fun drawIncompleteCoverageNote(canvas: Canvas?, top: Float): Float {
        val count = snapshot.incompleteCount
        val text = resources.getQuantityString(
            R.plurals.statistics_incomplete,
            count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            count,
        )
        val iconSize = dp(15f)
        val gap = dp(7f)
        val paint = textPaint(sp(12f), normalTypeface, scheme.onSurfaceVariant)
        val layout = staticLayout(text, paint, (contentWidth - iconSize - gap).toInt().coerceAtLeast(1))
        val height = max(iconSize, layout.height.toFloat())
        if (canvas != null) {
            val iconTop = top + (layout.getLineBaseline(0) - iconSize * 0.78f).coerceAtLeast(0f)
            drawIcon(
                canvas = canvas,
                icon = PosterIcon.INFO,
                bounds = RectF(marginX, iconTop, marginX + iconSize, iconTop + iconSize),
                color = scheme.onSurfaceVariant.toArgb(),
            )
            drawLayout(canvas, layout, marginX + iconSize + gap, top)
        }
        return top + height
    }

    private fun drawHighlightsOrEmpty(canvas: Canvas?, top: Float): Float {
        if (snapshot.empty) {
            val startY = top + dp(14f)
            val padH = dp(16f)
            val padV = dp(13f)
            val text = resources.getString(
                if (snapshot.filtered) R.string.statistics_empty else R.string.statistics_empty_all,
            )
            val paint = textPaint(sp(13.5f), normalTypeface, scheme.onSurfaceVariant)
            val layout = staticLayout(text, paint, (contentWidth - padH * 2f).toInt().coerceAtLeast(1))
            val rect = RectF(marginX, startY, marginX + contentWidth, startY + layout.height + padV * 2f)
            if (canvas != null) {
                drawRoundedCard(canvas, rect, dp(14f), scheme.surfaceContainerLow.toArgb(), scheme.outlineVariant.toArgb())
                drawLayout(canvas, layout, rect.left + padH, rect.top + padV)
            }
            return rect.bottom
        }

        val highlightText = formatHighlightResource(resources, snapshot.highlight, snapshot.distanceUnit, locale) ?: return top
        var y = top + dp(20f)
        y = drawSectionTitle(canvas, y, resources.getString(R.string.stats_highlights), subtitle = null)
        y += dp(8f)

        val spannable = SpannableStringBuilder(highlightText)
        for (mode in TransportMode.entries) {
            val name = resources.getString(mode.label)
            val idx = highlightText.indexOf(name, ignoreCase = true)
            if (idx >= 0) {
                spannable.setSpan(
                    ForegroundColorSpan(routeColor(mode.id, dark).toArgb()),
                    idx,
                    idx + name.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                spannable.setSpan(
                    StyleSpan(Typeface.BOLD),
                    idx,
                    idx + name.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
        val pad = dp(16f)
        val bodyPaint = textPaint(sp(15f), normalTypeface, scheme.onSurface)
        val layout = staticLayout(spannable, bodyPaint, (contentWidth - pad * 2f).toInt().coerceAtLeast(1), lineSpacingMultiplier = 1.25f)
        val rect = RectF(marginX, y, marginX + contentWidth, y + layout.height + pad * 2f)
        if (canvas != null) {
            drawRoundedCard(canvas, rect, dp(16f), scheme.surface.toArgb(), scheme.outlineVariant.toArgb())
            drawLayout(canvas, layout, rect.left + pad, rect.top + pad)
        }
        return rect.bottom
    }

    private fun drawPassportSection(canvas: Canvas?, top: Float): Float {
        val modes = TransportMode.entries
        val earnedCount = modes.count { it.id in snapshot.earnedModeIds }
        val subtitle = listOfNotNull(
            resources.getString(R.string.stats_stamp_count, earnedCount, modes.size),
            if (snapshot.filtered) resources.getString(R.string.stats_lifetime) else null,
        ).joinToString(" · ")
        var y = drawSectionTitle(canvas, top, resources.getString(R.string.stats_passport), subtitle = subtitle)
        y += dp(10f)

        val gap = dp(8f)
        val stampW = (contentWidth - gap * 3f) / 4f
        val stampH = dp(92f)
        val cornerR = dp(12f)
        val dashInset = dp(5f)
        val dashCornerR = dp(8f)

        val modeTitlePaint = textPaint(sp(13f), mediumTypeface, scheme.onSurface)
        val statusPaint = textPaint(sp(10.5f), mediumTypeface, scheme.onSurface)

        if (canvas != null) {
            modes.forEachIndexed { index, mode ->
                val earned = mode.id in snapshot.earnedModeIds
                val tint = if (earned) routeColor(mode.id, dark) else scheme.onSurfaceVariant
                val left = marginX + index * (stampW + gap)
                val rect = RectF(left, y, left + stampW, y + stampH)

                fillPaint.color = tint.copy(alpha = if (earned) 0.09f else 0.04f).toArgb()
                canvas.drawRoundRect(rect, cornerR, cornerR, fillPaint)

                strokePaint.color = tint.copy(alpha = 0.65f).toArgb()
                strokePaint.strokeWidth = dp(1f)
                strokePaint.pathEffect = DashPathEffect(floatArrayOf(dp(3f), dp(3f)), 0f)
                canvas.drawRoundRect(
                    RectF(rect.left + dashInset, rect.top + dashInset, rect.right - dashInset, rect.bottom - dashInset),
                    dashCornerR,
                    dashCornerR,
                    strokePaint,
                )
                strokePaint.pathEffect = null

                val iconSize = dp(28f)
                val iconTop = rect.top + dp(14f)
                drawIcon(
                    canvas = canvas,
                    icon = mode.toPosterIcon(),
                    bounds = RectF(rect.centerX() - iconSize / 2f, iconTop, rect.centerX() + iconSize / 2f, iconTop + iconSize),
                    color = tint.toArgb(),
                )

                val modeLabel = resources.getString(mode.label)
                modeTitlePaint.color = tint.toArgb()
                val labelW = modeTitlePaint.measureText(modeLabel)
                val labelBaseline = iconTop + iconSize + dp(16f)
                canvas.drawText(modeLabel, rect.centerX() - labelW / 2f, labelBaseline, modeTitlePaint)

                val statusText = resources.getString(if (earned) R.string.stats_earned else R.string.stats_locked)
                statusPaint.color = tint.toArgb()
                val badgeIconSize = dp(11f)
                val statusTextW = statusPaint.measureText(statusText)
                val rowW = badgeIconSize + dp(3f) + statusTextW
                val rowStartX = rect.centerX() - rowW / 2f
                val statusBaseline = labelBaseline + dp(16f)
                val statusIconTop = statusBaseline - badgeIconSize * 0.85f
                drawIcon(
                    canvas = canvas,
                    icon = if (earned) PosterIcon.CHECK else PosterIcon.LOCK,
                    bounds = RectF(rowStartX, statusIconTop, rowStartX + badgeIconSize, statusIconTop + badgeIconSize),
                    color = tint.toArgb(),
                )
                canvas.drawText(statusText, rowStartX + badgeIconSize + dp(3f), statusBaseline, statusPaint)
            }
        }
        return y + stampH
    }

    private fun drawPersonalRecordsSection(canvas: Canvas?, top: Float): Float {
        val subtitle = if (snapshot.filtered) resources.getString(R.string.stats_selection) else null
        var y = drawSectionTitle(canvas, top, resources.getString(R.string.stats_records), subtitle = subtitle)
        y += dp(10f)

        data class RowSpec(
            val icon: PosterIcon,
            val title: String,
            val modeId: String?,
            val value: String,
        )

        val rows = listOf(
            RowSpec(
                icon = PosterIcon.ATLAS,
                title = resources.getString(R.string.statistics_longest),
                modeId = snapshot.longestRecord.modeId,
                value = formatDistanceResource(resources, snapshot.longestRecord.distanceMeters, snapshot.distanceUnit, locale),
            ),
            RowSpec(
                icon = PosterIcon.LIVE,
                title = resources.getString(R.string.recording_top_speed_label),
                modeId = snapshot.fastestRecord.modeId,
                value = formatSpeedResource(resources, snapshot.fastestRecord.speedMetersPerSecond, snapshot.fastestRecord.speedUnit),
            ),
            RowSpec(
                icon = PosterIcon.JOURNEYS,
                title = resources.getString(R.string.stats_duration),
                modeId = snapshot.durationRecord.modeId,
                value = snapshot.durationRecord.durationNanos?.let { formatDurationResource(resources, it) }
                    ?: resources.getString(R.string.statistics_distance_unavailable),
            ),
        )

        val padH = dp(16f)
        val padV = dp(13f)
        val iconSize = dp(22f)
        val iconGap = dp(12f)
        val valueGap = dp(12f)
        val dividerH = dp(1f)

        val titlePaint = textPaint(sp(14f), mediumTypeface, scheme.onSurface)

        data class MeasuredRow(
            val spec: RowSpec,
            val titleLayout: StaticLayout,
            val modeLayout: StaticLayout?,
            val valuePaint: TextPaint,
            val height: Float,
        )

        val measured = rows.map { row ->
            val maxValueW = contentWidth * 0.38f
            val valuePaint = fitSingleLinePaint(row.value, maxValueW, 14.5f, 11.5f, semiBoldTypeface, scheme.onSurface, tabular = true)
            val actualValueW = valuePaint.measureText(row.value)
            val leftTextW = (contentWidth - padH * 2f - iconSize - iconGap - actualValueW - valueGap).toInt().coerceAtLeast(1)
            val titleLayout = staticLayout(row.title, titlePaint, leftTextW)
            val modeLayout = row.modeId?.let { id ->
                val p = textPaint(sp(12f), mediumTypeface, routeColor(id, dark))
                staticLayout(formatModeNameResource(resources, id), p, leftTextW)
            }
            val textH = titleLayout.height + (modeLayout?.let { dp(2f) + it.height } ?: 0f)
            val rowH = max(iconSize, textH) + padV * 2f
            MeasuredRow(row, titleLayout, modeLayout, valuePaint, rowH)
        }

        val totalH = measured.sumOf { it.height.toDouble() }.toFloat() + dividerH * (measured.size - 1)
        val cardRect = RectF(marginX, y, marginX + contentWidth, y + totalH)

        if (canvas != null) {
            drawRoundedCard(canvas, cardRect, dp(16f), scheme.surface.toArgb(), scheme.outlineVariant.toArgb())
            var rowY = cardRect.top
            measured.forEachIndexed { index, row ->
                val rowCenterY = rowY + row.height / 2f
                drawIcon(
                    canvas = canvas,
                    icon = row.spec.icon,
                    bounds = RectF(
                        cardRect.left + padH,
                        rowCenterY - iconSize / 2f,
                        cardRect.left + padH + iconSize,
                        rowCenterY + iconSize / 2f,
                    ),
                    color = scheme.primary.toArgb(),
                )
                val textX = cardRect.left + padH + iconSize + iconGap
                val textH = row.titleLayout.height + (row.modeLayout?.let { dp(2f) + it.height } ?: 0f)
                val textTop = rowCenterY - textH / 2f
                drawLayout(canvas, row.titleLayout, textX, textTop)
                if (row.modeLayout != null) {
                    drawLayout(canvas, row.modeLayout, textX, textTop + row.titleLayout.height + dp(2f))
                }
                val valueW = row.valuePaint.measureText(row.spec.value)
                val fm = row.valuePaint.fontMetrics
                val valueBaseline = rowCenterY - (fm.ascent + fm.descent) / 2f
                canvas.drawText(row.spec.value, cardRect.right - padH - valueW, valueBaseline, row.valuePaint)

                rowY += row.height
                if (index < measured.lastIndex) {
                    fillPaint.color = scheme.outlineVariant.toArgb()
                    canvas.drawRect(cardRect.left + padH, rowY, cardRect.right - padH, rowY + dividerH, fillPaint)
                    rowY += dividerH
                }
            }
        }
        return cardRect.bottom
    }

    private fun drawCalendarSection(canvas: Canvas?, top: Float): Float {
        val cal = snapshot.calendar
        val yearMonth = cal.yearMonth
        val monthTitle = yearMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
        var y = drawSectionTitle(canvas, top, resources.getString(R.string.stats_calendar), subtitle = null)
        y += dp(10f)

        val padH = dp(14f)
        val padV = dp(16f)
        val monthPaint = textPaint(sp(15.5f), semiBoldTypeface, scheme.onSurface)
        val weekdayPaint = textPaint(sp(11.5f), mediumTypeface, scheme.onSurfaceVariant)
        val dayPaint = textPaint(sp(12.5f), mediumTypeface, scheme.onSurface, tabular = true)
        val legendPaint = textPaint(sp(11.5f), normalTypeface, scheme.onSurfaceVariant)

        val startOfWeek = WeekFields.of(locale).firstDayOfWeek
        val offset = (yearMonth.atDay(1).dayOfWeek.value - startOfWeek.value + 7) % 7
        val weeks = (offset + yearMonth.lengthOfMonth() + 6) / 7
        val innerW = contentWidth - padH * 2f
        val cellW = innerW / 7f
        val weekdayH = dp(24f)
        val cellH = dp(38f)

        val monthLayout = staticLayout(monthTitle, monthPaint, innerW.toInt(), Layout.Alignment.ALIGN_CENTER)
        val legendLayout = staticLayout(
            resources.getString(R.string.stats_legend),
            legendPaint,
            innerW.toInt(),
            Layout.Alignment.ALIGN_CENTER,
        )
        val activeDaysCount = cal.dayJourneyCounts.count { it.value > 0L }
        val emptyMonthLayout = if (activeDaysCount == 0) {
            staticLayout(
                resources.getString(R.string.stats_no_month),
                legendPaint,
                innerW.toInt(),
                Layout.Alignment.ALIGN_CENTER,
            )
        } else {
            null
        }

        val cardHeight = padV +
            monthLayout.height + dp(10f) +
            weekdayH + dp(4f) +
            weeks * cellH + dp(10f) +
            legendLayout.height +
            (emptyMonthLayout?.let { dp(6f) + it.height } ?: 0f) +
            padV
        val cardRect = RectF(marginX, y, marginX + contentWidth, y + cardHeight)

        if (canvas != null) {
            drawRoundedCard(canvas, cardRect, dp(16f), scheme.surface.toArgb(), scheme.outlineVariant.toArgb())
            var curY = cardRect.top + padV
            drawLayout(canvas, monthLayout, cardRect.left + padH, curY)
            curY += monthLayout.height + dp(10f)

            // Weekday header row.
            val wf = weekdayPaint.fontMetrics
            val weekdayBaseline = curY + weekdayH / 2f - (wf.ascent + wf.descent) / 2f
            for (col in 0 until 7) {
                val label = startOfWeek.plus(col.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale)
                val cx = cardRect.left + padH + col * cellW + cellW / 2f
                canvas.drawText(label, cx - weekdayPaint.measureText(label) / 2f, weekdayBaseline, weekdayPaint)
            }
            curY += weekdayH + dp(4f)

            // Calendar week rows.
            val df = dayPaint.fontMetrics
            val circleRadius = min(cellW, cellH) * 0.44f
            for (week in 0 until weeks) {
                for (col in 0 until 7) {
                    val dayNum = week * 7 + col - offset + 1
                    if (dayNum !in 1..yearMonth.lengthOfMonth()) continue
                    val day = yearMonth.atDay(dayNum)
                    val key = day.toEpochDay()
                    val active = key in cal.enabledEpochDays
                    val count = cal.dayJourneyCounts[key] ?: 0L
                    val cx = cardRect.left + padH + col * cellW + cellW / 2f
                    val cy = curY + week * cellH + cellH / 2f

                    if (count > 0L) {
                        fillPaint.color = scheme.primary.copy(alpha = 0.13f).toArgb()
                        canvas.drawCircle(cx, cy, circleRadius, fillPaint)
                    }
                    if (day == cal.today) {
                        strokePaint.color = scheme.primary.toArgb()
                        strokePaint.strokeWidth = dp(1.2f)
                        canvas.drawCircle(cx, cy, circleRadius, strokePaint)
                    }

                    dayPaint.color = if (active) {
                        scheme.onSurface.toArgb()
                    } else {
                        scheme.onSurface.copy(alpha = 0.35f).toArgb()
                    }
                    val numText = dayNum.toString()
                    val numBaseline = cy - dp(2f) - (df.ascent + df.descent) / 2f
                    canvas.drawText(numText, cx - dayPaint.measureText(numText) / 2f, numBaseline, dayPaint)

                    val dots = count.coerceAtMost(3L).toInt()
                    if (dots > 0) {
                        fillPaint.color = scheme.primary.toArgb()
                        val dotY = cy + dp(9.5f)
                        val dotR = dp(1.7f)
                        val dotSpacing = dp(5.5f)
                        for (d in 0 until dots) {
                            val dx = cx + (d - (dots - 1) / 2f) * dotSpacing
                            canvas.drawCircle(dx, dotY, dotR, fillPaint)
                        }
                    }
                }
            }
            curY += weeks * cellH + dp(10f)
            drawLayout(canvas, legendLayout, cardRect.left + padH, curY)
            if (emptyMonthLayout != null) {
                curY += legendLayout.height + dp(6f)
                drawLayout(canvas, emptyMonthLayout, cardRect.left + padH, curY)
            }
        }
        return cardRect.bottom
    }

    private fun drawByTransportModeSection(canvas: Canvas?, top: Float): Float {
        var y = drawSectionTitle(canvas, top, resources.getString(R.string.statistics_by_mode), subtitle = null)
        y += dp(10f)

        val rows = snapshot.modeRows
        val largestDistance = rows.maxOfOrNull { it.measuredDistanceMeters ?: 0.0 } ?: 0.0
        val pad = dp(16f)
        val iconSize = dp(22f)
        val iconGap = dp(12f)
        val rowGap = dp(14f)
        val barH = dp(6f)

        val titlePaint = textPaint(sp(14f), semiBoldTypeface, scheme.onSurface)
        val subPaint = textPaint(sp(12f), normalTypeface, scheme.onSurfaceVariant, tabular = true)

        data class MeasuredModeRow(
            val row: PosterModeRowSnapshot,
            val titleLayout: StaticLayout,
            val subLayout: StaticLayout,
            val valueText: String,
            val valuePaint: TextPaint,
            val headerHeight: Float,
            val hasBar: Boolean,
            val totalHeight: Float,
        )

        val measured = rows.map { row ->
            val valueText = formatDistanceResource(resources, row.measuredDistanceMeters, snapshot.distanceUnit, locale)
            val maxValueW = contentWidth * 0.34f
            val valuePaint = fitSingleLinePaint(valueText, maxValueW, 14f, 11.5f, semiBoldTypeface, scheme.onSurface, tabular = true)
            val actualValueW = valuePaint.measureText(valueText)
            val textW = (contentWidth - pad * 2f - iconSize - iconGap - actualValueW - dp(10f)).toInt().coerceAtLeast(1)
            val titleLayout = staticLayout(formatModeNameResource(resources, row.modeId), titlePaint, textW)
            val subText = listOf(
                formatJourneyCountResource(resources, row.journeyCount),
                formatDurationResource(resources, row.recordedDurationNanos),
            ).joinToString(" · ")
            val subLayout = staticLayout(subText, subPaint, textW)
            val headerH = max(iconSize, titleLayout.height + dp(2f) + subLayout.height)
            val hasBar = row.measuredDistanceMeters != null && largestDistance > 0.0
            val totalH = headerH + if (hasBar) dp(7f) + barH else 0f
            MeasuredModeRow(row, titleLayout, subLayout, valueText, valuePaint, headerH, hasBar, totalH)
        }

        val cardHeight = pad * 2f + measured.sumOf { it.totalHeight.toDouble() }.toFloat() + rowGap * (measured.size - 1)
        val cardRect = RectF(marginX, y, marginX + contentWidth, y + cardHeight)

        if (canvas != null) {
            drawRoundedCard(canvas, cardRect, dp(16f), scheme.surface.toArgb(), scheme.outlineVariant.toArgb())
            var rowY = cardRect.top + pad
            measured.forEachIndexed { index, item ->
                val modeColor = routeColor(item.row.modeId, dark).toArgb()
                val headerCenterY = rowY + item.headerHeight / 2f
                drawIcon(
                    canvas = canvas,
                    icon = transportModeOf(item.row.modeId)?.toPosterIcon() ?: PosterIcon.STATISTICS,
                    bounds = RectF(
                        cardRect.left + pad,
                        headerCenterY - iconSize / 2f,
                        cardRect.left + pad + iconSize,
                        headerCenterY + iconSize / 2f,
                    ),
                    color = modeColor,
                )
                val textX = cardRect.left + pad + iconSize + iconGap
                val textH = item.titleLayout.height + dp(2f) + item.subLayout.height
                val textTop = headerCenterY - textH / 2f
                drawLayout(canvas, item.titleLayout, textX, textTop)
                drawLayout(canvas, item.subLayout, textX, textTop + item.titleLayout.height + dp(2f))

                val valueW = item.valuePaint.measureText(item.valueText)
                val fm = item.valuePaint.fontMetrics
                canvas.drawText(
                    item.valueText,
                    cardRect.right - pad - valueW,
                    headerCenterY - (fm.ascent + fm.descent) / 2f,
                    item.valuePaint,
                )

                if (item.hasBar) {
                    val barTop = rowY + item.headerHeight + dp(7f)
                    val trackRect = RectF(cardRect.left + pad, barTop, cardRect.right - pad, barTop + barH)
                    val barRadius = barH / 2f
                    fillPaint.color = scheme.surfaceContainerHighest.toArgb()
                    canvas.drawRoundRect(trackRect, barRadius, barRadius, fillPaint)

                    val share = ((item.row.measuredDistanceMeters ?: 0.0) / largestDistance).toFloat().coerceIn(0f, 1f)
                    if (share > 0f) {
                        val fillWidth = max(barH, trackRect.width() * share)
                        val fillRect = RectF(trackRect.left, trackRect.top, min(trackRect.right, trackRect.left + fillWidth), trackRect.bottom)
                        fillPaint.color = modeColor
                        canvas.drawRoundRect(fillRect, barRadius, barRadius, fillPaint)
                    }
                }
                rowY += item.totalHeight + if (index < measured.lastIndex) rowGap else 0f
            }
        }
        return cardRect.bottom
    }

    private fun drawFooter(canvas: Canvas?, top: Float): Float {
        val dividerH = dp(1f)
        val badgeSize = dp(20f)
        val gap = dp(8f)
        val footerText = resources.getString(R.string.poster_footer_brand)
        val paint = textPaint(sp(12f), mediumTypeface, scheme.onSurfaceVariant)
        val textW = paint.measureText(footerText)
        val rowH = max(badgeSize, dp(18f))
        val rowTop = top + dividerH + dp(14f)

        if (canvas != null) {
            fillPaint.color = scheme.outlineVariant.toArgb()
            canvas.drawRect(marginX, top, marginX + contentWidth, top + dividerH, fillPaint)

            val totalW = badgeSize + gap + textW
            val startX = POSTER_WIDTH_PX / 2f - totalW / 2f
            val badgeTop = rowTop + (rowH - badgeSize) / 2f
            drawBrandBadge(canvas, RectF(startX, badgeTop, startX + badgeSize, badgeTop + badgeSize), dp(5.5f))

            val fm = paint.fontMetrics
            val baseline = rowTop + rowH / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(footerText, startX + badgeSize + gap, baseline, paint)
        }
        return rowTop + rowH
    }

    private fun drawSectionTitle(canvas: Canvas?, top: Float, title: String, subtitle: String?): Float {
        val titlePaint = textPaint(sp(18f), semiBoldTypeface, scheme.onBackground)
        val titleLayout = staticLayout(title, titlePaint, contentWidth.toInt())
        var bottom = top + titleLayout.height
        if (canvas != null) {
            drawLayout(canvas, titleLayout, marginX, top)
        }
        if (subtitle != null) {
            val subPaint = textPaint(sp(12.5f), normalTypeface, scheme.onSurfaceVariant)
            val subLayout = staticLayout(subtitle, subPaint, contentWidth.toInt())
            val subTop = bottom + dp(3f)
            if (canvas != null) {
                drawLayout(canvas, subLayout, marginX, subTop)
            }
            bottom = subTop + subLayout.height
        }
        return bottom
    }

    private fun drawRoundedCard(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        fillColor: Int,
        borderColor: Int,
    ) {
        fillPaint.color = fillColor
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        strokePaint.color = borderColor
        strokePaint.strokeWidth = dp(1f)
        strokePaint.pathEffect = null
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }

    private fun drawBrandBadge(canvas: Canvas, bounds: RectF, cornerRadius: Float) {
        val clip = Path().apply { addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW) }
        canvas.withClip(clip) {
            // Adaptive icons use a 108dp viewport with 72dp safe zone; inset slightly so the dial fills the badge.
            val inset = bounds.width() * 0.16f
            val left = (bounds.left - inset).toInt()
            val top = (bounds.top - inset).toInt()
            val right = (bounds.right + inset).toInt()
            val bottom = (bounds.bottom + inset).toInt()
            if (brandBg != null && brandFg != null) {
                brandBg.setBounds(left, top, right, bottom)
                brandBg.draw(this)
                brandFg.setBounds(left, top, right, bottom)
                brandFg.draw(this)
            } else {
                fillPaint.color = scheme.primary.toArgb()
                drawRect(bounds, fillPaint)
            }
        }
    }

    private fun drawJourneyScene(
        canvas: Canvas,
        mode: TransportMode?,
        night: Boolean,
        left: Float,
        top: Float,
        width: Float,
    ) {
        val spec = journeySceneSpec(mode, night)
        val scale = width / 200f
        val aircraftMatrix = Matrix().apply {
            setRotate(spec.rotationDegrees, spec.rotationPivotX, spec.rotationPivotY)
        }
        canvas.withSave {
            translate(left, top)
            scale(scale, scale)
            fillPaint.color = spec.celestialColor.toArgb()
            drawCircle(spec.celestialCenterX, spec.celestialCenterY, spec.celestialRadius, fillPaint)
            if (spec.stars.isNotEmpty()) {
                fillPaint.color = spec.starColor.toArgb()
                for ((x, y) in spec.stars) {
                    drawCircle(x, y, spec.starRadius, fillPaint)
                }
            }
            for (layer in spec.layers) {
                val path = PathParser.createPathFromPathData(layer.pathData) ?: continue
                if (layer.rotated) path.transform(aircraftMatrix)
                fillPaint.color = layer.color.toArgb()
                drawPath(path, fillPaint)
            }
        }
    }

    private fun drawIcon(canvas: Canvas, icon: PosterIcon, bounds: RectF, color: Int) {
        val scale = bounds.width() / 24f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            strokeWidth = 1.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.withSave {
            translate(bounds.left, bounds.top)
            scale(scale, scale)
            when (icon) {
                PosterIcon.ROAD -> {
                    drawLine(8f, 3f, 4f, 21f, paint)
                    drawLine(16f, 3f, 20f, 21f, paint)
                    drawLine(12f, 4f, 12f, 7f, paint)
                    drawLine(12f, 10f, 12f, 14f, paint)
                    drawLine(12f, 17f, 12f, 20f, paint)
                }
                PosterIcon.RAIL -> {
                    val body = Path().apply {
                        moveTo(6f, 17f); lineTo(6f, 6f); lineTo(8f, 3f); lineTo(16f, 3f); lineTo(18f, 6f); lineTo(18f, 17f); close()
                    }
                    drawPath(body, paint)
                    drawLine(6f, 11f, 18f, 11f, paint)
                    drawLine(9f, 17f, 7f, 21f, paint)
                    drawLine(15f, 17f, 17f, 21f, paint)
                    drawLine(9f, 14f, 10f, 14f, paint)
                    drawLine(14f, 14f, 15f, 14f, paint)
                }
                PosterIcon.AIR -> {
                    val plane = Path().apply {
                        moveTo(12f, 3f); lineTo(14f, 9f); lineTo(21f, 12f); lineTo(21f, 14f)
                        lineTo(14f, 13f); lineTo(14f, 18f); lineTo(17f, 20f); lineTo(17f, 21f)
                        lineTo(12f, 20f); lineTo(7f, 21f); lineTo(7f, 20f); lineTo(10f, 18f)
                        lineTo(10f, 13f); lineTo(3f, 14f); lineTo(3f, 12f); lineTo(10f, 9f); close()
                    }
                    drawPath(plane, paint)
                }
                PosterIcon.WATER -> {
                    val hull = Path().apply {
                        moveTo(4f, 13f); lineTo(20f, 13f); lineTo(17f, 18f); lineTo(7f, 18f); close()
                    }
                    drawPath(hull, paint)
                    val cabin = Path().apply {
                        moveTo(8f, 13f); lineTo(10f, 7f); lineTo(16f, 7f); lineTo(17f, 13f)
                    }
                    drawPath(cabin, paint)
                    drawLine(12f, 7f, 12f, 3f, paint)
                    val waves = Path().apply {
                        moveTo(3f, 21f); lineTo(6f, 20f); lineTo(9f, 21f); lineTo(12f, 20f)
                        lineTo(15f, 21f); lineTo(18f, 20f); lineTo(21f, 21f)
                    }
                    drawPath(waves, paint)
                }
                PosterIcon.ATLAS -> {
                    val map = Path().apply {
                        moveTo(3f, 5f); lineTo(9f, 3f); lineTo(15f, 5f); lineTo(21f, 3f)
                        lineTo(21f, 19f); lineTo(15f, 21f); lineTo(9f, 19f); lineTo(3f, 21f); close()
                    }
                    drawPath(map, paint)
                    drawLine(9f, 3f, 9f, 19f, paint)
                    drawLine(15f, 5f, 15f, 21f, paint)
                }
                PosterIcon.LIVE -> {
                    val arc = Path().apply {
                        moveTo(3f, 19f); cubicTo(3f, 8f, 21f, 8f, 21f, 19f)
                    }
                    drawPath(arc, paint)
                    drawLine(12f, 15f, 17f, 10f, paint)
                    drawLine(11f, 19f, 13f, 19f, paint)
                }
                PosterIcon.JOURNEYS -> {
                    drawRect(6f, 4f, 18f, 20f, paint)
                    drawLine(9f, 8f, 15f, 8f, paint)
                    drawLine(9f, 12f, 15f, 12f, paint)
                    drawLine(9f, 16f, 13f, 16f, paint)
                    drawLine(3f, 7f, 3f, 17f, paint)
                }
                PosterIcon.STATISTICS -> {
                    drawLine(4f, 20f, 20f, 20f, paint)
                    drawLine(6f, 16f, 6f, 11f, paint)
                    drawLine(12f, 16f, 12f, 5f, paint)
                    drawLine(18f, 16f, 18f, 8f, paint)
                }
                PosterIcon.CHECK -> {
                    val check = Path().apply {
                        moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7.5f)
                    }
                    drawPath(check, paint)
                }
                PosterIcon.LOCK -> {
                    paint.strokeWidth = 2.1f
                    drawArc(RectF(6f, 3f, 18f, 17f), 180f, 180f, false, paint)
                    drawRect(4.5f, 10.5f, 19.5f, 21f, paint)
                }
                PosterIcon.INFO -> {
                    drawCircle(12f, 12f, 9f, paint)
                    drawLine(12f, 11f, 12f, 16.5f, paint)
                    drawLine(12f, 7.5f, 12.1f, 7.5f, paint)
                }
            }
        }
    }

    private fun textPaint(
        sizePx: Float,
        typeface: Typeface,
        color: Color,
        tabular: Boolean = false,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sizePx
        this.typeface = typeface
        this.color = color.toArgb()
        if (tabular) fontFeatureSettings = "tnum"
    }

    private fun fitSingleLinePaint(
        text: String,
        maxWidthPx: Float,
        preferredSp: Float,
        minSp: Float,
        typeface: Typeface,
        color: Color,
        tabular: Boolean = false,
    ): TextPaint {
        var currentSp = preferredSp
        val paint = textPaint(sp(currentSp), typeface, color, tabular)
        while (currentSp > minSp && paint.measureText(text) > maxWidthPx) {
            currentSp = (currentSp - 1.5f).coerceAtLeast(minSp)
            paint.textSize = sp(currentSp)
        }
        return paint
    }

    private fun staticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        lineSpacingMultiplier: Float = 1.15f,
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
        .setAlignment(alignment)
        .setLineSpacing(0f, lineSpacingMultiplier)
        .setIncludePad(false)
        .build()

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.withSave {
            translate(x, y)
            layout.draw(this)
        }
    }
}

private enum class PosterIcon {
    ROAD,
    RAIL,
    AIR,
    WATER,
    ATLAS,
    LIVE,
    JOURNEYS,
    STATISTICS,
    CHECK,
    LOCK,
    INFO,
}

private fun TransportMode.toPosterIcon(): PosterIcon = when (this) {
    TransportMode.ROAD -> PosterIcon.ROAD
    TransportMode.RAIL -> PosterIcon.RAIL
    TransportMode.AIR -> PosterIcon.AIR
    TransportMode.WATER -> PosterIcon.WATER
}

private fun dp(value: Float): Float = value * POSTER_SCALE
private fun sp(value: Float): Float = value * POSTER_SCALE
