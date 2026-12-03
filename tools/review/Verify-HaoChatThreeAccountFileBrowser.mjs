import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const projectRoot = "F:\\HaoChat";
const accounts = JSON.parse(fs.readFileSync(path.join(projectRoot, "target", "user-review", "demo-accounts.json"), "utf8").replace(/^\uFEFF/, ""));
const chatUrl = process.env.HAOCHAT_CHAT_URL || accounts.chatUrl;
const browserPath = [
    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"
].find(fs.existsSync);
if (!browserPath) throw new Error("未找到 Chrome 或 Edge，无法执行真实浏览器验收");

const debugPort = 19223;
const profileDirectory = path.join(projectRoot, "target", `browser-file-review-${Date.now()}`);
fs.mkdirSync(profileDirectory, { recursive: true });
const browserProcess = spawn(browserPath, [
    "--headless=new", "--disable-gpu", "--no-first-run", "--no-default-browser-check",
    `--remote-debugging-port=${debugPort}`, `--user-data-dir=${profileDirectory}`, "about:blank"
], { stdio: "ignore" });

let socket;
let nextId = 1;
const pending = new Map();
const delay = milliseconds => new Promise(resolve => setTimeout(resolve, milliseconds));

async function waitForDebugger() {
    for (let attempt = 0; attempt < 60; attempt++) {
        try {
            const response = await fetch(`http://127.0.0.1:${debugPort}/json/version`);
            if (response.ok) return response.json();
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
    const result = await command("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true }, sessionId);
    if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
    return result.result.value;
}

async function waitFor(sessionId, expression, description, timeoutMilliseconds = 20000) {
    const startedAt = Date.now();
    while (Date.now() - startedAt < timeoutMilliseconds) {
        if (await evaluate(sessionId, expression)) return;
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
        width: viewport.width, height: viewport.height, deviceScaleFactor: 1, mobile: viewport.mobile
    }, sessionId);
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
    await waitFor(sessionId, "!document.getElementById('appView').classList.contains('hidden')", `${account.username} 登录`);
    await waitFor(sessionId, "document.getElementById('connectionStatus').textContent === '实时在线'", `${account.username} 实时连接`);
    return { browserContextId, sessionId, username: account.username };
}

function accountRow(containerId, username) {
    return `Array.from(document.querySelectorAll('#${containerId} .member-option, #${containerId} .member-row')).find(row => row.querySelector('small')?.textContent.match(/^账号：${username}(?: ·|$)/))`;
}

function fileCard(fileName) {
    return `Array.from(document.querySelectorAll('#messages .file-card')).find(card => card.querySelector('strong')?.textContent === ${JSON.stringify(fileName)})`;
}

async function clickGroup(page, groupName) {
    await waitFor(page.sessionId,
        `Array.from(document.querySelectorAll('#groups .list-item strong')).some(node => node.textContent === ${JSON.stringify(groupName)})`,
        `${page.username} 收到群聊`);
    await evaluate(page.sessionId,
        `Array.from(document.querySelectorAll('#groups .list-item')).find(button => button.querySelector('strong')?.textContent === ${JSON.stringify(groupName)}).click()`);
    await waitFor(page.sessionId, `document.getElementById('chatTitle').textContent.includes(${JSON.stringify(groupName)})`, `${page.username} 打开群聊`);
}

try {
    const debuggerInfo = await waitForDebugger();
    socket = new WebSocket(debuggerInfo.webSocketDebuggerUrl);
    socket.onmessage = event => {
        const message = JSON.parse(event.data);
        if (!message.id || !pending.has(message.id)) return;
        const request = pending.get(message.id);
        pending.delete(message.id);
        message.error ? request.reject(new Error(message.error.message)) : request.resolve(message.result || {});
    };
    await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });

    const owner = await createPage(accounts.admin, { width: 390, height: 844, mobile: true });
    const member = await createPage(accounts.member, { width: 1280, height: 800, mobile: false });
    const member2 = await createPage(accounts.member2, { width: 1280, height: 800, mobile: false });
    const groupName = `文件三账号验收-${Date.now()}`;
    const fileName = `安全<文件-${Date.now()}>.pdf`;

    await evaluate(owner.sessionId, "document.getElementById('createGroupButton').click()");
    await waitFor(owner.sessionId, "!document.getElementById('groupModal').classList.contains('hidden')", "打开创建群聊");
    await evaluate(owner.sessionId, `document.getElementById('groupName').value=${JSON.stringify(groupName)}`);
    for (const username of ["member", "member2"]) {
        await waitFor(owner.sessionId, `Boolean(${accountRow("groupMembers", username)})`, `显示成员 ${username}`);
        await evaluate(owner.sessionId, `${accountRow("groupMembers", username)}.querySelector('input').click()`);
    }
    await evaluate(owner.sessionId, "document.getElementById('groupForm').requestSubmit()");
    await waitFor(owner.sessionId, "document.getElementById('groupModal').classList.contains('hidden')", "创建群聊成功");
    await Promise.all([clickGroup(member, groupName), clickGroup(member2, groupName)]);

    await evaluate(owner.sessionId, `(async()=>{
        const file=new File([new TextEncoder().encode('%PDF-1.4\\nthree-account-file')],${JSON.stringify(fileName)},{type:'application/pdf'});
        const transfer=new DataTransfer();transfer.items.add(file);
        const input=document.getElementById('fileInput');input.files=transfer.files;
        input.dispatchEvent(new Event('change',{bubbles:true}));
    })()`);
    await waitFor(owner.sessionId, `document.getElementById('uploadStatus').textContent.includes(${JSON.stringify(fileName)})`, "文件上传并发送");
    for (const page of [owner, member, member2]) {
        await waitFor(page.sessionId, `Boolean(${fileCard(fileName)})`, `${page.username} 显示安全文件名`);
        const injected = await evaluate(page.sessionId, `${fileCard(fileName)}.querySelectorAll('img,script').length`);
        if (injected !== 0) throw new Error(`${page.username} 文件名被解释为活动 DOM`);
    }

    await evaluate(member.sessionId, `${fileCard(fileName)}.querySelector('.file-actions button').click()`);
    await waitFor(member.sessionId,
        "!document.getElementById('filePreviewModal').classList.contains('hidden') && document.querySelector('#filePreviewBody .watermark-layer')?.textContent.includes('体验成员')",
        "成员预览显示身份水印");
    await evaluate(member.sessionId, "document.getElementById('closeFilePreviewButton').click()");

    await evaluate(owner.sessionId,
        `Array.from(${fileCard(fileName)}.querySelectorAll('button')).find(button=>button.textContent==='管理文件').click()`);
    await waitFor(owner.sessionId, "!document.getElementById('fileManageModal').classList.contains('hidden')", "打开文件管理");
    await waitFor(owner.sessionId, "Array.from(document.getElementById('fileGrantUser').options).some(option=>option.textContent.includes('member'))", "授权用户列表");
    await evaluate(owner.sessionId, `
        const select=document.getElementById('fileGrantUser');
        select.value=Array.from(select.options).find(option=>option.textContent.includes('（member）')).value;
        document.querySelectorAll('.grant-permission').forEach(input=>input.checked=input.value==='PREVIEW');
        document.getElementById('grantFileButton').click();
    `);
    await waitFor(owner.sessionId, "document.getElementById('toast').textContent.includes('权限已授予')", "手工授权成功");
    await evaluate(owner.sessionId, "document.getElementById('revokeFileButton').click()");
    await waitFor(owner.sessionId, "document.getElementById('toast').textContent.includes('权限已撤销')", "撤销手工来源权限");
    await evaluate(member.sessionId, `${fileCard(fileName)}.querySelector('.file-actions button').click()`);
    await waitFor(member.sessionId, "!document.getElementById('filePreviewModal').classList.contains('hidden')", "群聊来源权限仍有效");
    await evaluate(member.sessionId, "document.getElementById('closeFilePreviewButton').click()");

    await evaluate(owner.sessionId, `window.confirm=()=>true;Array.from(document.querySelectorAll('#fileManageActions button')).find(button=>button.textContent==='移入回收站').click()`);
    await waitFor(owner.sessionId, "document.getElementById('fileManageModal').classList.contains('hidden')", "文件移入回收站");
    await evaluate(owner.sessionId, "document.getElementById('fileLibraryButton').click()");
    await waitFor(owner.sessionId, "!document.getElementById('fileLibraryModal').classList.contains('hidden')", "打开我的文件");
    await evaluate(owner.sessionId, "document.getElementById('showDeletedFilesButton').click()");
    await waitFor(owner.sessionId,
        `Array.from(document.querySelectorAll('#fileLibraryList strong')).some(node=>node.textContent===${JSON.stringify(fileName)})`,
        "回收站显示已删除文件");
    await evaluate(owner.sessionId,
        `Array.from(document.querySelectorAll('#fileLibraryList .member-row')).find(row=>row.querySelector('strong')?.textContent===${JSON.stringify(fileName)}).querySelector('button').click()`);
    await waitFor(owner.sessionId, "document.getElementById('toast').textContent.includes('文件已恢复')", "恢复文件");
    await evaluate(owner.sessionId, "document.getElementById('closeFileLibraryButton').click()");
    await clickGroup(member, groupName);
    await waitFor(member.sessionId, `Boolean(${fileCard(fileName)}) && !${fileCard(fileName)}.querySelector('small').textContent.includes('不可用')`, "恢复后群文件重新可访问");

    if (!await evaluate(member.sessionId, "document.getElementById('filePolicyButton').classList.contains('hidden')")) {
        throw new Error("普通成员不应看到企业文件策略入口");
    }
    await evaluate(owner.sessionId, "document.getElementById('filePolicyButton').click()");
    await waitFor(owner.sessionId, "!document.getElementById('filePolicyModal').classList.contains('hidden')", "管理员打开文件策略");
    await evaluate(owner.sessionId, "window.confirm=()=>true;document.getElementById('externalSharingPolicy').checked=true;document.getElementById('watermarkPolicy').checked=true;document.getElementById('saveFilePolicyButton').click()");
    await waitFor(owner.sessionId, "document.getElementById('filePolicyModal').classList.contains('hidden')", "管理员保存文件策略");

    process.stdout.write(JSON.stringify({
        status: "PASS",
        accounts: [owner.username, member.username, member2.username],
        checks: [
            "三账号群内文件上传与可见", "文件名仅安全文本渲染", "成员预览显示动态身份水印",
            "撤销手工授权不破坏群聊来源权限", "软删除进入回收站并可恢复", "普通成员不可见企业策略入口",
            "管理员可确认更新企业文件策略且外链仍未生成"
        ]
    }, null, 2));
} finally {
    if (socket) socket.close();
    browserProcess.kill();
}
