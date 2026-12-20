package com.haochat.mobile

import com.haochat.mobile.model.NotificationPreference
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal val notificationCategories = mapOf(
    "MESSAGE" to "消息", "GROUP" to "群协作", "APPROVAL" to "审批", "FILE" to "文件", "ATTENDANCE" to "考勤",
)

private val clockPattern = Regex("[0-9]{2}:[0-9]{2}(:[0-9]{2})?")

internal fun notificationTime(input: String): LocalTime? =
    if (!clockPattern.matches(input)) null else runCatching { LocalTime.parse(input) }.getOrNull()

internal fun displayNotificationTime(value: String): String = notificationTime(value)?.toString() ?: value

internal data class NotificationDraft(
    val quiet: Boolean,
    val start: String,
    val end: String,
    val preview: Boolean,
    val muted: Set<String>,
) {
    constructor(saved: NotificationPreference) : this(
        saved.quietHoursEnabled, displayNotificationTime(saved.quietStart ?: "22:00"),
        displayNotificationTime(saved.quietEnd ?: "08:00"), saved.requestedPreviewEnabled,
        saved.mutedCategories.toSet(),
    )

    val problem: String?
        get() = when {
            !notificationCategories.keys.containsAll(muted) -> "含当前版本不支持的分类，请更新客户端"
            !quiet -> null
            notificationTime(start) == null -> "请检查开始时间，如 22:00"
            notificationTime(end) == null -> "请检查结束时间，如 08:00"
            notificationTime(start) == notificationTime(end) -> "开始和结束时间不能相同"
            else -> null
        }

    val crossesMidnight: Boolean
        get() = quiet && problem == null && notificationTime(start)!!.isAfter(notificationTime(end))
}

internal class NotificationSettings(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val load: suspend () -> NotificationPreference,
    private val save: suspend (Boolean, String?, String?, Boolean, List<String>) -> NotificationPreference,
    private val failure: (Throwable) -> Unit,
) {
    private var generation = 0L
    private var pending: Job? = null

    fun reset() {
        generation++
        pending?.cancel()
        pending = null
    }

    fun refresh() {
        if (state.value.session == null || state.value.notificationSaving) return
        // Restrictive defaults on sensitive surfaces while awaiting current enterprise policy.
        state.value = state.value.copy(notificationPreference = null, notificationReading = true)
        request(null)
    }

    fun submit(draft: NotificationDraft) {
        val current = state.value
        val saved = current.notificationPreference ?: return
        if (current.notificationReading || current.notificationSaving || draft.problem != null) return
        val effectiveDraft = if (saved.enterprisePreviewEnabled) draft
            else draft.copy(preview = saved.requestedPreviewEnabled)
        request(effectiveDraft)
    }

    private fun request(draft: NotificationDraft?) {
        val account = state.value.session ?: return
        reset()
        val token = generation
        fun current() = generation == token && state.value.session === account
        state.value = state.value.copy(notificationSaving = draft != null, notificationIssue = null)
        pending = scope.launch {
            try {
                if (!current()) return@launch
                val result = if (draft == null) load() else save(
                    draft.quiet, draft.start.takeIf { draft.quiet }, draft.end.takeIf { draft.quiet },
                    draft.preview, draft.muted.sorted(),
                )
                if (!current()) return@launch
                val now = state.value
                state.value = now.copy(notificationPreference = result,
                    notificationReading = false, notificationSaving = false,
                    notificationSaved = now.notificationSaved + if (draft == null) 0 else 1,
                    notice = if (draft == null) now.notice else "通知偏好已更新")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current()) return@launch
                state.value = state.value.copy(notificationReading = false, notificationSaving = false,
                    notificationIssue = if (draft == null) "无法读取通知策略，点按重试" else "保存未确认，请检查网络或稍后重试")
                failure(e)
            }
        }
    }
}
