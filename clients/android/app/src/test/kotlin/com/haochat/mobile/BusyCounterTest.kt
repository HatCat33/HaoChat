package com.haochat.mobile

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BusyCounterTest {
    @Test
    fun `loading remains active until every operation ends`() {
        val counter = BusyCounter()

        assertTrue(counter.begin())
        assertTrue(counter.begin())
        assertTrue(counter.end())
        assertFalse(counter.end())
    }

    @Test
    fun `extra completion and session clear cannot make counter negative`() {
        val counter = BusyCounter()

        assertFalse(counter.end())
        assertTrue(counter.begin())
        assertFalse(counter.clear())
        assertFalse(counter.end())
    }
}
