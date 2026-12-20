(() => {
    "use strict";
    const statuses = {PENDING: "等待投递", DELIVERING: "投递中", DELIVERED: "已送达", DEAD_LETTER: "死信"};
    const date = value => value && Number.isFinite(Date.parse(value)) ? new Date(value).toLocaleString() : "—";
    const fields = {
        delivery: ["id", "eventId", "applicationId", "subscriptionId", "eventType", "lastFailureCode", "replayOf"],
        audit: ["id", "eventType", "actorKind", "actorId", "applicationId", "targetType", "targetId", "requestId"],
    };
    function matches(item, kind, input) {
        const query = input.trim().toLowerCase();
        return !query || fields[kind].some(key => String(item[key] ?? "").toLowerCase().includes(query));
    }

    globalThis.createPlatformRecords = function ({$, api, row, action, confirm, current}) {
        const base = "/api/v1/open-platform/admin/";
        let writing = false;
        let lifetime = 0;
        const submitted = new Set();
        const status = $("deliveryStatus");

        function section(kind, container, makeRow) {
            const box = $(container);
            const query = $(kind + "Query");
            const note = $(kind + "Note");
            let epoch = 0;
            let items = null;
            function clear() {
                epoch++;
                items = null;
                note.textContent = "";
                box.replaceChildren();
            }
            function render() {
                if (!current()) return clear();
                if (!items) return;
                const shown = items.filter(item => matches(item, kind, query.value));
                box.replaceChildren();
                note.textContent = !items.length ? "暂无记录" : !shown.length ? "当前范围没有匹配记录" :
                    "显示 " + shown.length + " / " + items.length + " 条 · 最多读取最近 100 条";
                shown.forEach(item => box.append(makeRow(item)));
            }
            async function load() {
                clear();
                if (!current()) return false;
                const ticket = epoch;
                const filter = kind === "delivery" ? status.value : "";
                const path = kind === "delivery" ? "webhook-deliveries" : "audit";
                note.textContent = "正在读取…";
                try {
                    const data = await api(base + path + "?limit=100" + (filter ? "&status=" + encodeURIComponent(filter) : ""));
                    if (ticket !== epoch || !current()) return false;
                    if (!Array.isArray(data)) throw new Error();
                    items = data;
                    render();
                    return true;
                } catch {
                    if (ticket === epoch && current()) {
                        items = null;
                        box.replaceChildren();
                        note.textContent = "暂时无法读取，请刷新重试或核对权限";
                    }
                    return false;
                }
            }
            query.oninput = render;
            return {load, render, clear, includes: item => current() && items?.includes(item) && matches(item, kind, query.value)};
        }

        const audit = section("audit", "audit", item => row(item.eventType,
            [date(item.createdAt), "应用 " + (item.applicationId || "—"),
                (item.actorKind || "操作者") + " " + (item.actorId || "—"),
                (item.targetType || "目标") + " " + (item.targetId || "—"),
                "请求 " + (item.requestId || "—")].join(" · ")));
        const deliveries = section("delivery", "deliveries", item => {
            const buttons = [];
            if (item.applicationId) buttons.push(action("查看相关审计", () => {
                if (!deliveries.includes(item)) return;
                $("auditQuery").value = item.applicationId;
                audit.render();
                $("auditQuery").focus();
            }));
            if (item.status === "DEAD_LETTER" && item.id && item.applicationId) {
                const button = action(submitted.has(item.id) ? "已申请重放" : "安全重放", () => replay(item), true);
                button.disabled = writing || submitted.has(item.id);
                buttons.push(button);
            }
            const node = row(item.eventType + " · " + (statuses[item.status] || "未知"),
                [date(item.createdAt), "应用 " + item.applicationId, "投递 " + item.id,
                    "尝试 " + item.attemptCount, item.lastFailureCode || "无失败",
                    item.replayOf ? "原投递 " + item.replayOf : ""].filter(Boolean).join(" · "), buttons);
            if (Array.isArray(item.attempts) && item.attempts.length) {
                const details = document.createElement("details");
                const summary = document.createElement("summary");
                summary.textContent = "查看尝试记录（" + item.attempts.length + "）";
                details.append(summary);
                for (const attempt of item.attempts) {
                    const line = document.createElement("p");
                    line.textContent = ["第 " + attempt.attemptNo + " 次", date(attempt.attemptedAt),
                        "HTTP " + (attempt.httpStatus ?? "—"), attempt.failureCode || "无失败",
                        attempt.durationMs + " ms"].join(" · ");
                    details.append(line);
                }
                node.firstElementChild.append(details);
            }
            return node;
        });

        async function replay(item) {
            const allowed = () => !writing && deliveries.includes(item) && !submitted.has(item.id) &&
                item.status === "DEAD_LETTER";
            if (!allowed() || !confirm(["确认重新向订阅方发送事件？", "应用 " + item.applicationId,
                "事件 " + item.eventType, "投递 " + item.id, "将创建新的事件与幂等键，请核对接收方是否已处理。"].join("\n")) ||
                !allowed()) return;
            const ticket = lifetime;
            const active = () => current() && lifetime === ticket;
            const note = $("replayNote");
            writing = true;
            deliveries.render();
            note.textContent = "正在提交重放申请…";
            try {
                const result = await api(base + "webhook-deliveries/" + encodeURIComponent(item.id) + "/replay",
                    {method: "POST"});
                if (!active()) return;
                submitted.add(item.id);
                note.textContent = "已受理重放申请，尚未确认送达。新投递 " + (result?.id || "请刷新核对");
                const ok = await deliveries.load();
                if (!ok && active()) note.textContent += "。请手动刷新投递列表。";
                if (active()) await audit.load();
            } catch {
                if (active()) {
                    submitted.add(item.id);
                    note.textContent = "未确认重放结果，请核对投递及审计，勿重复提交。";
                }
            } finally {
                if (active()) {
                    writing = false;
                    deliveries.render();
                }
            }
        }
        status.onchange = deliveries.load;
        $("resetDelivery").onclick = () => {
            $("deliveryQuery").value = "";
            status.value = "";
            return deliveries.load();
        };
        $("resetAudit").onclick = () => { $("auditQuery").value = ""; audit.render(); };
        return {deliveries, audit, clear() {
            lifetime++;
            writing = false;
            submitted.clear();
            deliveries.clear();
            audit.clear();
            for (const id of ["deliveryQuery", "auditQuery", "deliveryStatus"]) $(id).value = "";
            $("replayNote").textContent = "";
        }};
    };
})();
