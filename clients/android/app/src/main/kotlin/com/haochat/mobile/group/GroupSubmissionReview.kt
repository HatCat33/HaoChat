package com.haochat.mobile.group

import com.haochat.mobile.model.CollectionTask
import com.haochat.mobile.model.GroupPoll
import java.time.Instant

internal fun GroupPoll.voteSelection(ids: Set<String>, now: Instant): List<String>? {
    if (taskView(now).phase != GroupTaskPhase.ACTIVE || ids.isEmpty() ||
        pollType !in setOf("SINGLE", "MULTIPLE") || ids.size > maxChoices ||
        pollType == "SINGLE" && ids.size != 1) return null
    if (options.any { it.id.isBlank() } || options.distinctBy { it.id }.size != options.size) return null
    if (options.filter { it.selectedByMe }.map { it.id }.toSet() == ids) return null
    return options.filter { it.id in ids }.map { it.id }.takeIf { it.size == ids.size }
}

internal fun CollectionTask.editableAnswers(user: String): Map<String, String>? {
    if (user.isBlank() || fields.size !in 1..20 || fields.any { it.fieldKey.isBlank() } ||
        fields.map { it.fieldKey }.distinct().size != fields.size) return null
    val own = mySubmission ?: return emptyMap()
    if (own.submitterUserId != user) return null
    return own.values.filterKeys { name -> fields.any { it.fieldKey == name } }
}

internal fun CollectionTask.matchesDraft(snapshot: CollectionTask, user: String): Boolean =
    id == snapshot.id && groupId == snapshot.groupId && fields == snapshot.fields &&
        title == snapshot.title && description == snapshot.description && dueAt == snapshot.dueAt &&
        mySubmission == snapshot.mySubmission && editableAnswers(user) != null

internal fun CollectionTask.reviewAnswers(input: Map<String, String>, user: String): Map<String, String>? {
    val existing = editableAnswers(user) ?: return null
    if (fields.any { collectionValueProblem(it, input[it.fieldKey].orEmpty()) != null }) return null
    val answers = fields.sortedBy { it.sortOrder }.associate { it.fieldKey to input[it.fieldKey].orEmpty().trim() }
    if (mySubmission != null && answers.all { (name, value) -> existing[name].orEmpty().trim() == value }) return null
    return answers
}
