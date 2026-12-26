package app.expressiveclock.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.expressiveclock.core.PRAYER_OFFSET_MAX
import app.expressiveclock.core.PRAYER_OFFSET_MIN
import app.expressiveclock.core.PRAYER_OFFSET_STEP
import app.expressiveclock.core.PRE_ALERT_OFFSET_MAX
import app.expressiveclock.core.PRE_ALERT_OFFSET_MIN
import app.expressiveclock.core.formatPrayerOffset
import app.expressiveclock.core.snapPrayerOffset
import app.expressiveclock.core.snapPreAlertOffset
import kotlin.math.abs

private val SteppedTrackHeight = 16.dp
private val SteppedThumbWidth = 4.5.dp
private val SteppedThumbHeight = 36.dp
private val SteppedThumbGap = 8.dp
private val SteppedInnerRadius = 3.dp
private val SteppedDotRadius = 2.dp

private const val STEP_COUNT = (PRAYER_OFFSET_MAX - PRAYER_OFFSET_MIN) / PRAYER_OFFSET_STEP
private const val INTERMEDIATE_STEPS = STEP_COUNT - 1
private const val PRE_ALERT_STEP_COUNT = (PRE_ALERT_OFFSET_MAX - PRE_ALERT_OFFSET_MIN) / PRAYER_OFFSET_STEP
private const val PRE_ALERT_INTERMEDIATE_STEPS = PRE_ALERT_STEP_COUNT - 1

private data class SteppedTrackColors(
    val activeTrack: Color,
    val inactiveTrack: Color,
    val activeDot: Color,
    val inactiveDot: Color,
    val thumb: Color,
)

@Composable
private fun rememberSteppedTrackColors(): SteppedTrackColors {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val inactive = if (isDark) {
        scheme.surfaceContainerHighest
    } else {
        // High-contrast muted neutral track matching the M3 Expressive stepped slider look.
        lerp(scheme.surface, scheme.onSurfaceVariant, 0.80f)
    }
    val activeDot = if (isDark) scheme.onPrimary else inactive
    return SteppedTrackColors(
        activeTrack = scheme.primary,
        inactiveTrack = inactive,
        activeDot = activeDot,
        inactiveDot = scheme.primary,
        thumb = scheme.primary,
    )
}

/**
 * M3 Expressive single-thumb stepped slider from -30 min to 0 min (5-minute stops)
 * matching the thick dotted capsule track and tall vertical pill thumb visual style.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpressiveSteppedOffsetSlider(
    minutes: Int,
    onMinutesChange: (Int) -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    onPreviewChange: ((Int) -> Unit)? = null,
) {
    val colors = rememberSteppedTrackColors()
    val haptic = LocalHapticFeedback.current
    var dragMinutes by remember { mutableStateOf<Int?>(null) }
    val displayMinutes = dragMinutes ?: snapPreAlertOffset(minutes)

    val sliderState = remember {
        SliderState(
            value = displayMinutes.toFloat(),
            steps = PRE_ALERT_INTERMEDIATE_STEPS,
            valueRange = PRE_ALERT_OFFSET_MIN.toFloat()..PRE_ALERT_OFFSET_MAX.toFloat(),
        )
    }
    sliderState.value = displayMinutes.toFloat()
    sliderState.onValueChange = { raw ->
        val snapped = snapPreAlertOffset(raw)
        if (snapped != displayMinutes) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        dragMinutes = snapped
        onPreviewChange?.invoke(snapped)
    }
    sliderState.onValueChangeFinished = {
        val committed = dragMinutes
        dragMinutes = null
        if (committed != null) {
            onMinutesChange(committed)
        }
    }

    val span = (PRE_ALERT_OFFSET_MAX - PRE_ALERT_OFFSET_MIN).toFloat()

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            state = sliderState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .let { if (testTag != null) it.testTag(testTag) else it }
                .semantics {
                    contentDescription = accessibilityLabel
                    stateDescription = formatPrayerOffset(displayMinutes)
                },
            thumb = {
                Box(
                    modifier = Modifier
                        .width(SteppedThumbWidth)
                        .height(SteppedThumbHeight)
                        .background(colors.thumb, CircleShape),
                )
            },
            track = { state ->
                val fraction = ((state.value - PRE_ALERT_OFFSET_MIN) / span).coerceIn(0f, 1f)
                SteppedSingleTrack(
                    fraction = fraction,
                    stepCount = PRE_ALERT_STEP_COUNT,
                    colors = colors,
                )
            },
        )
        SteppedOffsetAxisLabels(startLabel = "-30 min", middleLabel = "-15 min", endLabel = "0")
    }
}

/**
 * M3 Expressive two-thumb stepped range slider from -30 min to +30 min (5-minute stops)
 * for configuring a Do Not Disturb window relative to prayer time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpressiveSteppedOffsetRangeSlider(
    startMinutes: Int,
    endMinutes: Int,
    onRangeChange: (startMinutes: Int, endMinutes: Int) -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    onPreviewChange: ((startMinutes: Int, endMinutes: Int) -> Unit)? = null,
) {
    val colors = rememberSteppedTrackColors()
    val haptic = LocalHapticFeedback.current
    var dragRange by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val safeStart = snapPrayerOffset(startMinutes).coerceAtMost(PRAYER_OFFSET_MAX - PRAYER_OFFSET_STEP)
    val safeEnd = snapPrayerOffset(endMinutes).coerceIn(safeStart + PRAYER_OFFSET_STEP, PRAYER_OFFSET_MAX)
    val (displayStart, displayEnd) = dragRange ?: (safeStart to safeEnd)
    val span = (PRAYER_OFFSET_MAX - PRAYER_OFFSET_MIN).toFloat()

    Column(modifier = modifier.fillMaxWidth()) {
        RangeSlider(
            value = displayStart.toFloat()..displayEnd.toFloat(),
            onValueChange = { range ->
                var nextStart = snapPrayerOffset(range.start)
                var nextEnd = snapPrayerOffset(range.endInclusive)
                if (nextEnd - nextStart < PRAYER_OFFSET_STEP) {
                    if (nextStart != displayStart) {
                        nextEnd = (nextStart + PRAYER_OFFSET_STEP).coerceAtMost(PRAYER_OFFSET_MAX)
                        nextStart = nextEnd - PRAYER_OFFSET_STEP
                    } else {
                        nextStart = (nextEnd - PRAYER_OFFSET_STEP).coerceAtLeast(PRAYER_OFFSET_MIN)
                        nextEnd = nextStart + PRAYER_OFFSET_STEP
                    }
                }
                if (nextStart != displayStart || nextEnd != displayEnd) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                dragRange = nextStart to nextEnd
                onPreviewChange?.invoke(nextStart, nextEnd)
            },
            valueRange = PRAYER_OFFSET_MIN.toFloat()..PRAYER_OFFSET_MAX.toFloat(),
            steps = INTERMEDIATE_STEPS,
            onValueChangeFinished = {
                val committed = dragRange
                dragRange = null
                if (committed != null) {
                    onRangeChange(committed.first, committed.second)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .let { if (testTag != null) it.testTag(testTag) else it }
                .semantics {
                    contentDescription = accessibilityLabel
                    stateDescription = "${formatPrayerOffset(displayStart)} to ${formatPrayerOffset(displayEnd)}"
                },
            startThumb = {
                Box(
                    modifier = Modifier
                        .width(SteppedThumbWidth)
                        .height(SteppedThumbHeight)
                        .background(colors.thumb, CircleShape),
                )
            },
            endThumb = {
                Box(
                    modifier = Modifier
                        .width(SteppedThumbWidth)
                        .height(SteppedThumbHeight)
                        .background(colors.thumb, CircleShape),
                )
            },
            track = { state ->
                val startFraction = ((state.activeRangeStart - PRAYER_OFFSET_MIN) / span).coerceIn(0f, 1f)
                val endFraction = ((state.activeRangeEnd - PRAYER_OFFSET_MIN) / span).coerceIn(startFraction, 1f)
                SteppedRangeTrack(
                    startFraction = startFraction,
                    endFraction = endFraction,
                    colors = colors,
                )
            },
        )
        SteppedOffsetAxisLabels()
    }
}

@Composable
private fun SteppedSingleTrack(
    fraction: Float,
    stepCount: Int,
    colors: SteppedTrackColors,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(SteppedTrackHeight),
    ) {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val h = size.height
        val outerR = h / 2f
        val innerR = SteppedInnerRadius.toPx()
        val gap = SteppedThumbGap.toPx()
        val dotR = SteppedDotRadius.toPx()
        val minSegment = 2.dp.toPx()
        val thumbX = size.width * (if (rtl) 1f - fraction else fraction)

        val leftPath = Path()
        val rightPath = Path()

        // Left segment
        val leftRight = thumbX - gap
        if (leftRight >= minSegment) {
            leftPath.addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = leftRight,
                    bottom = h,
                    topLeftCornerRadius = CornerRadius(outerR),
                    bottomLeftCornerRadius = CornerRadius(outerR),
                    topRightCornerRadius = CornerRadius(innerR),
                    bottomRightCornerRadius = CornerRadius(innerR),
                ),
            )
            drawPath(leftPath, color = if (!rtl) colors.activeTrack else colors.inactiveTrack)
        }

        // Right segment
        val rightLeft = thumbX + gap
        if (size.width - rightLeft >= minSegment) {
            rightPath.addRoundRect(
                RoundRect(
                    left = rightLeft,
                    top = 0f,
                    right = size.width,
                    bottom = h,
                    topLeftCornerRadius = CornerRadius(innerR),
                    bottomLeftCornerRadius = CornerRadius(innerR),
                    topRightCornerRadius = CornerRadius(outerR),
                    bottomRightCornerRadius = CornerRadius(outerR),
                ),
            )
            drawPath(rightPath, color = if (rtl) colors.activeTrack else colors.inactiveTrack)
        }

        // Step stop dots centered inside the outer caps and evenly distributed across all stops.
        val usableWidth = (size.width - 2f * outerR).coerceAtLeast(0f)
        for (i in 0..stepCount) {
            val dotX = outerR + usableWidth * (i / stepCount.toFloat())
            if (abs(dotX - thumbX) < gap + dotR + 0.5.dp.toPx()) continue
            val isActive = (dotX < thumbX) != rtl
            drawCircle(
                color = if (isActive) colors.activeDot else colors.inactiveDot,
                radius = dotR,
                center = androidx.compose.ui.geometry.Offset(dotX, h / 2f),
            )
        }
    }
}

@Composable
private fun SteppedRangeTrack(
    startFraction: Float,
    endFraction: Float,
    colors: SteppedTrackColors,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(SteppedTrackHeight),
    ) {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val h = size.height
        val outerR = h / 2f
        val innerR = SteppedInnerRadius.toPx()
        val gap = SteppedThumbGap.toPx()
        val dotR = SteppedDotRadius.toPx()
        val minSegment = 2.dp.toPx()

        val rawStartX = size.width * (if (rtl) 1f - startFraction else startFraction)
        val rawEndX = size.width * (if (rtl) 1f - endFraction else endFraction)
        val leftThumbX = minOf(rawStartX, rawEndX)
        val rightThumbX = maxOf(rawStartX, rawEndX)

        fun drawSegment(left: Float, right: Float, leftR: Float, rightR: Float, color: Color) {
            if (right - left < minSegment) return
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = left,
                        top = 0f,
                        right = right,
                        bottom = h,
                        topLeftCornerRadius = CornerRadius(leftR),
                        bottomLeftCornerRadius = CornerRadius(leftR),
                        topRightCornerRadius = CornerRadius(rightR),
                        bottomRightCornerRadius = CornerRadius(rightR),
                    ),
                )
            }
            drawPath(path, color = color)
        }

        // Left inactive segment
        drawSegment(0f, leftThumbX - gap, outerR, innerR, colors.inactiveTrack)
        // Middle active segment between thumbs
        drawSegment(leftThumbX + gap, rightThumbX - gap, innerR, innerR, colors.activeTrack)
        // Right inactive segment
        drawSegment(rightThumbX + gap, size.width, innerR, outerR, colors.inactiveTrack)

        val usableWidth = (size.width - 2f * outerR).coerceAtLeast(0f)
        for (i in 0..STEP_COUNT) {
            val dotX = outerR + usableWidth * (i / STEP_COUNT.toFloat())
            if (abs(dotX - leftThumbX) < gap + dotR + 0.5.dp.toPx()) continue
            if (abs(dotX - rightThumbX) < gap + dotR + 0.5.dp.toPx()) continue
            val isActive = dotX > leftThumbX && dotX < rightThumbX
            drawCircle(
                color = if (isActive) colors.activeDot else colors.inactiveDot,
                radius = dotR,
                center = androidx.compose.ui.geometry.Offset(dotX, h / 2f),
            )
        }
    }
}

@Composable
private fun SteppedOffsetAxisLabels(
    startLabel: String = "-30 min",
    middleLabel: String = "0",
    endLabel: String = "+30 min",
) {
    val style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        textDirection = TextDirection.Ltr,
    )
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(startLabel, style = style, color = color)
        Text(middleLabel, style = style, color = color)
        Text(endLabel, style = style, color = color)
    }
}
