# HaoChat 监控与告警 Runbook

## 1. 数据安全与访问边界

Prometheus 只抓取 `/actuator/prometheus`，使用仓库外独立 Bearer token。指标只使用 `subsystem`、`outcome`、`dependency` 等有界标签，不记录 tenant/user/file/message ID、文件名、token、请求/响应正文、消息或文档内容。请求 ID只进入响应头与结构化日志，来访值限制为 128 个安全字符。

Admin Web 在本需求中保持只读。备份、恢复、重放、删除、导出和升级不能从页面触发。

## 2. 仪表板

`deploy/private/observability/dashboard.json` 提供 API p50/p95/p99、5xx、数据库池、Outbox/Webhook、备份年龄和 RTC 控制失败视图。容量基准是 100 并发、25 RPS；超出基准时趋势只能作为观察，不能当容量保证。

## 3. 告警映射

| Runbook | 告警 | 首要检查 | 安全处置与升级 |
|---|---|---|---|
| HC-OPS-01 | ApplicationDown | 容器状态、startup/readiness、最近配置医生结果 | 停止扩容/升级；保留日志；配置或依赖未恢复前不反复重启 |
| HC-OPS-02 | ApiErrorRateHigh | 5xx 比例、关联 request ID、DB/Redis 健康 | 关闭新变更；不要记录/导出正文；持续 15 分钟升级值班负责人 |
| HC-OPS-03 | ApiP95LatencyHigh | p50/p95/p99、CPU/内存、Hikari、Outbox | 限制非必要流量；不得删除积压；持续 30 分钟升级容量负责人 |
| HC-OPS-04 | DatabasePoolNearCapacity/Timeouts | active/max、timeout、数据库连接与慢查询 | 暂停批处理和升级；确认连接泄漏后再调整池；超时为 critical |
| HC-OPS-05 | DependencyUnavailable | `dependency=postgresql/redis`、readiness | DB 不可用停止写流量；Redis 丢失允许数据库主路径，观察 Outbox |
| HC-OPS-06 | RealtimeOutboxBacklog | pending/retrying/expired locks、Redis、实例 ID | 修依赖与实例冲突；不得手改 `PUBLISHED` 或删除 Outbox |
| HC-OPS-07 | FileDocumentErrors | 文件卷可写/余量、权限、外部 Office 状态 | 余量不足时停止上传；不得移动未知租户文件；Office 失败保持关闭 |
| HC-OPS-08 | WebhookRetries/DeadLetters | DNS/TLS/出口、订阅状态、attempt 安全失败码 | 暂停投递或订阅；replay 必须人工确认且不复制正文到日志 |
| HC-OPS-09 | RtcControlFailures | RTC/会议策略、适配器和 TURN/TLS | 关闭媒体开关，保持基本消息；不静默切换供应商或重复计费 |
| HC-OPS-10 | BackupMissingOrStale | manifest/checksum、备份调度、外部加密/KMS | 立即执行受控备份并验证；超过 25h 升级数据负责人，禁止删旧备份 |

所有处置记录 UTC/本地时间、request/correlation ID、操作者、变更、结果和回滚点，不记录秘密或业务内容。告警恢复不等同于根因关闭；需附验证证据。

## 4. 解析与复验

运行 `Test-HaoChatOperationsAssets.ps1` 解析 Compose、Prometheus、告警和 dashboard，并验证 V1-V44 连续。Prometheus 可用 `promtool check config` 和 `promtool check rules` 复验；若环境没有 promtool，可用固定 Prometheus 镜像执行相同检查。无 token 请求 metrics 必须为 404，正确 token 才能返回指标。

## 实时中继认领与回写

HC-IM-OUTBOX-022 起 locked_by 包含实例名前 83 个字符和独立批次 UUID。haochat.realtime.outbox.published 只统计数据库已确认的发布，failed 统计发送异常和无订阅者。lease.lost 与 write.failed 使用相同的 haochat.realtime.outbox 前缀，分别记录过期或已转交的认领、数据库结果写入失败。一次失败可能同时计入多个指标。观察增量和积压时核对数据库连接、Redis 延迟、每批耗时和租约长度。先恢复依赖，必要时减小单批量；禁止手改消息状态。锁过期后原 ID 可能再次发送，消费端仍须去重。回退前等在途批次耗尽或租约到期，保留 V29 及后续迁移。
