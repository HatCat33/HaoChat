package com.haochat.mobile

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceConversationLifecycleTest {
    private val directChat = SelectedChat("direct-1", "同事", false, "")

    @Test
    fun `switching target or conversation type resets active voice composition`() {
        assertTrue(conversationSwitchRequiresVoiceReset(directChat, "direct-2", false))
        assertTrue(conversationSwitchRequiresVoiceReset(directChat, "direct-1", true))
    }

    @Test
    fun `opening the same conversation or the first conversation preserves normal entry`() {
        assertFalse(conversationSwitchRequiresVoiceReset(directChat, "direct-1", false))
        assertFalse(conversationSwitchRequiresVoiceReset(null, "direct-1", false))
    }
}
