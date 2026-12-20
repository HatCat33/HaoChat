package com.haochat.mobile

import com.haochat.mobile.model.NotificationPreference
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class NotificationSettingsTest {
    private val saved = NotificationPreference(
        true, "22:00:00", "08:00:05", true, false, listOf("GROUP"), false, true, true,
    )
    private val draft = NotificationDraft(saved)
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val state = MutableStateFlow(MainUiState(session = user, notificationPreference = saved))
    private val readResult = CompletableDeferred<NotificationPreference>()
    private val writeResult = CompletableDeferred<NotificationPreference>()
    private val writes = mutableListOf<NotificationDraft>()
    private val failures = mutableListOf<Throwable>()
    private val settings = NotificationSettings(state, CoroutineScope(Dispatchers.Unconfined),
        { readResult.await() },
        { quiet, start, end, preview, categories ->
            writes += NotificationDraft(quiet, start.orEmpty(), end.orEmpty(), preview, categories.toSet())
            writeResult.await()
        }, { failures.add(it) })

    @Test fun clockRulesHandleMidnightAndSavedSeconds() {
        assertEquals("22:00", draft.start)
        assertEquals("08:00:05", draft.end)
        assertTrue(draft.crossesMidnight)
        assertFalse(draft.copy(start = "00:00", end = "23:59").crossesMidnight)
        assertNotNull(draft.copy(end = "22:00:00").problem)
        for (invalid in listOf("", "7:00", "12:60", "24:00", "08:00:60", "12-00", "12:")) {
            assertNotNull(draft.copy(start = invalid).problem)
            assertNotNull(draft.copy(end = invalid).problem)
        }
    }

    @Test fun disabledQuietHoursDropBothValuesAndRespectEnterprisePreview() {
        settings.submit(draft.copy(quiet = false, start = "x", preview = false))
        val posted = writes.single()
        assertEquals("", posted.start)
        assertEquals("", posted.end)
        assertTrue(posted.preview)
        assertEquals(setOf("GROUP"), posted.muted)
        writeResult.complete(saved.copy(quietHoursEnabled = false, quietStart = null, quietEnd = null))
        assertEquals(1L, state.value.notificationSaved)
        assertFalse(state.value.notificationSaving)
        assertFalse(state.value.notificationPreference!!.effectivePreviewEnabled)
    }

    @Test fun invalidDraftDoesNotWrite() {
        settings.submit(draft.copy(muted = setOf("OTHER")))
        settings.submit(draft.copy(end = draft.start))
        assertTrue(writes.isEmpty())
    }

    @Test fun noEditingBeforeSuccessfulReadAndNoStalePrivacyFlags() {
        state.value = state.value.copy(notificationPreference = saved.copy(sensitiveScreenCaptureBlocked = false))
        settings.refresh()
        assertNull(state.value.notificationPreference)
        settings.submit(draft)
        assertTrue(writes.isEmpty())
        readResult.completeExceptionally(java.io.IOException())
        assertNotNull(state.value.notificationIssue)
        assertFalse(state.value.notificationReading)
        assertNull(state.value.notificationPreference)
        assertEquals(1, failures.size)
    }

    @Test fun pendingWriteCannotBeOvertakenByRefreshOrDoubleTap() {
        repeat(2) { settings.submit(draft.copy(muted = emptySet())) }
        settings.refresh()
        assertEquals(1, writes.size)
        assertFalse(state.value.notificationReading)
        writeResult.completeExceptionally(java.io.IOException())
        assertFalse(state.value.notificationSaving)
        assertEquals(0L, state.value.notificationSaved)
        assertNotNull(state.value.notificationIssue)
        assertEquals(saved, state.value.notificationPreference)
    }

    @Test fun reloginRejectsReadEvenWithIdenticalUserAndTenant() {
        settings.refresh()
        state.value = MainUiState(session = user.copy())
        readResult.complete(saved.copy(dynamicWatermarkEnabled = false))
        assertNull(state.value.notificationPreference)
    }

    @Test fun lateWriteDoesNotPublishNoticeOrPolicyAfterLogout() {
        settings.submit(draft)
        state.value = MainUiState()
        writeResult.complete(saved)
        assertNull(state.value.notice)
        assertNull(state.value.notificationPreference)
    }

    @Test fun allowedUserChoiceRoundTripsThroughServerResult() {
        val allowed = saved.copy(enterprisePreviewEnabled = true)
        state.value = state.value.copy(notificationPreference = allowed)
        settings.submit(draft.copy(preview = false))
        assertFalse(writes.single().preview)
        val response = allowed.copy(requestedPreviewEnabled = false)
        writeResult.complete(response)
        assertEquals(response, state.value.notificationPreference)
    }
}
