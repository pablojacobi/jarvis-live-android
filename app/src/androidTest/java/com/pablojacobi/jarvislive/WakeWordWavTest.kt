package com.pablojacobi.jarvislive

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WakeWordWavTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun `hey jarvis wav fires and a negative wav does not`() {
        val names = listOf("hey_jarvis.wav", "negative.wav")
        val missing = names.filterNot(::hasAsset)
        assumeTrue(
            "Missing test audio (${missing.joinToString()}): run " +
                "scripts/make-test-audio.sh and rebuild the test APK",
            missing.isEmpty(),
        )
        val positive = loadWav("hey_jarvis.wav")
        val negative = loadWav("negative.wav")
        Log.i(WakeWordService.TAG, "positive bytes=${positive.size} negative bytes=${negative.size}")

        val decision = WakeWordDecision(windowSize = 5, threshold = 0.97f)
        WakeWordEngine(instrumentation.targetContext.assets, decision).use { engine ->
            var positiveMax = 0f
            var fired = false
            repeat(6) {
                var offset = 0
                while (offset < positive.size) {
                    val length = minOf(800, positive.size - offset)
                    if (engine.processPcm(positive, offset, length) != null) fired = true
                    positiveMax = maxOf(positiveMax, engine.lastScore)
                    offset += length
                }
                engine.reset()
            }

            var negativeMax = 0f
            var negativeFired = false
            var offset = 0
            while (offset < negative.size) {
                val length = minOf(800, negative.size - offset)
                if (engine.processPcm(negative, offset, length) != null) negativeFired = true
                negativeMax = maxOf(negativeMax, engine.lastScore)
                offset += length
            }

            Log.i(
                WakeWordService.TAG,
                "positiveMax=$positiveMax fired=$fired negativeMax=$negativeMax " +
                    "negativeFired=$negativeFired",
            )
            assertTrue("positive sample did not fire", fired)
            assertFalse("negative sample fired", negativeFired)
            assertTrue(
                "positive max ($positiveMax) should exceed negative max ($negativeMax)",
                positiveMax > negativeMax,
            )
        }
    }

    private fun hasAsset(name: String): Boolean =
        runCatching { instrumentation.context.assets.open(name).close() }.isSuccess

    private fun loadWav(name: String): ByteArray {
        val bytes = instrumentation.context.assets.open(name).use { it.readBytes() }
        var offset = 12
        while (offset + 8 <= bytes.size) {
            val id = String(bytes, offset, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(bytes, offset + 4, 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .int
            if (id == "data") {
                return bytes.copyOfRange(offset + 8, minOf(offset + 8 + size, bytes.size))
            }
            offset += 8 + size + (size and 1)
        }
        error("no data chunk in $name")
    }
}
