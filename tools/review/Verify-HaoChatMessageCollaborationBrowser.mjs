import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const projectRoot = "F:\\HaoChat";
const accounts = JSON.parse(fs.readFileSync(path.join(projectRoot, "target", "user-review", "demo-accounts.json"), "utf8").replace(/^\uFEFF/, ""));
const chatUrl = process.env.HAOCHAT_CHAT_URL || accounts.chatUrl;
const browserPath = ["C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"].find(fs.existsSync);
if (!browserPath) throw new Error("未找到 Chrome 或 Edge");

const debugPort = 19226;
const profileDirectory = path.join(projectRoot, "target", `browser-ep06-review-${Date.now()}`);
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
    const page = { browserContextId, sessionId, username: account.username };
    await command("Page.enable", {}, sessionId);
    await command("Runtime.enable", {}, sessionId);
    await command("Page.navigate", { url: chatUrl }, sessionId);
    await waitFor(page, "document.readyState === 'complete'", "页面加载");
    await evaluate(page, `new Promise((resolve,reject)=>{const request=indexedDB.open('haochat-device',1);request.onupgradeneeded=()=>request.result.createObjectStore('identity');request.onerror=()=>reject(new Error('无法写入审核设备身份'));request.onsuccess=()=>{const db=request.result;const transaction=db.transaction('identity','readwrite');transaction.objectStore('identity').put('review_ep06_${account.username}','deviceId');transaction.oncomplete=()=>{db.close();resolve(true)};transaction.onerror=()=>reject(new Error('无法写入审核设备身份'));};})`);
    await evaluate(page, `document.getElementById('tenantCode').value=${JSON.stringify(accounts.tenantCode)};
        document.getElementById('username').value=${JSON.stringify(account.username)};
        document.getElementById('password').value=${JSON.stringify(account.password)};
        document.getElementById('loginForm').requestSubmit()`);
    await waitFor(page,
        "!document.getElementById('appView').classList.contains('hidden') || !document.getElementById('deviceVerification').classList.contains('hidden')",
        `${account.username} 登录或进入新设备验证`);
    if (await evaluate(page, "!document.getElementById('deviceVerification').classList.contains('hidden')")) {
        await waitFor(page, "/^\\d{6}$/.test(document.getElementById('deviceVerificationCode').value)", `${account.username} 获取本机审核验证码`);
        await evaluate(page, "document.getElementById('verifyDeviceButton').click()");
    }
    await waitFor(page, "!document.getElementById('appView').classList.contains('hidden')", `${account.username} 登录`);
    return page;
}
async function openDirect(page, username) {
    await evaluate(page, `document.getElementById('directorySearch').value=${JSON.stringify(username)};document.getElementById('searchButton').click()`);
    const exactAccount = `row.querySelector('small')?.textContent.split(' · ')[0]===${JSON.stringify(`账号：${username}`)}`;
    await waitFor(page, `Array.from(document.querySelectorAll('#directory .member-result')).some(row=>${exactAccount})`, `找到 ${username}`);
    const displayName = await evaluate(page, `Array.from(document.querySelectorAll('#directory .member-result')).find(row=>${exactAccount}).querySelector('strong').textContent`);
    await evaluate(page, `Array.from(document.querySelectorAll('#directory .member-result')).find(row=>${exactAccount}).click()`);
    await waitFor(page, `document.getElementById('chatTitle').textContent===${JSON.stringify(displayName)}&&!document.getElementById('composer').classList.contains('hidden')`, `打开 ${username} 单聊`);
}
const exactAccountRow = (containerId, username) => `Array.from(document.querySelectorAll('#${containerId} .member-option, #${containerId} .member-row')).find(row=>row.querySelector('small')?.textContent.split(' · ')[0]===${JSON.stringify(`账号：${username}`)})`;
async function openGroup(page, groupName) {
    await waitFor(page, `Array.from(document.querySelectorAll('#groups .list-item strong')).some(node=>node.textContent===${JSON.stringify(groupName)})`, `${page.username} 收到群聊`);
    await evaluate(page, `Array.from(document.querySelectorAll('#groups .list-item')).find(row=>row.querySelector('strong')?.textContent===${JSON.stringify(groupName)}).click()`);
    await waitFor(page, `document.getElementById('chatTitle').textContent===${JSON.stringify(`${groupName} · 群聊`)}`, `${page.username} 打开群聊`);
}
const messageArticle = content => `Array.from(document.querySelectorAll('#messages .message')).find(row=>row.querySelector('.bubble')?.textContent===${JSON.stringify(content)})`;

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
    const admin = await createPage(accounts.admin);
    const member = await createPage(accounts.member);
    const member2 = await createPage(accounts.member2);
    const original = `EP06协作-${Date.now()}`;
    const edited = `${original}-已编辑`;
    const reply = `引用回复-${Date.now()}`;

    await openDirect(admin, "member");
    await evaluate(admin, `document.getElementById('importantMessage').checked=true;document.getElementById('messageInput').value=${JSON.stringify(original)};document.getElementById('composer').requestSubmit()`);
    await waitFor(admin, `Boolean(${messageArticle(original)})`, "发送重要消息");
    await openDirect(member, "admin");
    await waitFor(member, `Boolean(${messageArticle(original)})`, "成员收到重要消息");
    await evaluate(member, `Array.from(${messageArticle(original)}.querySelectorAll('button')).find(button=>button.textContent==='确认收到').click()`);
    await waitFor(member, "document.getElementById('toast').textContent.includes('已确认收到')", "确认重要消息");

    await evaluate(member, `Array.from(${messageArticle(original)}.querySelectorAll('button')).find(button=>button.textContent==='引用').click();document.getElementById('messageInput').value=${JSON.stringify(reply)};document.getElementById('composer').requestSubmit()`);
    await waitFor(admin, `Boolean(${messageArticle(reply)})`, "引用回复实时到达");
    await evaluate(member, `Array.from(${messageArticle(original)}.querySelectorAll('button')).find(button=>button.textContent==='收藏').click()`);
    await waitFor(member, "document.getElementById('toast').textContent.includes('消息已收藏')", "收藏消息");
    await evaluate(member, "document.getElementById('favoritesButton').click()");
    await waitFor(member, `document.getElementById('messageToolsResults').textContent.includes(${JSON.stringify(original)})`, "收藏列表显示消息");
    await evaluate(member, "document.getElementById('closeMessageToolsButton').click()");

    await evaluate(admin, `Array.from(${messageArticle(original)}.querySelectorAll('button')).find(button=>button.textContent==='编辑').click();document.getElementById('messageInput').value=${JSON.stringify(edited)};document.getElementById('composer').requestSubmit()`);
    await waitFor(member, `Boolean(${messageArticle(edited)})`, "编辑消息同步");
    await evaluate(member, `document.getElementById('messageSearchButton').click();document.getElementById('messageSearchInput').value=${JSON.stringify(original)};document.getElementById('runMessageSearchButton').click()`);
    await waitFor(member, `document.getElementById('messageToolsResults').textContent.includes(${JSON.stringify(edited)})`, "消息搜索只显示有权内容");
    await evaluate(member, "document.getElementById('closeMessageToolsButton').click()");

    await openDirect(admin, "member2");
    await openDirect(member2, "admin");
    await openDirect(admin, "member");
    await waitFor(admin, `Boolean(${messageArticle(edited)})`, "切回原会话并加载待转发消息");
    await evaluate(admin, `Array.from(${messageArticle(edited)}.querySelectorAll('button')).find(button=>button.textContent==='转发').click()`);
    await waitFor(admin, "!document.getElementById('forwardModal').classList.contains('hidden')", "打开站内转发");
    await evaluate(admin, "Array.from(document.querySelectorAll('#forwardTargets button')).find(button=>button.textContent.includes('体验成员二')).click()");
    await waitFor(member2, `Array.from(document.querySelectorAll('#messages .bubble')).some(node=>node.textContent.includes(${JSON.stringify(edited)}))`, "站内转发到另一会话");

    await openDirect(admin, "member");
    await waitFor(admin, `Boolean(${messageArticle(edited)})`, "切回原会话并加载待撤回消息");
    const recalledMessageId = await evaluate(admin, `state.messages.get(state.active.id).find(message=>message.content===${JSON.stringify(edited)}).id`);
    await evaluate(admin, `window.confirm=()=>true;Array.from(${messageArticle(edited)}.querySelectorAll('button')).find(button=>button.textContent==='撤回').click()`);
    await waitFor(member, `state.messages.get(state.active.id)?.some(message=>message.id===${JSON.stringify(recalledMessageId)}&&Boolean(message.recalledAt))`, "撤回状态同步");
    await evaluate(member, `document.getElementById('messageSearchButton').click();document.getElementById('messageSearchInput').value=${JSON.stringify(original)};document.getElementById('runMessageSearchButton').click()`);
    await waitFor(member, "document.getElementById('messageToolsResults').textContent.includes('没有可见结果')", "撤回正文不再被搜索");

    await evaluate(admin, "document.getElementById('fileLibraryButton').click();document.getElementById('fileSearchInput').value='安全';document.getElementById('searchFilesButton').click()");
    await waitFor(admin, "!document.getElementById('fileLibraryModal').classList.contains('hidden')&&document.getElementById('fileLibraryError').textContent===''", "文件权限搜索入口可用");
    await evaluate(admin, "document.getElementById('closeFileLibraryButton').click();document.getElementById('messagePolicyButton').click()");
    await waitFor(admin, "!document.getElementById('messagePolicyModal').classList.contains('hidden')", "管理员消息策略入口");
    if (!await evaluate(member, "document.getElementById('messagePolicyButton').classList.contains('hidden')")) throw new Error("普通成员不应看到消息策略入口");
    await evaluate(admin, "document.getElementById('closeMessagePolicyButton').click()");
    await evaluate(member, "document.getElementById('closeMessageToolsButton').click()");

    const groupName = `EP06群协作-${Date.now()}`;
    const groupOriginal = `EP06群消息-${Date.now()}`;
    const groupEdited = `${groupOriginal}-已编辑`;
    await evaluate(admin, "document.getElementById('createGroupButton').click()");
    await waitFor(admin, "!document.getElementById('groupModal').classList.contains('hidden')", "打开群创建入口");
    await evaluate(admin, `document.getElementById('groupName').value=${JSON.stringify(groupName)}`);
    for (const username of ["member", "member2"]) {
        await waitFor(admin, `Boolean(${exactAccountRow("groupMembers", username)})`, `显示群成员 ${username}`);
        await evaluate(admin, `${exactAccountRow("groupMembers", username)}.querySelector('input').click()`);
    }
    await evaluate(admin, "document.getElementById('groupForm').requestSubmit()");
    await waitFor(admin, "document.getElementById('groupModal').classList.contains('hidden')", "创建三人群");
    await Promise.all([openGroup(member, groupName), openGroup(member2, groupName)]);
    await evaluate(admin, `document.getElementById('importantMessage').checked=true;document.getElementById('messageInput').value=${JSON.stringify(groupOriginal)};document.getElementById('composer').requestSubmit()`);
    for (const page of [admin, member, member2]) await waitFor(page, `Boolean(${messageArticle(groupOriginal)})`, `${page.username} 收到群重要消息`);
    await evaluate(member, `Array.from(${messageArticle(groupOriginal)}.querySelectorAll('button')).find(button=>button.textContent==='确认收到').click()`);
    await waitFor(member, "document.getElementById('toast').textContent.includes('已确认收到')", "成员确认群重要消息");
    await evaluate(admin, `Array.from(${messageArticle(groupOriginal)}.querySelectorAll('button')).find(button=>button.textContent==='编辑').click();document.getElementById('messageInput').value=${JSON.stringify(groupEdited)};document.getElementById('composer').requestSubmit()`);
    await waitFor(member, `Boolean(${messageArticle(groupEdited)})`, "群消息编辑实时同步");
    const groupMessageId = await evaluate(admin, `state.messages.get(state.active.id).find(message=>message.content===${JSON.stringify(groupEdited)}).id`);
    await evaluate(admin, `window.confirm=()=>true;Array.from(${messageArticle(groupEdited)}.querySelectorAll('button')).find(button=>button.textContent==='撤回').click()`);
    await waitFor(member, `state.messages.get(state.active.id)?.some(message=>message.id===${JSON.stringify(groupMessageId)}&&Boolean(message.recalledAt))`, "群消息撤回实时同步");
    await evaluate(member, `document.getElementById('messageSearchButton').click();document.getElementById('messageSearchInput').value=${JSON.stringify(groupOriginal)};document.getElementById('runMessageSearchButton').click()`);
    await waitFor(member, "document.getElementById('messageToolsResults').textContent.includes('没有可见结果')", "群撤回正文不再被搜索");

    process.stdout.write(JSON.stringify({ status: "PASS", accounts: [admin.username, member.username, member2.username],
        checks: ["重要消息确认", "引用回复", "私人收藏", "编辑同步与搜索", "站内转发", "撤回后搜索不泄露正文",
            "文件名权限搜索入口", "管理员消息策略入口与成员隐藏", "群重要消息确认", "群编辑/撤回实时同步与搜索隐私"] }, null, 2));
} finally {
    if (socket) socket.close();
    browserProcess.kill();
}
