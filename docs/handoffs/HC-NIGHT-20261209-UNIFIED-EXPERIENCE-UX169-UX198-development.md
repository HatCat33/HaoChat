# HC-NIGHT-20261209-UNIFIED-EXPERIENCE-UX169-UX198 开发交接单

## 交付标识

- 需求名称：Android 与 Web 管理端统一企业协作体验及移动端结构治理
- 需求版本：v1.0（UX169–UX198）
- Git 分支：`master`
- 开发基线：`b8ecb20284bd08456c803a5fe91bdd749287bbb0`
- 工作区状态：本批尚未提交、未推送、未发布
- 交接时间：2026-12-10 00:40（Asia/Shanghai）
- 开发者：Codex
- 验收条件：`docs/acceptance/HC-NIGHT-20261209-UNIFIED-EXPERIENCE-UX169-UX198.md`

## 实现范围

### 已实现

- Android 消息首页使用紧凑企业身份与连接状态；五类会话筛选、数量、结果和空状态由同一展示模型生成。
- 窄屏主导航升级为带安全区、圆角、阴影和选中胶囊的悬浮底栏；600dp 及以上继续使用导航侧栏。
- 会话卡可直接辨认头像、内部群、最近消息、时间、未读、置顶、免打扰和草稿状态。
- 单聊/群聊头部、群成员身份、消息发送者、本人/他人/重要消息卡、重要确认语义、快捷工具带及输入区统一升级；全部动作复用现有 ViewModel/API。
- 建立 `HaoChatDesignSystem.kt` 与统一主题；工作台、通讯录、个人中心、设备、审批、考勤、文件、通知和公告接入一致页面壳、摘要卡和操作层级。
- 将会话、聊天、通讯录、工作台、个人中心、设备、审批、考勤、文件、通知和公告从超大应用文件拆分；`HaoChatApp.kt` 当前 259 行，仅保留应用壳、登录、主页路由和栏目标题。
- 文件传输共同边界迁入 `FileTransferSupport.kt`，保留上传/预览/下载大小限制、受控缓存目录与 FileProvider 临时授权。
- Web 治理、组织与考勤页面接入 `/assets/haochat-design.css`，统一响应式、深色偏好、卡片、表单和状态层级。
- Web 组织管理复用 `/chat` 的 `sessionStorage` 会话；无会话或无权限时明确拒绝，且不将令牌写入 URL、日志、`localStorage` 或 DOM 文本。
- 修复结构拆分后 Android 存储安全扫描的真实源码定位，以及多份历史 Debug DEX 导致的敏感信息闸门误判。

### 明确未实现

- 未新增投票、日程、会议、音视频、群签到或第三方品牌素材。
- 未修改服务端 API、数据库、Flyway、角色、租户隔离、消息可靠性、文件动作授权或审计策略。
- 未改造 Web `/chat` 页面；该页面包含登录、刷新令牌、WebSocket 和游标同步，本批没有扩大为浏览器聊天重构范围。
- 未生成或安装 APK/安装包，未生成生产签名，未发布生产，未推送远程仓库。

### 关键设计决定

- 页面只调用 `MainViewModel` 的公开意图方法与展示模型；身份、租户、角色、资源范围和具体动作权限继续由服务端最终校验。
- 视觉参考只提取信息层级和交互形式，不复制第三方名称、商标、图标、插画、字体或专有素材。
- 共用设计组件不持有权限或网络逻辑；文件支持层只施加本机流量/存储边界，不扩大任何文件权限。
- 为避免破坏可靠消息同步，本批 Web 只统一管理、组织和考勤工作台，不触碰 `/chat` 可靠消息代码。
- 集中验证代替每个样式变更后的重复全量测试；最终仍执行完整 Android 单测、Lint 与相关安全闸门。

### 主要变更文件/模块

- Android 应用壳与状态：`MainViewModel.kt`、`HaoChatApp.kt`、`Theme.kt`。
- Android 新页面与设计：`HaoChatDesignSystem.kt`、`ConversationScreen.kt`、`ChatScreen.kt`、`ChatComponents.kt`、`DirectoryScreen.kt`、`WorkbenchScreen.kt`、`ProfileScreen.kt`、`DeviceSecurityScreen.kt`、`ApprovalCenterScreen.kt`、`AttendanceCenterScreen.kt`、`FileLibraryScreen.kt`、`NotificationCenterScreen.kt`、`AnnouncementCenterScreen.kt`、`FileTransferSupport.kt`、`WorkspacePresentationModels.kt`。
- Android 展示模型测试：`AdaptivePresentationTest.kt`、`ConversationPresentationTest.kt`。
- Web：`static/assets/haochat-design.css`、`admin/governance.html`、`admin/organization.html`、`attendance/index.html`。
- Web 回归测试：`GovernanceApiTest.java`、`OrganizationApiTest.java`。
- 质量工具：`Test-HaoChatAndroidSecretLogging.ps1`、`Test-HaoChatAndroidStorageSecurity.ps1`。
- 文档：`STRUCTURE.md`、`docs/SESSION_HANDOFF.md`、本验收单与本交接单。

## 权限与数据

- 受影响角色和数据范围：仅改变现有角色可见页面的展示层；没有新增角色、授权范围或本地绕过路径。
- 服务端授权点：所有消息、群管理、审批、考勤、文件、设备、组织和治理动作继续调用既有服务端接口并接受服务端授权结果。
- 文件权限：查看元数据、预览、下载、上传版本、编辑、转发、分享、删除、恢复和管理权限仍分别由服务端决定；移动端不会根据按钮可见性自行授权。
- 多租户隔离：未改变；令牌会话仍绑定企业身份，组织与治理接口继续执行租户及数据范围校验。
- 审计事件：未改变或减少；高风险治理操作仍保留原因、确认词/二次确认与服务端审计。
- 敏感数据：未新增日志输出；令牌不进入 URL、DOM 文本或仓库文件，本地长期会话继续使用 Android Keystore 加密。

## 验证记录

完整日志：`F:\HaoChat-LocalData\logs`；结构化证据：`F:\HaoChat-LocalData\test-results`。这些目录位于仓库外，不应提交。

| 检查项 | 执行方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android 全量单元测试 | `:core-sync:test :app:testDebugUnitTest`（离线、F 盘 Gradle 缓存） | PASS；app 175 + core-sync 11，共 186 项，0 失败/错误/跳过 | `logs/20261210-android-full-unit-tests.log` |
| 受影响 Android 编译/单测/Lint/DEX | `:app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:dexBuilderDebug` | PASS | `logs/20261210-android-compile-lint-dex-rerun.log` |
| Android Lint | `:app:lintDebug` + 基线闸门 | PASS；0 Error、7 个已审核 Warning、0 violation | `logs/20261210-android-lint.log`；`test-results/quality-rerun-20261210/lint` |
| Manifest 安全 | `Test-HaoChatAndroidManifestSecurity.ps1` | PASS；18 条权限、33 条组件、0 violation | `test-results/android-quality-gates-20261210/manifest` |
| 敏感信息与调试输出 | `Test-HaoChatAndroidSecretLogging.ps1` | PASS；0 finding | `test-results/quality-rerun-20261210/secret` |
| 本机存储/FileProvider | `Test-HaoChatAndroidStorageSecurity.ps1` | PASS；0 finding | `test-results/quality-rerun-20261210/storage` |
| Web 组织与治理接口 | Maven 定向执行 `OrganizationApiTest`、`GovernanceApiTest` | PASS；6 项、0 失败 | `logs/20261209-batch4-web-focused.log` |
| Web 静态安全 | 扫描 `localStorage`、`eval`、URL 令牌和动态 `innerHTML` | PASS；未发现违规 | `logs/20261209-batch4-web-static-scan.log`（同批证据） |
| 页面拆分定向编译 | 聊天、审批、考勤、文件、通知和公告逐批 Kotlin 编译/测试 | PASS | `logs/20261209-*extraction*.log`、`logs/20261210-*-offline-validation*.log` |
| Git 空白检查 | `git diff --check` | 最终交付前重跑 | `logs/20261210-final-diff-check.log` |

### 质量总入口说明

`Invoke-HaoChatAndroidQualityGates.ps1` 首次集中重跑时，Lint、SecretLogging、StorageSecurity 和 AcceptancePack 显示 FAIL：

- Lint 为本批新增的真实 `ModifierParameter` 警告，已修复并复验 PASS。
- SecretLogging 选中了此前使用 `127.0.0.1` 的陈旧 Debug DEX，已改为与当前 `BuildConfig` 地址匹配后复验 PASS。
- StorageSecurity 仍只扫描拆分前的 `HaoChatApp.kt`，已改为检查真实 `FileTransferSupport.kt` 后复验 PASS。
- AcceptancePack 只验证历史 UX91–UX168 的 13 个需求 ID 是否仍逐一出现在“最新会话交接”中；本文件按项目规则只保留最新状态，因此不会伪造旧索引。该工具本身已由 WorkBuddy 于 2026-12-09 独立验收 PASS，本批不修改历史结论。

## 部署、迁移与回滚

- 配置变化：无服务端或生产配置变化；Android Debug API 地址机制未改变。
- 数据迁移步骤：无数据库、Flyway、持久化格式或 API 契约变化，不需要迁移。
- 向后兼容：现有服务端与会话数据兼容；页面继续使用既有模型和 API。
- 回滚步骤：回退本批 Android UI/展示模型、Web HTML/CSS、质量工具和文档；无需修改数据或 Flyway 历史。
- 预期停机或影响：无。本批未部署，回滚不涉及停机。

## 已知风险

- WorkBuddy 尚未对 UX169–UX198 做独立产品验收；开发自测不能代替正式结论。
- 本批未打包/安装 APK，也未做设备端最终视觉回归；这是遵循用户“开发阶段不要反复打包”的要求，验收方应在需要时使用现有 Android 启动流程查看。
- API 26–33 完整设备证据、NVD Key 官方无效及既有生产候选风险未因本批关闭。
- `/chat` 页面仍使用旧视觉；这是可靠消息链路风险控制下的明确非目标，不影响本批管理工作台范围。
- Android 若干独立页面仍有 700–850 行，但已从 4,700 行应用壳拆出并形成清晰页面边界；后续应在业务变化驱动时再按子区块拆分，避免无目的重构。

## 验收方重点

- 360dp–599dp 悬浮底栏、600dp+ 导航侧栏，以及大字体和系统导航安全区。
- 五类会话筛选、内部群标识、消息发送者层级、重要消息确认及发送单飞。
- 工作台、通讯录、个人中心、审批、考勤、文件、通知、公告与设备页的一致视觉及现有动作可用性。
- 组织页的浏览器会话复用、无会话/无权限拒绝、令牌不泄漏和普通成员只读范围。
- 管理端窄屏、深色偏好和高风险确认/审计语义未弱化。
