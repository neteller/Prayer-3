package app.expressiveclock.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.animateBounds
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.unit.sp
import app.expressiveclock.data.TimerPreset
import app.expressiveclock.data.formatPresetLabel
import app.expressiveclock.ui.luminousElasticClickable
import app.expressiveclock.ui.progressiveFalloffs
import app.expressiveclock.ui.sheets.AlarmEditorDragHandle
import app.expressiveclock.ui.sheets.AlarmSheetShape
import app.expressiveclock.ui.sheets.SheetHeaderButton

@Composable
internal fun timerPresetPillHeight() = with(LocalDensity.current) {
    maxOf(54.dp, MaterialTheme.typography.labelLarge.lineHeight.toDp() + 16.dp)
}

private const val PresetColumns = 4
internal val TimerPresetRowSpacing = 8.dp
internal fun extraPresetRowCount(presetCount: Int): Int = (presetCount - 1).coerceAtLeast(0) / PresetColumns
internal fun <T> presetRows(presets: List<T>): List<List<T>> = presets.chunked(PresetColumns)

internal fun timerPresetRowGlide(row: Int, progress: Float): Float {
    val delay = (row - 1).coerceIn(0, 2) * .07f
    return ((progress - delay) / (1f - delay)).coerceIn(0f, 1f)
}

/** Bottom of the lowest moving row, in row strides below the stationary first row. */
internal fun timerPresetTailExtent(rows: Int, progress: Float): Float =
    (1..rows).maxOfOrNull { it * timerPresetRowGlide(it, progress) } ?: 0f

internal data class TimerPresetGridState(
    val rowsVisibility: State<Float>,
    val chevronVisibility: State<Float>,
    val rowsExpanded: Boolean,
    val onToggleRows: (() -> Unit)?,
)

private val TimerPresetPlacement = BoundsTransform { _, _ -> alarmCardPlacementSpring() }

@Composable
internal fun TimerPresetGrid(
    presets: List<TimerPreset>,
    onPreset: (TimerPreset) -> Unit,
    onPresetsChanged: ((List<TimerPreset>) -> List<TimerPreset>) -> Unit,
    headingTopPadding: Dp,
    gridState: TimerPresetGridState,
    revealPresetId: String?,
    revealClearance: Dp,
    onPresetRevealed: (String) -> Unit,
) {
    val (rowsVisibility, chevronVisibility, rowsExpanded, onToggleRows) = gridState
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val shownIds = remember { presets.mapTo(mutableSetOf()) { it.id } }
    var retained by remember { mutableStateOf(presets) }
    val current = remember(presets) { presets.associateBy(TimerPreset::id) }
    val removing = retained.any { it.id !in current }
    val displayed = if (removing) {
        val previousIds = retained.mapTo(mutableSetOf()) { it.id }
        retained.map { current[it.id] ?: it } + presets.filter { it.id !in previousIds }
    } else presets
    LaunchedEffect(presets) {
        if (removing) delay(AlarmCardRemovalMillis.toLong())
        retained = presets
        shownIds.retainAll(current.keys)
    }

    val height = timerPresetPillHeight()
    val rowStride = height + TimerPresetRowSpacing
    val extraRows by animateFloatAsState(
        extraPresetRowCount(displayed.size).toFloat(), alarmCardPlacementSpring(), label = "presetRowCount",
    )
    val revealRequester = remember { BringIntoViewRequester() }
    val revealIndex = displayed.indexOfFirst { it.id == revealPresetId }
    val clearance = with(LocalDensity.current) { revealClearance.toPx() }
    var sectionHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(rowsExpanded, revealPresetId, revealIndex, clearance) {
        if (rowsExpanded || revealIndex in 0 until PresetColumns) {
            // Track the bottom of the section as its rows grow. Relocation animates any
            // required scroll and keeps the footer clearance below the last visible row.
            snapshotFlow { sectionHeight to (rowsVisibility.value == 1f) }.collectLatest { (bottom, settled) ->
                if (bottom > 0) revealRequester.bringIntoView(Rect(0f, 0f, 1f, bottom + clearance))
                if (revealPresetId != null && revealIndex >= 0 &&
                    (revealIndex < PresetColumns || settled)) {
                    onPresetRevealed(revealPresetId)
                }
            }
        }
    }

    AnimatedVisibility(
        visible = presets.isNotEmpty(),
        enter = expandVertically(alarmCardPlacementSpring(), expandFrom = Alignment.Top, clip = false),
        exit = shrinkVertically(alarmCardPlacementSpring(), shrinkTowards = Alignment.Top, clip = false),
    ) {
        Column(
            Modifier.fillMaxWidth().bringIntoViewRequester(revealRequester).onSizeChanged { sectionHeight = it.height },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TimerPresetHeading(headingTopPadding, displayed.isNotEmpty(), chevronVisibility, rowsVisibility, rowsExpanded, onToggleRows)
            if (displayed.isNotEmpty()) {
                LookaheadScope {
                    val tailInteractive by remember(rowsVisibility) { derivedStateOf { rowsVisibility.value >= 1f } }
                    val tailEntering by remember(rowsVisibility) { derivedStateOf { rowsVisibility.value > 0f } }
                    // Keep the next row composed so a preset can move into the first row on deletion.
                    val measuredPresets = if (rowsExpanded || tailEntering) displayed else displayed.take(PresetColumns * 2)
                    Layout(
                        // Placement springs can carry a pill beyond the measured grid while it settles.
                        // Retracting rows already fade to zero with their glide.
                        modifier = Modifier.fillMaxWidth(),
                        content = {
                            measuredPresets.forEachIndexed { index, preset ->
                                key(preset.id) {
                                    val row = index / PresetColumns
                                    val present = preset.id in current
                                    val exposed = index < PresetColumns || rowsExpanded
                                    val visibility = remember {
                                        // The opening row already fades and slides as a group.
                                        MutableTransitionState(preset.id in shownIds ||
                                            (present && row > 0 && rowsVisibility.value < 1f))
                                    }
                                    SideEffect {
                                        visibility.targetState = present && (
                                            visibility.targetState || index < PresetColumns || rowsExpanded
                                        )
                                        if (visibility.targetState) shownIds.add(preset.id)
                                    }
                                    AnimatedTimerPreset(
                                        preset, height, present && exposed && (index < PresetColumns || tailInteractive),
                                        visibility,
                                        Modifier.animateBounds(this@LookaheadScope, boundsTransform = TimerPresetPlacement)
                                            .then(if (row > 0) Modifier.graphicsLayer {
                                                val glide = timerPresetRowGlide(row, rowsVisibility.value)
                                                translationY = -rowStride.toPx() * row * (1f - glide)
                                                scaleX = .96f + .04f * glide
                                                scaleY = scaleX
                                                alpha = glide
                                            } else Modifier),
                                        onStart = { onPreset(preset) }, onEdit = { editing = preset.id },
                                    )
                                }
                            }
                        },
                    ) { children, constraints ->
                        val gap = TimerPresetRowSpacing.roundToPx()
                        val cellHeight = height.roundToPx()
                        val available = (constraints.maxWidth - gap * (PresetColumns - 1)).coerceAtLeast(0)
                        val widths = IntArray(PresetColumns) { available / PresetColumns + if (it < available % PresetColumns) 1 else 0 }
                        val positions = IntArray(PresetColumns)
                        for (i in 1 until PresetColumns) positions[i] = positions[i - 1] + widths[i - 1] + gap
                        val cells = children.mapIndexed { index, child ->
                            child.measure(Constraints.fixed(widths[index % PresetColumns], cellHeight))
                        }
                        val glide = rowsVisibility.value.coerceIn(0f, 1f)
                        val fullRows = extraPresetRowCount(displayed.size)
                        val extent = if (glide == 1f) extraRows else timerPresetTailExtent(fullRows, glide)
                        val visibleHeight = cellHeight + ((cellHeight + gap) * extent).roundToInt()
                        layout(constraints.maxWidth, visibleHeight) {
                            cells.forEachIndexed { index, cell ->
                                val row = index / PresetColumns
                                val column = index % PresetColumns
                                val lastColumn = minOf(PresetColumns, cells.size - row * PresetColumns) - 1
                                val rowWidth = positions[lastColumn] + widths[lastColumn]
                                cell.placeRelative(
                                    (constraints.maxWidth - rowWidth) / 2 + positions[column],
                                    row * (cellHeight + gap),
                                    zIndex = -row.toFloat(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { id ->
        current[id]?.let { item ->
            PresetEditor(
                item, onDismiss = { editing = null },
                onDelete = {
                    onPresetsChanged { list -> list.filterNot { it.id == id } }
                    editing = null
                },
            ) { preset ->
                onPresetsChanged { list -> list.map { if (it.id == id) preset else it } }
            }
        }
    }
}

@Composable
private fun AnimatedTimerPreset(
    preset: TimerPreset, height: Dp, interactive: Boolean, visibility: MutableTransitionState<Boolean>,
    modifier: Modifier, onStart: () -> Unit, onEdit: () -> Unit,
) {
    Box(modifier) {
        AnimatedVisibility(visibleState = visibility, enter = AlarmCardEnter, exit = AlarmCardExit) {
            TimerPresetPill(preset, height, interactive, onStart, onEdit)
        }
    }
}

@Composable
private fun TimerPresetPill(preset: TimerPreset, height: Dp, interactive: Boolean, onStart: () -> Unit, onEdit: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.fillMaxWidth().height(height)
            .then(if (interactive) Modifier.luminousElasticClickable(
                shape = shape, onClick = onStart, onLongClick = onEdit,
            ) else Modifier)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .92f))
            .border(1.25.dp, MaterialTheme.colorScheme.primary.copy(alpha = .28f), shape)
            .padding(horizontal = 8.dp)
            .clearAndSetSemantics {
                if (interactive) {
                    role = Role.Button
                    val duration = formatPresetLabel(preset.seconds)
                    contentDescription = if (preset.name.isBlank()) duration else "${preset.name}, $duration"
                    onClick(label = "Start timer") { onStart(); true }
                    onLongClick(label = "Edit preset") { onEdit(); true }
                } else hideFromAccessibility()
            },
        contentAlignment = Alignment.Center,
    ) {
        val named = preset.name.isNotBlank()
        Text(
            preset.name.ifBlank { formatPresetLabel(preset.seconds) }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLargeEmphasized.copy(
                textDirection = if (named) TextDirection.Content else TextDirection.Ltr,
            ),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            autoSize = if (named) null else TextAutoSize.StepBased(
                minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelLargeEmphasized.fontSize,
            ),
        )
    }
}

/** A fixed header keeps the heading, chevron and first row in place as the grid opens. */
@Composable
private fun TimerPresetHeading(
    topPadding: Dp,
    hasRows: Boolean,
    visibility: State<Float>,
    rowsVisibility: State<Float>,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
) {
    val visible by remember(visibility) { derivedStateOf { visibility.value > 0f } }
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Text("Presets", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            if (visible || onToggle != null) {
                val action = if (expanded) "Collapse presets" else "Expand presets"
                Box(
                    Modifier.size(CompactChevronFootprint)
                        .graphicsLayer {
                            alpha = visibility.value
                            scaleX = .88f + .12f * alpha
                            scaleY = scaleX
                        }
                        .then(if (onToggle != null) Modifier.clickable(
                            interactionSource = null, indication = null, role = Role.Button, onClick = onToggle,
                        ).semantics {
                            contentDescription = action
                            stateDescription = if (expanded) "Expanded" else "Collapsed"
                        } else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxSize().padding(CompactChevronInset)
                        .background(compactChevronContainer(), CircleShape))
                    CompactChevronGlyph(Modifier.graphicsLayer { rotationZ = 180f * rowsVisibility.value })
                }
            }
        },
    ) { children, constraints ->
        val heading = children[0].measure(constraints.copy(minWidth = 0))
        val toggle = children.getOrNull(1)?.measure(constraints.copy(minWidth = 0))
        val top = topPadding.roundToPx()
        val headerHeight = maxOf(heading.height, CompactChevronFootprint.roundToPx())
        val height = top + headerHeight + if (hasRows) 8.dp.roundToPx() else 0
        layout(constraints.maxWidth, height) {
            heading.placeRelative(0, top + (headerHeight - heading.height) / 2)
            toggle?.placeRelative(
                constraints.maxWidth - toggle.width + CompactChevronInset.roundToPx(),
                top + (headerHeight - toggle.height) / 2,
            )
        }
    }
}

@Composable
private fun PresetLabels(preset: TimerPreset, mainStyle: TextStyle) {
    if (preset.name.isNotBlank()) {
        Text(preset.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = mainStyle)
    }
    Text(
        formatPresetLabel(preset.seconds),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = (if (preset.name.isBlank()) mainStyle else MaterialTheme.typography.labelMedium)
            .copy(textDirection = TextDirection.Ltr),
        color = if (preset.name.isBlank()) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimerPresetsDialog(
    presets: List<TimerPreset>,
    onDismiss: () -> Unit,
    onChange: (List<TimerPreset>) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Int?>(null) }
    var revealCount by rememberSaveable { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    LaunchedEffect(presets.size, revealCount) {
        if (revealCount > 0 && presets.size >= revealCount) {
            list.animateScrollToItem(presets.lastIndex)
            revealCount = 0
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AlarmSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
        contentWindowInsets = { WindowInsets.navigationBars },
        dragHandle = null,
    ) {
        AlarmEditorDragHandle(sheetState, onDismiss)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SheetHeaderButton("Close", primary = false, onClick = onDismiss)
            Text(
                "Timer presets",
                Modifier.weight(1f).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.titleLargeEmphasized,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
            )
            SheetHeaderButton("New", primary = true, onClick = { editing = -1 })
        }
        if (presets.isEmpty()) {
            Text("No presets yet", Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false).progressiveFalloffs(
                background = MaterialTheme.colorScheme.surface,
                startStrength = { if (list.canScrollBackward) 1f else 0f },
                endStrength = { if (list.canScrollForward) 1f else 0f },
            ),
            state = list,
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(presets) { index, preset ->
                val label = preset.name.ifBlank { formatPresetLabel(preset.seconds) }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(start = 12.dp, top = 8.dp, end = 8.dp),
                ) {
                    PresetLabels(preset, MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = { onChange(presets.movePreset(index, index - 1)) }, enabled = index > 0) {
                            Icon(Icons.Rounded.ArrowUpward, "Move $label up")
                        }
                        IconButton(onClick = { onChange(presets.movePreset(index, index + 1)) },
                            enabled = index < presets.lastIndex) {
                            Icon(Icons.Rounded.ArrowDownward, "Move $label down")
                        }
                        IconButton(onClick = { editing = index }) { Icon(Icons.Rounded.Edit, "Edit $label") }
                        IconButton(onClick = { deleting = index }) { Icon(Icons.Rounded.Delete, "Delete $label") }
                    }
                }
            }
        }
    }
    editing?.let { index ->
        PresetEditor(
            presets.getOrNull(index),
            onDismiss = { editing = null },
            onDelete = if (index >= 0) {
                {
                    onChange(presets.filterIndexed { position, _ -> position != index })
                    editing = null
                }
            } else null,
        ) { preset ->
            onChange(presets.toMutableList().apply {
                if (index == -1) {
                    add(preset)
                    revealCount = size
                } else if (index in indices) set(index, preset)
            })
        }
    }
    deleting?.let { index ->
        presets.getOrNull(index)?.let { preset ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text("Delete preset?") },
                text = { Text(preset.name.ifBlank { formatPresetLabel(preset.seconds) }) },
                confirmButton = {
                    TextButton(onClick = {
                        onChange(presets.filterIndexed { position, _ -> position != index })
                        deleting = null
                    }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
            )
        }
    }
}

internal fun List<TimerPreset>.movePreset(from: Int, to: Int): List<TimerPreset> =
    toMutableList().apply { add(to, removeAt(from)) }

@Composable
internal fun PresetEditor(
    preset: TimerPreset?,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (TimerPreset) -> Unit,
) {
    SinglePresetEditSheet(
        title = if (preset == null) "New preset" else "Edit preset",
        initialSeconds = preset?.seconds ?: 0,
        initialName = preset?.name.orEmpty(),
        onDismiss = onDismiss,
        onDelete = onDelete,
        onConfirm = { seconds, name -> onSave(preset?.copy(seconds = seconds, name = name) ?: TimerPreset(seconds, name)) },
    )
}
