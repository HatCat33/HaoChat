import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const projectRoot = "F:\\HaoChat";
const accounts = JSON.parse(fs.readFileSync(path.join(projectRoot, "target", "user-review", "demo-accounts.json"), "utf8").replace(/^\uFEFF/, ""));
const baseUrl = new URL(accounts.chatUrl).origin;
const browserPath = ["C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"].find(fs.existsSync);
if (!browserPath) throw new Error("未找到 Chrome 或 Edge");

async function login(account) {
    const response = await fetch(`${baseUrl}/api/v1/identity/login`, { method: "POST", headers: {
        "Content-Type": "application/json",
        "X-HaoChat-Device-Id": `review_ep07_${account.username}`,
        "X-HaoChat-Device-Name": `HaoChat Review (${account.username})`,
        "X-HaoChat-Device-Platform": "WEB"
    },
        body: JSON.stringify({ tenantCode: accounts.tenantCode, username: account.username, password: account.password }) });
    if (!response.ok) throw new Error(`${account.username} 登录失败：${response.status}`);
    return response.json();
}

const sessions = { admin: await login(accounts.admin), member: await login(accounts.member) };
const debugPort = 19241;
const profileDirectory = path.join(projectRoot, "target", `browser-attendance-governance-${Date.now()}`);
fs.mkdirSync(profileDirectory, { recursive: true });
const browser = spawn(browserPath, ["--headless=new", "--disable-gpu", "--no-first-run",
    `--remote-debugging-port=${debugPort}`, `--user-data-dir=${profileDirectory}`, "about:blank"], { stdio: "ignore" });
let socket;
let nextId = 1;
const pending = new Map();
const delay = milliseconds => new Promise(resolve => setTimeout(resolve, milliseconds));

async function waitForDebugger() {
    for (let attempt = 0; attempt < 80; attempt++) {
        try { const response = await fetch(`http://127.0.0.1:${debugPort}/json/version`); if (response.ok) return response.json(); } catch { }
        await delay(250);
    }
    throw new Error("浏览器调试端口未就绪");
}
function command(method, params = {}, sessionId) {
    const id = nextId++;
    return new Promise((resolve, reject) => {
        pending.set(id, { resolve, reject });
        socket.send(JSON.stringify({ id, method, params, ...(sessionId ? { sessionId } : {}) }));
    });
}
async function evaluate(page, expression) {
    const result = await command("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true }, page.sessionId);
    if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
    return result.result.value;
}
async function waitFor(page, expression, description, timeout = 25000) {
    const started = Date.now();
    while (Date.now() - started < timeout) {
        if (await evaluate(page, expression)) return;
        await delay(200);
    }
    throw new Error(`等待超时：${description}`);
}
async function navigate(page, url) {
    await command("Page.navigate", { url }, page.sessionId);
    await waitFor(page, "document.readyState === 'complete'", `加载 ${url}`);
}
async function createPage(name) {
    const { browserContextId } = await command("Target.createBrowserContext");
    const { targetId } = await command("Target.createTarget", { url: "about:blank", browserContextId });
    const { sessionId } = await command("Target.attachToTarget", { targetId, flatten: true });
    const page = { browserContextId, sessionId, name };
    await command("Page.enable", {}, sessionId);
    await command("Runtime.enable", {}, sessionId);
    await navigate(page, `${baseUrl}/chat`);
    const loginResult = sessions[name];
    await evaluate(page, `sessionStorage.setItem('haochatSession',${JSON.stringify(JSON.stringify({
        accessToken: loginResult.accessToken, refreshToken: loginResult.refreshToken
    }))})`);
    return page;
}

try {
    const version = await waitForDebugger();
    socket = new WebSocket(version.webSocketDebuggerUrl);
    socket.onmessage = event => {
        const message = JSON.parse(event.data);
        if (!message.id || !pending.has(message.id)) return;
        const operation = pending.get(message.id); pending.delete(message.id);
        message.error ? operation.reject(new Error(message.error.message)) : operation.resolve(message.result || {});
    };
    await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });

    const admin = await createPage("admin");
    const member = await createPage("member");
    await navigate(admin, `${baseUrl}/attendance`);
    await navigate(member, `${baseUrl}/attendance`);
    await waitFor(admin, "!document.getElementById('workspace').classList.contains('hidden')", "管理员考勤工作台");
    await waitFor(member, "!document.getElementById('workspace').classList.contains('hidden')", "成员考勤工作台");

    const visibility = {
        adminTab: await evaluate(admin, "!document.getElementById('adminTab').classList.contains('hidden')"),
        adminExport: await evaluate(admin, "!document.getElementById('exportArea').classList.contains('hidden')"),
        memberTabHidden: await evaluate(member, "document.getElementById('adminTab').classList.contains('hidden')"),
        memberExportHidden: await evaluate(member, "document.getElementById('exportArea').classList.contains('hidden')")
    };
    if (!Object.values(visibility).every(Boolean)) throw new Error(`考勤页面角色可见性错误：${JSON.stringify(visibility)}`);

    const typeCode = `WEB_${Date.now()}`;
    await evaluate(admin, `selectPanel('admin');document.getElementById('typeCode').value=${JSON.stringify(typeCode)};
        document.getElementById('typeName').value='浏览器年假';document.getElementById('typeAllowance').value='4800';
        document.getElementById('typeMinimum').value='60';document.getElementById('createLeaveType').click()`);
    await waitFor(admin, "document.getElementById('message').textContent.includes('假期类型已创建')", "创建假期类型");
    await waitFor(admin, `document.getElementById('leaveTypes').textContent.includes(${JSON.stringify(typeCode)})`, "假期类型列表更新");
    await evaluate(admin, `document.getElementById('balanceUser').value=Array.from(document.getElementById('balanceUser').options).find(x=>x.textContent.includes('（member）')).value;
        document.getElementById('balanceType').value=Array.from(document.getElementById('balanceType').options).find(x=>x.textContent.includes('浏览器年假')).value;
        document.getElementById('balanceMinutes').value='4800';document.getElementById('balanceReason').value='浏览器验收初始化';
        document.getElementById('setBalance').click()`);
    await waitFor(admin, "document.getElementById('message').textContent.includes('余额已更新')", "设置成员余额");

    await navigate(member, `${baseUrl}/attendance`);
    await waitFor(member, "document.getElementById('myBalances').textContent.includes('浏览器年假')", "成员查看假期余额");
    const memberBalance = await evaluate(member, "document.getElementById('myBalances').textContent");
    if (!memberBalance.includes("80 小时")) throw new Error(`成员余额展示不正确：${memberBalance}`);

    await evaluate(admin, "selectPanel('report');document.getElementById('reportScope').value='ENTERPRISE';document.getElementById('loadReport').click()");
    await waitFor(admin, "document.getElementById('reportMetrics').textContent.includes('成员')", "加载企业报表");
    const reportText = await evaluate(admin, "document.getElementById('reportMetrics').textContent");
    if (!reportText.includes("3")) throw new Error(`企业报表成员数不正确：${reportText}`);

    await navigate(admin, `${baseUrl}/admin/enterprise`);
    await waitFor(admin, "!document.getElementById('content').classList.contains('hidden')", "管理员企业后台");
    await navigate(member, `${baseUrl}/admin/enterprise`);
    await waitFor(member, "document.getElementById('notice').textContent.includes('没有进入此后台的权限')", "成员企业后台拒绝");
    await navigate(admin, `${baseUrl}/admin/platform`);
    await waitFor(admin, "document.getElementById('notice').textContent.includes('没有进入此后台的权限')", "企业管理员平台后台拒绝");

    process.stdout.write(JSON.stringify({ status: "PASS", checks: [
        "聊天会话无感进入考勤工作台", "管理员企业规则和导出入口可见", "普通成员管理与导出入口隐藏",
        "管理员创建假期类型", "管理员为成员分配余额", "成员查看本人80小时余额", "管理员查看3人企业报表",
        "企业管理员进入企业后台", "普通成员企业后台拒绝", "企业管理员平台后台拒绝"
    ] }, null, 2));
} finally {
    if (socket) socket.close();
    browser.kill();
}
