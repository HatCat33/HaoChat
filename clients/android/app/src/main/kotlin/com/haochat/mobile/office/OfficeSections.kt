package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.network.section
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class OfficeSection(val title: String) {
    TASKS("审批待办"), MINE("我的申请"), WATCHING("我关注"), FORMS("审批模板"),
    TODAY("今日安排"), DAYS("每日考勤"), MONTH("考勤汇总"), BALANCE("假期余额"),
    LEAVES("请假申请"), TYPES("假期类型"), CORRECTIONS("补卡与申诉"), POLICY("补卡规则"),
}

enum class OfficeIssue(val message: String) {
    DENIED("未获授权"), UNAVAILABLE("暂时无法加载，请重试"),
}

data class OfficeStatus(
    val loading: Boolean = false,
    val problems: Map<OfficeSection, OfficeIssue> = emptyMap(),
    val writing: Boolean = false,
    val receipt: String? = null,
) {
    fun hint(part: OfficeSection): String? = when {
        loading -> "正在加载${part.title}…"
        else -> problems[part]?.let { "${part.title}：${it.message}" }
    }

    fun available(vararg parts: OfficeSection) = !loading && !writing && parts.none { it in problems }

    fun summary(): String? = problems.entries.groupBy({ it.value }, { it.key.title }).entries
        .joinToString("；") { (issue, names) -> "${names.joinToString("、")}：${issue.message}" }.ifEmpty { null }
}

/** A section patch contains only its own fields, never a stale copy of the entire UI state. */
internal class OfficeBatch(private val concurrency: Int = 4) {
    private val requests = mutableMapOf<OfficeSection, suspend () -> Patch>()
    private val permits = Semaphore(concurrency)

    fun <T> add(part: OfficeSection, read: suspend () -> T, merge: MainUiState.(T?) -> MainUiState) {
        check(part !in requests)
        requests[part] = {
            val result = permits.withPermit { section(read) }
            val issue = result.exceptionOrNull()?.let {
                if (it is ApiException && it.status == 403) OfficeIssue.DENIED else OfficeIssue.UNAVAILABLE
            }
            Patch(part, issue) { it.merge(result.getOrNull()) }
        }
    }

    suspend fun load(): List<Patch> = coroutineScope {
        requests.values.map { request -> async { request() } }.map { it.await() }
    }

    data class Patch(val part: OfficeSection, val issue: OfficeIssue?, val apply: (MainUiState) -> MainUiState)
}

internal fun List<OfficeBatch.Patch>.mergeInto(state: MainUiState, approvals: Boolean): MainUiState {
    val status = if (approvals) state.approvalStatus else state.attendanceStatus
    val problems = status.problems.toMutableMap()
    val next = fold(state) { current, patch ->
        if (patch.issue == null) problems.remove(patch.part) else problems[patch.part] = patch.issue
        patch.apply(current)
    }
    val done = status.copy(loading = false, problems = problems)
    return if (approvals) next.copy(approvalStatus = done) else next.copy(attendanceStatus = done)
}

internal fun OfficeBatch.forms(api: HaoChatApi) {
    add(OfficeSection.FORMS, { api.approvalDefinitions() }) {
        copy(approvalDefinitions = it.orEmpty().filter { form -> form.status == "PUBLISHED" })
    }
}

internal fun approvalBatch(api: HaoChatApi) = OfficeBatch().apply {
    add(OfficeSection.TASKS, { api.approvalTasks() }) { copy(approvalTasks = it.orEmpty()) }
    add(OfficeSection.MINE, { api.approvalInstances() }) { copy(approvalInstances = it.orEmpty()) }
    add(OfficeSection.WATCHING, { api.approvalInstances("WATCHING") }) { copy(watchingApprovalInstances = it.orEmpty()) }
    forms(api)
}

internal fun monthRange(month: YearMonth, today: LocalDate): ClosedRange<LocalDate> {
    val selected = month.coerceAtMost(YearMonth.from(today))
    return selected.atDay(1)..minOf(selected.atEndOfMonth(), today)
}

internal fun attendanceBatch(api: HaoChatApi, month: YearMonth, periodOnly: Boolean) = OfficeBatch().apply {
    val period = monthRange(month, LocalDate.now())
    add(OfficeSection.DAYS, { api.attendanceResults(period.start, period.endInclusive) }) {
        copy(attendanceResults = it.orEmpty())
    }
    add(OfficeSection.MONTH, { api.attendanceSummary(period.start, period.endInclusive) }) { copy(attendanceSummary = it) }
    if (!periodOnly) {
        add(OfficeSection.TODAY, { api.attendanceToday() }) { copy(attendanceToday = it) }
        add(OfficeSection.BALANCE, { api.leaveBalances() }) { copy(leaveBalances = it.orEmpty()) }
        add(OfficeSection.LEAVES, { api.leaveRequests() }) { copy(leaveRequests = it.orEmpty()) }
        add(OfficeSection.TYPES, { api.leaveTypes() }) { copy(leaveTypes = it.orEmpty().filter { type -> type.status == "ACTIVE" }) }
        add(OfficeSection.CORRECTIONS, { api.correctionRequests() }) { copy(attendanceCorrections = it.orEmpty()) }
        add(OfficeSection.POLICY, { api.attendanceRequestPolicy() }) { copy(attendanceRequestPolicy = it) }
        forms(api)
    }
}
