package dev.osianj.gazette.edition

import dev.osianj.gazette.engine.LayoutConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCapacityTest {

    @Test fun typicalPhoneGetsAbout17Units() {
        assertEquals(17, PageCapacity.units(screenHeightDp = 891, fontScale = 1f))
    }

    @Test fun largerFontsMeanFewerUnits() {
        val normal = PageCapacity.units(891, 1f)
        val large = PageCapacity.units(891, 1.3f)
        val huge = PageCapacity.units(891, 2f)
        assertTrue(normal > large && large >= huge)
        assertEquals(PageCapacity.MIN_UNITS, huge)
    }

    @Test fun smallFontScaleDoesNotCramMore() {
        assertEquals(PageCapacity.units(891, 1f), PageCapacity.units(891, 0.85f))
    }

    @Test fun alwaysAValidEngineConfig() {
        for (h in listOf(300, 480, 640, 891, 1280, 2400)) for (s in listOf(1f, 1.5f, 2f)) {
            LayoutConfig(pageUnits = PageCapacity.units(h, s)) // throws if too small
        }
    }
}
