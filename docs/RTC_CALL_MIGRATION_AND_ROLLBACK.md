# HC-RTC-CALL-001 迁移、兼容与回滚

## 迁移

V38 只新增 `rtc_tenant_policies`、`rtc_calls`、`rtc_call_participants`、`rtc_call_commands`、`rtc_call_events` 和 `rtc_signaling_messages` 及索引/约束，不修改 V1–V37。已有租户插入默认关闭策略，旧客户端和既有消息路径不受影响。

上线前必须：

1. 对 PostgreSQL 做可恢复备份并记录恢复点。
2. 在与生产同版本的副本执行 V37→V38 和应用启动。
3. 确认所有租户 `enabled=false`、`media_enabled=false`。
4. 确认索引创建时长、磁盘余量和 Flyway 历史版本 38。
5. 部署代码后先保持环境适配器 `disabled`，完成 TURN/TLS 验证再按租户灰度启用。

## 兼容

- 服务端 API 全部新增于 `/api/v1/rtc` 与 `/api/v1/admin/enterprise/rtc`。
- 实时事件新增 `rtc.call.*` 和 `rtc.signal.v1`；旧客户端忽略未知事件。
- `rtc.signaling.v1` 不覆盖升级，后续版本必须并行兼容或显式协商。
- Android 未获得媒体会话时只显示失败，不写入 `CONNECTED`。

## 回滚

首选回滚为：关闭所有租户 RTC 策略、将 `HAOCHAT_RTC_ADAPTER=disabled`、回退应用版本并保留 V38 表，避免破坏已产生审计记录。

如果必须回到 V37 数据形态，需停机并从升级前备份恢复。Flyway 不提供自动 down migration；禁止删除 `flyway_schema_history` 第 38 行或直接修改历史迁移。物理删除 V38 表只能在确认无需保留通话审计并经过审批后，由独立维护脚本按 `rtc_signaling_messages`、`rtc_call_events`、`rtc_call_commands`、`rtc_call_participants`、`rtc_calls`、`rtc_tenant_policies` 逆序处理。

## 数据保留

SDP/ICE 信令是短期敏感运行数据，应按 `expires_at` 清理；通话元数据与审计按企业留存政策管理。清理任务不得删除仍处于活动状态的呼叫，也不得把信令正文复制到通用日志或审计元数据。
