package dev.osianj.gazette.ui.paper

import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.cos

/** How far [page] is from settled: 0 when current, (0, 1) while turning away to the left. */
fun PagerState.offsetOf(page: Int): Float = (currentPage - page) + currentPageOffsetFraction

/**
 * Book-style page turn on top of a HorizontalPager. Instead of sliding, pages stay put: the
 * page being turned swings on its left edge (the spine) and darkens as it goes edge-on,
 * revealing the next page underneath, which carries the turning page's shadow.
 *
 * Every value is read in the layer and draw phases, so turning a page never recomposes it.
 * With [enabled] false (reduced motion) the pager's plain slide is left alone.
 */
fun Modifier.pageTurn(state: PagerState, page: Int, enabled: Boolean, shadow: Color = Color.Black): Modifier {
    if (!enabled) return this
    return this
        // Earlier pages lie on top of later ones, like a real stack of paper.
        .zIndex(-page.toFloat())
        .graphicsLayer {
            val o = state.offsetOf(page)
            when {
                o > 0f && o < 1f -> {
                    translationX = o * size.width
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    rotationY = -o * 90f
                    // Far camera: gentle perspective, so the next page shows from the first moment.
                    cameraDistance = 60f * density
                }
                o < 0f && o > -1f -> translationX = o * size.width
                else -> {
                    translationX = 0f
                    rotationY = 0f
                }
            }
        }
        .drawWithContent {
            drawContent()
            val o = state.offsetOf(page)
            if (o > 0f && o < 1f) {
                // The turning page catches less light as it rises.
                drawRect(shadow.copy(alpha = 0.32f * o))
                // A soft crease along the spine.
                val crease = 28.dp.toPx()
                drawRect(
                    Brush.horizontalGradient(listOf(shadow.copy(alpha = 0.18f * o), Color.Transparent), startX = 0f, endX = crease),
                    size = Size(crease, size.height),
                )
            } else if (o < 0f && o > -1f) {
                // Shadow cast by the turning page onto this one, just beyond its free edge.
                val turned = 1f + o
                val edge = size.width * cos(turned * PI / 2).toFloat()
                val width = 64.dp.toPx()
                drawRect(
                    Brush.horizontalGradient(
                        listOf(shadow.copy(alpha = 0.26f * (1f - turned)), Color.Transparent),
                        startX = edge,
                        endX = edge + width,
                    ),
                    topLeft = Offset(edge, 0f),
                    size = Size(width, size.height),
                )
            }
        }
}
