package dev.osianj.gazette.ui.paper

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * A page being folded over like a sheet of paper. The point of the page that was grabbed
 * ([grab]) follows the finger ([finger]); the page folds along the line halfway between them,
 * so pulling from the middle of the edge folds it straight down the page and pulling a corner
 * lifts the corner first. Positions are fractions of the page (x right, y down).
 */
@Stable
class PageFoldState {
    /** The page being folded, drawn on top of the one it reveals; [NONE] when nothing is. */
    var page by mutableIntStateOf(NONE)
        private set

    /** The pager's page when the fold began. The fold is only drawn while that's still current. */
    var base by mutableIntStateOf(0)
        private set

    var grab by mutableStateOf(Offset.Zero)
        private set

    var finger by mutableStateOf(Offset.Zero)
        internal set

    internal var settling = false

    val active: Boolean get() = page != NONE

    /** The page the fold reveals: the next one when turning forward, the current one when turning back. */
    val under: Int get() = if (page == base) base + 1 else base

    /** Shows [page] folded with its [grab] point pulled to [finger] (also used by previews and tests). */
    fun show(page: Int, base: Int, grab: Offset, finger: Offset) {
        this.base = base
        this.grab = grab
        this.finger = finger
        this.page = page
    }

    fun clear() {
        page = NONE
    }

    private companion object {
        const val NONE = -1
    }
}

/** The geometry of a flat fold, in pixels. Pure, so it's unit-tested directly. */
internal object FoldGeometry {

    class Fold(
        /** The part of the page still lying flat. */
        val kept: List<Offset>,
        /** The part that has lifted off, revealing the page underneath. */
        val lifted: List<Offset>,
        /** Where the lifted part now lies, folded back over the page. */
        val flap: List<Offset>,
        /** A point on the fold line, and the line's normal (pointing to the lifted side). */
        val line: Offset,
        val normal: Offset,
        /** How far the grabbed point has travelled. */
        val travel: Float,
    )

    /**
     * The left edge is the spine and can't move: no point of it may end up on the lifted side.
     * That holds when the finger stays within reach of both ends of the spine.
     */
    fun constrain(grab: Offset, finger: Offset, size: Size): Offset {
        var f = finger
        val ends = arrayOf(Offset.Zero, Offset(0f, size.height))
        repeat(4) {
            for (end in ends) {
                val reach = (grab - end).getDistance()
                val d = f - end
                val distance = d.getDistance()
                if (distance > reach && distance > 0f) f = end + d * (reach / distance)
            }
        }
        return f
    }

    fun fold(grab: Offset, finger: Offset, size: Size): Fold? {
        val f = constrain(grab, finger, size)
        val delta = grab - f
        val travel = delta.getDistance()
        if (travel < 0.5f) return null
        val n = delta / travel
        val m = (grab + f) / 2f
        val page = listOf(Offset.Zero, Offset(size.width, 0f), Offset(size.width, size.height), Offset(0f, size.height))
        val lifted = clip(page, m, n, keepLifted = true)
        return Fold(
            kept = clip(page, m, n, keepLifted = false),
            lifted = lifted,
            flap = lifted.map { reflect(it, m, n) },
            line = m,
            normal = n,
            travel = travel,
        )
    }

    private fun side(p: Offset, m: Offset, n: Offset) = (p.x - m.x) * n.x + (p.y - m.y) * n.y

    /** Sutherland–Hodgman against the fold line. */
    fun clip(polygon: List<Offset>, m: Offset, n: Offset, keepLifted: Boolean): List<Offset> {
        val sign = if (keepLifted) -1f else 1f
        val out = ArrayList<Offset>(polygon.size + 1)
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            val da = sign * side(a, m, n)
            val db = sign * side(b, m, n)
            if (da <= 0f) out += a
            if ((da < 0f && db > 0f) || (da > 0f && db < 0f)) out += a + (b - a) * (da / (da - db))
        }
        return out
    }

    fun reflect(p: Offset, m: Offset, n: Offset): Offset {
        val d = 2f * side(p, m, n)
        return Offset(p.x - d * n.x, p.y - d * n.y)
    }

    /** [reflect] as a drawing transform. */
    fun reflection(m: Offset, n: Offset): Matrix {
        val k = m.x * n.x + m.y * n.y
        val a = 1f - 2f * n.x * n.x
        val b = -2f * n.x * n.y
        val d = 1f - 2f * n.y * n.y
        return Matrix(
            floatArrayOf(
                a, b, 0f, 0f,
                b, d, 0f, 0f,
                0f, 0f, 1f, 0f,
                2f * k * n.x, 2f * k * n.y, 0f, 1f,
            ),
        )
    }
}

private fun Offset.toPx(size: Size) = Offset(x * size.width, y * size.height)

private fun Offset.toFraction(size: Size) = Offset(x / size.width, y / size.height)

private fun List<Offset>.toPath() = Path().apply {
    moveTo(first().x, first().y)
    for (i in 1 until size) lineTo(this@toPath[i].x, this@toPath[i].y)
    close()
}

/**
 * Draws a pager page as part of a fold: the page being folded sits on top of the page it
 * reveals, both moved to the middle of the screen. Earlier pages lie on top of later ones,
 * like a real stack of paper. Everything is read in the layer and draw phases, so folding
 * never recomposes a page.
 */
fun Modifier.pageFold(
    fold: PageFoldState,
    pager: PagerState,
    page: Int,
    enabled: Boolean,
    paper: Color,
    shadow: Color,
): Modifier {
    if (!enabled) return this
    return this
        .zIndex(-page.toFloat())
        .graphicsLayer {
            val showing = fold.active && pager.currentPage == fold.base && (page == fold.page || page == fold.under)
            translationX = if (showing) (fold.base - page) * size.width else 0f
        }
        .drawWithCache {
            val layer = obtainGraphicsLayer()
            onDrawWithContent {
                val folding = fold.active && fold.page == page && pager.currentPage == fold.base
                val shape = if (folding) FoldGeometry.fold(fold.grab.toPx(size), fold.finger.toPx(size), size) else null
                if (shape == null) {
                    drawContent()
                } else {
                    layer.record { this@onDrawWithContent.drawContent() }
                    drawFold(layer, shape, paper, shadow)
                }
            }
        }
}

private fun DrawScope.drawFold(layer: GraphicsLayer, f: FoldGeometry.Fold, paper: Color, shadow: Color) {
    // The shadow the lifted sheet casts on the page underneath, deepest along the fold.
    if (f.lifted.size >= 3) {
        val reach = (f.travel * 0.3f).coerceIn(8.dp.toPx(), 56.dp.toPx())
        clipPath(f.lifted.toPath()) {
            drawRect(Brush.linearGradient(listOf(shadow.copy(alpha = 0.4f), Color.Transparent), start = f.line, end = f.line + f.normal * reach))
        }
    }
    val kept = if (f.kept.size >= 3) f.kept.toPath() else null
    kept?.let { clipPath(it) { drawLayer(layer) } }
    if (f.flap.size < 3) return
    val flap = f.flap.toPath()
    // The flap's own shadow on the flat part, just beyond its free edges.
    kept?.let {
        val shift = (f.travel * 0.035f).coerceIn(1.dp.toPx(), 8.dp.toPx())
        clipPath(it) {
            translate(-f.normal.x * shift, -f.normal.y * shift) { drawPath(flap, shadow.copy(alpha = 0.16f)) }
        }
    }
    // The back of the sheet: blank paper with the page's ink faintly showing through, mirrored,
    // and darker where it curves into the fold.
    clipPath(flap) {
        withTransform({ transform(FoldGeometry.reflection(f.line, f.normal)) }) { drawLayer(layer) }
        drawRect(paper.copy(alpha = 0.9f))
        val reach = (f.travel * 0.35f).coerceIn(10.dp.toPx(), 90.dp.toPx())
        drawRect(Brush.linearGradient(listOf(shadow.copy(alpha = 0.22f), Color.Transparent), start = f.line, end = f.line - f.normal * reach))
    }
}

/**
 * Turns pages by folding them: drag left to fold the page over, right to bring the previous
 * one back. Where the page is grabbed sets the fold, the fold follows the finger, and on
 * release the page either completes the turn or falls back, by how far and how fast it went.
 */
fun Modifier.foldGestures(fold: PageFoldState, pager: PagerState, scope: CoroutineScope, enabled: Boolean): Modifier {
    if (!enabled) return this
    return pointerInput(fold, pager) {
        val fling = 600.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (fold.settling) return@awaitEachGesture
            val start = awaitTouchSlopOrCancellation(down.id) { change, over ->
                // Sideways and diagonal drags fold; a straight vertical one does nothing.
                if (abs(over.x) >= abs(over.y) * 0.5f) change.consume()
            } ?: return@awaitEachGesture

            val forward = start.position.x < down.position.x
            val current = pager.currentPage
            val top = if (forward) current else current - 1
            if (top < 0 || (forward && current >= pager.pageCount - 1)) return@awaitEachGesture

            val page = Size(size.width.toFloat(), size.height.toFloat())
            val y = (down.position.y / page.height).coerceIn(0.02f, 0.98f)
            val x = (down.position.x / page.width).coerceIn(0f, 1f)
            // The grabbed point is the page's edge at the finger's height. The fold runs halfway
            // between that point and where it's pulled to, so the point moves at twice the
            // finger's speed (more when grabbed far from the edge) to keep the fold by the finger.
            val gain = (2f / (if (forward) x else 1f - x).coerceAtLeast(0.01f)).coerceIn(2f, 4f)
            val grab = Offset(1f, y)
            val from = if (forward) grab else Offset(-1f, y)
            fun follow(p: Offset): Offset {
                val pulled = from + Offset((p.x - down.position.x) / page.width, (p.y - down.position.y) / page.height) * gain
                return FoldGeometry.constrain(grab.toPx(page), pulled.toPx(page), page).toFraction(page)
            }

            fold.show(top, current, grab, follow(start.position))
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            tracker.addPosition(start.uptimeMillis, start.position)
            val released = drag(start.id) { change ->
                tracker.addPointerInputChange(change)
                fold.finger = follow(change.position)
                change.consume()
            }

            val vx = if (released) tracker.calculateVelocity().x else 0f
            val f = fold.finger
            val turned = if (forward) (1f - f.x) / 2f else (f.x + 1f) / 2f
            val complete = released && when {
                forward && vx < -fling -> true
                !forward && vx > fling -> true
                abs(vx) > fling -> false
                else -> turned > 0.25f
            }
            val flat = grab
            val over = Offset(-1f, y)
            val target = if (forward == complete) over else flat
            fold.settling = true
            scope.launch {
                try {
                    val anim = Animatable(fold.finger, Offset.VectorConverter)
                    val distance = (target - fold.finger).getDistance()
                    anim.animateTo(target, tween((140 + 140 * distance).toInt().coerceAtMost(380), easing = FastOutSlowInEasing)) {
                        fold.finger = value
                    }
                    if (complete) pager.scrollToPage(if (forward) current + 1 else current - 1)
                } finally {
                    fold.clear()
                    fold.settling = false
                }
            }
        }
    }
}

/**
 * With gesture navigation, a drag that starts at a side edge is the system's Back gesture, so
 * grabbing a bottom corner right at the edge would leave the paper instead of lifting the page.
 * Android lets an app keep up to 200dp of each side edge: keep the lower part, where corners
 * are grabbed. Back still works from the rest of either edge. Sizes are in pixels.
 */
fun Modifier.cornerGestureExclusion(edge: Float, height: Float, bottomGap: Float): Modifier = this
    .systemGestureExclusion { c ->
        val bottom = c.size.height - bottomGap
        Rect(0f, bottom - height, edge, bottom)
    }
    .systemGestureExclusion { c ->
        val bottom = c.size.height - bottomGap
        Rect(c.size.width - edge, bottom - height, c.size.width.toFloat(), bottom)
    }
