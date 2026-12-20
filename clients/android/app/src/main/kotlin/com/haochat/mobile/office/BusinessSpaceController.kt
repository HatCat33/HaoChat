package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.BusinessSpace
import com.haochat.mobile.model.BusinessSpaceJoinRequest
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal enum class SpaceAction(val title: String) {
    JOIN("直接加入"), APPLY("申请加入"), CANCEL("撤销申请"), LEAVE("退出空间"),
    APPROVE("批准加入"), REJECT("拒绝申请"),
}

internal enum class SpaceFilter(val title: String) {
    ALL("全部"), MEMBER("已加入"), PENDING("申请中"), REVIEW("待我审批"),
}

internal fun BusinessSpace.availableAction() = when {
    membershipStatus == "PENDING" -> SpaceAction.CANCEL
    membershipStatus == "MEMBER" && memberRole == "MEMBER" -> SpaceAction.LEAVE
    membershipStatus != "NONE" || status != "ACTIVE" -> null
    joinRule == "OPEN" -> SpaceAction.JOIN
    joinRule == "APPROVAL" -> SpaceAction.APPLY
    else -> null
}

internal fun BusinessSpace.visibleTo(account: Session): BusinessSpace {
    val allowed = account.role == "TENANT_ADMIN" || (membershipStatus == "MEMBER" && memberRole == "ADMIN")
    return copy(pendingRequests = if (allowed) pendingRequests.filter { it.status == "PENDING" } else emptyList())
}

internal fun List<BusinessSpace>.matching(filter: SpaceFilter, query: String): List<BusinessSpace> {
    val keyword = query.trim()
    return filter { space ->
        val match = when (filter) {
            SpaceFilter.ALL -> true
            SpaceFilter.MEMBER -> space.membershipStatus == "MEMBER"
            SpaceFilter.PENDING -> space.membershipStatus == "PENDING"
            SpaceFilter.REVIEW -> space.pendingRequests.isNotEmpty()
        }
        match && (keyword.isEmpty() || space.name.contains(keyword, true) ||
            space.regions.any { it.name.contains(keyword, true) })
    }
}

internal data class SpaceDecision(
    val space: BusinessSpace,
    val action: SpaceAction,
    val request: BusinessSpaceJoinRequest? = null,
) {
    fun valid(reason: String): Boolean {
        if (action != SpaceAction.APPLY && reason.isNotEmpty() || reason.length > 500) return false
        return when (action) {
            SpaceAction.APPROVE, SpaceAction.REJECT -> request != null && request.status == "PENDING" &&
                space.pendingRequests.singleOrNull { it.id == request.id } == request &&
                (action == SpaceAction.REJECT || space.status == "ACTIVE")
            else -> request == null && action == space.availableAction()
        }
    }

    fun receipt(updated: BusinessSpace): String {
        check(updated.id == space.id)
        return when (action) {
            SpaceAction.APPLY, SpaceAction.JOIN -> when (updated.membershipStatus) {
                "MEMBER" -> "已加入空间"
                "PENDING" -> "申请已提交，等待审批"
                else -> error("请刷新核实加入状态")
            }
            SpaceAction.CANCEL -> if (updated.membershipStatus == "NONE") "已撤销申请" else "申请状态已变化，请核实"
            SpaceAction.LEAVE -> if (updated.membershipStatus == "NONE") "已退出空间" else "请核实成员状态"
            SpaceAction.APPROVE -> "已批准加入"
            SpaceAction.REJECT -> "已拒绝申请"
        }
    }
}

internal class BusinessSpaceController(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val fetch: suspend () -> List<BusinessSpace>,
    private val write: suspend (SpaceDecision, String) -> BusinessSpace,
    private val failure: (Throwable) -> Unit,
) {
    private var version = 0L

    fun open() {
        if (state.value.session == null || state.value.businessSpacesOpen) return
        state.value = state.value.copy(businessSpacesOpen = true, businessSpaces = emptyList(),
            spacesIssue = null, spacesReceipt = null)
        refresh()
    }

    fun close() {
        version++
        state.value = state.value.copy(businessSpacesOpen = false, spacesLoading = false,
            spacesIssue = null, spacesReceipt = null,
            businessSpaces = state.value.businessSpaces.map { it.copy(pendingRequests = emptyList()) })
    }

    fun refresh() {
        val account = state.value.session ?: return
        if (!state.value.businessSpacesOpen || state.value.spacesWriting) return
        val token = ++version
        fun active() = token == version && state.value.session === account && state.value.businessSpacesOpen
        state.value = state.value.copy(spacesLoading = true, businessSpaces = emptyList(), spacesIssue = null)
        scope.launch {
            try {
                val list = fetch()
                if (!active()) return@launch
                check(list.distinctBy { it.id }.size == list.size)
                state.value = state.value.copy(spacesLoading = false, businessSpaces = list.map { it.visibleTo(account) })
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (active()) {
                    state.value = state.value.copy(spacesLoading = false, spacesIssue = "无法读取空间，请重新加载")
                    failure(e)
                }
            }
        }
    }

    fun submit(decision: SpaceDecision, reason: String) {
        val current = state.value
        val account = current.session ?: return
        if (!current.businessSpacesOpen || current.spacesLoading || current.spacesWriting || current.spacesIssue != null) return
        if (current.businessSpaces.singleOrNull { it.id == decision.space.id } !== decision.space ||
            !decision.valid(reason)) return
        val token = ++version
        state.value = current.copy(spacesWriting = true, spacesReceipt = null)
        scope.launch {
            try {
                val receipt = decision.receipt(write(decision, reason.trim()))
                if (state.value.session !== account) return@launch
                state.value = state.value.copy(spacesWriting = false, businessSpaces = emptyList(),
                    spacesReceipt = receipt.takeIf { token == version })
                if (state.value.businessSpacesOpen) refresh()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (state.value.session !== account) return@launch
                state.value = state.value.copy(spacesWriting = false, businessSpaces = emptyList(),
                    spacesIssue = "未能确认操作结果，请刷新核实后再操作")
                if (state.value.businessSpacesOpen) failure(e)
            }
        }
    }
}
