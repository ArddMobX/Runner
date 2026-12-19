package com.runner.app

import com.runner.app.ui.components.computeZoomedPanBounds
import com.runner.app.ui.components.effortFractionForIndex
import com.runner.app.ui.components.resolveEffortIndexForFraction
import com.runner.app.ui.components.shouldDismissOnVerticalDrag
import com.runner.app.ui.components.toggleDoubleTapScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiSheetsAndLightboxStage1Test {

    @Test
    fun `effort slider fraction mapping snaps cleanly across steps and bounds`() {
        assertEquals(0, resolveEffortIndexForFraction(0f, 3))
        assertEquals(0, resolveEffortIndexForFraction(0.24f, 3))
        assertEquals(1, resolveEffortIndexForFraction(0.26f, 3))
        assertEquals(1, resolveEffortIndexForFraction(0.5f, 3))
        assertEquals(2, resolveEffortIndexForFraction(0.76f, 3))
        assertEquals(2, resolveEffortIndexForFraction(1f, 3))
        assertEquals(0, resolveEffortIndexForFraction(-0.5f, 3))
        assertEquals(2, resolveEffortIndexForFraction(2.5f, 3))

        // Безопасная обработка 0 или 1 уровня
        assertEquals(0, resolveEffortIndexForFraction(0.5f, 1))
        assertEquals(0, resolveEffortIndexForFraction(0.5f, 0))
        assertEquals(1f, effortFractionForIndex(0, 1), 0.0001f)

        // Круговой обход для 5 уровней (Выкл / Low / Med / High / XHigh)
        for (i in 0 until 5) {
            val frac = effortFractionForIndex(i, 5)
            assertEquals(i, resolveEffortIndexForFraction(frac, 5))
        }
    }

    @Test
    fun `lightbox zoom pan bounds stay zero at 1x and scale symmetrically when zoomed`() {
        assertEquals(0f to 0f, computeZoomedPanBounds(1f, 1080f, 2400f))
        assertEquals(0f to 0f, computeZoomedPanBounds(0.8f, 1080f, 2400f))
        assertEquals(0f to 0f, computeZoomedPanBounds(2.5f, 0f, 2400f))

        val (maxX, maxY) = computeZoomedPanBounds(2f, 1000f, 2000f)
        assertEquals(500f, maxX, 0.01f)
        assertEquals(1000f, maxY, 0.01f)
    }

    @Test
    fun `lightbox double tap toggles between 1x and 2_5x`() {
        assertEquals(2.5f, toggleDoubleTapScale(1f), 0.001f)
        assertEquals(2.5f, toggleDoubleTapScale(1.2f), 0.001f)
        assertEquals(1f, toggleDoubleTapScale(1.5f), 0.001f)
        assertEquals(1f, toggleDoubleTapScale(2.5f), 0.001f)
    }

    @Test
    fun `lightbox vertical dismiss triggers only at unzoomed scale past threshold`() {
        assertTrue(shouldDismissOnVerticalDrag(dragY = 130f, thresholdPx = 120f, scale = 1f))
        assertTrue(shouldDismissOnVerticalDrag(dragY = -125f, thresholdPx = 120f, scale = 1f))
        assertFalse(shouldDismissOnVerticalDrag(dragY = 90f, thresholdPx = 120f, scale = 1f))
        assertFalse(shouldDismissOnVerticalDrag(dragY = 250f, thresholdPx = 120f, scale = 2f))
        assertFalse(shouldDismissOnVerticalDrag(dragY = 200f, thresholdPx = 0f, scale = 1f))
    }
}
