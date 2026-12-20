package com.haochat.mobile.files

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Test
import kotlin.test.*

class PreviewContentTest {
    @Test fun completeTransferIsHandedOffExactlyOnce() {
        val buffer = PreviewBuffer(4)
        buffer.write(1)
        buffer.write(byteArrayOf(9, 2, 3, 4, 9), 1, 3)
        val result = buffer.take()
        buffer.close()
        assertContentEquals(byteArrayOf(1, 2, 3, 4), result)
        assertFails { buffer.take() }
        assertFails { buffer.write(1) }
    }

    @Test fun truncatedOversizedAndInvalidRangesAreRejected() {
        for (length in listOf(0L, -1L, PREVIEW_LIMIT + 1L, Long.MAX_VALUE)) assertFails { PreviewBuffer(length) }
        PreviewBuffer(3).use {
            it.write(1)
            assertFails { it.take() }
            assertFails { it.write(ByteArray(3)) }
            assertFails { it.write(ByteArray(1), 1, Int.MAX_VALUE) }
            it.write(ByteArray(2))
            assertFails { it.write(1) }
        }
    }

    @Test fun maximumFileUsesOneFixedBuffer() {
        val source = ByteArray(10_000) { 42 }
        val output = PreviewBuffer(PREVIEW_LIMIT).use { buffer ->
            repeat(1000) { buffer.write(source) }
            buffer.take()
        }
        assertEquals(PREVIEW_LIMIT, output.size.toLong())
        assertTrue(output.all { it == 42.toByte() })
    }

    @Test fun afterDisposalNoNewLoadOrLateRender() = runBlocking {
        val content = PreviewContent()
        val data = byteArrayOf(1, 2)
        val value = content.read({ content.close(); data }, { true }) { 1 }
        assertNull(value)
        assertContentEquals(ByteArray(2), data)
        assertNull(content.read<Int>({ error("load") }, { true }) { 2 })
    }

    @Test fun disposalWaitsForReaderAndDropsResult() = runBlocking {
        val content = PreviewContent()
        val data = byteArrayOf(1, 2)
        val result = content.read({ data }, { true }) {
            content.close()
            assertEquals(1, it.first().toInt())
            42
        }
        assertNull(result)
        assertContentEquals(ByteArray(2), data)
    }

    @Test fun cancellationPropagatesAndOldContentIsClearedOnExit() {
        val content = PreviewContent()
        val data = byteArrayOf(3)
        assertFailsWith<CancellationException> {
            runBlocking { content.read<Int>({ data }, { true }) { throw CancellationException() } }
        }
        content.close()
        assertContentEquals(ByteArray(1), data)
    }

    @Test fun repeatedPageReadReusesOnlyCurrentContent() = runBlocking {
        val content = PreviewContent()
        var loads = 0
        val bytes = byteArrayOf(1)
        repeat(3) { assertEquals(1, content.read({ loads++; bytes }, { true }) { it.first().toInt() }) }
        assertEquals(1, loads)
        var valid = true
        assertNull(content.read({ bytes }, { valid }) { valid = false; 4 })
        assertContentEquals(ByteArray(1), bytes)
    }

    @Test fun pageInputMapsToBoundedIndices() {
        assertEquals(0, previewPageIndex(" 1 ", 10000))
        assertEquals(9999, previewPageIndex("10000", 10000))
        for (text in listOf("", "+1", "-1", "0", "1.0", "000001", "23", "页")) {
            assertNull(previewPageIndex(text, 22))
        }
        assertNull(previewPageIndex("1", 10001))
    }
}
