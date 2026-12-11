# HC-DAY-20261210-ANDROID-MOBILE-CHAT-UX199-UX210 开发交接单

## 交付标识

- 需求名称：Android 手机端消息首页与群聊交互深化
- 需求版本：v1.0（UX199–UX210）
- Git 分支：`master`
- Commit/hash：`b8ecb20284bd08456c803a5fe91bdd749287bbb0`（工作区增量，未提交、未推送）
- 交接时间：2026-12-10 01:05（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：
  - 消息首页摘要改为紧凑的未读/置顶层级，明确企业消息与服务端权限语义。
  - 审批、考勤、文件、公告入口改为横向紧凑入口，保留既有待办与待确认数量来源。
  - 五类会话筛选改为可横向浏览的胶囊选择，继续复用同一数量、筛选和空状态模型。
  - 会话行减少卡片间隙与装饰高度，保留头像、内部群、草稿、时间、未读、置顶、免打扰层级。
  - 单聊和群聊头部增加现有“查找当前聊天”入口；仅群聊增加“群详情”入口。
  - 群消息长文本可用宽度增加，同时保留非本人头像/姓名与本人右侧布局。
  - 重要消息将“收到/回复”置于独立操作区，确认入口仍由既有 `directMessageActions` 决定。
  - 群聊快捷工具选中状态增加轮廓；输入框仅在接近 4000 字上限时显示计数，并使用明确发送按钮。
  - 悬浮底栏压缩无效高度，保留安全区、四个主入口、选中胶囊和宽屏侧栏边界。
- 明确未实现：
  - 未新增投票、会议、音视频、通话、群签到、水印相机或虚假在线/已读能力。
  - 未修改 Web `/chat`；参考图片仅用于 Android 手机端信息层级。
  - 未生成 APK、安装包、生产签名，未进行真机/模拟器视觉验收。
- 关键设计决定：
  - 所有新增入口只调用 `MainViewModel` 已存在意图；服务端仍是身份、租户、资源和动作权限最终权威。
  - 重要消息确认只在现有动作模型返回 `CONFIRM` 时出现；客户端不推导或伪造回执。
  - 展示文案、头部动作和字符计数阈值放在纯展示模型，便于自动化验证。
- 变更文件/模块：
  - `ConversationScreen.kt`、`ConversationPresentation.kt`
  - `ChatScreen.kt`、`ChatComponents.kt`、`MessageCollaborationPresentation.kt`
  - `AdaptivePresentation.kt`、`HaoChatDesignSystem.kt`
  - 对应 Android 单元测试及本批验收/交接文档

## 权限与数据

- 受影响角色和数据范围：所有 Android 登录用户的展示层；页面只呈现当前会话与服务端已授权数据。
- 服务端授权点：未修改；消息确认、回复、文件、群详情和搜索继续走既有 API 与服务端校验。
- 文件查看/编辑/删除/下载/转发/外发等权限：未修改；客户端快捷入口不授予任何文件权限。
- 多租户隔离方式：未修改；访问令牌会话和服务端租户上下文仍为最终边界。
- 审计事件：未新增；既有重要消息确认、文件访问与群动作审计保持不变。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 定向单元测试与编译 | 4 个受影响测试类的 `:app:testDebugUnitTest` | PASS | `F:\HaoChat-LocalData\logs\codex-20261210-mobile-iteration\ux199-ux210-targeted-tests.log` |
| Android 全量单元测试 | `:app:testDebugUnitTest :core-sync:test` | PASS；app 177、core-sync 11，0 失败/错误/跳过 | `...\ux199-ux210-app-tests.log`、`...\ux199-ux210-test-summary.txt` |
| Android Lint | `:app:lintDebug` | PASS；0 Error、7 个已审核 Warning | `...\ux199-ux210-lint.log`、`...\ux199-ux210-lint-summary.txt` |
| 空白与补丁检查 | `git diff --check` | PASS；仅 LF/CRLF 工作区提示 | `...\ux199-ux210-diff-check.log` |
| 服务端/API/迁移边界 | 核对本批变更路径 | PASS；无 Java 服务端、Flyway、Web `/chat` 变更 | `...\all-changed-files.txt` |
| 端到端/设备视觉 | 未执行 | 未执行；用户要求开发阶段不反复打包 | WorkBuddy/用户验收时集中执行 |

## 部署、迁移与回滚

- 配置变化：无。
- 数据迁移步骤：无；未新增或修改 Flyway。
- 向后兼容：复用既有 ViewModel 意图、REST/WebSocket 契约和展示模型字段。
- 回滚步骤：回退本批 Android UI、纯展示模型、测试与本批文档。
- 预期停机或影响：无服务端停机；本批未部署、未发布。

## 已知风险

- 已知问题：本批尚未由 WorkBuddy 独立验收，不得表述为正式产品 PASS。
- 未覆盖项及原因：未生成 APK、未做设备视觉与 TalkBack 人工走查，遵守开发阶段集中验证要求。
- 需要验收方重点验证：360dp 窄屏首屏密度、深色主题、群聊长文本、重要消息确认后状态、输入法弹出时工具带与发送区。
- 需要人工决策：无；不构成生产候选或发布批准。
