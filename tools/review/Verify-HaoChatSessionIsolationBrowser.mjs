import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const projectRoot = "F:\\HaoChat";
const accounts = JSON.parse(fs.readFileSync(path.join(projectRoot, "target", "user-review", "demo-accounts.json"), "utf8").replace(/^\uFEFF/, ""));
const chatUrl = process.env.HAOCHAT_CHAT_URL || accounts.chatUrl;
const browserPath = ["C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"].find(fs.existsSync);
if (!browserPath) throw new Error("未找到 Chrome 或 Edge");

const debugPort = 19229;
const profileDirectory = path.join(projectRoot, "target", `browser-session-review-${Date.now()}`);
fs.mkdirSync(profileDirectory, { recursive: true });
const browser = spawn(browserPath, ["--headless=new", "--disable-gpu", "--no-first-run",
    `--remote-debugging-port=${debugPort}`, `--user-data-dir=${profileDirectory}`, "about:blank"], { stdio: "ignore" });
let socket;
let nextId = 1;
const pending = new Map();
const delay = milliseconds => new Promise(resolve => setTimeout(resolve, milliseconds));

async function debuggerInfo() {
    for (let attempt = 0; attempt < 60; attempt++) {
        try { const response = await fetch(`http://127.0.0.1:${debugPort}/json/version`); if (response.ok) return response.json(); }
        catch { }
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
async function pageFor(deviceId) {
    const { browserContextId } = await command("Target.createBrowserContext");
    const { targetId } = await command("Target.createTarget", { url: "about:blank", browserContextId });
    const { sessionId } = await command("Target.attachToTarget", { targetId, flatten: true });
    const page = { browserContextId, sessionId };
    await command("Page.enable", {}, sessionId);
    await command("Runtime.enable", {}, sessionId);
    await command("Page.navigate", { url: chatUrl }, sessionId);
    await waitFor(page, `document.readyState === 'complete' && location.origin === ${JSON.stringify(new URL(chatUrl).origin)}`,
        "登录页加载");
    await evaluate(page, `new Promise((resolve,reject)=>{const request=indexedDB.open('haochat-device',1);request.onupgradeneeded=()=>request.result.createObjectStore('identity');request.onerror=()=>reject(new Error('设备身份写入失败'));request.onsuccess=()=>{const db=request.result;const transaction=db.transaction('identity','readwrite');transaction.objectStore('identity').put(${JSON.stringify(deviceId)},'deviceId');transaction.oncomplete=()=>{db.close();resolve(true)};transaction.onerror=()=>reject(new Error('设备身份写入失败'));};})`);
    return page;
}
async function login(page) {
    await evaluate(page, `document.getElementById('tenantCode').value=${JSON.stringify(accounts.tenantCode)};
        document.getElementById('username').value=${JSON.stringify(accounts.admin.username)};
        document.getElementById('password').value=${JSON.stringify(accounts.admin.password)};
        document.getElementById('loginForm').requestSubmit();`);
    await waitFor(page, "!document.getElementById('appView').classList.contains('hidden') || !document.getElementById('deviceVerification').classList.contains('hidden')", "登录结果");
    if (await evaluate(page, "!document.getElementById('deviceVerification').classList.contains('hidden')")) {
        await waitFor(page, "/^\\d{6}$/.test(document.getElementById('deviceVerificationCode').value)", "审核验证码");
        await evaluate(page, "document.getElementById('verifyDeviceButton').click()");
    }
    await waitFor(page, "!document.getElementById('appView').classList.contains('hidden') && document.getElementById('connectionStatus').textContent === '实时在线'", "进入聊天并实时在线");
}

try {
    const info = await debuggerInfo();
    socket = new WebSocket(info.webSocketDebuggerUrl);
    socket.onmessage = event => {
        const message = JSON.parse(event.data);
        if (!message.id || !pending.has(message.id)) return;
        const operation = pending.get(message.id);
        pending.delete(message.id);
        if (message.error) operation.reject(new Error(message.error.message)); else operation.resolve(message.result || {});
    };
    await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });

    const suffix = Date.now();
    const firstWindow = await pageFor(`review_same_device_${suffix}`);
    await login(firstWindow);
    const identityText = await evaluate(firstWindow, "document.getElementById('currentUser').textContent + ' · ' + document.getElementById('currentContext').textContent");
    if (!identityText.includes("@admin") || !identityText.includes(accounts.tenantCode) || !identityText.includes("WEB")) {
        throw new Error("聊天页当前企业、账号、角色或设备展示不完整");
    }

    const replacementWindow = await pageFor(`review_same_device_${suffix}`);
    await login(replacementWindow);
    await waitFor(firstWindow, "!document.getElementById('loginView').classList.contains('hidden')", "同设备旧窗口被退出");
    await evaluate(replacementWindow, "document.getElementById('deviceButton').click()");
    await waitFor(replacementWindow, "Array.from(document.querySelectorAll('#deviceList .member-row')).filter(row => row.textContent.includes('当前设备')).length === 1 && Array.from(document.querySelectorAll('#deviceList .member-row')).find(row => row.textContent.includes('当前设备'))?.textContent.includes('活动会话 1')", "同设备仅一个活动会话");
    const activeDevicesBefore = await evaluate(replacementWindow, "Array.from(document.querySelectorAll('#deviceList .member-row')).filter(row => row.textContent.includes('活动会话 1')).length");
    await evaluate(replacementWindow, "document.getElementById('closeDeviceButton').click()");

    const secondDevice = await pageFor(`review_other_device_${suffix}`);
    await login(secondDevice);
    await waitFor(replacementWindow, "document.getElementById('connectionStatus').textContent === '实时在线'", "另一设备登录不误伤原设备");
    await evaluate(replacementWindow, "document.getElementById('deviceButton').click()");
    await waitFor(replacementWindow, `Array.from(document.querySelectorAll('#deviceList .member-row')).filter(row => row.textContent.includes('活动会话 1')).length === ${activeDevicesBefore + 1}`, "新增设备独立增加一个活动会话");
    await evaluate(replacementWindow, "document.getElementById('closeDeviceButton').click();document.getElementById('logoutButton').click()");
    await waitFor(replacementWindow, "!document.getElementById('loginView').classList.contains('hidden')", "退出当前窗口");
    await waitFor(secondDevice, "document.getElementById('connectionStatus').textContent === '实时在线'", "当前窗口退出不误伤另一设备");

    await evaluate(secondDevice, "window.confirm=()=>true;document.getElementById('deviceButton').click()");
    await waitFor(secondDevice, "Array.from(document.querySelectorAll('#deviceList .member-row')).some(row => row.textContent.includes('当前设备') && row.textContent.includes('活动会话 1'))", "当前设备状态可见");
    await evaluate(secondDevice, "Array.from(document.querySelectorAll('#deviceList .member-row')).find(row => row.textContent.includes('当前设备')).querySelector('button').click()");
    await waitFor(secondDevice, "!document.getElementById('loginView').classList.contains('hidden')", "退出当前设备全部会话后返回登录页");

    process.stdout.write(JSON.stringify({ status: "PASS", checks: [
        "聊天页显示企业、账号、昵称、角色和当前设备",
        "同设备重复登录后旧窗口和旧实时连接失效",
        "设备列表同设备仅显示一个活动会话",
        "同账号两台可信设备可同时在线",
        "退出当前窗口不影响另一设备",
        "退出当前设备全部会话后返回登录页"
    ] }, null, 2));
} finally {
    if (socket) socket.close();
    browser.kill();
}
