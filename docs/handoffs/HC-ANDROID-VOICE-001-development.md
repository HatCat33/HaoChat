# HC-ANDROID-VOICE-001 开发交接单

## 交付标识

- 需求名称：Android 单聊/群聊语音消息闭环与 RTC 契约边界
- 需求版本：2026-12-13
- Git 分支：`master`（未提交）
- Commit/hash：无；按要求未 commit/push
- 交接时间：2026-12-13（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- Android：按需麦克风权限、AAC/MPEG-4 录音、1–60 秒限制、取消/停止、确认前试听/重录/取消、上传发送重试、PREVIEW 短票据下载、播放互斥、未听状态、失败反馈和私有缓存清理。
- Android 生命周期补齐：直接切换单聊/群聊目标时取消旧录音并清除旧会话未发送草稿；应用启动清理超过 24 小时的异常遗留私有录音草稿，播放缓存仍按 24 小时/50 MB 淘汰。
- 服务端：单聊/群聊 `VOICE`、音频媒体/5 MB/时长限制、成员/禁言/拉黑/租户/文件 FORWARD 权限、clientMessageId 幂等、序号/Outbox/已读游标、按用户已听幂等和审计。
- 数据与契约：V37、空库和 V36→V37 测试、OpenAPI 语音发送/已听/字段/错误、Web 识别与受控播放。
- RTC：`Call`/`Participant`/`MediaSession`、状态机、信令 v1、功能开关和禁用适配器；明确未实现实时通话。
- 明确未实现：倍速播放、实时一对一通话、会议、WebRTC/TURN、录制、计费和付费供应商接入。
- 主要文件：`VoiceMessageMediaController.kt`、`MainViewModel.kt`、`ChatScreen.kt`、消息/群服务及控制器、V37、OpenAPI、Web chat、`com.haochat.rtc`、ADR-0003。

## 权限与数据

- 服务端授权点：所有语音写入和已听操作校验身份、租户和会话成员；群发送额外校验禁言，单聊校验拉黑关系。
- 文件权限：发送前要求上传者具有 `FORWARD`；会话授权后接收者仅通过短期 `PREVIEW` 票据播放，不生成公开 URL。
- 多租户隔离：会话、消息、文件和已听查询均绑定 tenant；跨租户对象按不可见语义拒绝。
- 审计事件：`DIRECT_VOICE_MESSAGE_SENT/HEARD`、`GROUP_VOICE_MESSAGE_SENT/HEARD`，以及既有文件上传、票据和权限审计；不记录音频内容。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 语音流程/迁移聚焦 | `-Dtest=VoiceMessageFlowTest,VoiceMessageIncrementalMigrationTest test`（JDK 21） | PASS，4 项 | `F:\HaoChat-LocalData\iterations\2026-12-13-product-voice\maven-voice-focused.log`（最终摘要亦见全量日志） |
| 服务端全量 | `mvnw.cmd verify`（JDK 21） | PASS，146 项、0 failure/error，BUILD SUCCESS | `F:\HaoChat-LocalData\iterations\2026-12-13-product-voice\maven-verify.log` |
| Android 编译/单测/core-sync/Lint | `:app:compileDebugKotlin :app:testDebugUnitTest :core-sync:test :app:lintDebug` | PASS；app 242 项、core-sync 11 项、Lint 0 error/8 warning | `F:\HaoChat-LocalData\iterations\2026-12-13-product-voice\android-final-gates-final.log` |
| Web 页面契约 | `DirectMessagingApiTest#chatPageUsesLoginAndSafeTextRendering` | PASS，1 项 | `F:\HaoChat-LocalData\iterations\2026-12-13-product-voice\web-voice-page-contract.log` |
| OpenAPI | PyYAML 解析并检查版本/paths/schemas/语音路径 | PASS；3.1.0、52 paths、10 schemas、4/4 语音路径 | `F:\HaoChat-LocalData\iterations\2026-12-13-product-voice\openapi-check-final.log` |
| 完整性/敏感扫描 | `git diff --check`、禁止文件和凭据形态扫描 | PASS；diff 无错误，禁止文件 0，凭据形态 0 | 同目录 `git-diff-check-postfix.log`、`forbidden-files-scan-postfix.log`、`credential-shape-scan-postfix.log` |

## 部署、迁移与回滚

- 配置：`HAOCHAT_RTC_ENABLED=false`、`HAOCHAT_RTC_SIGNALING_VERSION=v1`、`HAOCHAT_RTC_MEDIA_ADAPTER=disabled-simulation`；默认配置不会签发媒体会话。
- 数据迁移：备份后从 V36 执行 V37；完整步骤见 `docs/VOICE_MESSAGE_MIGRATION_AND_ROLLBACK.md`。
- 向后兼容：TEXT/FILE 契约保留；新增响应字段可选。旧客户端可能只能通用展示 VOICE，灰度前需最低版本策略。
- 回滚：不得修改 Flyway 历史；完整回滚使用升级前数据库/文件备份和旧应用版本。不能在仍存在 VOICE 数据时直接回退到不识别 VOICE 的 V36 代码。
- 预期影响：迁移会重建消息类型检查约束，生产需按实际表规模演练锁等待。

## 已知风险

- 未覆盖项及原因：按用户要求未打 APK、未安装设备，未取得真实麦克风录音、系统永久拒绝路径和硬件播放器运行证据；Web 也未做浏览器人工播放。
- 依赖安全：未新增第三方依赖；新鲜 NVD/CVE 审计沿用既有 `BLOCKED_FRESH_NVD_UPDATE`，不能宣称生产安全审计通过。
- 报告观察：全量测试和构建均通过，但并行 Web 聚焦测试曾共同写入 Maven `target`，把 `DirectMessagingApiTest` 的全类 7 项 XML 覆盖为单项 XML，并使 JaCoCo 对 `DirectMessagingService$Confirmation` 提示执行数据/类文件不匹配。最终 146 项结论以 `maven-verify.log` 控制台汇总为准；当前 Surefire XML 合计和该类覆盖率数字不作为验收证据。
- RTC：只有供应商中立契约和默认拒绝适配器，实时通话仍属于后续 EP-16/17。
- 需要验收方重点验证：跨租户/非成员/禁言/拉黑、首次与永久拒绝文案、上传成功后发送失败重试、连续切换播放、离开会话释放、V36→V37 和留存清理。
