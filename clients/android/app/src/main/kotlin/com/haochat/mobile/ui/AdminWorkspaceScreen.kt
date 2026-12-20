package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.AdminWorkspaceDomain
import com.haochat.mobile.adminWindow
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.lifecycleConfirmation
import com.haochat.mobile.model.*
import com.haochat.mobile.office.AlertFilter
import com.haochat.mobile.office.EnterpriseSection
import com.haochat.mobile.office.MemberCriteria
import com.haochat.mobile.office.reviewMember
import com.haochat.mobile.office.allowedActions
import com.haochat.mobile.office.canTransitionTo
import com.haochat.mobile.office.filterAlertPage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdminWorkspaceScreen(state: MainUiState, viewModel: MainViewModel) {
    BackHandler { viewModel.closeAdminWorkspace() }
    AdminWorkspaceSurface(
        state = state,
        onBack = viewModel::closeAdminWorkspace,
        onRetry = viewModel::retryAdminWorkspace,
        onSelectDomain = viewModel::selectAdminDomain,
        onLifecycle = viewModel::changeAdminMemberLifecycle,
        onRtcPolicy = viewModel::updateAdminRtcPolicy,
        onAlert = viewModel::handleAdminRiskAlert,
        onPage = viewModel::moveAdminPage,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdminWorkspaceSurface(
    state: MainUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectDomain: (AdminWorkspaceDomain) -> Unit,
    onLifecycle: (String, String, String, String) -> Unit,
    onRtcPolicy: (Boolean, Boolean, Boolean, Boolean, String, String) -> Unit,
    onAlert: (String, String, String, String) -> Unit,
    onPage: (Int) -> Unit = {},
    initialSection: EnterpriseSection? = null,
) {
    val access = state.adminAccess
    val domains = remember(access) { visibleAdminDomains(access) }
    var section by remember(state.session?.tenantId, state.session?.userId, state.adminDomain, initialSection) {
        mutableStateOf(initialSection)
    }
    Scaffold(
        bottomBar = {
            val (page, next) = state.adminWindow()
            if (state.adminError == null && (next || page > 0)) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ onPage(page - 1) }, enabled = !state.adminLoading && !state.adminWriting && page > 0) { Text("上一页") }
                    Text("第 ${page + 1} 页")
                    TextButton({ onPage(page + 1) }, enabled = !state.adminLoading && !state.adminWriting && next) { Text("下一页") }
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("移动管理工作区", fontWeight = FontWeight.SemiBold)
                        Text(adminDomainSubtitle(state.adminDomain), fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                        IconButton(onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回个人中心")
                    }
                },
                actions = {
                    IconButton(onRetry, enabled = !state.adminLoading && !state.adminWriting) {
                        Icon(Icons.Default.Refresh, "刷新管理数据")
                    }
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val wide = maxWidth >= 720.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    AdminDomainRail(domains, state.adminDomain, onSelectDomain,
                        Modifier.width(224.dp).fillMaxHeight())
                    VerticalDivider()
                    AdminDomainContent(state, section, { section = it }, onRetry, onLifecycle, onRtcPolicy, onAlert,
                        Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    AdminDomainTabs(domains, state.adminDomain, onSelectDomain)
                    AdminDomainContent(state, section, { section = it }, onRetry, onLifecycle, onRtcPolicy, onAlert,
                        Modifier.weight(1f))
                }
            }
            if (state.adminLoading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun AdminDomainTabs(
    domains: List<AdminWorkspaceDomain>, selected: AdminWorkspaceDomain,
    onSelect: (AdminWorkspaceDomain) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        domains.forEach { domain ->
            FilterChip(selected == domain, { onSelect(domain) }, { Text(adminDomainLabel(domain)) },
                leadingIcon = { Icon(adminDomainIcon(domain), null, Modifier.size(18.dp)) })
        }
    }
}

@Composable
private fun AdminDomainRail(
    domains: List<AdminWorkspaceDomain>, selected: AdminWorkspaceDomain,
    onSelect: (AdminWorkspaceDomain) -> Unit, modifier: Modifier,
) {
    NavigationRail(modifier) {
        Spacer(Modifier.height(16.dp))
        domains.forEach { domain ->
            NavigationRailItem(
                selected = selected == domain,
                onClick = { onSelect(domain) },
                icon = { Icon(adminDomainIcon(domain), null) },
                label = { Text(adminDomainLabel(domain)) },
                alwaysShowLabel = true,
            )
        }
    }
}

@Composable
private fun AdminDomainContent(
    state: MainUiState,
    section: EnterpriseSection?,
    selectSection: (EnterpriseSection?) -> Unit,
    onRetry: () -> Unit,
    onLifecycle: (String, String, String, String) -> Unit,
    onRtcPolicy: (Boolean, Boolean, Boolean, Boolean, String, String) -> Unit,
    onAlert: (String, String, String, String) -> Unit,
    modifier: Modifier,
) {
    val error = state.adminError
    when {
        state.adminDomain !in visibleAdminDomains(state.adminAccess) -> Box(modifier, contentAlignment = Alignment.Center) {
            Text("当前角色或设备未授权")
        }
        state.adminWriting -> Box(modifier, contentAlignment = Alignment.Center) { Text("正在提交管理操作…") }
        error != null -> Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            HaoChatStatePanel(
                HaoChatStatePresentation(
                    title = if (error.contains("网络")) "管理数据暂不可用" else "无法访问管理数据",
                    supportingText = error,
                    tone = if (error.contains("不允许") || error.contains("权限")) HaoChatStateTone.RESTRICTED
                    else HaoChatStateTone.ERROR,
                    actionLabel = "重试",
                ),
                onAction = onRetry,
            )
        }
        state.adminLoading -> Box(modifier, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("正在安全加载管理摘要…", Modifier.padding(top = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        else -> Column(modifier) {
            state.adminReceipt?.let {
                Text(it, Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.primary)
            }
            val body = Modifier.weight(1f)
            when (state.adminDomain) {
                AdminWorkspaceDomain.ENTERPRISE -> EnterpriseAdminContent(state, section, selectSection,
                    onRetry, onLifecycle, onRtcPolicy, body)
                AdminWorkspaceDomain.PLATFORM -> PlatformAdminContent(state.mobilePlatformSummary, body)
                AdminWorkspaceDomain.OPERATIONS -> OperationsAdminContent(state.mobileOperationsSummary, false, onAlert, body)
                AdminWorkspaceDomain.SECURITY -> OperationsAdminContent(state.mobileOperationsSummary, true, onAlert, body)
            }
        }
    }
}

@Composable
private fun EnterpriseAdminContent(
    state: MainUiState,
    selected: EnterpriseSection?,
    select: (EnterpriseSection?) -> Unit,
    onRetry: () -> Unit,
    onLifecycle: (String, String, String, String) -> Unit,
    onRtcPolicy: (Boolean, Boolean, Boolean, Boolean, String, String) -> Unit,
    modifier: Modifier,
) {
    var criteria by remember(state.session) { mutableStateOf(MemberCriteria()) }
    var details by remember(state.session, selected, state.adminLifecycleUsers, state.adminLoading) {
        mutableStateOf<LifecycleUser?>(null)
    }
    var lifecycleTarget by remember(state.session, selected, state.adminLifecycleUsers, state.adminLoading) {
        mutableStateOf<LifecycleUser?>(null)
    }
    var rtcPolicyDialog by remember { mutableStateOf(false) }
    val members = remember(criteria, state.adminLifecycleUsers) {
        state.adminLifecycleUsers.filter(criteria::matches)
    }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected == null, { select(null) }, { Text("概览") })
            EnterpriseSection.entries.forEach { part ->
                val label = if (part in state.adminUnavailable) "${part.title} · 待刷新" else part.title
                FilterChip(selected == part, { select(part) }, { Text(label) })
            }
        }
        val page = selected
        if (page != null && page in state.adminUnavailable) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                AdminNotice("${page.title}暂不可用", "本次未能取得完整数据，已清除旧内容。可查看其他分区，或点击右上角刷新。")
                OutlinedButton(onRetry, Modifier.padding(top = 12.dp)) { Text("刷新管理数据") }
            }
        } else key(page) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (page) {
                    null -> {
                        item {
                            HaoChatPageHeader(
                                title = "企业管理概览",
                                subtitle = "查看本企业的组织、成员和权限设置",
                                eyebrow = "TENANT_ADMIN",
                            )
                        }
                        item { AdminMetricGrid(state.enterpriseAdminDashboard) }
                        item {
                            AdminNotice("安全边界", "管理工作区不会展示消息正文、文件内容、文档内容、令牌或邀请密钥。")
                        }
                        if (state.adminUnavailable.isNotEmpty()) item {
                            AdminNotice("部分数据暂不可用", state.adminUnavailable.joinToString("、") { it.title } + " · 请刷新后核对。")
                        }
                        item { AdminSectionTitle("群治理", "${state.groups.size} 个可见群；成员与内容按群权限隔离") }
                        if (state.groups.isEmpty()) item { AdminEmpty("暂无可治理群组") }
                        items(state.groups.take(12), key = { "admin-group-${it.id}" }) { group ->
                            AdminListRow(Icons.Default.Groups, group.title,
                                "${group.memberCount} 人 · ${group.groupType} · ${if (group.muteAll) "全员禁言" else "正常发言"}")
                        }
                        item { AdminNotice("安全操作范围", "跨企业、导出、凭据轮换和临时接管请使用浏览器审批流程。") }
                    }
                    EnterpriseSection.ORGANIZATION -> {
                        item { AdminSectionTitle("组织与岗位", "部门 ${state.adminDepartments.size} · 岗位 ${state.adminPositions.size}") }
                        if (state.adminDepartments.isEmpty() && state.adminPositions.isEmpty()) item { AdminEmpty("尚未配置组织层级") }
                        items(state.adminDepartments, key = { "department-${it.id}" }) { department ->
                            AdminListRow(Icons.Default.AccountTree, department.name,
                                "${if (department.parentId == null) "根部门" else "下级部门"} · ${statusLabel(department.status)}")
                        }
                        items(state.adminPositions, key = { "position-${it.id}" }) { position ->
                            AdminListRow(Icons.Default.Badge, position.name,
                                listOf(position.description, statusLabel(position.status)).filter(String::isNotBlank).joinToString(" · "))
                        }
                    }
                    EnterpriseSection.MEMBERS -> {
                        item { AdminSectionTitle("成员生命周期", "高风险动作必须填写原因并输入精确确认词") }
                        item {
                            MemberFilters(state.adminLifecycleUsers, criteria, members.size) { criteria = it }
                        }
                        if (members.isEmpty()) item { AdminEmpty(if (state.adminLifecycleUsers.isEmpty()) "暂无成员" else "没有匹配的成员") }
                        items(members, key = { "member-${it.id}" }) { member ->
                            ListItem(
                                modifier = Modifier.clickable { details = member },
                                headlineContent = { Text(member.displayName, fontWeight = FontWeight.SemiBold) },
                                supportingContent = {
                                    Text("@${member.username} · ${identityRoleLabel(member.role)} · ${statusLabel(member.status)}")
                                },
                                leadingContent = { Avatar(member.displayName, size = 42) },
                                trailingContent = { Icon(Icons.Default.ChevronRight, "核对成员资料") },
                            )
                            HorizontalDivider()
                        }
                    }
                    EnterpriseSection.ROLES -> {
                        item { AdminSectionTitle("角色与数据范围", "角色 ${state.adminRoles.size} · 授权 ${state.adminRoleAssignments.size}") }
                        if (state.adminRoles.isEmpty()) item { AdminEmpty("尚未配置自定义角色") }
                        items(state.adminRoles, key = { "role-${it.id}" }) { role ->
                            AdminListRow(Icons.Default.AdminPanelSettings, role.name,
                                "${role.description.ifBlank { "企业角色" }} · ${role.permissions.size} 项权限")
                        }
                        item {
                            val scoped = state.adminRoleAssignments.count { it.scopeType != "TENANT" }
                            AdminNotice("数据范围", "${state.adminRoleAssignments.size} 个角色授权，其中 $scoped 个受部门或指定范围限制。移动端仅显示摘要。")
                        }
                    }
                    EnterpriseSection.LOGIN -> {
                        item { AdminSectionTitle("登录、邀请与设备策略", "安全策略只读摘要") }
                        item { LoginPolicyCard(state.adminLoginPolicy, state.adminInvitations) }
                        item {
                            AdminNotice("邀请安全边界", "移动端不创建、复制或展示一次性邀请口令；创建/撤销邀请需进入浏览器管理端的更强确认流程。")
                        }
                        item { AdminNotice("业务权限说明", "审批和考勤请在工作台处理。管理员身份不会自动授予文档预览、编辑、下载或外发权限。") }
                    }
                    EnterpriseSection.MEDIA -> {
                        item { AdminSectionTitle("通话与会议", "管理企业内的语音、视频和弱网设置") }
                        item {
                            RtcPolicyCard(state.adminRtcPolicy, state.adminMeetingPolicy, state.adminRtcQualitySummary) {
                                rtcPolicyDialog = true
                            }
                        }
                    }
                }
            }
        }
    }
    details?.let(state::reviewMember)?.let { review ->
        MemberReviewDialog(review, close = { details = null }, manage = {
            details = null
            lifecycleTarget = review.member
        })
    }
    lifecycleTarget?.takeIf { state.reviewMember(it)?.mayChange == true }?.let { member ->
        LifecycleActionDialog(member, onDismiss = { lifecycleTarget = null }) { action, reason, confirmation ->
            lifecycleTarget = null
            onLifecycle(member.id, action, reason, confirmation)
        }
    }
    if (rtcPolicyDialog && state.adminRtcPolicy != null) {
        RtcPolicyDialog(requireNotNull(state.adminRtcPolicy), { rtcPolicyDialog = false }) {
                enabled, audio, video, audioFirst, reason, confirmation ->
            rtcPolicyDialog = false
            onRtcPolicy(enabled, audio, video, audioFirst, reason, confirmation)
        }
    }
}

@Composable
private fun PlatformAdminContent(summary: MobilePlatformSummary?, modifier: Modifier) {
    var query by remember(summary?.page) { mutableStateOf("") }
    val tenants = summary?.tenants.orEmpty().filter {
        it.name.contains(query.trim(), true) || it.code.contains(query.trim(), true)
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            HaoChatPageHeader(
                title = "平台运营摘要",
                subtitle = "只读查看租户状态和成员数量",
                eyebrow = "PLATFORM_OPERATOR",
            )
        }
        item { AdminMetricGrid(summary?.dashboard) }
        item {
            AdminNotice("移动端受限", "租户停用、治理角色变更、跨租户处置、导出和生产部署需要浏览器端审批、二次验证与完整影响确认。")
        }
        item { AdminSectionTitle("租户元数据", "本页匹配 ${tenants.size} 项，不包含业务正文") }
        item { AdminPageSearch(query, "本页租户名称或代码") { query = it } }
        if (tenants.isEmpty()) item { AdminEmpty(if (query.isBlank()) "本页暂无可见租户" else "本页没有匹配的租户") }
        items(tenants, key = { it.id }) { tenant ->
            AdminListRow(Icons.Default.Domain, tenant.name,
                "${tenant.code} · ${statusLabel(tenant.status)} · ${tenant.userCount} 位成员")
        }
    }
}

@Composable
private fun AdminPageSearch(query: String, label: String, change: (String) -> Unit) {
    OutlinedTextField(query, { change(it.take(80)) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label) }, leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton({ change("") }) { Icon(Icons.Default.Close, "清除查找") } })
}

@Composable
private fun OperationsAdminContent(
    summary: MobileOperationsSummary?, securityOnly: Boolean,
    onAlert: (String, String, String, String) -> Unit,
    modifier: Modifier,
) {
    var alertTarget by remember(summary, securityOnly) { mutableStateOf<RiskAlert?>(null) }
    var query by remember(summary?.page, securityOnly) { mutableStateOf("") }
    var filter by remember(summary?.page, securityOnly) { mutableStateOf(AlertFilter.ALL) }
    val alerts = filterAlertPage(summary?.riskAlerts.orEmpty(), filter, query)
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            HaoChatPageHeader(
                title = if (securityOnly) "安全审计" else "运行与集成",
                subtitle = if (securityOnly) "仅展示审计元数据与风险告警" else "健康、备份、队列和集成配置摘要",
                eyebrow = if (securityOnly) "SECURITY_AUDITOR" else "OPERATIONS",
            )
        }
        item { AdminMetricGrid(summary?.dashboard) }
        summary?.readiness?.takeUnless { securityOnly }?.let { readiness ->
            item { AdminSectionTitle("运行状态", "生成于 ${compactTime(readiness.generatedAt)}") }
            item {
                AdminPolicyGrid(listOf(
                    Triple("服务", statusLabel(readiness.runtimeStatus), Icons.Default.MonitorHeart),
                    Triple("存储", statusLabel(readiness.storageStatus), Icons.Default.Storage),
                    Triple("备份", statusLabel(readiness.backupStatus), Icons.Default.Backup),
                    Triple("投递失败", readiness.webhookDeadLetters?.toString() ?: "暂无数据", Icons.Default.ErrorOutline),
                ))
            }
            if (!securityOnly) {
                item { AdminSectionTitle("集成配置", "配置完成不代表已通过实际连通测试") }
                item { IntegrationStatus(readiness.capabilities) }
                item { QueueSummaryCard(readiness, summary.openPlatform) }
            }
        }
        item { AdminSectionTitle("风险告警", "本页匹配 ${alerts.size} 项；处置需要原因并记录审计") }
        item { AdminPageSearch(query, "本页告警标题或类型") { query = it } }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AlertFilter.entries.forEach { option -> FilterChip(filter == option, { filter = option }, { Text(option.label) }) }
            }
        }
        if (alerts.isEmpty()) item { AdminEmpty(if (summary?.riskAlerts.isNullOrEmpty()) "本页没有可见风险告警" else "本页没有匹配的告警") }
        items(alerts, key = { "alert-${it.id}" }) { alert ->
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius)) {
                ListItem(
                    headlineContent = { Text(alert.title, fontWeight = FontWeight.SemiBold) },
                    supportingContent = {
                        Text("${alert.severity} · ${statusLabel(alert.status)} · ${alert.occurrenceCount} 次\n${alert.summary}",
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    },
                    leadingContent = { Icon(Icons.Default.GppMaybe, null,
                        tint = if (alert.severity == "CRITICAL") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary) },
                    trailingContent = {
                        if (securityOnly && alert.canTransitionTo("RESOLVED")) {
                            TextButton({ alertTarget = alert }) { Text("处置") }
                        }
                    },
                )
            }
        }
        item { AdminSectionTitle("审计元数据", "不显示消息、文件、文档、SDP、ICE 或媒体内容") }
        if (summary == null || summary.auditEvents.isEmpty()) item { AdminEmpty("暂无可见审计元数据") }
        items(summary?.auditEvents.orEmpty(), key = { "audit-${it.id}" }) { event ->
            AdminListRow(Icons.AutoMirrored.Filled.FactCheck, event.eventType,
                "${event.targetType} · ${compactTime(event.createdAt)} · 请求 ${event.requestId ?: "未提供"}")
        }
        item {
            AdminNotice("强安全边界", "凭据轮换/吊销、备份恢复、冒充、批量导出、跨租户修改和生产发布在移动端不可用，必须进入更强浏览器审批流程。")
        }
    }
    alertTarget?.let { alert ->
        AlertResolutionDialog(alert, onDismiss = { alertTarget = null }) { status, reason, confirmation ->
            alertTarget = null
            onAlert(alert.id, status, reason, confirmation)
        }
    }
}

@Composable
private fun AdminMetricGrid(dashboard: AdminDashboard?) {
    if (dashboard == null) {
        AdminEmpty("暂无统计摘要")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HaoChatMetricCard("活跃成员", dashboard.activeUsers.toString(), "仅统计元数据", Modifier.weight(1f), Icons.Default.People)
            HaoChatMetricCard("开放告警", dashboard.openAlerts.toString(), "待处理风险", Modifier.weight(1f), Icons.Default.Warning,
                dashboard.openAlerts > 0)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HaoChatMetricCard("消息量", dashboard.messages.toString(), "不含正文", Modifier.weight(1f), Icons.Default.Forum)
            HaoChatMetricCard("文件量", dashboard.files.toString(), "不含内容", Modifier.weight(1f), Icons.Default.Folder)
        }
    }
}

@Composable
private fun AdminSectionTitle(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().semantics { heading() }) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AdminListRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius)) {
        ListItem(
            headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
            supportingContent = { Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        )
    }
}

@Composable
private fun AdminNotice(title: String, text: String) {
    HaoChatStatePanel(HaoChatStatePresentation(title, text, HaoChatStateTone.INFO))
}

@Composable
private fun AdminEmpty(text: String) {
    HaoChatStatePanel(HaoChatStatePresentation("暂无数据", text, HaoChatStateTone.NEUTRAL))
}

@Composable
private fun LoginPolicyCard(policy: LoginPolicy?, invitations: List<AdminInvitation>) {
    if (policy == null) { AdminEmpty("登录策略尚未加载"); return }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(policy.tenantName, fontWeight = FontWeight.SemiBold)
            PolicyLine("密码登录", policy.passwordEnabled)
            PolicyLine("邮箱验证码", policy.emailCodeEnabled)
            PolicyLine("手机验证码", policy.phoneCodeEnabled)
            PolicyLine("邀请注册", policy.invitationRegistrationEnabled)
            PolicyLine("开放注册", policy.openRegistrationEnabled)
            HorizontalDivider()
            Text("有效邀请 ${invitations.count { it.revokedAt == null }} · 邀请 token 不在移动端展示或复制",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PolicyLine(label: String, enabled: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        AssistChip({}, { Text(if (enabled) "已启用" else "已关闭") }, enabled = false)
    }
}

@Composable
private fun RtcPolicyCard(
    rtc: RtcTenantPolicy?, meeting: RtcMeetingPolicy?, quality: List<RtcQualitySummarySample>, onEdit: () -> Unit,
) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("通话与会议策略", fontWeight = FontWeight.SemiBold)
            Text(if (rtc?.enabled == true) "控制面已启用" else "通话控制面已关闭",
                color = MaterialTheme.colorScheme.primary)
            Text("音频 ${yesNo(rtc?.audioEnabled)} · 视频 ${yesNo(rtc?.videoEnabled)} · 弱网音频优先 ${yesNo(rtc?.weakNetworkAudioFirst)}")
            Text("会议 ${yesNo(meeting?.enabled)} · 上限 ${meeting?.maxParticipants ?: 0} 人 · 屏幕共享 ${yesNo(meeting?.screenShareEnabled)}")
            val degraded = quality.count { it.qualityLevel in setOf("POOR", "CRITICAL") }
            val failed = quality.count { !it.failureCode.isNullOrBlank() }
            Text(if (quality.isEmpty()) "质量摘要：暂无经服务端授权的遥测样本"
                else "质量摘要：最近 ${quality.size} 条 · 弱网 $degraded · 失败 $failed")
            Text("启用策略后仍需配置媒体服务，并在两台设备上验证通话效果。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onEdit, Modifier.fillMaxWidth(), enabled = rtc != null) { Text("修改本企业 RTC 策略") }
        }
    }
}

@Composable
private fun RtcPolicyDialog(
    policy: RtcTenantPolicy,
    onDismiss: () -> Unit,
    onConfirm: (Boolean, Boolean, Boolean, Boolean, String, String) -> Unit,
) {
    var enabled by remember { mutableStateOf(policy.enabled) }
    var audio by remember { mutableStateOf(policy.audioEnabled) }
    var video by remember { mutableStateOf(policy.videoEnabled) }
    var audioFirst by remember { mutableStateOf(policy.weakNetworkAudioFirst) }
    var reason by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改 RTC 租户策略") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("影响本企业后续通话入口与能力选择；不会安装媒体引擎、配置 TURN/SFU 或改变外部就绪度。")
                listOf(
                    "启用通话控制面" to (enabled to { value: Boolean -> enabled = value }),
                    "允许语音" to (audio to { value: Boolean -> audio = value }),
                    "允许视频" to (video to { value: Boolean -> video = value }),
                    "弱网时优先语音" to (audioFirst to { value: Boolean -> audioFirst = value }),
                ).forEach { item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.first, Modifier.weight(1f))
                        Switch(item.second.first, item.second.second)
                    }
                }
                OutlinedTextField(reason, { reason = it.take(500) }, label = { Text("原因与影响说明") }, minLines = 2)
                OutlinedTextField(confirmation, { confirmation = it.take(60) },
                    label = { Text("输入确认词 CONFIRM_RTC_POLICY_CHANGE") }, singleLine = true)
            }
        },
        confirmButton = {
            Button({ onConfirm(enabled, audio, video, audioFirst, reason, confirmation) },
                enabled = reason.trim().length >= 2 && confirmation == "CONFIRM_RTC_POLICY_CHANGE") {
                Text("保存策略")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun AdminPolicyGrid(items: List<Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    HaoChatMetricCard(item.first, item.second, "运行摘要", Modifier.weight(1f), item.third)
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QueueSummaryCard(readiness: OperationsReadiness, openPlatform: OpenPlatformOperationsSummary) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("队列与开放平台", fontWeight = FontWeight.SemiBold)
            Text("实时待发 ${readiness.realtimeOutboxPending ?: 0} · 重试 ${readiness.realtimeOutboxRetrying ?: 0}")
            Text("Webhook 重试 ${readiness.webhookRetryPending ?: 0} · 死信 ${readiness.webhookDeadLetters ?: 0}")
            Text("应用 ${openPlatform.activeApplications}/${openPlatform.applications} · Webhook ${openPlatform.activeWebhooks}/${openPlatform.webhooks} · Bot ${openPlatform.activeBotInstallations}/${openPlatform.bots}")
        }
    }
}

@Composable
private fun LifecycleActionDialog(
    member: LifecycleUser, onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit,
) {
    val actions = lifecycleActions(member.status)
    var action by remember(member.id) { mutableStateOf(actions.firstOrNull()?.first.orEmpty()) }
    var reason by remember(member.id) { mutableStateOf("") }
    var confirmation by remember(member.id, action) { mutableStateOf("") }
    val expected = lifecycleConfirmation(action).orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理 ${member.displayName}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("@${member.username} · ${statusLabel(member.status)}")
                Text("此操作会影响登录与现有会话，并写入审计。")
                actions.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { action = option.first }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(action == option.first, { action = option.first })
                        Text(option.second)
                    }
                }
                OutlinedTextField(reason, { reason = it.take(500) }, label = { Text("原因与影响说明") }, minLines = 2)
                OutlinedTextField(confirmation, { confirmation = it.take(40) },
                    label = { Text("输入确认词 $expected") }, singleLine = true)
            }
        },
        confirmButton = {
            Button({ onConfirm(action, reason, confirmation) },
                enabled = action.isNotBlank() && reason.trim().length >= 2 && confirmation == expected) { Text("确认执行") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun AlertResolutionDialog(alert: RiskAlert, onDismiss: () -> Unit, onConfirm: (String, String, String) -> Unit) {
    var status by remember(alert.id) { mutableStateOf("RESOLVED") }
    var reason by remember(alert.id) { mutableStateOf("") }
    var confirmation by remember(alert.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("处置风险告警") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(alert.title, fontWeight = FontWeight.SemiBold)
                Text("处置只更新告警状态，不提供跨租户、导出、冒充或生产变更能力。")
                Row {
                    listOf("INVESTIGATING" to "调查中", "RESOLVED" to "已解决").filter { alert.canTransitionTo(it.first) }.forEach { option ->
                        FilterChip(status == option.first, { status = option.first }, { Text(option.second) },
                            Modifier.padding(end = 8.dp))
                    }
                }
                OutlinedTextField(reason, { reason = it.take(1000) }, label = { Text("处置依据与影响说明") }, minLines = 3)
                OutlinedTextField(confirmation, { confirmation = it.take(40) },
                    label = { Text("输入确认词 CONFIRM_ALERT_HANDLING") }, singleLine = true)
                Text("提交将记录操作者、设备、请求与结果。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button({ onConfirm(status, reason, confirmation) },
            enabled = reason.trim().length >= 2 && confirmation == "CONFIRM_ALERT_HANDLING") { Text("提交处置") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun visibleAdminDomains(access: AdminAccess?): List<AdminWorkspaceDomain> = buildList {
    if (access?.enterpriseAdmin == true) add(AdminWorkspaceDomain.ENTERPRISE)
    if (access?.platformOperator == true && access.trustedDevice) add(AdminWorkspaceDomain.PLATFORM)
    if (access?.operations == true && access.trustedDevice) add(AdminWorkspaceDomain.OPERATIONS)
    if (access?.securityAuditor == true && access.trustedDevice) add(AdminWorkspaceDomain.SECURITY)
}

internal fun lifecycleActions(status: String): List<Pair<String, String>> = when (status.uppercase()) {
    "ACTIVE" -> listOf("FREEZE" to "冻结账号", "DEACTIVATE" to "停用账号", "TERMINATE" to "终止账号")
    "FROZEN", "LOCKED", "DEACTIVATED" -> listOf("RESTORE" to "恢复账号", "TERMINATE" to "终止账号")
    else -> emptyList()
}



private fun adminDomainLabel(domain: AdminWorkspaceDomain): String = when (domain) {
    AdminWorkspaceDomain.ENTERPRISE -> "企业"
    AdminWorkspaceDomain.PLATFORM -> "平台"
    AdminWorkspaceDomain.OPERATIONS -> "运维"
    AdminWorkspaceDomain.SECURITY -> "安全"
}

private fun adminDomainSubtitle(domain: AdminWorkspaceDomain): String = when (domain) {
    AdminWorkspaceDomain.ENTERPRISE -> "本企业权限和策略"
    AdminWorkspaceDomain.PLATFORM -> "平台租户元数据"
    AdminWorkspaceDomain.OPERATIONS -> "运行、备份与集成"
    AdminWorkspaceDomain.SECURITY -> "告警与审计元数据"
}

private fun adminDomainIcon(domain: AdminWorkspaceDomain) = when (domain) {
    AdminWorkspaceDomain.ENTERPRISE -> Icons.Default.Domain
    AdminWorkspaceDomain.PLATFORM -> Icons.Default.Public
    AdminWorkspaceDomain.OPERATIONS -> Icons.Default.MonitorHeart
    AdminWorkspaceDomain.SECURITY -> Icons.Default.Security
}

internal fun statusLabel(value: String): String = when (value.uppercase()) {
    "READY" -> "已配置"
    "ACTIVE", "UP", "FRESH" -> "正常"
    "INACTIVE", "DISABLED" -> "未启用"
    "LOCKED" -> "已锁定"
    "FROZEN" -> "已冻结"
    "DEACTIVATED" -> "已停用"
    "TERMINATED" -> "已终止"
    "STALE" -> "已过期"
    "MISSING" -> "缺少数据"
    "OPEN" -> "待处理"
    "ACKNOWLEDGED" -> "已确认"
    "INVESTIGATING" -> "调查中"
    "RESOLVED" -> "已解决"
    "FALSE_POSITIVE" -> "误报"
    else -> value
}

private fun yesNo(value: Boolean?): String = if (value == true) "允许" else "关闭"
private fun compactTime(value: String): String = EventTime.AUDIT.display(value)
