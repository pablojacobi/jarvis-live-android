package com.pablojacobi.jarvislive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WakeWordDecisionTest {
    @Test
    fun `fires only when the average reaches the threshold`() {
        val decision = WakeWordDecision(windowSize = 3, threshold = 0.8f)
        assertNull(decision.accept(0.9f))
        assertNull(decision.accept(0.9f))
        assertEquals(0.9f, decision.accept(0.9f)!!, 0.0001f)
    }

    @Test
    fun `does not fire below the threshold`() {
        val decision = WakeWordDecision(windowSize = 3, threshold = 0.97f)
        repeat(10) { assertNull(decision.accept(0.96f)) }
    }

    @Test
    fun `one second of high probabilities fires exactly once`() {
        val decision = WakeWordDecision(windowSize = 5, threshold = 0.9f)
        var detections = 0
        repeat(100) {
            if (decision.accept(0.99f, AudioFramer.SAMPLES_PER_CHUNK) != null) detections++
        }
        assertEquals(1, detections)
    }

    @Test
    fun `a second burst after the two second refractory fires again`() {
        val decision = WakeWordDecision(windowSize = 5, threshold = 0.9f)
        var detections = 0
        repeat(100) {
            if (decision.accept(0.99f, AudioFramer.SAMPLES_PER_CHUNK) != null) detections++
        }
        repeat(210) { decision.accept(0.1f, AudioFramer.SAMPLES_PER_CHUNK) }
        repeat(5) {
            if (decision.accept(0.99f, AudioFramer.SAMPLES_PER_CHUNK) != null) detections++
        }
        assertEquals(2, detections)
    }

    @Test
    fun `no refire inside the refractory period`() {
        val decision = WakeWordDecision(windowSize = 1, threshold = 0.9f)
        assertNotNull(decision.accept(0.99f, AudioFramer.SAMPLES_PER_CHUNK))
        repeat(199) {
            assertNull(decision.accept(0.99f, AudioFramer.SAMPLES_PER_CHUNK))
        }
    }

    @Test
    fun `threshold can change at runtime`() {
        val decision = WakeWordDecision(windowSize = 2, threshold = 0.99f)
        decision.updateThreshold(0.5f)
        assertNull(decision.accept(0.6f))
        assertEquals(0.6f, decision.accept(0.6f)!!, 0.0001f)
    }

    @Test
    fun `reset clears the accumulated window and the refractory period`() {
        val decision = WakeWordDecision(windowSize = 1, threshold = 0.9f)
        assertNotNull(decision.accept(0.99f))
        decision.reset()
        assertNotNull(decision.accept(0.99f))
    }
}
