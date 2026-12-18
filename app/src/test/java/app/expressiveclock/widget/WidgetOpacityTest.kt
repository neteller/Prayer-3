package app.expressiveclock.widget

import org.junit.Test
import kotlin.test.assertEquals

class WidgetOpacityTest {
    @Test fun changesOnlyTheFaceAlpha() {
        val opaque = 0xff123456.toInt()
        assertEquals(0x00123456, withBackgroundOpacity(opaque, 0))
        assertEquals(0x80123456.toInt(), withBackgroundOpacity(opaque, 50))
        assertEquals(opaque, withBackgroundOpacity(opaque, 100))
        assertEquals(0x80123456.toInt(), withBackgroundOpacity(0x80123456.toInt(), 100))
    }
}
