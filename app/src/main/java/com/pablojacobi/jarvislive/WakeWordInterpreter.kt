package com.pablojacobi.jarvislive

import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer

/** Tensor element type as far as [WakeWordModel] cares. */
enum class WakeWordTensorType { INT8, UINT8, OTHER }

/**
 * The small part of a TFLite interpreter that [WakeWordModel] uses. Keeping it
 * behind an interface lets the stride, quantization and sample accounting be
 * tested on the JVM without loading LiteRT.
 */
interface WakeWordInterpreter : AutoCloseable {
    fun allocateTensors()
    fun inputShape(): IntArray
    fun inputType(): WakeWordTensorType
    fun inputScale(): Float
    fun inputZeroPoint(): Int
    fun outputShape(): IntArray
    fun outputType(): WakeWordTensorType
    fun outputScale(): Float
    fun outputZeroPoint(): Int
    fun run(input: ByteBuffer, output: Array<ByteArray>)
    fun resetVariableTensors()
    override fun close()
}

/** Production adapter over a LiteRT [Interpreter]. */
class TensorFlowLiteInterpreter(modelBytes: ByteBuffer) : WakeWordInterpreter {
    private val interpreter = Interpreter(modelBytes)

    override fun allocateTensors() = interpreter.allocateTensors()

    override fun inputShape(): IntArray = interpreter.getInputTensor(0).shape()

    override fun inputType(): WakeWordTensorType = interpreter.getInputTensor(0).dataType().toType()

    override fun inputScale(): Float = interpreter.getInputTensor(0).quantizationParams().scale

    override fun inputZeroPoint(): Int = interpreter.getInputTensor(0).quantizationParams().zeroPoint

    override fun outputShape(): IntArray = interpreter.getOutputTensor(0).shape()

    override fun outputType(): WakeWordTensorType = interpreter.getOutputTensor(0).dataType().toType()

    override fun outputScale(): Float = interpreter.getOutputTensor(0).quantizationParams().scale

    override fun outputZeroPoint(): Int = interpreter.getOutputTensor(0).quantizationParams().zeroPoint

    override fun run(input: ByteBuffer, output: Array<ByteArray>) = interpreter.run(input, output)

    override fun resetVariableTensors() = interpreter.resetVariableTensors()

    override fun close() = interpreter.close()

    private fun DataType.toType(): WakeWordTensorType = when (this) {
        DataType.INT8 -> WakeWordTensorType.INT8
        DataType.UINT8 -> WakeWordTensorType.UINT8
        else -> WakeWordTensorType.OTHER
    }
}
