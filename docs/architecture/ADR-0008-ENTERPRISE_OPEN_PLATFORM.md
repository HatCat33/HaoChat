# ADR 0008 企业开放平台边界

- 状态：已接受
- 日期：2026-12-16
- 需求：`HC-OPEN-PLATFORM-001`

## 背景

批准需求 `PLG-002` 要求版本化 API、Webhook、机器人、签名、幂等、重试、死信、限流、IP/应用范围控制和密钥轮换。开放能力会放大越权、跨租户、凭据泄露和 SSRF 风险，因此不能复用人类会话，也不能让机器人或 Webhook 直接访问业务表。

## 决策

新增 `com.haochat.integration` 模块作为开放平台唯一入口，采用应用端口与 `integration.infrastructure` JDBC 实现。V42 归属该模块；其他模块不得访问其内部表。

1. 人类租户管理员只管理当前租户应用台账。应用机器身份使用 `HaoChat-App` 短期令牌，与人类 `Bearer` 会话分离；授权同时校验应用/凭据状态、有效期、tenant、显式 scope、动作、资源、IP 及 Redis 应用/租户双层限流，默认拒绝；Redis 短时不可用时仅作有界进程内降级并告警。
2. client secret 和 Webhook signing secret 只在创建/轮换响应显示一次。应用凭据只保存 BCrypt 强哈希；Webhook 密钥从部署级主密钥和订阅/version 派生，数据库只保存验证哈希，轮换递增签名版本且旧 secret 立即失效，历史接口永不返回 secret。
3. Webhook 事件使用 v1 信封、允许清单、HMAC-SHA256 时间戳/nonce/签名、幂等键、有界超时、指数退避、attempt 历史和死信。生产地址只允许 HTTPS 公网；每次尝试重新解析 DNS，拒绝私网等非公网地址且禁止 redirect。
4. 机器人是 identity owner 创建的 `BOT` 用户投影，带 `[Bot]` 人类可见标识。开放平台只编排安装和幂等；发送纯文本必须调用 `DirectMessagingService` 或 `GroupService` 公开端口，不能查询/写消息或群内部表。文件、外发、高风险动作及自治 Agent 不在此决策范围。
5. 开放平台审计独立保存 actor kind、应用、目标、请求 ID、来源 IP 和脱敏 metadata；不保存凭据、令牌、签名、消息/文件正文或响应正文。

## 后果与兼容

- 现有人类 API 和客户端保持兼容。V42 只添加表和 `identity_type` 默认 `HUMAN`；旧数据无需回填操作。
- 生产启用投递依赖 DNS、可信 TLS/CA、网络出口策略和至少 32 字节签名主密钥。默认 `webhooks.enabled=false`，缺配置 fail closed。
- 本批仅是 EP-18 开放平台基础。私有化部署、容量/安全/许可证、备份恢复、RPO/RTO 和候选版冻结仍是后续独立闭环。
