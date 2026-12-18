package app.expressiveclock.ui.screens

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.expressiveclock.ui.rememberWallTicker
import java.time.Instant
import java.time.ZoneId
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

internal val CompactChevronFootprint = 48.dp
internal val CompactChevronInset = 4.dp
private val GridAlignmentInset = 4.dp
private val ExpandedIconColumn = 56.dp
private val SliderThumbWidth = 5.dp

@Composable
internal fun compactChevronContainer(): Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .65f)

@Composable
internal fun CompactChevronGlyph(modifier: Modifier = Modifier) {
    Icon(Icons.Rounded.ExpandMore, null, modifier, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun WorldClockTools(
    use24h: Boolean,
    backdrop: LookAheadBackdrop? = null,
    modifier: Modifier = Modifier,
    alwaysExpanded: Boolean = false,
    interactive: Boolean = true,
    glow: LookAheadGlow,
) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), contentAlignment = Alignment.TopStart) {
        LookAheadCard(LocalWorldClockPresentation.current, use24h, maxWidth, backdrop, alwaysExpanded, interactive, glow)
    }
}

private const val LOOK_AHEAD_LIMIT = 24 * 60
private const val LOOK_AHEAD_STEP = 15
internal fun snapLookAheadMinutes(minutes: Float): Int =
    (minutes.coerceIn(0f, LOOK_AHEAD_LIMIT.toFloat()) / LOOK_AHEAD_STEP).roundToInt() * LOOK_AHEAD_STEP

// Expressive Island's utility-card geometry and dissolve run on one clock.
private val LookAheadOpenEasing = CubicBezierEasing(.4f, 0f, .2f, 1f)

private fun smoothedFraction(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal data class LookAheadMotionFrame(val shell: Float, val content: Float) {
    fun towards(expanded: Boolean, elapsed: Float): LookAheadMotionFrame {
        val t = elapsed.coerceIn(0f, 1f)
        val geometry = if (expanded) LookAheadOpenEasing.transform(t)
            else t * t * t * (10f + t * (-15f + 6f * t))
        val reveal = if (expanded) smoothedFraction((geometry - .12f) / .88f)
            else smoothedFraction(t / .86f)
        val target = if (expanded) 1f else 0f
        return LookAheadMotionFrame(
            shell = shell + (target - shell) * geometry,
            content = content + (target - content) * reveal,
        )
    }
}

@Composable
private fun LookAheadCard(
    presentation: WorldClockPresentation, use24h: Boolean, availableWidth: Dp, backdrop: LookAheadBackdrop?,
    alwaysExpanded: Boolean,
    interactive: Boolean,
    glow: LookAheadGlow,
) {
    val colors = MaterialTheme.colorScheme
    val liveNow by rememberWallTicker()
    val preview = presentation.preview
    val expanded = alwaysExpanded || presentation.previewOpen.value
    var pendingMinutes by remember { mutableStateOf<Int?>(null) }
    val cadence = remember { LookAheadScrubCadence() }
    var digitMotion by remember { mutableStateOf(LookAheadDigitMotion()) }
    val displayedMinutes = pendingMinutes ?: preview?.minutes ?: 0
    var sliderReturning by remember { mutableStateOf(false) }
    var sliderReturnMinutes by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(sliderReturning) {
        if (sliderReturning) {
            animate(sliderReturnMinutes, 0f, animationSpec = tween(420, easing = FastOutSlowInEasing)) { value, _ ->
                if (sliderReturning) sliderReturnMinutes = value
            }
            sliderReturning = false
        }
    }
    val active = preview != null
    val offset = lookAheadOffset(displayedMinutes)
    val committedOffset = preview?.let { lookAheadOffset(it.minutes) }
    var lastOffset by remember { mutableStateOf(committedOffset.orEmpty()) }
    SideEffect { if (committedOffset != null) lastOffset = committedOffset }
    val pillStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
    )
    val textMeasurer = rememberTextMeasurer()
    val offsetWidth = remember(committedOffset, pillStyle, textMeasurer) {
        committedOffset?.let { textMeasurer.measure(it, pillStyle, maxLines = 1).size.width } ?: 0
    }
    val pillExtraWidth by animateDpAsState(
        targetValue = if (active) with(LocalDensity.current) { offsetWidth.toDp() } + 14.dp else 0.dp,
        animationSpec = tween(260, easing = LookAheadOpenEasing), label = "lookAheadOffsetWidth",
    )
    val toggleTimeline = {
        pendingMinutes = null
        presentation.scrubAnchor = null
        presentation.previewOpen.value = !expanded
    }
    val reset = {
        digitMotion = LookAheadDigitMotion()
        cadence.reset()
        sliderReturnMinutes = displayedMinutes.toFloat()
        sliderReturning = true
        pendingMinutes = null
        presentation.handSampleAt = presentation.scrubAnchor
        presentation.scrubAnchor = null
        presentation.preview = null
    }
    DisposableEffect(presentation) {
        onDispose { presentation.scrubAnchor = null }
    }
    val displayInstant = if (pendingMinutes != null) {
        worldPreviewTime(presentation.scrubAnchor ?: liveNow, displayedMinutes)
    } else preview?.instant ?: liveNow
    var motion by remember { mutableStateOf(if (expanded) LookAheadMotionFrame(1f, 1f) else LookAheadMotionFrame(0f, 0f)) }
    LaunchedEffect(expanded) {
        val source = motion
        val target = if (expanded) 1f else 0f
        if (source.shell != target || source.content != target) {
            // A reversal takes over the rendered geometry and content, including a partial dissolve.
            animate(0f, 1f, animationSpec = tween(if (expanded) 340 else 460, easing = LinearEasing)) { time, _ ->
                motion = source.towards(expanded, time)
            }
        }
    }
    val progress = motion.shell
    val contentOrigin = TransformOrigin(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else 0f, 0f)
    val compactWidth = (CompactChevronFootprint + pillExtraWidth).coerceAtMost(availableWidth)
    val expandedWidth = (availableWidth - GridAlignmentInset).coerceAtLeast(compactWidth)
    val width = compactWidth + (expandedWidth - compactWidth) * progress
    val iconColumn = ExpandedIconColumn * smoothedFraction(progress / .62f)
    val endpointInset = SliderThumbWidth / 2
    val shape = RoundedCornerShape(24.dp + 2.dp * progress)
    val dark = colors.surface.luminance() < .5f
    val cardSurface = if (dark) lerp(colors.surfaceContainer, colors.surfaceContainerHigh, .22f)
        else lerp(colors.surface, Color.White, .68f)
    val expandedIconFill = if (dark) lerp(cardSurface, colors.primary, .21f) else colors.primaryContainer
    val expandedIconInk = if (dark) colors.primary else colors.onPrimaryContainer
    val headerAlpha = motion.content * smoothedFraction((progress - .55f) / .45f)
    val sliderAlpha = motion.content * smoothedFraction((progress - .27f) / .68f)
    val toggle = if (alwaysExpanded) Modifier else Modifier.clickable(
        interactionSource = null, indication = null, role = Role.Button,
        onClickLabel = if (expanded) "Collapse Look ahead" else "Expand Look ahead", onClick = toggleTimeline,
    ).semantics {
        contentDescription = if (committedOffset == null) "Look ahead" else "Look ahead, $committedOffset"
        stateDescription = if (expanded) "Expanded" else "Collapsed"
    }
    val activeInk by animateFloatAsState(if (active) 1f else 0f, tween(180), label = "lookAheadActiveTone")
    val iconAlpha = smoothedFraction((progress - .38f) / .40f)
    val iconTurn by animateFloatAsState(
        if (active) 1f else 0f, tween(420, easing = FastOutSlowInEasing), label = "lookAheadResetTurn",
    )
    val resetAlpha = smoothedFraction((iconTurn - .28f) / .44f) * smoothedFraction((progress - .58f) / .32f)
    val canReset = interactive && expanded && active && progress >= .8f
    val compactLabelAlpha = activeInk * (1f - smoothedFraction(progress / .55f))
    val glassStrength = smoothedFraction(progress / .75f)
    val compactInset = CompactChevronInset * (1f - progress)
    val compactAlpha = (1f - glassStrength)
    val compactColor = lerp(
        compactChevronContainer(),
        lerp(colors.surfaceContainer, colors.primaryContainer, .48f),
        activeInk,
    )
    val nestedChevron = activeInk * (1f - smoothedFraction(progress / .60f))
    val gridGap = 6.dp + (WorldCityCardSpacing - 6.dp) * progress
    val cardFinish = smoothedFraction((progress - .25f) / .75f)
    SideEffect { glow.update(shape, cardFinish) }
    DisposableEffect(glow) { onDispose { glow.clear() } }
    Box(
        Modifier.offset(x = GridAlignmentInset * progress).width(width).padding(bottom = gridGap),
        propagateMinConstraints = true,
    ) {
        Surface(modifier = glow.trackPanel, shape = shape, color = Color.Transparent) {
            Box {
                Box(
                    Modifier.matchParentSize().padding(compactInset)
                        .clip(RoundedCornerShape(20.dp + 6.dp * progress))
                        .background(compactColor.copy(alpha = compactColor.alpha * compactAlpha))
                        .then(backdrop?.frostModifier(cardSurface, if (dark) .70f else .64f, glassStrength)
                            ?: Modifier.background(cardSurface.copy(alpha = .95f * glassStrength))),
                )
                if (cardFinish > 0f) {
                    Box(
                        Modifier.matchParentSize()
                            .graphicsLayer { alpha = .42f * cardFinish }
                            .worldCitySurface(colors.surface, colors.primary, dark) { .25f },
                    )
                }
                // Measure the expanded content at its destination width throughout the morph.
                // The shell and the city grid then follow one height, without wrapping text mid-flight.
                Layout(
                    content = {
                        BoxWithConstraints(
                            Modifier.fillMaxWidth().heightIn(min = CompactChevronFootprint)
                                .padding(start = ExpandedIconColumn + endpointInset, end = if (alwaysExpanded) 20.dp else CompactChevronFootprint, top = 6.dp, bottom = 4.dp)
                                .then(toggle).graphicsLayer {
                                    alpha = headerAlpha
                                    transformOrigin = contentOrigin
                                    scaleX = .96f + .04f * motion.content
                                    scaleY = scaleX
                                    translationY = 3.dp.toPx() * (1f - motion.content)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            val valueLimit = maxWidth * .60f
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "Look ahead", Modifier.weight(1f),
                                    color = colors.onSurface,
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                                LookAheadValue(
                                    displayInstant, offset, use24h, valueLimit,
                                    if (pendingMinutes != null) digitMotion else LookAheadDigitMotion(),
                                )
                            }
                        }
                        Column(Modifier.fillMaxWidth().padding(start = ExpandedIconColumn, end = 20.dp).graphicsLayer {
                            alpha = sliderAlpha
                            transformOrigin = contentOrigin
                            scaleX = .96f + .04f * motion.content
                            scaleY = scaleX
                            translationY = 3.dp.toPx() * (1f - motion.content)
                        }) {
                            val sliderState = remember {
                                SliderState(
                                    steps = LOOK_AHEAD_LIMIT / LOOK_AHEAD_STEP - 1,
                                    valueRange = 0f..LOOK_AHEAD_LIMIT.toFloat(),
                                )
                            }
                            // The gesture still snaps to steps. Only the programmatic return uses fractional positions.
                            sliderState.shouldAutoSnap = !sliderReturning
                            sliderState.value = if (sliderReturning) sliderReturnMinutes else displayedMinutes.toFloat()
                            sliderState.onValueChange = {
                                sliderReturning = false
                                if (presentation.scrubAnchor == null) presentation.scrubAnchor = System.currentTimeMillis()
                                val next = snapLookAheadMinutes(it)
                                val previous = pendingMinutes ?: preview?.minutes ?: 0
                                if (next != previous) {
                                    digitMotion = cadence.step(next - previous, SystemClock.uptimeMillis())
                                }
                                pendingMinutes = next
                            }
                            sliderState.onValueChangeFinished = {
                                pendingMinutes?.let { selected ->
                                    presentation.handSampleAt = presentation.scrubAnchor
                                    presentation.preview = WorldClockPreview.from(
                                        presentation.scrubAnchor ?: System.currentTimeMillis(), selected,
                                    )
                                }
                                pendingMinutes = null
                                presentation.scrubAnchor = null
                                cadence.reset()
                            }
                            Slider(
                                state = sliderState,
                                enabled = interactive && expanded && progress > .8f,
                                modifier = Modifier.fillMaxWidth().then(if (interactive) Modifier.pointerInput(presentation) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                        presentation.timelineTouchActive = true
                                        try {
                                            do {
                                                val event = awaitPointerEvent(PointerEventPass.Final)
                                            } while (event.changes.any { it.pressed })
                                        } finally {
                                            presentation.timelineTouchActive = false
                                        }
                                    }
                                } else Modifier).semantics {
                                    contentDescription = "Look ahead timeline"
                                    stateDescription = offset
                                },
                                thumb = {
                                    Box(Modifier.width(SliderThumbWidth).height(30.dp).background(colors.primary, CircleShape))
                                },
                                track = { state -> LookAheadTrack(state.value / LOOK_AHEAD_LIMIT, cardSurface) },
                            )
                            val endpointStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                            Row(
                                Modifier.fillMaxWidth().padding(start = endpointInset, end = endpointInset, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Now", style = endpointStyle, color = colors.onSurfaceVariant)
                                Text("+24 h", style = endpointStyle, color = colors.onSurfaceVariant)
                            }
                        }
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                            tooltip = { PlainTooltip { Text("Look ahead") } },
                            state = rememberTooltipState(),
                            enableUserInput = !expanded,
                        ) {
                            val collapsedInteraction = !expanded || progress < .58f
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = CompactChevronFootprint)
                                    .then(if (collapsedInteraction) toggle else Modifier),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.width(iconColumn).height(CompactChevronFootprint)
                                        .then(if (canReset) Modifier.clickable(
                                            interactionSource = null, indication = null, role = Role.Button,
                                            onClick = reset,
                                        ).semantics { contentDescription = "Back to now" } else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (iconAlpha > 0f) {
                                        Box(
                                            Modifier.size(40.dp).graphicsLayer { alpha = iconAlpha }
                                                .background(expandedIconFill, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(Modifier.size(21.dp).graphicsLayer { rotationZ = iconTurn * 360f }) {
                                                if (resetAlpha < 1f) {
                                                    Icon(
                                                        Icons.Outlined.CalendarMonth, null,
                                                        Modifier.matchParentSize().graphicsLayer { alpha = 1f - resetAlpha },
                                                        tint = expandedIconInk,
                                                    )
                                                }
                                                if (resetAlpha > 0f) {
                                                    Icon(
                                                        Icons.Rounded.RestartAlt, null,
                                                        Modifier.matchParentSize().graphicsLayer { alpha = resetAlpha },
                                                        tint = expandedIconInk,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Box(Modifier.weight(1f).padding(start = 14.dp * compactLabelAlpha), contentAlignment = Alignment.CenterEnd) {
                                    if (compactLabelAlpha > 0f) {
                                        Text(
                                            committedOffset ?: lastOffset, Modifier.graphicsLayer { alpha = compactLabelAlpha }
                                                .clearAndSetSemantics { },
                                            style = pillStyle, color = colors.onSurfaceVariant, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!alwaysExpanded) {
                                    Box(
                                        Modifier.size(CompactChevronFootprint).then(if (!collapsedInteraction) toggle else Modifier),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (nestedChevron > 0f) {
                                            Box(
                                                Modifier.size(40.dp - 8.dp * nestedChevron)
                                                    .background(colors.primaryContainer.copy(alpha = .70f * nestedChevron), CircleShape),
                                            )
                                        }
                                        CompactChevronGlyph(Modifier.graphicsLayer { rotationZ = progress * 180f })
                                    }
                                }
                            }
                        }
                    },
                ) { children, constraints ->
                    val expandedConstraints = Constraints.fixedWidth(expandedWidth.roundToPx())
                    val header = children[0].measure(expandedConstraints)
                    val slider = children[1].measure(expandedConstraints)
                    val controls = children[2].measure(Constraints.fixedWidth(constraints.maxWidth))
                    val headerHeight = controls.height + ((header.height - controls.height) * progress).roundToInt()
                    val height = (headerHeight + slider.height * progress).roundToInt()
                        .coerceIn(constraints.minHeight, constraints.maxHeight)
                    layout(constraints.maxWidth, height) {
                        if (headerAlpha > 0f) {
                            header.placeRelative(0, (headerHeight - header.height) / 2)
                        }
                        if (sliderAlpha > 0f) slider.placeRelative(0, headerHeight)
                        controls.placeRelative(0, (headerHeight - controls.height) / 2)
                    }
                }
            }
        }
    }
}

private fun lookAheadOffset(minutes: Int): String {
    if (minutes == 0) return "Now"
    val hours = minutes / 60
    val remainder = minutes % 60
    return when {
        hours == 0 -> "+$remainder min"
        remainder == 0 -> "+$hours h"
        else -> "+$hours h $remainder min"
    }
}

@Composable
private fun LookAheadValue(
    instant: Long, offset: String, use24h: Boolean, availableWidth: Dp, motion: LookAheadDigitMotion,
) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val time = Instant.ofEpochMilli(instant).atZone(ZoneId.systemDefault())
    val clockFormat = remember(locale, use24h) { DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm", locale) }
    val periodFormat = remember(locale) { DateTimeFormatter.ofPattern("a", locale) }
    val colors = MaterialTheme.colorScheme
    val tabular = MaterialTheme.typography.titleMediumEmphasized.copy(fontFeatureSettings = "tnum")
    val secondary = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    val (digitsPx, periodPx, offsetPx) = remember(measurer, clockFormat, periodFormat, tabular, secondary, use24h) {
        val digits = measurer.slotWidths(LocalTime.of(12, 45).format(clockFormat), tabular).sum()
        val period = if (use24h) 0 else listOf(LocalTime.MIDNIGHT, LocalTime.NOON).maxOf {
            measurer.measure(it.format(periodFormat), secondary, maxLines = 1).size.width
        }
        val widestOffset = measurer.slotWidths("+23 h 45 min", secondary).sum()
        Triple(digits, period, widestOffset)
    }
    val density = LocalDensity.current
    val digitsWidth = with(density) { digitsPx.toDp() }
    val periodWidth = with(density) { periodPx.toDp() } + if (use24h) 0.dp else 3.dp
    val preferredWidth = maxOf(with(density) { offsetPx.toDp() }, digitsWidth + periodWidth) + 20.dp
    val valueWidth = preferredWidth.coerceAtMost(availableWidth)
    Column(
        Modifier.width(valueWidth).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.End) {
            val clock = time.format(clockFormat)
            LookAheadDigitLine(
                clock, clock.padStart(5), tabular, colors.onSurface, motion,
                Modifier.widthIn(max = digitsWidth).then(
                    if (use24h) Modifier else Modifier.weight(1f, fill = false),
                ),
            )
            if (!use24h) {
                Text(
                    time.format(periodFormat),
                    Modifier.width(periodWidth).padding(start = 3.dp),
                    style = secondary, textAlign = TextAlign.End,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LookAheadDigitLine(offset, offset, secondary, colors.onSurfaceVariant, motion)
    }
}

internal data class LookAheadDigitMotion(val direction: Int = 0, val duration: Int = 0)

internal class LookAheadScrubCadence {
    private var lastChange: Long? = null
    private var speed = 0f

    fun step(deltaMinutes: Int, now: Long): LookAheadDigitMotion {
        if (deltaMinutes == 0) return LookAheadDigitMotion()
        val elapsed = lastChange?.let { (now - it).coerceAtLeast(1L) }
        lastChange = now
        val steps = abs(deltaMinutes).toFloat() / LOOK_AHEAD_STEP
        val rate = if (elapsed == null) steps * 6f else steps * 1_000f / elapsed
        speed = if (elapsed == null) rate else .55f * speed + .45f * rate
        val strength = (1f - (maxOf(rate, speed) - 6f) / 6f).coerceIn(0f, 1f)
        val duration = if (strength < .2f || steps > 2f) 0 else (80f + 24f * strength).roundToInt()
        return LookAheadDigitMotion(if (deltaMinutes > 0) 1 else -1, duration)
    }

    fun reset() {
        lastChange = null
        speed = 0f
    }
}

private fun TextMeasurer.slotWidths(text: String, style: TextStyle): List<Int> {
    val digitWidth = measure("0", style, maxLines = 1).size.width
    return text.map { if (it.isDigit()) digitWidth else measure(it.toString(), style, maxLines = 1).size.width }
}

private class LookAheadDigitFrame(val value: String, val previous: String?, val motion: LookAheadDigitMotion) {
    var progress by mutableFloatStateOf(if (previous == null) 1f else 0f)
}

@Composable
private fun LookAheadDigitLine(
    label: String, slots: String, style: TextStyle, color: Color, motion: LookAheadDigitMotion,
    modifier: Modifier = Modifier,
) {
    val previous = remember { arrayOfNulls<LookAheadDigitFrame>(1) }
    val frame = remember(slots) {
        val before = previous[0]
        // Skip an interrupted transition instead of stacking more glyphs over it.
        val old = before?.value?.takeIf {
            before.progress >= 1f && motion.duration > 0 && ValueAnimator.areAnimatorsEnabled()
        }
        LookAheadDigitFrame(slots, old, motion)
    }
    SideEffect { previous[0] = frame }
    LaunchedEffect(frame) {
        if (frame.previous != null) {
            animate(0f, 1f, animationSpec = tween(frame.motion.duration, easing = FastOutSlowInEasing)) { fraction, _ ->
                frame.progress = fraction
            }
        }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digits = remember(measurer, style) { measurer.measure("0", style, maxLines = 1).size }
    val widths = remember(measurer, style, slots) { measurer.slotWidths(slots, style) }
    val requiredWidth = with(density) { widths.sum().toDp() }
    BoxWithConstraints(modifier.clearAndSetSemantics { contentDescription = label }, contentAlignment = Alignment.CenterEnd) {
        if (requiredWidth > maxWidth) {
            Text(label, color = color, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        } else {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row {
                    slots.forEachIndexed { index, char ->
                        val old = frame.previous?.getOrNull(index - (slots.length - frame.previous.length))
                        val moving = char.isDigit() && old?.isDigit() == true && char != old
                        Box(
                            Modifier.size(with(density) { widths[index].toDp() }, with(density) { digits.height.toDp() })
                                .clipToBounds(),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (moving && frame.progress < 1f) {
                                Text(old.toString(), Modifier.graphicsLayer {
                                    translationY = -.36f * size.height * frame.progress * frame.motion.direction
                                    alpha = 1f - frame.progress
                                }, color = color, style = style, maxLines = 1, softWrap = false)
                            }
                            Text(char.toString(), Modifier.graphicsLayer {
                                if (moving) {
                                    translationY = .36f * size.height * (1f - frame.progress) * frame.motion.direction
                                    alpha = frame.progress
                                }
                            }, color = color, style = style, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LookAheadTrack(fraction: Float, surface: Color) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val x = size.width * (if (rtl) 1f - fraction else fraction)
        val gap = 5.dp.toPx()
        fun capsule(left: Float, right: Float, active: Boolean) {
            if (right <= left) return
            drawRoundRect(if (active) colors.primary else lerp(colors.primaryContainer, surface, .32f),
                Offset(left, 0f), Size(right - left, size.height), CornerRadius(size.height / 2f))
        }
        capsule(0f, x - gap, !rtl)
        capsule(x + gap, size.width, rtl)
        val pitch = 8.dp.toPx()
        val inset = 3.dp.toPx()
        val count = ((size.width - 2 * inset) / pitch).toInt()
        for (i in 0..count) {
            val dot = inset + i * pitch
            if (abs(dot - x) < gap + 2.dp.toPx()) continue
            drawCircle(if ((dot < x) != rtl) colors.onPrimary else colors.primary,
                radius = 1.4.dp.toPx(), center = Offset(dot, center.y))
        }
    }
}
