package app.expressiveclock.ui.screens

import androidx.compose.animation.core.CubicBezierEasing
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** One immutable motion snapshot for all three hands. */
internal data class ClockHandMotion(
    val zone: ZoneId,
    val startedAt: Long = 0L,
    val durationMillis: Long = 0L,
    val hourCorrection: Float = 0f,
    val minuteCorrection: Float = 0f,
    val preview: WorldClockPreview? = null,
    private val previewGlide: Boolean = false,
    private val secondStart: SecondHandFrame? = null,
) {
    data class SecondHandFrame(val angle: Float, val alpha: Float)

    fun anglesAt(millis: Long): Pair<Float, Float> {
        val target = clockAngles(preview?.instant ?: millis, zone)
        val progress = if (durationMillis <= 0L) 1f else
            ((millis - startedAt).toFloat() / durationMillis).coerceIn(0f, 1f)
        // Give the minute hand a short head start, while both still settle by the same deadline.
        val minuteProgress = (if (previewGlide) previewEasing else cityEasing).transform(progress)
        val hourProgress = if (previewGlide) previewEasing.transform(
            ((progress - HourLagFraction) / (1f - HourLagFraction)).coerceIn(0f, 1f),
        ) else minuteProgress
        val hour = target.first + hourCorrection * (1f - hourProgress)
        val minute = target.second + minuteCorrection * (1f - minuteProgress)
        return hour to minute
    }

    fun secondHandAt(millis: Long): SecondHandFrame {
        if (previewGlide && preview == null && durationMillis > 0) {
            val progress = (millis - startedAt).toFloat() / durationMillis
            val entry = ((progress - SecondSweepStart) / (1f - SecondSweepStart)).coerceIn(0f, 1f)
            val eased = liveFadeEasing.transform(entry)
            // Join the stagger after the hour hand starts, with opacity building behind the sweep.
            return SecondHandFrame(secondAngleAt(millis) - 180f * (1f - eased), eased * eased)
        }
        val start = secondStart
        if (start != null && durationMillis > 0) {
            val progress = (millis - startedAt).toFloat() / durationMillis
            if (progress < SecondSweepStart) return start
            if (progress < SecondSweepEnd) {
                val sweep = (progress - SecondSweepStart) / (SecondSweepEnd - SecondSweepStart)
                val fade = ((progress - SecondSweepStart) / (ForwardFadeEnd - SecondSweepStart))
                    .coerceAtMost(1f)
                return SecondHandFrame(
                    start.angle + 360f * previewEasing.transform(sweep),
                    start.alpha * (1f - previewEasing.transform(fade)),
                )
            }
        }
        return SecondHandFrame(secondAngleAt(preview?.instant ?: millis), if (preview == null) 1f else 0f)
    }

    private fun secondAngleAt(millis: Long): Float {
        val time = Instant.ofEpochMilli(millis).atZone(zone)
        return (time.second + time.nano / 1_000_000_000f) * 6f
    }

    fun retarget(
        next: ZoneId,
        millis: Long,
        durationScale: Float = 1f,
        preview: WorldClockPreview? = this.preview,
        displayedAt: Long = millis,
    ): ClockHandMotion {
        val displayed = anglesAt(displayedAt)
        val targetInstant = preview?.instant ?: millis
        val target = clockAngles(targetInstant, next)
        val direction = (preview?.minutes ?: 0).compareTo(this.preview?.minutes ?: 0)
        val previewGlide = zone == next && preview != this.preview
        val duration = ((if (previewGlide) 820 else 680) * durationScale).toLong()
        val secondStart = if (previewGlide && preview != null && duration > 0) {
            secondHandAt(displayedAt).takeIf { it.alpha > 0f }
        } else null
        if (direction == 0 || zone != next) {
            return ClockHandMotion(next, millis, duration,
                shortestClockDelta(displayed.first, target.first),
                shortestClockDelta(displayed.second, target.second), preview, previewGlide, secondStart)
        }

        val elapsed = abs(targetInstant - (this.preview?.instant ?: millis))
        fun correction(from: Float, to: Float, revolutionMillis: Long): Float {
            val forward = ((to - from) % 360f + 360f) % 360f
            val distance = if (direction > 0) forward else (360f - forward) % 360f
            // Collapse extra revolutions on large jumps, but show a turn when the hands
            // would otherwise appear unchanged after advancing by an entire revolution.
            val travel = if (distance < .01f && elapsed >= revolutionMillis) 360f else distance
            return -direction * travel
        }
        return ClockHandMotion(next, millis, duration,
            correction(displayed.first, target.first, 43_200_000L),
            correction(displayed.second, target.second, 3_600_000L), preview, previewGlide, secondStart)
    }

    private companion object {
        const val HourLagFraction = .10f
        const val SecondSweepStart = .21f
        const val ForwardFadeEnd = .65f
        const val SecondSweepEnd = .79f
        val cityEasing = CubicBezierEasing(.2f, .8f, .25f, 1f)
        val previewEasing = CubicBezierEasing(.32f, 0f, .24f, 1f)
        val liveFadeEasing = CubicBezierEasing(.42f, 0f, .58f, 1f)
    }
}
