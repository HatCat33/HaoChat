package com.haochat.mobile

import com.haochat.mobile.model.ApprovalFormField
import org.junit.Test
import com.haochat.mobile.model.ApprovalDefinition
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.Session
import com.haochat.mobile.ui.selectedApprovalCandidate
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ApprovalFormValidationTest {
    @Test fun dateChecksRespectLeapYearsAndOptionalBlanks() {
        val fields = listOf(ApprovalFormField("date", "日期", "DATE", false, emptyList()))
        for (value in listOf("2024-02-29", "2026-12-19", "", " 2026-01-01 ")) {
            assertNull(validateApprovalForm(fields, mapOf("date" to value)))
        }
        for (value in listOf("2026-02-29", "2026-00-10", "0000-01-01", "2026-1-1", "2026-04-31")) {
            assertEquals("日期 请输入有效日期（年-月-日）", validateApprovalForm(fields, mapOf("date" to value)))
        }
    }

    @Test fun changedDraftIncludesAttachmentsAndNonBlankFields() {
        assertFalse(approvalDraftChanged(" ", mapOf("field" to ""), 0))
        assertTrue(approvalDraftChanged("title", emptyMap(), 0))
        assertTrue(approvalDraftChanged("", mapOf("field" to "x"), 0))
        assertTrue(approvalDraftChanged("", emptyMap(), 1))
    }

    @Test fun oldAccountOrReopenedDefinitionCannotReceivePickerResult() {
        val account = Session("t", "u", "name", "MEMBER", "", "", "", "")
        val form = ApprovalDefinition("id", "请假", "", "ACTIVE", emptyList())
        val state = MainUiState(session = account, approvalsOpen = true, selectedApprovalDefinition = form)
        assertTrue(state.acceptsApprovalDraft(account, form))
        assertFalse(state.acceptsApprovalDraft(account.copy(), form))
        assertFalse(state.acceptsApprovalDraft(account, form.copy()))
        assertFalse(state.copy(approvalsOpen = false).acceptsApprovalDraft(account, form))
        assertFalse(state.copy(approvalOpening = true).acceptsApprovalDraft(account, form))
        assertFalse(state.copy(approvalStatus = state.approvalStatus.copy(writing = true))
            .acceptsApprovalDraft(account, form))
    }

    @Test fun selectedAssigneeMustRemainUniqueActiveAndVisible() {
        val person = DirectoryMember("id", "login", "name", null, "ACTIVE")
        assertEquals(person, selectedApprovalCandidate(listOf(person), "id"))
        assertNull(selectedApprovalCandidate(listOf(person), null))
        assertNull(selectedApprovalCandidate(emptyList(), "id"))
        assertNull(selectedApprovalCandidate(listOf(person, person), "id"))
        assertNull(selectedApprovalCandidate(listOf(person.copy(status = "DISABLED")), "id"))
    }

    @Test
    fun `required number and select fields are validated before submission`() {
        val fields = listOf(
            ApprovalFormField("days", "天数", "NUMBER", true, emptyList()),
            ApprovalFormField("type", "类型", "SELECT", true, listOf("年假", "事假")),
        )
        assertEquals("天数 为必填项", validateApprovalForm(fields, emptyMap()))
        assertEquals("天数 必须是数字", validateApprovalForm(fields, mapOf("days" to "两天", "type" to "年假")))
        assertEquals("类型 选项无效", validateApprovalForm(fields, mapOf("days" to "2", "type" to "病假")))
        assertNull(validateApprovalForm(fields, mapOf("days" to "2.5", "type" to "年假")))
    }

    @Test
    fun `unknown field type is blocked instead of guessed`() {
        val fields = listOf(ApprovalFormField("files", "附件", "FILE", false, emptyList()))
        assertEquals("附件 使用了当前客户端不支持的字段类型 FILE", validateApprovalForm(fields, emptyMap()))
    }
}
