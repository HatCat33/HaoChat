import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const projectRoot = "F:\\HaoChat";
const accounts = JSON.parse(fs.readFileSync(path.join(projectRoot, "target", "user-review", "demo-accounts.json"), "utf8").replace(/^\uFEFF/, ""));
const chatUrl = accounts.chatUrl;
const browserPath = [
    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"
].find(fs.existsSync);
if (!browserPath) throw new Error("未找到 Chrome 或 Edge");

const debugPort = 19227;
const profileDirectory = path.join(projectRoot, "target", "browser-new-device-review");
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
async function waitFor(page, expression, description, timeout = 20000) {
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
    await waitFor(page, "document.readyState === 'complete'", "登录页加载");
    await evaluate(page, `new Promise((resolve,reject)=>{const request=indexedDB.open('haochat-device',1);request.onupgradeneeded=()=>request.result.createObjectStore('identity');request.onerror=()=>reject(new Error('设备身份写入失败'));request.onsuccess=()=>{const db=request.result;const transaction=db.transaction('identity','readwrite');transaction.objectStore('identity').put(${JSON.stringify(deviceId)},'deviceId');transaction.oncomplete=()=>{db.close();resolve(true)};transaction.onerror=()=>reject(new Error('设备身份写入失败'));};})`);
    return page;
}
async function submitLogin(page) {
    await evaluate(page, `
        document.getElementById('tenantCode').value=${JSON.stringify(accounts.tenantCode)};
        document.getElementById('username').value=${JSON.stringify(accounts.admin.username)};
        document.getElementById('password').value=${JSON.stringify(accounts.admin.password)};
        document.getElementById('loginForm').requestSubmit();
    `);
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
    const first = await pageFor(`review_primary_${suffix}`);
    await submitLogin(first);
    await waitFor(first, "!document.getElementById('appView').classList.contains('hidden')", "admin 首台 Web 设备登录");

    const second = await pageFor(`review_secondary_${suffix}`);
    await submitLogin(second);
    await waitFor(second, "!document.getElementById('deviceVerification').classList.contains('hidden')", "第二台设备显示验证入口");
    await waitFor(second, "/^\\d{6}$/.test(document.getElementById('deviceVerificationCode').value)", "本机审核验证码可用");
    const hint = await evaluate(second, "document.getElementById('deviceVerificationHint').textContent");
    if (!hint.includes("正式环境不会在页面显示验证码")) throw new Error("本机审核安全边界提示缺失");
    await evaluate(second, "document.getElementById('verifyDeviceButton').click()");
    await waitFor(second, "!document.getElementById('appView').classList.contains('hidden')", "第二台设备验证后登录");

    process.stdout.write(JSON.stringify({ status: "PASS", checks: [
        "admin 首台 Web 设备可直接登录",
        "第二台设备自动进入二次验证",
        "本机审核验证码仅在显式审核模式显示",
        "验证码验证后成功登录"
    ] }, null, 2));
} finally {
    if (socket) socket.close();
    browser.kill();
}
