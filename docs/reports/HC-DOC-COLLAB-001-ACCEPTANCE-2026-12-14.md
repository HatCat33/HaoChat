# HC-DOC-COLLAB-001 独立验收报告

## 结论摘要

- 最终结论：**FAIL**（存在可复现的功能与权限阻断缺陷；不构成生产发布批准）
- 需求名称与版本：企业文档中心与安全协作，HC-DOC-COLLAB-001（V41 增量迁移）
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（`master`）。交接单声明基线 `e023a3e`、未 commit/push，与实测一致。
- 验收时间：2026-12-14 00:22–01:05（Asia/Shanghai）
- 验收者：WorkBuddy 独立验收角色（`haochat-acceptance-reviewer`）
- 环境：
  - Windows 11 / Git Bash；系统 JDK 17，全部构建与运行使用项目自带 JDK 21 `F:/HaoChat/.tools/jdk21-extracted/jdk-21.0.13.1+2`（实测 `21.0.13.1`）。
  - Maven Wrapper（Spring Boot 4.2.0）+ Testcontainers PostgreSQL 17.7 / Redis 8.4.0；Gradle Wrapper 9.6.0。
  - 独立实时实例 `http://127.0.0.1:18116`，独立数据库 `haochat_docacc_20261214`（注入一次性 bootstrap token）；验收后实例已停止、库已删除。本机既有 5432/6379 compose 服务与 8080 均未触碰。
- 工作区状态：HEAD 无新提交；206 项已跟踪修改为跨批次历史未提交内容，验收前后未变化。356 个产品源文件 SHA-256 基线清单 `sha256sum -c` 验收前/后均 356/356 OK（聚合 `fef9f322…b79b797e5c4d77fa368cee40b`）。未修改任何产品代码、测试、需求、架构、迁移或交接单；仅新建本报告及 `target/acceptance-evidence/hc-doc-collab-001/` 证据。

## 资料与范围

- 需求文件：`C:/Users/m1839/OneDrive/桌面/ch/我的公司/即时通讯软件/HaoChat企业级需求规格说明书_最新版.xlsx`（只读核查，56,602 B）。抽取 DOC-001..DOC-007、SEC-008 及“批量操作/逐项鉴权”条目（工作簿字符串索引 242–259、415–433、616–619）。
- 验收条件：`docs/acceptance/HC-DOC-COLLAB-001.md`（18 条）。
- 开发交接单：`docs/handoffs/HC-DOC-COLLAB-001-development.md`（2026-12-13 23:52，为 `docs/handoffs/` 中时间戳最新且无对应报告者；同批次 `HC-RTC-MEDIA-002`、`HC-RTC-MEETING-001` 早数毫秒，按“最新”规则仅验收本单）。
- 架构/契约/文档：`docs/architecture/ADR-0007-ENTERPRISE_DOCUMENT_COLLABORATION.md`、`src/main/resources/static/openapi/haochat-v1.yaml`（20 条 `/documents` 路径）、`docs/DOCUMENT_COLLABORATION_CONFIGURATION_AND_ROLLBACK.md`、`STRUCTURE.md`。
- 事实来源处理：用户指令 > 规格工作簿 > 验收条件 > 架构决策 > 交接单；未从缺失明细自行推导业务规则。工作簿“批量下载、移动、删除、恢复和授权对每个对象独立校验”与 AC-10 一致，作为判定依据。
- 本次覆盖：AC-01～AC-18 的代码闭环核对；服务端全量 `verify`、聚焦测试、Android app/core-sync 单测与 Lint；V41 物理迁移与增量迁移；独立实时 API/DB 探针（权限反向、跨租户、授权上限/过期/撤权、冲突/不可变版本/恢复、批量部分成功、二步 purge、法务保全、外发 fail-closed、Office fail-closed、审计脱敏）；凭据/密钥与 diff 扫描。
- 本次未覆盖及原因：真实外部 Office 服务（ONLYOFFICE/Collabora）集成（AC-15 要求与代码闭环分离，交接单 `BLOCKED_EXTERNAL_OFFICE_INTEGRATION`）；新鲜 NVD/CVE 与许可证正式审计（需 NVD API Key，见 R-01）；APK 打包/真机 E2E（交接单非目标）；生产规模/TLS/备份恢复演练。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 环境/只读基线 | `git rev-parse HEAD`；`git status --porcelain`；356 文件 `sha256sum -c` | HEAD 不变；产品文件未改 | HEAD `e023a3e`；356/356 OK；206 项历史修改不变 | PASS | `baseline.sha256`、`baseline.sha256` 复验输出 |
| 聚焦服务端测试 | `./mvnw.cmd -B -Dtest=DocumentCollaborationFlowTest,SecureFileApiTest test`（JDK21） | 通过 | 7/7，0/0/0 | PASS | `focused-test-20261214.log` |
| 全量服务端 verify | `./mvnw.cmd -B verify`（JDK21，19m41s） | 通过 | 159 项，0 failures/errors/skips；BUILD SUCCESS | PASS | `full-verify-20261214.log`；surefire 43 报告聚合 159/0/0/0 |
| Android 门槛 | `:app:testDebugUnitTest :core-sync:test :app:lintDebug --rerun-tasks`（JDK21） | 通过 | app 250 + core-sync 11 项 0/0/0；Lint BUILD SUCCESSFUL（11m58s） | PASS | `android-gates-20261214.log`；test-results XML 聚合 |
| AC-16 V41 迁移 | 独立库冷启动（41 迁移全成功）；`ThreeRoundsIncrementalMigrationTest` V38→V41 | 空库与增量均通过 | 41 迁移全部 success；增量测试 1/1 PASS；9 张 `document_*` 表均含 `tenant_id` | PASS | `probe DB flyway_schema_history`；`full-verify-20261214.log` |
| AC-01 文档中心 6 视图 | 独立实例 `GET /api/v1/documents?view=RECENT\|MINE\|GROUP\|BUSINESS_SPACE\|FAVORITES\|TRASH` | 200 + 权限裁剪列表 | **RECENT/MINE/FAVORITES/TRASH/GROUP(带 scopeId)/BUSINESS_SPACE 全部 HTTP 500** | **FAIL** | `probe-results.json`、`probe2-results.json`、`runtime/server.log`；DEF-01 |
| AC-01 租户隔离/未认证 | 跨租户 center/content；无 token center | 404 / 401 | content 跨租户 404、无 token 401 正确；跨租户 center 因 DEF-01 为 500 | 部分 PASS | `probe-results.json` |
| AC-03 原生富文本/表格 | 创建、读取、坏表格 400、blocks>500 400 | 成功/拒绝 | 全部符合；无外部 Office 仍可创建/读取 | PASS | `probe-results.json` |
| AC-05 草稿/冲突/幂等 | draft PUT/GET、save v2、重复 key、stale baseVersion | 200/200/200/200/409 | 全部符合；版本 2 幂等命中、stale 409 | PASS | `probe-results.json` |
| AC-06 版本/恢复 | versions、version=1 内容、restore | 200/原文保留/新版本 3 | 全部符合 | PASS | `probe-results.json` |
| AC-12 授权上限/过期/撤权 | 成员越权授权、owner 授权含有效期、过期 DOWNLOAD 不生效、撤权 | 404/200/404/200+404 | 全部符合（修正探针 `delegated`/`saveSource` 输入后） | PASS | `probe-results.json`、`probe2-results.json` |
| AC-02 文件夹 | 创建个人文件夹、跨租户列表、无 scope 400 | 201/空/400 | 全部符合 | PASS | `probe-results.json` |
| AC-02 批量 MOVE 目标校验 | 将文档批量移动到不存在/跨租户文件夹 ID | 400/403/404 明确拒绝 | **HTTP 500（未捕获 FK 违规）**；`applyBatchItem` 无 `requireFolder()` 校验 | **FAIL** | `probe-results.json`、`probe2-results.json`、`runtime/server.log`；DEF-02 |
| AC-10 批量部分成功 | 成员对有/无 DELETE 权限的两文件 SOFT_DELETE | items=[true,false] | 符合；一项越权不扩大其他项 | PASS | `probe-results.json` |
| AC-10 批量下载/授权 | `operation=DOWNLOAD`、`operation=GRANT` | 逐项鉴权并返回结果 | 两项均返回 `DOCUMENT_ITEM_DENIED / DOCUMENT_BATCH_OPERATION_INVALID`；仅 SOFT_DELETE/RESTORE/MOVE 实现 | **FAIL** | `probe-results.json`；DEF-03 |
| AC-08 open-with 限制 | 允许时签票据；classify 后受限 | 200/403 且无原始地址 | 全部符合 | PASS | `probe-results.json` |
| AC-09 法务保全/二步清除 | hold 阻断 preview、错误词 400、错误 token 403、正确 204 | 符合 | 全部符合 | PASS | `probe-results.json` |
| AC-13 分类/外发/审计 | classify、外发默认 403、成员审计 403、管理员审计无正文 | 符合 | 全部符合；DB 审计 metadata 仅元数据 | PASS | `probe-results.json`；DB `audit_events` 样本 |
| AC-15 Office fail-closed | 创建 EXTERNAL_OFFICE、原生文档 office-session | 503/400 | 全部符合 | PASS | `probe-results.json` |
| AC-14 Android UI | 静态核对 `DocumentCenterScreen.kt`、`HaoChatApi.kt`、`MainViewModel.kt` | 文件夹/模板/新建/编辑/草稿/冲突/版本入口 | 新建/编辑/草稿/冲突/版本具备；**无文件夹/模板创建入口、无 SEARCH 视图** | 部分 FAIL | 静态源码；DEF-04 |
| 契约/文档一致性 | OpenAPI 20 条 `/documents` 路径、ADR-0007、配置回滚指南 | 齐全一致 | 齐全；旧 `/files` API 保留 | PASS | `haochat-v1.yaml`；ADR-0007 |
| 密钥/diff 扫描 | 凭据模式扫描；`git diff --check` | 无明文密钥；diff 干净 | 仅配置占位符；diff-check 退出 0（仅 LF/CRLF 警告） | PASS | 扫描输出 |
| 工具输入修正（非产品缺陷） | 首次探针遗漏 `delegated`/`saveSource` 字段致 400；`core-sync:testDebugUnitTest` 任务名不存在 | N/A | 补字段与改用 `:core-sync:test` 后重跑通过 | 不适用 | `probe-run.log`、`probe2-run.log`、`android-gates-20261214.log` |

## 企业级专项

- 权限反向测试：独立探针覆盖未认证 401、跨租户 content/文件夹 404/空、成员越权授权 404、成员无 MANAGE_PERMISSIONS 不能授予未持有权限 403、过期授权不生效 404、撤权即时生效 404、open-with 策略拦截 403、外发默认关闭 403、成员审计 403。核心反向控制有效；但文档中心与批量 MOVE 的缺陷见 DEF-01/02。
- 多租户隔离：两个隔离租户 A/B；DB 层 `file_permissions` 与 `stored_files` 跨租户关联行 0；9 张文档表均带 `tenant_id`；跨租户内容读取统一 404。跨租户 center 受 DEF-01 影响返回 500（非数据泄露）。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：AC-03/05/06/07/08/09/13 探针通过；外发仅生成授权记录（`NOT_DELIVERED`），无隐式投递；审计不含正文/令牌。
- 消息幂等、重复、乱序、断网和离线补偿：本批未改动消息域；文档保存幂等键、版本冲突 409、不可变历史与恢复新版本均验证通过。
- 数据迁移与回滚：空库 V1→V41（41 迁移）与 V38→V41 增量均通过；默认 `external_office_enabled=false`、`adapter=disabled`、`retention_days` 约束存在；回滚指南要求先关外发/Office、保留 V41 数据、禁止改写 Flyway 历史。
- 日志、敏感数据与密钥：审计 metadata 仅 kind/spaceType/version/source/subjectType/permissionCount/shareId；DB 抽检无正文、无 confirmationToken 明文；仓库无 Office callback secret 明文（仅环境变量占位）。
- 依赖安全与许可证：本批未新增第三方依赖；`Invoke-DependencyAudit.ps1` 需 NVD API Key，本次无凭据，沿用外部阻塞 R-01。
- Agent 工具授权、人工审批、失败兜底和审计：本批不包含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-01 | 阻断 | 文档中心所有视图 HTTP 500（SQL 非法） | 1. 用任一有效 token 调 `GET /api/v1/documents?view=RECENT`（或 MINE/FAVORITES/TRASH，GROUP/BUSINESS_SPACE 附 scopeId）；2. 返回 `500 {"code":"INTERNAL_ERROR"}`；3. 服务端日志：`BadSqlGrammarException ... for SELECT DISTINCT, ORDER BY expressions must appear in select list`，语句为 `SELECT DISTINCT f.* ... ORDER BY COALESCE(f.deleted_at,f.created_at) DESC` | AC-01 完全不可用；Android 文档中心首屏与全部 Tab 无法加载；`DocumentCollaborationFlowTest` 未调用 `center()` 故全量测试仍绿 | `probe-results.json`、`probe2-results.json`、`runtime/server.log`、`JdbcDocumentCollaborationService.java:40` | 将排序表达式加入 DISTINCT 选择列，或改用 `GROUP BY f.id`/窗口函数/去掉 `DISTINCT`（用 `EXISTS` 去重）；补充覆盖所有 6 视图的集成测试 |
| DEF-02 | 阻断 | 批量 MOVE 未校验目标文件夹，越权/无效 ID 触发 500 | 1. owner 创建文档；2. `POST /api/v1/documents/batch` body `{"operation":"MOVE","fileIds":[docId],"targetId":"00000000-0000-0000-0000-000000000000","confirmation":""}`；3. 返回 500；4. 将 targetId 换为另一租户真实文件夹 ID，同样 500（FK 违规未捕获） | 违反 AC-02“创建、移动和恢复均校验目标写入权限、租户和策略，不允许任意 ID 越权访问”；错误码不当且暴露内部异常路径 | `probe-results.json`、`probe2-results.json`、`runtime/server.log`、`JdbcDocumentCollaborationService.java:66` | `applyBatchItem` 的 MOVE 分支调用 `requireFolder(actor,targetId,type,spaceId)` 校验目标租户/空间/状态与写入权限，越权返回 403/404；捕获 `DataIntegrityViolationException` 返回 400 |
| DEF-03 | 严重 | 批量下载/授权操作未实现，AC-10 未完整满足 | 1. `POST /api/v1/documents/batch` body `{"operation":"DOWNLOAD","fileIds":[id]}` → 每项 `DOCUMENT_ITEM_DENIED / DOCUMENT_BATCH_OPERATION_INVALID`；2. `operation=GRANT` 同样 | 工作簿与 AC-10 明确要求批量下载/移动/删除/恢复/授权逐项鉴权；当前仅 SOFT_DELETE/RESTORE/MOVE | `probe-results.json`；`JdbcDocumentCollaborationService.java:66` | 实现 DOWNLOAD（逐项 DOWNLOAD 权限+短时票据）与 GRANT（逐项授权上限校验）批次操作，或在工作簿/验收条件中正式收窄范围后重验 |
| DEF-04 | 严重 | Android 文档中心缺文件夹/模板入口与搜索视图（AC-14 部分未覆盖） | 1. 静态检索 `clients/android`，无 `/api/v1/documents/folders`、`/templates` 调用；2. `DocumentCenterView` 仅 6 个枚举、无 SEARCH | 交接单第 13 行声称“folder/template creation…search”，AC-14 要求文件夹/模板入口；Android 侧无法使用服务端已实现的文件夹/模板能力 | `DocumentCenterScreen.kt:21,96-99`、`HaoChatApi.kt:168-200`、`MainViewModel.kt:2346-2474` | 补充 Android 文件夹/模板 API 与 UI 入口，或将 AC-14/交接单范围正式收窄并重验 |
| R-01 | 一般（外部阻塞） | 新鲜 NVD/CVE 与许可证审计不可用 | 无 NVD API Key；`Invoke-DependencyAudit.ps1` 无法完成 | 无法对本批依赖作正式安全结论 | 交接单风险段；工具脚本 | 在具备 NVD 凭据环境重跑或由安全负责人出具离线审计 |
| R-02 | 一般（外部 BLOCKED，AC-15 要求分离记录） | 外部 Office 高保真集成未验证 | 无 ONLYOFFICE/Collabora 服务、TLS、回调密钥 | 不得宣称高保真在线编辑可用；原生格式闭环不受影响 | 交接单 `BLOCKED_EXTERNAL_OFFICE_INTEGRATION`；配置指南 | 选定供应商并审计许可证/CVE/TLS 后单独验收 |
| OBS-01 | 一般（观察） | 工作簿同步受限 | 需求目录只读，外部计划副本未同步 | 不影响本次判定（已直接核对工作簿最新版与验收条件） | 交接单 `BLOCKED_EXTERNAL_PLAN_SYNC_PERMISSION` | 在可写环境同步双份计划 |

## 发布建议

- 是否允许进入下一阶段：**否**。存在 DEF-01、DEF-02 两个可复现的阻断级缺陷（文档中心整体 500、批量 MOVE 越权/无效目标 500），按 `CODEBUDDY.md` 结论规则判 FAIL。
- 必须修复项：DEF-01（center SQL）、DEF-02（批量 MOVE 目标校验与异常映射）；DEF-03（批量下载/授权）与 DEF-04（Android 文件夹/模板入口）需修复或正式收窄验收范围。
- 可接受风险及批准人：R-01、R-02 需在部署/生产候选评审时由安全/变更负责人确认；本批不构成生产发布批准。
- 重验范围：修复后新建重验报告，覆盖 AC-01 全部 6 视图、AC-02 批量 MOVE 越权/无效/跨租户、AC-10 下载/授权批次、AC-14 Android 入口；保留本报告不覆盖历史证据。
