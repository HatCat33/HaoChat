package com.haochat.mobile.ui

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MediaTransferPresentationTest {
    @Test
    fun `pending media identifies images without trusting file name`() {
        assertTrue(PendingMedia("photo.bin", "image/jpeg", byteArrayOf(1)).image)
        assertEquals(false, PendingMedia("photo.jpg", "application/octet-stream", byteArrayOf(1)).image)
    }

    @Test
    fun `captured image is bounded and empty captures are rejected`() {
        val image = File.createTempFile("haochat-camera", ".jpg")
        try {
            image.writeBytes(byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 1, 2, 3))
            val pending = readCapturedImage(image)
            assertEquals("image/jpeg", pending.type)
            assertEquals(image.name, pending.name)
            assertEquals(6, pending.bytes.size)
        } finally {
            image.delete()
        }

        val empty = File.createTempFile("haochat-camera-empty", ".jpg")
        try {
            assertFailsWith<IllegalArgumentException> { readCapturedImage(empty) }
        } finally {
            empty.delete()
        }
    }

    @Test
    fun `upload reader rejects empty data`() {
        assertFailsWith<IllegalArgumentException> { readLimited(ByteArrayInputStream(ByteArray(0))) }
    }
}
