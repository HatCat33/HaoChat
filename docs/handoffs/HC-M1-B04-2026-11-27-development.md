# HC-M1-B04 开发交接单

## 交付标识

- 需求名称：单聊可靠闭环
- 需求版本：HC-M1-B04
- Git 分支：当前工作区
- Commit/hash：无；项目尚无初始提交，Codex 未经授权不创建 commit
- 交接时间：2026-11-27 12:15（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：单聊会话创建/列表、文本消息发送、`clientMessageId` 幂等、会话连续序号、未读计数、单聊已读和按游标分页增量同步。
- 已实现：一次性短期 WebSocket 票据、实时消息推送、断线自动重连与离线循环补偿；停用账号后 REST 令牌失效且已有实时连接主动断开。
- 已实现：`/chat` Web 内测入口，支持企业代码/账号/密码登录、查找同事、打开会话、发送、未读已读和实时接收；令牌仅存 `sessionStorage`，动态内容使用 `textContent`。
- 明确未实现：群聊、非文本消息、文件、撤回编辑、搜索、客户端多端 UI、系统通知和音视频通话。
- 关键设计决定：REST 负责可靠写入与游标同步，WebSocket 只负责低延迟通知；断线后以服务端序号补齐；不在 WebSocket URL 放访问令牌。
- 变更模块：`messaging`、身份访问令牌解析与停用事件、V4 数据库迁移、聊天静态页面、审核启动脚本和相关测试。

## 接口清单

- `GET/POST /api/v1/messaging/conversations`：会话列表与创建单聊。
- `GET/POST /api/v1/messaging/conversations/{id}/messages`：游标同步与幂等发送。
- `POST /api/v1/messaging/conversations/{id}/read`：推进已读游标。
- `POST /api/v1/messaging/realtime-ticket`：签发 60 秒一次性连接票据。
- `/ws/messaging?ticket=...`：单聊实时事件连接；票据消费后立即失效。
- `/chat`：Web 用户端内测入口，`/` 转发到该页面。

## 权限与数据

- 受影响角色和范围：所属租户内的启用成员；只有单聊成员可以读取、发送和标记已读。
- 服务端授权点：创建会话、消息列表、发送、已读、票据签发和 WebSocket 握手均校验身份、租户、启用状态与会话成员关系。
- 文件权限：本批没有开放文件能力，未改变文件查看、编辑、删除、下载、转发、外发、分享和恢复权限。
- 多租户隔离：所有会话、成员、消息和票据均带 `tenant_id`；跨租户和非成员访问返回不可见或拒绝，自动化反向测试覆盖。
- 审计事件：`DIRECT_CONVERSATION_OPENED`、`DIRECT_MESSAGE_SENT`、`DIRECT_MESSAGES_READ`；事件不写入消息正文。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 完整构建与回归 | Java 21 下执行 `mvnw.cmd verify` | PASS：27 项，0 失败、0 错误、0 跳过 | `target/surefire-reports/TEST-*.xml` |
| 消息可靠性 | 重复消息 ID、并发序号、游标同步、跨租户/非成员、票据过期与复用 | PASS：领域集成测试 5 项 | `TEST-com.haochat.messaging.DirectMessagingFlowTest.xml` |
| HTTP 与实时接口 | REST 主流程、空白/超长拒绝、真实 WebSocket 推送、票据复用、停用断连、页面安全 | PASS：接口测试 5 项 | `TEST-com.haochat.messaging.DirectMessagingApiTest.xml` |
| 数据库迁移 | 全新 PostgreSQL 17.7 执行 V1-V4 | PASS：4 个迁移成功 | `TEST-com.haochat.migration.DatabaseMigrationTest.xml` |
| 真实端到端冒烟 | 一键启动、两账号登录、查找成员、建会话、发送/接收、未读与已读 | PASS：健康 UP、页面 200、消息收到、未读归零 | `target/user-review/haochat.out.log` |
| 敏感日志检查 | 搜索临时密码、访问令牌和刷新令牌 | PASS：0 个匹配 | `target/user-review/haochat.out.log`、`haochat.err.log` |

## 部署、迁移与回滚

- 配置变化：无新增生产环境变量；审核脚本可用 `-CreateDemoAccounts` 创建仅本机使用的随机临时账号。
- 数据迁移：应用启动自动执行 `V4__direct_messaging.sql`，创建单聊会话、成员游标、消息和实时票据表及约束/索引。
- 向后兼容：V4 只新增表；既有身份和组织接口保持兼容。首页由技术默认页调整为聊天页。
- 回滚：停止新版本并回退应用；若 V4 已写入业务数据，恢复升级前数据库备份，禁止手工篡改 Flyway 历史。
- 预期影响：本地迁移和回归通过；生产前仍需在数据副本执行迁移耗时与恢复演练。

## 已知风险

- 当前仅提供浏览器单会话内测体验，跨设备推送、移动/桌面客户端和大规模长连接容量尚未验证。
- 会话历史采用向前增量游标，正式产品还需补充分页查看更早历史和搜索能力。
- 未执行在线 CVE/许可证扫描、长连接压测、断网设备矩阵和生产备份恢复演练。
- 需要 WorkBuddy 重点验证：幂等、并发顺序、超过 200 条离线补齐、票据不可复用、停用断连、跨租户不可见、页面脚本注入防护和日志脱敏。
- 需要人工决策：无；本交付等待 WorkBuddy 独立验收，`PASS` 且用户审核通过前不得进入 M1-B05。
