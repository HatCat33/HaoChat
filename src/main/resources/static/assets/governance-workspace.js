"use strict";

// Each panel owns its most recent read and its pending change. No persistent client cache.
function createGovernanceWorkspace({$, state, api, notice, row, action, option, session, confirm, prompt}) {
    const roles = {PLATFORM_OPERATOR: "平台运营", OPERATIONS: "运维", SECURITY_AUDITOR: "安全审计"};
    const sameLogin = () => Boolean(state.token && state.token === session()?.accessToken);
    const currentScope = () => [$("roleTenant").value, $("roleCode").value].join("|");
    const roleControls = ["roleTenant", "roleCode", "roleReason", "roleExpires", "reloadRoles"];
    const setBusy = (ids, busy) => ids.forEach(id => { $(id).disabled = busy; });
    const match = (term, values) => values.some(value => String(value || "").toLowerCase().includes(term));
    let roleVersion = 0, roleScope = "", roleWriting = false, users = null;
    let alertVersion = 0, alertWriting = false, alerts = null;
    let auditVersion = 0;

    async function loadGovernanceUsers() {
        if (roleWriting) return;
        const version = ++roleVersion;
        const tenant = $("roleTenant").value;
        roleScope = currentScope();
        users = null;
        $("governanceUsers").replaceChildren();
        $("roleStatus").textContent = "正在读取治理成员…";
        if (!sameLogin() || !state.access?.platformOperator) {
            $("roleStatus").textContent = "请重新验证平台管理身份";
            return;
        }
        const active = () => version === roleVersion && roleScope === currentScope() && sameLogin();
        try {
            const result = await api("/api/v1/admin/platform/governance-users" +
                (tenant ? "?tenantId=" + encodeURIComponent(tenant) : ""));
            if (!active()) return;
            users = result.filter(user => !tenant || user.tenantId === tenant);
            renderUsers();
            return true;
        } catch (error) {
            if (!active()) return;
            $("roleStatus").textContent = "读取失败，请刷新成员后重试";
            throw error;
        }
    }

    function renderUsers() {
        if (!users || !sameLogin() || currentScope() !== roleScope) return;
        const version = roleVersion;
        const selected = $("roleCode").value;
        const query = $("roleSearch").value.trim().toLowerCase();
        const filter = $("roleFilter").value;
        const box = $("governanceUsers");
        box.replaceChildren();
        const visible = users.filter(user => match(query, [user.displayName, user.username, user.tenantName, user.tenantCode]) &&
            (filter === "ALL" || user.roles.includes(selected) === (filter === "HAS")));
        $("roleStatus").textContent = "当前结果 " + visible.length + " / " + users.length + " 人";
        for (const user of visible) {
            const has = user.roles.includes(selected);
            const buttons = [];
            if (state.me.id !== user.id && roles[selected] && !roleWriting) {
                buttons.push(action(has ? "撤销所选角色" : "授予所选角色", () => changeRole(user, version, selected, has), has));
            }
            const summary = user.roles.map(role => roles[role] || role).join("、") || "无平台治理角色";
            box.append(row(user.displayName + "（" + user.username + "）",
                user.tenantName + "（" + user.tenantCode + "） · " + summary, user.status, buttons));
        }
        if (!visible.length) box.append(row("没有匹配的成员", "请调整企业、姓名或授权状态", null));
    }

    async function changeRole(user, version, role, revoke) {
        const valid = () => !roleWriting && sameLogin() && version === roleVersion && currentScope() === roleScope &&
            users?.includes(user) && state.access?.platformOperator && user.id !== state.me.id &&
            role === $("roleCode").value && user.roles.includes(role) === revoke;
        if (!valid()) return;
        const reason = $("roleReason").value.trim();
        if (!reason) return notice("请先填写角色变更原因", "error");
        const date = !revoke && $("roleExpires").value ? new Date($("roleExpires").value) : null;
        if (date && !(date.getTime() > Date.now())) return notice("到期时间必须晚于当前时间", "error");
        const summary = [(revoke ? "撤销" : "授予") + roles[role] + "角色？",
            user.tenantName + "（" + user.tenantCode + "）", user.displayName + " · @" + user.username,
            revoke ? "撤销后该授权失效" : "到期时间 " + (date ? date.toLocaleString() : "未设置"), "原因 " + reason];
        if (!confirm(summary.join("\n")) || !valid()) return;
        roleWriting = true;
        setBusy(roleControls, true);
        renderUsers();
        let committed = false;
        try {
            await api("/api/v1/admin/platform/governance-users/" + encodeURIComponent(user.id) + "/roles/" + role,
                {method: revoke ? "DELETE" : "PUT", body: JSON.stringify({reason, expiresAt: date?.toISOString() || null,
                    confirmation: "CONFIRM_GOVERNANCE_ROLE_CHANGE"})});
            committed = true;
        } catch (error) {
            if (sameLogin()) notice("变更未确认，请先刷新核对再决定是否重试", "error");
        } finally {
            roleWriting = false;
            setBusy(roleControls, false);
        }
        if (!sameLogin()) return;
        if (committed) {
            $("roleReason").value = "";
            $("roleExpires").value = "";
            notice("治理角色已更新并写入目标企业审计", "success");
        }
        try { await loadGovernanceUsers(); }
        catch { if (committed) notice("角色已更新，但列表刷新失败，请勿重复提交", "error"); }
    }

    async function loadAlerts() {
        if (alertWriting) return;
        const version = ++alertVersion;
        alerts = null;
        $("alerts").replaceChildren();
        $("alertSummary").textContent = "正在读取告警…";
        if (!sameLogin() || !(state.access?.securityAuditor || state.access?.operations)) {
            $("alertSummary").textContent = "请重新验证运维身份";
            return;
        }
        try {
            const result = await api("/api/v1/admin/operations/risk-alerts");
            if (version !== alertVersion || !sameLogin()) return;
            alerts = result;
            const severity = $("alertSeverity");
            const previous = severity.value;
            severity.replaceChildren();
            option(severity, "ALL", "全部级别");
            const levels = [...new Set(alerts.map(item => item.severity))].sort();
            for (const level of levels) option(severity, level, level);
            severity.value = levels.includes(previous) ? previous : "ALL";
            renderAlerts();
        } catch (error) {
            if (version !== alertVersion || !sameLogin()) return;
            $("alertSummary").textContent = "读取失败，请刷新告警";
            throw error;
        }
    }

    function renderAlerts() {
        if (!alerts || !sameLogin()) return;
        const version = alertVersion;
        const status = $("alertStatus").value;
        const severity = $("alertSeverity").value;
        const term = $("alertSearch").value.trim().toLowerCase();
        const visible = alerts.filter(item => (status === "ALL" || item.status === status) &&
            (severity === "ALL" || item.severity === severity) && match(term, [item.title, item.type]));
        const box = $("alerts");
        box.replaceChildren();
        $("alertSummary").textContent = "当前结果 " + visible.length + " / " + alerts.length + " 条";
        for (const item of visible) {
            const buttons = [];
            if (!alertWriting && state.access.securityAuditor && ["OPEN", "INVESTIGATING"].includes(item.status)) {
                if (item.status === "OPEN") buttons.push(action("开始调查", () => handleAlert(item, version, "INVESTIGATING")));
                buttons.push(action("关闭告警", () => handleAlert(item, version, "RESOLVED"), true));
            }
            box.append(row(item.title + " · " + item.type, item.summary + " · 出现 " + item.occurrenceCount +
                " 次 · 最近 " + new Date(item.lastSeenAt).toLocaleString() + (item.resolution ? " · " + item.resolution : ""),
                item.severity + " " + item.status, buttons));
        }
        if (!visible.length) box.append(row(alerts.length ? "没有匹配的告警" : "暂无风险告警", "可调整筛选或刷新数据", null));
    }

    async function handleAlert(item, version, status) {
        const active = () => !alertWriting && sameLogin() && state.access?.securityAuditor &&
            version === alertVersion && alerts?.includes(item);
        if (!active()) return;
        const closing = status === "RESOLVED";
        const resolution = prompt(closing ? "请输入最终处置结论" : "请输入调查说明")?.trim();
        if (!resolution || !confirm([closing ? "确认关闭告警？" : "确认开始调查？", item.title,
            item.type + " · " + item.severity, resolution].join("\n")) || !active()) return;
        alertWriting = true;
        setBusy(["scanAlerts", "reloadAlerts"], true);
        renderAlerts();
        let committed = false;
        try {
            await api("/api/v1/admin/operations/risk-alerts/" + encodeURIComponent(item.id),
                {method: "PUT", body: JSON.stringify({status, resolution, confirmation: "CONFIRM_ALERT_HANDLING"})});
            committed = true;
            if (sameLogin()) notice("告警状态已更新，原始证据仍保留", "success");
        } catch {
            if (sameLogin()) notice("处置结果未确认，请刷新核对后再操作", "error");
        } finally {
            alertWriting = false;
            setBusy(["scanAlerts", "reloadAlerts"], false);
        }
        if (sameLogin()) try { await loadAlerts(); }
        catch { if (committed) notice("告警已更新，刷新失败，请勿重复提交", "error"); }
    }

    async function searchAudit() {
        const version = ++auditVersion;
        const query = new URLSearchParams({limit: $("auditLimit").value || "100"});
        for (const [id, key] of [["auditTenant", "tenantId"], ["auditType", "eventType"]]) {
            const term = $(id).value.trim();
            if (term) query.set(key, term);
        }
        const table = $("audits");
        table.replaceChildren();
        if (!sameLogin()) return;
        try {
            const events = await api("/api/v1/admin/operations/audit-events?" + query);
            if (version !== auditVersion || !sameLogin()) return;
            for (const event of events) {
                const tr = document.createElement("tr");
                for (const value of [new Date(event.createdAt).toLocaleString(), event.eventType,
                    event.tenantId || "平台", event.actorUserId || "系统", [event.targetType, event.targetId].join(" "), event.requestId || "—"]) {
                    const cell = document.createElement("td");
                    cell.textContent = value;
                    tr.append(cell);
                }
                table.append(tr);
            }
        } catch (error) {
            if (version === auditVersion && sameLogin()) throw error;
        }
    }

    $("roleSearch").oninput = renderUsers;
    $("roleFilter").onchange = renderUsers;
    $("reloadRoles").onclick = () => loadGovernanceUsers().catch(() => notice("成员刷新失败", "error"));
    $("alertStatus").onchange = $("alertSeverity").onchange = renderAlerts;
    $("alertSearch").oninput = renderAlerts;
    for (const id of ["auditTenant", "auditType", "auditLimit"]) $(id).oninput = () => {
        auditVersion++;
        $("audits").replaceChildren();
    };
    return {loadGovernanceUsers, loadAlerts, searchAudit};
}
