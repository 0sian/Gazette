package dev.osianj.gazette.edition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCapacityTest {

    @Test fun typicalPhoneGetsAbout17Units() {
        assertEquals(17, PageCapacity.layoutConfig(screenHeightDp = 891, fontScale = 1f).pageUnits)
    }

    @Test fun largerFontsMeanFewerUnits() {
        val normal = PageCapacity.layoutConfig(891, 1f).pageUnits
        val large = PageCapacity.layoutConfig(891, 1.3f).pageUnits
        assertTrue(normal > large)
    }

    @Test fun largePrintGivesStoriesMoreRoom() {
        val normal = PageCapacity.layoutConfig(891, 1f)
        val huge = PageCapacity.layoutConfig(891, 2f)
        assertTrue(huge.leadUnits > normal.leadUnits)
        assertTrue(huge.secondaryUnits >= normal.secondaryUnits * 2)
        assertEquals(huge.secondaryUnits, huge.briefUnits * 2)
        // Two or three stories to a page, not six.
        val storiesAfterLead = (huge.pageUnits - huge.leadUnits) / huge.briefUnits
        assertTrue(storiesAfterLead in 1..4)
    }

    @Test fun smallFontScaleDoesNotCramMore() {
        assertEquals(PageCapacity.layoutConfig(891, 1f).pageUnits, PageCapacity.layoutConfig(891, 0.85f).pageUnits)
    }

    @Test fun alwaysAValidEngineConfig() {
        for (h in listOf(300, 480, 640, 891, 1280, 2400)) for (s in listOf(1f, 1.3f, 1.5f, 1.8f, 2f, 3f)) {
            PageCapacity.layoutConfig(h, s).copy() // LayoutConfig's init throws if too small
        }
    }
}
