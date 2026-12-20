package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.SecureFile
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** One explicit selection owns its upload and message key until dismissal. No saved-state persistence. */
internal class ChatMediaRequest(
    owner: MainUiState,
    val name: String,
    val type: String,
    val bytes: ByteArray,
) {
    val clientId: String = UUID.randomUUID().toString()
    val target = requireNotNull(owner.selectedChat).let { ChatKey(it.id, it.group) }
    private val account = requireNotNull(owner.session)
    private val visit = owner.timelineVisit
    var uploaded: SecureFile? = null
        private set
    var complete = false
        private set

    fun current(state: MainUiState) = state.session === account && state.timelineVisit == visit &&
        target.matches(state) && state.selectedChat?.peerBlocked == false

    suspend fun obtain(upload: suspend (String, String, ByteArray) -> SecureFile): SecureFile =
        uploaded ?: upload(name, type, bytes).also { uploaded = it }

    fun finish() { complete = true }
}

internal class ChatMediaSender(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val upload: suspend (String, String, ByteArray) -> SecureFile,
    private val send: suspend (String, Boolean, String, String) -> ChatMessage,
    private val merge: (String, Boolean, List<ChatMessage>) -> Unit,
    private val failure: (Throwable) -> Unit,
) {
    fun submit(request: ChatMediaRequest, onSuccess: () -> Unit) {
        val account = state.value.session ?: return
        val key = request.target
        if (request.complete || !request.current(state.value) || state.value.mediaSending) return
        state.value = state.value.copy(mediaSending = true, error = null)
        scope.launch {
            try {
                if (!request.current(state.value)) return@launch
                val file = request.obtain(upload)
                if (!request.current(state.value)) return@launch
                val sent = send(key.id, key.group, file.id, request.clientId)
                if (!request.current(state.value)) return@launch
                check(sent.conversationId == key.id && sent.fileId == file.id) { "消息结果未确认，请刷新会话" }
                request.finish()
                state.value = state.value.copy(files = state.value.files + (file.id to file),
                    notice = if (request.type.startsWith("image/")) "图片已发送" else "文件已发送")
                merge(key.id, key.group, listOf(sent))
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request.current(state.value)) failure(e)
            } finally {
                if (state.value.session === account) state.value = state.value.copy(mediaSending = false)
            }
        }
    }
}
