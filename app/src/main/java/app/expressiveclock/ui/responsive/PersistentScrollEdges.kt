package app.expressiveclock.ui.responsive

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.expressiveclock.ui.progressiveFalloffs
import app.expressiveclock.ui.DockFalloffRadius
import app.expressiveclock.ui.dockFalloffBand

// A scroll body may position its footer lower than its natural content height.
internal val ScrollBodyNaturalHeight = HorizontalAlignmentLine(::maxOf)
internal val ScrollBodyBottomClearance = HorizontalAlignmentLine(::maxOf)

/** Fixed viewport falloffs, with end gutters so the first/last controls can rest in clear space.
 * Whether edges are needed depends on measured content, never the current scroll offset.
 * Fitting content keeps its original geometry and does not incur a blur layer.
 */
@Composable
internal fun Modifier.persistentScrollEdges(
    state: ScrollState,
    background: Color = MaterialTheme.colorScheme.background,
    band: Dp = 32.dp,
    preserveBackdrop: Boolean = false,
    dockClearance: Dp = 0.dp,
    topClearance: Dp = 0.dp,
    reserveTopGutter: Boolean = true,
    dockTopBlurRadius: Dp? = null,
): Modifier {
    var viewport by remember { mutableIntStateOf(0) }
    var overflowing by remember { mutableStateOf(false) }
    val floatingDock = dockClearance > 0.dp
    val topRadius = dockTopBlurRadius.takeIf { floatingDock }
    val mirrored = topRadius != null
    val endBand = if (floatingDock) dockFalloffBand(dockClearance) else band
    val scrollRamp = with(LocalDensity.current) { band.toPx() }.coerceAtLeast(1f)
    val extension = if (floatingDock) Modifier.layout { measurable, constraints ->
        val extra = dockClearance.roundToPx()
        val viewportHeight = constraints.maxHeight
        val child = measurable.measure(constraints.copy(minHeight = viewportHeight + extra, maxHeight = viewportHeight + extra))
        // Keep the fixed controls anchored to the original viewport while the list draws behind them.
        layout(child.width, viewportHeight) { child.placeRelative(0, 0) }
    } else Modifier
    return then(extension).onSizeChanged { viewport = it.height }
        .progressiveFalloffs(
            background, startBand = if (mirrored) maxOf(band, topClearance - 12.dp) else band, endBand = endBand,
            radius = topRadius ?: 14.dp,
            endRadius = if (floatingDock) DockFalloffRadius else 14.dp,
            startRampFraction = if (mirrored) .5f else 1f,
            startStrength = { if (mirrored) (state.value / scrollRamp).coerceIn(0f, 1f) else 1f },
            preserveBackdrop = preserveBackdrop, enabled = { overflowing },
        )
        .verticalScroll(state)
        .layout { measurable, constraints ->
            // Scroll supplies a viewport-sized minimum. Add dock padding to the natural
            // content height before applying that minimum, or short content can scroll empty.
            val child = measurable.measure(if (floatingDock) constraints.copy(minHeight = 0) else constraints)
            val naturalHeight = child[ScrollBodyNaturalHeight].takeUnless { it == AlignmentLine.Unspecified } ?: child.height
            // The fixed toolbar inset scrolls with the content inside the full-screen blur.
            val topInset = topClearance.roundToPx()
            val needsTopGutter = reserveTopGutter && viewport > 0 &&
                naturalHeight > viewport - dockClearance.roundToPx() - topInset
            val topGutter = topInset + if (needsTopGutter) band.roundToPx() else 0
            val bottomGutter = if (floatingDock) {
                child[ScrollBodyBottomClearance].takeUnless { it == AlignmentLine.Unspecified }
                    ?: timerDockBottomPadding(dockClearance).roundToPx()
            } else topGutter
            val contentHeight = child.height + topGutter + bottomGutter
            val needsEdges = viewport > 0 && contentHeight > viewport
            if (overflowing != needsEdges) overflowing = needsEdges
            layout(child.width, contentHeight.coerceAtLeast(constraints.minHeight)) {
                child.placeRelative(0, topGutter)
            }
        }
}

internal fun timerDockBottomPadding(dockClearance: Dp): Dp = dockFalloffBand(dockClearance) + 8.dp
