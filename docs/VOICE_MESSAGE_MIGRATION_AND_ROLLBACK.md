# HC-ANDROID-VOICE-001 迁移、兼容与回滚

## 迁移范围

- Flyway `V37__voice_messages_and_rtc_foundation.sql` 为 `direct_messages`、`group_messages` 增加可空 `voice_duration_seconds`，并将消息类型扩展为 `TEXT`、`FILE`、`VOICE`。
- `VOICE` 数据库约束要求 `content IS NULL`、`file_id IS NOT NULL`、时长为 1–60 秒；TEXT/FILE 既有约束保持兼容。
- 新增 `voice_message_heard_receipts`，以租户、会话类型、消息和用户记录独立已听事实；不存储音频内容。
- RTC 领域契约和默认关闭适配器不创建数据库表，也不签发可连接媒体会话。

## 部署与升级

1. 升级前完成 PostgreSQL 备份并确认可恢复，记录当前 Flyway 版本和应用版本。
2. 先部署支持可选语音字段的服务端，再执行 Flyway；服务启动会从空库执行 V1–V37，或从 V36 增量执行 V37。
3. 保持 `HAOCHAT_RTC_ENABLED=false` 和 `HAOCHAT_RTC_MEDIA_ADAPTER=disabled-simulation`。语音消息不依赖 RTC 开关。
4. Android 与 Web 可按客户端节奏升级；旧客户端继续处理 TEXT/FILE，未知 VOICE 消息可能只能显示通用占位，因此生产灰度前应确认最低客户端版本策略。
5. 升级后验证单聊/群聊发送、短票据 PREVIEW、已听幂等、跨租户/非成员拒绝和留存清理。

## 向后兼容

- `voiceDurationSeconds`、`heardByMe` 为响应可选扩展；既有 TEXT/FILE 请求和响应字段未删除。
- 语音继续复用安全文件模块和既有 `file_id`，不引入公开对象 URL或旁路存储。
- 搜索仍只检索 TEXT 正文；收藏、引用和转发对 VOICE 使用“语音消息”或受控占位，不复制音频正文或绕过原会话权限。
- 留存清理对非文本消息保持 `content=NULL`，只写撤回时间，避免违反 V37 类型约束。

## 回滚

- V37 已执行后不得修改、重命名或删除 Flyway 历史，也不手工回退 schema 版本。
- 应用代码需要回退时，先停止 VOICE 写入和 Android 语音入口；由于旧服务端不了解 `VOICE`，不能在仍存在语音数据时直接回退到 V36 代码。
- 完整回滚使用升级前备份恢复数据库、文件存储和对应应用版本；恢复后重新校验 Flyway 为 V36、消息序号和文件权限一致。
- 若只需紧急止血，保留 V37 schema，关闭客户端入口并部署仍能读取 VOICE 的当前兼容版本；不得删除语音行或已听回执制造“回滚”。

## 数据影响与停机

- V37 对两张消息表增加列并重建检查约束，生产执行前应在同规模副本演练锁等待时间。
- 当前测试覆盖空库 V1–V37 和真实 PostgreSQL V36→V37 增量升级；生产停机窗口由实际消息表规模和备份恢复演练决定，本文不虚报固定零停机。
