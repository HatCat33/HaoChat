# ADR 0003 供应商中立 RTC 与信令边界

- 状态：已接受
- 日期：2026-12-13
- 需求：`HC-ANDROID-VOICE-001`

## 决策

HaoChat 的实时音视频能力以供应商中立的 `Call`、`Participant`、`MediaSession` 和版本化信令信封为领域边界。业务模块、Android 页面和权限判断不得依赖某家 RTC SDK、房间号格式、Token 格式或计费模型。

本需求只建立架构与契约边界，不实现实时通话。`haochat.rtc.enabled` 默认 `false`，`DisabledRtcMediaAdapter` 始终拒绝签发可连接媒体会话；即使打开边界开关，也只能用于后续受控开发，不代表媒体链路可用。

## 领域模型

- `Call`：租户内一次呼叫事实，包含发起人、状态、单调递增版本、创建与超时信息。
- `Participant`：用户和设备维度参与状态；多设备竞争由服务端选择唯一接听设备，其他设备进入终态。
- `MediaSession`：由适配器按参与人和媒体类型签发的短期连接引用；不能作为授权依据，服务端仍需校验租户、成员、动作和呼叫状态。
- `SignalingEnvelope v1`：包含 `eventId`、`callId`、`sequence`、`idempotencyKey`、操作者、发生/过期时间和最小载荷；接收端按事件 ID 去重并按 sequence 处理乱序。

## 呼叫状态机

```text
CREATED -> INVITING -> RINGING -> CONNECTING -> CONNECTED -> ENDED
                         |            |             |
                         v            v             v
                      REJECTED      FAILED       RECONNECTING
                         ^                          |    |
CREATED/INVITING --------+                          +--> CONNECTED
    |        |                                       +--> FAILED
    v        v
CANCELLED  TIMED_OUT
```

`REJECTED`、`CANCELLED`、`TIMED_OUT`、`ENDED`、`FAILED` 是终态，终态事件重复到达必须幂等。状态变化必须使用当前版本条件更新，过期信令不得复活终态呼叫。

## 权限、审计与失败语义

- 创建、邀请、接听、拒绝、取消、挂断和媒体升级分别授权；模型输出、客户端按钮和供应商 Token 均不能代替服务端授权。
- 每次执行记录租户、操作者、设备、动作、呼叫 ID、信令版本、审批（如适用）、结果、耗时和追踪 ID，不记录媒体内容或供应商密钥。
- 超时、离线、重复、乱序和适配器失败必须返回明确状态，可重试动作使用幂等键；不可恢复失败进入安全终态并允许转人工。

## 供应商切换与回退

未来适配器只能实现 `RtcMediaAdapter`，供应商配置与密钥由部署环境提供，不进入业务表、日志或客户端。切换供应商不修改 Call 状态机和信令 v1；灰度按租户功能开关执行。适配器异常时停止签发新会话，已有通话按适配器能力结束或降级，不能静默切换导致双会话或重复计费。

## 非目标

本 ADR 不宣称已实现 WebRTC、TURN、一对一通话、多人会议、屏幕共享、录制、计费或任何付费供应商接入。语音消息是受控文件消息，与 RTC 媒体会话相互独立。
