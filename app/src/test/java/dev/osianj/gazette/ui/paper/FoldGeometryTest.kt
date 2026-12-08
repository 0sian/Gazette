package dev.osianj.gazette.ui.paper

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FoldGeometryTest {

    private val page = Size(1000f, 2000f)

    private fun area(p: List<Offset>): Float =
        abs(p.indices.sumOf { i -> val a = p[i]; val b = p[(i + 1) % p.size]; (a.x * b.y - b.x * a.y).toDouble() }.toFloat()) / 2f

    private fun close(a: Offset, b: Offset) = (a - b).getDistance() < 0.01f

    @Test fun pullingTheMiddleOfTheEdgeFoldsStraightDownThePage() {
        val fold = checkNotNull(FoldGeometry.fold(Offset(1000f, 1000f), Offset(400f, 1000f), page))
        // The fold line is vertical, halfway between: x = 700.
        assertEquals(1f, fold.normal.x, 1e-4f)
        assertEquals(700f, fold.line.x, 1e-3f)
        assertEquals(700f * 2000f, area(fold.kept), 1f)
        assertEquals(300f * 2000f, area(fold.lifted), 1f)
        // The flap lies over x in [400, 700].
        assertTrue(fold.flap.all { it.x in 399.9f..700.1f })
    }

    @Test fun pullingTheCornerLiftsTheCornerFirst() {
        val fold = checkNotNull(FoldGeometry.fold(Offset(1000f, 2000f), Offset(800f, 1800f), page))
        // A small triangle at the corner lifts; nearly all of the page stays flat.
        assertEquals(3, fold.lifted.size)
        assertTrue(area(fold.lifted) < 0.05f * page.width * page.height)
        assertTrue(close(fold.flap.first { close(it, Offset(800f, 1800f)) }, Offset(800f, 1800f)))
    }

    @Test fun theSpineNeverLifts() {
        // However hard the corner is pulled, the left edge stays on the flat side.
        for (finger in listOf(Offset(-3000f, -3000f), Offset(-200f, 2600f), Offset(300f, -5000f), Offset(-1000f, 2000f))) {
            val fold = FoldGeometry.fold(Offset(1000f, 2000f), finger, page) ?: continue
            for (spine in listOf(Offset(0f, 0f), Offset(0f, 1000f), Offset(0f, 2000f))) {
                val side = (spine.x - fold.line.x) * fold.normal.x + (spine.y - fold.line.y) * fold.normal.y
                assertTrue("spine point $spine lifted by finger $finger", side <= 0.5f)
            }
        }
    }

    @Test fun pulledAllTheWayTheWholePageTurnsOver() {
        val fold = checkNotNull(FoldGeometry.fold(Offset(1000f, 1200f), Offset(-1000f, 1200f), page))
        assertEquals(0f, area(fold.kept), 1f)
        assertEquals(page.width * page.height, area(fold.lifted), 1f)
        assertTrue(fold.flap.all { it.x <= 0.01f })
    }

    @Test fun noMovementMeansNoFold() {
        assertNull(FoldGeometry.fold(Offset(1000f, 500f), Offset(1000f, 500f), page))
        assertNotNull(FoldGeometry.fold(Offset(1000f, 500f), Offset(990f, 500f), page))
    }

    @Test fun theDrawingTransformMatchesTheReflection() {
        val m = Offset(620f, 1300f)
        val n = Offset(0.8f, 0.6f)
        val matrix = FoldGeometry.reflection(m, n)
        for (p in listOf(Offset(0f, 0f), Offset(1000f, 2000f), Offset(333f, 1500f))) {
            assertTrue(close(matrix.map(p), FoldGeometry.reflect(p, m, n)))
        }
    }
}
