package com.example.emergencysupport.ui

import com.example.emergencysupport.ui.component.gridColumns
import com.example.emergencysupport.ui.component.isWideLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Логіка адаптивної сітки та точок перемикання розмітки. */
class AdaptiveLayoutLogicTest {

    // Ширина контенту = ширина екрана − 2×16 dp відступів.
    private fun contentWidth(screen: Float) = screen - 32f

    @Test
    fun threeMetricTilesFitInOneRowEvenOnSmallestPhone() {
        assertEquals(3, gridColumns(contentWidth(320f), 80f, 10f, 6, 3))
        assertEquals(3, gridColumns(contentWidth(360f), 80f, 10f, 6, 3))
    }

    @Test
    fun columnsNeverExceedItemCountOrMax() {
        assertEquals(3, gridColumns(2000f, 80f, 10f, 6, 3))
        assertEquals(4, gridColumns(2000f, 132f, 10f, 4, 10))
    }

    @Test
    fun toolsGridGrowsWithWidth() {
        assertEquals(2, gridColumns(contentWidth(320f), 132f, 10f, 4, 4))
        assertEquals(2, gridColumns(contentWidth(411f), 132f, 10f, 4, 4))
        assertEquals(4, gridColumns(contentWidth(800f), 132f, 10f, 4, 4))
    }

    @Test
    fun atLeastOneColumnOnTinyWidthsAndEmptyLists() {
        assertEquals(1, gridColumns(50f, 132f, 10f, 4, 4))
        assertEquals(1, gridColumns(500f, 132f, 10f, 4, 0))
    }

    @Test
    fun tileIsNeverNarrowerThanMinimum() {
        for (w in 200..1400 step 7) {
            val cols = gridColumns(w.toFloat(), 132f, 10f, 4, 4)
            val tile = (w - (cols - 1) * 10f) / cols
            assertTrue("width=$w cols=$cols tile=$tile", cols == 1 || tile >= 132f)
        }
    }

    @Test
    fun wideBreakpoint() {
        assertFalse(isWideLayout(360f))
        assertFalse(isWideLayout(599f))
        assertTrue(isWideLayout(600f))
        assertTrue(isWideLayout(780f))  // телефон в альбомній орієнтації
        assertTrue(isWideLayout(1280f)) // планшет
    }
}
