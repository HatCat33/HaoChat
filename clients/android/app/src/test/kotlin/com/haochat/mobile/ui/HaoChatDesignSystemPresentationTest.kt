package com.haochat.mobile.ui

import kotlin.test.assertEquals
import org.junit.Test

class HaoChatDesignSystemPresentationTest {
    @Test
    fun `state panel accessibility includes recovery action`() {
        val presentation = HaoChatStatePresentation(
            title = "加载失败",
            supportingText = "网络恢复后可重新加载",
            tone = HaoChatStateTone.ERROR,
            actionLabel = "重试",
        )

        assertEquals("加载失败，网络恢复后可重新加载，可操作：重试", statePanelContentDescription(presentation))
    }

    @Test
    fun `restricted state remains explicit without invented action`() {
        val presentation = HaoChatStatePresentation(
            title = "权限说明",
            supportingText = "最终权限由服务端校验",
            tone = HaoChatStateTone.RESTRICTED,
        )

        assertEquals("权限说明，最终权限由服务端校验", statePanelContentDescription(presentation))
    }
}
