package app.expressiveclock.ui.screens

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.expressiveclock.core.WorldCity
import app.expressiveclock.ui.WorldClockDigitalReadout
import app.expressiveclock.ui.remember24HourFormat
import app.expressiveclock.data.HourFormat
import app.expressiveclock.ui.rememberWallTicker
import app.expressiveclock.ui.sheets.prettify
import app.expressiveclock.ui.theme.WorldClockType
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Enough room for a comfortable clock pane and two real city-card columns. */
internal fun useWideClockPages(width: Float, height: Float, fontScale: Float): Boolean =
    width >= maxOf(720f, 2f * (132f * fontScale * 2f + 26f) + 56f) && height >= 520f

/** A retained two-pane clock destination, with only its active functional pane accepting input. */
@Composable
internal fun WideClockPages(
    worldSelected: Boolean,
    clockOnly: Boolean = false,
    alarmDetailsOnly: Boolean = false,
    panesOnly: Boolean = false,
    clockProgress: (() -> Float)? = null,
    lookAheadGlow: LookAheadGlow? = null,
    lookAheadProgress: () -> Float = { 0f },
    cities: List<WorldCity>, selectedCityId: String?,
    onSelectCity: (WorldCity) -> Unit, onShowLocalTime: () -> Unit,
    alarmContent: @Composable (Modifier) -> Unit,
    showAlarmEditor: Boolean,
    alarmEditor: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    paneInsets: PaddingValues = PaddingValues(),
    worldHourFormat: HourFormat = HourFormat.SYSTEM,
) {
    val showLookAhead by remember(lookAheadProgress) { derivedStateOf { lookAheadProgress() > 0f } }
    val lookAheadInteractive by remember(lookAheadProgress) { derivedStateOf { lookAheadProgress() >= .999f } }
    val presentation = LocalWorldClockPresentation.current
    val toggleScope = rememberCoroutineScope()
    var toggleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val now by rememberWallTicker()
    val preview = if (worldSelected) presentation.preview else null
    val worldNow = if (worldSelected) presentation.displayTime(now) else now
    val local = prettify(ZoneId.systemDefault().id).copy(region = "Local Time")
    val selected = cities.firstOrNull { it.id == selectedCityId } ?: local
    val clockCity = if (worldSelected) selected else local
    val motion = remember { Animatable(if (worldSelected) 1f else 0f) }
    LaunchedEffect(worldSelected) {
        val target = if (worldSelected) 1f else 0f
        if (motion.value == target && !motion.isRunning) return@LaunchedEffect
        if (ValueAnimator.areAnimatorsEnabled())
            motion.animateTo(target, spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = .001f))
        else motion.snapTo(target)
    }
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val use24h = remember24HourFormat(if (worldSelected) worldHourFormat else HourFormat.SYSTEM)
    val scrollConnection = remember(worldSelected, clockOnly) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!worldSelected || clockOnly || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y > 0f && presentation.grid.canScrollBackward) return Offset.Zero
                toggleJob?.cancel()
                val old = presentation.collapse.floatValue
                val range = with(density) { 280.dp.toPx() }
                presentation.collapse.floatValue = (old - available.y / range).coerceIn(0f, 1f)
                return Offset(0f, (old - presentation.collapse.floatValue) * range)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!worldSelected || clockOnly || presentation.collapse.floatValue in listOf(0f, 1f)) return Velocity.Zero
                val start = presentation.collapse.floatValue
                androidx.compose.animation.core.animate(start, worldClockSnapTarget(start, -available.y / density.density),
                    animationSpec = tween(260)) { value, _ -> presentation.collapse.floatValue = value }
                return Velocity(0f, available.y)
            }
        }
    }
    BoxWithConstraints(modifier.nestedScroll(scrollConnection).fillMaxSize().then(if (clockOnly) Modifier else Modifier.worldClockAmbient(scheme.primary, scheme.surface.luminance() < .5f))) {
        val pane = (maxWidth - 24.dp) / 2
        val cityFadeBounds = remember(pane) { cityLightLayerOutsets((pane - 26.dp) / 2) }
        val alarmFadeBounds = remember { LayerOutsets(32.dp) }
        val dial = minOf(pane - 24.dp, maxHeight - 148.dp, 320.dp).coerceAtLeast(100.dp)
        val top = ((maxHeight - dial - 124.dp) / 2).coerceAtLeast(8.dp)
        var lookAheadHeight by remember { mutableIntStateOf(0) }
        var detailsHeight by remember { mutableIntStateOf(0) }
        val clockLift = {
            val compactHeight = with(density) { (CompactChevronFootprint + 6.dp).roundToPx() }
            val availableLift = with(density) { (top - 8.dp).roundToPx() }
            val fullLift = ((lookAheadHeight - compactHeight).coerceAtLeast(0) / 2).coerceAtMost(availableLift)
            (fullLift * lookAheadProgress()).roundToInt()
        }
        val leftClock = (pane - dial) / 2
        val rightClock = pane + 24.dp + leftClock
        val editorVisible = showAlarmEditor && !worldSelected
        val clockAlpha = animateFloatAsState(if (editorVisible) 0f else 1f, tween(200), label = "clockEditorVisibility")

        // Pager destinations retain their own two-pane content. Do not leave an invisible
        // outgoing pane over the clock: its touch blocker would swallow page swipes.
        if (!clockOnly && !worldSelected) Box(Modifier.width(pane).fillMaxHeight().graphicsLayer {
            outsets = alarmFadeBounds
            alpha = (1f - motion.value * 1.65f).coerceIn(0f, 1f)
            translationX = -24.dp.toPx() * motion.value
        }.inactiveClockPane(worldSelected), contentAlignment = Alignment.TopCenter) {
            alarmContent(Modifier.width(minOf(pane - 16.dp, 520.dp)).fillMaxHeight())
        }
        if (!clockOnly && worldSelected) Box(Modifier.offset(x = pane + 24.dp).width(pane).fillMaxHeight()
            .graphicsLayer {
                outsets = cityFadeBounds
                // Each card and its halo share one staggered entrance below. A second
                // pane fade compounds opacity and makes faint lighting arrive late.
            }
            .inactiveClockPane(!worldSelected), contentAlignment = Alignment.Center) {
            androidx.compose.runtime.CompositionLocalProvider(LocalWorldHourFormat provides worldHourFormat) {
                SavedLocationGrid(
                    cities = cities, localCity = local,
                    onShowLocalTime = onShowLocalTime, selectedCityId = selectedCityId, nowUtcMillis = worldNow,
                    onSelectCity = onSelectCity, state = presentation.grid,
                    entranceVisible = worldSelected, centreShortContent = true,
                    topClearance = paneInsets.calculateTopPadding(),
                    bottomClearance = paneInsets.calculateBottomPadding(),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        // No AnimatedContent or keys around the clock: the hands and second-hand frame source
        // survive every Alarm/World switch, including interrupted position animations.
        if (!panesOnly) {
            val clockCollapse by remember(alarmDetailsOnly, presentation, clockProgress, motion) {
                derivedStateOf {
                    val collapse = presentation.collapse.floatValue
                    if (alarmDetailsOnly || collapse == 0f) 0f else
                        collapse * (clockProgress?.invoke() ?: motion.value)
                }
            }
            Box(Modifier.offset {
                IntOffset(with(density) { (rightClock + (leftClock - rightClock) * (clockProgress?.invoke() ?: motion.value)).roundToPx() },
                    with(density) { top.roundToPx() } - clockLift())
            }.size(dial).graphicsLayer { alpha = clockAlpha.value; outsets = LayerOutsets(dial * .4f); clip = false }
                .then(if (editorVisible) Modifier.clearAndSetSemantics {} else Modifier)
                .then(if (worldSelected) Modifier.draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        toggleJob?.cancel()
                        presentation.collapse.floatValue = (presentation.collapse.floatValue - delta / with(density) { dial.toPx() }).coerceIn(0f, 1f)
                    },
                    onDragStopped = { velocity ->
                        val start = presentation.collapse.floatValue
                        toggleJob = toggleScope.launch {
                            androidx.compose.animation.core.animate(start, worldClockSnapTarget(start, -velocity / density.density),
                                animationSpec = tween(260)) { value, _ -> presentation.collapse.floatValue = value }
                        }
                    },
                ).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = "Switch clock style") {
                    toggleJob?.cancel()
                    toggleJob = toggleScope.launch {
                        val start = presentation.collapse.floatValue
                        androidx.compose.animation.core.animate(start, if (start < .5f) 1f else 0f, animationSpec = tween(260)) { value, _ -> presentation.collapse.floatValue = value }
                    }
                } else Modifier), contentAlignment = Alignment.Center) {
                WorldClockHeader(clockCity, worldNow, dial,
                    clockCollapse, showDetails = false, use24h = use24h, preview = preview,
                    heldTime = if (worldSelected) presentation.scrubAnchor else null,
                    handSampleAt = if (worldSelected) presentation.handSampleAt else null)
            }

            val detailsProgress = remember(clockProgress, alarmDetailsOnly) {
                { if (alarmDetailsOnly) 0f else (clockProgress?.invoke() ?: motion.value) }
            }
            // Give each label most of the swipe to fade, with a softer overlap at the centre.
            val showLocation by remember(detailsProgress) { derivedStateOf { detailsProgress() > .30f } }
            val showLocalTime by remember(detailsProgress) { derivedStateOf { detailsProgress() < .70f } }
            val locationIsPrimary by remember(detailsProgress) { derivedStateOf { detailsProgress() >= .5f } }
            Box(Modifier.offset {
                IntOffset(with(density) { ((pane + 24.dp) * (1f - (clockProgress?.invoke() ?: motion.value))).roundToPx() },
                    with(density) { (top + worldClockDetailsTop(dial, clockCollapse, use24h)).roundToPx() } - clockLift())
            }.width(pane).graphicsLayer { alpha = clockAlpha.value }
                .then(if (editorVisible) Modifier.clearAndSetSemantics {} else Modifier)) {
                if (showLocalTime) {
                    val localUse24h = remember24HourFormat(HourFormat.SYSTEM)
                    val localTime = local.timeAt(now)
                    val digits = localTime.format(DateTimeFormatter.ofPattern(if (localUse24h) "HH:mm:ss" else "hh:mm:ss"))
                    Column(
                        Modifier.fillMaxWidth().graphicsLayer { alpha = clockDetailsFade(1f - detailsProgress()) }
                            .then(if (locationIsPrimary) Modifier.clearAndSetSemantics {} else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            WorldClockDigitalReadout(digits, local.zone.id,
                                scheme.onSurface, scheme.primary, modifier = Modifier.weight(1f))
                            if (!localUse24h) Text(localTime.format(DateTimeFormatter.ofPattern("a", locale)),
                                style = WorldClockType.secondary(14.sp), color = scheme.onSurface)
                        }
                        Text(localTime.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)),
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
                if (showLocation) {
                    Column(
                        Modifier.fillMaxWidth().onSizeChanged { detailsHeight = it.height }
                            .graphicsLayer { alpha = clockDetailsFade(detailsProgress()) }
                            .then(if (locationIsPrimary) Modifier else Modifier.clearAndSetSemantics {}),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WorldClockCityTitle(selected, scheme.onSurface)
                        val description = selected.timeAt(presentation.displayTime(now))
                            .format(DateTimeFormatter.ofPattern("zzzz · EEE, d MMM", locale))
                        WorldClockSubtitle(description)
                    }
                }
            }
            if (lookAheadGlow != null && showLookAhead) {
                WorldClockTools(
                    glow = lookAheadGlow,
                    use24h = use24h,
                    alwaysExpanded = true,
                    interactive = lookAheadInteractive,
                    modifier = Modifier.offset {
                        IntOffset(0, with(density) {
                            (top + worldClockDetailsTop(dial, presentation.collapse.floatValue, use24h) + 8.dp)
                                .roundToPx()
                        } + detailsHeight - clockLift() + (48.dp.toPx() * (1f - lookAheadProgress())).roundToInt())
                    }.width(pane).onSizeChanged { lookAheadHeight = it.height }
                        .graphicsLayer { alpha = lookAheadProgress() }
                        .then(if (lookAheadInteractive) Modifier else Modifier.clearAndSetSemantics {}),
                )
            }
        }
        if (!clockOnly && showAlarmEditor) Box(Modifier.offset(x = pane + 24.dp).width(pane).fillMaxHeight()
            .graphicsLayer { alpha = if (editorVisible) 1f else 0f }
            .inactiveClockPane(!editorVisible)) { alarmEditor() }
    }
}

private fun clockDetailsFade(progress: Float): Float {
    val fraction = ((progress - .30f) / .70f).coerceIn(0f, 1f)
    return fraction * fraction * (3f - 2f * fraction)
}

/** Invisible outgoing panes neither intercept touches nor expose duplicate accessibility content. */
private fun Modifier.inactiveClockPane(inactive: Boolean): Modifier = if (!inactive) this else
    clearAndSetSemantics {}.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
