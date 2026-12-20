package com.haochat.mobile.files

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import java.io.DataOutputStream

/** Private isolated process. Input is read-only and output contains only bounded raw pixels, never PDF bytes. */
class PreviewRendererService : Service() {
    private val thread = HandlerThread("pdf-page")
    private lateinit var endpoint: Messenger

    override fun onCreate() {
        super.onCreate()
        thread.start()
        endpoint = Messenger(Handler(thread.looper) { message ->
            try {
                render(message)
            } catch (_: Exception) {
                // Closing the pipe signals a failed render. Never log document contents or provider errors.
            }
            true
        })
    }

    override fun onBind(intent: Intent): IBinder = endpoint.binder

    override fun onDestroy() {
        thread.quitSafely()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun render(message: Message) {
        val output = message.data.getParcelable<ParcelFileDescriptor>("output") ?: return
        DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(output).buffered()).use { stream ->
            val input = message.data.getParcelable<ParcelFileDescriptor>("input") ?: return
            input.use {
                require(it.statSize in 1..PREVIEW_LIMIT)
                PdfRenderer(it).use { pdf ->
                    require(validPreviewPage(message.arg1, pdf.pageCount))
                    pdf.openPage(message.arg1).use { page ->
                        val size = requireNotNull(renderSize(page.width, page.height))
                        val image = createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                        try {
                            image.eraseColor(Color.WHITE)
                            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            stream.writeInt(pdf.pageCount)
                            stream.writeInt(size.width)
                            stream.writeInt(size.height)
                            val line = IntArray(size.width)
                            val bytes = java.nio.ByteBuffer.allocate(size.width * 4)
                            val pixels = bytes.asIntBuffer()
                            for (y in 0 until size.height) {
                                image.getPixels(line, 0, size.width, 0, y, size.width, 1)
                                pixels.position(0)
                                pixels.put(line)
                                stream.write(bytes.array())
                            }
                        } finally {
                            image.recycle()
                        }
                    }
                }
            }
        }
    }
}
