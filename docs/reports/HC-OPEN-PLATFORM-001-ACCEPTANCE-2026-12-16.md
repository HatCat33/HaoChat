# HC-OPEN-PLATFORM-001 独立验收报告

## 结论摘要

- 最终结论：**PASS**（仅本批 `HC-OPEN-PLATFORM-001` 的可执行验收范围；不构成生产发布批准，也不宣称公网 Webhook / 生产 TLS / Android / 私有化闭环）
- 需求名称与版本：EP-18 企业开放平台基础 / `HC-OPEN-PLATFORM-001`
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（HEAD，与交接单基线一致；按要求未提交）
- 验收时间：2026-12-16 13:14–13:50 Asia/Shanghai
- 验收者：WorkBuddy（独立验收者，只读；依据 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows / Git Bash；JDK 21.0.13.1（`F:/HaoChat/.tools/jdk21-extracted/jdk-21.0.13.1+2`，系统默认 JDK 17 不用于构建）；Maven Wrapper（Spring Boot 4.2.0）；Docker 26.1.4 + Testcontainers PostgreSQL 17.7-alpine；Node.js 22.23.4（独立 HTTP 探针）；PyYAML 6.0.3（契约解析）。

## 资料与范围

- 需求文件：批准工作簿 `PLG-002` + 工程规范（API/Webhook/领域事件）+ 用户 2026-12-16 明确授权；`docs/acceptance/HC-OPEN-PLATFORM-001.md`（22 条验收条件）。注：`HaoChat企业级需求规格说明书_最新版.xlsx` 在本环境仍不存在，与历史一致作为观察项 OBS-01；本次范围由用户明确指令 + 专用验收条件文件 + ADR-0008 确定，资料之间无矛盾，故不判 BLOCKED。
- 验收条件：`docs/acceptance/HC-OPEN-PLATFORM-001.md`（22 条 + 反向/异常测试 + 完成标准）
- 开发交接单：`docs/handoffs/HC-OPEN-PLATFORM-001-development.md`（2026-12-16 12:04，全目录最新且唯一无对应报告；确认存在待验收交付后执行）
- 架构决策：`docs/architecture/ADR-0008-ENTERPRISE_OPEN_PLATFORM.md`（状态与实现一致）
- 本次覆盖：AC-01～AC-22 中可在本环境独立复现项；租户应用/凭据/机器认证、scope/IP/状态、双层限流、机器/人类身份隔离、Webhook 签名向量/SSRF/重试/死信/replay/脱敏、受控机器人绑定/安装/幂等/移除、企业 Web 静态 DOM、OpenAPI/事件 YAML、V1→V42 连续与 V41→V42 增量迁移、全量 `verify`、独立 API+DB 反向探针、配置 fail-closed、日志/密钥泄露。
- 本次未覆盖及原因：公网 Webhook E2E（无公共 DNS/受信 TLS/可审计出口，交接单明确不宣称完成）；生产 TLS/DNS/CA/KMS/Redis 监控与容量（需人工决策）；Android 门槛（本批无 Android 变更，按交接单不适用）；生产依赖 CVE/许可证新鲜结论（无外部 NVD 凭据）；备份恢复/RPO/RTO、压测、灾备、候选版冻结（EP-18 后续生产候选工作）；真实群聊 GROUP 安装的浏览器级验证（以服务端 API+单元证据覆盖）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 待验收判定 | `ls -lt docs/handoffs/ docs/reports/` | 最新交接单无对应报告 | HC-OPEN-PLATFORM-001 为最新且无报告 | PASS | 目录清单（执行记录） |
| commit/工作区 | `git rev-parse HEAD` / `git status --short` | 与交接单基线一致 | HEAD `e023a3e…`；220 项跨批未提交变更（OBS-02） | PASS | 执行记录 |
| 只读基线 | 593 文件 SHA-256 前后比对 | 交付验收不改动产品文件 | 593/593 未变（聚合 `d929c5d2…`） | PASS | `baseline-sha256.txt` |
| 聚焦回归（独立） | `./mvnw -Dtest=OpenPlatformFlowTest,WebhookSecurityTest,ModuleBoundariesTest,RequestIdFilterTest,OpenPlatformIncrementalMigrationTest test`（JDK21） | 全通过 | 24/24，0/0/0 | PASS | `focused-acceptance.log` |
| 全量 verify（独立） | `./mvnw verify`（JDK21） | 全通过 | **172/172，0 failure/error/skip**，BUILD SUCCESS（19m53s） | PASS | `full-verify-acceptance.log` |
| 迁移连续性 | 列出 `db/migration/V*.sql` 版本号 | V1–V42 无缺口 | count=42 min=1 max=42，无 GAP | PASS | 执行记录 |
| V41→V42 增量迁移 | `OpenPlatformIncrementalMigrationTest`，空库 V1→V42 + 目标 41→42 | 仅执行 1 条迁移、保留人类身份 | migrationsExecuted=1，通过 | PASS | `focused-acceptance.log` |
| 契约解析 | PyYAML 解析 OpenAPI 与 events YAML | 可解析、路径/事件齐全 | OpenAPI 111 paths（15 条 open-platform）、servers=/api/v1；events v1 3 个事件、信封 8 必填字段、canonical 签名式正确 | PASS | 执行记录 |
| 静态扫描 | `git diff --check`；凭据/密钥样式扫描 | 无错误、无明文密钥 | diff-check exit=0（仅 CRLF 警告）；产物文档无 `hc_app_*`/长签名主密钥 | PASS | 执行记录 |
| 独立运行时探针 | 隔离实例 18130 + 库 `haochat_open_acc_20261216`；`node probe.mjs` | 27 项断言全通过 | **27/27 PASS** | PASS | `probe-results.json`、`probe-run.log`、`probe-console.log` |
| DB 凭据/令牌存储 | psql 查 `open_platform_credentials`、`open_platform_access_tokens` | 只存强哈希 | 4/4 凭据 BCrypt（`$2*`），明文 0；4/4 令牌 64 位 SHA-256 哈希，泄露 0 | PASS | 执行记录 |
| 运行时日志脱敏 | grep 运行日志 | 无 secret/token/签名/正文泄露 | 敏感串命中 0；ERROR/异常 0 | PASS | `runtime-server.log` |
| 企业 Web 静态 DOM | 检查 `static/admin/open-platform.html` | 仅允许白名单动作、secret 一次性 | 仅 applications/credentials/webhooks/bot/audit 接口；secret 仅 create/rotate/replay 返回；文件/外发/Agent 为明示不支持声明 | PASS | 执行记录 |

## 企业级专项

- 权限反向测试：普通成员路径（无 TENANT_ADMIN）经服务端 `requireAdmin()` 拒绝；机器令牌访问人类后台返回 401（AC04a）；人类 Bearer 访问开放机器人 API 返回 401 `OPEN_PLATFORM_AUTHENTICATION_REQUIRED`（AC04b）；跨租户应用列表为空（CT01）、跨租户 webhook 更新 404（CT02，单元覆盖跨租户应用/订阅/机器人安装/目标资源）。
- 多租户隔离：V42 复合外键 + tenant 条件；应用/凭据/令牌/订阅/投递/安装/幂等/审计查询均绑定租户；隔离库探针中租户 B 不可见/不可改租户 A 资源；错误码 fail-closed（跨租户返回 404/不可见）。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本需求未开放任何文件或外发动作，服务端与 Web 均无对应端点，默认拒绝（AC-16、Web 明示声明）。
- 消息幂等、重复、乱序、断网和离线补偿：重复幂等键返回同一 messageId 且 `duplicate=true`、`senderType=BOT`（AC15）；发布事件 `ON CONFLICT (subscription_id,event_id) DO NOTHING`；Webhook 非 2xx/超时按有界指数退避、达上限 DEAD_LETTER、仅安全 replay 重投（WebhookSecurityTest 真实 receiver：2 次 attempt + 死信 + replay 后 204）；replay 产生新 eventId/idempotencyKey、保留 replayOf、复核订阅状态与 SSRF。
- 数据迁移与回滚：V1–V42 连续、空库全量迁移与 V41→V42 增量迁移通过；回滚策略文档化（先关 Webhook 回退应用、保留 V42 与 Flyway 历史、必要时恢复升级前备份、不手工篡改 Flyway）。备份恢复实操未覆盖（EP-18 后续）。
- 日志、敏感数据与密钥：client secret 一次性返回、DB 仅 BCrypt；Webhook 签名密钥由主密钥派生、DB 仅验证哈希、轮换递增版本；审计/日志/attempt 无 secret、令牌、签名 header、消息/文件正文（单元 + 探针 + 运行日志 + DB 四方验证）。
- 依赖安全与许可证：交接单提供 `dependency-audit.log`（开发者产物，非验收方独立运行）；本环境无 NVD 凭据，未形成新鲜 CVE/许可证结论（OBS-04，按历史一致处理，不阻断本批）。
- Agent 工具授权、人工审批、失败兜底和审计：本批无自治 Agent（交接单明确未实现）；受控 bot 仅 `bot.text.send` scope + 显式安装 + 公开端口发送 + 脱敏审计，已验证（AC13–AC17）。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| — | — | 无阻断/严重缺陷 | — | — | 172/172 + 24/24 + 27/27 探针全通过，593 文件未变 | — |

观察项（非阻断，不改变 PASS 结论）：

| 编号 | 级别 | 内容 | 证据 | 建议 |
|---|---|---|---|---|
| OBS-01 | 一般 | 需求规格 xlsx 仍缺失；本次以用户指令 + 验收条件 + ADR-0008 为事实来源 | 资料检查 | 归档批准工作簿或豁免说明 |
| OBS-02 | 一般 | 工作区 220 项跨批未提交变更（交接单声明未提交）；HEAD 与基线一致，593 文件验收前后未变 | `git status --short`、基线比对 | 建立提交基线以便后续精确定位 |
| OBS-03 | 工具输入 | 首轮探针 2 项 FAIL 为验收脚本前置/口径错误：未绑定 bot 时发送返回 409 `BOT_NOT_BOUND`（非 403）；DIRECT 安装目标是 `directMessaging.open()` 返回的会话 ID 而非用户 UUID。修正前置与口径后 27/27 全通过 | `probe-console.log` 首轮与最终轮 | 以最终轮日志为准，不作为产品缺陷 |
| OBS-04 | 一般 | 无外部 NVD 凭据，未独立形成依赖 CVE/许可证新鲜结论 | 环境检查 | 提供扫描凭据后补充专项 |
| OBS-05 | 一般 | 公网 Webhook E2E、生产 TLS/DNS/出口、Redis 分布式限流多实例、备份恢复/压测未覆盖 | 交接单未覆盖项 + 验收条件范围段 | 生产启用前在受控环境另行批准闭环 |

## 发布建议

- 是否允许进入下一阶段：是（仅表示本批验收通过，可进入后续开发/集成；**不是**生产发布批准）
- 必须修复项：无
- 可接受风险及批准人：公网 Webhook/生产密钥与出口/KMS/Redis 监控容量（OBS-05）需生产负责人批准；依赖 CVE/许可证（OBS-04）需安全负责人补充；均由交接单列为需人工决策项。
- 重验范围：若开发方后续修改 `integration`、V42 迁移、`SecurityConfig` 或 Web 页面，需按本条件重跑聚焦 + 全量 `verify` + 独立探针并另建重验报告；本 FAIL 未发生，无需 FIX 重验。
