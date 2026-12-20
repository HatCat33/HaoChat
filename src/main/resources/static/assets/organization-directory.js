"use strict";

function createOrganizationDirectory({get, state, session, api, text, showError, clearError, confirm}) {
    const names = {INTERNAL: "内部成员", EXTERNAL: "外部协作者", VISITOR: "访客"};
    const sameLogin = () => Boolean(state.token && state.token === session()?.accessToken);
    const body = get("members");
    const status = get("directoryStatus");
    const form = get("directoryFilter");
    const editor = get("memberEditor");
    const department = get("directoryDepartment");
    const kind = get("directoryKind");
    const keyword = get("keyword");
    let version = 0, members = null, target = null, writing = false;

    function closeEditor() {
        target = null;
        get("memberOrg").value = "";
        get("memberIdentity").textContent = "";
        if (editor.open) editor.close();
    }

    function beginRefresh() {
        version++;
        members = null;
        closeEditor();
        body.replaceChildren();
        status.textContent = "正在读取可见成员…";
        return version;
    }

    function acceptRefresh(ticket, departments, rows) {
        if (!sameLogin()) return;
        const selected = department.value;
        department.replaceChildren(new Option("全部可见部门", ""));
        for (const unit of departments.filter(item => item.status === "ACTIVE")) {
            department.append(new Option(unit.name, unit.id));
        }
        if (selected && ![...department.options].some(option => option.value === selected)) {
            beginRefresh();
            status.textContent = "原部门已不可见，请重新选择范围后搜索";
            return;
        }
        department.value = selected;
        if (ticket !== version) return;
        if (selected || keyword.value.trim()) {
            search();
            return;
        }
        members = rows;
        render();
    }

    async function search() {
        if (writing) return;
        clearError();
        const ticket = beginRefresh();
        if (!sameLogin()) {
            status.textContent = "登录已变化，请重新进入组织管理";
            return;
        }
        const args = new URLSearchParams();
        if (department.value) args.set("departmentId", department.value);
        if (keyword.value.trim()) args.set("keyword", keyword.value.trim());
        try {
            const rows = await api("/api/v1/organization/directory" + (args.toString() ? "?" + args : ""));
            if (ticket !== version || !sameLogin()) return;
            members = rows;
            render();
        } catch (error) {
            if (ticket !== version || !sameLogin()) return;
            status.textContent = "成员读取失败，请再次搜索";
            showError(error);
        }
    }

    function render() {
        if (!members || !sameLogin()) return;
        closeEditor();
        body.replaceChildren();
        const list = members.filter(item => !kind.value || item.memberType === kind.value);
        status.textContent = list.length ? "当前显示 " + list.length + " / " + members.length + " 人" : "当前范围没有匹配的成员";
        const ticket = version;
        for (const item of list) {
            const row = document.createElement("tr"), identity = document.createElement("td");
            identity.append(text("span", item.displayName), document.createElement("br"), text("small", item.username, "muted"));
            const label = names[item.memberType] || "身份待核对";
            const external = item.memberType !== "INTERNAL";
            const actions = document.createElement("td");
            if (state.administrator && Object.hasOwn(names, item.memberType)) {
                const button = text("button", "设置身份", "secondary");
                button.disabled = writing;
                button.onclick = () => {
                    if (!sameLogin() || writing || ticket !== version || !state.administrator || !members?.includes(item)) return;
                    target = item;
                    get("memberIdentity").textContent = item.displayName + "（@" + item.username + "） · 当前为" + label;
                    get("memberKind").value = item.memberType;
                    get("memberOrg").value = item.externalOrganization || "";
                    updateForm();
                    editor.showModal();
                };
                actions.append(button);
            } else actions.textContent = "—";
            const org = external && item.externalOrganization ? " · " + item.externalOrganization : "";
            row.append(identity, text("td", label + org), text("td", external ? "—" : item.employeeNo || "—"),
                text("td", item.phone || "无权查看"), text("td", item.email || "无权查看"), actions);
            body.append(row);
        }
    }

    function updateForm() {
        const internal = get("memberKind").value === "INTERNAL";
        get("memberOrgLabel").hidden = internal;
        get("memberOrg").disabled = internal;
    }

    async function apply(event) {
        event.preventDefault();
        const item = target;
        const ticket = version;
        const active = () => !writing && sameLogin() && state.administrator && ticket === version &&
            item && target === item && members?.includes(item);
        if (!active()) return;
        const next = get("memberKind").value;
        if (!Object.hasOwn(names, next)) return;
        const organization = next === "INTERNAL" ? null : get("memberOrg").value.trim() || null;
        if (next === item.memberType && organization === (item.externalOrganization || null)) {
            closeEditor();
            status.textContent = "身份未变更";
            return;
        }
        const summary = [state.me.tenantName, item.displayName + "（@" + item.username + "）",
            names[item.memberType] + " → " + names[next], "外部组织 " + (organization || "无"),
            "确认更新成员身份并写入审计？"];
        if (!confirm(summary.join("\n")) || !active()) return;
        writing = true;
        closeEditor();
        body.replaceChildren();
        status.textContent = "正在变更身份…";
        for (const input of form.elements) input.disabled = true;
        let committed = false;
        try {
            await api("/api/v1/organization/members/" + encodeURIComponent(item.id) + "/classification",
                {method: "PUT", body: JSON.stringify({memberType: next, externalOrganization: organization})});
            committed = true;
        } catch {
            // A lost response is not evidence that the server rejected the write.
        } finally {
            writing = false;
            for (const input of form.elements) input.disabled = false;
        }
        if (!sameLogin()) return;
        await search();
        if (sameLogin()) status.textContent = (committed ? "身份已更新。 " : "变更未确认，请核对后再操作。 ") + status.textContent;
    }

    get("memberKind").onchange = updateForm;
    get("memberCancel").onclick = closeEditor;
    editor.oncancel = closeEditor;
    get("memberChange").onsubmit = apply;
    form.onsubmit = event => { event.preventDefault(); return search(); };
    department.onchange = search;
    keyword.oninput = () => { beginRefresh(); status.textContent = "按回车或点击搜索"; };
    kind.onchange = () => members ? render() : search();
    get("clear").onclick = () => {
        keyword.value = department.value = kind.value = "";
        return search();
    };
    return {beginRefresh, acceptRefresh, search};
}
