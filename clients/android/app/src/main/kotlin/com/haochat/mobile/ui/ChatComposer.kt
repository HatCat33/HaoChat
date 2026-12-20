package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

@Composable
internal fun ChatComposer(
    draft: String,
    replying: Boolean,
    important: Boolean,
    canSend: Boolean,
    canRecord: Boolean,
    canAttach: Boolean,
    onChange: (String) -> Unit,
    onRecord: () -> Unit,
    onSend: () -> Unit,
    onLimit: () -> Unit,
    tools: @Composable (close: () -> Unit) -> Unit,
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requester = remember { FocusRequester() }
    val stacked = splitComposerActions(currentContainerWidthDp(), LocalDensity.current.fontScale)
    var panel by remember { mutableStateOf(ComposerPanel.NONE) }
    var input by remember { mutableStateOf(TextFieldValue(draft, TextRange(draft.length))) }
    val value = if (input.text == draft) input else TextFieldValue(draft, TextRange(draft.length))
    SideEffect { if (input != value) input = value }
    fun toggle(next: ComposerPanel) {
        focus.clearFocus()
        panel = panel.togglePanel(next)
    }
    fun update(next: TextFieldValue) {
        if (next.text.length > CHAT_TEXT_LIMIT) return onLimit()
        input = next
        if (next.text != draft) onChange(next.text)
    }
    BackHandler(panel != ComposerPanel.NONE) { panel = ComposerPanel.NONE }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!stacked) RecordButton(canRecord) { toggle(ComposerPanel.NONE); onRecord() }
            OutlinedTextField(value, ::update,
                Modifier.weight(1f).focusRequester(requester).onFocusChanged { if (it.isFocused) panel = ComposerPanel.NONE },
                placeholder = { Text(if (replying) "输入回复" else "输入消息", maxLines = 1) },
                minLines = 1, maxLines = if (stacked) 3 else 4, shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                ),
                supportingText = if (shouldShowMessageDraftCounter(draft)) {
                    { Text(messageDraftCounter(draft)) }
                } else null)
            if (!stacked) ComposerActions(panel, important, canAttach, draft.isNotBlank(), canSend, ::toggle) {
                panel = ComposerPanel.NONE
                onSend()
            }
        }
        if (stacked) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RecordButton(canRecord) { toggle(ComposerPanel.NONE); onRecord() }
                ComposerActions(panel, important, canAttach, draft.isNotBlank(), canSend, ::toggle,
                    separateSend = true) {
                    panel = ComposerPanel.NONE
                    onSend()
                }
            }
        }
        when (panel) {
            ComposerPanel.NONE -> Unit
            ComposerPanel.TOOLS -> tools { panel = ComposerPanel.NONE }
            ComposerPanel.EMOJI -> ComposerEmojiPanel(
                canErase = value.selection.max > 0,
                onEmoji = { insertEmoji(value, it)?.let(::update) ?: onLimit() },
                onErase = { update(eraseAtSelection(value)) },
                onKeyboard = {
                    panel = ComposerPanel.NONE
                    requester.requestFocus()
                    keyboard?.show()
                },
            )
        }
        }
    }
    }
}

@Composable
private fun RecordButton(enabled: Boolean, onRecord: () -> Unit) {
    IconButton(onClick = onRecord, enabled = enabled) { Icon(Icons.Default.MicNone, "录制语音") }
}

@Composable
private fun RowScope.ComposerActions(
    panel: ComposerPanel, important: Boolean, canAttach: Boolean, hasDraft: Boolean, canSend: Boolean,
    toggle: (ComposerPanel) -> Unit, separateSend: Boolean = false, send: () -> Unit,
) {
    IconButton({ toggle(ComposerPanel.EMOJI) }) {
        if (panel == ComposerPanel.EMOJI) Icon(Icons.Default.Close, "收起表情")
        else Icon(Icons.Default.SentimentSatisfiedAlt, "插入表情")
    }
    IconButton({ toggle(ComposerPanel.TOOLS) }, enabled = canAttach || panel == ComposerPanel.TOOLS) {
        Icon(when {
            panel == ComposerPanel.TOOLS -> Icons.Default.Close
            hasDraft -> Icons.Default.MoreHoriz
            else -> Icons.Default.AddCircleOutline
        }, composerToolsAccessibilityLabel(panel == ComposerPanel.TOOLS, if (important) 1 else 0))
    }
    if (separateSend) Spacer(Modifier.weight(1f))
    if (hasDraft) FilledIconButton(onClick = send, enabled = canSend) {
        Icon(Icons.AutoMirrored.Filled.Send, "发送")
    }
}
