package app.expressiveclock.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.expressiveclock.R
import app.expressiveclock.core.Alarm
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.NextAlarmOccurrence
import app.expressiveclock.core.NextPrayerInfo
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.core.nextAlarmOccurrence
import app.expressiveclock.core.toAlarmCountdownParts
import app.expressiveclock.ui.LocalAlarmCards24Hour
import app.expressiveclock.ui.WorldClockDigitalReadout
import app.expressiveclock.ui.theme.WorldClockType
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.ZonedDateTime
import app.expressiveclock.core.alarmTimeText

private const val NEXT_STATUS_ROTATE_MS = 3_000L

internal data class NextAlarmDisplay(val occurrence: NextAlarmOccurrence, val remaining: Duration)
internal data class NextPrayerDisplay(val info: NextPrayerInfo, val remaining: Duration)

private sealed interface NextStatusEntry {
    data class AlarmEntry(val display: NextAlarmDisplay) : NextStatusEntry
    data class PrayerEntry(val display: NextPrayerDisplay) : NextStatusEntry
}

@Composable
private fun rememberCountdownClock(
    key: Any?,
    nextTime: (ZonedDateTime) -> ZonedDateTime?,
): ZonedDateTime {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clock by produceState(ZonedDateTime.now(), key, context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val changes = Channel<Unit>(Channel.CONFLATED)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    changes.trySend(Unit)
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            try {
                while (true) {
                    val now = ZonedDateTime.now()
                    value = now
                    val next = nextTime(now)
                    if (next == null) {
                        changes.receive()
                    } else {
                        val remaining = Duration.between(now, next).toMillis()
                        val step = if (remaining >= 86_400_000) 3_600_000 else 60_000
                        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                        val untilMidnight = Duration.between(now, midnight).toMillis()
                        val wait = minOf(remaining, remaining % step + 1, untilMidnight)
                        withTimeoutOrNull(wait.coerceAtLeast(1)) { changes.receive() }
                    }
                }
            } finally {
                context.unregisterReceiver(receiver)
                changes.close()
            }
        }
    }
    return clock
}

@Composable
internal fun rememberNextAlarmDisplay(alarms: List<Alarm>): NextAlarmDisplay? {
    if (alarms.none { it.enabled }) return null
    val clock = rememberCountdownClock(key = alarms) { now ->
        alarms.nextAlarmOccurrence(now)?.time
    }
    val next = alarms.nextAlarmOccurrence(clock)
    return next?.let { NextAlarmDisplay(it, Duration.between(clock, it.time)) }
}

@Composable
internal fun rememberNextPrayerDisplay(prayerSettings: PrayerSettings?): NextPrayerDisplay? {
    if (prayerSettings == null) return null
    val location = prayerSettings.resolvedLocation()
    val clock = rememberCountdownClock(key = location) { now ->
        MuslimWorldLeagueCalculator.nextPrayer(now, location).time
    }
    val next = MuslimWorldLeagueCalculator.nextPrayer(clock, location)
    return NextPrayerDisplay(next, Duration.between(clock, next.time))
}

@Composable
internal fun NextStatusBar(
    alarm: NextAlarmDisplay?,
    prayer: NextPrayerDisplay?,
    showLabels: Boolean,
    bottomPadding: Dp = 16.dp,
    onOpenPrayers: (() -> Unit)? = null,
) {
    val hasBoth = alarm != null && prayer != null
    var showPrayer by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(hasBoth, lifecycle) {
        if (!hasBoth) {
            showPrayer = false
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(NEXT_STATUS_ROTATE_MS)
                showPrayer = !showPrayer
            }
        }
    }

    val active: NextStatusEntry? = when {
        hasBoth -> if (showPrayer) NextStatusEntry.PrayerEntry(prayer) else NextStatusEntry.AlarmEntry(alarm)
        alarm != null -> NextStatusEntry.AlarmEntry(alarm)
        prayer != null -> NextStatusEntry.PrayerEntry(prayer)
        else -> null
    }

    // Keep the outgoing readout visible while its height collapses.
    AnimatedVisibility(
        visible = active != null,
        enter = expandVertically(tween(240), expandFrom = Alignment.Top) + fadeIn(tween(180)),
        exit = shrinkVertically(tween(220), shrinkTowards = Alignment.Top) + fadeOut(tween(150)),
    ) {
        val lastActive = remember { mutableStateOf(active) }
        SideEffect { if (active != null) lastActive.value = active }
        val displayed = active ?: lastActive.value ?: return@AnimatedVisibility
        val isPrayer = displayed is NextStatusEntry.PrayerEntry
        val clickAction = if (isPrayer) onOpenPrayers else null
        val barTag = if (isPrayer) "next_prayer_bar" else "next_alarm_bar"

        val scheme = MaterialTheme.colorScheme
        val container = lerp(scheme.surfaceContainerLow, scheme.primaryContainer, .32f)
        val ink = lerp(scheme.onSurfaceVariant, scheme.primary, .22f)

        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(bottom = bottomPadding)
                .shadow(2.dp, CircleShape, clip = false,
                    ambientColor = scheme.scrim.copy(alpha = .35f),
                    spotColor = scheme.scrim.copy(alpha = .35f))
                .background(container, CircleShape)
                .clip(CircleShape)
                .then(
                    if (clickAction != null) Modifier.clickable(role = Role.Button, onClick = clickAction)
                    else Modifier
                )
                .testTag(barTag)
                .heightIn(min = 58.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) { heading() },
            contentAlignment = Alignment.Center,
        ) {
            val digitsWidth = (maxWidth * .29f).coerceAtMost(88.dp)
            val spacing = if (maxWidth < 285.dp) 8.dp else 12.dp
            AnimatedContent(
                targetState = displayed,
                contentKey = { it is NextStatusEntry.PrayerEntry },
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInVertically(tween(260)) { height -> height / 3 }) togetherWith
                        (fadeOut(tween(200)) + slideOutVertically(tween(200)) { height -> -height / 3 })
                },
                label = "nextStatusRotation",
            ) { entry ->
                when (entry) {
                    is NextStatusEntry.AlarmEntry -> NextEventRow(
                        icon = Icons.Outlined.Alarm,
                        heading = stringResource(R.string.next_alarm_heading),
                        duration = entry.display.remaining,
                        suffixLabel = entry.display.occurrence.alarm.label.takeIf { showLabels && it.isNotBlank() },
                        time = entry.display.occurrence.time,
                        locationKey = "nextAlarm",
                        ink = ink,
                        digitsWidth = digitsWidth,
                        spacing = spacing,
                    )
                    is NextStatusEntry.PrayerEntry -> NextEventRow(
                        icon = Icons.Outlined.Mosque,
                        heading = stringResource(R.string.next_prayer_heading),
                        duration = entry.display.remaining,
                        suffixLabel = entry.display.info.prayer.displayLabel(entry.display.info.date),
                        time = entry.display.info.time,
                        locationKey = "nextPrayer",
                        ink = ink,
                        digitsWidth = digitsWidth,
                        spacing = spacing,
                    )
                }
            }
        }
    }
}

@Composable
private fun NextEventRow(
    icon: ImageVector,
    heading: String,
    duration: Duration,
    suffixLabel: String?,
    time: ZonedDateTime,
    locationKey: String,
    ink: Color,
    digitsWidth: Dp,
    spacing: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        Icon(icon, contentDescription = null, Modifier.size(22.dp), tint = ink)
        Column(Modifier.weight(1f)) {
            Text(
                heading,
                style = MaterialTheme.typography.titleMedium,
                color = ink,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val supportingColor = scheme.onSurfaceVariant
                val countdownStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
                Text(
                    stringResource(R.string.next_alarm_remaining, countdownDuration(duration)),
                    style = countdownStyle,
                    color = supportingColor,
                )
                if (!suffixLabel.isNullOrBlank()) {
                    Text(
                        stringResource(R.string.next_alarm_label_suffix, suffixLabel),
                        modifier = Modifier.weight(1f, fill = false),
                        style = countdownStyle,
                        color = supportingColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        VerticalDivider(
            modifier = Modifier.height(24.dp),
            color = scheme.outlineVariant.copy(alpha = .60f),
        )
        NextEventDigitalTime(time, ink, digitsWidth, locationKey)
    }
}

@Composable
private fun NextEventDigitalTime(
    time: ZonedDateTime,
    ink: Color,
    digitsWidth: Dp,
    locationKey: String,
) {
    val locale = Locale.current.platformLocale
    val use24h = LocalAlarmCards24Hour.current
    val (digits, meridiem) = remember(time, use24h, locale) {
        alarmTimeText(time.toLocalTime(), use24h, locale)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            WorldClockDigitalReadout(
                text = digits,
                locationKey = locationKey,
                foreground = ink,
                accent = ink,
                modifier = Modifier.width(digitsWidth),
                widthFraction = 1f,
                numeralWeight = 520,
            )
        }
        if (meridiem.isNotEmpty()) {
            Text(
                meridiem,
                style = WorldClockType.secondary(14.sp),
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun countdownDuration(duration: Duration): String {
    val (days, hours, minutes) = duration.toAlarmCountdownParts()
    val parts = buildList {
        if (days > 0) add(pluralStringResource(R.plurals.alarm_countdown_days, days, days))
        if (hours > 0) add(stringResource(R.string.alarm_countdown_hours, hours))
        if (minutes > 0) add(stringResource(R.string.alarm_countdown_minutes, minutes))
    }
    return when (parts.size) {
        0 -> stringResource(R.string.alarm_countdown_under_minute)
        1 -> parts.single()
        else -> stringResource(R.string.alarm_countdown_pair, parts[0], parts[1])
    }
}
