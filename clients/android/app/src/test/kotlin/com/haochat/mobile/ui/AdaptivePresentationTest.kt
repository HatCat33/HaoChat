package com.haochat.mobile.ui

import kotlin.test.assertEquals
import org.junit.Test

class AdaptivePresentationTest {
    @Test
    fun `interactive controls keep the material minimum touch target`() {
        assertEquals(48, minimumTouchTargetDp)
    }

    @Test
    fun `home navigation uses one mode for compact and wide windows`() {
        assertEquals(HomeNavigationMode.BOTTOM_BAR, homeNavigationMode(359))
        assertEquals(HomeNavigationMode.BOTTOM_BAR, homeNavigationMode(599))
        assertEquals(HomeNavigationMode.NAVIGATION_RAIL, homeNavigationMode(600))
        assertEquals(HomeNavigationMode.NAVIGATION_RAIL, homeNavigationMode(840))
    }

    @Test
    fun `compact conversation rows cap labels while wide rows retain all state`() {
        assertEquals(2, conversationVisibleTagLimit(360))
        assertEquals(Int.MAX_VALUE, conversationVisibleTagLimit(600))
    }

    @Test
    fun `large text increases primary action height without shrinking touch targets`() {
        assertEquals(56, minimumPrimaryActionHeight(1f))
        assertEquals(64, minimumPrimaryActionHeight(1.3f))
        assertEquals(72, minimumPrimaryActionHeight(2f))
    }

    @Test
    fun `message bubbles reserve group avatar space and cap wide reading lines`() {
        assertEquals(268, messageBubbleMaxWidth(360, groupMessageWithAvatar = true))
        assertEquals(304, messageBubbleMaxWidth(360, groupMessageWithAvatar = false))
        assertEquals(420, messageBubbleMaxWidth(840, groupMessageWithAvatar = true))
    }
}
