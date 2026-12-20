package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import org.junit.Test
import kotlin.test.assertEquals

class VoiceMessagePresentationTest {
    @Test fun loadingAndMeasuredPlaybackHaveDistinctActions() {
        val pending = voiceMessagePresentation(voice(), false, false, loading = true)
        assertEquals("取消加载", pending.actionLabel)
        assertEquals("未听", pending.statusLabel)
        val playing = voiceMessagePresentation(voice(true), false, true,
            position = com.haochat.mobile.media.PlaybackPosition(2300, 7000))
        assertEquals("2秒 / 7秒", playing.durationLabel)
    }

    private fun voice(heard: Boolean = false) = ChatMessage(
        id = "m1", conversationId = "c1", senderUserId = "u2", sequence = 1,
        content = "", messageType = "VOICE", createdAt = "2026-12-13T00:00:00Z",
        recalledAt = null, fileId = "f1", voiceDurationSeconds = 7, heardByMe = heard,
    )

    @Test
    fun `incoming unheard voice exposes status and playback action`() {
        val result = voiceMessagePresentation(voice(), mine = false, playing = false)
        assertEquals("7秒", result.durationLabel)
        assertEquals("未听", result.statusLabel)
        assertEquals("收到的语音，7秒，未听，播放语音", result.contentDescription)
    }

    @Test
    fun `sender never shows unheard and playing action is exclusive`() {
        val result = voiceMessagePresentation(voice(), mine = true, playing = true)
        assertEquals(null, result.statusLabel)
        assertEquals("停止播放", result.actionLabel)
    }

    @Test
    fun `permission denial distinguishes recoverable and permanent`() {
        assertEquals("需要麦克风权限才能录制语音", voicePermissionFeedback(false, true))
        assertEquals("麦克风权限已被永久拒绝，请在系统设置中允许后重试",
            voicePermissionFeedback(false, false))
    }
}
