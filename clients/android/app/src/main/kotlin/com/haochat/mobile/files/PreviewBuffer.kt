package com.haochat.mobile.files

import java.io.OutputStream

/** A successful read transfers ownership without duplicating the document in memory. */
internal class PreviewBuffer(expected: Long) : OutputStream() {
    init { require(expected in 1..PREVIEW_LIMIT) }

    private var storage: ByteArray? = ByteArray(expected.toInt())
    private var count = 0

    override fun write(value: Int) {
        val target = checkNotNull(storage)
        require(count < target.size)
        target[count++] = value.toByte()
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        val target = checkNotNull(storage)
        require(offset >= 0 && length >= 0 && offset <= bytes.size - length)
        require(length <= target.size - count)
        bytes.copyInto(target, count, offset, offset + length)
        count += length
    }

    fun take(): ByteArray {
        val target = checkNotNull(storage)
        check(count == target.size)
        storage = null
        return target
    }

    override fun close() {
        storage?.fill(0)
        storage = null
    }
}

internal fun previewPageIndex(text: String, pages: Int): Int? {
    val input = text.trim()
    if (input.length !in 1..5 || input.any { it !in '0'..'9' }) return null
    return (input.toInt() - 1).takeIf { validPreviewPage(it, pages) }
}
