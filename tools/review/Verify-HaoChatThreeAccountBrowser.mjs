import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const projectRoot = "F:\\HaoChat";
const accounts = JSON.parse(fs.readFileSync(path.join(projectRoot, "target", "user-review", "demo-accounts.json"), "utf8").replace(/^\uFEFF/, ""));
const chatUrl = process.env.HAOCHAT_CHAT_URL || accounts.chatUrl;
const chromeCandidates = [
    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"
];
const chromePath = chromeCandidates.find(fs.existsSync);
if (!chromePath) {
    throw new Error("未找到 Chrome 或 Edge，无法执行真实浏览器验收");
}

const debugPort = 19222;
const userDataDirectory = path.join(projectRoot, "target", "browser-review-profile");
fs.mkdirSync(userDataDirectory, { recursive: true });
const browserProcess = spawn(chromePath, [
    "--headless=new",
    "--disable-gpu",
    "--no-first-run",
    "--no-default-browser-check",
    `--remote-debugging-port=${debugPort}`,
    `--user-data-dir=${userDataDirectory}`,
    "about:blank"
], { stdio: "ignore" });

let socket;
let nextId = 1;
const pending = new Map();

function delay(milliseconds) {
    return new Promise(resolve => setTimeout(resolve, milliseconds));
}

async function waitForDebugger() {
    for (let attempt = 0; attempt < 60; attempt++) {
        try {
            const response = await fetch(`http://127.0.0.1:${debugPort}/json/version`);
            if (response.ok) {
                return response.json();
            }
        } catch { }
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

async function evaluate(sessionId, expression) {
    const result = await command("Runtime.evaluate", {
        expression,
        awaitPromise: true,
        returnByValue: true
    }, sessionId);
    if (result.exceptionDetails) {
        throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
    }
    return result.result.value;
}

async function waitFor(sessionId, expression, description, timeoutMilliseconds = 15000) {
    const startedAt = Date.now();
    while (Date.now() - startedAt < timeoutMilliseconds) {
        if (await evaluate(sessionId, expression)) {
            return;
        }
        await delay(200);
    }
    throw new Error(`等待超时：${description}`);
}

async function createPage(account, viewport) {
    const { browserContextId } = await command("Target.createBrowserContext");
    const { targetId } = await command("Target.createTarget", { url: "about:blank", browserContextId });
    const { sessionId } = await command("Target.attachToTarget", { targetId, flatten: true });
    await command("Page.enable", {}, sessionId);
    await command("Runtime.enable", {}, sessionId);
    await command("Network.enable", {}, sessionId);
    await command("Emulation.setDeviceMetricsOverride", {
        width: viewport.width,
        height: viewport.height,
        deviceScaleFactor: 1,
        mobile: viewport.mobile
    }, sessionId);
    if (chatUrl.includes("ngrok")) {
        await command("Network.setExtraHTTPHeaders", {
            headers: { "ngrok-skip-browser-warning": "true" }
        }, sessionId);
    }
    await command("Page.navigate", { url: chatUrl }, sessionId);
    await waitFor(sessionId, "document.readyState === 'complete'", "聊天页面加载");
    await evaluate(sessionId, `new Promise((resolve,reject)=>{const request=indexedDB.open('haochat-device',1);request.onupgradeneeded=()=>request.result.createObjectStore('identity');request.onerror=()=>reject(new Error('无法写入审核设备身份'));request.onsuccess=()=>{const db=request.result;const transaction=db.transaction('identity','readwrite');transaction.objectStore('identity').put('review_ep06_${account.username}','deviceId');transaction.oncomplete=()=>{db.close();resolve(true)};transaction.onerror=()=>reject(new Error('无法写入审核设备身份'));};})`);
    await evaluate(sessionId, `
        document.getElementById('tenantCode').value=${JSON.stringify(accounts.tenantCode)};
        document.getElementById('username').value=${JSON.stringify(account.username)};
        document.getElementById('password').value=${JSON.stringify(account.password)};
        document.getElementById('loginForm').requestSubmit();
    `);
    await waitFor(sessionId,
        "!document.getElementById('appView').classList.contains('hidden') || !document.getElementById('deviceVerification').classList.contains('hidden')",
        `${account.username} 登录或进入新设备验证`);
    if (await evaluate(sessionId, "!document.getElementById('deviceVerification').classList.contains('hidden')")) {
        await waitFor(sessionId, "/^\\d{6}$/.test(document.getElementById('deviceVerificationCode').value)", `${account.username} 获取本机审核验证码`);
        await evaluate(sessionId, "document.getElementById('verifyDeviceButton').click()");
    }
    await waitFor(sessionId,
        "!document.getElementById('appView').classList.contains('hidden')",
        `${account.username} 登录`);
    await waitFor(sessionId,
        "document.getElementById('connectionStatus').textContent === '实时在线'",
        `${account.username} 实时连接`, 20000);
    return { browserContextId, sessionId, username: account.username };
}

function exactAccountRow(containerId, username) {
    return `Array.from(document.querySelectorAll('#${containerId} .member-option, #${containerId} .member-row')).find(row => row.querySelector('small')?.textContent.match(/^账号：${username}(?: ·|$)/))`;
}

async function clickGroup(page, groupName) {
    await waitFor(page.sessionId,
        `Array.from(document.querySelectorAll('#groups .list-item strong')).some(node => node.textContent === ${JSON.stringify(groupName)})`,
        `${page.username} 收到群聊`);
    await evaluate(page.sessionId,
        `Array.from(document.querySelectorAll('#groups .list-item')).find(button => button.querySelector('strong')?.textContent === ${JSON.stringify(groupName)}).click()`);
    await waitFor(page.sessionId,
        `document.getElementById('chatTitle').textContent.includes(${JSON.stringify(groupName)})`,
        `${page.username} 打开群聊`);
}

try {
    const debuggerInfo = await waitForDebugger();
    socket = new WebSocket(debuggerInfo.webSocketDebuggerUrl);
    socket.onmessage = event => {
        const message = JSON.parse(event.data);
        if (!message.id) {
            return;
        }
        const request = pending.get(message.id);
        if (!request) {
            return;
        }
        pending.delete(message.id);
        if (message.error) {
            request.reject(new Error(message.error.message));
        } else {
            request.resolve(message.result || {});
        }
    };
    await new Promise((resolve, reject) => {
        socket.onopen = resolve;
        socket.onerror = reject;
    });

    const owner = await createPage(accounts.admin, { width: 390, height: 844, mobile: true });
    const member = await createPage(accounts.member, { width: 1280, height: 800, mobile: false });
    const member2 = await createPage(accounts.member2, { width: 1280, height: 800, mobile: false });
    const groupName = `三账号验收群-${Date.now()}`;
    const messageContent = `三账号实时消息-${Date.now()}`;

    await waitFor(owner.sessionId,
        "document.getElementById('directorySearch').getBoundingClientRect().width > 100 && document.getElementById('searchButton').getBoundingClientRect().height > 0",
        "手机宽度下查找入口可见");
    await waitFor(owner.sessionId,
        "document.getElementById('createGroupButton').getBoundingClientRect().height > 0",
        "手机宽度下创建群聊入口可见");

    await evaluate(owner.sessionId, "document.getElementById('directorySearch').value='member2';document.getElementById('searchButton').click()");
    await waitFor(owner.sessionId,
        "Array.from(document.querySelectorAll('#directory .member-result')).some(row => row.textContent.includes('账号：member2') && row.textContent.includes('发起单聊'))",
        "按账号查找同事并显示准确操作提示");

    await evaluate(owner.sessionId, "document.getElementById('createGroupButton').click()");
    await waitFor(owner.sessionId, "!document.getElementById('groupModal').classList.contains('hidden')", "打开创建群聊");
    await evaluate(owner.sessionId, `document.getElementById('groupName').value=${JSON.stringify(groupName)}`);
    for (const username of ["member", "member2"]) {
        await waitFor(owner.sessionId, `Boolean(${exactAccountRow("groupMembers", username)})`, `显示成员 ${username}`);
        await evaluate(owner.sessionId, `${exactAccountRow("groupMembers", username)}.querySelector('input').click()`);
    }
    await evaluate(owner.sessionId, "document.getElementById('groupForm').requestSubmit()");
    await waitFor(owner.sessionId, "document.getElementById('groupModal').classList.contains('hidden')", "创建群聊成功");

    await Promise.all([clickGroup(member, groupName), clickGroup(member2, groupName)]);
    await evaluate(owner.sessionId, `document.getElementById('messageInput').value=${JSON.stringify(messageContent)};document.getElementById('composer').requestSubmit()`);
    for (const page of [owner, member, member2]) {
        await waitFor(page.sessionId,
            `Array.from(document.querySelectorAll('#messages .bubble')).some(node => node.textContent === ${JSON.stringify(messageContent)})`,
            `${page.username} 收到群消息`);
    }

    await evaluate(owner.sessionId, "document.getElementById('manageGroupButton').click()");
    await waitFor(owner.sessionId, "!document.getElementById('manageGroupModal').classList.contains('hidden')", "群主打开群管理");
    await waitFor(owner.sessionId, `Boolean(${exactAccountRow("currentGroupMembers", "member")})`, "群成员列表加载");
    await evaluate(owner.sessionId, `${exactAccountRow("currentGroupMembers", "member")}.querySelector('button').click()`);
    await waitFor(owner.sessionId,
        `${exactAccountRow("currentGroupMembers", "member")}.querySelector('.role-badge').textContent === '管理员'`,
        "设置管理员");

    await evaluate(member.sessionId, "document.getElementById('manageGroupButton').click()");
    await waitFor(member.sessionId,
        "!document.getElementById('inviteSection').classList.contains('hidden') && document.getElementById('myGroupRole').textContent.includes('管理员')",
        "管理员权限实时生效");

    await evaluate(member2.sessionId, "window.confirm=()=>true;document.getElementById('manageGroupButton').click()");
    await waitFor(member2.sessionId, "!document.getElementById('leaveGroupButton').classList.contains('hidden')", "普通成员退出入口");
    await evaluate(member2.sessionId, "document.getElementById('leaveGroupButton').click()");
    await waitFor(member2.sessionId,
        `!Array.from(document.querySelectorAll('#groups .list-item strong')).some(node => node.textContent === ${JSON.stringify(groupName)})`,
        "普通成员退出后群聊消失");

    await evaluate(owner.sessionId, "window.confirm=()=>true");
    await waitFor(owner.sessionId,
        `!Boolean(${exactAccountRow("currentGroupMembers", "member2")})`,
        "群主实时看到成员退出");
    await evaluate(owner.sessionId,
        `${exactAccountRow("currentGroupMembers", "member")}.querySelectorAll('button')[1].click()`);
    await waitFor(owner.sessionId, "document.getElementById('myGroupRole').textContent.includes('管理员')", "群主转让完成");
    await evaluate(owner.sessionId, "document.getElementById('leaveGroupButton').click()");
    await waitFor(owner.sessionId,
        `!Array.from(document.querySelectorAll('#groups .list-item strong')).some(node => node.textContent === ${JSON.stringify(groupName)})`,
        "原群主退出群聊");

    await waitFor(member.sessionId, "!document.getElementById('dissolveSection').classList.contains('hidden')", "新群主权限实时生效");
    await evaluate(member.sessionId, "document.getElementById('confirmDissolve').click();document.getElementById('dissolveGroupButton').click()");
    await waitFor(member.sessionId,
        `!Array.from(document.querySelectorAll('#groups .list-item strong')).some(node => node.textContent === ${JSON.stringify(groupName)})`,
        "新群主解散群聊");

    process.stdout.write(JSON.stringify({
        status: "PASS",
        accounts: [owner.username, member.username, member2.username],
        checks: [
            "手机宽度下查找和建群入口可见",
            "查找同事提示准确",
            "勾选成员创建三人群",
            "三账号实时收到群和消息",
            "设置管理员实时生效",
            "普通成员退出",
            "群主转让与原群主退出",
            "新群主显式确认解散"
        ]
    }, null, 2));
} finally {
    if (socket) {
        socket.close();
    }
    browserProcess.kill();
}
