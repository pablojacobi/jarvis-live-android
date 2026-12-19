package com.pablojacobi.jarvislive

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Runs a microWakeWord streaming model (TFLite, int8 features in, uint8
 * probability out) and feeds the probability through [WakeWordDecision].
 */
class WakeWordModel(
    private val interpreter: WakeWordInterpreter,
    private val decision: WakeWordDecision,
) : AutoCloseable {
    constructor(modelBytes: ByteBuffer, decision: WakeWordDecision) :
        this(TensorFlowLiteInterpreter(modelBytes), decision)

    private val inputBuffer: ByteBuffer
    private val output = Array(1) { ByteArray(1) }
    private val inputScale: Float
    private val inputZeroPoint: Int
    private val outputScale: Float
    private val outputZeroPoint: Int
    private var enabled = true

    /** Number of feature frames the model consumes per inference (its stride). */
    val stride: Int

    /**
     * Audio samples covered by one inference. The frontend emits one 10 ms
     * frame per chunk and the model consumes [stride] frames per run, so one
     * inference accounts for stride * 160 samples of real audio.
     */
    val samplesPerInference: Int

    /** Probability from the most recent inference, for diagnostics and tests. */
    var lastProbability: Float = 0f
        private set

    init {
        try {
            interpreter.allocateTensors()
            val inputTensor = TensorShape(
                interpreter.inputType(),
                interpreter.inputShape(),
            )
            require(inputTensor.type == WakeWordTensorType.INT8) {
                "model input must be int8, was ${inputTensor.type}"
            }
            require(
                inputTensor.shape.size == 3 &&
                    inputTensor.shape[0] == 1 &&
                    inputTensor.shape[1] > 0 &&
                    inputTensor.shape[2] == MicroFrontend.FEATURE_SIZE,
            ) {
                "unexpected model input shape ${inputTensor.shape.contentToString()}"
            }
            stride = inputTensor.shape[1]
            samplesPerInference = stride * AudioFramer.SAMPLES_PER_CHUNK
            inputBuffer = ByteBuffer.allocateDirect(
                inputTensor.shape[0] * inputTensor.shape[1] * inputTensor.shape[2],
            ).order(ByteOrder.nativeOrder())
            inputScale = interpreter.inputScale()
            inputZeroPoint = interpreter.inputZeroPoint()
            require(inputScale > 0f) {
                "model input scale must be positive, was $inputScale"
            }

            val outputShape = interpreter.outputShape()
            require(interpreter.outputType() == WakeWordTensorType.UINT8) {
                "model output must be uint8, was ${interpreter.outputType()}"
            }
            require(outputShape.size == 2 && outputShape[0] == 1 && outputShape[1] == 1) {
                "unexpected model output shape ${outputShape.contentToString()}"
            }
            outputScale = interpreter.outputScale()
            outputZeroPoint = interpreter.outputZeroPoint()
        } catch (t: Throwable) {
            runCatching { interpreter.close() }
            throw t
        }
    }

    /** Returns a detection average when the wake word fires, otherwise null. */
    fun accept(features: FloatArray, samples: Int = samplesPerInference): Float? {
        if (!enabled) return null
        require(features.size == MicroFrontend.FEATURE_SIZE) {
            "expected ${MicroFrontend.FEATURE_SIZE} features, got ${features.size}"
        }
        for (value in features) {
            val quantized = (value / inputScale + inputZeroPoint).roundToInt()
                .coerceIn(-128, 127)
            inputBuffer.put(quantized.toByte())
        }
        if (inputBuffer.position() < inputBuffer.capacity()) return null

        inputBuffer.rewind()
        try {
            interpreter.run(inputBuffer, output)
        } catch (e: RuntimeException) {
            enabled = false
            throw e
        }
        inputBuffer.clear()
        val probability =
            ((output[0][0].toInt() and 0xFF) - outputZeroPoint) * outputScale
        lastProbability = probability
        return decision.accept(probability, samples)
    }

    fun reset() {
        inputBuffer.clear()
        interpreter.resetVariableTensors()
        decision.reset()
    }

    override fun close() = interpreter.close()

    private class TensorShape(val type: WakeWordTensorType, val shape: IntArray)
}
