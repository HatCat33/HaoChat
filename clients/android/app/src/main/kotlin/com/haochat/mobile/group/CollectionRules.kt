package com.haochat.mobile.group

import com.haochat.mobile.model.CollectionField
import com.haochat.mobile.model.CollectionFieldDefinition
import com.haochat.mobile.model.CollectionSubmission
import com.haochat.mobile.model.CollectionTask
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

internal enum class CollectionFieldKind(val label: String, val hint: String, val maxLength: Int) {
    TEXT("简短文字", "最多 500 字", 500),
    LONG_TEXT("多行文字", "最多 4000 字", 4000),
    NUMBER("数字", "填写数字，可含小数", 500),
    DATE("日期", "选择日期，格式为 YYYY-MM-DD", 500),
}

internal fun newCollectionField() = CollectionFieldDefinition(
    "field_" + UUID.randomUUID().toString().replace("-", ""), "", CollectionFieldKind.TEXT.name, true)

internal data class CollectionDraft(
    val title: String = "",
    val description: String = "",
    val dueAt: Instant = Instant.now().plus(Duration.ofDays(7)),
    val fields: List<CollectionFieldDefinition> = listOf(newCollectionField()),
) {
    fun problem(now: Instant = Instant.now()): String? = when {
        title.isBlank() -> "请填写任务标题。"
        title.trim().length > 200 || description.trim().length > 1000 -> "标题或说明过长。"
        fields.size !in 1..20 -> "需要 1–20 个字段。"
        fields.any { it.label.isBlank() || it.label.trim().length > 120 } -> "每个字段名称需要 1–120 字。"
        fields.map { it.label.trim() }.distinct().size != fields.size -> "字段名称不能重复。"
        fields.map { it.fieldKey }.distinct().size != fields.size || fields.any { !it.fieldKey.matches(Regex("[a-z][a-z0-9_]{0,79}")) } -> "字段定义无效，请重新添加。"
        fields.any { field -> CollectionFieldKind.entries.none { it.name == field.fieldType } } -> "存在暂不支持的字段类型。"
        else -> groupDeadlineProblem(dueAt, now, 180)
    }
}

internal fun collectionValueProblem(field: CollectionField, raw: String): String? {
    val kind = CollectionFieldKind.entries.firstOrNull { it.name == field.fieldType }
        ?: return "暂不支持该字段类型，请更新客户端后填写。"
    val value = raw.trim()
    return when {
        field.required && value.isEmpty() -> "此项为必填。"
        value.length > kind.maxLength -> "最多 ${kind.maxLength} 字。"
        value.isEmpty() -> null
        kind == CollectionFieldKind.NUMBER && value.toBigDecimalOrNull() == null -> "请输入有效数字。"
        kind == CollectionFieldKind.DATE && runCatching { LocalDate.parse(value) }.isFailure -> "请选择有效日期（YYYY-MM-DD）。"
        else -> null
    }
}

internal fun visibleCollectionSubmissions(task: CollectionTask, actorId: String, ownOnly: Boolean): List<CollectionSubmission> {
    if (ownOnly || !task.canManage) return listOfNotNull(task.mySubmission?.takeIf { it.submitterUserId == actorId })
    return task.submissions.sortedByDescending { runCatching { Instant.parse(it.updatedAt) }.getOrDefault(Instant.EPOCH) }
}

internal fun filterCollectionSubmissions(submissions: List<CollectionSubmission>, query: String): List<CollectionSubmission> {
    val text = query.trim()
    return if (text.isEmpty()) submissions else submissions.filter { it.submitterDisplayName.contains(text, ignoreCase = true) }
}

internal data class CollectionAnswer(val field: CollectionField, val value: String)

/** Unknown response keys are never rendered as extra material. */
internal fun collectionAnswers(fields: List<CollectionField>, submission: CollectionSubmission): List<CollectionAnswer> =
    fields.sortedBy { it.sortOrder }.map { CollectionAnswer(it, submission.values[it.fieldKey].orEmpty()) }
