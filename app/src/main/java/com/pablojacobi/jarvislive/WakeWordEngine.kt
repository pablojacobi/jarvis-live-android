package com.pablojacobi.jarvislive

import android.content.res.AssetManager
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Wires PCM framing, the native audio frontend and the wake-word model together. */
class WakeWordEngine(
    assetManager: AssetManager,
    private val decision: WakeWordDecision,
) : Closeable {
    private val framer = AudioFramer()
    private val frontend: MicroFrontend
    private val model: WakeWordModel
    private val chunkScratch = ByteArray(AudioFramer.CHUNK_BYTES * SCRATCH_CHUNKS)
    private val chunkBuffer = ByteBuffer.allocateDirect(AudioFramer.CHUNK_BYTES)
        .order(ByteOrder.nativeOrder())

    /** Probability of the most recent model inference. */
    val lastScore: Float get() = model.lastProbability

    init {
        val createdFrontend = MicroFrontend()
        val createdModel = try {
            val bytes = assetManager.open(MODEL_ASSET).use { it.readBytes() }
            val modelBuffer = ByteBuffer.allocateDirect(bytes.size)
                .order(ByteOrder.nativeOrder())
                .put(bytes)
                .apply { flip() }
            WakeWordModel(modelBuffer, decision)
        } catch (t: Throwable) {
            runCatching { createdFrontend.close() }
            throw t
        }
        frontend = createdFrontend
        model = createdModel
    }

    /**
     * Feeds mono 16-bit little-endian PCM at 16 kHz. Returns the detection
     * average in [0,1] on the call where the wake word fires, otherwise null.
     */
    fun processPcm(pcm: ByteArray, length: Int): Float? = processPcm(pcm, 0, length)

    fun processPcm(pcm: ByteArray, offset: Int, length: Int): Float? {
        require(offset >= 0) { "offset must not be negative: $offset" }
        require(length >= 0) { "length must not be negative: $length" }
        require(offset <= pcm.size - length) {
            "range [$offset, ${offset + length}) does not fit in ${pcm.size} bytes"
        }
        var detection: Float? = null
        var processed = 0
        // AudioFramer writes whole chunks into the fixed chunkScratch; slicing
        // the input bounds the number of chunks per append to SCRATCH_CHUNKS.
        while (processed < length) {
            val step = minOf(length - processed, MAX_APPEND_BYTES)
            val chunks = framer.append(pcm, offset + processed, step, chunkScratch)
            processed += step
            for (index in 0 until chunks) {
                chunkBuffer.clear()
                chunkBuffer.put(
                    chunkScratch,
                    index * AudioFramer.CHUNK_BYTES,
                    AudioFramer.CHUNK_BYTES,
                )
                chunkBuffer.rewind()
                val output = frontend.process(chunkBuffer)
                if (output.features.isEmpty()) continue
                val result = model.accept(output.features)
                if (result != null) detection = result
            }
        }
        return detection
    }

    fun reset() {
        framer.reset()
        frontend.reset()
        model.reset()
    }

    override fun close() {
        try {
            model.close()
        } finally {
            frontend.close()
        }
    }

    companion object {
        const val MODEL_ASSET = "wakewords/hey_jarvis.tflite"
        private const val SCRATCH_CHUNKS = 16

        /**
         * Largest single framer append that can emit at most [SCRATCH_CHUNKS]
         * chunks: a partial chunk of up to CHUNK_BYTES - 1 bytes may be pending.
         */
        private const val MAX_APPEND_BYTES =
            AudioFramer.CHUNK_BYTES * SCRATCH_CHUNKS - (AudioFramer.CHUNK_BYTES - 1)
    }
}
