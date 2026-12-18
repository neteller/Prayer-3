package app.expressiveclock.ui.screens

import app.expressiveclock.ui.responsive.persistentScrollEdges
import app.expressiveclock.ui.responsive.timerDockBottomPadding
import app.expressiveclock.ui.responsive.ScrollBodyNaturalHeight
import app.expressiveclock.ui.responsive.ScrollBodyBottomClearance
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.Layout
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.abs
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import app.expressiveclock.core.ClockTimer
import app.expressiveclock.core.TimerState
import app.expressiveclock.data.DEFAULT_TIMER_PRESETS
import app.expressiveclock.data.TimerPreset
import app.expressiveclock.data.formatTimerIncrement
import app.expressiveclock.ui.timerReadoutGeometry
import app.expressiveclock.ui.featheredVerticalViewport
import app.expressiveclock.ui.glass
import app.expressiveclock.ui.elasticClickable
import app.expressiveclock.ui.luminousElasticClickable
import app.expressiveclock.ui.responsive.LocalAppWindowSizeInfo
import app.expressiveclock.ui.responsive.TwoPaneLayout
import app.expressiveclock.ui.responsive.ScrollPane
import app.expressiveclock.ui.theme.ClockFace
import app.expressiveclock.ui.theme.Numerals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun TimersScreen(
    timer: ClockTimer?,
    draft: Duration,
    nowElapsedMillis: Long,
    presets: List<TimerPreset> = DEFAULT_TIMER_PRESETS,
    incrementSeconds: Int,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onResetDraft: () -> Unit,
    onPreset: (TimerPreset) -> Unit,
    onPresetsChanged: ((List<TimerPreset>) -> List<TimerPreset>) -> Unit,
    onStart: () -> Unit,
    onPauseResume: () -> Unit,
    onExtend: () -> Unit,
    onCancel: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    pageVisible: Boolean = true,
    revealPresetId: String? = null,
    onPresetRevealed: (String) -> Unit = {},
) {
    val incrementLabel = formatTimerIncrement(incrementSeconds)
    val active = timer != null
    val remaining = timer?.remaining(nowElapsedMillis) ?: Duration.ZERO
    val isFinished = timer?.state == TimerState.FINISHED || (timer?.state == TimerState.RUNNING && remaining.isZero)
    val running = timer?.state == TimerState.RUNNING && !isFinished
    val dialEnabled = timer != null && !isFinished &&
        (timer.state == TimerState.RUNNING || timer.state == TimerState.PAUSED)
    val dialScale = rememberDialRunningFeedback(if (dialEnabled) running else null, timer?.id)
    // Wait for persisted state acknowledgement before accepting another UI toggle.
    var togglePending by remember(timer?.id, timer?.state) { mutableStateOf(false) }
    val pauseResume = {
        if (dialEnabled && !togglePending &&
            (timer.state != TimerState.RUNNING ||
                !timer.remaining(android.os.SystemClock.elapsedRealtime()).isZero)) {
            togglePending = true
            onPauseResume()
        }
    }
    val windowSizeInfo = LocalAppWindowSizeInfo.current
    val bodyScroll = rememberScrollState()
    val (dialOffsetPx, entryOffsetPx) = with(LocalDensity.current) {
        TimerDialGlide.roundToPx() to 12.dp.roundToPx()
    }
    // Keep the outgoing dial available until AnimatedContent has finished drawing it.
    var lastTimer by remember { mutableStateOf(timer) }
    var entryDraft by remember { mutableStateOf(draft) }
    SideEffect {
        if (timer != null) lastTimer = timer
        else entryDraft = draft
    }
    val displayedDraft = if (active) entryDraft else draft
    val manualDuration = !active && !draft.isZero
    val extraPresetRows = extraPresetRowCount(presets.size)
    val canExpandPresets = !active && extraPresetRows > 0
    var expandedByUser by remember { mutableStateOf(false) }
    LaunchedEffect(active, pageVisible) { expandedByUser = false }
    LaunchedEffect(canExpandPresets) {
        if (!canExpandPresets) expandedByUser = false
    }
    LaunchedEffect(revealPresetId, presets, pageVisible, canExpandPresets) {
        if (pageVisible && canExpandPresets && presets.indexOfFirst { it.id == revealPresetId } >= 4) {
            expandedByUser = true
        }
    }
    val expandRows = canExpandPresets && expandedByUser
    val rowsVisibility = remember { Animatable(0f) }
    LaunchedEffect(expandRows) {
        // Use the Alarm placement stiffness with critical damping for the grouped row glide.
        val rowGlide = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = AlarmCardPlacementStiffness,
            visibilityThreshold = .015f,
        )
        rowsVisibility.animateTo(if (expandRows) 1f else 0f, rowGlide)
    }
    val chevronVisibility = animateFloatAsState(
        if (canExpandPresets) 1f else 0f, tween(TIMER_CHEVRON_MOTION_MS, easing = FastOutSlowInEasing),
        label = "timerPresetChevron",
    )
    val presetGridState = TimerPresetGridState(
        rowsVisibility.asState(), chevronVisibility, expandRows,
        if (canExpandPresets) { { expandedByUser = !expandedByUser } } else null,
    )

    if (windowSizeInfo.isExpanded) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                modifier = Modifier.fillMaxSize().graphicsLayer { clip = false },
                targetState = active,
                transitionSpec = { timerBodyTransition(dialOffsetPx, entryOffsetPx) },
                label = "timerBodyExpanded",
            ) { showingActive ->
                val displayedTimer = timer ?: lastTimer
                if (showingActive && displayedTimer != null) {
                    ExpandedRunningTimerBody(
                        timer = displayedTimer,
                        nowElapsedMillis = nowElapsedMillis,
                        isFinished = isFinished,
                        onPauseResume = pauseResume,
                        incrementLabel = incrementLabel,
                        onExtend = onExtend,
                        onCancel = onCancel,
                        dialScale = dialScale.value,
                        dialEnabled = dialEnabled,
                    )
                } else {
                    ExpandedSetTimerBody(
                        draft = displayedDraft,
                        presetGridState = presetGridState,
                        presets = presets,
                        revealPresetId = revealPresetId,
                        onPresetRevealed = onPresetRevealed,
                        onDigit = onDigit,
                        onBackspace = onBackspace,
                        onResetDraft = onResetDraft,
                        onPreset = onPreset,
                        onPresetsChanged = onPresetsChanged,
                        onStart = onStart,
                        startEnabled = manualDuration,
                    )
                }
            }
        }
    } else {
        val bodyTransition = updateTransition(active, label = "timerBody")
        val lightingOffset by bodyTransition.animateDp(
            transitionSpec = { tween(if (targetState) TIMER_GLIDE_IN_MS else TIMER_GLIDE_OUT_MS) },
            label = "timerDialLightingOffset",
        ) { showingActive -> if (showingActive) 0.dp else TimerDialGlide }
        val lightingAlpha by animateFloatAsState(
            targetValue = if (running) 1f else 0f,
            animationSpec = tween(durationMillis = if (running) 220 else 155),
            label = "timerDialLighting",
        )
        val toolbarInset = contentPadding.calculateTopPadding()
        val setupTopInset = (toolbarInset - 12.dp).coerceAtLeast(0.dp)
        val dockHeight = contentPadding.calculateBottomPadding()
        BoxWithConstraints(modifier.fillMaxSize().padding(bottom = dockHeight)) {
            if (lightingAlpha > 0f || running) {
                Box(
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = toolbarInset + 16.dp, start = 20.dp, end = 20.dp)
                        .widthIn(max = (maxHeight - toolbarInset - TIMER_ROW_HEIGHT - 42.dp).coerceIn(0.dp, 420.dp))
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .graphicsLayer {
                            alpha = lightingAlpha
                            translationY = lightingOffset.toPx()
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            scaleX = dialScale.value
                            scaleY = dialScale.value
                        }
                        .clockLighting(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.surface.luminance() < .5f,
                        ),
                )
            }
            Box(Modifier.fillMaxSize()) {
                BoxWithConstraints(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    // Use the same width-derived readout geometry as the setup body. Prefer
                    // room for a preset row; scroll rather than reduce targets below 60dp.
                    val readoutHeight = timerReadoutGeometry((maxWidth - 56.dp).coerceAtLeast(0.dp), formatTimer(displayedDraft)).capHeight + 24.dp
                    val presetHeight = timerPresetPillHeight()
                    val presetSpace = presetHeight + 32.dp
                    val bodySpacing = 4.dp + 6.dp + 24.dp + 10.dp
                    val viewportHeight = (maxHeight - toolbarInset).coerceAtLeast(0.dp)
                    // Keep keypad sizing independent of the actual scroll content and Start placement.
                    val keyHeight = timerKeyHeight(viewportHeight - TIMER_ROW_HEIGHT - 26.dp, readoutHeight, presetSpace, bodySpacing)
                    bodyTransition.AnimatedContent(
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = { timerBodyTransition(dialOffsetPx, entryOffsetPx) },
                    ) { showingActive ->
                        val displayedTimer = timer ?: lastTimer
                        if (showingActive && displayedTimer != null) {
                            Box(Modifier.fillMaxSize().padding(
                                start = 20.dp, end = 20.dp, top = toolbarInset, bottom = TIMER_ROW_HEIGHT + 26.dp,
                            )) {
                                RunningTimerBody(displayedTimer, nowElapsedMillis, isFinished, pauseResume, dialScale.value, dialEnabled)
                            }
                        } else {
                            val scrollClearance = timerDockBottomPadding(dockHeight)
                            val density = LocalDensity.current
                            val hiddenRowsHeight = {
                                with(density) {
                                    val stride = presetHeight.roundToPx() + TimerPresetRowSpacing.roundToPx()
                                    val visibleRows = timerPresetTailExtent(extraPresetRows, rowsVisibility.value)
                                    (stride * extraPresetRows - (stride * visibleRows).roundToInt()).toDp()
                                }
                            }
                            Box(
                                Modifier.fillMaxSize().persistentScrollEdges(
                                    state = bodyScroll,
                                    band = TimerScrollFalloff,
                                    preserveBackdrop = true,
                                    dockClearance = dockHeight,
                                    topClearance = setupTopInset,
                                    dockTopBlurRadius = 28.dp,
                                    reserveTopGutter = false,
                                ),
                            ) {
                                SetTimerBody(
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                    keyHeight = keyHeight,
                                    presetGridState = presetGridState,
                                    draft = displayedDraft,
                                    presets = presets,
                                    revealPresetId = revealPresetId,
                                    revealClearance = scrollClearance,
                                    viewportHeight = viewportHeight + toolbarInset - setupTopInset,
                                    bottomClearance = scrollClearance - dockHeight,
                                    dockHeight = dockHeight,
                                    hiddenRowsHeight = hiddenRowsHeight,
                                    onPresetRevealed = onPresetRevealed,
                                    onDigit = onDigit,
                                    onBackspace = onBackspace,
                                    onResetDraft = onResetDraft,
                                    onPreset = onPreset,
                                    onPresetsChanged = onPresetsChanged,
                                    startEnabled = manualDuration,
                                    onStart = onStart,
                                )
                            }
                        }
                    }
                }

                TimerControls(
                    hasTimer = active,
                    running = if (active) running else lastTimer?.state == TimerState.RUNNING,
                    isFinished = isFinished,
                    onPauseResume = pauseResume,
                    incrementLabel = incrementLabel,
                    onExtend = onExtend,
                    onCancel = onCancel,
                    modifier = Modifier.align(Alignment.BottomCenter).zIndex(1f)
                        .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                )
            }
        }
    }
}

private val TimerDialGlide = 44.dp
private const val TIMER_GLIDE_IN_MS = 260
private const val TIMER_GLIDE_OUT_MS = 190
private const val TIMER_CHEVRON_MOTION_MS = 240

private fun AnimatedContentTransitionScope<Boolean>.timerBodyTransition(
    dialOffsetPx: Int,
    entryOffsetPx: Int,
): ContentTransform {
    // The keypad only travels a short distance so its edge falloffs stay near the viewport.
    val incomingOffset = if (targetState) dialOffsetPx else -entryOffsetPx
    val outgoingOffset = if (targetState) -entryOffsetPx else dialOffsetPx
    val enter = slideInVertically(tween(TIMER_GLIDE_IN_MS)) { incomingOffset } + fadeIn(tween(220))
    val exit = slideOutVertically(tween(TIMER_GLIDE_OUT_MS)) { outgoingOffset } + fadeOut(tween(155))
    return (enter togetherWith exit) using null
}

private fun formatTimer(duration: Duration): String {
    val total = duration.seconds.coerceAtLeast(0)
    return "%02d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
}

private enum class TimerRollDirection { UP, DOWN }

private data class SetupDigitFrame(
    val oldChar: Char?,
    val newChar: Char,
    val progress: Float,
    val outgoingStartY: Float = 0f,
    val outgoingStartAlpha: Float = 1f,
) {
    val outgoingAlpha: Float get() = outgoingStartAlpha * (1f - progress / .50f).coerceIn(0f, 1f)
    val incomingAlpha: Float get() = ((progress - .12f) / .42f).coerceIn(0f, 1f)
}

private fun setupDigitIncomingY(progress: Float, height: Float, overshoot: Float): Float =
    if (progress < .42f) {
        height - progress / .42f * (height + overshoot)
    } else {
        val settle = (progress - .42f) / .58f
        -overshoot * (1f + sin((settle + .5f) * Math.PI.toFloat())) / 2f
    }

@Composable
private fun UpwardSetupDigitCell(
    extraHeight: Dp = 52.dp,
    char: Char,
    width: Dp,
    capHeight: Dp,
    color: Color,
    numeralWidth: Float,
    staggerDelayMs: Int = 0,
) {
    var frame by remember { mutableStateOf(SetupDigitFrame(null, char, 1f)) }
    val density = LocalDensity.current
    val totalBoxHeight = capHeight + extraHeight
    val heightPx = with(density) { totalBoxHeight.toPx() }
    val overshootPx = with(density) { 18.dp.toPx() }

    LaunchedEffect(char) {
        if (char != frame.newChar) {
            if (staggerDelayMs > 0) delay(staggerDelayMs.toLong())
            val previous = frame
            // Keep the more visible glyph at its rendered position when a key interrupts a roll.
            val useOutgoing = previous.oldChar != null && previous.outgoingAlpha > previous.incomingAlpha
            val start = if (useOutgoing) {
                SetupDigitFrame(previous.oldChar, char, 0f,
                    previous.outgoingStartY - previous.progress * heightPx, previous.outgoingAlpha)
            } else {
                SetupDigitFrame(previous.newChar, char, 0f,
                    setupDigitIncomingY(previous.progress, heightPx, overshootPx), previous.incomingAlpha)
            }
            frame = start
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            ) { progress, _ ->
                frame = start.copy(progress = progress)
            }
        }
    }

    val rendered = frame
    val (oldChar, newChar, progress) = rendered
    val fadePadding = (extraHeight / 2 - 2.dp).coerceAtLeast(0.dp)
    val edgeFade = (fadePadding / totalBoxHeight).coerceAtMost(.18f)
    Box(
        modifier = Modifier
            .width(width)
            .height(totalBoxHeight)
            .featheredVerticalViewport(active = char != ':' && edgeFade > 0f, fadeHeightFraction = edgeFade),
        contentAlignment = Alignment.Center,
    ) {
        if (char == ':') {
            Text(
                ":",
                fontFamily = ClockFace.family(opticalSize = 36f, width = 100f, weight = 550),
                fontSize = (capHeight.value * 0.65f).sp,
                color = color,
            )
        } else {
            // Outgoing digit: moves strictly UPWARDS from 0 to -heightPx while fading out and blurring
            if (oldChar != null && oldChar != ':' && rendered.outgoingAlpha > 0f) {
                val outgoingY = rendered.outgoingStartY - progress * heightPx
                val outgoingBlurDp = (progress * 3.5f).dp

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = outgoingY
                            alpha = rendered.outgoingAlpha
                        }
                        .blur(outgoingBlurDp, BlurredEdgeTreatment.Unbounded),
                    contentAlignment = Alignment.Center,
                ) {
                    Numerals(
                        text = oldChar.toString(),
                        capHeight = capHeight,
                        color = color,
                        width = numeralWidth,
                        weight = 600,
                        tracking = 0.004f,
                        slashedZero = false,
                        roundness = ClockFace.ROUNDED,
                    )
                }
            }

            val incomingY = setupDigitIncomingY(progress, heightPx, overshootPx)
            val incomingBlurDp = ((1f - progress) * 3.5f).dp

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = incomingY
                        alpha = rendered.incomingAlpha
                    }
                    .blur(incomingBlurDp, BlurredEdgeTreatment.Unbounded),
                contentAlignment = Alignment.Center,
            ) {
                Numerals(
                    text = newChar.toString(),
                    capHeight = capHeight,
                    color = color,
                    width = numeralWidth,
                    weight = 600,
                    tracking = 0.008f,
                    slashedZero = false,
                    roundness = ClockFace.ROUNDED,
                )
            }
        }
    }
}

@Composable
private fun TickerTimerReadout(
    text: String,
    capHeight: Dp = 72.dp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    scale: Float = 1f,
    spacing: androidx.compose.ui.unit.Dp = 3.dp,
    digitWidth: androidx.compose.ui.unit.Dp = 56.dp,
    colonWidth: androidx.compose.ui.unit.Dp = 15.dp,
    numeralWidth: Float = ClockFace.TIMER_WIDTH,
    autoSize: Boolean = false,
    setupCellExtraHeight: Dp = 52.dp,
    rollDirection: TimerRollDirection = TimerRollDirection.UP,
    enableStagger: Boolean = false,
) {
    BoxWithConstraintsCompat(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        if (autoSize) {
            val geometry = timerReadoutGeometry(maxWidth, text)
            val computedDigitWidth = geometry.digitWidth
            val computedColonWidth = geometry.colonWidth
            val computedSpacing = geometry.spacing
            val computedCapHeight = geometry.capHeight

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = text },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(computedSpacing),
            ) {
                text.forEachIndexed { index, char ->
                    val staggerIndex = if (rollDirection == TimerRollDirection.UP) index else (text.length - 1 - index).coerceAtLeast(0)
                    val staggerDelayMs = if (enableStagger) (staggerIndex * 38) else 0

                    if (rollDirection == TimerRollDirection.UP) {
                        UpwardSetupDigitCell(
                            extraHeight = setupCellExtraHeight,
                            char = char,
                            width = if (char == ':') computedColonWidth else computedDigitWidth,
                            capHeight = computedCapHeight,
                            color = color,
                            numeralWidth = numeralWidth,
                            staggerDelayMs = staggerDelayMs,
                        )
                    } else {
                        TickerCell(
                            char = char,
                            width = if (char == ':') computedColonWidth else computedDigitWidth,
                            capHeight = computedCapHeight,
                            key = index,
                            color = color,
                            numeralWidth = numeralWidth,
                            rollDirection = rollDirection,
                            staggerDelayMs = staggerDelayMs,
                        )
                    }
                }
            }
        } else {
            val density = LocalDensity.current
            val desiredWidth = with(density) {
                (text.count { it != ':' } * digitWidth.toPx()) +
                    (text.count { it == ':' } * colonWidth.toPx()) +
                    ((text.length - 1).coerceAtLeast(0) * spacing.toPx())
            }
            val availableWidth = with(density) { maxWidth.toPx() }
            val fitScale = if (desiredWidth > 0f) (availableWidth / desiredWidth).coerceAtMost(1f) else 1f

            Row(
                modifier = Modifier
                    .graphicsLayer {
                        val effective = scale
                        scaleX = effective
                        scaleY = effective
                    }
                    .clearAndSetSemantics { contentDescription = text },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing * fitScale),
            ) {
                text.forEachIndexed { index, char ->
                    val staggerIndex = if (rollDirection == TimerRollDirection.UP) index else (text.length - 1 - index).coerceAtLeast(0)
                    val staggerDelayMs = if (enableStagger) (staggerIndex * 38) else 0

                    if (rollDirection == TimerRollDirection.UP) {
                        UpwardSetupDigitCell(
                            extraHeight = setupCellExtraHeight,
                            char = char,
                            width = (if (char == ':') colonWidth else digitWidth) * fitScale,
                            capHeight = capHeight * fitScale,
                            color = color,
                            numeralWidth = numeralWidth,
                            staggerDelayMs = staggerDelayMs,
                        )
                    } else {
                        TickerCell(
                            char = char,
                            width = (if (char == ':') colonWidth else digitWidth) * fitScale,
                            capHeight = capHeight * fitScale,
                            key = index,
                            color = color,
                            numeralWidth = numeralWidth,
                            rollDirection = rollDirection,
                            staggerDelayMs = staggerDelayMs,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A compatibility wrapper that keeps the timer readout's measuring logic local without changing
 * the surrounding screen API.
 */
@Composable
private fun BoxWithConstraintsCompat(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment,
    content: @Composable androidx.compose.foundation.layout.BoxWithConstraintsScope.() -> Unit,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier,
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
private fun TickerCell(
    char: Char,
    width: androidx.compose.ui.unit.Dp,
    capHeight: androidx.compose.ui.unit.Dp,
    key: Int,
    color: Color,
    numeralWidth: Float,
    rollDirection: TimerRollDirection,
    staggerDelayMs: Int = 0,
) {
    androidx.compose.animation.AnimatedContent(
        modifier = Modifier
            .width(width)
            .height(capHeight + 52.dp),
        targetState = char,
        transitionSpec = {
            val oldDigit = initialState.digitToIntOrNull()
            val newDigit = targetState.digitToIntOrNull()
            if (oldDigit == null || newDigit == null) {
                fadeIn(tween(100)) togetherWith fadeOut(tween(70)) using SizeTransform(clip = false)
            } else {
                val incomingDirection = if (rollDirection == TimerRollDirection.UP) 1 else -1
                val outgoingDirection = -incomingDirection

                val springSpec = if (rollDirection == TimerRollDirection.UP) {
                    spring<IntOffset>(
                        stiffness = 420f,
                        dampingRatio = 1.0f,
                    )
                } else {
                    spring<IntOffset>(
                        stiffness = 380f,
                        dampingRatio = 0.68f, // Active timer ticker detent overshoot
                    )
                }

                val incoming = slideInVertically(
                    animationSpec = springSpec,
                    initialOffsetY = { it * incomingDirection },
                )

                val outgoing = slideOutVertically(
                    animationSpec = tween(
                        durationMillis = if (rollDirection == TimerRollDirection.UP) 160 else 180,
                        delayMillis = staggerDelayMs,
                        easing = FastOutSlowInEasing,
                    ),
                    targetOffsetY = { it * outgoingDirection },
                )

                incoming + fadeIn(tween(90, delayMillis = staggerDelayMs)) togetherWith
                    (outgoing + fadeOut(tween(70, delayMillis = staggerDelayMs))) using SizeTransform(clip = false)
            }
        },
        label = "timerTicker-$key",
    ) { value ->
        val cellBlurProgress by transition.animateFloat(
            label = "cellBlurProgress",
            transitionSpec = {
                tween(durationMillis = 180, delayMillis = staggerDelayMs, easing = FastOutSlowInEasing)
            },
        ) { targetState ->
            if (targetState == EnterExitState.Visible) 0f else 1f
        }
        val currentBlurDp = (cellBlurProgress * 3.5f).dp
        val isCellAnimating = cellBlurProgress > 0.01f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .blur(currentBlurDp)
                .featheredVerticalViewport(active = isCellAnimating, fadeHeightFraction = 0.08f),
            contentAlignment = Alignment.Center,
        ) {
            if (value == ':') {
                Text(
                    ":",
                    fontFamily = ClockFace.family(opticalSize = 36f, width = 100f, weight = if (rollDirection == TimerRollDirection.DOWN) 750 else 500, roundness = ClockFace.ROUNDED),
                    fontSize = (capHeight.value * 0.65f).sp,
                    color = color,
                )
            } else {
                Numerals(
                    text = value.toString(),
                    capHeight = capHeight,
                    color = color,
                    width = numeralWidth,
                    weight = if (rollDirection == TimerRollDirection.DOWN) 750 else ClockFace.TIMER_WEIGHT,
                    tracking = 0.008f,
                    slashedZero = false,
                    roundness = ClockFace.ROUNDED,
                )
            }
        }
    }
}

@Composable
private fun ExpandedSetTimerBody(
    draft: Duration,
    presetGridState: TimerPresetGridState,
    presets: List<TimerPreset>,
    revealPresetId: String?,
    onPresetRevealed: (String) -> Unit,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onResetDraft: () -> Unit,
    onPreset: (TimerPreset) -> Unit,
    onPresetsChanged: ((List<TimerPreset>) -> List<TimerPreset>) -> Unit,
    onStart: () -> Unit,
    startEnabled: Boolean,
) {
    var isLongPressReset by remember { mutableStateOf(false) }

    LaunchedEffect(draft) {
        if (!draft.isZero) {
            isLongPressReset = false
        }
    }

    TwoPaneLayout(
        leftPane = {
            ScrollPane(Modifier.padding(vertical = 8.dp, horizontal = 8.dp)) {
                Keypad(
                    onDigit = { char ->
                        isLongPressReset = false
                        onDigit(char)
                    },
                    onBackspace = {
                        isLongPressReset = false
                        onBackspace()
                    },
                    onResetDraft = {
                        isLongPressReset = true
                        onResetDraft()
                    },
                )
                TimerPresetGrid(
                    presets = presets,
                    headingTopPadding = 10.dp,
                    gridState = presetGridState,
                    revealPresetId = revealPresetId,
                    revealClearance = 0.dp,
                    onPresetRevealed = onPresetRevealed,
                    onPresetsChanged = onPresetsChanged,
                    onPreset = { preset ->
                        isLongPressReset = false
                        onPreset(preset)
                    },
                )
            }
        },
        rightPane = {
            ScrollPane(Modifier.padding(vertical = 12.dp, horizontal = 16.dp)) {
                TickerTimerReadout(
                    text = formatTimer(draft),
                    autoSize = true,
                    numeralWidth = 82f,
                    rollDirection = TimerRollDirection.UP,
                    enableStagger = isLongPressReset,
                )
                Spacer(Modifier.height(TIMER_START_GAP))
                TimerEntryStart(startEnabled, onStart, wide = true)
            }
        },
        leftWeight = 1.1f,
        rightWeight = 0.9f,
        paneSpacing = 24.dp,
        contentPaddingDp = 12.dp,
    )
}

@Composable
private fun ExpandedRunningTimerBody(
    timer: ClockTimer,
    nowElapsedMillis: Long,
    isFinished: Boolean = false,
    onPauseResume: () -> Unit,
    incrementLabel: String,
    onExtend: () -> Unit,
    onCancel: () -> Unit,
    dialScale: Float,
    dialEnabled: Boolean,
) {
    val remaining = if (isFinished) Duration.ZERO else timer.remaining(nowElapsedMillis)
    val progress = if (isFinished) 1f else timer.fractionLeft(nowElapsedMillis).coerceIn(0f, 1f)
    val primary = MaterialTheme.colorScheme.primary
    val running = timer.state == TimerState.RUNNING && !isFinished

    TwoPaneLayout(
        leftPane = {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val circleSize = minOf(420.dp, maxWidth, maxHeight)
                val readoutFit = minOf(1f, (circleSize.value - 32f).coerceAtLeast(1f) / 282f)
                val surface = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .96f)
                Box(
                    modifier = Modifier
                        .size(circleSize)
                        .graphicsLayer { scaleX = dialScale; scaleY = dialScale }
                        .then(if (running) Modifier.clockLighting(primary, MaterialTheme.colorScheme.surface.luminance() < .5f) else Modifier)
                        .timerDialTap(dialEnabled, timer.state == TimerState.RUNNING, onPauseResume)
                        .clip(CircleShape)
                        .background(surface)
                        .border(1.25.dp, MaterialTheme.colorScheme.outline.copy(alpha = .12f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveTimerRing(
                        progress = progress,
                        color = primary,
                        running = running || isFinished,
                    )

                    Column(Modifier.padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        TickerTimerReadout(
                            text = formatTimer(remaining),
                            capHeight = 44.dp * readoutFit,
                            scale = 0.98f,
                            spacing = 0.5.dp,
                            digitWidth = 42.dp * readoutFit,
                            colonWidth = 12.dp * readoutFit,
                            rollDirection = TimerRollDirection.DOWN,
                            enableStagger = true,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (isFinished) "TIME'S UP" else when (timer.state) {
                                TimerState.PAUSED -> timer.label.ifBlank { "Timer" }.uppercase()
                                TimerState.RUNNING -> timer.label.ifBlank { "Timer" }.uppercase()
                                else -> "READY"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isFinished) primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .65f),
                            letterSpacing = 1.8.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        if (isFinished) FinishedTimerName(timer)
                    }
                }
            }
        },
        rightPane = {
            ScrollPane(Modifier.padding(vertical = 12.dp, horizontal = 24.dp)) {
                if (isFinished) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                    ) {
                        WidePill(
                            text = "Dismiss",
                            icon = Icons.Rounded.Close,
                            onClick = onCancel,
                            container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f),
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                            height = 56.dp,
                            compact = true,
                            fillWidth = true,
                            glow = false,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                        ) {
                            WidePill(
                                text = if (running) "Pause" else "Resume",
                                icon = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                onClick = onPauseResume,
                                height = 56.dp,
                                compact = true,
                                fillWidth = true,
                                glow = false,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                        ) {
                            WidePill(
                                text = incrementLabel,
                                icon = Icons.Rounded.Add,
                                onClick = onExtend,
                                height = 56.dp,
                                compact = true,
                                fillWidth = true,
                                glow = false,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                        ) {
                            WidePill(
                                text = "Cancel",
                                icon = Icons.Rounded.Close,
                                onClick = onCancel,
                                height = 56.dp,
                                outlined = true,
                                content = MaterialTheme.colorScheme.onSurface,
                                compact = true,
                                fillWidth = true,
                                glow = false,
                            )
                        }
                    }
                }
            }
        },
        clipLeftPane = false,
        leftWeight = 1.1f,
        rightWeight = 0.9f,
        paneSpacing = 24.dp,
        contentPaddingDp = 12.dp,
    )
}

@Composable
private fun SetTimerBody(
    modifier: Modifier,
    keyHeight: Dp,
    presetGridState: TimerPresetGridState,
    draft: Duration,
    presets: List<TimerPreset>,
    revealPresetId: String?,
    revealClearance: Dp,
    viewportHeight: Dp,
    bottomClearance: Dp,
    dockHeight: Dp,
    hiddenRowsHeight: () -> Dp,
    onPresetRevealed: (String) -> Unit,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onResetDraft: () -> Unit,
    onPreset: (TimerPreset) -> Unit,
    onPresetsChanged: ((List<TimerPreset>) -> List<TimerPreset>) -> Unit,
    startEnabled: Boolean,
    onStart: () -> Unit,
) {
    var isLongPressReset by remember { mutableStateOf(false) }
    val presetHeight = timerPresetPillHeight()

    LaunchedEffect(draft) {
        if (!draft.isZero) {
            isLongPressReset = false
        }
    }

    Layout(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp),
        content = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(4.dp))
                TickerTimerReadout(
                    text = formatTimer(draft),
                    autoSize = true,
                    setupCellExtraHeight = 24.dp,
                    numeralWidth = 82f,
                    rollDirection = TimerRollDirection.UP,
                    enableStagger = isLongPressReset,
                )
                Spacer(Modifier.height(6.dp))
                Keypad(
                    keyHeight = keyHeight,
                    onDigit = { char ->
                        isLongPressReset = false
                        onDigit(char)
                    },
                    onBackspace = {
                        isLongPressReset = false
                        onBackspace()
                    },
                    onResetDraft = {
                        isLongPressReset = true
                        onResetDraft()
                    },
                )
                TimerPresetGrid(
                    presets = presets,
                    headingTopPadding = 10.dp,
                    gridState = presetGridState,
                    revealPresetId = revealPresetId,
                    revealClearance = revealClearance,
                    onPresetRevealed = onPresetRevealed,
                    onPresetsChanged = onPresetsChanged,
                    onPreset = { preset ->
                        isLongPressReset = false
                        onPreset(preset)
                    },
                )
            }
            TimerEntryStart(startEnabled, onStart)
        },
    ) { children, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val body = children[0].measure(loose)
        val start = children[1].measure(loose)
        val naturalStart = body.height + TIMER_START_GAP.roundToPx()
        val naturalHeight = naturalStart + start.height
        val viewport = viewportHeight.roundToPx()
        val fullHeight = naturalHeight + hiddenRowsHeight().roundToPx()
        val rowStride = presetHeight.roundToPx() + TimerPresetRowSpacing.roundToPx()
        val expandedStart = fullHeight - start.height
        val collapsedStart = expandedStart - rowStride * extraPresetRowCount(presets.size)
        val dockStart = viewport - start.height
        val dockedStart = maxOf(collapsedStart, dockStart)
        val progress = presetGridState.rowsVisibility.value
        // Interpolate between fixed endpoints so Start never reverses as the rows catch up.
        val startY = maxOf(naturalStart, dockedStart + ((expandedStart - dockedStart) * progress).roundToInt())
        val fullGutter = (dockHeight + bottomClearance).roundToPx()
        val dockApproach = if (collapsedStart <= dockStart) ((fullGutter - dockHeight.roundToPx()) * (1f - progress)).roundToInt() else 0
        val bottomGutter = fullGutter - dockApproach
        layout(
            constraints.maxWidth,
            startY + start.height,
            mapOf(ScrollBodyNaturalHeight to naturalHeight, ScrollBodyBottomClearance to bottomGutter),
        ) {
            body.placeRelative(0, 0)
            start.placeRelative(0, startY)
        }
    }
}

@Composable
private fun Keypad(keyHeight: Dp = 76.dp, onDigit: (Char) -> Unit, onBackspace: () -> Unit, onResetDraft: () -> Unit) {
    val view = LocalView.current
    val rows = listOf("123", "456", "789")
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { c -> DigitKey(c, onDigit, Modifier.weight(1f), keyHeight) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Spacer(Modifier.weight(1f))
            DigitKey('0', onDigit, Modifier.weight(1f), keyHeight)
            KeyBox(
                height = keyHeight,
                modifier = Modifier.weight(1f),
                onClick = {
                    onBackspace()
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                },
                onLongClick = {
                    onResetDraft()
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                },
                container = MaterialTheme.colorScheme.surfaceContainerHigh,
                label = "Delete",
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Backspace,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun DigitKey(digit: Char, onDigit: (Char) -> Unit, modifier: Modifier = Modifier, keyHeight: Dp = 76.dp) {
    val view = LocalView.current
    KeyBox(height = keyHeight, modifier = modifier, onClick = {
        onDigit(digit)
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }, label = digit.toString()) {
        Text(
            digit.toString(),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = ClockFace.family(opticalSize = 30f, width = ClockFace.NORMAL, weight = 500),
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun KeyBox(
    height: Dp = 76.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    label: String,
    content: @Composable () -> Unit,
) {
    val buttonShape = RoundedCornerShape(38.dp)
    Box(
        modifier = modifier
            .height(height)
            .padding(2.dp)
            .luminousElasticClickable(
                shape = buttonShape,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .clip(buttonShape)
            .glass(buttonShape, container.copy(alpha = .88f), .84f, shadowElevation = 0.dp)
            .clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun RunningTimerBody(
    timer: ClockTimer,
    nowElapsedMillis: Long,
    isFinished: Boolean = false,
    onPauseResume: () -> Unit,
    dialScale: Float,
    dialEnabled: Boolean,
) {
    val remaining = if (isFinished) Duration.ZERO else timer.remaining(nowElapsedMillis)
    val progress = if (isFinished) 1f else timer.fractionLeft(nowElapsedMillis).coerceIn(0f, 1f)
    val size = 420.dp
    val surface = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .96f)
    val primary = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints {
            val circleSize = minOf(maxWidth, maxHeight, size)
            Box(
                modifier = Modifier
                    .size(circleSize)
                    .graphicsLayer { scaleX = dialScale; scaleY = dialScale }
                    .timerDialTap(dialEnabled, timer.state == TimerState.RUNNING, onPauseResume)
                    .clip(CircleShape)
                    .background(surface)
                    .border(1.25.dp, MaterialTheme.colorScheme.outline.copy(alpha = .12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                ExpressiveTimerRing(progress = progress, color = primary, running = timer.state == TimerState.RUNNING || isFinished)

                Column(Modifier.padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TickerTimerReadout(
                        text = formatTimer(remaining),
                        capHeight = 49.dp,
                        scale = 0.98f,
                        spacing = 0.5.dp,
                        digitWidth = 47.dp,
                        colonWidth = 13.dp,
                        rollDirection = TimerRollDirection.DOWN,
                        enableStagger = true,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isFinished) "TIME'S UP" else when (timer.state) {
                            TimerState.PAUSED -> timer.label.ifBlank { "Timer" }.uppercase()
                            TimerState.RUNNING -> timer.label.ifBlank { "Timer" }.uppercase()
                            else -> "READY"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFinished) primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .65f),
                        letterSpacing = 1.8.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    if (isFinished) FinishedTimerName(timer)
                }
            }
        }
    }
}

@Composable
private fun FinishedTimerName(timer: ClockTimer) {
    if (timer.label.isNotBlank() && timer.label != "Timer") {
        Text(
            timer.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

/** Material Expressive-inspired organic progress ring. */
@Composable
private fun ExpressiveTimerRing(progress: Float, color: Color, running: Boolean) {
    val phase = remember { Animatable(0f) }
    val waveFraction by animateFloatAsState(
        targetValue = if (running) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = 360f,
        ),
        label = "timerWaveAmount",
    )

    // Keep the phase moving only while running. When paused, the phase coroutine is cancelled
    // but the wave amount eases smoothly back to a flat circle. Resuming reverses that transition.
    LaunchedEffect(running) {
        if (running) {
            while (true) {
                phase.animateTo(
                    targetValue = phase.value + (Math.PI * 2).toFloat(),
                    animationSpec = tween(5200, easing = LinearEasing),
                )
            }
        }
    }

    Canvas(Modifier.fillMaxSize().padding(10.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = (size.minDimension / 2f) - 14.dp.toPx()
        val amplitude = 8.dp.toPx() * waveFraction
        val activeSweep = 360f * progress

        val backgroundPath = buildSquigglePath(
            center = center,
            radius = baseRadius,
            startDegrees = 0f,
            sweepDegrees = 360f,
            amplitude = amplitude,
            phase = phase.value,
        )
        val activePath = buildSquigglePath(
            center = center,
            radius = baseRadius,
            startDegrees = 0f,
            sweepDegrees = activeSweep,
            amplitude = amplitude,
            phase = phase.value,
        )

        drawPath(
            path = backgroundPath,
            color = color.copy(alpha = .10f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 11.dp.toPx(),
                cap = StrokeCap.Round,
            ),
        )
        if (progress > 0f) {
            drawPath(
                path = activePath,
                color = color,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 11.dp.toPx(),
                    cap = StrokeCap.Round,
                ),
            )
        }
    }
}

private fun buildSquigglePath(
    center: Offset,
    radius: Float,
    startDegrees: Float,
    sweepDegrees: Float,
    amplitude: Float,
    phase: Float,
): Path {
    val path = Path()
    val steps = maxOf(96, (kotlin.math.abs(sweepDegrees) / 1.25f).toInt())

    fun point(degrees: Float): Offset {
        val angle = Math.toRadians((degrees - 90f).toDouble())
        // Tight, expressive waves with several nearby frequencies so the outline feels organic
        // without developing a visible seam.
        val primary = kotlin.math.sin(angle * 16.0 + phase)
        val secondary = kotlin.math.sin(angle * 11.0 - phase * 0.68) * 0.34
        val tertiary = kotlin.math.sin(angle * 23.0 + phase * 1.30) * 0.13
        val wave = amplitude * (primary + secondary + tertiary)
        val r = radius + wave.toFloat()
        return Offset(
            center.x + kotlin.math.cos(angle).toFloat() * r,
            center.y + kotlin.math.sin(angle).toFloat() * r,
        )
    }

    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val degrees = startDegrees + sweepDegrees * t
        val p = point(degrees)
        if (i == 0) {
            path.moveTo(p.x, p.y)
        } else {
            val previousDegrees = startDegrees + sweepDegrees * ((i - 1) / steps.toFloat())
            val previous = point(previousDegrees)
            val midpoint = Offset((previous.x + p.x) / 2f, (previous.y + p.y) / 2f)
            path.quadraticBezierTo(previous.x, previous.y, midpoint.x, midpoint.y)
            if (i == steps) path.lineTo(p.x, p.y)
        }
    }
    if (sweepDegrees >= 359f) path.close()
    return path
}

@Composable
private fun TimerEntryStart(enabled: Boolean, onStart: () -> Unit, wide: Boolean = false) {
    SubcomposeLayout(Modifier.fillMaxWidth().height(TIMER_ROW_HEIGHT).padding(horizontal = 12.dp)) { constraints ->
        val full = constraints.maxWidth
        val h = constraints.maxHeight
        val rowWidth = subcompose("timerRowProbe") {
            DigitRow(
                part = "00",
                capHeight = 66.dp,
                color = MaterialTheme.colorScheme.primary,
                separator = true,
            )
        }.first().measure(Constraints()).width

        val natural = subcompose("timerStartProbe") {
            WidePill(
                text = "Start",
                icon = Icons.Rounded.PlayArrow,
                onClick = {},
                height = TIMER_ROW_HEIGHT,
                compact = true,
                fillWidth = false,
                contentPaddingH = 28.dp,
                glow = false,
            )
        }.first().measure(Constraints(minHeight = h, maxHeight = h)).width

        val width = if (wide) minOf(full, 220.dp.roundToPx())
            else maxOf(rowWidth - TIMER_ROW_INSET.roundToPx(), natural).coerceAtMost(full)
        val button = subcompose("timerStartButton") {
            WidePill(
                text = "Start", icon = Icons.Rounded.PlayArrow, onClick = onStart,
                container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .72f),
                content = MaterialTheme.colorScheme.onPrimaryContainer,
                height = TIMER_ROW_HEIGHT, compact = true, contentPaddingH = 28.dp, glow = false,
                enabled = enabled, backdrop = MaterialTheme.colorScheme.background,
            )
        }.single().measure(Constraints.fixed(width, h))
        layout(full, h) { button.placeRelative((full - width) / 2, 0) }
    }
}

@Composable
private fun TimerControls(
    hasTimer: Boolean,
    running: Boolean,
    isFinished: Boolean = false,
    onPauseResume: () -> Unit,
    incrementLabel: String,
    onExtend: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isFinished) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(TIMER_ROW_HEIGHT)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            WidePill(
                text = "Dismiss",
                icon = Icons.Rounded.Close,
                onClick = onCancel,
                container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f),
                content = MaterialTheme.colorScheme.onTertiaryContainer,
                height = TIMER_ROW_HEIGHT,
                compact = true,
                fillWidth = true,
                glow = false,
            )
        }
        return
    }
    val split by animateFloatAsState(
        targetValue = if (hasTimer) 1f else 0f,
        animationSpec = tween(TIMER_SPLIT_MS, delayMillis = if (hasTimer) TIMER_EXPAND_LEAD_MS else 0),
        label = "timerControlsSplit",
    )
    if (!hasTimer && split <= 0f) return
    Row(
        modifier.fillMaxWidth().height(TIMER_ROW_HEIGHT).padding(horizontal = 20.dp)
            .graphicsLayer { alpha = split },
        horizontalArrangement = Arrangement.spacedBy(TIMER_GAP * split),
    ) {
        WidePill(
            text = if (running) "Pause" else "Resume",
            icon = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            onClick = onPauseResume, modifier = Modifier.weight(1f),
            height = TIMER_ROW_HEIGHT, compact = true, glow = false, enabled = hasTimer,
        )
        WidePill(
            text = incrementLabel, icon = Icons.Rounded.Add, onClick = onExtend,
            modifier = Modifier.weight(1f), height = TIMER_ROW_HEIGHT, compact = true, glow = false,
            enabled = hasTimer,
        )
        WidePill(
            text = "Cancel", icon = Icons.Rounded.Close, onClick = onCancel,
            modifier = Modifier.weight(1f), height = TIMER_ROW_HEIGHT, outlined = true,
            content = MaterialTheme.colorScheme.onSurface, compact = true, glow = false,
            enabled = hasTimer,
        )
    }
}

private val TIMER_START_GAP = 22.dp
private val TIMER_GAP = 6.dp
private val TIMER_ROW_HEIGHT = 56.dp
private val TIMER_ROW_INSET = 10.dp
private const val TIMER_EXPAND_LEAD_MS = 95
private const val TIMER_SPLIT_MS = 150

