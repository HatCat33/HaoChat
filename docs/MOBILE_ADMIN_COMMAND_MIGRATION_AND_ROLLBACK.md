# 移动管理命令 V43 迁移与回滚

## 变更与兼容

- `V43__mobile_admin_idempotency.sql` 在 V42 后连续追加 `identity_lifecycle_commands`、`rtc_tenant_policy_commands` 与 `governance_alert_commands`，分别由 identity、rtc 与 governance 模块拥有。
- 三表只保存租户、操作者、幂等键、请求 SHA-256 指纹、目标/动作或完成时间；不保存密码、令牌、消息/文件/文档正文、SDP、ICE 或媒体内容。
- 既有成员生命周期请求仍可不提供 `idempotencyKey`，保持旧客户端兼容；Android 移动管理始终提供。既有浏览器 RTC 策略端点不变，移动 RTC 策略端点强制幂等键。
- 成员生命周期、RTC 策略和风险告警处置的相同租户、操作者、幂等键与请求只执行一次；同键用于不同请求返回 409。事务失败会回滚预留，不留下伪完成记录。

## 部署

1. 在维护流程中完成升级前数据库备份并记录恢复点。
2. 使用当前 Maven/Flyway 正常执行连续 V43；禁止修改 V1–V42 或手工编辑 `flyway_schema_history`。
3. 验证三张命令表、复合外键和唯一主键，执行成员生命周期、RTC 策略、风险告警重复请求与同键异参冲突回归。
4. 验证 OpenAPI、Android 契约、移动投影限流/分页/审计和应用 readiness 后再开放移动高风险动作。

## 回滚

- 首选先关闭 Android 成员生命周期与 RTC 策略编辑入口并回退应用；保留 V43 表和 Flyway 历史供审计与前滚恢复。
- 不执行 DROP、不删除命令事实、不把数据库伪装成 V42。若必须回退数据库，只能恢复 V43 前的完整备份，并按变更审批处理恢复点后的业务数据损失。
- 回滚不得放松租户/角色/可信设备校验、原因/确认词、审计或 RTC fail-closed 边界。
