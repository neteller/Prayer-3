package app.expressiveclock.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Keep the grid viewport fixed while measuring the glass overlay for content padding and drag-edge clearance. */
@Composable
internal fun WorldClockGridWithLookAhead(
    use24h: Boolean,
    modifier: Modifier = Modifier,
    horizontalContentInset: Dp = 0.dp,
    grid: @Composable (topClearance: Dp) -> Unit,
) {
    val source = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    val radius = with(LocalDensity.current) { 14.dp.toPx() }
    val backdrop = remember(source, frost, radius) { LookAheadBackdrop(source, frost, radius) }
    val glow = remember { LookAheadGlow() }
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    SubcomposeLayout(modifier.then(glow.behindContent(colors.primary, colors.surface.luminance() < .5f))) { constraints ->
        val inset = horizontalContentInset.roundToPx().coerceAtMost(constraints.maxWidth / 2)
        val card = subcompose("lookAhead") {
            WorldClockTools(use24h = use24h, backdrop = backdrop, glow = glow)
        }.single().measure(Constraints(maxWidth = constraints.maxWidth - inset * 2, maxHeight = constraints.maxHeight))
        val topClearance = card.height.toDp()
        val locations = subcompose("locations") {
            Box(Modifier.fillMaxSize().then(backdrop.sourceModifier)) {
                grid(topClearance)
            }
        }.single().measure(constraints)
        layout(locations.width, locations.height) {
            locations.placeRelative(0, 0)
            card.placeRelative(inset, 0)
        }
    }
}

internal class LookAheadBackdrop(
    private val source: GraphicsLayer,
    private val frost: GraphicsLayer,
    radius: Float,
) {
    private val effect = BlurEffect(radius, radius, TileMode.Clamp)
    private val sampleMargin = (radius * 2).roundToInt()
    private var gridCoordinates: LayoutCoordinates? = null
    private var cardCoordinates: LayoutCoordinates? = null

    val sourceModifier = Modifier.onPlaced { gridCoordinates = it }.drawWithContent {
        if (Build.VERSION.SDK_INT >= 31 && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            source.record { this@drawWithContent.drawContent() }
            drawLayer(source)
        } else {
            drawContent()
        }
    }

    /** Sample the existing grid's display list. The card's text and controls are drawn last. */
    fun frostModifier(color: Color, opacity: Float, strength: Float): Modifier =
        Modifier.onPlaced { cardCoordinates = it }.drawWithContent {
            val grid = gridCoordinates
            val card = cardCoordinates
            val canBlur = strength > .001f && Build.VERSION.SDK_INT >= 31 &&
                drawContext.canvas.nativeCanvas.isHardwareAccelerated &&
                source.size.width > 0 && grid?.isAttached == true && card?.isAttached == true
            if (canBlur && grid != null && card != null) {
                val origin = grid.localPositionOf(card)
                // Sample a margin outside the card before clipping, so the blur can cross its edges.
                frost.record(IntSize(
                    size.width.roundToInt() + sampleMargin * 2,
                    size.height.roundToInt() + sampleMargin * 2,
                )) {
                    translate(sampleMargin - origin.x, sampleMargin - origin.y) { drawLayer(source) }
                }
                frost.renderEffect = effect
                frost.alpha = strength
                translate(-sampleMargin.toFloat(), -sampleMargin.toFloat()) { drawLayer(frost) }
            }
            val tintAlpha = if (canBlur) opacity else .95f
            drawRect(color.copy(alpha = tintAlpha * strength))
            drawContent()
        }
}


/** Locate the panel in the same coordinates as the layer beneath the location cards. */
internal class LookAheadGlow {
    private var panelPosition by mutableStateOf(Offset.Zero)
    private var panelSize by mutableStateOf(IntSize.Zero)
    private var layerPosition by mutableStateOf(Offset.Zero)
    private var shape by mutableStateOf<Shape?>(null)
    private var strength by mutableFloatStateOf(0f)

    val trackPanel = Modifier.onGloballyPositioned {
        panelPosition = it.positionInRoot()
        panelSize = it.size
    }

    fun update(shape: Shape, strength: Float) {
        this.shape = shape
        this.strength = strength
    }

    fun clear() {
        strength = 0f
    }

    fun behindContent(accent: Color, dark: Boolean, visibility: () -> Float = { 1f }): Modifier =
        Modifier.onGloballyPositioned { layerPosition = it.positionInRoot() }.drawWithCache {
            val panelShape = shape
            if (panelShape == null || panelSize.width <= 0 || panelSize.height <= 0) {
                onDrawBehind {}
            } else {
                val size = Size(panelSize.width.toFloat(), panelSize.height.toFloat())
                val origin = panelPosition - layerPosition
                val outline = Path().apply { addOutline(panelShape.createOutline(size, layoutDirection, this@drawWithCache)) }
                val centre = Offset(size.width * .52f, size.height * .88f)
                val radius = size.width * .68f
                val brush = Brush.radialGradient(
                    listOf(accent.copy(alpha = if (dark) .045f else .15f), Color.Transparent),
                    centre, radius,
                )
                onDrawBehind {
                    val alpha = strength * visibility()
                    if (alpha > 0f) translate(origin.x, origin.y) {
                        clipPath(outline, ClipOp.Difference) {
                            withTransform({ scale(1f, .55f, centre) }) {
                                drawCircle(brush, radius, centre, alpha = alpha)
                            }
                        }
                    }
                }
            }
        }
}
