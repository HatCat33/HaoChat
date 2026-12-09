package com.haochat.mobile

import com.haochat.mobile.model.ApprovalFormField
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ApprovalFormValidationTest {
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
