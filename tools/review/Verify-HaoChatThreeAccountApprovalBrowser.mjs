import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const projectRoot = "F:\\HaoChat";
const accounts = JSON.parse(fs.readFileSync(path.join(projectRoot, "target", "user-review", "demo-accounts.json"), "utf8").replace(/^\uFEFF/, ""));
const chatUrl = process.env.HAOCHAT_CHAT_URL || accounts.chatUrl;
const browserPath = ["C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"].find(fs.existsSync);
if (!browserPath) throw new Error("未找到 Chrome 或 Edge");

const debugPort = 19237;
const profileDirectory = path.join(projectRoot, "target", `browser-ep07-review-${Date.now()}`);
fs.mkdirSync(profileDirectory, { recursive: true });
const browserProcess = spawn(browserPath, ["--headless=new", "--disable-gpu", "--no-first-run",
    `--remote-debugging-port=${debugPort}`, `--user-data-dir=${profileDirectory}`, "about:blank"], { stdio: "ignore" });
let socket;
let nextId = 1;
const pending = new Map();
const delay = milliseconds => new Promise(resolve => setTimeout(resolve, milliseconds));

async function waitForDebugger() {
    for (let attempt = 0; attempt < 80; attempt++) {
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
async function createPage(account) {
    const { browserContextId } = await command("Target.createBrowserContext");
    const { targetId } = await command("Target.createTarget", { url: "about:blank", browserContextId });
    const { sessionId } = await command("Target.attachToTarget", { targetId, flatten: true });
    const page = { browserContextId, sessionId, username: account.username };
    await command("Page.enable", {}, sessionId);
    await command("Runtime.enable", {}, sessionId);
    await command("Page.navigate", { url: chatUrl }, sessionId);
    await waitFor(page, "document.readyState === 'complete'", "页面加载");
    await evaluate(page, `new Promise((resolve,reject)=>{const request=indexedDB.open('haochat-device',1);request.onupgradeneeded=()=>request.result.createObjectStore('identity');request.onerror=()=>reject(new Error('无法写入审核设备身份'));request.onsuccess=()=>{const db=request.result;const transaction=db.transaction('identity','readwrite');transaction.objectStore('identity').put('review_ep07_${account.username}','deviceId');transaction.oncomplete=()=>{db.close();resolve(true)};transaction.onerror=()=>reject(new Error('无法写入审核设备身份'));};})`);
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
async function openApproval(page) {
    await evaluate(page, "document.getElementById('approvalError').textContent=''");
    await evaluate(page, "openApprovals()");
    await waitFor(page, "!document.getElementById('approvalModal').classList.contains('hidden')", `${page.username} 打开审批中心`);
    await delay(800);
    const error = await evaluate(page, "document.getElementById('approvalError').textContent");
    if (error) throw new Error(`${page.username} 审批中心错误：${error}`);
}
const memberOption = (selectExpression, username) =>
    `Array.from(${selectExpression}.options).find(option=>option.textContent.includes('（${username}）'))`;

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
    const applicant = await createPage(accounts.member);
    const approver = await createPage(accounts.member2);
    const flowName = `EP07采购审批-${Date.now()}`;
    const requestTitle = `采购键盘-${Date.now()}`;
    const shiftName = `标准班-${Date.now()}`;
    const groupName = `研发固定班-${Date.now()}`;
    const todayGroupName = `今日打卡组-${Date.now()}`;
    const calendarName = `浏览器工作日-${Date.now()}`;
    const flexibleShiftName = `弹性班-${Date.now()}`;
    const flexibleGroupName = `弹性考勤组-${Date.now()}`;
    const scheduledGroupName = `排班考勤组-${Date.now()}`;

    if (!await evaluate(applicant, "document.getElementById('attendanceButton').classList.contains('hidden')")) {
        throw new Error("普通成员不应看到考勤管理入口");
    }
    await evaluate(admin, "document.getElementById('attendanceButton').click()");
    await waitFor(admin, "!document.getElementById('attendanceModal').classList.contains('hidden')", "管理员打开考勤管理");
    await evaluate(admin, `document.getElementById('attendanceShiftName').value=${JSON.stringify(shiftName)};
        document.getElementById('attendanceStartTime').value='09:00';document.getElementById('attendanceEndTime').value='18:00';
        document.getElementById('attendanceBreakMinutes').value='60';document.getElementById('createAttendanceShiftButton').click()`);
    await waitFor(admin, "document.getElementById('toast').textContent.includes('班次已创建')", "管理员创建固定班次");
    await waitFor(admin, `document.getElementById('attendanceShifts').textContent.includes(${JSON.stringify(shiftName)})`, "固定班次列表更新");
    await evaluate(admin, `document.getElementById('attendanceShiftName').value=${JSON.stringify(flexibleShiftName)};
        document.getElementById('attendanceShiftType').value='FLEXIBLE';document.getElementById('attendanceStartTime').value='08:00';
        document.getElementById('attendanceLatestStartTime').value='10:00';document.getElementById('attendanceRequiredMinutes').value='480';
        document.getElementById('createAttendanceShiftButton').click()`);
    await waitFor(admin, "document.getElementById('toast').textContent.includes('弹性班次已创建')", "管理员创建弹性班次");
    await waitFor(admin, `document.getElementById('attendanceShifts').textContent.includes(${JSON.stringify(flexibleShiftName)})&&document.getElementById('attendanceShifts').textContent.includes('应工作 480 分钟')`, "弹性班规则显示完整");
    const browserToday = await evaluate(admin, "api('/api/v1/attendance/today')");
    const existingCalendar = await evaluate(admin, `(async()=>{const rows=await api('/api/v1/attendance/calendar-days?from=${browserToday.date}&to=${browserToday.date}');return rows.length?rows[0]:null})()`);
    if (!existingCalendar) {
        await evaluate(admin, `document.getElementById('attendanceCalendarDate').value=${JSON.stringify(browserToday.date)};
            document.getElementById('attendanceCalendarType').value='WORKDAY';
            document.getElementById('attendanceCalendarName').value=${JSON.stringify(calendarName)};
            document.getElementById('createAttendanceCalendarButton').click()`);
        await waitFor(admin, "document.getElementById('toast').textContent.includes('工作日历规则已创建')", "管理员创建当天工作日规则");
        await waitFor(admin, `document.getElementById('attendanceCalendarDays').textContent.includes(${JSON.stringify(calendarName)})`, "工作日历显示当天规则");
        await evaluate(admin, `document.getElementById('attendanceError').textContent='';document.getElementById('attendanceCalendarName').value='不可覆盖';document.getElementById('createAttendanceCalendarButton').click()`);
        await waitFor(admin, "document.getElementById('attendanceError').textContent.includes('历史规则不能覆盖')", "重复日历规则被拒绝");
    }
    const existingAttendanceGroup = await evaluate(admin, "document.getElementById('attendanceGroups').textContent.includes('体验成员')&&document.getElementById('attendanceGroups').textContent.includes('弹性班')");
    if (!existingAttendanceGroup) {
        await evaluate(admin, `document.getElementById('attendanceGroupName').value=${JSON.stringify(flexibleGroupName)};
            document.getElementById('attendanceGroupType').value='FLEXIBLE';
            document.getElementById('attendanceGroupShift').value=Array.from(document.getElementById('attendanceGroupShift').options).find(option=>option.textContent.includes(${JSON.stringify(flexibleShiftName)})).value;
            Array.from(document.getElementById('attendanceGroupMembers').options).find(option=>option.textContent.includes('（member）')).selected=true;
            document.getElementById('attendanceEffectiveFrom').value=${JSON.stringify(browserToday.date)};
            document.getElementById('createAttendanceGroupButton').click()`);
        await waitFor(admin, "document.getElementById('toast').textContent.includes('弹性班考勤组已创建')", "管理员创建弹性班考勤组");
        await waitFor(admin, `document.getElementById('attendanceGroups').textContent.includes(${JSON.stringify(flexibleGroupName)})&&document.getElementById('attendanceGroups').textContent.includes('体验成员')&&document.getElementById('attendanceGroups').textContent.includes('弹性班')`, "弹性考勤组显示生效成员");
    }
    const applicantToday = await evaluate(applicant, "api('/api/v1/attendance/today')");
    if (!applicantToday.assignment || applicantToday.assignment.shiftType!=='FLEXIBLE') throw new Error("成员未解析到弹性班");
    await evaluate(admin, `document.getElementById('attendanceGroupName').value=${JSON.stringify(scheduledGroupName)};
        document.getElementById('attendanceGroupType').value='SCHEDULED';
        Array.from(document.getElementById('attendanceGroupMembers').options).forEach(option=>option.selected=option.textContent.includes('（member2）'));
        document.getElementById('attendanceEffectiveFrom').value=${JSON.stringify(browserToday.date)};
        document.getElementById('createAttendanceGroupButton').click()`);
    await waitFor(admin, "document.getElementById('toast').textContent.includes('排班考勤组已创建')", "管理员创建排班考勤组");
    await evaluate(admin, `document.getElementById('attendanceScheduleGroup').value=Array.from(document.getElementById('attendanceScheduleGroup').options).find(option=>option.textContent.includes(${JSON.stringify(scheduledGroupName)})).value;
        document.getElementById('attendanceScheduleDate').value=${JSON.stringify(browserToday.date)};
        document.getElementById('attendanceScheduleShift').value=Array.from(document.getElementById('attendanceScheduleShift').options).find(option=>option.textContent.includes(${JSON.stringify(shiftName)})).value;
        document.getElementById('createAttendanceScheduleButton').click()`);
    await waitFor(admin, "document.getElementById('toast').textContent.includes('排班已创建')", "管理员新增当日排班");
    await waitFor(admin, `document.getElementById('attendanceSchedules').textContent.includes(${JSON.stringify(shiftName)})`, "排班列表显示实际班次");
    const scheduledToday = await evaluate(approver, "api('/api/v1/attendance/today')");
    if (!scheduledToday.assignment || scheduledToday.assignment.groupType!=='SCHEDULED') throw new Error("成员未解析到当日排班");
    const approverToday = await evaluate(approver, "api('/api/v1/attendance/today')");
    if (!approverToday.assignment) {
        await evaluate(admin, `document.getElementById('attendanceGroupName').value=${JSON.stringify(todayGroupName)};
            Array.from(document.getElementById('attendanceGroupMembers').options).find(option=>option.textContent.includes('（member2）')).selected=true;
            document.getElementById('attendanceEffectiveFrom').value=${JSON.stringify(approverToday.date)};
            document.getElementById('createAttendanceGroupButton').click()`);
        await waitFor(admin, "document.getElementById('toast').textContent.includes('考勤组已创建')", "管理员创建今日生效考勤组");
        await waitFor(admin, `document.getElementById('attendanceGroups').textContent.includes(${JSON.stringify(todayGroupName)})&&document.getElementById('attendanceGroups').textContent.includes('体验成员二')`, "今日考勤组显示打卡成员");
    }
    await evaluate(admin, "document.getElementById('closeAttendanceButton').click()");

    await evaluate(approver, "document.getElementById('clockButton').click()");
    await waitFor(approver, "!document.getElementById('clockModal').classList.contains('hidden')&&document.getElementById('clockAssignment').textContent.includes('标准班')&&document.getElementById('clockAssignment').textContent.includes('工作日')", "成员看到当日生效班次和工作日历");
    if (await evaluate(approver, "Array.from(document.querySelectorAll('.clock-action')).some(button=>button.disabled)")) throw new Error("工作日不应禁用打卡按钮");
    const hasClockIn = await evaluate(approver, "document.getElementById('clockRecords').textContent.includes('上班')");
    if (!hasClockIn) {
        await evaluate(approver, "document.getElementById('clockMethod').value='WIFI';document.getElementById('clockWifi').value='office-browser-5g';Array.from(document.querySelectorAll('.clock-action')).find(button=>button.dataset.type==='IN').click()");
        await waitFor(approver, "document.getElementById('toast').textContent.includes('上班打卡成功')&&document.getElementById('clockRecords').textContent.includes('Wi-Fi office-browser-5g')", "成员完成 Wi-Fi 上班打卡");
    }
    await evaluate(approver, "document.getElementById('toast').textContent='';document.getElementById('clockMethod').value='WIFI';document.getElementById('clockWifi').value='office-browser-5g';Array.from(document.querySelectorAll('.clock-action')).find(button=>button.dataset.type==='IN').click()");
    await waitFor(approver, "document.getElementById('clockError').textContent.includes('今天已完成该类型打卡')", "重复上班打卡被拒绝");
    const hasClockOut = await evaluate(approver, "document.getElementById('clockRecords').textContent.includes('下班')");
    if (!hasClockOut) {
        await evaluate(approver, "document.getElementById('clockError').textContent='';document.getElementById('clockMethod').value='FIELD';document.getElementById('clockLatitude').value='31.230400';document.getElementById('clockLongitude').value='121.473700';document.getElementById('clockLocation').value='客户现场';document.getElementById('clockNote').value='真实浏览器外勤验证';document.getElementById('clockPrivacy').checked=true;Array.from(document.querySelectorAll('.clock-action')).find(button=>button.dataset.type==='OUT').click()");
        await waitFor(approver, "document.getElementById('toast').textContent.includes('下班打卡成功')&&document.getElementById('clockRecords').textContent.includes('外勤 客户现场')", "成员确认隐私告知后完成外勤下班打卡");
    }
    await waitFor(approver, `document.getElementById('attendanceMyResults').textContent.includes(${JSON.stringify(approverToday.date)})&&!document.getElementById('attendanceMyResults').textContent.includes('缺上班卡、缺下班卡')`, "成员近 7 天考勤结果随原始打卡刷新");
    await evaluate(approver, "document.getElementById('closeClockButton').click()");

    await evaluate(admin, "document.getElementById('attendanceButton').click()");
    await waitFor(admin, "!document.getElementById('attendanceModal').classList.contains('hidden')", "管理员重新打开考勤管理");
    await evaluate(admin, `document.getElementById('attendanceRecordDate').value=${JSON.stringify(approverToday.date)};document.getElementById('loadAttendanceRecordsButton').click()`);
    await waitFor(admin, "document.getElementById('attendanceRecords').textContent.includes('（member2）')&&document.getElementById('attendanceRecords').textContent.includes('上班')&&document.getElementById('attendanceRecords').textContent.includes('下班')", "管理员按日查看打卡人员与两条原始记录");
    await evaluate(admin, `document.getElementById('attendanceResultMember').value=Array.from(document.getElementById('attendanceResultMember').options).find(option=>option.textContent.includes('（member2）')).value;document.getElementById('attendanceResultFrom').value=${JSON.stringify(approverToday.date)};document.getElementById('attendanceResultTo').value=${JSON.stringify(approverToday.date)};document.getElementById('loadAttendanceResultsButton').click()`);
    await waitFor(admin, "document.getElementById('attendanceResults').textContent.includes('体验成员二（member2）')&&document.getElementById('attendanceResults').textContent.includes('原始打卡 2 条')&&document.getElementById('attendanceResults').textContent.includes('汇总 · 应考勤 1 天')&&!document.getElementById('attendanceResults').textContent.includes('缺上班卡、缺下班卡')", "管理员查询成员可追溯考勤日结果和区间汇总");
    await evaluate(admin, `document.getElementById('attendanceCorrectionDate').value=${JSON.stringify(approverToday.date)};document.getElementById('attendanceCorrectionStatus').value='NORMAL';document.getElementById('attendanceCorrectionReason').value='真实浏览器人工复核';document.getElementById('correctAttendanceResultButton').click()`);
    await waitFor(admin, "document.getElementById('toast').textContent.includes('考勤结果已纠正并保留历史')&&document.getElementById('attendanceResults').textContent.includes('正常（人工纠正）')&&document.getElementById('attendanceCorrectionHistory').textContent.includes('真实浏览器人工复核')", "管理员人工纠正结果并查看前后值历史");
    await evaluate(admin, "document.getElementById('loadEnterpriseAttendanceSummaryButton').click()");
    await waitFor(admin, "document.getElementById('attendanceEnterpriseSummary').textContent.includes('体验成员二（member2）')&&document.getElementById('attendanceEnterpriseSummary').textContent.includes('已纠正 1 天')", "管理员查看企业全部在职成员汇总");
    const unchangedClocks = await evaluate(admin, `(async()=>{const rows=await api('/api/v1/attendance/clock-records?date=${approverToday.date}');return rows.filter(item=>item.username==='member2').length})()`);
    if (unchangedClocks !== 2) throw new Error(`人工纠正不应修改两条原始打卡，实际 ${unchangedClocks} 条`);
    await evaluate(admin, "document.getElementById('closeAttendanceButton').click()");
    await evaluate(approver, "document.getElementById('clockButton').click()");
    await waitFor(approver, "document.getElementById('attendanceMyResults').textContent.includes('近 7 天汇总')&&document.getElementById('attendanceMyResults').textContent.includes('正常（人工纠正）')&&document.getElementById('attendanceMyResults').textContent.includes('真实浏览器人工复核')", "成员查看个人汇总、人工纠正结果和完整原因历史");
    await evaluate(approver, "document.getElementById('closeClockButton').click()");

    await openApproval(admin);
    await waitFor(admin, "!document.getElementById('approvalAdmin').classList.contains('hidden')", "管理员显示流程定义入口");
    await waitFor(admin, "['请假申请','补卡申请','出差申请','加班申请','文件外发申请'].every(name=>document.getElementById('approvalTemplates').textContent.includes(name))", "管理员看到五类内置模板");
    await evaluate(admin, "Array.from(document.querySelectorAll('#approvalTemplates button')).find(button=>button.parentElement.textContent.includes('请假申请')).click()");
    await waitFor(admin, "document.getElementById('toast').textContent.includes('模板已复制')", "管理员复制请假模板为草稿");
    await waitFor(admin, "document.querySelectorAll('#approvalFieldBuilder [data-kind=\"field\"]').length===5", "复制模板的五个字段进入编辑器");
    await evaluate(admin, "document.getElementById('newApprovalDefinitionButton').click()");
    await waitFor(admin, "document.querySelectorAll('#approvalFieldBuilder [data-kind=\"field\"]').length===1&&document.querySelectorAll('#approvalStepBuilder [data-kind=\"step\"]').length===1&&document.querySelector('#approvalStepBuilder select[multiple]')?.options.length>=3", "流程定义编辑器加载完成");
    await evaluate(admin, "document.getElementById('addApprovalStepButton').click()");
    await waitFor(admin, "document.querySelectorAll('#approvalStepBuilder [data-kind=\"step\"]').length===2", "添加第二审批节点");
    await evaluate(admin, `document.getElementById('approvalDefinitionName').value=${JSON.stringify(flowName)};
        document.getElementById('approvalDefinitionDescription').value='三账号真实浏览器审批验收';
        document.querySelector('#approvalFieldBuilder [data-kind="field"] input').value='reason';
        document.querySelectorAll('#approvalFieldBuilder [data-kind="field"] input')[1].value='采购事由';
        document.querySelectorAll('#approvalStepBuilder [data-kind="step"]')[0].querySelector('input').value='部门初审';
        ${memberOption("document.querySelectorAll('#approvalStepBuilder select[multiple]')[0]", "member2")}.selected=true;
        document.querySelectorAll('#approvalStepBuilder [data-kind="step"]')[1].querySelector('input').value='管理员复审';
        ${memberOption("document.querySelectorAll('#approvalStepBuilder select[multiple]')[1]", "admin")}.selected=true;
        ${memberOption("document.getElementById('approvalWatchers')", "admin")}.selected=true;
        document.getElementById('saveApprovalDefinitionButton').click()`);
    await waitFor(admin, "document.getElementById('toast').textContent.includes('草稿已保存')", "保存审批流程草稿");
    await evaluate(admin, "window.confirm=()=>true;document.getElementById('publishApprovalDefinitionButton').click()");
    await waitFor(admin, "document.getElementById('toast').textContent.includes('新版本已发布')", "发布审批流程版本");

    await openApproval(applicant);
    if (!await evaluate(applicant, "document.getElementById('approvalAdmin').classList.contains('hidden')")) {
        throw new Error("普通成员不应看到流程定义管理入口");
    }
    await waitFor(applicant, `Array.from(document.getElementById('approvalSubmitDefinition').options).some(option=>option.textContent.includes(${JSON.stringify(flowName)}))`, "成员看到已发布流程");
    const attachmentName = `审批敏感附件-${Date.now()}.png`;
    await evaluate(applicant, `(async()=>{const bytes=Uint8Array.from(atob('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII='),c=>c.charCodeAt(0));const form=new FormData();form.append('file',new File([bytes],${JSON.stringify(attachmentName)},{type:'image/png'}));const response=await fetch('/api/v1/files',{method:'POST',headers:{Authorization:'Bearer '+state.accessToken},body:form});if(!response.ok)throw new Error('审批附件上传失败');const file=await response.json();approvalOption(document.getElementById('approvalAttachments'),file.id,file.displayName);document.getElementById('approvalAttachments').value=file.id;return file.id;})()`);
    await evaluate(applicant, `document.getElementById('approvalSubmitDefinition').value=Array.from(document.getElementById('approvalSubmitDefinition').options).find(option=>option.textContent.includes(${JSON.stringify(flowName)})).value;
        document.getElementById('approvalSubmitDefinition').dispatchEvent(new Event('change'))`);
    await waitFor(applicant, "Boolean(document.querySelector('#approvalDynamicForm [data-approval-key=" + '"reason"' + "]'))", "动态申请表单加载");
    await evaluate(applicant, `document.getElementById('approvalSubmitTitle').value=${JSON.stringify(requestTitle)};
        document.querySelector('#approvalDynamicForm [data-approval-key="reason"]').value='研发办公设备采购';
        document.getElementById('submitApprovalButton').click()`);
    await waitFor(applicant, "document.getElementById('toast').textContent.includes('申请已提交')", "成员提交审批");
    await waitFor(applicant, `document.getElementById('approvalDetail').textContent.includes(${JSON.stringify(requestTitle)})`, "申请人看到审批详情");
    await evaluate(applicant, "Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='催办当前审批人').click()");
    await waitFor(applicant, "document.getElementById('toast').textContent.includes('已提醒当前审批人')", "申请人催办");

    await openApproval(approver);
    await evaluate(approver, "loadApprovalInstances('TASKS')");
    await waitFor(approver, `document.getElementById('approvalInstances').textContent.includes(${JSON.stringify(requestTitle)})`, "审批人收到待办");
    await evaluate(approver, `Array.from(document.querySelectorAll('#approvalInstances button')).find(button=>button.textContent.includes(${JSON.stringify(requestTitle)})).click()`);
    await waitFor(approver, "document.getElementById('approvalDetail').textContent.includes('审批意见')", "审批人打开待办详情");
    const attachmentChecks = await evaluate(approver, `({name:document.getElementById('approvalDetail').textContent.includes(${JSON.stringify(attachmentName)}),preview:Array.from(document.querySelectorAll('#approvalDetail button')).some(button=>button.textContent==='在线预览'),download:Array.from(document.querySelectorAll('#approvalDetail button')).some(button=>button.textContent==='下载')})`);
    if (!attachmentChecks.name || !attachmentChecks.preview || attachmentChecks.download) throw new Error(`审批附件最小权限不符合预期：${JSON.stringify(attachmentChecks)}`);
    const countersignCandidates = await evaluate(approver, `Array.from(Array.from(document.querySelectorAll('#approvalDetail label')).find(label=>label.textContent.startsWith('会签加签成员')).querySelector('select').options).map(option=>option.textContent)`);
    if (countersignCandidates.some(candidate => candidate.includes(`（${accounts.member.username}）`))) {
        throw new Error(`加签候选不应包含申请人：${JSON.stringify(countersignCandidates)}`);
    }
    await evaluate(approver, `${memberOption("Array.from(document.querySelectorAll('#approvalDetail label')).find(label=>label.textContent.startsWith('会签加签成员')).querySelector('select')", "admin")}.selected=true;
        Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder.includes('共同会签')).value='请管理员共同确认';
        Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='邀请会签').click()`);
    await waitFor(approver, "document.getElementById('toast').textContent.includes('共同会签')", "审批人邀请管理员会签");
    await evaluate(approver, "document.getElementById('toast').textContent='';Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder==='请填写明确的审批意见').value='初审同意';Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='同意').click()");
    await waitFor(approver, "document.getElementById('toast').textContent.includes('已同意审批')", "初审人同意申请");

    await evaluate(admin, "loadApprovalInstances('TASKS')");
    await waitFor(admin, `document.getElementById('approvalInstances').textContent.includes(${JSON.stringify(requestTitle)})`, "管理员收到会签待办");
    await evaluate(admin, `Array.from(document.querySelectorAll('#approvalInstances button')).find(button=>button.textContent.includes(${JSON.stringify(requestTitle)})).click()`);
    await waitFor(admin, "document.getElementById('approvalDetail').textContent.includes('审批意见')", "管理员打开会签待办");
    await evaluate(admin, "document.getElementById('toast').textContent='';Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder==='请填写明确的审批意见').value='管理员会签同意';Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='同意').click()");
    await waitFor(admin, "document.getElementById('toast').textContent.includes('已同意审批')", "管理员完成会签");
    await waitFor(admin, "Array.from(document.querySelectorAll('#approvalDetail button')).some(button=>button.textContent==='退回上一节点')", "会签完成后进入管理员复审");
    await evaluate(admin, "Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder.includes('退回原因')).value='请补充初审意见';window.confirm=()=>true;Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='退回上一节点').click()");
    await waitFor(admin, "document.getElementById('toast').textContent.includes('已退回上一节点')", "复审退回上一节点");

    await evaluate(approver, "loadApprovalInstances('TASKS')");
    await waitFor(approver, `document.getElementById('approvalInstances').textContent.includes(${JSON.stringify(requestTitle)})`, "退回后初审人重新收到待办");
    await evaluate(approver, `Array.from(document.querySelectorAll('#approvalInstances button')).find(button=>button.textContent.includes(${JSON.stringify(requestTitle)})).click()`);
    await waitFor(approver, "document.getElementById('approvalDetail').textContent.includes('第 2 轮')", "页面展示重新审批轮次");
    await evaluate(approver, "document.getElementById('toast').textContent='';Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder==='请填写明确的审批意见').value='补充后再次同意';Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='同意').click()");
    await waitFor(approver, "document.getElementById('toast').textContent.includes('已同意审批')", "初审人再次同意");

    await evaluate(admin, "loadApprovalInstances('TASKS')");
    await waitFor(admin, `document.getElementById('approvalInstances').textContent.includes(${JSON.stringify(requestTitle)})`, "管理员重新收到复审待办");
    await evaluate(admin, `Array.from(document.querySelectorAll('#approvalInstances button')).find(button=>button.textContent.includes(${JSON.stringify(requestTitle)})).click()`);
    await waitFor(admin, "document.getElementById('approvalDetail').textContent.includes('审批意见')", "复审人重新打开待办详情");
    await evaluate(admin, `${memberOption("document.querySelector('#approvalDetail select')", "member2")}.selected=true;
        Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder==='说明转交原因').value='转交初审人最终确认';
        window.confirm=()=>true;Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='确认转交').click()`);
    await waitFor(admin, "document.getElementById('toast').textContent.includes('待办已转交')", "复审人转交待办");

    await evaluate(approver, "loadApprovalInstances('TASKS')");
    await waitFor(approver, `document.getElementById('approvalInstances').textContent.includes(${JSON.stringify(requestTitle)})`, "转交后新处理人收到待办");
    await evaluate(approver, `Array.from(document.querySelectorAll('#approvalInstances button')).find(button=>button.textContent.includes(${JSON.stringify(requestTitle)})).click()`);
    await waitFor(approver, "document.getElementById('approvalDetail').textContent.includes('审批意见')", "新处理人打开待办详情");
    await evaluate(approver, "document.getElementById('toast').textContent='';Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder==='请填写明确的审批意见').value='最终同意';Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='同意').click()");
    await waitFor(approver, "document.getElementById('toast').textContent.includes('已同意审批')", "新处理人同意申请");
    await waitFor(approver, "document.getElementById('approvalDetail').textContent.includes('已通过')", "审批完成状态更新");
    const traceChecks = await evaluate(approver, `({submitted:document.getElementById('approvalDetail').textContent.includes('SUBMITTED'),reminded:document.getElementById('approvalDetail').textContent.includes('REMINDER_SENT'),countersigned:document.getElementById('approvalDetail').textContent.includes('TASK_COUNTERSIGNED'),returned:document.getElementById('approvalDetail').textContent.includes('TASK_RETURNED'),transferred:document.getElementById('approvalDetail').textContent.includes('TASK_TRANSFERRED'),approved:document.getElementById('approvalDetail').textContent.includes('TASK_APPROVED'),device:document.getElementById('approvalDetail').textContent.includes('已记录设备'),session:document.getElementById('approvalDetail').textContent.includes('已记录会话')})`);
    if (!Object.values(traceChecks).every(Boolean)) throw new Error(`审批轨迹上下文不完整：${JSON.stringify(traceChecks)}`);

    const withdrawnTitle = `撤回采购-${Date.now()}`;
    await evaluate(applicant, `document.getElementById('approvalSubmitTitle').value=${JSON.stringify(withdrawnTitle)};
        document.querySelector('#approvalDynamicForm [data-approval-key="reason"]').value='临时采购';document.getElementById('submitApprovalButton').click()`);
    await waitFor(applicant, "document.getElementById('toast').textContent.includes('申请已提交')", "提交待撤回申请");
    await waitFor(applicant, "Array.from(document.querySelectorAll('#approvalDetail button')).some(button=>button.textContent==='撤回申请')", "显示撤回入口");
    await evaluate(applicant, "Array.from(document.querySelectorAll('#approvalDetail textarea')).find(area=>area.placeholder.includes('撤回')).value='采购计划取消';window.confirm=()=>true;Array.from(document.querySelectorAll('#approvalDetail button')).find(button=>button.textContent==='撤回申请').click()");
    await waitFor(applicant, "document.getElementById('toast').textContent.includes('申请已撤回')", "申请人撤回");
    await waitFor(applicant, "document.getElementById('approvalDetail').textContent.includes('已撤回')&&document.getElementById('approvalDetail').textContent.includes('INSTANCE_WITHDRAWN')", "撤回状态和轨迹更新");

    process.stdout.write(JSON.stringify({ status: "PASS", accounts: [admin.username, applicant.username, approver.username],
        checks: ["普通成员考勤入口隐藏", "管理员创建固定班次", "管理员创建弹性班次和弹性考勤组", "成员解析弹性规则", "管理员创建排班考勤组和当日排班", "成员解析排班实际班次", "管理员创建当天工作日历", "重复日历规则不可覆盖", "成员看到当日班次和工作日历", "工作日保持打卡可用", "Wi-Fi 上班打卡", "重复打卡拒绝", "隐私确认后外勤下班打卡", "成员考勤结果即时刷新", "管理员按日查看人员与原始记录", "管理员查询可追溯日结果和区间汇总", "管理员查看企业全部在职成员汇总", "管理员人工纠正并保留前后值", "人工纠正不修改原始打卡", "成员查看个人汇总和纠正原因历史", "五类内置模板与请假模板复制", "管理员可视化配置并发布", "普通成员定义入口隐藏", "动态表单发起", "敏感附件仅可预览不可下载", "申请人催办",
            "加签候选排除申请人", "当前处理人邀请会签", "会签全部同意后推进", "复审退回上一节点", "重新审批轮次", "审批人转交", "新处理人同意", "申请人撤回", "固定版本详情", "轨迹记录请求/设备/会话"] }, null, 2));
} finally {
    if (socket) socket.close();
    browserProcess.kill();
}
