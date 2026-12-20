# HC-PRIVATE-DEPLOY-001 独立验收报告

## 结论摘要

- 最终结论：**PASS**（仅本批 `HC-PRIVATE-DEPLOY-001` 的可执行验收范围。不构成生产发布批准、候选版冻结或灾备承诺；不宣称生产 KMS 加密、生产规模恢复、公网 Webhook/RTC/会议/Office E2E 完成——这些是交接单明确标注的 `EXTERNALLY_BLOCKED` / `PRODUCTION_UNAPPROVED` 非目标）
- 需求名称与版本：EP-18 私有部署、可观测性、备份恢复与受控运维验证 / `HC-PRIVATE-DEPLOY-001`
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（实测 HEAD 与交接单基线一致；分支 `master`）
- 验收时间：2026-12-16 18:23–18:47 Asia/Shanghai
- 验收者：WorkBuddy（独立验收，角色 `haochat-acceptance-reviewer`）
- 环境：Windows x86_64；系统 JDK 17.0.10 / 验收 JDK 21.0.13.1+2（项目 `.tools/jdk21-extracted/`，`pom.xml` 声明 `java.version=21`）；Maven Wrapper；Docker Engine 26.1.4；仓库外证据根 `F:\HaoChat-LocalData\iterations\2026-12-16-until-2000`。

结论依据：本批 27 条验收条件（AC-01～AC-27）在隔离演练与代码就绪范围内均有可复现证据；未发现可复现的功能、权限、数据完整性、迁移或回滚缺陷。交接单对无法安全执行的项目均给出精确 `BLOCKED_*`，与验收条件的"完成标准"一致（例如 AC-23 明确要求 NVD 被拒时保持 `BLOCKED_FRESH_NVD_UPDATE`，不得伪装 PASS）。按 `CODEBUDDY.md` 结论规则，`PASS` 只表示阻断级验收条件全部通过、证据完整、未覆盖项不影响本批发布判断；生产启用仍需独立审批。

## 资料与范围

- 需求文件：`docs/acceptance/HC-PRIVATE-DEPLOY-001.md`（27 条可独立验证条件）+ `docs/architecture/ADR-0009-PRIVATE_DEPLOYMENT_AND_OPERATIONS.md`（已接受）+ 用户 2026-12-16 明确授权（见验收条件"需求来源"）。需求工作簿 `HaoChat企业级需求规格说明书_最新版.xlsx` 已在工作区外定位（11 个工作表，含"私有化"3 处、"备份恢复"3 处、"可观测"2 处主题词，但无字面 `EP-18` 编号条目）；本批范围由用户指令 + 专用验收条件 + ADR 确定，资料间无矛盾，不判 BLOCKED。
- 验收条件：`docs/acceptance/HC-PRIVATE-DEPLOY-001.md`。
- 开发交接单：`docs/handoffs/HC-PRIVATE-DEPLOY-001-development.md`（2026-12-16 16:40，目录中最新的待验收交接单；此前 `HC-OPEN-PLATFORM-001` 已验收）。
- 本次覆盖：AC-01～AC-27 全量；私有 Compose/离线镜像、容器加固、配置医生、健康探针、Prometheus token 与告警、备份恢复演练、Redis loss/Office disabled、有界负载、SBOM/许可证、迁移连续性与回滚、文档与清理闸门。
- 本次未覆盖及原因：生产 KMS/HSM 加密适配与生产备份（AC-15 生产路径 fail closed，需批准密钥与恢复授权）；生产规模 20 GiB DB + 50 GiB 文件恢复（缺脱敏数据与同规格节点）；公网 Webhook/RTC/会议/Office E2E与 Windows/iOS/Android 发布（明确非目标）；HA/异地灾备/PITR/公网 DNS/TLS（范围外）；新鲜 CVE 刷新（官方 NVD 接口拒绝 API Key，见 AC-23）。演练类项目（备份恢复、Redis loss、负载、离线导出/导入）由验收方审阅结构化 JSON 证据、脚本源码与日志，未在本轮重新起容器重演（交接单要求演练资源已清理）；Java 全量测试、配置医生、双份计划哈希、秘密扫描、迁移连续性、token 源码与告警映射由验收方独立重跑/复核。

## 执行记录

工作区状态：HEAD = 基线 `e023a3e…`；`git status` 有 240 项未提交变更（历史累积交付 + 本批未跟踪的 `deploy/private`、`tools/operations`、`system/operations`、ADR-0009 与文档），与交接单"未 commit/push"一致，作为既有观察项记录，未触碰。`git diff --check` 独立执行：0 whitespace error，仅 CRLF 换行提示。

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 私有隔离 | 审阅 `deploy/private/compose.private.yaml`、`private.env.example` | 独立项目名/端口/网络/卷/秘密，不改根 Compose | 独立 project `haochat-ep18-drill-*`，端口 127.0.0.1:18080/19090，edge/data/operations 三分网 | PASS | compose.private.yaml，final-gates/private-config.json |
| AC-02 离线镜像 | 审阅 `offline-images.json` + `offline-*-v2.txt` | digest 固定、导出/校验/导入、不提交 Git | 4 镜像，完整引用+平台+来源+归档+SHA-256，IMPORTED count=4 | PASS | offline-images.json，offline-import-v2.txt |
| AC-03 容器加固 | 审阅 compose + Dockerfile | 非 root/只读根/cap_drop ALL/no-new-privileges/健康/上限/卷 | `USER 10001:10001`、`read_only: true`、`cap_drop: [ALL]`、security_opt、healthcheck、cpus/memory limits、tmpfs | PASS | compose.private.yaml，Dockerfile |
| AC-04 生产 fail closed | 审阅配置医生 + `private.env.example` | 生产默认关 debug/bootstrap/Office/RTC/Webhook，缺秘密/HTTPS 拒绝 | 模板全 false/disabled；`checkProductionPolicy` + `checkPublicBoundary` + `checkSecrets` 强制 | PASS | ConfigurationDoctor.java，private.env.example |
| AC-05 模板无秘密 | 秘密扫描 `deploy/private` `tools/operations` | 仅变量名/占位，无可用密码/令牌/私钥 | 扫描命中 0；`sha256:<digest>`、`chat.example.invalid` 等占位 | PASS | private.env.example，本报告"安全扫描" |
| AC-06 医生检查项 | 审阅 `ConfigurationDoctor.java` + 单测 | Java21/DB/Redis/HTTPS/TLS/秘密/存储/Flyway/可选依赖 | `inspect()` 依次调用 9 类检查，覆盖全部声明项 | PASS | ConfigurationDoctor.java，ConfigurationDoctorTest |
| AC-07 只探显式依赖+脱敏 | 独立运行医生（空环境）+ 审阅 | 不扫无关端口/目录，输出无秘密 | 仅探测 env 声明项；JSON 只含 id/status/code，无 secret 值 | PASS | 独立运行输出（下文复现步骤），单测 `failsClosedWithoutPrintingSecretValues` |
| AC-08 稳定 JSON/退出码 | 独立运行医生 | schemaVersion/status/exitCode/有序 checks；0/10/20/30/40/50 | 输出 `schemaVersion=haochat.config-doctor.v1`、checks 按 id 排序、空环境 exit=40（UNSAFE_STORAGE） | PASS | 独立运行输出（exit=40），单测 `outputHasStableSchemaAndSortedChecks` |
| AC-09 三类探针 | 审阅 HealthIndicator + 证据 | liveness/readiness/startup 独立可用 | 恢复库三探针全 UP；compose 各服务 healthcheck 就绪 | PASS | restore-v2-integrity.json，StartupStateHealthIndicator.java，compose-bootstrap-disabled.log |
| AC-10 token 保护+低基数 | 审阅 `MetricsTokenFilter.java` + 单测 + 探针 | 长令牌、常量时间、未授权 404、无高基标签 | `MessageDigest.isEqual` 常量时间、期望长度≥32、无/错 token → 404；探针 metricsWithoutTokenStatus=404；告警/仪表板无 tenant/user/file/message ID | PASS | MetricsTokenFilter.java，MetricsTokenFilterTest（2 项），observability-probe.json，haochat-alerts.yml |
| AC-11 指标覆盖 | 审阅 `haochat-alerts.yml` | API 5xx/延迟/Hikari/Redis/Outbox/文件/Webhook/RTC/备份新鲜度 | 12 条规则覆盖全部 9 类信号 | PASS | haochat-alerts.yml，promtool/check-rules.txt |
| AC-12 告警可解析+runbook | `promtool check rules/config` + runbook 映射 | YAML 可解析，每条映射 runbook/级别/窗口 | 12 rules found、config valid；HC-OPS-01～10 告警引用与文档定义集合完全一致 | PASS | promtool/check-config-final.txt，MONITORING_ALERT_RUNBOOK.md |
| AC-13 请求 ID | 审阅 `RequestIdFilter.java` + 单测 | 安全字符/长度校验，贯穿响应与日志 | ≤128 且字母数字/`-_.`，否则生成 UUID；写响应头 + MDC | PASS | RequestIdFilter.java，RequestIdFilterTest（7 项） |
| AC-14 备份 manifest/checksum | 审阅 Backup 脚本 + 证据 | 自定义格式 DB+文件归档+版本化 manifest+逐文件 SHA-256，失败不标成功 | manifest 含 schemaVersion/flywayVersion/encryption/correlationId；`$LASTEXITCODE` 逐段校验 | PASS | Backup-HaoChatPrivate.ps1，backup-v2-result.json |
| AC-15 加密边界 | 审阅 Backup 脚本 | 生产必须加密，演练只标 UNENCRYPTED_REHEARSAL，生产 fail closed | `EncryptionCommand` 直接 throw；未带 `-AllowUnencryptedRehearsal` throw；演练证据 encryption=UNENCRYPTED_REHEARSAL | PASS | Backup-HaoChatPrivate.ps1，backup-v2-result.json |
| AC-16 恢复隔离目标 | 审阅 Restore 脚本 | 只接受全新空白显式命名目标，先验 manifest/checksum | 项目名白名单 `haochat-ep18-drill-*`、目标目录必须空、逐文件 SHA-256 比对、目标库 userTables=0 | PASS | Restore-HaoChatPrivateDrill.ps1，restore-v2-result.json |
| AC-17 完整恢复演练 | 审阅演练 JSON 证据链 | backup→fresh restore→integrity→V42 boot，报告 RPO/RTO/清理 | RPO 244.327s（目标 86400s）、RTO 117.134s，`42|0|1|1|0`，57-byte 文件与 metadata SHA-256 同为 `3cc…cf11`，cleanup remaining=[] | PASS（证据审阅） | backup-restore-final.json，rpo-measurement.json，restore-v2-integrity.json，cleanup-after.json |
| AC-18 恢复库启动/回滚边界 | 审阅 boot 证据 + ADR + 回滚文档 | 当前应用恢复库启动，记录前向迁移边界，回滚不改 Flyway | boot PASS 18.347s；ADR-0009 与 `UPGRADE_ROLLBACK_PRIVATE_DEPLOYMENT.md` 明确边界与"禁止改 V1-V42" | PASS | restore-v2-boot.json，ADR-0009，UPGRADE_ROLLBACK_PRIVATE_DEPLOYMENT.md |
| AC-19 Redis loss/Office disabled | 审阅演练 JSON | Redis 丢失 DB 消息路径可用、恢复后继续；非核心禁用水消息不受影响 | liveness UP、DB 登录 true、redis healthy、readiness UP；Office disabled、`DISABLED_FAIL_CLOSED`、basicMessaging AVAILABLE | PASS（证据审阅） | redis-loss-*.json，office-degradation.json |
| AC-20 有界负载工具 | 审阅 `Invoke-HaoChatBoundedLoad.mjs` + 证据 | 仅 loopback/批准基址，最大并发/请求/正文/中止阈值，清理自建数据 | target 127.0.0.1，maxConcurrency=100、maxRequests=10000、abortP95=2000ms、abortErrorRate=0.02 | PASS | Invoke-HaoChatBoundedLoad.mjs，bounded-load-100.json |
| AC-21 容量报告 | 审阅负载证据 | 硬件限制/规模/并发/时长/p50-p99/吞吐/错误率/中止/本地基线声明 | 100 并发 3000 请求，428.84 RPS，p50 204.28/p95 434.73/p99 618.09ms，错误 0 | PASS | bounded-load-100.json，CAPACITY_SECURITY_REPORT_HC-PRIVATE-DEPLOY-001.md |
| AC-22 扫描+SBOM | 审阅 final-gates + SBOM | 秘密/禁止产物扫描、YAML/Compose 解析、CycloneDX/SPDX + 许可证到仓库外 | credentialLeaks=[]、forbiddenUntrackedArtifacts=[]；123 组件、123 有声明许可证、unknown 0 | PASS | final-gates.json，license-summary.json，license-inventory.csv |
| AC-23 NVD key 边界 | 审阅依赖审计日志 | key 仅子进程环境、不打印不写盘；官方拒绝保持 BLOCKED，不伪装 PASS | 日志显示 `Invalid API Key: [REDACTED]` + BUILD FAILURE；缓存报告文件名含 `BLOCKED`；交接单/完成标准保持 `BLOCKED_FRESH_NVD_UPDATE` | PASS（即"正确保持 BLOCKED"） | dependency-check-nvd.log，dependency-check-cache-report-BLOCKED.json，交接单 |
| AC-24 迁移连续 | 独立统计迁移文件 | 无空迁移、不改 V1-V42、max=42 | 实测 count=42、min=1、max=42，无 V43；无字面新增空迁移 | PASS | `src/main/resources/db/migration/`，本报告"独立复核" |
| AC-25 聚焦测试 + Java21 verify | 独立重跑 `mvnw.cmd -B verify`（JAVA_HOME=JDK21） | Java 变化有测试，最终全量 verify 通过 | **Tests run: 180, Failures: 0, Errors: 0, Skipped: 0；BUILD SUCCESS（20:26 min）**；配置医生/token/请求 ID 焦点测试均在列 | PASS | 本次独立 verify 输出（TaskOutput 全文），logs/final-maven-verify-success.log |
| AC-26 文档齐全+状态 | 清点文档与状态标记 | ADR/配置/监控/备份/RPO-RTO/回滚/容量安全/STRUCTURE/双计划/交接/SESSION 齐全且标四态 | 全部存在；SESSION_HANDOFF 与交接单均标 `CODE_READY/LOCALLY_REHEARSED/EXTERNALLY_BLOCKED/PRODUCTION_UNAPPROVED` | PASS | SESSION_HANDOFF.md，PROJECT_PLAN_M1.md 等 |
| AC-27 收尾闸门 | 独立执行 diff-check/哈希/扫描；审阅清理证据 | diff --check、迁移连续、YAML 解析、凭据扫描、双计划哈希相等、清理 target | diff-check 0 error（仅 CRLF 提示）；双计划 SHA-256 实测均为 `d346e260…3fc93beae`；证据目录凭据扫描 0 命中；cleanup-after/image-cleanup remaining=[] | PASS | final-gates.json，git-status-final.txt，本报告复核记录 |

复核补充（验收方独立执行，非仅引用开发者证据）：

- **Java 21 全量测试**：以 `JAVA_HOME=F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2` 运行 `./mvnw.cmd -B verify`，结果 180 tests / 0 failures / 0 errors / 0 skipped，BUILD SUCCESS。日志中的 Hikari `Failed to validate connection` / `Connection refused` WARN 出现在测试 teardown 阶段，属测试库容器关闭时的正常噪声，未造成任何测试失败。
- **配置医生真实运行**：用 JDK21 直接执行 `ConfigurationDoctor`（空环境），输出 `{"schemaVersion":"haochat.config-doctor.v1","status":"NOT_READY","exitCode":40,"checks":[...]}` 且 checks 按 id 有序、无秘密值，退出码 40 —— 与 AC-08 的 `40=UNSAFE_STORAGE` 一致，验证 fail-closed 与稳定 JSON。
- **迁移连续性**：实测迁移文件 42 个、版本 1..42 连续、无 V43，无新增空迁移。
- **双份计划哈希**：`sha256sum` 实测执行版与用户查看版均为 `d346e260e59aad89466bcdcc6cd453528c39c1a2e0f07fbae82a6dc3fc93beae`，与 final-gates.json 声明一致。
- **秘密扫描**：对 `deploy/private`、`tools/operations`、`system/operations` 及证据目录做正则扫描，明文 password/token/secret/Bearer 命中 0。
- **告警映射**：告警规则引用的 runbook 集合（HC-OPS-01～10）与 runbook 文档定义集合完全一致；12 条告警均含 severity/for/runbook。

## 企业级专项

- 权限反向测试：本批无新增业务角色或业务 API。服务端授权点仅 Prometheus 端点——`MetricsTokenFilter` 使用 `MessageDigest.isEqual` 常量时间比较、期望 token 长度≥32、无/错 token 返回 404（不泄露端点存在性），2 项单测覆盖"无 token 拒绝/专用 token 放行"；开发者探针实测 `metricsWithoutTokenStatus=404`、`bootstrapDisabledStatus=404`。配置医生在生产模式对 debug/bootstrap/弱口令/非 HTTPS/无代理场景返回非 0 并阻止启动（单测 `failsClosedWithoutPrintingSecretValues`）。均通过。
- 多租户隔离：指标只有全局聚合，无 tenant/user/file/message ID 或其他高基数标签；负载仅 loopback 且使用隔离租户；工具不直接修改租户业务数据。本批未新增跨租户数据面，隔离方式符合 ADR-0009，通过。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：未改变既有权限模型；备份工具仅读取本地文件卷并在仓库外生成归档，恢复仅写全新空白隔离目标。无新增文件权限面，不适用新增反向用例。
- 消息幂等、重复、乱序、断网和离线补偿：本批未改消息代码。Redis loss 演练（开发者证据）证明 Redis 丢失期间 DB 消息路径可用、Outbox 保留、恢复后 readiness UP 且继续；可靠消息仍由既有 PostgreSQL Outbox + REST 游标补偿（ADR-0009）。通过/沿用既有验收。
- 数据迁移与回滚：V1-V42 连续、无 V43；恢复演练 Flyway=42、0 失败迁移；回滚文档明确无状态应用回退 digest、不兼容迁移时恢复升级前一致性备份、禁止编辑 Flyway 历史。通过。
- 日志、敏感数据与密钥：配置医生输出仅 id/status/code 且脱敏；请求 ID 经安全字符/长度校验后贯穿响应头与 MDC；秘密仅从仓库外注入，仓库/模板/镜像/SBOM/证据扫描 0 命中；NVD key 仅子进程环境、日志中显示 `[REDACTED]`。通过。
- 依赖安全与许可证：CycloneDX SBOM 123 组件、123 有声明许可证、unknown 0，许可证清单在仓库外。新鲜 CVE 因官方 NVD 拒绝 API Key 保持 `BLOCKED_FRESH_NVD_UPDATE`（符合 AC-23）；缓存报告明确标注 BLOCKED，未伪装 PASS。
- Agent 工具授权、人工审批、失败兜底和审计：本批无 Agent 功能变更，不适用。

## 缺陷与阻塞项

本批未发现可复现的功能/权限/数据完整性/迁移/回滚缺陷。以下为外部阻塞（交接单已精确标注，属验收条件允许的非目标状态）与观察项（编号延续历史 R-37）：

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| R-38（外部阻塞，AC-23 预期） | 非阻断 | 新鲜 CVE 刷新被官方 NVD 拒绝 | 运行依赖审计，`Invalid API Key` → BUILD FAILURE | 无法给出新鲜漏洞 PASS；缓存报告不作数 | dependency-check-nvd.log | 从 NVD 官方渠道获取有效 key，重跑审计；期间保持 BLOCKED，勿伪装 PASS |
| R-39（外部阻塞，非目标） | 非阻断 | 生产备份加密需 KMS/HSM | 调用生产备份入口即 fail closed（throw） | 生产备份不可用；仅隔离演练 `UNENCRYPTED_REHEARSAL` | Backup-HaoChatPrivate.ps1，交接单 | 完成批准的 KMS/HSM/age/GPG 适配、轮换与恢复授权后独立验证 |
| R-40（外部阻塞，非目标） | 非阻断 | 生产规模恢复未演练 | 需 ≥20 GiB DB + 50 GiB 文件与同规格节点 | 无法宣称生产规模 RTO 60min；本批为本地规模基线 | 交接单，CAPACITY_SECURITY_REPORT | 用脱敏生产规模数据与同规格节点另做恢复演练 |
| R-41（观察，非目标） | 非阻断 | 公网 Webhook/RTC/会议/Office E2E 与多端发布未覆盖 | 需公网资源与各端发布渠道 | 范围外，不在本批结论内 | 交接单"明确未实现" | 生产启用前在各自需求中独立验收 |
| R-42（既有观察） | 一般 | 工作区不干净：240 项未提交变更 | `git status --porcelain` 显示 240 项变更；HEAD 仍为基线 | 被验收代码未形成独立 commit，Git 溯源以工作区状态为准 | git status、git-status-final.txt | 交付方后续提交并复核；本次未触碰 |
| R-43（观察） | 一般 | 需求工作簿无字面 EP-18 编号条目 | 打开最新版工作簿，11 个工作表仅有"私有化/备份恢复/可观测"主题词 | 本批需求 ID 由授权+专用验收单定义，资料无矛盾但缺直连条目 | 需求工作簿（工作区外） | 建议在工作簿补登 EP-18 编号以便追溯 |

既有遗留（延续，非本批引入）：DEF-02 已在前序建立 Git 基线后解除；本批未新增 DEF 级缺陷；CVE 新鲜审计、HA/PITR/异地灾备、生产安全与合规审批仍为生产启用前待办。

## 发布建议

- 是否允许进入下一阶段：是（仅表示本批 `CODE_READY / LOCALLY_REHEARSED` 验收通过，可进入生产前审批准备；**不是**生产发布、上线或候选版冻结批准）
- 必须修复项：本批可执行范围内无必须修复项。
- 可接受风险及批准人：R-38 新鲜 CVE（需 NVD 官方有效 key，由安全/合规审批）；生产 KMS 加密、生产规模恢复、公网 E2E、HA/PITR（需安全/许可证/数据合规与业务负责人批准；均为交接单明确 `PRODUCTION_UNAPPROVED` 项）。
- 重验范围：① 若提供有效 NVD key，仅需重跑依赖审计+许可证专项并另建重验报告，产品功能无需重复；② 若补齐 KMS/备份介质与批准密钥、20 GiB+50 GiB 脱敏数据与同规格节点，另立生产备份/规模恢复专项验收；③ 公网 Webhook/RTC/会议/Office E2E 与生产容量/安全评审完成后按各自验收条件另行验收。重验报告须另建，不覆盖本报告，不修改任何历史报告。
