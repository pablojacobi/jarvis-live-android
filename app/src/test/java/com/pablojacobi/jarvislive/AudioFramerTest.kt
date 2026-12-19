package com.pablojacobi.jarvislive

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFramerTest {
    private fun pcm(vararg samples: Int): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        for ((index, sample) in samples.withIndex()) {
            bytes[index * 2] = (sample and 0xFF).toByte()
            bytes[index * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    @Test
    fun `one hundred sixty samples make one chunk`() {
        val out = ByteArray(AudioFramer.CHUNK_BYTES * 2)
        val data = pcm(*IntArray(AudioFramer.SAMPLES_PER_CHUNK) { it })
        val chunks = AudioFramer().append(data, 0, data.size, out)
        assertEquals(1, chunks)
        assertArrayEquals(data, out.copyOfRange(0, AudioFramer.CHUNK_BYTES))
    }

    @Test
    fun `partial chunk is kept until completed`() {
        val framer = AudioFramer()
        val out = ByteArray(AudioFramer.CHUNK_BYTES * 2)
        val data = pcm(*IntArray(AudioFramer.SAMPLES_PER_CHUNK) { it })

        assertEquals(0, framer.append(data, 0, 100, out))
        assertEquals(1, framer.append(data, 100, 220, out))
        assertArrayEquals(data, out.copyOfRange(0, AudioFramer.CHUNK_BYTES))
        assertEquals(1, framer.append(data, 0, AudioFramer.CHUNK_BYTES, out))
    }

    @Test
    fun `multiple chunks are emitted in order`() {
        val out = ByteArray(AudioFramer.CHUNK_BYTES * 16)
        val first = pcm(*IntArray(AudioFramer.SAMPLES_PER_CHUNK) { 1 })
        val second = pcm(*IntArray(AudioFramer.SAMPLES_PER_CHUNK) { 2 })
        val joined = first + second + first
        val chunks = AudioFramer().append(joined, 0, joined.size, out)
        assertEquals(3, chunks)
        assertArrayEquals(first, out.copyOfRange(0, AudioFramer.CHUNK_BYTES))
        assertArrayEquals(second, out.copyOfRange(AudioFramer.CHUNK_BYTES, AudioFramer.CHUNK_BYTES * 2))
        assertArrayEquals(first, out.copyOfRange(AudioFramer.CHUNK_BYTES * 2, AudioFramer.CHUNK_BYTES * 3))
    }

    @Test
    fun `reset drops the partial remainder`() {
        val framer = AudioFramer()
        val out = ByteArray(AudioFramer.CHUNK_BYTES * 2)
        val data = pcm(*IntArray(AudioFramer.SAMPLES_PER_CHUNK) { 7 })
        framer.append(data, 0, 100, out)
        framer.reset()
        assertEquals(1, framer.append(data, 0, AudioFramer.CHUNK_BYTES, out))
    }

    @Test
    fun `framer passes little endian signed pcm16 bytes through unchanged`() {
        val samples = IntArray(AudioFramer.SAMPLES_PER_CHUNK)
        samples[0] = -1
        samples[1] = 2
        val data = pcm(*samples)
        val out = ByteArray(AudioFramer.CHUNK_BYTES)
        assertEquals(1, AudioFramer().append(data, 0, data.size, out))
        assertEquals(0xFF.toByte(), out[0])
        assertEquals(0xFF.toByte(), out[1])
        assertEquals(0x02.toByte(), out[2])
        assertEquals(0x00.toByte(), out[3])
        assertArrayEquals(data, out)
    }
}
