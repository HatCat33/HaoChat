package com.haochat.mobile.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.haochat.mobile.files.*
import com.haochat.mobile.model.SecureFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext

@Composable
internal fun ControlledPreview(
    file: SecureFile,
    current: () -> Boolean,
    load: suspend () -> ByteArray,
    back: () -> Unit,
) {
    BackHandler(onBack = back)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val context = LocalContext.current.applicationContext
    var retry by remember(file) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        HaoChatDetailTopBar(file.displayName, back, subtitle = "应用内预览 · v${file.currentVersion}") {}
        if (!lifecycle.isAtLeast(Lifecycle.State.RESUMED) || !current() || !file.canPreviewInternally()) return@Column
        key(file, retry, current) {
            var page by remember { mutableIntStateOf(0) }
            var pages by remember { mutableIntStateOf(0) }
            val content = remember { PreviewContent() }
            var jump by remember { mutableStateOf(false) }
            var lastPage by remember { mutableIntStateOf(0) }
            DisposableEffect(content) { onDispose { content.close() } }
            if (jump) PageJump(pages, { jump = false }) { page = it; jump = false }
            var rendered by remember(page) { mutableStateOf<RenderedPage?>(null) }
            var failed by remember(page) { mutableStateOf(false) }
            var zoom by remember(page) { mutableIntStateOf(1) }
            LaunchedEffect(page) {
                if (!current()) return@LaunchedEffect
                try {
                    val image = content.read(load, current) { bytes ->
                        if (previewType(file.mediaType) == PDF) renderPdfPage(context, bytes, page)
                        else withContext(Dispatchers.Default) { decodeImagePage(bytes) }
                    } ?: return@LaunchedEffect
                    if (current()) {
                        pages = image.pages
                        lastPage = page
                        rendered = image
                    } else image.bitmap.recycle()
                } catch (_: TimeoutCancellationException) {
                    failed = true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (current()) failed = true
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val image = rendered
                when {
                    failed -> Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                        Text("无法预览，请核对文件格式、大小、权限和网络。加密或损坏的 PDF 无法打开。")
                        if (page != lastPage) TextButton({ page = lastPage }) { Text("返回第 ${lastPage + 1} 页") }
                        TextButton({ retry++ }) { Text("重新读取") }
                    }
                    image == null -> CircularProgressIndicator()
                    else -> {
                        val width = maxWidth * zoom
                        val height = maxHeight * zoom
                        val horizontal = remember(page, zoom) { androidx.compose.foundation.ScrollState(0) }
                        val vertical = remember(page, zoom) { androidx.compose.foundation.ScrollState(0) }
                        Box(Modifier.fillMaxSize().horizontalScroll(horizontal).verticalScroll(vertical)) {
                            Image(image.bitmap.asImageBitmap(), "预览第 ${page + 1} 页",
                                Modifier.size(width, height), contentScale = ContentScale.Fit)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (pages > 1) {
                    TextButton({ page-- }, enabled = page > 0 && rendered != null) { Text("上一页") }
                    TextButton({ jump = true }, enabled = rendered != null) { Text("${page + 1} / $pages · 跳转") }
                    TextButton({ page++ }, enabled = page + 1 < pages && rendered != null) { Text("下一页") }
                }
                IconButton({ zoom-- }, enabled = zoom > 1) { Icon(Icons.Default.ZoomOut, "缩小") }
                Text("${zoom * 100}%")
                IconButton({ zoom++ }, enabled = zoom < 4 && rendered != null) { Icon(Icons.Default.ZoomIn, "放大") }
                TextButton({ zoom = 1 }, enabled = zoom > 1) { Text("适应屏幕") }
            }
        }
    }
}

private fun decodeImagePage(bytes: ByteArray): RenderedPage {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val sample = requireNotNull(thumbnailSample(bounds.outWidth, bounds.outHeight))
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return RenderedPage(requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)), 1)
}

@Composable
private fun PageJump(pages: Int, dismiss: () -> Unit, go: (Int) -> Unit) {
    var input by remember { mutableStateOf("") }
    val index = previewPageIndex(input, pages)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("跳转到指定页") },
        text = {
            OutlinedTextField(input, { input = it.take(16) }, singleLine = true,
                label = { Text("页码（1 至 $pages）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = input.isNotEmpty() && index == null)
        },
        confirmButton = { TextButton({ index?.let(go) }, enabled = index != null) { Text("跳转") } },
        dismissButton = { TextButton(dismiss) { Text("取消") } },
    )
}
