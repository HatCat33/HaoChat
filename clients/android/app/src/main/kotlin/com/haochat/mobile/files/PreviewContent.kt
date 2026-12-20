package com.haochat.mobile.files

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Accessed on the UI dispatcher. Never clear a buffer while a renderer still reads it. */
internal class PreviewContent {
    private var bytes: ByteArray? = null
    private var closed = false
    private var inUse = false

    suspend fun <T> read(
        load: suspend () -> ByteArray,
        current: () -> Boolean,
        render: suspend (ByteArray) -> T,
    ): T? {
        if (closed || !current()) return null
        check(!inUse)
        inUse = true
        try {
            val data = bytes ?: load().also { bytes = it }
            currentCoroutineContext().ensureActive()
            if (closed || !current()) return null
            val result = render(data)
            currentCoroutineContext().ensureActive()
            return result.takeIf { !closed && current() }
        } finally {
            inUse = false
            if (closed || !current()) close()
        }
    }

    fun close() {
        closed = true
        if (!inUse) {
            bytes?.fill(0)
            bytes = null
        }
    }
}
