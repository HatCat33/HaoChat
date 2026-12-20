package com.haochat.mobile.ui

import org.junit.Test
import kotlin.test.assertEquals

class ChatUnavailableActionPresentationTest {
    @Test
    fun callPlaceholderUsesExplicitUnavailableSemanticsAndNotice() {
        assertEquals("通话暂不可用", unavailableChatActionContentDescription(ChatUnavailableAction.CALL))
        assertEquals("通话能力尚未启用", unavailableChatActionNotice(ChatUnavailableAction.CALL))
    }

    @Test
    fun voiceAndEmojiPlaceholdersRemainExplicitlyUnavailable() {
        assertEquals("语音能力尚未启用", unavailableChatActionNotice(ChatUnavailableAction.VOICE))
        assertEquals("表情面板正在完善", unavailableChatActionNotice(ChatUnavailableAction.EMOJI))
    }
}
