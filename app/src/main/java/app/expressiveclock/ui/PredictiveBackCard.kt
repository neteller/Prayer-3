package app.expressiveclock.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import android.os.Build
import android.view.RoundedCorner
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

private const val NATIVE_MIN_SCALE = .85f
private val gestureEasing = CubicBezierEasing(.1f, .1f, 0f, 1f)
private val commitEasing = PathEasing(Path().apply {
    moveTo(0f, 0f)
    cubicTo(.05f, 0f, .133333f, .06f, .166666f, .4f)
    cubicTo(.208333f, .82f, .25f, 1f, 1f, 1f)
})

/** Pixel cross-activity motion applied to Clock's retained Compose pages. */
internal class PredictiveBackCard {
    var active by mutableStateOf(false)
        private set
    private var progress by mutableFloatStateOf(0f)
    private var exitProgress by mutableFloatStateOf(0f)
    private var edge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
    private var initialTouchY by mutableFloatStateOf(0f)
    private var touchDeltaY by mutableFloatStateOf(0f)

    fun update(event: BackEventCompat) {
        if (event.swipeEdge != BackEventCompat.EDGE_LEFT && event.swipeEdge != BackEventCompat.EDGE_RIGHT) return
        if (!active) {
            initialTouchY = event.touchY
            edge = event.swipeEdge
            active = true
        }
        progress = event.progress.coerceIn(0f, 1f)
        touchDeltaY = event.touchY - initialTouchY
    }

    fun reset() {
        active = false
        progress = 0f
        exitProgress = 0f
        touchDeltaY = 0f
    }

    suspend fun settle(exit: Boolean) {
        if (exit) {
            Animatable(exitProgress).animateTo(1f, tween(450, easing = LinearEasing)) {
                exitProgress = value
            }
        } else {
            Animatable(progress).animateTo(0f, spring(dampingRatio = 1f, stiffness = 1500f)) {
                progress = value.coerceIn(0f, 1f)
            }
        }
    }

    // WindowManager repositions the departing activity only for a left-edge gesture.
    @Composable
    fun foreground(modifier: Modifier): Modifier {
        val shape = RoundedCornerShape(predictiveWindowCorner())
        return modifier.graphicsLayer {
            if (active) {
                val gesture = gestureEasing.transform(progress)
                val release = releaseFraction()
                val settle = commitEasing.transform(release)
                val scale = gestureScale(gesture)
                val inset = (size.width * (1f - NATIVE_MIN_SCALE) / 2f - 8.dp.toPx()).coerceAtLeast(0f)
                val shift = if (edge == BackEventCompat.EDGE_LEFT) inset * gesture else 0f
                val releaseShift = 96.dp.toPx() - size.width * (1f - scale) / 2f
                translationX = shift + releaseShift * settle
                translationY = verticalOffset(size.height, scale, 8.dp.toPx()) * (1f - settle)
                scaleX = scale + (1f - scale) * settle
                scaleY = scaleX
                alpha = (1f - release * 5f).coerceAtLeast(0f)
                this.shape = shape
                clip = true
            } else {
                translationX = 0f
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
                clip = false
            }
        }
    }

    @Composable
    fun background(modifier: Modifier): Modifier {
        val shape = RoundedCornerShape(predictiveWindowCorner())
        val dim = if (MaterialTheme.colorScheme.background.luminance() > .5f) .20f else .80f
        return modifier.drawWithContent {
            drawContent()
            if (active) drawRect(Color.Black, alpha = dim * (1f - releaseFraction()))
        }.graphicsLayer {
            if (active) {
                val scale = gestureScale(gestureEasing.transform(progress))
                val remaining = 1f - commitEasing.transform(releaseFraction())
                translationX = -96.dp.toPx() * remaining
                translationY = verticalOffset(size.height, scale, 8.dp.toPx()) * remaining
                scaleX = 1f - (1f - scale) * remaining
                scaleY = scaleX
                this.shape = shape
                clip = true
            } else {
                translationX = 0f
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
                clip = false
            }
        }
    }

    private fun gestureScale(progress: Float) = 1f - (1f - NATIVE_MIN_SCALE) * progress

    private fun verticalOffset(height: Float, scale: Float, margin: Float): Float {
        if (height <= 0f) return 0f
        val limit = (height * (1f - scale) / 2f - margin).coerceAtLeast(0f)
        val ratio = (abs(touchDeltaY) / (height / 2f)).coerceIn(0f, 1f)
        val decelerated = ratio * (2f - ratio)
        return Math.copySign(limit * decelerated, touchDeltaY)
    }

    private fun releaseFraction() = (.5 - .5 * cos(PI * exitProgress)).toFloat()
}

@Composable
private fun predictiveWindowCorner(): androidx.compose.ui.unit.Dp {
    val view = LocalView.current
    val radius = if (Build.VERSION.SDK_INT >= 31) {
        view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
    } else 0
    return if (radius > 0) with(LocalDensity.current) { radius.toDp() } else 32.dp
}

@Composable
internal fun PredictiveBackCardHandler(
    card: PredictiveBackCard,
    enabled: Boolean,
    canAnimateExit: () -> Boolean = { true },
    onBack: suspend (animated: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var settling by remember(card) { mutableStateOf<Job?>(null) }
    var committing by remember(card) { mutableStateOf(false) }
    // Keep handling Back during the exit so a second press cannot pop the parent too.
    PredictiveBackHandler(enabled = enabled || committing) { events ->
        if (committing || !enabled) {
            events.collect { }
            return@PredictiveBackHandler
        }
        settling?.cancel()
        card.reset()
        try {
            events.collect { card.update(it) }
        } catch (_: CancellationException) {
            settling = scope.launch {
                card.settle(exit = false)
                card.reset()
            }
            return@PredictiveBackHandler
        }
        val animated = card.active && canAnimateExit()
        committing = true
        settling = scope.launch {
            try {
                if (card.active) card.settle(exit = animated)
                if (!animated) card.reset()
                onBack(animated)
            } finally {
                card.reset()
                committing = false
            }
        }
    }
}
