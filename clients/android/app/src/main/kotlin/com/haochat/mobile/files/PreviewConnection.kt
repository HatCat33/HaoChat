package com.haochat.mobile.files

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class RenderedPage(val bitmap: Bitmap, val pages: Int)

private val rendererLock = Mutex()

internal suspend fun renderPdfPage(context: Context, bytes: ByteArray, index: Int): RenderedPage =
    rendererLock.withLock {
        require(bytes.size.toLong() in 1..PREVIEW_LIMIT && index in 0 until MAX_RENDER_PAGES)
        val connected = CompletableDeferred<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                connected.complete(service)
            }
            override fun onServiceDisconnected(name: ComponentName) {
                connected.completeExceptionally(IllegalStateException())
            }
            override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
            override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
        }
        val intent = Intent(context, PreviewRendererService::class.java)
        check(context.bindService(intent, connection, Context.BIND_AUTO_CREATE))
        try {
            val binder = withTimeout(8000) { connected.await() }
            withContext(Dispatchers.IO) { renderThroughPipe(context, binder, bytes, index) }
        } finally {
            context.unbindService(connection)
        }
    }

private suspend fun renderThroughPipe(context: Context, binder: IBinder, bytes: ByteArray, index: Int): RenderedPage {
    // Open the read handle first, unlink the empty file, then write through the other descriptor.
    val temp = File.createTempFile("page-", ".bin", context.noBackupFilesDir)
    try {
        ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { source ->
            temp.outputStream().use {
                check(temp.delete())
                it.write(bytes)
            }
            val pipe = ParcelFileDescriptor.createPipe()
            pipe[0].use { sink ->
                pipe[1].use { writer ->
                    val request = Message.obtain().apply {
                        arg1 = index
                        data.putParcelable("input", source)
                        data.putParcelable("output", writer)
                    }
                    Messenger(binder).send(request)
                }
                return readPixels(sink, index)
            }
        }
    } finally {
        if (temp.exists()) temp.delete()
    }
}

private suspend fun readPixels(sink: ParcelFileDescriptor, index: Int): RenderedPage {
    val deadline = SystemClock.elapsedRealtime() + 15000
    val poll = StructPollfd().apply { fd = sink.fileDescriptor; events = OsConstants.POLLIN.toShort() }
    suspend fun readFully(buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            currentCoroutineContext().ensureActive()
            check(SystemClock.elapsedRealtime() < deadline)
            if (Os.poll(arrayOf(poll), 200) == 0) continue
            val n = Os.read(sink.fileDescriptor, buffer, offset, buffer.size - offset)
            check(n > 0)
            offset += n
        }
    }
    val header = ByteArray(12)
    readFully(header)
    val values = ByteBuffer.wrap(header)
    val pages = values.int
    val width = values.int
    val height = values.int
    require(validPreviewPage(index, pages) && width in 1..MAX_RENDER_EDGE && height in 1..MAX_RENDER_EDGE)
    val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val row = ByteArray(width * 4)
    val source = ByteBuffer.wrap(row).asIntBuffer()
    val colors = IntArray(width)
    for (y in 0 until height) {
        readFully(row)
        source.position(0)
        source.get(colors)
        bitmap.setPixels(colors, 0, width, 0, y, width, 1)
    }
    return RenderedPage(bitmap, pages)
}
