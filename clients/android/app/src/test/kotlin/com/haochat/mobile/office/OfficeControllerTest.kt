package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Session
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class OfficeControllerTest {
    private val account = Session("org", "user", "测试", "MEMBER", "", "", "", "")
    private val state = MutableStateFlow(MainUiState(session = account, approvalsOpen = true, attendanceOpen = true))
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val errors = mutableListOf<Throwable>()
    private fun controller(batch: OfficeBatch = OfficeBatch()) =
        OfficeController(scope, state, { errors.add(it) }, true) { _, _ -> batch }

    @Test fun deniedSectionClearsStaleDataAndPartialFailuresKeepHealthySections() = runBlocking {
        val batch = OfficeBatch().apply {
            add<String>(OfficeSection.TASKS, { throw ApiException(403, null, "not disclosed") }) { copy(error = it) }
            add<String>(OfficeSection.FORMS, { throw IOException("not disclosed") }) { copy(workbenchWarning = it) }
            add(OfficeSection.MINE, { "ok" }) { copy(notice = it) }
        }
        val merged = batch.load().mergeInto(state.value.copy(error = "stale", workbenchWarning = "stale"), true)
        assertNull(merged.error)
        assertNull(merged.workbenchWarning)
        assertEquals("ok", merged.notice)
        assertTrue(merged.approvalStatus.available(OfficeSection.MINE))
        assertFalse(merged.approvalStatus.available(OfficeSection.FORMS))
        assertEquals(OfficeIssue.DENIED, merged.approvalStatus.problems[OfficeSection.TASKS])
        assertEquals(OfficeIssue.UNAVAILABLE, merged.approvalStatus.problems[OfficeSection.FORMS])
        assertFalse(merged.approvalStatus.summary()!!.contains("disclosed"))
    }

    @Test fun sessionFailureIsNeverDowngraded() {
        val office = controller(OfficeBatch().apply {
            add<Unit>(OfficeSection.MINE, { throw ApiException(401, null, "expired") }) { this }
        })
        office.refresh()
        assertEquals(401, (errors.single() as ApiException).status)
        assertTrue(state.value.approvalStatus.problems.isEmpty())
    }

    @Test fun aSuccessfulCommandCannotBeRelabeledAsFailedByItsRefresh() {
        val barrier = CompletableDeferred<String>()
        val office = controller(OfficeBatch().apply {
            add<String>(OfficeSection.TASKS, { throw IOException() }) { this }
        })
        var writes = 0
        repeat(2) { office.submit("已提交", { writes++; barrier.await() }) { copy(documentNotice = it) } }
        assertTrue(state.value.approvalStatus.writing)
        barrier.complete("result")
        assertEquals(1, writes)
        assertEquals("result", state.value.documentNotice)
        assertEquals("已提交", state.value.approvalStatus.receipt)
        assertFalse(state.value.approvalStatus.writing)
        assertEquals(OfficeIssue.UNAVAILABLE, state.value.approvalStatus.problems[OfficeSection.TASKS])
        assertTrue(errors.isEmpty())
    }

    @Test fun lateSelectionCannotReplaceANewerSelectionOrAnotherSession() {
        val office = controller()
        val delayed = CompletableDeferred<String>()
        office.select({ delayed.await() }) { copy(notice = it) }
        office.select({ "new" }) { copy(notice = it) }
        delayed.complete("old")
        assertEquals("new", state.value.notice)
        val command = CompletableDeferred<String>()
        office.submit("receipt", { command.await() }) { copy(documentNotice = it) }
        val signedInAgain = MainUiState(session = account.copy(), approvalsOpen = true)
        state.value = signedInAgain
        command.complete("old")
        assertSame(signedInAgain, state.value)
    }

    @Test fun navigatingBackDoesNotReopenDetailsAfterSubmit() {
        val office = controller()
        val command = CompletableDeferred<String>()
        office.submit("已处理", { command.await() }) { copy(documentNotice = it) }
        office.leaveSelection()
        command.complete("late details")
        assertNull(state.value.documentNotice)
        assertEquals("已处理", state.value.approvalStatus.receipt)
    }

    @Test fun monthBoundsIncludeLeapDayAndNeverRequestFutureDates() {
        val today = LocalDate.of(2024, 3, 2)
        assertEquals(29, monthRange(YearMonth.of(2024, 2), today).endInclusive.dayOfMonth)
        assertEquals(today, monthRange(YearMonth.of(2024, 3), today).endInclusive)
        assertEquals(today.withDayOfMonth(1), monthRange(YearMonth.of(2025, 1), today).start)
    }

    @Test fun monthChangeDuringFullLoadRetainsTheNonMonthlySections() {
        val requested = mutableListOf<Boolean>()
        val old = CompletableDeferred<String>()
        val office = OfficeController(scope, state, { errors.add(it) }, false) { month, partial ->
            requested.add(partial)
            OfficeBatch().apply {
                add(OfficeSection.DAYS, { if (requested.size == 1) old.await() else month.toString() }) { copy(notice = it) }
                if (!partial) add(OfficeSection.TODAY, { "today" }) { copy(documentNotice = it) }
            }
        }
        office.refresh()
        state.value = state.value.copy(attendanceMonth = "2024-02")
        office.refresh(periodOnly = true)
        old.complete("stale")
        office.refresh(periodOnly = true)
        assertEquals(listOf(false, false, true), requested)
        assertEquals("2024-02", state.value.notice)
        assertEquals("today", state.value.documentNotice)
    }
}
