package com.haochat.mobile.ui

import android.graphics.BitmapFactory
import com.haochat.mobile.model.SecureFile
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun SecureFile?.allowsChatThumbnail() = this != null && previewSupported &&
    mediaType.startsWith("image/") && "PREVIEW" in permissions

internal fun thumbnailSample(width: Int, height: Int): Int? {
    if (width <= 0 || height <= 0 || width.toLong() * height > 100_000_000L) return null
    var sample = 1
    while (maxOf(width, height) > 1024 * sample) sample *= 2
    return sample
}

internal fun cacheChatPreview(cache: MutableMap<String, ByteArray>, id: String, bytes: ByteArray) {
    if (bytes.isEmpty() || bytes.size > MAX_UPLOAD_BYTES) return
    cache.remove(id)
    while (cache.isNotEmpty() && (cache.size >= 6 || cache.values.sumOf { it.size.toLong() } + bytes.size > 16_000_000L)) {
        cache.remove(cache.keys.first())
    }
    cache[id] = bytes
}

private fun decodeChatThumbnail(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val sample = thumbnailSample(bounds.outWidth, bounds.outHeight) ?: return null
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

@Composable
internal fun ChatThumbnail(bytes: ByteArray, description: String, fit: Boolean = false) {
    key(bytes) {
        val result by produceState<Result<ImageBitmap?>?>(null, bytes) {
            value = withContext(Dispatchers.Default) {
                try { Result.success(decodeChatThumbnail(bytes)) }
                catch (e: RuntimeException) { Result.failure(e) }
            }
        }
        val bitmap = result?.getOrNull()
        when {
            result == null -> CircularProgressIndicator(Modifier.size(24.dp))
            bitmap == null -> Icon(Icons.Default.BrokenImage, "图片预览不可用", Modifier.size(52.dp))
            else -> Image(bitmap, description, Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 220.dp),
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
        }
    }
}
