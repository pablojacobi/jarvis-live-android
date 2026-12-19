package com.pablojacobi.jarvislive

/**
 * Sliding-window detector over per-inference wake-word probabilities.
 *
 * A detection fires when the average of the last [windowSize] probabilities is
 * at or above [threshold]. After firing, incoming probabilities are dropped
 * until [refractorySamples] of audio have been consumed, so one "Hey Jarvis"
 * cannot fire twice. The refractory period is measured in audio samples, not
 * wall clock, which keeps behaviour (and tests) deterministic.
 */
class WakeWordDecision(
    windowSize: Int = 5,
    threshold: Float = 0.97f,
    refractorySamples: Int = DEFAULT_REFRACTORY_SAMPLES,
) {
    private val window = ArrayDeque<Float>(windowSize)
    private val refractorySamples = refractorySamples.coerceAtLeast(0)
    private var refractoryRemaining = 0

    val windowSize: Int = windowSize

    @Volatile
    var threshold: Float = threshold
        private set

    fun updateThreshold(value: Float) {
        threshold = value.coerceIn(0.05f, 0.999f)
    }

    /**
     * Feed one model probability plus the number of audio samples it covers;
     * returns the average when a detection fires, otherwise null.
     */
    fun accept(
        probability: Float,
        samples: Int = AudioFramer.SAMPLES_PER_CHUNK,
    ): Float? {
        if (refractoryRemaining > 0) {
            refractoryRemaining = (refractoryRemaining - samples).coerceAtLeast(0)
            return null
        }
        if (window.size == windowSize) window.removeFirst()
        window.addLast(probability)
        if (window.size < windowSize) return null

        val average = window.average().toFloat()
        if (average >= threshold) {
            window.clear()
            refractoryRemaining = refractorySamples
            return average
        }
        return null
    }

    fun reset() {
        window.clear()
        refractoryRemaining = 0
    }

    companion object {
        /** Two seconds of 16 kHz mono audio. */
        const val DEFAULT_REFRACTORY_SAMPLES = 2 * AudioFramer.SAMPLE_RATE
    }
}
