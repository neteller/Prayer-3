package app.expressiveclock.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarViewMonth
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.expressiveclock.R
import app.expressiveclock.core.CalendarEvent
import app.expressiveclock.core.eventsOn
import app.expressiveclock.core.formatCalendarReminder
import app.expressiveclock.core.sortedForDay
import app.expressiveclock.data.WeekStart
import app.expressiveclock.data.order
import app.expressiveclock.ui.LocalAlarmCards24Hour
import app.expressiveclock.ui.theme.ClockFace
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private enum class CalendarViewMode { MONTH, SCHEDULE }

@Composable
fun CalendarScreen(
    events: List<CalendarEvent>,
    weekStart: WeekStart,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onAddEvent: (LocalDate) -> Unit,
    onEditEvent: (CalendarEvent) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    val use24h = LocalAlarmCards24Hour.current
    val locale = Locale.getDefault()
    val systemFirstDay = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val orderedWeekdays = remember(weekStart, systemFirstDay) { weekStart.order(systemFirstDay) }

    var displayedMonthKey by rememberSaveable { mutableStateOf(YearMonth.from(selectedDate).toString()) }
    val displayedMonth = remember(displayedMonthKey) {
        runCatching { YearMonth.parse(displayedMonthKey) }.getOrElse { YearMonth.from(today) }
    }
    var monthDirection by remember { mutableIntStateOf(1) }
    var viewModeName by rememberSaveable { mutableStateOf(CalendarViewMode.MONTH.name) }
    val viewMode = remember(viewModeName) {
        runCatching { CalendarViewMode.valueOf(viewModeName) }.getOrDefault(CalendarViewMode.MONTH)
    }

    val monthTitle = remember(displayedMonth, locale) {
        val monthName = displayedMonth.month.getDisplayName(TextStyle.FULL, locale)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
        "$monthName ${displayedMonth.year}"
    }

    val dayEvents = remember(events, selectedDate) { events.eventsOn(selectedDate) }
    val agendaDays = remember(events, today) {
        val upcoming = events
            .filter { !it.endDate.isBefore(today.minusDays(7)) }
            .flatMap { event ->
                val start = if (event.date.isBefore(today.minusDays(7))) today.minusDays(7) else event.date
                val end = minOf(event.endDate, start.plusDays(60))
                generateSequence(start) { d -> if (d < end) d.plusDays(1) else null }
                    .map { it to event }
                    .toList()
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.distinctBy { it.id }.sortedForDay() }
        val sortedDates = upcoming.keys.sorted().toMutableList()
        if (today !in sortedDates) {
            sortedDates.add(today)
            sortedDates.sort()
        }
        sortedDates.map { date -> date to upcoming[date].orEmpty() }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "calendar_header") {
                CalendarTopHeader(
                    monthTitle = monthTitle,
                    todayDayOfMonth = today.dayOfMonth,
                    viewMode = viewMode,
                    onPreviousMonth = {
                        monthDirection = -1
                        displayedMonthKey = displayedMonth.minusMonths(1).toString()
                    },
                    onNextMonth = {
                        monthDirection = 1
                        displayedMonthKey = displayedMonth.plusMonths(1).toString()
                    },
                    onJumpToday = {
                        val target = YearMonth.from(today)
                        monthDirection = if (target.isBefore(displayedMonth)) -1 else 1
                        displayedMonthKey = target.toString()
                        onSelectDate(today)
                    },
                    onToggleViewMode = {
                        viewModeName = if (viewMode == CalendarViewMode.MONTH) {
                            CalendarViewMode.SCHEDULE.name
                        } else {
                            CalendarViewMode.MONTH.name
                        }
                    },
                )
            }

            if (viewMode == CalendarViewMode.MONTH) {
                item(key = "month_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                        ) {
                            WeekdayHeaderRow(orderedWeekdays, locale)
                            Spacer(Modifier.height(6.dp))
                            AnimatedContent(
                                targetState = displayedMonth,
                                transitionSpec = {
                                    val dir = monthDirection
                                    (slideInHorizontally(tween(240)) { it * dir / 5 } + fadeIn(tween(200))) togetherWith
                                        (slideOutHorizontally(tween(200)) { -it * dir / 5 } + fadeOut(tween(150)))
                                },
                                label = "calendarMonthTransition",
                            ) { month ->
                                MonthGrid(
                                    month = month,
                                    firstDayOfWeek = orderedWeekdays.first(),
                                    today = today,
                                    selectedDate = selectedDate,
                                    events = events,
                                    onSelectDate = { date ->
                                        onSelectDate(date)
                                        if (YearMonth.from(date) != displayedMonth) {
                                            monthDirection = if (date.isBefore(displayedMonth.atDay(1))) -1 else 1
                                            displayedMonthKey = YearMonth.from(date).toString()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                item(key = "selected_day_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = formatSelectedDayTitle(selectedDate, today, locale),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = when (dayEvents.size) {
                                    0 -> stringResource(R.string.calendar_no_events_short)
                                    1 -> "1 event"
                                    else -> "${dayEvents.size} events"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { onAddEvent(selectedDate) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("calendar_quick_add_button"),
                        ) {
                            Icon(
                                Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.calendar_add_event))
                        }
                    }
                }

                if (dayEvents.isEmpty()) {
                    item(key = "day_empty") {
                        CalendarEmptyCard(
                            onAddClick = { onAddEvent(selectedDate) },
                        )
                    }
                } else {
                    items(dayEvents, key = { "day_${it.id}" }) { event ->
                        CalendarEventCard(
                            event = event,
                            use24h = use24h,
                            onClick = { onEditEvent(event) },
                        )
                    }
                }
            } else {
                items(agendaDays, key = { "agenda_${it.first}" }) { (date, list) ->
                    ScheduleDayRow(
                        date = date,
                        today = today,
                        events = list,
                        use24h = use24h,
                        locale = locale,
                        onSelectDay = {
                            onSelectDate(date)
                            displayedMonthKey = YearMonth.from(date).toString()
                            viewModeName = CalendarViewMode.MONTH.name
                        },
                        onEditEvent = onEditEvent,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarTopHeader(
    monthTitle: String,
    todayDayOfMonth: Int,
    viewMode: CalendarViewMode,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToday: () -> Unit,
    onToggleViewMode: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = monthTitle,
            fontFamily = ClockFace.family(28f, 96f, 600),
            fontWeight = FontWeight(600),
            fontSize = 26.sp,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.headlineMedium.copy(fontSynthesis = FontSynthesis.None),
            modifier = Modifier.weight(1f),
        )

        if (viewMode == CalendarViewMode.MONTH) {
            IconButton(
                onClick = onPreviousMonth,
                modifier = Modifier.testTag("calendar_prev_month"),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = "Previous month",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = onNextMonth,
                modifier = Modifier.testTag("calendar_next_month"),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Next month",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Google Calendar-style Today square badge showing current day number
        val todayLabel = stringResource(R.string.calendar_today)
        IconButton(
            onClick = onJumpToday,
            modifier = Modifier
                .semantics { contentDescription = todayLabel }
                .testTag("calendar_today_button"),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .border(1.8.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = todayDayOfMonth.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        IconButton(
            onClick = onToggleViewMode,
            modifier = Modifier.testTag("calendar_view_toggle"),
        ) {
            Icon(
                imageVector = if (viewMode == CalendarViewMode.MONTH) {
                    Icons.Outlined.ViewAgenda
                } else {
                    Icons.Outlined.CalendarViewMonth
                },
                contentDescription = if (viewMode == CalendarViewMode.MONTH) {
                    stringResource(R.string.calendar_schedule_view)
                } else {
                    stringResource(R.string.calendar_month_view)
                },
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun WeekdayHeaderRow(orderedWeekdays: List<DayOfWeek>, locale: Locale) {
    Row(modifier = Modifier.fillMaxWidth()) {
        orderedWeekdays.forEach { day ->
            Text(
                text = day.getDisplayName(TextStyle.NARROW, locale).uppercase(locale),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
    today: LocalDate,
    selectedDate: LocalDate,
    events: List<CalendarEvent>,
    onSelectDate: (LocalDate) -> Unit,
) {
    val firstOfMonth = month.atDay(1)
    val leadingOffset = (firstOfMonth.dayOfWeek.value - firstDayOfWeek.value + 7) % 7
    val gridStart = firstOfMonth.minusDays(leadingOffset.toLong())
    val daysInMonth = month.lengthOfMonth()
    val totalRows = if (leadingOffset + daysInMonth > 35) 6 else 5

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(totalRows) { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                repeat(7) { col ->
                    val cellDate = gridStart.plusDays((row * 7 + col).toLong())
                    val inCurrentMonth = cellDate.month == month.month
                    val isToday = cellDate == today
                    val isSelected = cellDate == selectedDate
                    val cellEvents = remember(events, cellDate) { events.eventsOn(cellDate) }

                    DayCell(
                        date = cellDate,
                        inCurrentMonth = inCurrentMonth,
                        isToday = isToday,
                        isSelected = isSelected,
                        dayEvents = cellEvents,
                        onClick = { onSelectDate(cellDate) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    inCurrentMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    dayEvents: List<CalendarEvent>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val numberBg = when {
        isToday && isSelected -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    val numberColor = when {
        isToday && isSelected -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        isToday -> MaterialTheme.colorScheme.primary
        inCurrentMonth -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }

    Column(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(numberBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = numberColor,
            )
        }

        Spacer(Modifier.height(3.dp))

        if (dayEvents.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                dayEvents.take(2).forEach { event ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(event.color.argb)),
                    )
                }
                if (dayEvents.size > 2) {
                    Text(
                        text = "+${dayEvents.size - 2}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarEventCard(
    event: CalendarEvent,
    use24h: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
) {
    val accent = Color(event.color.argb)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cardBg = if (compact) accent else accent.copy(alpha = if (dark) 0.22f else 0.14f)
    val titleColor = if (compact) {
        if (accent.luminance() > 0.55f) Color(0xFF1A1A1A) else Color.White
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subColor = if (compact) titleColor.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant

    val timeFmt = remember(use24h) {
        DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", Locale.getDefault())
    }
    val timeLabel = if (event.allDay) {
        stringResource(R.string.calendar_all_day)
    } else {
        "${timeFmt.format(event.startTime)} – ${timeFmt.format(event.endTime)}"
    }

    Surface(
        color = cardBg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("calendar_event_${event.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = subColor,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = subColor,
                    )
                    if (event.reminderMinutes != null && !compact) {
                        Icon(
                            Icons.Outlined.NotificationsActive,
                            contentDescription = formatCalendarReminder(event.reminderMinutes),
                            tint = subColor,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                if (event.location.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = subColor,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = event.location,
                            style = MaterialTheme.typography.bodySmall,
                            color = subColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleDayRow(
    date: LocalDate,
    today: LocalDate,
    events: List<CalendarEvent>,
    use24h: Boolean,
    locale: Locale,
    onSelectDay: () -> Unit,
    onEditEvent: (CalendarEvent) -> Unit,
) {
    val isToday = date == today
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .width(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onSelectDay)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).uppercase(locale).take(3),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (events.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.calendar_no_events_short),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                events.forEach { event ->
                    CalendarEventCard(
                        event = event,
                        use24h = use24h,
                        compact = true,
                        onClick = { onEditEvent(event) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarEmptyCard(onAddClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onAddClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Outlined.CalendarViewMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = stringResource(R.string.calendar_empty_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.calendar_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun formatSelectedDayTitle(date: LocalDate, today: LocalDate, locale: Locale): String {
    val fmt = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
    return when (date) {
        today -> "Today · ${fmt.format(date)}"
        today.plusDays(1) -> "Tomorrow · ${fmt.format(date)}"
        today.minusDays(1) -> "Yesterday · ${fmt.format(date)}"
        else -> fmt.format(date)
    }
}
