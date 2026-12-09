# HC-RELIABILITY-001 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：多实例实时分发与持久 Outbox，HC-RELIABILITY-001 v1.0
- 被验收 Commit/hash：工作区 HEAD `0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`（`master`）；本批交付为未提交工作区变更（19 个已跟踪文件修改 + 15 个新增文件，共 34 项 `git status` 记录）
- 验收时间：2026-12-04 16:45–17:30（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收角色，依据 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows；系统 Java 17，验收使用项目自带 Java 21 `.tools/jdk21-extracted/jdk-21.0.13.1+2`；Docker Engine 26.1.4；PostgreSQL 17.7 容器（隔离库 `accreviewrel001`）；Redis 容器（故障注入后已恢复 healthy）；验收 JAR `target/haochat-server-0.1.0-SNAPSHOT.jar` SHA-256 `c2f280435449e8ac38f7ba4aac84605a51a67a55410d8c70fb7ffdf444db5d48`；验收端口 18150/18151（双实例）、18152（浏览器）。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（本次按现行需求目录只读核对存在性；具体验收以已批准验收条件为准）
- 验收条件：`docs/acceptance/HC-RELIABILITY-001.md`（11 条）
- 开发交接单：`docs/handoffs/HC-RELIABILITY-001-development.md`（2026-12-04 16:40，最新且无对应报告）
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`、`ADR-0002-DATA_ACCESS_BOUNDARIES.md`
- 本次覆盖：事务原子性/回滚、幂等键、数据库租约抢占与过期锁接管、指数退避与安全失败码、Redis Pub/Sub 跨实例投递、非目标用户与跨租户反向、重复广播去重、Redis 离线降级与恢复重试、群消息实时链路、V1–V29 全新迁移与 V28→V29 增量迁移、日志脱敏、Java 21 全量回归、三账号浏览器主流程。
- 本次未覆盖及原因：生产吞吐/RPO/RTO/灾备（开发/本地容量，非生产候选压测）；有效 NVD API Key 未提供，依赖 CVE 审计无结论；升级前备份的完整回滚演练未执行（仅完成静态兼容性与接口核对）；移动端/Windows/音视频/Webhook/机器人属于明确非目标；Agent 工具授权与人工审批本批无 Agent 功能变更，不适用。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 验收前交接单筛选 | 列 `docs/handoffs/` 与 `docs/reports/` 对照 | 仅验收最新无报告交付 | HC-RELIABILITY-001 为最新（16:40），HC-REPO-001 亦无报告但非最新；本轮按指令取最新 | PASS | 目录清单 |
| 基线与环境 | `git rev-parse HEAD`、`git status --short`、`java -version`、`docker version` | 记录 commit、工作区差异、依赖版本 | HEAD `0f6f235…`；34 项未提交交付变更；Java 21 在 `.tools/`；Docker 26.1.4、PG17.7/Redis 可用 | PASS | 本报告环境段 |
| 专项测试 | Java 21 `mvnw.cmd -B -Dtest='RealtimeOutboxIntegrationTest,RealtimeOutboxRelayTest,RealtimeRedisSubscriberTest,MessagingRealtimeGatewayTest,RealtimeOutboxIncrementalMigrationTest,DatabaseMigrationTest' test` | 全部通过 | 12 项，0 失败/0 错误/0 跳过 | PASS | `target/acceptance-reliability001-targeted-20261204.log` |
| 全量回归 | Java 21 `mvnw.cmd -B verify` | 全部通过、无跳过 | 118 项，0 失败/0 错误/0 跳过，`BUILD SUCCESS`；退出码 0 | PASS | `target/acceptance-reliability001-verify-20261204.log` |
| 全新迁移 | 隔离空库启动应用 + `DatabaseMigrationTest` | V1–V29 全部成功 | Flyway 29 个迁移成功，应用 `Started HaoChatApplication`；health 200 | PASS | `target/acceptance-reliability001-app-a-18150.log`、全量日志 |
| V28→V29 增量迁移 | `RealtimeOutboxIncrementalMigrationTest`：先 target=28 再 migrate | 仅新增 V29，V1–V28 历史不变 | `migrationsExecuted=1`、`targetSchemaVersion=29`、前 28 条历史未变；表与 CHECK/索引存在 | PASS | 专项日志、全量日志 |
| 双实例跨实例投递 | Node 独立探针：租户 A 管理员连实例 A、成员连实例 B、租户 B 管理员连实例 A，发送单聊 | 两实例目标连接均收到；其他租户收不到 | 双实例均收到唯一标记；租户 B 连接消息数 0 | PASS | `target/acceptance-reliability001-probe.log` |
| Outbox 同事务与幂等 | SQL 按 `idempotency_key LIKE 'message.created:<messageId>:%'` 查询 | 每接收者一条、状态 PUBLISHED | 2 条（发送者+接收者）均 `PUBLISHED|0|`；重复 `clientMessageId` 未新增事件、未重复投递 | PASS | 探针日志、隔离库查询 |
| Redis 广播去重 | 同一 envelope `PUBLISH` 两次到共享通道 | 每实例仅投递一次 | 成员实例收到 1 次，发送者实例 0 次（非目标） | PASS | 探针日志 |
| 跨租户反向 | 租户 B 令牌读取 A 群成员、A 向 B 用户建单聊 | 403/404，不泄漏数据 | 均 404 `RESOURCE_NOT_FOUND` | PASS | 探针日志 |
| 群消息实时链路 | 创建三人群，群主发消息，成员跨实例接收；同租户非成员连接监听 | 成员收到；非成员收不到；两条 Outbox PUBLISHED | 成员收到，非成员 0 条；2 条 `group.message.created` 均 PUBLISHED | PASS | `target/acceptance-reliability001-group-probe.log` |
| Redis 离线降级 | `docker stop haochat-redis-1` 后发送单聊 | 业务成功；发起实例本机降级投递；事件保留待重试 | 201；发起实例收到；状态 `PENDING/REDIS_QUERYTIMEOUTEXCEPTION/1`；跨实例未收到 | PASS | `target/acceptance-reliability001-outage.log` |
| Redis 恢复重试 | `docker start` 后等待 PUBSUB NUMSUB=2，再查 Outbox 与跨实例连接 | 自动 PUBLISHED 且跨实例收到，去重 | `PUBLISHED|2|true`、`PUBLISHED|1|true`；跨实例收到 1 次，失败码清空；容器恢复 healthy | PASS |  outage 日志、`target/acceptance-reliability001-outage-observer.json` |
| 恢复时序观测 | 独立 observer 保持双 WebSocket，外部停止/启动 Redis，采样 NUMSUB 与 Outbox | 记录真实恢复时间线 | 首次发布约 15.6s、双实例订阅约 16.9s、本机与跨实例均投递；早期失败系探针提前判定，非产品缺陷 | PASS | observer JSON/日志 |
| 日志脱敏 | 在三个应用日志中检索全部唯一消息标记及 bootstrap token/数据库口令 | 0 命中 | 消息正文标记 0 命中；口令/令牌 0 命中 | PASS | 三个 `target/acceptance-reliability001-app-*.log` |
| 三账号浏览器 | `target/acceptance-reliability001-ThreeAccountBrowser.mjs`（18152，隔离库同实例） | 8 项主流程 PASS | 8/8 PASS：查找/建群/三端实时/管理员/退出/转让/解散；应用日志 ERROR 0 | PASS | `target/acceptance-reliability001-three-account-browser.log` |
| 历史报告未被改动 | 对既有 HARDEN/ARCH 报告计算 SHA-256 | 与验收前一致、未覆盖 | 历史文件仅读取，未写入；本轮仅新建本报告 | PASS | 本报告证据段 |

## 企业级专项

- 权限反向测试：跨租户 B 读取 A 群成员 404；A 向 B 租户用户建单聊 404；同租户非群成员连 WebSocket 未收到群消息；未认证 WebSocket 握手在专项测试中被拒绝。既有身份/角色/数据范围无代码变更。
- 多租户隔离：两个租户管理员令牌与 tenantId 不同；Outbox 事件携带 tenant_id/target_user_id，外键绑定用户租户；Gateway 二次匹配 tenantId+userId；Redis 广播中非目标租户连接 0 命中。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批无文件权限代码或数据模型变更；未新增文件动作；文件相关既有全量测试 0 失败。
- 消息幂等、重复、乱序、断网和离线补偿：同幂等键仅 2 条按接收者划分的 Outbox 记录；重复广播按事件 ID 去重；Redis 离线本机降级、事件持久化、失败码与重试计数、恢复后跨实例投递均实测；客户端断线后仍由 REST 游标补偿（设计约束，本批未做断线后 UI 重放）。
- 数据迁移与回滚：V1–V29 空库迁移与 V28→V29 增量迁移通过；V29 为独立扩展表，V1–V28 迁移文件未修改（迁移文件 SHA-256 `693e48487611a87f74bed07031570a7c82c29872be4084dbf9357ef8e9632f13`）；HEAD 基线代码 `git grep realtime_outbox_events` 0 命中，旧代码不读取该表；交接单要求以升级前备份恢复为正式回滚路径，本次未做备份恢复演练。
- 日志、敏感数据与密钥：三份应用日志中消息正文标记、bootstrap token、数据库口令均 0 命中；中继失败日志仅含 `eventId` 与安全失败码（如 `REDIS_QUERYTIMEOUTEXCEPTION`），实测无负载正文。
- 依赖安全与许可证：无效 NVD API Key 外部阻塞仍在（既有 R-04，交接单已如实标注），本验收**不宣称依赖 CVE 审计通过**；许可证清单未纳入本批。
- Agent 工具授权、人工审批、失败兜底和审计（如适用）：本批无 Agent 功能变更，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| 无产品缺陷 | — | 本轮未发现可复现的产品功能/权限/数据/迁移缺陷 | — | — | 上述全部 PASS 证据 | — |
| R-04（既有） | 一般/外部阻塞 | 依赖 CVE 审计无有效 NVD Key | 运行依赖审计脚本返回 403/404 或 Invalid API Key | 不能形成最新漏洞结论 | `HC-HARDEN-001-REVERIFY-2026-12-04.md`、本交接单 | 提供 NVD 官网签发的有效 UUID Key 后单独重验，不覆盖本报告 |
| R-05（既有） | 一般 | 完整备份恢复回滚未演练 | 本批只做 schema/代码引用核对 | 生产回滚 RTO 未知 | 交接单回滚章节 | 生产候选阶段用真实备份演练 |
| R-25（本次） | 一般 | Redis 恢复后事件发布存在指数退避与订阅恢复延迟 | 离线发送后立刻查询：观测首次发布约 15.6s、双实例订阅约 16.9s | 跨实例实时投递可能延迟；REST 游标仍是最终补偿 | observer JSON | 验收/运维判定恢复应以 NUMSUB 与 Outbox 状态为准，不以固定短超时判定失败 |
| R-26（本次） | 一般 | 生产容量、RPO/RTO、多实例真实公网部署未验证 | 本批为本地双实例与开发容量 | 不构成生产吞吐/灾备承诺 | 交接单已知风险 | 进入生产发布前压测与灾备演练 |
| R-12（既有） | 一般 | 需求工作簿 P0 与本批分期范围张力 | 对照工作簿与本批非目标 | 后续范围需人工确认 | 历史报告沿用 | 规划 EP-12 时逐项确认 |

说明：验收过程中出现 3 类探针脚本适配问题（设备 ID 长度规则、Outbox 幂等键实际为 `event_type:messageId:userId` 复合格式、恢复判定过早），均为验收脚本测试数据/断言修正，已重跑通过，不计为产品缺陷；详见对应日志与 observer 时间线。

## 发布建议

- 是否允许进入下一阶段：是（仅限进入生产候选准备；生产发布仍需补齐 NVD 依赖审计、备份恢复演练和容量/灾备验证）
- 必须修复项：无阻断项。
- 可接受风险及批准人：R-04、R-05、R-12 沿用既有风险台账；R-25、R-26 为本批新增一般风险，由发布负责人确认接受。
- 重验范围：若提供有效 NVD Key，仅重跑依赖审计与许可证评审并另建报告；若正式回滚演练或生产压测完成，另建专项报告。不得覆盖本报告或任何历史报告。
