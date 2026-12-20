# HC-NIGHT-20261218-19-PRODUCT 独立验收报告

## 结论摘要

- 最终结论：**PASS**（仅本批可执行验收范围；不构成生产发布批准，不宣称设备视觉通过、真实媒体接通、新鲜 CVE 审计或生产规模/KMS 演练）
- 需求名称与版本：移动群协作、文件与文档连续性及权限边界；2026-12-18 21:20 至 2026-12-19 05:00（北京时间）工作树增量，03:45 冻结新增功能，分支 `master`
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（交接单起点一致，HEAD 未变）。HEAD 非本批可复现快照；交付边界以 `final-snapshot/touched-paths.csv`（108 条路径：71 ADDED / 37 MODIFIED）+ `all-source-hashes.csv` 定义。工作区 365 项未提交变更（跨批次累积）、暂存 0。
- 验收时间：2026-12-19 09:31–10:15（北京时间）
- 验收者：WorkBuddy（独立验收者，只读；唯一项目内写入为本报告，其余证据落在 `target/acceptance-evidence/hc-night-1218-19/`）
- 环境：Windows；系统 JDK 17.0.10，验收 JDK 21.0.13.1（`F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2`，ArchUnit 日志确认 Detected Java version 21.0.13.1）；Maven Wrapper 3.6.2 offline；Gradle 9.6.0 offline / no-daemon；Docker Desktop 26.1.4（验收方启动，Testcontainers `postgres:17.7-alpine`）；Android SDK `E:\download\Programming\Android_Sdk`；证据根 `F:\HaoChat-LocalData\iterations\2026-12-18-19-product`

## 资料与范围

- 需求文件：`docs/acceptance/HC-NIGHT-20261218-19-PRODUCT.md`（含 20+ 接续验收条件、V44 结果可见规则、认证/文件/群协作/文档边界逐项条件）。需求规格工作簿未在工作区定位，同前批 R-22 口径：验收条件文件已记录其 SHA-256 `27D1E1DD…` 及需求摘录（`requirement-excerpts.csv`，GRP-006/007、DOC-004/006、下载/审计/权限、file.version.read/restore），范围由验收条件+交接单+已生效 ADR 定义，不判 BLOCKED。
- 验收条件：上述文件的全部条件；重点为交接单「验收重点」所列三账号+跨租户投票可见性、锁等待中撤权/改策略、有限期与不可委托来源、同账号重登/多实例刷新/迟到登录、文件与文档未知写核对、原生类型误入口、外部查看器禁止降级、V43→V44 数据保持与隐私回退。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261218-19-PRODUCT-development.md`（12-19 05:00，目录内最新且唯一无对应报告者；上一批 `HC-NIGHT-20261217-18-PRODUCT` 已 PASS 且报告保留原文）。
- 本次覆盖：源码冻结完整性（验收前后两次）、服务端全量测试独立重跑（302 项）、Android app 单测+Lint 强制重跑（541 项）、core-sync 单测重跑（14 项）、V1–V44 迁移与 V43→V44 增量、45 项独立实时 HTTP 反向探针（投票可见性/跨租户/文件权限/下载策略/原生类型）、日志脱敏与审计元数据、运维资产校验、OpenAPI 结构、只读边界保持。
- 本次未覆盖及原因：设备视觉/SAF/定位/Keystore 真机验证（无新增 Debug 安装授权，AC 明示「无有效设备截图不声称视觉通过」）；Release DEX 敏感扫描（未打 Release 包，Static 闸门 SecretLogging 按 AC 预期 BLOCKED/退出 2）；新鲜 NVD CVE 更新（无有效 API Key，外部 BLOCKED）；真实 RTC/会议媒体、第三方 Office、公网 Webhook/RTC E2E、生产 KMS/20GiB+50GiB 备份恢复（均属交接单/AC 明示非目标）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 交付边界完整性 | 逐行校验 `all-source-hashes.csv` 985 条路径 SHA-256（验收前、后各一次） | 全部匹配、无缺失 | 985/985 匹配，MISMATCH=0，MISSING=0（前后一致）；HEAD 未变 | PASS | 本文执行记录；`final-snapshot/all-source-hashes.csv` |
| 受保护历史证据 | 校验 `protected-files.csv` 87 份历史报告/模板哈希 | 全部未变 | 87/87 匹配，0 变更 | PASS | 本文执行记录 |
| 服务端全套重跑 | `JAVA_HOME=<JDK21> ./mvnw.cmd -B -o -Dspring-boot.repackage.skip=true -Dsurefire.reportsDirectory=<外置> test`（验收方独立执行，报告外置避免污染仓库 target） | 302 项 0 失败/错误/跳过 | 302/302，0/0/0，61 套件，BUILD SUCCESS（27m17s）；ArchUnit 确认 JDK 21.0.13.1 | PASS | `target/acceptance-evidence/hc-night-1218-19/backend-test.log`；`reports/*.xml` |
| Android 单测重跑 | `./gradlew.bat :app:testDebugUnitTest :app:lintDebug --rerun-tasks --offline --no-daemon -PHAOCHAT_API_BASE_URL=http://10.0.2.2:18586/` | app 541 项、Lint 0 错误 | 541/541，0/0/0，86 套件；BUILD SUCCESS（38/38 tasks executed，15m8s） | PASS | `android-test-rerun.log`；`clients/android/app/build/test-results/testDebugUnitTest/*.xml` |
| Android Lint 重跑 | 同上 `:app:lintDebug` | 0 errors | 0 errors / 10 warnings（基线内）；XML/SARIF 报告生成 | PASS | `lint-results-debug.txt/.xml/.sarif` |
| core-sync 单测重跑 | `./gradlew.bat :core-sync:test --rerun-tasks --offline --no-daemon` | 14 项 0/0/0 | 14/14，0/0/0；BUILD SUCCESS（4/4 executed） | PASS | `coresync-test.log`；`core-sync/build/test-results/test/*.xml` |
| 迁移 V1–V44 与 V43→V44 | 随全套重跑 `DatabaseMigrationTest` + `PollVisibilityIncrementalMigrationTest`；独立实例启动观察 | 空库 44 迁移、V43→V44 保留原投票数据、约束生效 | 全套 15 个迁移测试类通过；独立实例空库 `Successfully applied 44 migrations … v44`；增量测试断言旧投票保留、visibility 默认 ALWAYS、非法/空值被拒 | PASS | `reports/TEST-com.haochat.migration.*.xml`；`app.log`；源码 `PollVisibilityIncrementalMigrationTest.java` |
| 投票结果可见性（AC HC-GROUP-POLL-002） | 独立 HTTP：v2 建 AFTER_VOTE 投票，管理员/投票人/未投票人分别读取；三租户隔离 | 未满足规则票数 null；管理员不绕过；投票后仅投票人可见；跨租户 404 | 22/22 探针 PASS：管理员未投票仍 masked、投票人可见、未投票人仍 masked、AFTER_CLOSE 关闭前 masked/关闭后 reveal、重新关闭幂等、跨租户 polls/summary/v2 create 均 404、未知规则 400 | PASS | `probe.py`；`probe-results.json` |
| 文件权限与跨租户（AC HC-ANDROID-FILES-004 等） | 独立 HTTP：上传、票据+正文、跨租户 metadata/ticket/versions、未认证、畸形 ID | 授权路径 200；跨租户 404；未认证 401；畸形 ID 4xx | 10/10 探针 PASS（upload 201、ticket 200、content 200 且字节正确、跨租户三端点 404、未认证 401、畸形 ID 400） | PASS | `probe_file.py`；`probe-file-results.json` |
| 下载策略跨入口一致性（AC HC-FILE-POLICY-004） | 独立 HTTP：建文档→发票据→分级下载受限→旧/新票据→解除限制；openWith；原生类型误入口 | 受限时票据/正文 403，旧票据不复活，权限投影隐藏 DOWNLOAD，openWith 403；二进制误入原生入口 409 | 13/13 探针 PASS：`FILE_POLICY_DENIED_DOWNLOAD` 403、解除前票据不复活、解除后新票据 200、DOWNLOAD 从 permissions 消失、openWith 403、二进制走原生 content 返回 409 `RESOURCE_CONFLICT` | PASS | `probe_policy.py`；`probe-policy-results.json` |
| 锁内授权/完整性闸门源码复核 | 审阅 `JdbcDocumentCollaborationService`、`JdbcSecureFileService`、`FileGrantAuthority`、`LocalFileWriter` | FOR UPDATE 后重查全部权限；ETag 用持久哈希；委托期限取并集上限；复制/恢复校验来源 SHA+长度 | 逐项一致：`lockedDocument` FOR UPDATE 后 `files.require`；`etag(id,ver,sha256)` 不含正文；`FileGrantAuthority` 要求可委托来源+期限上限+真实 owner 匹配；`LocalFileWriter.copy` 校验 size+sha256，超时长度提前终止，仅清理本次对象 | PASS | 源码路径见正文分析；相关单测随全套通过 |
| 日志脱敏与审计 | 独立实例 HTTP 探针后扫描 `app.log`；查询 `audit_events` 表 | 无口令/令牌明文；审计落库且 metadata 不含正文 | 正则扫描 password/Bearer/accessToken/refreshToken 命中 0；审计含 FILE_POLICY_DENIED_DOWNLOAD 等，`metadata` 无内容/口令片段（0 命中） | PASS | `app.log`；`docker exec psql … audit_events` 查询输出 |
| 运维资产/迁移序列 | `Test-HaoChatOperationsAssets.ps1 -EvidenceDirectory <仓库外>` | PASS、V1–V44、YAML/JSON 可解析、生产备份失败关闭 | status PASS，8 脚本、V1-V44、PARSED | PASS | `F:\HaoChat-LocalData\iterations\2026-12-18-19-product\accept-ops-1219\operations-assets.json` |
| 依赖安全与许可证 | 复核 `dependency-inputs.csv`（7 项构建依赖哈希） | 未改依赖版本、无新增依赖 | 7/7 UNCHANGED；pom.xml 18 个 dependency 未变；新鲜 NVD 无 Key 外部 BLOCKED | PASS（新鲜 NVD 除外） | `dependency-inputs.csv` |
| OpenAPI 契约 | 结构校验 `haochat-v1.yaml` | 路径存在、v2 投票与可见性字段定义 | 130 paths；`/v2/groups/{groupId}/polls` 与 resultVisibility 枚举（ALWAYS/AFTER_VOTE/AFTER_CLOSE）已定义 | PASS | `src/main/resources/static/openapi/haochat-v1.yaml:625,1440,1464` |
| 静态总闸门 | 复核 `final-quality-fixed/stages.csv` 与 `final-quality-fixed.log` | 5 PASS / 1 BLOCKED（SecretLogging 缺 Release DEX）、退出 2，符合 AC | 5 PASS / 0 FAIL / 1 BLOCKED，exitCode 2；原始 FAIL 保留于 `final-quality/` | PASS（工具行为符合 AC） | `final-quality-fixed/stages.csv`、`final-quality-fixed.log` |
| 只读边界保持 | 验收前后比对 HEAD、暂存、985 源文件哈希、87 受保护证据；探针后停止实例、删除临时库 | 均未变化 | HEAD 未变、暂存 0、985/985 一致、87/87 一致；18590 实例已停止、`haochat_acc_1219` 已删除，8080/5432/6379 未触碰 | PASS | 本文执行记录 |

## 企业级专项

- 权限反向测试：45 项独立实时 HTTP 探针全部 PASS。投票结果规则由服务端裁决，管理员未投票时票数仍为 null（不绕过）；关闭需显式确认词 `CLOSE_GROUP_POLL`，错误确认 400、重复关闭幂等；文件未认证 401、跨租户 404、畸形 ID 400；文档下载受限时旧/新票据、正文、openWith 均 403，解除限制后旧票据不复活。源码层 `FileGrantAuthority` 统一两个授权入口的可委托来源与期限上限，`lockedDocument` 在 `FOR UPDATE` 后重查全部动作权限。
- 多租户隔离：所有群/投票/文件/文档 SQL 带 `tenant_id`；独立探针 tenant B 读取 tenant A 群投票、workspace-summary、文件 metadata/ticket/versions 均返回 404；跨租户投票创建返回 404；`GROUP_POLL_CLOSED`/审计按租户分区。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：逐动作由服务端 `require()` 裁决；可读元数据但无 DOWNLOAD 时权限投影移除 DOWNLOAD；预览与下载独立（下载受限不移除内部预览）；复制保留密级/水印/留存/legal hold；原生类型（BINARY/外部格式）误入原生 content/restore 入口返回 409，不读取不存在的原生正文；复制/历史恢复前 `LocalFileWriter.copy` 校验来源 SHA-256 与长度，损坏来源 fail-closed。
- 消息幂等、重复、乱序、断网和离线补偿：客户端 `RequestSessionScopes`/`SessionContextChanged` 将每条调用绑定开始时会话归属，迟到刷新/退出不覆盖新登录（`AuthenticationOwnershipContractTest` 16 项、`SessionOwnershipContractTest` 随 app 541 项通过）；排队命令发出前核对账号/资源/本次访问（`QueuedDispatch` 测试随全套通过）；服务端确认词与幂等键（投票/签到/文档命令）随全套重跑通过。
- 数据迁移与回滚：V1–V44 连续 + V43→V44 增量在独立空库与隔离实例均通过；V44 仅新增 `result_visibility NOT NULL DEFAULT 'ALWAYS'` 与三值约束，不改 V1–V43。回滚按 `touched-paths.csv` 逐路径逆向，不整树回退；若已有非 ALWAYS 投票，不得退回旧读取节点；保留文件完整性/类型/下载策略/锁内授权/再授权期限闸门。生产规模备份恢复未演练（非目标）。
- 日志、敏感数据与密钥：独立实例运行日志 0 命中 password/Bearer/accessToken/refreshToken；审计 metadata 无内容片段与口令；诊断码为固定字符串（FILE_SOURCE_INTEGRITY_FAILED / DOCUMENT_INTEGRITY_FAILED 等），不输出正文；`FileTransferDiagnostics` 为有界进程内状态，不写系统日志/磁盘/网络（随 `final-quality` SecretLogging 复验通过）。
- 依赖安全与许可证：7 项构建依赖哈希 UNCHANGED，无新增依赖；新鲜 NVD CVE 更新因无有效 API Key 外部 BLOCKED（交接单如实标注，符合 AC 非目标口径）。
- Agent 工具授权、人工审批、失败兜底和审计：本批无新增 Agent 工具契约；管理动作沿用服务端身份/确认词/审计事件；设备 Debug 安装为一次性授权且已消费，超窗不再安装，未关闭 FLAG_SECURE。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| 阻断级缺陷 | — | 无 | 本次独立重跑（302 服务端 + 541 Android + 14 core-sync）与 45 项实时反向探针未发现可复现的功能/安全/权限/数据完整性/迁移/回滚缺陷 | — | 执行记录全 PASS | — |
| R-视觉冒烟 | 一般（AC 允许非目标） | 当前源码设备视觉/SAF/定位/Keystore 未验证 | 无新增 Debug 安装授权；前晚 ATD 纯色图无效，不复用 | 不宣称像素/视觉通过；AC 明示「无设备截图不声称视觉通过」 | 交接单「已知风险」；`final-quality-fixed/` 无有效截图 | 获批新 Debug 安装与有效截图后另建重验报告，勿用旧图替代 |
| R-Release DEX | 一般（AC 允许） | 缺 Release DEX，SecretLogging 闸门 BLOCKED/退出 2 | `final-quality-fixed/stages.csv` SecretLogging=BLOCKED | 未做 Release 二进制敏感扫描；工具行为符合 AC（不得为此打 Release 包） | `final-quality-fixed/stages.csv`、`final-quality-fixed.log` | 需时在获批正式构建流程补 Release DEX 扫描 |
| R-NVD | 一般（外部 BLOCKED） | 新鲜 NVD CVE 更新不可用 | 无有效 API Key；离线缓存不代表新鲜审计 | 无法对新鲜漏洞库下结论；非本批引入 | `dependency-inputs.csv`（UNCHANGED） | 配置有效 NVD Key 后仅重跑依赖审计，另建报告 |
| R-工作树 | 一般 | 工作区 365 项未提交变更 | `git status --short | wc -l = 365`，暂存 0 | 未形成可回退 Git 快照；沿用既有未提交交付状态 | 本文执行记录 | 交付前按 `touched-paths.csv` 固化提交点，勿用 HEAD 强制覆盖 |
| R-工作簿 | 一般 | 需求规格工作簿未在工作区定位 | 批次范围由验收条件+摘录+ADR 定义 | 沿用前批 R-22 口径，不判 BLOCKED； SHA-256 与摘录已在验收条件文件记录 | `docs/acceptance/HC-NIGHT-20261218-19-PRODUCT.md`；`requirement-excerpts.csv` | 如需逐条回溯工作簿，提供路径后补核 |
| R-非目标 | 一般 | 真实媒体/公网 E2E、生产 KMS/规模恢复未覆盖 | DisabledRtcMediaEngine 未替换；无 TURN/TLS/SFU、外部 Office 回调、20GiB/50GiB 演练 | 不构成生产发布批准 | 交接单「已知风险」 | 按项目计划在生产准备阶段专项验证 |

## 发布建议

- 是否允许进入下一阶段：是（仅限进入用户审核/后续非生产阶段；**不构成生产发布批准**）
- 必须修复项：无阻断级缺陷；生产发布前须补齐 R-视觉冒烟、R-Release DEX、R-NVD、真实媒体与生产规模演练等非目标/外部依赖项
- 可接受风险及批准人：R-视觉冒烟 / R-Release DEX / R-NVD / R-工作簿 / R-非目标均为交接单与验收条件明示的非目标或外部依赖，验收方按 AC 记录为可接受风险；最终业务批准由用户审核环节决定
- 重验范围：若提供新 Debug 安装授权→补模拟器视觉冒烟；若提供有效 NVD Key→仅重跑依赖审计+许可证；若打 Release 包→补 SecretLogging 二进制扫描；开发方若修复任何后续缺陷→另建重验报告，不覆盖本报告
