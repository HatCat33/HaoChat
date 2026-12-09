# HC-DAY-20261209-ANDROID-UI-AUDIT-UX103-UX108 开发交接单

## 交付标识

- 需求名称：Android UIAutomator 基础无障碍审计工具与 API 35 基线
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：工具、正反向验证、文档与运行证据完成；未提交、未推送、未发布

## 实现范围

- UX103：新增 `Test-HaoChatUiAccessibility.ps1`。实时采集只允许 `emulator-*`，且要求当前焦点应用为 `com.haochat.mobile`；离线模式只读取显式提供的 XML。
- UX104：解析 UIAutomator `bounds`，使用模拟器物理/覆盖 density 换算 dp；所有启用且可点击或可长按的节点必须同时达到 48dp 宽高。
- UX105：`EditText` 必须在自身语义子树拥有文字或描述；带“密码”标签的输入必须 `password=true`，密码节点不得暴露非空 `text`。
- UX106：支持 `-RequiredText` 清单，任一关键文案缺失即失败。
- UX107：输出 `summary.json`、`nodes.csv`、`issues.csv`；PASS 退出 0，FAIL 退出 1。
- UX108：在 Pixel 3 API 35 最新 Debug 登录页执行首份基线审计，并用故意缺失文本复验失败路径。
- 本批未修改 Android 应用业务代码、服务端、权限或数据。

## 权限与数据

- 实时模式拒绝个人真机序列；未访问其他应用、相册、短信、通讯录、下载或个人文件。
- 工具读取当前前台 HaoChat 的 UIAutomator 层级和 density，不注入点击、不输入文本、不登录。
- 证据不包含账号、密码、令牌或业务数据；登录页处于空输入状态。
- 无服务端授权、审计或多租户逻辑变化。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| PowerShell 语法 | Parser 解析新脚本 | PASS：0 错误 | 当前工作区 |
| API 35 登录页审计 | 模拟器实时采集 + 6 项必需文本 | `PASS_UI_AUDIT`：25 节点、4 交互节点、0 问题；density 440 | `target/android-ui-audit/20261209-093933/` |
| 最小触控目标 | 节点 CSV 与自动规则 | PASS：所有启用交互节点至少 48dp | 同目录 `nodes.csv`、`issues.csv` |
| 输入/密码语义 | 自动规则 | PASS：三个输入有标签；密码节点标记正确且无文本泄露 | 同目录 |
| 失败路径 | 离线 XML + 故意不存在的必需文本 | PASS：输出 `FAIL_UI_AUDIT`、1 个问题、退出码 1 | `target/android-ui-audit/self-test/missing-required-evidence/` |
| 工作区卫生 | `git diff --check` | PASS：无空白错误 | 当前工作区 |

## 部署、兼容与回滚

- 配置变化：无。
- 数据迁移：无。
- 兼容：脚本依赖 PowerShell、ADB/UIAutomator XML；离线模式不依赖连接设备。
- 回滚：删除脚本、验收单、交接和运行指南段落即可；不影响应用与数据。
- 预期停机或影响：无。

## 已知风险与验收重点

- UIAutomator 不能验证颜色对比、屏幕阅读器实际发音、手势顺序或视觉层级；这些仍需 TalkBack/人工验收。
- 部分 Compose 语义可能把父子节点同时标记为交互节点；工具按实际暴露的启用交互边界检查，验收方应复核问题 CSV，不应仅看问题数量。
- 密码非空场景未输入真实或测试密码；当前规则已具备检测 UIAutomator `text` 泄露的失败能力，后续如需验证应使用纯虚构值且立即清理应用数据。
- 建议验收方用一个人为缩小的离线 fixture 复核 `TOUCH_TARGET_TOO_SMALL`，并确认非模拟器实时模式被拒绝。
