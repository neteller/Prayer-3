package app.expressiveclock.ui.screens

import org.junit.Test
import kotlin.test.assertEquals

class WorldCityTitleTest {
    @Test fun aWordTooWideForTheCardStaysTogether() {
        assertEquals(listOf("Amsterdam"), cityTitleLines(listOf("Amsterdam"), 8, 3, String::length))
    }

    @Test fun multiWordNamesWrapAtSpaces() {
        assertEquals(listOf("San", "Francisco"), cityTitleLines(listOf("San", "Francisco"), 9, 3, String::length))
        assertEquals(listOf("Kuala", "Lumpur"), cityTitleLines(listOf("Kuala", "Lumpur"), 7, 3, String::length))
    }

    @Test fun remainingWordsStayOnTheLastLineForEllipsis() {
        val words = listOf("Newcastle", "upon", "Tyne", "Central")
        assertEquals(listOf("Newcastle", "upon Tyne Central"), cityTitleLines(words, 9, 2, String::length))
        assertEquals(listOf("Newcastle upon Tyne Central"), cityTitleLines(words, 9, 1, String::length))
    }
}
