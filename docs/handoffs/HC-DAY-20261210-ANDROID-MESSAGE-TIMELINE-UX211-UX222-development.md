# HC-DAY-20261210-ANDROID-MESSAGE-TIMELINE-UX211-UX222 开发交接单

## 交付标识

- 需求名称：Android 群聊消息时间线与阅读连续性
- 需求版本：v1.0（UX211–UX222）
- Git 分支：`master`
- Commit/hash：`b8ecb20284bd08456c803a5fe91bdd749287bbb0`（工作区增量，未提交、未推送）
- 交接时间：2026-12-10 01:35（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：
  - 同一发送者、同日、相邻序号、5 分钟内的连续普通文本形成视觉组，后续消息省略重复头像和姓名。
  - 发送者/日期/序号变化，重要、文件、回复和撤回消息强制打断视觉组。
  - 日期分隔改为独立胶囊，继续按服务端序号与设备时区计算。
  - 群消息长文本保持稳定最大宽度；撤回消息使用低强调系统状态卡片。
  - 重要状态与确认进度不再在消息标题和底部元信息重复展示。
  - “回到最新”改为“回到最新消息”，不伪造未读条数。
  - 回复引用显示可见发送者姓名；缺失、撤回、文件和不可用内容安全回退。
  - 消息气泡增加独立读屏语义；即使视觉分组省略头像，仍可识别发送者、类型、重要、回复和编辑状态。
- 明确未实现：未新增已读回执、在线人数、输入中状态、表情回应、投票、会议或音视频。
- 关键设计决定：消息分组是纯展示推导，不改变消息模型、游标、顺序、未读或服务端状态。
- 变更文件/模块：`ChatPresentation.kt`、`ChatScreen.kt`、`ChatComponents.kt`、`ReplyPresentation.kt`、`AccessibilityPresentation.kt`、`MessageCollaborationPresentation.kt` 及对应测试。

## 权限与数据

- 受影响角色和数据范围：Android 当前会话的可见消息；不扩大数据范围。
- 服务端授权点：未修改；所有消息协作、文件和群操作继续由服务端校验。
- 文件动作权限：未修改。
- 多租户隔离方式：未修改；客户端只展示当前授权会话数据。
- 审计事件：未新增或修改。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 分组定向测试 | Chat/MessageCollaboration 测试类 | PASS | `F:\HaoChat-LocalData\logs\codex-20261210-mobile-iteration\ux211-ux222-targeted-tests.log` |
| Android 全量单元测试 | `:app:testDebugUnitTest :core-sync:test` | PASS；app 182、core-sync 11，0 失败/错误/跳过 | `...\ux211-ux222-full-tests.log`、`...\ux211-ux222-test-summary.txt` |
| Android Lint | `:app:lintDebug` | PASS；0 Error、7 Warning | `...\ux211-ux222-lint.log`、`...\ux211-ux222-lint-summary.txt` |
| 空白检查 | `git diff --check` | PASS；仅 LF/CRLF 提示 | `...\ux211-ux222-diff-check-final.log` |
| 设备视觉 | 未执行 | 未执行；集中留给最终合并验收 | 无 APK/安装动作 |

## 部署、迁移与回滚

- 配置变化：无。
- 数据迁移步骤：无。
- 向后兼容：消息分组只读取既有字段；无法解析时间时安全降级为不分组。
- 回滚步骤：回退本批 Android 时间线、展示模型、测试与文档。
- 预期停机或影响：无；未部署、未发布。

## 已知风险

- 已知问题：尚未由 WorkBuddy 独立验收。
- 未覆盖项及原因：设备视觉、TalkBack 人工走查和 API 26–33 运行矩阵留待集中验收。
- 需要验收方重点验证：跨午夜、长文本、大字体、深色主题、输入法弹出后回到最新按钮位置。
- 需要人工决策：无。
