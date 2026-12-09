# HC-DAY-20261209-ANDROID-COMPAT-RUNNER-UX121-UX126 开发交接单

## 交付标识

- 需求名称：Android 兼容脚本 PASS/FAIL/BLOCKED 可信分流与 API 34 干净复验
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：脚本、三类退出路径、API 34 最新包干净复验和文档完成；未提交、未推送、未发布

## 实现范围

- UX121：兼容脚本新增 `Stage` 字段及 JSON/CSV/文本摘要，逐 API 记录 AVD、状态和详情。
- UX122：无 AVD、模拟器不可用或系统未完成启动为 `BLOCKED`；安装失败、API 错配、进程死亡、UI 持续为空、产品 FATAL/ANR、UI 审计失败为 `FAIL`。
- UX123：UIAutomator 最多重试三次，仍无非空 XML 才失败。
- UX124：新增 `-AuditAccessibility`，按实际 density 对已保存 UI 执行基础审计。
- UX125：退出码明确为 0=全 PASS、1=至少一个 FAIL、2=无 FAIL 但至少一个 BLOCKED。
- UX126：新增仅允许模拟器的显式 `-ClearAppData`，用于干净登录页证据；使用最新 Debug APK 在 API 34 ATD 完成复验。

## 权限与数据

- `-ClearAppData` 只允许 `emulator-*`，本轮清理的是 `HaoChat_API_34` 模拟器内 `com.haochat.mobile` 的测试数据。
- 未访问个人真机、其他应用或个人数据；API 35 模拟器保持在线且应用/辅助功能状态未受影响。
- 干净复验未输入凭据、未登录、未请求通知权限、未执行业务写操作。
- 无服务端接口、权限、数据库或审计变化。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| PowerShell 语法 | Parser 解析兼容脚本 | PASS：0 错误 | 当前工作区 |
| BLOCKED 分支 | API 26，无配置 AVD | PASS：`BLOCKED/AVD`，exit 2 | `target/android-compatibility/20261209-101254/` |
| FAIL 分支 | 用 `README.md` 作为 APK 输入 API 34 | PASS：`FAIL/PRODUCT`、安装失败、exit 1 | `target/android-compatibility/20261209-101641/` |
| API 34 既有状态 | 最新 APK + UI 审计 | PASS，但确认是旧登录会话主页；未冒充登录页 | `target/android-compatibility/20261209-101310/` |
| API 34 干净状态 | `-ClearAppData -AuditAccessibility` | PASS：安装/启动/PID/UI/日志/审计均通过，exit 0 | `target/android-compatibility/20261209-101857/` |
| 登录页必需文本 | 离线审计 6 项文本 | PASS：25 节点、4 交互节点、0 issue/observation | 同目录 `api-34-login-required/` |
| 产品异常 | logcat 扫描 | PASS：0 HaoChat FATAL/ANR | 同目录 `api-34-errors.txt` |
| 工作区卫生 | `git diff --check` | PASS：无空白错误 | 当前工作区 |

## 部署、兼容与回滚

- 配置变化：无应用配置变化。
- 数据迁移：无。
- 兼容：脚本参数仍支持 API 26–35 任意子集，只使用现有 AVD，不下载镜像。
- 回滚：回退兼容脚本及文档即可；API 34 模拟器登录测试数据已按显式选项清除，不可恢复但仅属于本机测试状态。
- 预期停机或影响：无服务端影响；脚本运行期间对应 AVD 会启动并在默认模式下结束后关闭。

## 已知风险与验收重点

- API 34 Google ATD 的 `screencap` 仍全黑，因此本批只证明安装、启动、UI 语义、触控目标与进程稳定，不声明视觉样式通过。
- API 34 UIAutomator 首次偶发 null root，第二次成功；重试过程保留在终端记录，连续三次失败会产品 FAIL。
- API 26–33（除 34）仍缺设备资源；无 AVD 只记 BLOCKED。
- `-ClearAppData` 会清除目标模拟器的 HaoChat 测试状态，必须显式传入；默认不清理。
- API 35 最新包的运行、UI 审计和六配置证据已在 UX97–UX120 交接中完成，本批未重复构建或扰动。
