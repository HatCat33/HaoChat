# HC-NIGHT-20261217-18-PRODUCT 独立验收报告

## 结论摘要

- 最终结论：**PASS**（仅本批可执行验收范围，不构成生产发布批准；不宣称视觉像素通过、真实跨网媒体接通、生产 KMS/规模演练或公网 E2E）
- 需求名称与版本：移动消息定位、文档协作与移动办公可靠性；2026-12-17 23:13 起、12-18 03:45 冻结功能的工作树增量（分支 `master`）
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（与交接单起点一致）。HEAD 未变；工作区有 318 项未提交变更（本批 + 既有未提交成果），暂存 0。HEAD 非本批快照，以 `touched-paths.csv` 冻结路径+哈希定义交付边界。
- 验收时间：2026-12-18 08:32–09:09（北京时间）
- 验收者：WorkBuddy（独立验收者，只读；唯一写入为本报告）
- 环境：Windows；系统 JDK 17.0.10；验收 JDK 21.0.13.1（`F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2`）；Docker Desktop 26.1.4（验收方启动，PostgreSQL 17.7-alpine / redis 镜像可用）；Android SDK `E:\download\Programming\Android_Sdk`；证据根 `F:\HaoChat-LocalData\iterations\2026-12-17-18-product`

## 资料与范围

- 需求文件：`docs/acceptance/HC-NIGHT-20261217-18-PRODUCT.md`（另依赖前批 `docs/acceptance/HC-CORE-QUALITY-002.md`；需求规格工作簿本轮未在工作区定位，批次 ID 以验收条件+交接单+已生效 ADR 定义，同既往 R-22 口径，不判 BLOCKED）
- 验收条件：上述 5 个独立验收条件 + HC-ANDROID-AUTH-UX-003 / HC-ANDROID-TIME-001 / HC-ANDROID-EVIDENCE-001 + 聊天页/原生文档/移动办公细化检查
- 开发交接单：`docs/handoffs/HC-NIGHT-20261217-18-PRODUCT-development.md`（12-18 04:15 合并复核，覆盖 HC-IM-RELIABILITY-003、HC-ANDROID-CHAT-UX-005、HC-DOC-COLLAB-003、HC-OA-PRODUCT-003、HC-ANDROID-AUTH-UX-003、HC-ANDROID-TIME-001、HC-ANDROID-MEDIA-PERM-001、HC-ANDROID-EVIDENCE-001）
- 本次覆盖：源码冻结完整性、全部服务端测试独立重跑、Android 单测/Lint 独立重跑、权限反向与跨租户、消息可靠性与定位窗口、文档草稿并发冲突、媒体权限清单正反向、证据工具回归、迁移/回滚、依赖安全与日志脱敏
- 本次未覆盖及原因：真机/模拟器视觉冒烟（无新 Debug 安装授权，AC 明确「无设备证据不声称视觉通过」）；Release DEX 二进制扫描（未打 Release 包，AC 允许分别给出源码+Debug 证据且工具须 BLOCKED/退出 2）；新鲜 NVD CVE 更新（无有效 API Key，外部依赖 BLOCKED）；生产 KMS、真实跨网音视频、公网 Webhook/RTC/Office E2E、生产规模备份恢复（均属交接单/AC 明示非目标）。前批 `HC-CORE-QUALITY-002`（12-17 22:40，无报告）非目录中最新交接单，按既定「最新且无报告者」口径未单独验收，其条件已由本批延续。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 交付边界完整性 | 逐行校验 `touched-paths.csv` 中 112 条路径 SHA-256（验收前后各一次） | 全部匹配、无缺失 | 112/112 匹配，MISMATCH=0，MISSING=0；HEAD 未变 | PASS | 本文执行记录；manifest `touched-paths.csv` |
| 服务端全套重跑 | `JAVA_HOME=<JDK21> ./mvnw.cmd -B -o -Dspring-boot.repackage.skip=true -Dsurefire.reportsDirectory=/tmp/accept-server-reports test`（验收方独立执行，报告外置避免污染仓库 target） | 196 项 0 失败/错误/跳过 | 196/196，0 失败、0 错误、0 跳过，52 套件，BUILD SUCCESS（22m16s） | PASS | `/tmp/accept-server-tests.log`；`/tmp/accept-server-reports/*.xml`（52 个，聚合 196/0/0/0） |
| Android 单测重跑 | `JAVA_HOME=<JDK21> ./gradlew.bat :core-sync:test :app:testDebugUnitTest --offline --no-daemon ...` | app 348 + core-sync 14，0 失败/错误/跳过 | app 348、core-sync 14，均 0 失败/错误/跳过；BUILD SUCCESS（7m34s） | PASS | `/tmp/accept-android-tests.log`；`clients/android/*/build/test-results/**/*.xml` |
| Android Lint 重跑 | `./gradlew.bat :app:lintDebug --offline --no-daemon ...` | 0 错误 | 0 errors、10 warnings；BUILD SUCCESS（7m13s） | PASS | `/tmp/accept-android-lint.log`；`lint-results-debug.txt` / `.sarif` |
| 消息定位窗口/读标（AC-02） | 审阅 `DirectMessagingApiTest` 万条记录用例并随全套重跑 | 61 条、anchor 居中(索引30)、含留存空洞、读标不推进 | 断言 `$.length()=61`、`$[30].id=anchor`、`$[0].sequence=9870`；`last_read_sequence` 仍为 0 | PASS | `src/test/java/com/haochat/messaging/DirectMessagingApiTest.java:378-398`；最终报告 |
| 文档草稿并发/冲突（AC-04） | 审阅 `JdbcDocumentCollaborationService` + `DocumentCollaborationFlowTest`/`DraftReconciliationTest` 并随全套重跑 | 行锁串行、expectedDraftKey 409、幂等键隔离、失权退出 | `verifyDraft` 空串=确认无草稿/non-null 不符抛 409；`lockedDocument` SELECT FOR UPDATE；`command()` advisory lock + 错用抛冲突；测试 14 项通过 | PASS | 源码 `JdbcDocumentCollaborationService.java:124-225,284-300`；`suites-final-server.csv` |
| 通知可见性与跨租户（AC-02） | 审阅 `JdbcGroupNotificationLinks`/`NotificationService` + `NotificationPreferenceApiTest` | 非成员/撤回/编辑/禁预览不下发正文或 groupId；跨租户 404 | SQL 强制 tenant+成员 JOIN + `preview_allowed`；`withCurrentLink` 无 link 时置正文=null；测试 `$[0].bodyPreview` 关闭时不存在 | PASS | 源码 `JdbcGroupNotificationLinks.java:21-40`、`NotificationService.java:46-84`；`NotificationPreferenceApiTest.java:74-94` |
| 媒体权限正反向（AC-01） | 审阅 Manifest + 运行/复核 `Test-HaoChatMediaManifestRegression.ps1` 证据 | 5 项既有权限按项审核、无新增、相机可选、蓝牙限 API≤30；越界变体失败 | `BLUETOOTH maxSdkVersion=30`、`camera required=false`；`PASS_MANIFEST_SECURITY` 0 violation；cases.log 8/8 PASS（含 bluetooth-uncapped/bluetooth-31/camera-required/duplicate/missing/unapproved 反向） | PASS | `AndroidManifest.xml:10,15`；`manifest/permissions.csv`、`manifest.log`、`cases.log` |
| 时间显示（AC-TIME-001） | 审阅 `EventTime.kt` + `EventTimeTest`（随全套重跑） | UTC 字符串截日期问题修复；绝对时间按设备时区；业务日不变；审计显示偏移 | `length==10` 走 LocalDate，其余 `atZone(zone)`；AUDIT 模式含 `xxx` 偏移；不可解析返回「时间不可用」 | PASS | `EventTime.kt:11-33`；`EventTimeTest.kt` |
| 登录方式随企业（AC-AUTH-UX-003） | 审阅 `LoginChoices.kt` + `LoginChoicesTest` | 仅启用方式可提交；未查询保留密码；租户隔离 | `forTenant` 按 tenantCode 匹配，`methodsFor` 仅纳入 enabled，无策略回退 PASSWORD | PASS | `LoginChoices.kt:9-20`；`LoginChoicesTest.kt` |
| 企业管理分区（AC-05） | 审阅 `EnterpriseSections.kt` + `EnterpriseSectionsTest` | 概览先授权、最多 4 并发、网络/5xx 只清受影响区、401/403/404 不降级 | `Semaphore(4)`；IOException/5xx→null（丢分区）；非 5xx 抛出；测试含 401/403/404 循环与 maximum=4 | PASS | `EnterpriseSections.kt:30-49`；`EnterpriseSectionsTest.kt:20,28-52` |
| 交付编号/结论索引工具 | 运行 `Test-HaoChatDeliveryIdsRegression.ps1`、`Test-HaoChatAndroidAcceptancePack.ps1` | 8 索引+8 结论边界通过；索引仅收正式报告、识别非 UX 批次 | 8+8 PASS；`PASS_ACCEPTANCE_PACK`，pendingIndependentAcceptance=`HC-NIGHT-20261217-18-PRODUCT`，violation=0 | PASS | 本次 PowerShell 执行输出；`index-boundary.log`、`final-index/summary.json` |
| 证据落盘/外置路径 | 复核 `review-paths.log`、`surefire-before/after.csv`、`coverage-counts.csv` | 外置参数生效、仓库 target 清单不变、覆盖率实数 | `PASS review evidence configuration`；前后 CSV 一致；LINE 80.99%(6429/7938)、BRANCH 57.85%(2354/4069) | PASS | `review-paths.log`；`surefire-before/after.csv`；`coverage-counts.csv`、`final-coverage/` |
| 迁移/回滚 | 核对迁移文件与 `DatabaseMigrationTest`（随全套重跑）+ 交接单回滚节 | V1–V43 不变、本批无结构变更 | 迁移目录 43 个、最新 V43，本批 touched-paths 无迁移文件；全套迁移测试通过 | PASS | `git status src/main/resources/db/migration/`（本批无改动）；全套报告 |
| 依赖安全与许可证 | 复核 `offline-audit-summary.json` / `dependency-check-report.json` | 缓存扫描无标记，新鲜 NVD 如实标 BLOCKED | 61 依赖、0 标记、0 findings、`freshUpdate=false`；未改依赖版本；新鲜 NVD 外部 BLOCKED | PASS（新鲜 NVD 除外） | `offline-audit-summary.json`；`offline-audit-report/dependency-check-report.json`；`audit-offline.cmd` |
| Android 静态总闸门 | 复核 `final-quality/stages.csv` | 语法/Lint/清单/存储/资料通过；缺 Release DEX 时 SecretLogging BLOCKED、退出 2 | 5 PASS / 0 FAIL / 1 BLOCKED（SecretLogging，97 文件 0 发现、debug 端点匹配、缺 release classes.dex），退出 2，符合 AC 预期 | PASS（工具行为符合 AC） | `final-quality/stages.csv`；`secret-logging/summary.json` |
| 只读边界保持 | 验收前后比对 HEAD、暂存、112 源文件哈希、39 份历史报告哈希 | 均未变化 | HEAD 未变、暂存 0、源文件 0 不符、历史报告哈希 diff 为空 | PASS | 本文执行记录 |

## 企业级专项

- 权限反向测试：服务端 401/403/404/409 语义随 MessageCollaborationApiTest、GroupApiTest、DocumentCollaborationFlowTest 重跑通过；管理/文档写操作沿用服务端身份、可信设备、确认词与幂等约束；客户端 `EnterpriseSections` 对 401/403/404 不降级展示快照、网络与 5xx 只清受影响分区（源码 + 单测）。文件查看/预览/下载/改名/编辑/创建版本/转发/外发/删除/恢复逐项服务端裁决，`content()` 版本读取另需 VERSION_READ，恢复另需 VERSION_RESTORE+CREATE_VERSION+VERSION_READ。
- 多租户隔离：`JdbcDocumentCollaborationService` 全文 SQL 带 `tenant_id`；`JdbcGroupNotificationLinks.visibleLinks` 以 tenant+成员 JOIN 限定；`DirectMessagingApiTest` 外部租户访问返回 404；通知预览按租户策略下发。未发现跨租户读取路径。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：见上；`openWith`/`authorizeExternalShare` 受企业策略、确认词、有效期与 EXTERNAL_SHARE 权限约束；`purge` 二步令牌+预期版本校验；草稿按租户/用户/文件分区并限 350000 字符、24h。
- 消息幂等、重复、乱序、断网和离线补偿：`TimelineRevisions` 版本失效使在途分页与旧快照即时作废；`HistoryController` 以 ticket+账号身份拒收迟到回包，401 走失效、403/404/网络分别提示；撤回消息 `redactedIfRecalled()` 清空正文/附件/@/引用；迟到账号/会话/检索事件由 revisions 隔离（MessageHistoryTest/TimelinePolicyTest/NotificationRoutingTest 通过）。
- 数据迁移与回滚：无数据库结构变化（V1–V43 原样，本批无迁移文件，`DatabaseMigrationTest` 通过）；回滚以 `touched-paths.csv` 路径为单位逆向撤销，客户端可先退、后台保留权限/并发/幂等防护，正式版本/消息/审计不随代码回退删除。未演练生产规模备份恢复（非目标）。
- 日志、敏感数据与密钥：本次服务端日志无 password/token/secret 明文命中；审核脚本不自动转储含凭据的堆、密钥不写入文档/日志；新鲜 NVD key 先前遭拒，未记录/传播 key 值。
- 依赖安全与许可证：缓存依赖审计 61 项 0 标记、未改依赖版本；新鲜 CVE 更新因无有效 NVD Key 外部 BLOCKED（交接单已如实标注，符合 AC-23 类非目标口径）；SBOM/许可证沿用前批证据，本批未引入新依赖。
- Agent 工具授权、人工审批、失败兜底和审计：本批无新增 Agent 工具契约；Debug 安装为一次性获批且已用完，超窗不再安装；审核/处置沿用服务端确认词与审计事件（`DOCUMENT_*`、`MOBILE_*_SUMMARY_VIEWED` 等），客户端不记录正文/令牌/媒体。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| 阻断级缺陷 | — | 无 | 本次独立重跑与反向检查未发现可复现的功能/安全/权限/数据完整性/迁移/回滚缺陷 | — | 执行记录全 PASS | — |
| R-视觉冒烟 | 一般（AC 允许非目标） | BLOCKED_EMULATOR_VISUAL_SMOKE | ATD 产生 12 张截图同一哈希且纯色，已隔离 `atd-invalid/`；需求目录无有效本批截图 | 不能声称像素/视觉通过；AC 明示「无设备证据不声称视觉通过」 | `image-check.csv`、`atd-invalid/`、`capture-status.log` | 需新 Debug 安装授权后用图形正常专用 AVD 补做，勿用旧图/纯色图替代 |
| R-Release DEX | 一般（AC 允许） | 缺 Release DEX，SecretLogging 闸门 BLOCKED/退出 2 | `final-quality/stages.csv` SecretLogging=BLOCKED，缺 `minifyReleaseWithR8/classes.dex` | 未做 Release 二进制敏感扫描；工具行为符合 AC（不得为此打 Release 包） | `secret-logging/summary.json`、`stages.csv` | 需要时在获批的正式构建流程补 Release DEX 扫描 |
| R-NVD | 一般（外部 BLOCKED） | 新鲜 NVD CVE 更新不可用 | 无有效 API Key；离线缓存 `freshUpdate=false` | 无法对新鲜漏洞库下结论；非本批引入 | `offline-audit-summary.json`；历史 R-28/R-38 | 配置 NVD 官网签发有效 Key 后单独重跑依赖审计，另建报告 |
| R-工作树 | 一般 | 工作区 318 项未提交变更 | `git status --porcelain | wc -l = 318`，暂存 0 | 未形成可回退的 Git 快照；沿用既有未提交交付状态 | 本文执行记录 | 交付前按 `touched-paths.csv` 固化提交点；不要 HEAD 强制覆盖 |
| R-工作簿 | 一般 | 需求规格工作簿本轮未在工作区定位 | 批次 ID 仅见验收条件/交接单 | 范围由验收条件+ADR+交接单定义（同 R-22/R-41），不判 BLOCKED | `docs/acceptance/HC-NIGHT-20261217-18-PRODUCT.md` | 如要求逐条回溯工作簿，提供路径后补核 |
| R-非目标 | 一般 | 真实媒体/公网 E2E、生产 KMS/规模恢复未覆盖 | DisabledRtcMediaEngine 未替换；无 TURN/TLS/SFU、外部 Office 回调、公网 Webhook、20GiB/50GiB 演练 | 不构成生产发布批准 | 交接单「已知风险与下一步」 | 按项目计划在生产准备阶段专项验证 |

## 发布建议

- 是否允许进入下一阶段：是（仅限进入用户审核/后续非生产阶段；**不构成生产发布批准**）
- 必须修复项：无阻断级缺陷；生产发布前须补齐 R-视觉冒烟、R-Release DEX、R-NVD、真实媒体与生产规模演练等非目标项
- 可接受风险及批准人：R-视觉冒烟/R-Release DEX/R-NVD/R-工作簿/R-非目标 均为交接单与验收条件明示的非目标或外部依赖，验收方按 AC 记录为可接受风险；最终业务批准由用户审核环节决定
- 重验范围：若提供新 Debug 安装授权→补模拟器视觉冒烟；若提供有效 NVD Key→仅重跑依赖审计+许可证；若打 Release 包→补 SecretLogging 二进制扫描；任一情形另建重验报告，不覆盖本报告。前批 `HC-CORE-QUALITY-002` 若需单独结论，另建报告。
