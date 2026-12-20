package com.haochat.mobile.media

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ScreenShareAdapterTest {
    @Test fun disabledAdapterRequiresPrivacyAndFailsClosed() {
        val adapter = DisabledScreenShareAdapter()
        assertFalse(adapter.availability().available)
        assertEquals("SCREEN_SHARE_PRIVACY_REQUIRED", adapter.start(true, false).failureCode)
        assertEquals("SCREEN_SHARE_PERMISSION_DENIED", adapter.start(false, true).failureCode)
        assertEquals("SCREEN_SHARE_ENGINE_UNAVAILABLE", adapter.start(true, true).failureCode)
    }
}
