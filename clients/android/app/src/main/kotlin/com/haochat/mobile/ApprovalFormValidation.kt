package com.haochat.mobile

import com.haochat.mobile.model.ApprovalFormField

internal fun validateApprovalForm(fields: List<ApprovalFormField>, values: Map<String, String>): String? {
    fields.forEach { field ->
        val value = values[field.key].orEmpty().trim()
        if (field.required && value.isEmpty()) return "${field.label} 为必填项"
        if (value.length > 2000) return "${field.label} 内容过长"
        if (value.isNotEmpty() && field.type == "NUMBER" && value.toBigDecimalOrNull() == null) {
            return "${field.label} 必须是数字"
        }
        if (value.isNotEmpty() && field.type == "SELECT" && value !in field.options) {
            return "${field.label} 选项无效"
        }
        if (field.type !in setOf("TEXT", "NUMBER", "DATE", "SELECT")) {
            return "${field.label} 使用了当前客户端不支持的字段类型 ${field.type}"
        }
    }
    return null
}
