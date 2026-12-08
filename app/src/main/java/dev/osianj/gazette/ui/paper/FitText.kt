package dev.osianj.gazette.ui.paper

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints

/**
 * Text that shows as many whole lines as fit the space it's given, ending in an ellipsis if
 * cut. Pages never scroll, so body copy has to stop cleanly at the bottom of its box.
 *
 * Draws nothing if not even one line fits.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    if (text.isBlank()) return
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val lines = remember(text, style, width, height, maxLines) {
            if (width <= 0 || height <= 0) return@remember 0
            val result = measurer.measure(text, style, constraints = Constraints(maxWidth = width))
            var fit = 0
            while (fit < result.lineCount && result.getLineBottom(fit) <= height + 0.5f) fit++
            fit.coerceAtMost(maxLines)
        }
        if (lines > 0) {
            BasicText(
                text = text,
                style = style.copy(color = color),
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
