# HC-NIGHT-20261211 Android 企业发现与隐私安全开发交接（UX463–UX510）

## 交付标识

- 需求名称：Android 企业发现与隐私安全
- 需求版本：UX463–UX510
- Git 分支：`master`
- Commit/hash：基线 `e023a3eab0e9688b927306e24fddadf660681324`，本批未提交
- 交接时间：2026-12-12（Asia/Shanghai）
- 开发者：Codex

## 交付范围

- Android 企业统一搜索聚合联系人、群聊、已授权消息与已授权文件；消息和文件结果继续由既有服务端接口逐资源校验可见范围。
- 用户通知偏好支持跨午夜免打扰、个人正文预览请求和消息/群协作/审批/文件/考勤分类降噪。
- 企业通知正文预览策略优先；服务端在有效预览关闭时从通知响应移除正文，而不是仅由客户端隐藏。
- 企业管理员可配置敏感页面截图/录屏保护和动态水印，修改必须使用 `CONFIRM_PRIVACY_POLICY` 并写审计。
- Android 仅在审批详情、受控文件详情等敏感详情页设置 `FLAG_SECURE`，退出详情立即清除；普通页面保持可截图。
- 动态水印仅包含企业名、成员显示名和分钟时间，不包含 UUID、令牌、消息正文或文件内容。

## 实现范围

- 已实现：统一搜索、个人通知偏好、企业隐私策略优先、通知响应正文裁剪、敏感页面保护、动态水印、迁移与接口契约。
- 明确未实现：云端录屏检测、OCR、内容审查、端到端加密以及 Web 聊天主端扩展。
- 关键设计决定：统一搜索只并行调用既有授权接口；截图保护只覆盖敏感详情页；有效正文预览由服务端计算。
- 变更模块：Android app、notification、collaboration、V31、OpenAPI 与 Web 管理策略面板。

## 关键实现

- 数据库迁移：`V31__notification_and_screen_privacy_policies.sql`。
- 服务端：`NotificationPreferenceService`、`NotificationController`、消息隐私策略扩展。
- Android：`ProfileScreen.kt`、`SensitiveWatermark.kt`、`HaoChatApp.kt`、`MessageDiscoveryScreen.kt`。
- Web 管理：`/chat` 中的企业消息与隐私策略面板；Web 仍不是主要聊天客户端。
- API 契约：`src/main/resources/static/openapi/haochat-v1.yaml`。

## 权限与安全

- 个人通知偏好严格按 `tenant_id + user_id` 隔离。
- 企业策略读取和修改仅企业管理员可用；个人无法绕过企业关闭正文预览。
- 系统通知保持私密锁屏可见性；应用内通知正文由服务端有效策略裁剪。
- 敏感页面保护不覆盖普通会话、通讯录和工作台，以保留用户迭代截图能力。
- 未记录搜索关键词、通知正文、令牌、密码或文件内容到新日志。

## 迁移与回滚

- V31 连续追加，未修改 V1–V30。
- V30→V31 增量升级默认启用敏感截图保护和动态水印；既有企业消息策略兼容。
- 回滚代码不删除用户通知偏好；正式数据回滚依赖升级前备份，禁止篡改 Flyway 历史。

## 验证证据

- 服务端聚焦与迁移测试日志：`F:\HaoChat-LocalData\logs\codex-20261211-external-group`。
- Android 聚焦测试与后续全量质量证据：同目录日志及 `F:\HaoChat-LocalData\test-results`。
- 交付前应确认 Android app 全量、core-sync、Lint、6/6 安全闸门、服务端聚焦、V30→V31 增量迁移及 `git diff --check` 均通过。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android app 全量 | `:app:testDebugUnitTest` | PASS，220 项 | `F:\HaoChat-LocalData\logs\codex-20261211-external-group\ux463-app-all.log` |
| core-sync 全量 | `:core-sync:test` | PASS，11 项 | `F:\HaoChat-LocalData\logs\codex-20261211-external-group\ux463-core-all.log` |
| 服务端接口与迁移 | Maven 聚焦测试 | PASS | `F:\HaoChat-LocalData\logs\codex-20261211-external-group\privacy-focused-tests.log` |
| Android Lint | `:app:lintDebug` | PASS，0 Error / 7 Warning | `F:\HaoChat-LocalData\logs\codex-20261211-external-group\ux463-lint.log` |
| Android 静态安全 | 6 项质量闸门 | PASS，6/6 | `F:\HaoChat-LocalData\test-results\ux367-ux510-quality-gates-final2` |

## 兼容说明

- `GET /api/v1/notifications/preference` 只追加隐私策略字段，旧客户端可忽略。
- 通知 `bodyPreview` 继续允许为空；企业或个人关闭预览时服务端返回空值。
- 消息策略 PUT 新增隐私字段和确认词，管理页面已同步升级。

## 禁止事项

- 本批未生成 APK、未安装、未提交、未推送、未发布生产。
- 不修改历史 WorkBuddy 报告、用户审核记录、原始需求或既有迁移。

## 已知风险与验收重点

- Android 动态水印和截图保护已由状态与展示测试覆盖，仍建议验收方在模拟器进入/退出审批详情和文件详情，确认系统最近任务缩略图、截图与返回普通页面后的恢复行为。
- 统一搜索复用现有授权接口并行聚合，没有新增跨模块直查；验收需关注外部联系人隐藏字段、无文件权限和退出群聊后的反向搜索。
- 本批不生成 APK；如需设备视觉验收，应由用户后续明确要求后再构建安装，并记录源码对应关系。
