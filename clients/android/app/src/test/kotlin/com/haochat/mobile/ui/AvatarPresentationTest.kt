package com.haochat.mobile.ui

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvatarPresentationTest {
    @Test
    fun `avatar initials handle chinese latin mixed and empty names deterministically`() {
        assertEquals("小明", avatarInitials("王小明"))
        assertEquals("LX", avatarInitials("Li Xiao"))
        assertEquals("AD", avatarInitials("admin"))
        assertEquals("1组", avatarInitials("研发 1组"))
        assertEquals("?", avatarInitials("   "))
    }

    @Test
    fun `avatar palette mapping is stable and bounded without random state`() {
        val first = avatarPaletteIndex("项目成员")
        val second = avatarPaletteIndex("项目成员")
        assertEquals(first, second)
        assertTrue(first in 0 until 6)
        assertEquals(0, avatarPaletteIndex("任意名称", paletteSize = 0))
    }

    @Test
    fun `common names distribute across more than one palette entry`() {
        val indexes = listOf("李雷", "韩梅梅", "王小明", "张伟", "Alice Chen", "Bob Li")
            .map(::avatarPaletteIndex)
            .toSet()
        assertTrue(indexes.size >= 3)
    }
}
