# HC-NIGHT-20261212-ANDROID-CONTROLLED-DELIVERY-UX703-UX750 开发交接单

## 交付标识

- 需求名称：Android 企业群受控强制触达
- 需求版本：GRP-008 / UX703–UX750
- Git 分支：master
- Commit/hash：未提交工作区，基线 `e023a3eab0e9688b927306e24fddadf660681324`
- 交接时间：2026-12-12（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：群重要通知授权、必填业务原因、当前群固定范围、10 分钟 3 条限频、全员通知、确认统计、Android 权限入口和发起确认页、单聊绕过拒绝、审计与契约测试。
- 明确未实现：电话/短信升级、第三方推送供应商、跨企业广播、自动系统私聊、生产发布。
- 关键设计决定：复用既有重要消息确认事实，不新增重复消息模型；通过服务端参数和授权收紧为 GRP-008 受控能力。
- 变更模块：`group`、`messaging`、Android 聊天编排/API/展示、OpenAPI、测试和交接。

## 权限与数据

- 受影响角色和数据范围：群主/管理员可发起，企业管理员在本人所在群可发起；普通群成员仅接收和确认；范围固定当前活动群。
- 服务端授权点：发起角色、业务原因、活动群成员和确认可见性均由服务端校验；单聊强制路径统一拒绝。
- 多租户隔离方式：沿用群成员和消息查询的 `tenant_id`、活动群、成员关系边界。
- 审计事件：既有发送/确认事件加 `GROUP_CONTROLLED_IMPORTANT_SENT`，元数据记录原因与接收人数。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 服务端编译 | Maven compile | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-group-collection\controlled-delivery-compile2.log` |
| 服务端聚焦测试 | GroupApiTest + DirectMessagingApiTest | PASS；含角色、原因、确认详情、单聊拒绝和 10 分钟限频 | `F:\HaoChat-LocalData\logs\codex-20261212-controlled-delivery\server-focused3.log`；`server-focused4.log` |
| Android app 测试 | `:app:testDebugUnitTest` | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-controlled-delivery\android-focused2.log` |
| 企业管理员权限对齐回归 | 服务端企业管理员群成员路径 + Android 入口展示模型 | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\controlled-delivery-permission-fix-server3.log`；`controlled-delivery-permission-fix-android2.log` |
| 整晚合并回归 | 服务端 33 项；最终 Android app 229 项、core-sync 11 项 | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\server-regression1.log`；`android-regression2.log` |
| Lint 与 Android 安全闸门 | `:app:lintDebug` + 六项质量闸门 | PASS；Lint 0 Error，闸门 6/6 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\android-lint-final1.log`；`F:\HaoChat-LocalData\test-results\night-20261212-final-gates2` |

## 部署、迁移与回滚

- 配置/迁移变化：无。
- 向后兼容：普通群消息不要求原因；只有 `important=true` 进入受控路径；单聊不再接受重要标记。
- 回滚步骤：回退应用代码，保留既有重要消息确认和审计数据。
- 预期停机或影响：无数据库迁移，无历史数据回填。

## 已知风险

- 本批只覆盖应用内实时消息和通知，不承诺设备离线时的系统级推送到达。
- 当前限频为固定的同一发起人/同一群 10 分钟 3 条；若需企业级自定义配额，应单独增加策略配置和治理后台闭环。
- WorkBuddy 应重点验证普通成员伪造参数、单聊 `important=true`、原因缺失、发送者自确认及普通成员待确认详情隔离。
