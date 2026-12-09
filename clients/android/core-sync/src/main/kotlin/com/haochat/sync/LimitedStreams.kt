package com.haochat.sync

import java.io.InputStream
import java.io.OutputStream

class StreamLimitExceededException(val maximumBytes: Long) : Exception("stream exceeds $maximumBytes bytes")

/** Copies untrusted content without allowing an unbounded response or document to exhaust memory/storage. */
fun copyLimited(input: InputStream, output: OutputStream, maximumBytes: Long): Long {
    require(maximumBytes > 0) { "maximumBytes must be positive" }
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        if (total > maximumBytes) throw StreamLimitExceededException(maximumBytes)
        output.write(buffer, 0, count)
    }
    return total
}
