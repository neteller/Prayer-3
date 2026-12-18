package app.expressiveclock.ui.screens

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ClockHandMotionTest {
    private val now = Instant.parse("2026-11-17T00:15:30.500Z").toEpochMilli()
    private val sydney = ZoneId.of("Australia/Sydney")
    private val sanFrancisco = ZoneId.of("America/Los_Angeles")

    private fun sameAngles(a: Pair<Float, Float>, b: Pair<Float, Float>) {
        assertEquals(0f, shortestClockDelta(a.first, b.first), .001f)
        assertEquals(0f, shortestClockDelta(a.second, b.second), .001f)
    }

    @Test fun firstFrameRetainsDisplayedHands() {
        val old = ClockHandMotion(sydney)
        val next = old.retarget(sanFrancisco, now)
        sameAngles(old.anglesAt(now), next.anglesAt(now))
        assertTrue(kotlin.math.abs(next.hourCorrection) <= 180f)
        assertTrue(kotlin.math.abs(next.minuteCorrection) <= 180f)
    }

    @Test fun rapidSelectionsRetargetFromInFlightPositions() {
        var motion = ClockHandMotion(sydney)
        var time = now
        val zones = listOf("America/Los_Angeles", "Asia/Kathmandu", "Australia/Adelaide", "America/New_York", "Australia/Sydney")
        for ((i, id) in zones.withIndex()) {
            time += listOf(1L, 16L, 180L, 5L, 300L)[i]
            val displayed = motion.anglesAt(time)
            motion = motion.retarget(ZoneId.of(id), time)
            sameAngles(displayed, motion.anglesAt(time))
        }
        sameAngles(clockAngles(time + 680, sydney), motion.anglesAt(time + 680))
    }

    @Test fun settledHandsKeepFollowingLiveTarget() {
        val motion = ClockHandMotion(sydney).retarget(sanFrancisco, now)
        sameAngles(clockAngles(now + 10_000, sanFrancisco), motion.anglesAt(now + 10_000))
    }

    @Test fun previewAndResetGlideFromCurrentPositions() {
        val live = ClockHandMotion(sydney)
        val selection = WorldClockPreview.from(now, 9 * 60 + 45)!!
        val preview = live.retarget(sydney, now, preview = selection)
        assertTrue(preview.hourCorrection < 0f)
        assertTrue(preview.minuteCorrection < 0f)
        sameAngles(live.anglesAt(now), preview.anglesAt(now))
        val resetAt = now + 200
        val reset = preview.retarget(sydney, resetAt, preview = null)
        sameAngles(preview.anglesAt(resetAt), reset.anglesAt(resetAt))
        val settledAt = resetAt + 820
        assertTrue(reset.hourCorrection > 0f)
        assertTrue(reset.minuteCorrection > 0f)
        sameAngles(clockAngles(selection.instant, sydney), preview.anglesAt(settledAt))
        sameAngles(preview.anglesAt(settledAt), preview.anglesAt(settledAt + 60_000))
        sameAngles(clockAngles(settledAt, sydney), reset.anglesAt(settledAt))
    }

    @Test fun interruptedGlideStartsFromTheFrameHeldDuringScrubbing() {
        val live = ClockHandMotion(sydney)
        val first = live.retarget(sydney, now, preview = WorldClockPreview.from(now, 180))
        val heldAt = now + 100
        val release = now + 400
        val next = first.retarget(sydney, release, preview = WorldClockPreview.from(heldAt, 60), displayedAt = heldAt)
        sameAngles(first.anglesAt(heldAt), next.anglesAt(release))
        assertTrue(next.hourCorrection > 0f)
        assertTrue(next.minuteCorrection > 0f)
    }

    @Test fun previewMinuteHandLeadsTheHourHand() {
        val selection = WorldClockPreview.from(now, 105)!!
        val motion = ClockHandMotion(sydney).retarget(sydney, now, preview = selection)
        val start = motion.anglesAt(now)
        val early = motion.anglesAt(now + 50)
        val target = clockAngles(selection.instant, sydney)
        val middle = motion.anglesAt(now + 170)
        assertEquals(start.first, early.first, .001f)
        assertTrue(early.second > start.second)
        assertTrue(early.second - start.second < -motion.minuteCorrection * .05f)
        assertTrue(middle.first > start.first)
        assertTrue(shortestClockDelta(motion.anglesAt(now + 680).first, target.first) < 0f)
        sameAngles(target, motion.anglesAt(now + 820))
    }

    @Test fun previewStaggerIsInstantWithAnimationsDisabled() {
        val selection = WorldClockPreview.from(now, 105)!!
        val motion = ClockHandMotion(sydney).retarget(sydney, now, durationScale = 0f, preview = selection)
        sameAngles(clockAngles(selection.instant, sydney), motion.anglesAt(now))
        assertEquals(0f, motion.secondHandAt(now).alpha)
        assertEquals(1f, motion.retarget(sydney, now, durationScale = 0f, preview = null).secondHandAt(now).alpha)
    }

    @Test fun secondHandSweepsAndFadesWhileTheOtherHandsAreStillMoving() {
        val live = ClockHandMotion(sydney)
        val selection = WorldClockPreview.from(now, 105)!!
        val motion = live.retarget(sydney, now, preview = selection)
        val start = live.secondHandAt(now)
        val beforeSweep = now + 150
        val duringSweep = now + 400
        assertEquals(start, motion.secondHandAt(beforeSweep))
        assertTrue(motion.anglesAt(beforeSweep).first > motion.anglesAt(now).first)
        val sweeping = motion.secondHandAt(duringSweep)
        assertTrue(sweeping.angle > start.angle)
        assertTrue(sweeping.alpha in 0f..<start.alpha)
        assertTrue(motion.anglesAt(duringSweep).first < motion.anglesAt(now + 820).first)
        assertEquals(0f, motion.secondHandAt(now + 540).alpha)
    }

    @Test fun resetSecondHandJoinsTheStaggerAndSettlesAtTheLiveAngle() {
        val live = ClockHandMotion(sydney)
        val motion = live.retarget(sydney, now, preview = WorldClockPreview.from(now, 105))
        // Reset while the outgoing second hand is still visible.
        val resetAt = now + 200
        assertTrue(motion.secondHandAt(resetAt).alpha > 0f)
        val reset = motion.retarget(sydney, resetAt, preview = null)
        for (elapsed in 0L..172L) {
            assertEquals(0f, reset.secondHandAt(resetAt + elapsed).alpha, 0f)
        }
        var lastAlpha = 0f
        var lastOffset = -180f
        for (elapsed in 173L until 820L) {
            val time = resetAt + elapsed
            val hand = reset.secondHandAt(time)
            val offset = hand.angle - live.secondHandAt(time).angle
            assertTrue(offset < 0f && offset >= lastOffset - .001f)
            assertTrue(hand.alpha >= lastAlpha && hand.alpha < 1f)
            lastAlpha = hand.alpha
            lastOffset = offset
        }
        val midpoint = resetAt + 496
        val midHand = reset.secondHandAt(midpoint)
        assertEquals(-90f, midHand.angle - live.secondHandAt(midpoint).angle, .2f)
        assertEquals(.25f, midHand.alpha, .01f)
        assertTrue(reset.anglesAt(midpoint) != live.anglesAt(midpoint))
        assertEquals(live.secondHandAt(resetAt + 820), reset.secondHandAt(resetAt + 820))
    }

    @Test fun aFullDayMakesOneForwardTurnAndLandsOnTheSameFace() {
        val live = ClockHandMotion(sydney)
        val next = live.retarget(sydney, now, preview = WorldClockPreview.from(now, 1440))
        assertEquals(-360f, next.hourCorrection, .001f)
        assertEquals(-360f, next.minuteCorrection, .001f)
        sameAngles(live.anglesAt(now), next.anglesAt(now + 820L))
    }

    @Test fun disabledMotionUsesExactTargetImmediately() {
        val motion = ClockHandMotion(sydney).retarget(sanFrancisco, now, durationScale = 0f)
        sameAngles(clockAngles(now, sanFrancisco), motion.anglesAt(now))
    }
}
