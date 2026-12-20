# HC-OPEN-PLATFORM-001 验收条件

## 基本信息

- 需求名称：EP-18 企业开放平台基础
- 需求版本：`HC-OPEN-PLATFORM-001`
- 需求来源：批准工作簿 `PLG-002`、工程规范“API 与 Webhook / API 规范 / 领域事件”，以及用户 2026-12-16 明确授权范围
- 计划验收日期：2026-12-16 后由 WorkBuddy 独立验收

## 范围

- 本次包含：租户内应用/客户端台账、一次性凭据、机器认证、显式 scope、应用与租户限流、IP 边界、签名 Webhook 订阅/投递/重试/死信/重放、受控文本机器人、企业 Web 配置与只读审计、V42 增量迁移、OpenAPI 和事件契约。
- 本次不包含：插件运行时/市场、自治 Agent、文件/语音/视频/外发/资金/审批执行、跨租户应用、公共互联网部署、生产 TLS/DNS、移动端开放平台管理、私有化部署/压测/灾备等 EP-18 后续生产候选工作。
- 依赖与前置条件：`HC-DOC-COLLAB-001-FIX01` 后续 WorkBuddy 报告已 PASS；本次由用户明确授权继续。Webhook 真实公网 E2E 需要生产 DNS、受信 TLS 和可审计网络出口，本地验收只使用受控测试接收器。

## 角色与权限矩阵

| 角色/身份 | 租户范围 | 允许动作 | 默认拒绝 |
|---|---|---|---|
| 租户管理员（人类会话） | 当前租户 | 应用创建/列表、scope/status、凭据轮换/撤销、订阅/投递/死信/安全重放、机器人安装/移除、只读审计 | 跨租户、读取历史 secret、以机器人发送业务消息 |
| 应用机器身份 | 凭据所属租户与应用 | 仅显式 scope 对应的版本化开放 API；受 IP、状态、凭据、资源安装与限流约束 | 人类后台、未声明 scope、文件/外发/高风险动作、跨租户 |
| 机器人身份 | 应用绑定的受控 bot | 仅向显式安装且仍有权限的单聊/群发送纯文本 | 未安装/已移除目标、文件/语音/重要消息/外部动作、成员管理 |
| 普通成员 | 当前租户 | 在既有客户端看到消息的人类可见机器人标识 | 开放平台配置与凭据操作 |

## 可验证的验收条件

### 应用、凭据与机器认证

1. 租户管理员可创建带 owner、display name、allowlisted scopes、每应用限流和 IP allowlist 的应用；应用 ID 唯一且所有读写按当前租户过滤。
2. 创建和轮换凭据只在当次响应显示一次 secret；数据库只保存强自适应哈希，列表、详情、日志、审计和后续接口均不能恢复或返回 secret。
3. 应用状态支持 ACTIVE、SUSPENDED、REVOKED；凭据有 ACTIVE、REVOKED、EXPIRED 语义。停用/撤销/过期立即拒绝新机器认证，稳定返回 401。
4. 机器认证与人类 Bearer 会话使用不同认证类型和上下文；机器令牌不能访问人类后台，人类令牌不能冒充应用 scope。
5. 服务端同时校验应用状态、凭据状态/有效期、tenant/app、scope、action、resource 和 IP；未声明或超出 allowlist 的 scope、未知动作与跨租户资源默认拒绝。
6. 每应用和每租户限制均生效，429 带稳定 `OPEN_PLATFORM_RATE_LIMITED`、`Retry-After`、请求 ID 和限流响应头；认证成功更新不含 secret 的 last-used 时间/IP 元数据。

### Webhook

7. 订阅只接受版本化 allowlisted event type；事件信封包含 eventId、eventType、eventVersion、tenantId、occurredAt、correlationId、idempotencyKey 和最小必要 payload。
8. 回调只允许 HTTPS；DNS/IP 解析必须拒绝 loopback、link-local、site-local/private、multicast、unspecified 和其他非公网地址，重定向关闭，并在每次投递前重新解析以限制 DNS rebinding/SSRF。
9. 每次投递使用 HMAC-SHA256，并发送时间戳、随机 nonce、签名版本、签名和幂等键；签名基于规范化 `timestamp + nonce + raw body`。测试向量能验证正确签名、错误签名、过期时间戳与 nonce 重放拒绝。
10. 投递使用有限连接/响应超时和响应体上限；仅 2xx 算成功，不能伪造成功。失败按有界指数退避重试，保存每次 attempt 的时间、状态码/失败码、耗时，达到上限进入 DEAD_LETTER。
11. 管理员可查看投递/尝试/死信并执行安全手动 replay；replay 产生新的 delivery/idempotency key、保留原关联、需要目标仍有效且通过 SSRF 校验，并写审计。
12. 日志、审计和 attempt 历史不包含应用 secret、Webhook 签名 secret、签名 header、令牌、消息/文件正文或完整回调响应体。

### 受控机器人

13. 租户管理员可将一个应用绑定为可识别 bot，并显式安装到本租户单聊会话或群；安装前验证管理员权限、资源租户和 bot 绑定。
14. 机器调用仅在 `bot.text.send` scope、应用/凭据有效、目标仍安装且当前 bot 被允许时，通过 `messaging`/`group` 公开端口发送不超过 4000 字的纯文本；不直接访问其内部表。
15. 相同应用、目标和幂等键重复请求只产生一条消息并返回同一结果；机器人发送受应用/租户限流并记录请求 ID 和脱敏审计。
16. 未安装、跨租户、安装移除后、缺 scope 或目标权限撤销均失败；不允许文件、外发、成员管理、重要消息或任何自治 Agent 行为。
17. 返回及既有客户端消息模型包含人类可见的 bot marker/发送者类型，普通成员可区分机器人消息与人类消息。

### 企业 Web、契约、迁移和运维

18. 企业 Web 仅提供应用列表/创建、一次性 secret 结果、scope/status/rotate/revoke、订阅/投递/死信/replay、机器人安装和只读审计；所有授权仍由服务端执行。
19. OpenAPI 明确机器认证、scope、稳定错误、限流、幂等、Webhook 与 bot 契约；事件 YAML 可独立解析并包含签名/重放规则和兼容说明。
20. V42 是 V1-V41 后的唯一连续迁移，V1-V41 不变；空库和 V41 增量迁移均可验证。回滚保留 V42 数据并回退应用/禁用开放平台，不手工修改 Flyway 历史。
21. 配置默认安全关闭真实投递；生产启用需要 HTTPS/DNS/出口策略、可信 CA、超时/重试/并发和签名主密钥等显式配置，缺失配置 fail closed。
22. 自动化覆盖正向、未认证、跨租户、过期/撤销凭据、缺少/超额 scope、secret 不可回读、签名向量、时间戳/重放、SSRF/私网拒绝、重试/死信/replay、重复幂等、bot 未安装/移除及审计脱敏。

## 反向与异常测试

- 无权限用户：普通成员不能管理应用、订阅、凭据、机器人安装或 replay。
- 跨租户/跨组织：应用、凭据、订阅、投递、bot 安装和目标资源都不能跨租户读取或执行。
- 重复请求与幂等：bot 发送、事件入队、Webhook delivery/replay 均有服务端唯一键与稳定结果。
- 乱序、超时、断网和恢复：Webhook 非 2xx/超时进入退避，达到上限死信；恢复后仅由安全 replay 或到期 retry 重投。
- 非法输入与超限：非法 scope/event type/CIDR/URL、过长文本、超限请求返回稳定 400/403/429。
- 外部依赖失败：DNS/TLS/连接/响应失败不能标成功；默认关闭时明确失败且可审计。
- 数据迁移与回滚：验证 V1-V42 连续、V41→V42 增量和配置关闭后的应用回退策略。

## 完成标准

- 代码、聚焦/全量测试、V42、OpenAPI/事件契约、ADR、配置/迁移/回滚说明、STRUCTURE、双份项目计划、企业 Web、开发交接和最终 SESSION_HANDOFF 齐全。
- 执行 `git diff --check`、迁移连续性、YAML 解析、凭据与禁用产物扫描；仓库内本轮生成的 target/build/APK/AAB/log 清理完成且不影响开发前用户数据。
- 不 commit、push、publish、deploy、打包 APK/AAB 或安装设备；公网 Webhook、生产 TLS/DNS 和 Android 真机不声明完成。
