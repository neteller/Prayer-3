package app.expressiveclock.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPlaybackGainTest {
    @Test fun rampsFromQuietToFullGainAndClampsAtEitherEnd() {
        for (seconds in listOf(5, 10, 15, 30, 60, 120)) {
            val duration = seconds * 1_000L
            val start = alarmPlaybackGain(0, duration)
            val middle = alarmPlaybackGain(duration / 2, duration)
            assertTrue(start > 0f && start < middle && middle < 1f)
            assertEquals(start, alarmPlaybackGain(-100, duration), 0f)
            assertEquals(1f, alarmPlaybackGain(duration, duration), 0.0001f)
            assertEquals(1f, alarmPlaybackGain(duration + 100, duration), 0.0001f)
        }
        assertEquals(1f, alarmPlaybackGain(0, 0), 0f)
    }
}
