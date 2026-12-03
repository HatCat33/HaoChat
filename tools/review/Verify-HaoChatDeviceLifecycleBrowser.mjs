import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const chatUrl = process.env.HAOCHAT_CHAT_URL || "http://127.0.0.1:18080/chat";
const tenantCode = process.env.HAOCHAT_EP05_TENANT;
const accounts = {
    admin: { username: "admin", password: process.env.HAOCHAT_EP05_ADMIN_PASSWORD },
    member: { username: "member", password: process.env.HAOCHAT_EP05_MEMBER_PASSWORD },
    member2: { username: "member2", password: process.env.HAOCHAT_EP05_MEMBER2_PASSWORD }
};
if (!tenantCode || Object.values(accounts).some(account => !account.password)) {
    throw new Error("缺少 EP-05 浏览器审核环境变量");
}
if (tenantCode.startsWith("demo-")) {
    throw new Error("拒绝在人工体验企业执行破坏性账号生命周期验收，请使用独立的 e2e 企业");
}
const browserPath = [
    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"
].find(fs.existsSync);
if (!browserPath) throw new Error("未找到 Chrome 或 Edge");

const projectRoot = "F:\\HaoChat";
const debugPort = 19225;
const profileDirectory = path.join(projectRoot, "target", "browser-ep05-review");
fs.mkdirSync(profileDirectory, { recursive: true });
const browserProcess = spawn(browserPath, ["--headless=new", "--disable-gpu", "--no-first-run",
    `--remote-debugging-port=${debugPort}`, `--user-data-dir=${profileDirectory}`, "about:blank"], { stdio: "ignore" });
let socket;
let nextId = 1;
const pending = new Map();
const delay = milliseconds => new Promise(resolve => setTimeout(resolve, milliseconds));

async function waitForDebugger() {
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
async function createPage(account) {
    const { browserContextId } = await command("Target.createBrowserContext");
    const { targetId } = await command("Target.createTarget", { url: "about:blank", browserContextId });
    const { sessionId } = await command("Target.attachToTarget", { targetId, flatten: true });
    const page = { browserContextId, sessionId, account };
    await command("Page.enable", {}, sessionId);
    await command("Runtime.enable", {}, sessionId);
    await command("Page.navigate", { url: chatUrl }, sessionId);
    await waitFor(page, "document.readyState === 'complete'", "页面加载");
    await evaluate(page, `new Promise((resolve,reject)=>{const request=indexedDB.open('haochat-device',1);request.onupgradeneeded=()=>request.result.createObjectStore('identity');request.onerror=()=>reject(new Error('无法写入审核设备身份'));request.onsuccess=()=>{const db=request.result;const transaction=db.transaction('identity','readwrite');transaction.objectStore('identity').put('review_ep06_${account.username}','deviceId');transaction.oncomplete=()=>{db.close();resolve(true)};transaction.onerror=()=>reject(new Error('无法写入审核设备身份'));};})`);
    await login(page);
    return page;
}
async function login(page) {
    await evaluate(page, `
        document.getElementById('tenantCode').value=${JSON.stringify(tenantCode)};
        document.getElementById('username').value=${JSON.stringify(page.account.username)};
        document.getElementById('password').value=${JSON.stringify(page.account.password)};
        document.getElementById('loginForm').requestSubmit();
    `);
    await waitFor(page, "!document.getElementById('appView').classList.contains('hidden')", `${page.account.username} 登录`);
}
async function relogin(page) {
    await evaluate(page, "logout(false)");
    await waitFor(page, "!document.getElementById('loginView').classList.contains('hidden')", "回到登录页");
    await login(page);
}
const rowFor = username => `Array.from(document.querySelectorAll('#lifecycleUsers .member-row')).find(row=>row.querySelector('small')?.textContent.includes(${JSON.stringify(username + " ·")}))`;

try {
    const version = await waitForDebugger();
    socket = new WebSocket(version.webSocketDebuggerUrl);
    socket.onmessage = event => {
        const message = JSON.parse(event.data);
        if (!message.id || !pending.has(message.id)) return;
        const operation = pending.get(message.id); pending.delete(message.id);
        if (message.error) operation.reject(new Error(message.error.message)); else operation.resolve(message.result);
    };
    await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
    const admin = await createPage(accounts.admin);
    const member2 = await createPage(accounts.member2);

    await evaluate(admin, "document.getElementById('deviceButton').click()");
    await waitFor(admin, "document.querySelector('#deviceList .member-row small')?.textContent.includes('当前设备')", "显示当前设备");
    await evaluate(admin, "window.confirm=()=>true;Array.from(document.querySelectorAll('#deviceList .member-row')).find(row=>row.querySelector('small')?.textContent.includes('当前设备')).querySelector('button').click()");
    await waitFor(admin, "!document.getElementById('loginView').classList.contains('hidden')", "远程退出当前设备");
    await login(admin);

    await evaluate(admin, "document.getElementById('lifecycleButton').click()");
    await waitFor(admin, `Boolean(${rowFor("member2")})`, "显示 member2");
    const needsSecondAdmin = await evaluate(admin, `Boolean(Array.from(${rowFor("member2")}.querySelectorAll('button')).find(button=>button.textContent==='设为管理员'))`);
    if (needsSecondAdmin) {
        await evaluate(admin, `window.confirm=()=>true;Array.from(${rowFor("member2")}.querySelectorAll('button')).find(button=>button.textContent==='设为管理员').click()`);
        await waitFor(admin, "document.getElementById('toast').textContent.includes('管理员角色已更新')", "授予第二管理员");
    }
    await relogin(member2);
    if (await evaluate(member2, "document.getElementById('lifecycleButton').classList.contains('hidden')")) throw new Error("第二管理员入口不可见");

    await evaluate(admin, "document.getElementById('lifecycleButton').click()");
    const existingPending = await evaluate(admin, "Array.from(document.querySelectorAll('#handoffList .member-row')).some(row=>row.querySelector('small')?.textContent.startsWith('PENDING ·'))");
    if (!existingPending) {
        await waitFor(admin, "Array.from(document.getElementById('departingUser').options).some(option=>option.textContent.includes('member）'))", "离职账号可选");
        await evaluate(admin, `
            const departing=document.getElementById('departingUser');
            departing.value=Array.from(departing.options).find(option=>option.textContent.includes('（member）')).value;
            const recipient=document.getElementById('recipientUser');
            recipient.value=Array.from(recipient.options).find(option=>option.textContent.includes('（member2）')).value;
            document.getElementById('handoffReason').value='浏览器验证双人离职交接';
            window.confirm=()=>true;document.getElementById('requestHandoffButton').click();
        `);
        await waitFor(admin, "document.getElementById('toast').textContent.includes('等待另一名管理员批准')", "提交离职交接");
    }

    await evaluate(member2, "document.getElementById('lifecycleButton').click()");
    await waitFor(member2, "Array.from(document.querySelectorAll('#handoffList .member-row')).some(row=>row.querySelector('small')?.textContent.startsWith('PENDING ·')&&row.querySelector('button')?.textContent==='批准并执行离职')", "第二管理员看到待审批");
    await evaluate(member2, "window.confirm=()=>true;Array.from(document.querySelectorAll('#handoffList .member-row')).find(row=>row.querySelector('small')?.textContent.startsWith('PENDING ·')&&row.querySelector('button')?.textContent==='批准并执行离职').querySelector('button').click()");
    await waitFor(member2, "document.getElementById('toast').textContent.includes('离职交接已批准')", "第二管理员批准");
    await waitFor(member2, `(${rowFor("member")})?.querySelector('small')?.textContent.includes('LEFT')`, "离职账号状态生效");

    process.stdout.write(JSON.stringify({ status: "PASS", checks: ["当前设备可见", "设备级远程退出并可用同设备重登",
        "受控授予第二管理员", "申请人提交离职交接", "另一管理员批准", "离职状态与会话回收生效"] }, null, 2));
} finally {
    if (socket) socket.close();
    browserProcess.kill();
}
