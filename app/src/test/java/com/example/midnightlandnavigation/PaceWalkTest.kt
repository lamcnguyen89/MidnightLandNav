package com.example.midnightlandnavigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaceWalkTest {
    @Test
    fun warningStartsAt95MetersAndFirst100MeterFixFreezesDistance() {
        val trial = PaceWalk(startedAt = 10)
        trial.distance(99f, at = 9)
        assertEquals(0f, trial.progress.meters, 0f)
        trial.distance(94.9f, at = 11)
        assertFalse(trial.progress.nearFinish)
        trial.distance(95f, at = 12)
        assertTrue(trial.progress.nearFinish)
        trial.distance(99.9f, at = 13)
        assertFalse(trial.progress.reached)
        trial.distance(100f, at = 14)
        assertTrue(trial.progress.reached)
        assertFalse(trial.progress.nearFinish)
        trial.distance(102f, at = 15)
        assertEquals(100f, trial.progress.meters, 0f)
    }

    @Test
    fun countIncludesDelayedStepsOnlyInsideTrialWindow() {
        val trial = PaceWalk(startedAt = 100)
        trial.step(99)
        trial.step(100)
        trial.step(130)
        trial.distance(100.4f, at = 120)
        assertEquals(1, trial.progress.steps)
        trial.step(119)
        trial.step(120)
        trial.step(121)
        assertEquals(3, trial.progress.steps)
        assertEquals(100.4f, trial.progress.meters, 0f)
    }
}
