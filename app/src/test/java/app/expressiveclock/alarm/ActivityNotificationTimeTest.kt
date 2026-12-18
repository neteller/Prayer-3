package app.expressiveclock.alarm

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityNotificationTimeTest {
    @Test fun runningMetricsUseTheSameMonotonicAnchorAsLegacyChronometers() {
        val duration = Duration.ofMillis(65_900)
        for ((countdown, expectedBase) in listOf(true to 165_900L, false to 34_100L)) {
            val time = ActivityNotificationTime(true, duration, 100_000, countdown)
            assertEquals(expectedBase, time.baseElapsed)
            assertEquals(expectedBase, time.metric(1_000_000).zeroElapsedRealtime)
            assertEquals(countdown, time.metric(1_000_000).isTimer)
        }
    }

    @Test fun stopwatchResumedAfterRebootCanPredateElapsedRealtimeZero() {
        val time = ActivityNotificationTime(true, Duration.ofSeconds(65), 2_000, false)
        val metric = time.metric(1_000_000)
        assertEquals(Instant.ofEpochMilli(935_000), metric.zeroTime)
        assertNull(metric.zeroElapsedRealtime)
    }

    @Test fun pausedMetricsHoldTheSameDurationAsTheLegacyDisplay() {
        val duration = Duration.ofMillis(3_909_750)
        for (countdown in listOf(false, true)) {
            val time = ActivityNotificationTime(false, duration, 100_000, countdown)
            assertEquals("1:05:09", time.display)
            assertEquals(duration, time.metric(1_000_000).pausedDuration)
            assertEquals(countdown, time.metric(1_000_000).isTimer)
            assertNull(time.metric(1_000_000).zeroElapsedRealtime)
        }
    }
}
