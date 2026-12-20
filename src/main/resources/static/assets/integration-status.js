"use strict";

// Keep help text local. Never render unknown names, configuration strings, URLs or provider replies.
const integrationHelp = new Map([
    ["RTC_CALL", ["通话网络与凭据", "HAOCHAT_RTC_STUN_URLS / HAOCHAT_RTC_TURN_URLS", "核对 TURN TLS 证书、共享密钥和端口，使用两种网络验证中继。"]],
    ["RTC_ENGINE", ["Android 音视频引擎", "RtcMediaEngine", "等待客户端接入，再验证双向音视频、切换网络和挂断释放。"]],
    ["RTC_MEETING", ["多人会议", "HAOCHAT_RTC_MEETING_ADAPTER", "等待会议适配器接入，再验证多人转发、离会及共享授权。"]],
    ["OFFICE", ["外部 Office", "HAOCHAT_DOCUMENT_OFFICE_ENDPOINT / HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET", "等待编辑适配器接入。核对回调鉴权、文件权限和版本冲突。原生文档不依赖此服务。"]],
    ["EMAIL_CODE", ["邮件验证码", "HAOCHAT_EMAIL_CODE_WEBHOOK_URL", "检查邮件网关、发件域和登录投递密钥，用测试邮箱核对到达结果。"]],
    ["SMS_CODE", ["短信验证码", "HAOCHAT_PHONE_CODE_WEBHOOK_URL", "检查短信签名、模板和登录投递密钥，核对测试手机回执。"]],
    ["DEVICE_CODE", ["新设备验证", "HAOCHAT_DEVICE_CODE_WEBHOOK_URL", "独立配置设备验证密钥，核对已验证接收渠道与重复请求处理。"]],
    ["ANDROID_PUSH", ["手机离线推送", "厂商开发者平台", "等待厂商通道接入。周期补偿无法保障实时来电。"]],
    ["PUBLIC_WEBHOOK", ["开放平台投递", "HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED", "核对受控出口、签名和测试回执，检查失败重试。"]]
]);

const officeStates = new Map([
    ["OFFICE_CONFIGURATION_INVALID", "配置不完整"],
    ["OFFICE_ADAPTER_UNAVAILABLE", "适配器不受支持"],
    ["OFFICE_ADAPTER_PENDING", "已填参数，待接入"]
]);

function integrationRows(data) {
    if (!Array.isArray(data) || data.length > 64) throw new Error("invalid data");
    const seen = new Set();
    return data.map(item => {
        if (!item || typeof item.name !== "string" || !item.name || seen.has(item.name)) throw new Error("invalid item");
        seen.add(item.name);
        const help = integrationHelp.get(item.name);
        const declared = Boolean(help) && item.status === "READY" && item.code === "CONFIGURED";
        const office = item.name === "OFFICE" && item.status === "BLOCKED" ? officeStates.get(item.code) : undefined;
        const status = office ?? (declared ? "已声明，待实测" : item.code === "DELIVERY_CONFIGURATION_INVALID" ? "配置不完整" : "需处理");
        const [title, location, next] = help ?? ["其他服务", "版本兼容性", "请核对客户端和服务端版本。"];
        return {title, location, next, declared, status};
    });
}

function bindIntegrationStatus({$, api, state, session, row}) {
    if (state.domain !== "operations" || state.access?.operations !== true || state.access.trustedDevice !== true) return;
    const panel = $("integrationPanel"), list = $("integrationRows"), result = $("integrationSummary");
    const refresh = $("integrationRefresh"), filter = $("integrationPending");
    let revision = 0, items = [];
    const current = () => Boolean(state.token) && state.token === session()?.accessToken;
    function clear() {
        revision++;
        items = [];
        list.replaceChildren();
        result.textContent = "";
        refresh.disabled = false;
        filter.disabled = true;
    }
    function render() {
        if (!current() || !panel.open) return clear();
        const pending = items.filter(item => !item.declared);
        const rows = filter.checked ? pending : items;
        result.textContent = items.length ? `共 ${items.length} 项，需处理 ${pending.length} 项，显示 ${rows.length} 项` : "没有配置摘要";
        list.replaceChildren();
        for (const item of rows) {
            list.append(row(item.title, `${item.location} · ${item.next}`, item.status));
        }
    }
    async function load() {
        if (refresh.disabled || !panel.open || !current()) return;
        clear();
        const ticket = revision;
        refresh.disabled = true;
        result.textContent = "正在读取配置摘要…";
        try {
            const data = await api("/api/v1/admin/operations/integrations");
            if (ticket !== revision || !panel.open || !current()) return;
            items = integrationRows(data);
            filter.disabled = false;
            render();
        } catch {
            if (ticket === revision && current()) result.textContent = "暂时无法读取，请核对权限与设备状态后刷新。";
        } finally {
            if (ticket === revision) refresh.disabled = false;
        }
    }
    panel.classList.remove("hidden");
    panel.ontoggle = () => panel.open ? load() : clear();
    panel.addEventListener("haochat-invalidate", clear);
    refresh.onclick = load;
    filter.onchange = render;
}
