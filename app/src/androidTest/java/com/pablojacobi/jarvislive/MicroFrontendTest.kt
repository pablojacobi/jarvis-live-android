package com.pablojacobi.jarvislive

import android.util.Log
import org.junit.Assert.assertTrue
import org.junit.Test

class MicroFrontendTest {
    @Test
    fun `produces forty features every ten milliseconds`() {
        val frontend = MicroFrontend()
        val chunk = java.nio.ByteBuffer.allocateDirect(AudioFramer.CHUNK_BYTES)
            .order(java.nio.ByteOrder.nativeOrder())
        val frames = mutableListOf<FloatArray>()
        var sampleIndex = 0
        try {
            repeat(100) {
                chunk.clear()
                repeat(AudioFramer.SAMPLES_PER_CHUNK) {
                    val value = (kotlin.math.sin(sampleIndex++ * 0.1) * 8000).toInt()
                    chunk.put((value and 0xFF).toByte())
                    chunk.put(((value shr 8) and 0xFF).toByte())
                }
                chunk.rewind()
                val output = frontend.process(chunk)
                if (output.features.isNotEmpty()) frames.add(output.features)
            }
        } finally {
            frontend.close()
        }
        Log.i(WakeWordService.TAG, "frontend frames=${frames.size}")
        assertTrue("expected frames, got ${frames.size}", frames.size >= 90)
        assertTrue(frames.all { it.size == MicroFrontend.FEATURE_SIZE })
    }
}
