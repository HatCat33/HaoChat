# HC-DAY-20261210-ANDROID-ATTENDANCE-CALENDAR-UX247-UX258 开发交接单

## 交付标识

- 需求名称：Android 考勤月历与悬浮业务操作
- 需求版本：v1.0（UX247–UX258）
- Git 分支：`master`
- Commit/hash：`b8ecb20284bd08456c803a5fe91bdd749287bbb0`（工作区增量，未提交、未推送）
- 交接时间：2026-12-10 03:00（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：页面标题明确为“考勤日历”；月份、月度摘要、前后月和回到本月并入月历卡。
- 已实现：当前月禁止进入未来月份；历史月可继续向下一月并返回本月。
- 已实现：无月度汇总时明确“服务端未返回不等于异常”。
- 已实现：请假、补卡/申诉、打卡三项真实动作改为悬浮圆角底部操作区，打卡保持主操作。
- 明确未实现：出差、公出、加班、人脸考勤、后台定位和手机端考勤管理配置。
- 关键设计决定：只复刻参考图的信息层级，不复制未实现动作或第三方素材。
- 变更文件/模块：`AttendanceCenterScreen.kt`、`AttendancePresentationTest.kt` 及本批文档。

## 权限与数据

- 位置权限：未修改；仅用户主动进入既有外勤打卡提交流程时申请。
- 服务端授权、多租户、审批联动和审计：未修改。
- Web 管理配置和报表：保持原入口与权限。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 考勤定向测试 | Attendance/Accessibility/Adaptive 测试 | PASS | `F:\HaoChat-LocalData\logs\codex-20261210-mobile-iteration\ux247-ux258-targeted-tests.log` |
| Android 全量单元测试 | `:app:testDebugUnitTest :core-sync:test` | PASS | `...\ux247-ux258-full-tests.log` |
| Android Lint | `:app:lintDebug` | PASS；0 Error | `...\ux247-ux258-lint.log` |
| Manifest 安全 | `Test-HaoChatAndroidManifestSecurity.ps1` | PASS；18 权限行、33 组件行、0 违规 | `...\ux247-ux258-manifest.log`、`F:\HaoChat-LocalData\test-results\ux247-ux258-manifest` |
| 敏感信息/日志 | `Test-HaoChatAndroidSecretLogging.ps1` | PASS；0 finding | `...\ux247-ux258-secret.log` |
| 空白检查 | `git diff --check` | PASS；仅 LF/CRLF 提示 | `...\ux247-ux258-diff-check.log` |

## 部署、迁移与回滚

- 配置、API、数据库、权限和迁移：无变化。
- 回滚步骤：回退考勤页面、展示模型测试与本批文档。
- 发布：未生成安装包、未部署、未发布。

## 已知风险

- 尚未由 WorkBuddy 独立验收；需集中设备验证底部操作区与输入法/系统导航安全区。
- 不构成定位合规、生产候选或发布批准。
