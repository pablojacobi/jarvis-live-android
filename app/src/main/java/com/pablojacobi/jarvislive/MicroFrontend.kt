package com.pablojacobi.jarvislive

import java.nio.ByteBuffer

class ProcessOutput(
    @JvmField val features: FloatArray,
    @JvmField val samplesRead: Int,
)

/**
 * Kotlin side of the JNI audio frontend (TensorFlow Lite Micro microfrontend):
 * 16 kHz mono PCM16 in, 40-element features out every 10 ms.
 */
class MicroFrontend : AutoCloseable {
    private external fun newNativeFrontend(): Long
    private external fun deleteNativeFrontend(nativeFrontend: Long)
    private external fun resetNativeFrontend(nativeFrontend: Long)
    private external fun processSamples(nativeFrontend: Long, audio: ByteBuffer): ProcessOutput

    private var nativeFrontend = newNativeFrontend()

    fun process(audio: ByteBuffer): ProcessOutput = processSamples(nativeFrontend, audio)

    fun reset() {
        if (nativeFrontend != 0L) resetNativeFrontend(nativeFrontend)
    }

    private fun release() {
        if (nativeFrontend != 0L) {
            deleteNativeFrontend(nativeFrontend)
            nativeFrontend = 0L
        }
    }

    override fun close() = release()

    companion object {
        external fun initJni(processOutputClass: Class<ProcessOutput>)

        init {
            System.loadLibrary("jarvisfeatures")
            initJni(ProcessOutput::class.java)
        }

        const val FEATURE_SIZE = 40
        const val FEATURE_STEP_MS = 10
    }
}
