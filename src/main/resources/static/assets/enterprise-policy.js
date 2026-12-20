// The server remains authoritative. The preflight detects edits since the form was loaded.
function enterprisePolicy({get, api, path, method, fields, title, risk, confirmation, reload, id, active}) {
    const save = get("save" + id);
    const reset = get("reload" + id);
    const status = get("feedback" + id);
    let initial = null;
    let busy = false;
    let updatedAt = null;
    let reviewRequired = false;

    function update() {
        save.disabled = busy || !initial || reviewRequired;
        reset.disabled = busy;
        for (const [element] of fields) get(element).disabled = busy || !initial || reviewRequired;
    }
    function snapshot(policy) {
        const value = {};
        for (const [element, key] of fields) {
            const input = get(element);
            let raw = policy[key];
            if (key === "externalOfficeAdapter" && !policy.externalOfficeEnabled) raw = "disabled";
            if (input.type === "checkbox" ? typeof raw !== "boolean" :
                input.type === "number" ? !Number.isInteger(raw) :
                    !Array.from(input.options).some(option => option.value === raw)) {
                throw new Error("策略字段不完整或当前版本不支持，请重新读取");
            }
            value[key] = raw;
        }
        return value;
    }
    function accept(policy) {
        if (!active()) return;
        const value = snapshot(policy);
        for (const [element, key] of fields) {
            const input = get(element);
            if (input.type === "checkbox") input.checked = value[key];
            else input.value = value[key];
        }
        initial = value;
        updatedAt = policy.updatedAt ?? null;
        reviewRequired = false;
        update();
    }
    function display(input, value) {
        if (input.type === "checkbox") return value ? "开启" : "关闭";
        if (input.type === "number") return String(value);
        return Array.from(input.options).find(option => option.value === value)?.textContent || String(value);
    }
    function changes(next) {
        return fields.filter(([, key]) => next[key] !== initial[key]).map(([element, key, label]) =>
            label + "　" + display(get(element), initial[key]) + " → " + display(get(element), next[key]));
    }
    function edited() {
        const values = {};
        for (const [element, key, label] of fields) {
            const input = get(element);
            if (input.type === "number" && (!input.value.trim() || !input.checkValidity())) {
                input.focus();
                throw new Error(label + "应为 " + input.min + " 至 " + input.max + " 的整数");
            }
            values[key] = input.type === "checkbox" ? input.checked :
                input.type === "number" ? Number(input.value) : input.value;
        }
        return snapshot(values);
    }
    async function submit() {
        if (!active() || busy || !initial || reviewRequired) return;
        let next;
        try { next = edited(); }
        catch (error) { status.textContent = error.message; return; }
        const lines = changes(next);
        if (!lines.length) { status.textContent = "没有需要保存的变更"; return; }
        if (!confirm(["确认修改" + title + "？", ...lines, risk].join("\n")) || !active()) return;
        busy = true;
        update();
        let stage = "read";
        try {
            status.textContent = "正在核对当前策略…";
            const remote = await api(path);
            const latest = snapshot(remote);
            if (!active()) return;
            if (changes(latest).length || (remote.updatedAt ?? null) !== updatedAt) {
                reviewRequired = true;
                status.textContent = "服务端策略已变化，未提交。请重新读取并核对。";
                return;
            }
            stage = "write";
            const body = confirmation ? {...next, confirmation} : next;
            await api(path, {method, body: JSON.stringify(body)});
            if (!active()) return;
            stage = "refresh";
            await reload();
            if (active()) status.textContent = changes(next).length ?
                "已提交，读回结果与提交值不同，请核对当前策略" : "已保存并重新读取" + title;
        } catch (error) {
            if (!active()) return;
            reviewRequired = stage !== "read";
            status.textContent = stage === "read" ? "核对失败，未提交。" + error.message :
                stage === "write" ? "保存未确认，请重新读取后核实结果。" + error.message :
                    "保存已受理，但刷新失败。请重新读取，勿重复提交。";
        } finally {
            busy = false;
            update();
        }
    }
    reset.onclick = async () => {
        if (!active() || busy) return;
        if (initial && !confirm("重新读取将覆盖本表未保存的修改，是否继续？")) return;
        busy = true;
        update();
        try {
            await reload();
            if (active()) status.textContent = "已重新读取" + title;
        } catch (error) {
            if (active()) status.textContent = "读取失败。" + error.message;
        } finally {
            busy = false;
            update();
        }
    };
    save.onclick = submit;
    update();
    async function start() {
        if (busy || !active()) return;
        busy = true;
        update();
        try {
            await reload();
        } catch (error) {
            if (active()) status.textContent = "初次读取失败，请重试。" + error.message;
            throw error;
        } finally {
            busy = false;
            update();
        }
    }
    return {accept, start};
}

function setupEnterprisePolicies(shared) {
    return {
        rtc: enterprisePolicy({...shared, id: "Rtc", title: "通话策略", reload: shared.loadRtc,
            path: "/api/v1/admin/enterprise/rtc/policy", method: "PATCH", confirmation: "CONFIRM_RTC_POLICY_CHANGE",
            risk: "此操作将记录审计。媒体能力仍取决于引擎、网络和设备授权。",
            fields: [
                ["rtcEnabled", "enabled", "通话"], ["rtcMediaEnabled", "mediaEnabled", "媒体"],
                ["rtcAudioEnabled", "audioEnabled", "音频"], ["rtcVideoEnabled", "videoEnabled", "视频"],
                ["rtcQualityEnabled", "qualityTelemetryEnabled", "质量统计"],
                ["rtcAudioFirst", "weakNetworkAudioFirst", "弱网音频优先"],
                ["rtcAllowed", "allowedMemberType", "允许成员"],
                ["rtcCapacity", "maxConcurrentCalls", "并发通话"], ["rtcVideoCapacity", "maxConcurrentVideoCalls", "并发视频"],
                ["rtcRingTimeout", "ringTimeoutSeconds", "振铃秒数"],
                ["rtcReconnectTimeout", "reconnectTimeoutSeconds", "重连秒数"]
            ]}),
        meeting: enterprisePolicy({...shared, id: "Meeting", title: "会议策略", reload: shared.loadMeeting,
            path: "/api/v1/admin/enterprise/rtc/meetings/policy", method: "PUT", confirmation: "CONFIRM_MEETING_POLICY_CHANGE",
            risk: "屏幕共享和录制仍需要客户端显式授权。",
            fields: [
                ["meetingEnabled", "enabled", "群会议"], ["meetingCapacity", "maxParticipants", "参会人数"],
                ["meetingMemberVideo", "memberVideoEnabled", "成员视频"],
                ["meetingScreenShare", "screenShareEnabled", "屏幕共享"], ["meetingRecording", "recordingEnabled", "录制"]
            ]}),
        documents: enterprisePolicy({...shared, id: "Documents", title: "文档策略", reload: shared.loadDocuments,
            path: "/api/v1/files/policy", method: "PUT",
            risk: "请核对外发范围和保留期限。外部 Office 仍需适配器、TLS 和回调验签。",
            fields: [
                ["docExternalShare", "externalSharingEnabled", "外部分享"],
                ["docWatermark", "watermarkEnabled", "水印"], ["docRetention", "retentionDays", "保留天数"],
                ["docDynamicWatermark", "dynamicWatermarkEnabled", "动态水印"],
                ["docOfficeEnabled", "externalOfficeEnabled", "外部 Office"],
                ["docOfficeAdapter", "externalOfficeAdapter", "编辑适配器"]
            ]})
    };
}
