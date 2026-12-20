package com.haochat.mobile.ui

import org.junit.Test
import kotlin.test.*

class ChatThumbnailTest {
    @Test fun previewRequiresExplicitPermissionAndSupportedImage() {
        val file = com.haochat.mobile.model.SecureFile("id", "name", "image/png", 8, true, setOf("PREVIEW"))
        assertTrue(file.allowsChatThumbnail())
        assertFalse(file.copy(previewSupported = false).allowsChatThumbnail())
        assertFalse(file.copy(permissions = setOf("DOWNLOAD")).allowsChatThumbnail())
        assertFalse(file.copy(mediaType = "application/pdf").allowsChatThumbnail())
        assertFalse(null.allowsChatThumbnail())
    }

    @Test fun sampleRejectsInvalidDimensionsAndBoundsLongSide() {
        assertNull(thumbnailSample(-1, 1))
        assertNull(thumbnailSample(Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(1, thumbnailSample(1024, 400))
        assertEquals(8, thumbnailSample(5120, 4096))
        assertEquals(4, thumbnailSample(12, 2049))
    }

    @Test fun previewCacheRetainsAtMostSixAndCapsTotalBytes() {
        val cache = linkedMapOf<String, ByteArray>()
        repeat(10) { cacheChatPreview(cache, "$it", byteArrayOf(1)) }
        assertEquals(6, cache.size)
        val data = ByteArray(8_100_000)
        cacheChatPreview(cache, "first", data)
        cacheChatPreview(cache, "second", data)
        assertEquals(setOf("second"), cache.keys)
    }

    @Test fun selectionRequiresSupportedMediaType() {
        assertTrue(supportedSelection(true, "image/jpeg"))
        assertFalse(supportedSelection(true, "application/pdf"))
        assertTrue(supportedSelection(false, "application/pdf"))
        assertFalse(supportedSelection(false, "image/jpeg"))
    }
}
