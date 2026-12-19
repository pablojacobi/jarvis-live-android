package com.pablojacobi.jarvislive

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class WakeWordModelTest {
    private class FakeInterpreter(
        private val stride: Int = 3,
        private val outputByte: Byte = 255.toByte(),
    ) : WakeWordInterpreter {
        var runs = 0
        var variableResets = 0
        val fedInputs = mutableListOf<ByteArray>()

        override fun allocateTensors() = Unit
        override fun inputShape() = intArrayOf(1, stride, MicroFrontend.FEATURE_SIZE)
        override fun inputType() = WakeWordTensorType.INT8
        override fun inputScale() = 26f / 255f
        override fun inputZeroPoint() = -128
        override fun outputShape() = intArrayOf(1, 1)
        override fun outputType() = WakeWordTensorType.UINT8
        override fun outputScale() = 1f / 256f
        override fun outputZeroPoint() = 0

        override fun run(input: ByteBuffer, output: Array<ByteArray>) {
            runs++
            val bytes = ByteArray(input.remaining())
            input.duplicate().get(bytes)
            fedInputs.add(bytes)
            output[0][0] = outputByte
        }

        override fun resetVariableTensors() {
            variableResets++
        }

        override fun close() = Unit
    }

    private fun features(value: Float = 0.5f) = FloatArray(MicroFrontend.FEATURE_SIZE) { value }

    @Test
    fun `stride and sample accounting come from the model input shape`() {
        val model = WakeWordModel(FakeInterpreter(), WakeWordDecision(windowSize = 1))
        assertEquals(3, model.stride)
        assertEquals(3 * AudioFramer.SAMPLES_PER_CHUNK, model.samplesPerInference)
        model.close()
    }

    @Test
    fun `one inference covers stride chunks so the refractory lasts two seconds of audio`() {
        val model = WakeWordModel(
            FakeInterpreter(stride = 3),
            WakeWordDecision(windowSize = 1, threshold = 0.9f),
        )
        var detections = 0
        // 100 inferences = 300 frames. The first fires on inference 1; with
        // correct 480-sample accounting the refractory is 67 inferences, so a
        // second detection lands well inside 100. With the old 160-sample
        // accounting the second would need 201 inferences and this fails.
        repeat(300) {
            if (model.accept(features(0.9f)) != null) detections++
        }
        assertEquals(2, detections)
    }

    @Test
    fun `output byte is dequantized to a probability`() {
        val model = WakeWordModel(
            FakeInterpreter(outputByte = 128.toByte()),
            WakeWordDecision(windowSize = 1, threshold = 0.9f),
        )
        repeat(3) { model.accept(features(0.0f)) }
        assertEquals(0.5f, model.lastProbability, 0.0001f)
    }

    @Test
    fun `features are quantized and clamped to the input quantization`() {
        val fake = FakeInterpreter(stride = 1)
        val model = WakeWordModel(fake, WakeWordDecision(windowSize = 1, threshold = 2f))
        model.accept(FloatArray(MicroFrontend.FEATURE_SIZE) { -1000f })
        model.accept(features(0.0f))
        model.accept(features(1000f))
        assertEquals((-128).toByte(), fake.fedInputs[0][0])
        assertEquals((-128).toByte(), fake.fedInputs[1][0])
        assertEquals(127.toByte(), fake.fedInputs[2][0])
        // 0.5 / (26/255) - 128 = -123.1, rounds to -123.
        model.accept(features(0.5f))
        assertEquals((-123).toByte(), fake.fedInputs[3][0])
        model.close()
    }

    @Test
    fun `reset clears the pending frame and the interpreter variable tensors`() {
        val fake = FakeInterpreter(stride = 3)
        val model = WakeWordModel(fake, WakeWordDecision(windowSize = 1, threshold = 0.9f))
        model.accept(features())
        model.reset()
        assertEquals(1, fake.variableResets)
        model.accept(features())
        model.accept(features())
        assertEquals(0, fake.runs)
        model.accept(features())
        assertEquals(1, fake.runs)
        model.close()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a non 40 feature frame is rejected`() {
        WakeWordModel(FakeInterpreter(), WakeWordDecision(windowSize = 1)).accept(FloatArray(39))
    }
}
