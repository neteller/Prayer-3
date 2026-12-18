package app.expressiveclock.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.expressiveclock.data.MAX_TIMER_PRESET_SECONDS
import app.expressiveclock.ui.sheets.AlarmWheel
import app.expressiveclock.ui.theme.ClockFace
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal fun parsePresetWheelValue(text: String, maximum: Int): Int? {
    if (text.length > maximum.toString().length || text.any { !it.isDigit() }) return null
    return (if (text.isEmpty()) 0 else text.toIntOrNull())?.takeIf { it in 0..maximum }
}

internal fun parsePresetDuration(minutes: String, seconds: String): Int? {
    val min = parsePresetWheelValue(minutes, MAX_TIMER_PRESET_SECONDS / 60) ?: return null
    val sec = parsePresetWheelValue(seconds, 59) ?: return null
    return (min * 60 + sec).takeIf { it > 0 }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun TimerPresetDurationWheel(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    maximum: Int,
    height: Dp,
) {
    val parsed = parsePresetWheelValue(value, maximum)
    var wheelValue by rememberSaveable { mutableIntStateOf(parsed ?: 0) }
    var settleValue by remember { mutableStateOf<Int?>(null) }
    var edit by remember { mutableStateOf<TextFieldState?>(null) }
    val values = remember(maximum) { (0..maximum).toList() }
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible
    val editing = edit != null
    var hadFocus by remember { mutableStateOf(false) }
    var showedIme by remember { mutableStateOf(false) }
    val finish = {
        val entered = edit?.text?.toString()
        if (entered != null) {
            parsePresetWheelValue(entered, maximum)?.let {
                wheelValue = it
                settleValue = it
                onValueChange(it.toString())
            }
        }
        edit = null
        hadFocus = false
        showedIme = false
    }
    LaunchedEffect(editing) {
        if (editing) {
            requester.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(edit) {
        val field = edit ?: return@LaunchedEffect
        snapshotFlow { field.text.toString() }.collect { onValueChange(it) }
    }
    LaunchedEffect(editing, imeVisible) {
        if (editing && imeVisible) showedIme = true
        if (editing && !imeVisible && showedIme) {
            // Give the next field's input session time to take over during an IME handoff.
            delay(200)
            focus.clearFocus()
        }
    }
    val colors = MaterialTheme.colorScheme
    val errorMessage = "Enter 0–$maximum"
    val format: (Int) -> String = { "%02d".format(it) }
    Text(label, style = MaterialTheme.typography.labelMedium)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val sample = remember(maximum) { "8".repeat(maximum.toString().length) }
        val maxCap = 48.dp
        val naturalWidth = remember(measurer, sample) {
            measurer.measure(sample, ClockFace.numerals(maxCap, ClockFace.CONDENSED, ClockFace.WEIGHT_ON,
                tracking = ClockFace.CONDENSED_TRACKING), maxLines = 1).size.width
        }
        val entryWidth = with(density) { (maxWidth * .82f - 6.dp).toPx() }
        val cap = maxCap * (entryWidth / naturalWidth.coerceAtLeast(1)).coerceIn(.3f, 1f)
        val ink = if (parsed == null) colors.error else colors.primary
        AlarmWheel(
            Modifier.fillMaxWidth(), height, values, wheelValue, format,
            onSelected = {
                if (edit == null) {
                    wheelValue = it
                    onValueChange(it.toString())
                }
            },
            bounded = true,
            settleValue = settleValue,
            onSettled = { settleValue = null },
            capHeight = cap,
            onEdit = {
                val text = parsed?.let(format) ?: value
                edit = TextFieldState(text, TextRange(0, text.length))
            },
            centerOverride = value.takeIf { parsed == null },
            editor = if (!editing) null else {
                {
                    var baselineOffset by remember { mutableIntStateOf(0) }
                    val field = edit ?: return@AlarmWheel
                    var autoSelected by remember(field) { mutableStateOf(true) }
                    val selection = LocalTextSelectionColors.current
                    val numberStyle = ClockFace.numerals(cap, ClockFace.CONDENSED, ClockFace.WEIGHT_ON,
                        tracking = ClockFace.CONDENSED_TRACKING).copy(color = ink, textAlign = TextAlign.Center)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (autoSelected && field.text.isNotEmpty() && field.selection.length == field.text.length) {
                            // Draw select-all around the numeral ink, rather than the font's asymmetric line box.
                            val selectedWidth = with(density) {
                                measurer.measure(field.text.toString(), numberStyle, maxLines = 1).size.width.toDp()
                            }
                            Box(Modifier.size(selectedWidth + 4.dp, cap + 4.dp)
                                .background(selection.backgroundColor, RoundedCornerShape(2.dp)))
                        }
                        CompositionLocalProvider(LocalTextSelectionColors provides if (autoSelected)
                            TextSelectionColors(Color.Transparent, Color.Transparent) else selection) {
                            BasicTextField(
                                state = field,
                                inputTransformation = InputTransformation {
                                    if (length > sample.length || asCharSequence().any { !it.isDigit() }) revertAllChanges()
                                },
                                modifier = Modifier.fillMaxWidth().wrapContentHeight(unbounded = true)
                                        .offset { IntOffset(0, baselineOffset) }
                                    .pointerInput(field) {
                                        awaitEachGesture {
                                            awaitFirstDown(requireUnconsumed = false)
                                            autoSelected = false
                                        }
                                    }
                                    .focusRequester(requester)
                                    .onFocusChanged {
                                        if (it.isFocused) hadFocus = true
                                        else if (hadFocus) finish()
                                    }
                                    .semantics {
                                        contentDescription = label
                                        if (parsed == null) error(errorMessage)
                                    },
                                textStyle = numberStyle,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                cursorBrush = SolidColor(ink),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                onKeyboardAction = {
                                    focus.clearFocus()
                                    keyboard?.hide()
                                },
                                onTextLayout = { layout ->
                                    layout()?.let {
                                        baselineOffset = (it.size.height / 2f - it.firstBaseline + cap.toPx() / 2f).roundToInt()
                                    }
                                },
                            )
                        }
                    }
                }
            },
        )
    }
    if (parsed == null) {
        Text(errorMessage, style = MaterialTheme.typography.labelSmall, color = colors.error)
    }
}
