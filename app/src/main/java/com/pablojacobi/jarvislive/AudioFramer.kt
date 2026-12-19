package com.pablojacobi.jarvislive

/**
 * Splits a stream of 16-bit little-endian mono PCM bytes into the fixed
 * 10 ms (160 sample, 320 byte) chunks the microWakeWord frontend expects.
 *
 * Not thread safe; use one instance per audio thread.
 */
class AudioFramer {
    private val pending = ByteArray(CHUNK_BYTES)
    private var pendingBytes = 0

    /** Returns the number of complete chunks written to [out], which must hold at least 320 bytes. */
    fun append(data: ByteArray, offset: Int, length: Int, out: ByteArray): Int {
        var chunks = 0
        var read = offset
        val end = offset + length
        while (read < end) {
            val copy = minOf(CHUNK_BYTES - pendingBytes, end - read)
            System.arraycopy(data, read, pending, pendingBytes, copy)
            pendingBytes += copy
            read += copy
            if (pendingBytes == CHUNK_BYTES) {
                System.arraycopy(pending, 0, out, chunks * CHUNK_BYTES, CHUNK_BYTES)
                chunks++
                pendingBytes = 0
            }
        }
        return chunks
    }

    fun reset() {
        pendingBytes = 0
    }

    companion object {
        const val SAMPLE_RATE = 16000
        const val SAMPLES_PER_CHUNK = 160
        const val CHUNK_BYTES = SAMPLES_PER_CHUNK * 2
    }
}
