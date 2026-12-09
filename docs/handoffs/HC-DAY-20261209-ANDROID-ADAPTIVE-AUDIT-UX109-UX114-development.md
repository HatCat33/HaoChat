# HC-DAY-20261209-ANDROID-ADAPTIVE-AUDIT-UX109-UX114 开发交接单

## 交付标识

- 需求名称：Android 六配置自适应与基础无障碍矩阵
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：工具集成、真实失败分流、六配置复验和环境恢复完成；未提交、未推送、未发布

## 实现范围

- UX109：`Invoke-HaoChatAdaptiveSmoke.ps1` 新增 `-AuditAccessibility`，逐配置调用离线 UI 无障碍审计。
- UX110：矩阵覆盖 1080x2160 的字体 1.0/1.3/1.5/2.0、2160x1080 横屏 1.0、2560x1600 宽屏 1.0。
- UX111：每项保留启动、UI XML、截图、审计 JSON/CSV；新增矩阵 `summary.csv/txt`。
- UX112：UIAutomator 空根节点最多重试三次；根边界或审计失败立即中止。首轮在横屏真实失败后未伪造通过。
- UX113：新增设备状态前后 JSON 和精确比对；无论成功/失败均恢复尺寸、密度、字体、自动旋转与用户旋转。
- UX114：Pixel 3 API 35 最新 Debug 包完成六配置矩阵。横屏首屏的密码控件被滚动视口裁剪，审计将其记录为 observation，自动滚动后复验完整控件为 0 问题。
- UI 审计工具新增“滚动视口裁剪”识别，避免把可滚动边缘的部分可见高度误报成控件实际高度；只有后续滚动完整暴露并通过时矩阵才通过。

## 权限与数据

- 只操作 `emulator-5554` 上的 `com.haochat.mobile`，未操作个人真机或其他应用。
- 全程停留在空登录页，不输入账号/密码、不登录、不请求通知权限、不执行业务写操作。
- 调整的尺寸、密度、字体和旋转均是模拟器临时测试状态，最终与测试前完全一致。
- 无服务端、权限、租户、文件或审计逻辑变化。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 脚本语法 | 解析全部 `tools/android/*.ps1` | PASS：0 错误 | 当前工作区 |
| 首轮故障分流 | 六配置矩阵 | UIAutomator 空根节点导致明确失败；设置仍恢复 | `target/android-adaptive/20261209-094329/` |
| 横屏规则复核 | 初始横屏 UI 审计 | 识别 1 个被滚动视口裁剪的交互控件，不再误报实际尺寸 | `target/android-ui-audit/landscape-rule-recheck/` |
| 最终六配置矩阵 | `Invoke-HaoChatAdaptiveSmoke.ps1 ... -AuditAccessibility` | PASS：6/6；所有配置 0 issue | `target/android-adaptive/20261209-095016/summary.csv` |
| 横屏滚动复验 | 自动上滑、再次 UI dump/审计 | PASS：初始 `PASS_UI_AUDIT` + 滚动后 `PASS_UI_AUDIT`；裁剪交互从 1 降为 0 | 同目录 `landscape-normal*` |
| 设置恢复 | 前后 JSON 精确比对 | PASS：`Restored=true`；1080x2160、440dpi、1.0、自动旋转 1、用户旋转 0 | 同目录 `device-state-*.json` |
| 最终进程与日志 | 恢复后重启、PID、logcat | PASS：PID 7628；0 个 HaoChat FATAL/ANR；辅助功能 0、服务 null | 最终检查输出 |
| 工作区卫生 | `git diff --check` | PASS：无空白错误；仅既有 LF→CRLF 提示 | 当前工作区 |

## 部署、兼容与回滚

- 配置变化：无持久应用配置变化；模拟器设置恢复。
- 数据迁移：无。
- 兼容：工具仍可不带 `-AuditAccessibility` 保持原基础模式；审计模式需要 PowerShell 和 UIAutomator。
- 回滚：回退两个 Android 工具的本批集成以及文档即可；无应用或服务端数据需要回滚。
- 预期停机或影响：无。

## 已知风险与验收重点

- API 35 UIAutomator 偶发返回 null root；有限三次重试可恢复，但脚本仍会在连续失败时明确停止并保持证据。
- 横屏短高度需要滚动才能看到密码、登录按钮和 Keystore 提示；本批只自动审计了裁剪控件完整暴露后的尺寸和标签，不等价于全页面视觉评审。
- 当前矩阵只覆盖登录页，登录后消息、工作台、通讯录和“我的”的六配置矩阵仍可作为后续扩展；需要测试账号与无业务写入导航策略。
- API 26–33 仍没有运行资源，不能用 API 35 六配置结果替代版本兼容矩阵。
