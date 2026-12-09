# HC-RELIABILITY-001 开发交接单

## 交付标识

- 需求名称：多实例实时分发与持久 Outbox
- 需求版本：1.0
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-04（Asia/Shanghai）
- 开发者：Codex
- 当前状态：WorkBuddy 于 2026-12-04 独立验收 PASS，产品缺陷与阻断项均为 0；未提交、未推送、未发布生产

## 实现范围

- 新增 V29 `realtime_outbox_events`，保存版本化事件、租户、目标用户、幂等键、状态、尝试次数、下次重试、租约、安全失败码和发布时间。
- `RealtimePublisher` 成为跨模块公开端口；单聊、群聊和应用内通知在业务事务中写入 Outbox，不直接依赖 WebSocket 实现。
- 中继采用有限批次、`FOR UPDATE SKIP LOCKED` 和有期限租约抢占；失败按 1–256 秒指数退避，过期锁可由其他实例接管。
- Redis Pub/Sub 负责跨实例广播；每个实例仅向租户和用户均匹配的本机连接投递，消费者按事件 ID 做 10,000 条有界去重。
- 事务提交后保留本机降级投递；Redis 离线时事件持久保留并重试，Redis 恢复后订阅与发布无需重启应用即可恢复。
- 单个 WebSocket 连接发送失败不影响同用户其他连接；日志仅记录事件 ID 和安全失败码，不记录事件负载。
- 保持 REST 游标同步、既有事件类型和客户端协议兼容；WebSocket 仍不是唯一可靠来源。

明确未实现：移动端、Windows 客户端、音视频、Webhook、机器人、消息队列拆分和生产发布均不在本次范围。

## 权限与数据

- Outbox 事件包含明确的 `tenant_id` 与 `target_user_id`，目标用户外键同时绑定租户；订阅后仍由本机 Gateway 二次匹配租户和用户。
- `group`、`notification` 只依赖 `messaging.api.RealtimePublisher`，不查询或修改 Outbox 内部表。
- V29 为扩展式迁移，未修改 V1–V28；业务表与 Outbox 使用同一 Spring 事务传播。
- 不新增文件权限或高风险业务动作；既有身份、租户、角色和数据范围检查保持不变。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据 |
|---|---|---|---|
| 相关自动化 | Java 21，Outbox/Redis/Gateway 相关测试 | PASS，10 项，0 失败、0 跳过 | Maven Surefire 输出 |
| 全量回归 | `mvnw.cmd -B verify` | PASS，118 项，0 失败、0 错误、0 跳过，`BUILD SUCCESS` | `target/surefire-reports/`、`target/site/jacoco/` |
| 全新迁移 | V1–V29 空 PostgreSQL | PASS，29 个迁移 | `DatabaseMigrationTest` 与全量输出 |
| 增量迁移 | V28 基线升级 V29 | PASS，仅新增 V29，原 28 条历史不变 | `RealtimeOutboxIncrementalMigrationTest` |
| 事务与并发 | 回滚、幂等、排他抢占、过期锁接管、失败重排 | PASS | `RealtimeOutboxIntegrationTest`、`RealtimeOutboxRelayTest` |
| 多实例语义 | 双实例订阅模拟、目标用户/租户过滤、重复广播去重 | PASS | `RealtimeRedisSubscriberTest`、`MessagingRealtimeGatewayTest` |
| 三账号浏览器 | `Verify-HaoChatThreeAccountBrowser.mjs` | PASS，8/8 | 三账号群创建、消息、角色、退出、转让、解散流程 |
| Redis 真实故障 | Redis 离线启动应用，离线发送，再启动 Redis | PASS | 应用离线可启动；两条事件 `PENDING` 且安全失败码；恢复后订阅数 1、两条均 `PUBLISHED`、失败码清空 |
| 日志脱敏 | 使用唯一消息标记检查应用日志 | PASS | 日志未出现消息正文标记 |

## 配置、容量与监控

- `HAOCHAT_REALTIME_ENABLED`：实时 Outbox 与 Redis 订阅开关，默认开启。
- `HAOCHAT_INSTANCE_ID`：实例唯一标识；多实例不得重复。
- `HAOCHAT_REALTIME_CHANNEL`：所有实例共享的版本化 Redis 通道。
- `HAOCHAT_OUTBOX_POLL_DELAY_MS`：轮询间隔，默认 500 毫秒。
- `HAOCHAT_OUTBOX_BATCH_SIZE`：单批数量，默认 100，代码上限 500。
- `HAOCHAT_OUTBOX_LOCK_DURATION`：租约，默认 30 秒，代码下限 5 秒。
- 本机事件去重集合上限 10,000；客户端断线或进程重启后的最终补偿仍依赖 REST 游标。
- 指标：`haochat.realtime.outbox.pending`、`retrying`、`expired_locks`、`published`、`failed`。
- Redis 健康状态由 Actuator 暴露；Redis 离线时应用业务服务可启动，但整体健康状态会明确报告依赖不可用。

## 部署、迁移与回滚

1. 升级前备份 PostgreSQL，并确认所有实例使用同一数据库、Redis 和通道、不同实例 ID。
2. 新版本首次启动由 Flyway 只追加 V29；不修改或伪造 Flyway 历史。
3. 先灰度一个实例并观察积压、重试、过期锁和失败计数，再扩到其他实例。
4. 发生回滚时停止新版本实例，恢复升级前数据库备份后启动旧版本。V29 是独立扩展表，旧代码不会读取，但正式回滚仍以已验证备份恢复为准。
5. 不得在运行中直接删除待处理 Outbox、手工改为 `PUBLISHED` 或修改 V1–V29 文件。

## 已知风险与验收重点

- 当前验证是开发/本地容量，不构成生产吞吐、RPO/RTO 或灾备承诺；生产候选阶段仍需压测和备份恢复演练。
- 全量测试关闭多个 Spring/Testcontainers 上下文时出现临时数据库连接池清理告警，并在退出阶段由 Surefire 清理测试 JVM；最终测试汇总为 118 项全通过且构建返回成功。验收方可关注测试资源关闭时序，但该告警未造成测试或构建失败。
- Redis Pub/Sub 不保存广播历史，可靠性由 PostgreSQL Outbox 重试和客户端 REST 游标补偿共同保证。
- 用户提供的本地 Key 已安全载入并调用 NVD 官方接口，但被判定 `Invalid API Key`；依赖 CVE 审计仍是外部环境 `BLOCKED`，本交付不得据此宣称依赖安全通过。
- 请 WorkBuddy 重点复验：事务原子性、幂等与锁接管、真实 Redis 启动离线/运行中故障/恢复、多实例租户隔离、V28→V29 以及日志不含负载。
