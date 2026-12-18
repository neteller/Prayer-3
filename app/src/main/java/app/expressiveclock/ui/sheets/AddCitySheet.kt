package app.expressiveclock.ui.sheets

import app.expressiveclock.ui.progressiveFalloffs
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.expressiveclock.core.WorldCity
import app.expressiveclock.core.CatalogueCity
import app.expressiveclock.core.searchCityCatalogue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One adaptive modal presentation for phones and wide windows; city data stays entirely offline. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCitySheet(existing: List<WorldCity>, nowUtcMillis: Long,
    onAdd: (WorldCity) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var all by remember { mutableStateOf<List<CatalogueCity>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try { all = OfflineCityCatalogue.load(context.assets) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { loadFailed = true }
    }
    var results by remember(query, existing, all) { mutableStateOf<List<WorldCity>?>(null) }
    LaunchedEffect(query, existing, all) {
        all?.let { catalogue ->
            results = withContext(Dispatchers.Default) {
                searchCityCatalogue(catalogue, existing, query)
            }
        }
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val showingSuggestions = query.isBlank() && !results.isNullOrEmpty()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp
    val topInset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val available = (windowHeight - topInset - 48.dp).coerceAtLeast(0.dp)
    val compactHeight = minOf(windowHeight * .44f - 32.dp, 420.dp, available)
        .coerceAtLeast(minOf(280.dp, available))
    val searchHeight = minOf(windowHeight * .82f, available)
    // Dragging can expand the results viewport. Keyboard focus instead lifts the
    // whole surface with the same IME motion as the Alarm editor.
    val expansion by animateFloatAsState(if (searching) 1f else 0f,
        tween(260, easing = FastOutSlowInEasing), label = "locationSheetExpansion")
    val expandedHeight = compactHeight + (searchHeight - compactHeight) * expansion
    fun dismiss(dismissKeyboard: suspend () -> Unit, add: WorldCity? = null) {
        if (closing) return
        if (add != null && existing.any { it.sameLocation(add) }) return
        closing = true
        scope.launch {
            try {
                dismissKeyboard()
                sheet.hide()
                if (!sheet.isVisible) {
                    if (add != null) onAdd(add)
                    onDismiss()
                }
            } finally { closing = false }
        }
    }
    val searchColor by animateColorAsState(
        if (focused) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        tween(180), label = "locationSearchFocus")
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet,
        modifier = Modifier.alarmEditorImeLift(),
        contentWindowInsets = { WindowInsets.navigationBars },
        shape = AlarmSheetShape, dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface) {
        val dismissKeyboard = rememberAlarmKeyboardDismissal()
        SheetDragHandle(sheet, onDismiss, compact = true, modifier = Modifier.pointerInput(Unit) {
            // Observe without consuming: Material still owns the drag and settling gesture.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var travel = 0f
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    travel += event.changes.firstOrNull()?.positionChange()?.y ?: 0f
                    if (travel < -viewConfiguration.touchSlop) searching = true
                } while (event.changes.any { it.pressed })
            }
        })
        Column(Modifier.fillMaxWidth().height(expandedHeight).navigationBarsPadding()) {
            val suggestionEntrance = remember { Animatable(0f) }
            LaunchedEffect(showingSuggestions) {
                if (showingSuggestions && suggestionEntrance.value < 1f) {
                    suggestionEntrance.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
                }
            }
            val suggestionMotion = if (showingSuggestions) {
                Modifier.graphicsLayer {
                    val progress = suggestionEntrance.value
                    translationY = 10.dp.toPx() * (1f - progress)
                    alpha = progress
                }
            } else Modifier
            SelectionSheetHeader("Add Location", onCancel = { dismiss(dismissKeyboard) })
            TextField(value = query, onValueChange = { query = it },
                label = { Text("Search cities") }, singleLine = true, enabled = !closing,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(focusedContainerColor = searchColor,
                    unfocusedContainerColor = searchColor, focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).onFocusChanged {
                    focused = it.isFocused
                })
            val resultsState = rememberLazyListState()
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp).progressiveFalloffs(
                    background = MaterialTheme.colorScheme.surface,
                    startBand = 20.dp,
                    endBand = 20.dp,
                    enabled = { resultsState.canScrollForward || resultsState.canScrollBackward },
                ),
                state = resultsState,
                contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (showingSuggestions || query.isNotBlank()) {
                    item { Text(if (showingSuggestions) "Suggested Cities" else "Search Results",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = suggestionMotion.padding(horizontal = 4.dp, vertical = 4.dp)) }
                }
                if (loadFailed || query.isNotBlank() && results?.isEmpty() == true) item {
                    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (loadFailed) "Couldn’t load cities" else "No matching cities",
                            style = MaterialTheme.typography.titleMedium)
                        Text(if (loadFailed) "Close this sheet and try again."
                            else "Search major cities, capitals or countries. Smaller towns may not be included.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(results.orEmpty(), key = { it.id }) { city ->
                    val time = remember(city.zone, nowUtcMillis) { localTime(city.zone, nowUtcMillis) }
                    ListItem(headlineContent = { Text(city.city) }, supportingContent = { Text(city.region) },
                        leadingContent = { Icon(Icons.Outlined.LocationOn, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary) },
                        trailingContent = { Text(time,
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = suggestionMotion.clip(RoundedCornerShape(20.dp)).clickable(enabled = !closing) { dismiss(dismissKeyboard, city) })
                }
            }
        }
    }
}

private fun localTime(zone: ZoneId, nowUtcMillis: Long): String =
    ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowUtcMillis), zone)
        .format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))


/** Local-clock fallback retains the platform timezone label without requiring a location permission. */
internal fun prettify(id: String): WorldCity {
    val parts = id.split('/')
    return WorldCity(ZoneId.of(id), parts.last().replace('_', ' '),
        (if (parts.size == 3) parts[1] else parts.first()).replace('_', ' '))
}
