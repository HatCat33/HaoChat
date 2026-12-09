# HC-DAY-20261209-ANDROID-LOCATION-COMPAT-UX133-UX138 开发交接单

## 交付标识

- 需求名称：Android 外勤一次性定位 API 26–35 兼容边界
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、自测、Lint 与 API 35 冷启动证据完成；未提交、未推送、未发布

## 实现范围

- UX133：新增可单测的 `LocationRequestStrategy`，API 26–29 使用 legacy single update，API 30+ 使用 current location。
- UX134：API 30+ 继续使用 `CancellationSignal` 与主执行器；协程取消时同步取消系统定位请求。
- UX135：API 26–29 的 `requestSingleUpdate` 仅存在于最小兼容适配函数；弃用抑制限定到该函数并说明最低版本兼容原因。
- UX136：请求前再次检查 fine/coarse 权限；无可用 provider、权限异常或协程取消时安全返回，所有恢复操作均先检查 continuation 是否仍 active。
- UX137：定位触发路径保持不变，只能在用户选择外勤、确认一次性定位用途并明确点击“获取当前位置”后发生；未修改 Manifest 权限或服务端提交字段。
- UX138：补充 API 26、29、30、35 策略测试，完成全量单元测试、Lint、Lint 基线与 API 35 冷启动核对。
- 变更范围：`AttendanceClockDialog.kt`、`AttendancePresentationTest.kt`、验收单、兼容说明和本交接。
- 明确未实现：未实际请求位置、未打卡、未产生服务端写入；未下载新系统镜像，未升级 compileSdk、targetSdk 或依赖。

## 首次 Lint 失败与修复

- 首次 Lint 正确报告 3 个 Error：1 个 `MissingPermission` 和 2 个 `NewApi`。
- 根因是平台定位调用虽受运行分支保护，但兼容适配函数尚未向 Lint 显式声明 API 与权限前置条件。
- 修复方式：在发起请求前再次执行 fine/coarse 运行时权限检查；API 30+ 适配器增加 `@RequiresApi(30)`；两个平台适配器增加 `@RequiresPermission`；调用点保留显式 SDK 分支。
- 未修改 Lint severity、未新增全局 suppress、未删除测试。最终 Lint 为 0 Error / 7 个已审核版本与工具链 Warning，基线通过。

## 权限与数据

- 只涉及 Android 客户端现有粗略/精确位置权限的调用边界，不新增权限。
- 定位仍为用户明确触发的一次性请求，不在冷启动、登录、主页、后台同步、Wi-Fi 打卡或进入考勤页时触发。
- 无角色、租户、数据库、服务端接口、审计事件或业务数据变化。
- API 35 证据仅验证未授权冷启动安全性；没有读取位置、账号、令牌或个人数据。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android app 单元测试 | `testDebugUnitTest` | PASS：174 项，0 失败、0 错误 | `clients/android/app/build/test-results/testDebugUnitTest/` |
| core-sync 单元测试 | `:core-sync:test` | PASS：11 项，0 失败、0 错误 | `clients/android/core-sync/build/test-results/test/` |
| 集中自动化 | app + core-sync | PASS：共 185 项 | 上述测试结果目录 |
| Android Lint | `lintDebug` | PASS：0 Error / 7 Warning | `clients/android/app/build/reports/lint-results-debug.xml` |
| Lint 审核基线 | `Test-HaoChatAndroidLintBaseline.ps1` | `PASS_LINT_BASELINE`，0 violation | `target/android-lint-baseline/20261209-104614/` |
| 编译兼容 | Debug 构建 | PASS：不再输出未限定的 `requestSingleUpdate` deprecated warning | 本地 Gradle 输出 |
| API 35 冷启动 | Pixel 3 API 35、最新 Debug APK | PASS：HaoChat 前台、登录页存在、进程存活、无 FATAL/ANR | `target/android-device/ux133-ux138-api35/verified-summary.json` |
| 定位权限静默性 | API 35 权限与 UI 层级核对 | PASS：fine/coarse 均 `granted=false`，无定位授权弹窗文字 | `target/android-device/ux133-ux138-api35/verified-summary.json` |
| Debug 产物 | SHA-256 | `584AF9E899C9422C8A9ED6D8B8B49252DC95494A0817322D5D922BF2E4276DA2` | `clients/android/app/build/outputs/apk/debug/app-debug.apk` |

## 部署、兼容与回滚

- 配置变化：无。
- 数据迁移：无。
- 向后兼容：API 26–29 保留受限 legacy single-update；API 30+ 使用 current-location；两条路径保持相同的超时、取消、权限和不伪造位置语义。
- 回滚：回退定位策略、两个平台适配函数、策略测试和对应文档即可；无服务端或位置数据需要回滚。
- 预期停机或影响：无。

## 已知风险与验收重点

- API 26–29 当前只有策略自动化和构建/Lint 证据，仍缺完整 AVD 或真机运行证据；不得用 API 35 结果代替。
- API 35 本轮只验证未授权冷启动不会自动请求定位；未实际触发位置请求、未验证 GPS provider 返回，也未执行打卡。
- 验收方应重点核对：API 26–29 取消时移除 listener、API 30+ 取消时触发 `CancellationSignal`、拒绝/超时不提交伪造位置，以及定位只在明确外勤操作后触发。
- 不允许生产发布；正式验收结论由 WorkBuddy 独立维护。
