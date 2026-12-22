package com.radioaz.app

import java.util.ArrayDeque

class StreamRingBuffer(
    private val maxBytes: Int = 600 * 1024
) {
    private val lock = Any()
    private val chunks = ArrayDeque<ByteArray>()
    private var totalBytes = 0

    fun write(data: ByteArray, offset: Int = 0, length: Int = data.size) {
        if (length <= 0 || offset < 0 || offset + length > data.size) return
        val copy = data.copyOfRange(offset, offset + length)

        synchronized(lock) {
            if (copy.size >= maxBytes) {
                chunks.clear()
                totalBytes = 0
                chunks.add(copy.copyOfRange(copy.size - maxBytes, copy.size))
                totalBytes = maxBytes
                return
            }

            chunks.addLast(copy)
            totalBytes += copy.size

            while (totalBytes > maxBytes && chunks.isNotEmpty()) {
                val head = chunks.removeFirst()
                totalBytes -= head.size
            }
        }
    }

    fun snapshot(): ByteArray {
        synchronized(lock) {
            if (totalBytes == 0) return ByteArray(0)
            val result = ByteArray(totalBytes)
            var pos = 0
            for (chunk in chunks) {
                System.arraycopy(chunk, 0, result, pos, chunk.size)
                pos += chunk.size
            }
            return result
        }
    }

    fun clear() {
        synchronized(lock) {
            chunks.clear()
            totalBytes = 0
        }
    }
}
