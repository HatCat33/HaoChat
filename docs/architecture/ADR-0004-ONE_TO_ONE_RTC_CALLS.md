# ADR-0004：一对一 RTC 呼叫状态、可靠信令与可部署媒体边界

- 状态：Accepted
- 日期：2026-12-13
- 需求：HC-RTC-CALL-001
- 继承：ADR-0003-SUPPLIER_NEUTRAL_RTC

## 决策

1. RTC 仍属于模块化单体中的独立 `rtc` 边界，拥有 `rtc_calls`、参与者、命令、事件、信令和租户策略表；其他模块不得直接访问这些表。
2. 一对一通话绑定既有单聊会话，只允许同租户、有效成员、单聊参与者和未拉黑关系。身份、租户、可信设备、租户策略和具体动作全部在服务端校验。
3. 呼叫使用单调 `version` 和事件 `sequence`。所有写命令携带 `expectedVersion` 与租户/用户范围幂等键；重复返回持久结果，旧版本返回 409，过期信令返回 410。
4. 信令复用既有事务 Outbox 与 WebSocket 一次性票据通道，契约为 `rtc.signaling.v1`。WebSocket 只负责低延迟推送，REST 呼叫查询与持久事件是恢复依据。
5. SDP/ICE 内容只保存在 RTC 私有信令表，限制 64 KiB 和 120 秒有效期；通用审计只记录类型、序号、版本和参与身份，不记录正文。
6. 媒体适配器保持供应商中立。`disabled` 默认拒绝；`webrtc-ice-v1` 只签发短期 STUN/TURN 配置，应用服务不转发媒体包，不向客户端返回 coturn 共享密钥。
7. TURN 采用可自托管 coturn，不绑定付费 SaaS。生产要求公网域名、受信任 TLS、UDP/TCP/TLS 回退、容量监控、密钥轮换和多实例可用性。
8. Android 先交付完整呼叫状态/UI、权限、音频焦点和安全降级边界。未引入未经独立许可证/CVE 验证的二进制 WebRTC SDK；没有真实媒体引擎时不得调用 `connected` 或显示接通。
9. 企业管理端只配置本租户开关、范围、容量、超时和只读审计，不提供 Web 通话客户端。

## 状态机

`INVITING -> RINGING -> CONNECTING -> CONNECTED -> RECONNECTING -> CONNECTED`。

终态为 `REJECTED`、`CANCELLED`、`BUSY`、`TIMED_OUT`、`ENDED`、`FAILED`。接听设备通过行锁和 `accepted_device_id` 决胜；其他设备收到 `RTC_ANSWERED_ELSEWHERE`。

## 失败语义

- `RTC_FEATURE_DISABLED`：企业未启用。
- `RTC_PEER_OFFLINE`：对端没有有效可信设备会话。
- `RTC_USER_BUSY` / `RTC_CAPACITY_EXCEEDED`：忙线或租户容量满。
- `RTC_VERSION_CONFLICT` / `RTC_STATE_CONFLICT`：过期或乱序命令。
- `RTC_SIGNAL_EXPIRED` / `RTC_SIGNAL_TOO_LARGE`：过期或超限信令。
- `RTC_MEDIA_DISABLED` / `RTC_MEDIA_UNAVAILABLE`：租户未允许或部署配置不完整。
- `RTC_ANSWERED_ELSEWHERE`：多设备竞争失败。

## 数据、兼容与回滚

V38 只新增表、约束和索引，并为已有租户插入默认关闭策略；V1–V37 不变。旧客户端不调用 RTC API，不受影响。回滚采用升级前数据库备份恢复或保留 V38 表并关闭策略；禁止手工删除 Flyway 历史。若需要物理删除，必须停机、确认无 V38 数据依赖并通过独立维护脚本按外键逆序处理。

## 后果

优点是呼叫控制、审计、恢复和媒体部署边界可独立验收，且不锁定供应商。代价是生产媒体可用性依赖外部 TURN/TLS/网络与未来经审计的 Android WebRTC 引擎；这些资源未提供时只能验收安全拒绝，不能宣称媒体端到端通过。
