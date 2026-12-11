package com.haochat.mobile.ui

import com.haochat.mobile.HomeSection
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
    fun `home navigation exposes the four approved work areas in stable order`() {
        assertEquals(
            listOf(HomeSection.MESSAGES, HomeSection.WORKBENCH, HomeSection.DIRECTORY, HomeSection.PROFILE),
            homeNavigationDestinations.map { it.section },
        )
        assertEquals(listOf("消息", "工作台", "通讯录", "我的"), homeNavigationDestinations.map { it.label })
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
        assertEquals(274, messageBubbleMaxWidth(360, groupMessageWithAvatar = true))
        assertEquals(312, messageBubbleMaxWidth(360, groupMessageWithAvatar = false))
        assertEquals(420, messageBubbleMaxWidth(840, groupMessageWithAvatar = true))
    }
}
