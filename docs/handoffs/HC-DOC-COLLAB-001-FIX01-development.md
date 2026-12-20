# HC-DOC-COLLAB-001-FIX01 开发交接单

## 交付标识

- 需求名称：企业文档中心 WorkBuddy FAIL 修复
- 需求版本：`HC-DOC-COLLAB-001-FIX01`
- 原失败报告：`docs/reports/HC-DOC-COLLAB-001-ACCEPTANCE-2026-12-14.md`
- Git 分支：`master`
- Commit/hash：基线 HEAD `e023a3eab0e9688b927306e24fddadf660681324`；未 commit、push、publish、deploy 或 install
- 交接时间：2026-12-14 Asia/Shanghai
- 开发者：Codex

## 实现范围

- DEF-01：文档中心改用本租户、当前用户、有效 `VIEW_METADATA` 权限的 `EXISTS` 查询，消除 PostgreSQL `SELECT DISTINCT ... ORDER BY` 错误；RECENT、MINE、GROUP、BUSINESS_SPACE、FAVORITES、TRASH 与 SEARCH 共用权限裁剪，范围先授权，TRASH 独立处理已删除状态。
- DEF-02：批量 MOVE 在任何源文件变更前解析目标文件夹，校验租户、ACTIVE 状态、空间类型/ID、个人文件夹创建者或群/业务空间成员资格。缺少目标为 400，不存在/跨租户为 404，已识别但不可写为 403；单项独立事务同时更新文件夹与空间，约束竞争映射为稳定 400。
- DEF-03：批量 DOWNLOAD 逐文件校验下载权限和策略，返回五分钟、身份/租户/文件/动作/版本绑定的安全文件票据，不返回存储 URL，票据不写入批次结果表或审计 metadata。批量 GRANT 校验主体、租户、权限、有效期、授权上限和可再授权来源，保持逐项部分成功。
- DEF-04：Android 增加个人文件夹列表/创建、模板列表/管理员创建/使用、服务端 SEARCH、群/业务空间授权范围选择、加载/空/错误/权限反馈、无网络 Debug Preview 与可访问性描述。
- OpenAPI 增加中心参数、SEARCH、模板 POST、批量请求/结果、DOWNLOAD/GRANT 结构及 MOVE 400/403/404 语义；`STRUCTURE.md`、配置/回滚说明和仓库项目计划状态已更新。

明确未实现：未改变外部 Office 默认 disabled/fail-closed；未修改或新增迁移；未生成 APK/AAB、安装、发布、部署、commit 或 push；未修改原 FAIL 报告或 `docs/user-reviews/`。

关键变更位置：

- 服务端：`DocumentCollaborationService.java`、`DocumentCollaborationController.java`、`JdbcDocumentCollaborationService.java`
- 服务端回归：`DocumentCollaborationFlowTest.java`
- Android：`Models.kt`、`HaoChatApi.kt`、`MainViewModel.kt`、`DocumentCenterScreen.kt`、`HaoChatApp.kt`、Debug `CollaborationPreviews.kt`
- Android 回归：`DocumentCenterPresentationTest.kt`、`HaoChatApiContractTest.kt`
- 契约/文档：`haochat-v1.yaml`、`STRUCTURE.md`、`DOCUMENT_COLLABORATION_CONFIGURATION_AND_ROLLBACK.md`、`PROJECT_PLAN_M1.md`

## 权限与数据

- 普通成员仅看到服务端确认有权访问的文档、文件夹、模板和范围；模板创建仍要求企业管理员；所有对象按当前租户过滤。
- 中心视图要求有效 metadata 权限；GROUP/业务空间验证成员资格；MOVE 验证源文件 MOVE 和目标空间写入资格；DOWNLOAD 验证 DOWNLOAD 及下载策略；GRANT 验证 MANAGE_PERMISSIONS、主体可见性、授权上限和委托来源。
- 跨租户文档、文件夹、范围和授权主体返回不可见/拒绝，不通过数据库约束异常泄露存在性。
- MOVE/GRANT 等批量项目使用 `REQUIRES_NEW` 逐项事务；失败项目回滚且不影响其他项目。
- 下载票据、正文、存储地址和凭据不写日志、审计 metadata 或持久化批次结果。

## 验证记录

| 检查项 | 结果 | 证据位置 |
|---|---|---|
| 实际失败复现 | 复现 DEF-01 SQL 500 与 DEF-02 FK 500 | `reproduce-def01-center-sql.log`、`reproduce-def01-def02-docker.log` |
| 聚焦服务端 | PASS；12 tests，0 failures/errors/skips | `server-focused-final.log` |
| Android 聚焦 | PASS；compile、文档展示测试、完整 API 契约测试 | `android-focused-1.log` |
| Java 全量 | PASS；164 tests，0 failures/errors/skips；BUILD SUCCESS | `final-maven-verify.log` |
| Android 最终门槛 | PASS；app 254 tests、core-sync 11 tests；Lint 0 errors/13 warnings | `final-android-gates.log` |
| OpenAPI | PASS；96 paths、35 schemas | `openapi-parse-final.log` |
| 迁移/安全/产物 | PASS；V1-V41、凭据/禁用产物、`git diff --check` | `static-gates-preclean.log`、`static-gates-final.log` |

证据均位于 `F:\HaoChat-LocalData\iterations\2026-12-14-workbuddy-fix`。

## 部署、迁移与回滚

- 配置变化：无；外部 Office 保持 disabled/fail closed。
- 数据迁移：无；继续使用既有 V1-V41。
- 向后兼容：旧 `/files` 和现有文档接口不变；批量响应 `result` 为新增可选字段。
- 回滚：可回滚应用代码并保留 V41 数据，但会重新引入四项原缺陷，只允许紧急回退。

## 已知风险与验收重点

- 原 FAIL 在 WorkBuddy 产生同需求后续 PASS 前仍未关闭，后续新功能继续阻断。
- `BLOCKED_EXTERNAL_OFFICE_INTEGRATION`：仍需供应商版本、许可证/SBOM/CVE、TLS、回调验签、租户路由和监控。
- `BLOCKED_FRESH_NVD_UPDATE`：生产候选前仍需新鲜漏洞数据和正式依赖/许可证结论。
- `BLOCKED_EXTERNAL_PLAN_SYNC_PERMISSION`：仓库计划 SHA-256 `5D8C4E35CD8CCBE6087399C4BD1554A058B8C14C7217E17E4308914D1648A98A`，外部计划 `DCF7B5831403D12E276112395B136BF55150A00D48B3A17A6A65C74DB5467EC2`；未获新授权，未同步需求资料目录。

## 重验请求

请 WorkBuddy 使用 `HC-DOC-COLLAB-001-FIX01` 对原 FAIL 的 DEF-01 至 DEF-04 执行独立重新验收。只有新的同需求 PASS 才能关闭阻断。
