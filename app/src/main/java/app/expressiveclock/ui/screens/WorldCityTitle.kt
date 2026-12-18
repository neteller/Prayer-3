package app.expressiveclock.ui.screens

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import app.expressiveclock.ui.theme.WorldClockType

@Composable
internal fun WorldCityGridTitle(city: String, heightBudget: Dp, color: Color) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val defaultStyle = WorldClockType.cardCity()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val height = with(density) { heightBudget.roundToPx() }
        val words = remember(city) { city.split(Regex("[\\p{Z}\\s]+")).filter(String::isNotEmpty) }
        val (style, lines) = remember(words, defaultStyle, width, height, measurer) {
            fun advance(value: String, size: Float): Int = measurer.measure(
                value, defaultStyle.copy(fontSize = size.sp), softWrap = false, maxLines = 1,
            ).size.width
            val original = defaultStyle.fontSize.value
            val minSize = 15f
            fun wordsFit(size: Float) = words.all { advance(it, size) <= width }
            val chosen = when {
                wordsFit(original) -> original
                !wordsFit(minSize) -> minSize
                else -> {
                    var low = minSize
                    var high = original
                    repeat(8) {
                        val candidate = (low + high) / 2
                        if (wordsFit(candidate)) low = candidate else high = candidate
                    }
                    low
                }
            }
            val fittedStyle = defaultStyle.copy(fontSize = chosen.sp, lineHeight = chosen.sp * 1.10f)
            val lineHeight = measurer.measure("Ag", fittedStyle, maxLines = 1).size.height.coerceAtLeast(1)
            fittedStyle to cityTitleLines(words, width, (height / lineHeight).coerceIn(1, 3)) { advance(it, chosen) }
        }
        Column(Modifier.fillMaxWidth().clearAndSetSemantics { text = AnnotatedString(city) }) {
            lines.forEach { line ->
                Text(line, Modifier.fillMaxWidth(), color = color, style = style,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Break only between words. Any overflow on the final line goes to single-line ellipsis. */
internal fun cityTitleLines(
    words: List<String>,
    width: Int,
    maxLines: Int,
    measure: (String) -> Int,
): List<String> = buildList {
    var line = ""
    for ((index, word) in words.withIndex()) {
        val candidate = if (line.isEmpty()) word else "$line $word"
        if (line.isNotEmpty() && measure(candidate) > width) {
            add(line)
            if (size == maxLines - 1) {
                add(words.drop(index).joinToString(" "))
                return@buildList
            }
            line = word
        } else {
            line = candidate
        }
        if (maxLines == 1) {
            add(words.joinToString(" "))
            return@buildList
        }
    }
    if (line.isNotEmpty()) add(line)
}
