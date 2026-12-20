package com.haochat.mobile.files

import com.haochat.mobile.model.SecureFile
import java.util.Locale
import kotlin.math.roundToInt

internal const val PREVIEW_LIMIT = 10_000_000L
internal const val MAX_RENDER_EDGE = 1800
internal const val MAX_RENDER_PAGES = 10000
internal const val PDF = "application/pdf"
private val supported = setOf(PDF, "image/png", "image/jpeg", "image/gif", "image/webp")

internal fun previewType(raw: String) = raw.substringBefore(';').trim().lowercase(Locale.ROOT)

internal fun SecureFile.canPreviewInternally() =
    "PREVIEW" in permissions && previewSupported && previewType(mediaType) in supported &&
        sizeBytes in 1..PREVIEW_LIMIT && !isNativeDocument()

internal fun SecureFile.matchesPreview(type: String, transferred: Long): Boolean =
    canPreviewInternally() && previewType(mediaType) == previewType(type) &&
        transferred == sizeBytes && transferred in 1..PREVIEW_LIMIT

internal data class RenderSize(val width: Int, val height: Int)

internal fun renderSize(width: Int, height: Int): RenderSize? {
    if (width !in 1..100000 || height !in 1..100000) return null
    val scale = MAX_RENDER_EDGE.toDouble() / maxOf(width, height)
    return RenderSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}

internal fun validPreviewPage(index: Int, pages: Int) = pages in 1..MAX_RENDER_PAGES && index in 0 until pages
