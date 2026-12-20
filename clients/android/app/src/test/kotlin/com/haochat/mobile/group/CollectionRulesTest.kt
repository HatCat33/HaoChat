package com.haochat.mobile.group

import com.haochat.mobile.model.CollectionField
import com.haochat.mobile.model.CollectionFieldDefinition
import com.haochat.mobile.model.CollectionSubmission
import com.haochat.mobile.model.CollectionTask
import java.time.Duration
import java.time.Instant
import org.junit.Test
import kotlin.test.*

class CollectionRulesTest {
    private val now = Instant.parse("2026-12-18T12:00:00Z")
    private fun field(type: String = "TEXT", required: Boolean = true) = CollectionField("id", "key", "标题", type, required, 0)
    private fun draft() = CollectionDraft("测试收集", "说明", now.plusSeconds(3600),
        listOf(CollectionFieldDefinition("field_1", "项目", "TEXT", true)))
    private fun submission(id: String = "mine", user: String = "me", name: String = "成员 A", updated: String = now.toString()) =
        CollectionSubmission(id, user, name, mapOf("key" to "已填内容", "unrecognized" to "不应显示的材料"), now.toString(), updated)
    private fun task(manage: Boolean = false) = CollectionTask("task", "group", "owner", "管理员", "资料收集", "说明", "CLOSED",
        now.toString(), now.toString(), 2, 3, manage, submission(), listOf(field()),
        listOf(submission(), submission("other", "other", "成员 B", now.plusSeconds(1).toString())))

    @Test fun requiredOptionalAndLengthRulesAreTypeSpecific() {
        assertNotNull(collectionValueProblem(field(), "   "))
        assertNull(collectionValueProblem(field(required = false), "   "))
        assertNull(collectionValueProblem(field(), "字".repeat(500)))
        assertNotNull(collectionValueProblem(field(), "字".repeat(501)))
        assertNull(collectionValueProblem(field("LONG_TEXT"), "字".repeat(4000)))
        assertNotNull(collectionValueProblem(field("LONG_TEXT"), "字".repeat(4001)))
    }

    @Test fun numberAndCalendarValidationMatchesServerTypes() {
        listOf("0", "-12.5", " 100.25 ", "1e3", "1e2147483648").forEach { assertNull(collectionValueProblem(field("NUMBER"), it), it) }
        listOf("NaN", "Infinity", "12人", "1e2147483649").forEach { assertNotNull(collectionValueProblem(field("NUMBER"), it), it) }
        assertNull(collectionValueProblem(field("DATE"), "2024-02-29"))
        assertNotNull(collectionValueProblem(field("DATE"), "2026-02-29"))
        assertNotNull(collectionValueProblem(field("DATE"), "2026/12/18"))
        assertNotNull(collectionValueProblem(field("ATTACHMENT", false), ""))
    }

    @Test fun draftRequiresDistinctValidDefinitionsWithoutExposingInternalKeys() {
        val valid = draft()
        assertNull(valid.problem(now))
        assertNotNull(valid.copy(title = "").problem(now))
        assertNotNull(valid.copy(fields = emptyList()).problem(now))
        assertNotNull(valid.copy(fields = List(21) { valid.fields.single().copy(fieldKey = "field_$it", label = "字段$it") }).problem(now))
        assertNotNull(valid.copy(fields = valid.fields + valid.fields.single().copy(fieldKey = "another", label = " 项目 ")).problem(now))
        assertNotNull(valid.copy(fields = listOf(valid.fields.single().copy(fieldKey = "invalid-key"))).problem(now))
        assertNotNull(valid.copy(fields = listOf(valid.fields.single().copy(fieldType = "UNKNOWN"))).problem(now))
        val first = newCollectionField()
        val second = newCollectionField()
        assertNotEquals(first.fieldKey, second.fieldKey)
        assertTrue(first.fieldKey.matches(Regex("[a-z][a-z0-9_]{0,79}")))
    }

    @Test fun collectionDeadlineUsesItsOwnOneMinuteTo180DayLimit() {
        val valid = draft()
        assertNotNull(valid.copy(dueAt = now.plusSeconds(60)).problem(now))
        assertNull(valid.copy(dueAt = now.plusSeconds(61)).problem(now))
        assertNull(valid.copy(dueAt = now.plus(Duration.ofDays(180))).problem(now))
        assertNotNull(valid.copy(dueAt = now.plus(Duration.ofDays(180)).plusSeconds(1)).problem(now))
        assertNotNull(pollDeadlineProblem(now.plus(Duration.ofDays(91)), now))
    }

    @Test fun membersOnlySeeTheirOwnSubmissionEvenIfTheResponseIncludesOthers() {
        assertEquals(listOf("mine"), visibleCollectionSubmissions(task(), "me", false).map { it.id })
        assertTrue(visibleCollectionSubmissions(task(), "another-account", false).isEmpty())
        assertEquals(listOf("mine"), visibleCollectionSubmissions(task(true), "me", true).map { it.id })
    }

    @Test fun losingManagerRightsImmediatelyRemovesOtherMembersMaterials() {
        val managed = task(true)
        assertEquals(listOf("other", "mine"), visibleCollectionSubmissions(managed, "me", false).map { it.id })
        assertEquals(listOf("mine"), visibleCollectionSubmissions(managed.copy(canManage = false), "me", false).map { it.id })
        assertTrue(visibleCollectionSubmissions(managed.copy(canManage = false, mySubmission = null), "me", false).isEmpty())
    }

    @Test fun resultSearchUsesNamesAndNeverSearchesSubmittedValues() {
        val rows = visibleCollectionSubmissions(task(true), "me", false)
        assertEquals(listOf("mine"), filterCollectionSubmissions(rows, " A ").map { it.id })
        assertTrue(filterCollectionSubmissions(rows, "已填内容").isEmpty())
        assertEquals(rows, filterCollectionSubmissions(rows, " "))
    }

    @Test fun detailRendersOnlyDefinedFieldsInSchemaOrder() {
        val fields = listOf(field().copy(fieldKey = "missing", sortOrder = 1, label = "选填"), field())
        val answers = collectionAnswers(fields, submission())
        assertEquals(listOf("key", "missing"), answers.map { it.field.fieldKey })
        assertEquals(listOf("已填内容", ""), answers.map { it.value })
        assertFalse(answers.any { it.value.contains("不应显示") })
    }
}
