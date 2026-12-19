package com.runner.app

import com.runner.app.ui.components.computeExpressiveBlobRadius
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class UiGeneratingMarkStage2Test {

    @Test
    fun `expressive blob morph has 4-fold symmetry at squircle phase and 8-fold symmetry at scallop phase`() {
        val quarterTurn = (PI / 2.0).toFloat()
        val eighthTurn = (PI / 4.0).toFloat()

        // Фаза 0: 4-лучевой сквиркл — радиус одинаков каждые 90° и меньше на 45°
        val r0 = computeExpressiveBlobRadius(0f, morphProgress = 0f)
        val r90 = computeExpressiveBlobRadius(quarterTurn, morphProgress = 0f)
        val r45 = computeExpressiveBlobRadius(eighthTurn, morphProgress = 0f)
        assertEquals(r0, r90, 0.0001f)
        assertTrue(r0 > r45)

        // Фаза 1: 8-лепестковый фестон — радиус одинаков каждые 45° и меньше на 22.5°
        val s0 = computeExpressiveBlobRadius(0f, morphProgress = 1f)
        val s45 = computeExpressiveBlobRadius(eighthTurn, morphProgress = 1f)
        val s225 = computeExpressiveBlobRadius((PI / 8.0).toFloat(), morphProgress = 1f)
        assertEquals(s0, s45, 0.0001f)
        assertTrue(s0 > s225)
    }

    @Test
    fun `expressive blob clamps morphProgress and stays within safe visual radius bounds`() {
        val clampedLow = computeExpressiveBlobRadius(0f, morphProgress = -3f)
        val exactLow = computeExpressiveBlobRadius(0f, morphProgress = 0f)
        assertEquals(exactLow, clampedLow, 0.0001f)

        val clampedHigh = computeExpressiveBlobRadius(0f, morphProgress = 5f)
        val exactHigh = computeExpressiveBlobRadius(0f, morphProgress = 1f)
        assertEquals(exactHigh, clampedHigh, 0.0001f)

        for (step in 0..72) {
            val angle = (2.0 * PI * step / 72.0).toFloat()
            for (morph in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                val r = computeExpressiveBlobRadius(angle, morph)
                assertTrue("Радиус $r вышел за безопасные пределы", r in 0.75f..1.15f)
            }
        }
    }
}
