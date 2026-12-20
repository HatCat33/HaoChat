# HC-ANDROID-UI-REPLICA-001 独立验收报告

## 结论摘要

- 最终结论：**FAIL**
- 需求名称与版本：HC-ANDROID-UI-REPLICA-001（Android 消息首页/会话列表/悬浮导航/群聊/输入区/主题视觉重构，无版本号）
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（master，最新提交 `feat: archive Android UX169-UX366 iteration`）；工作区不干净，129 项已跟踪修改 + 大量未跟踪文件，详见"资料与范围"
- 验收时间：2026-12-12 16:07–16:20（GMT+8）
- 验收者：WorkBuddy（独立验收，`haochat-acceptance-reviewer` 角色，只读）
- 环境：
  - JDK：项目自带 Temurin 21.0.13.1+2（`F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2`）；系统默认 JDK 17 不满足构建
  - Gradle Wrapper 9.6.0（腾讯云镜像，`gradle-wrapper.properties`）
  - Android SDK：`E:\download\Programming\Android_Sdk`（`clients/android/local.properties`）
  - 模拟器：emulator-5554，Android API 34（Google ATD built for x86_64），在线
  - 后端：`http://127.0.0.1:8080/actuator/health` 不可达（000），未启动
  - 操作系统：Windows，Git Bash shell

## 资料与范围

- 需求文件：`HaoChat企业级需求规格说明书_最新版.xlsx` 在本仓库/资料目录均未找到；本次以 `docs/acceptance/HC-ANDROID-UI-REPLICA-001.md`（事实来源第 3 优先级）与交接单为准
- 验收条件：`docs/acceptance/HC-ANDROID-UI-REPLICA-001.md`，7 条编号验收条件 + "范围"段附加约束
- 开发交接单：`docs/handoffs/HC-ANDROID-UI-REPLICA-001-development.md`（最新交接单，2026-12-12 15:46:23）
- 本批源码变更：`ui-replica.diff` 仅触及 6 个 Android UI Kotlin 文件：`ChatComponents.kt`、`ChatScreen.kt`、`ConversationScreen.kt`、`HaoChatApp.kt`、`HaoChatDesignSystem.kt`、`Theme.kt`
- 本次覆盖：AC-1～AC-7 的静态源码核对、Android Debug Kotlin 编译、app 与 core-sync 单元测试、Lint、`git diff --check`、"范围"段中"通话入口为明确不可用占位/不伪装为可用功能"的功能一致性
- 本次未覆盖及原因：
  - AC-1～AC-6 的真机/模拟器截图证据：本批按交接单与验收条件"非目标"未生成 APK，磁盘 APK（`app-debug.apk`，2026-12-10）与模拟器已安装版本（2026-12-09）均早于本批源码（2026-12-12 15:30），后端未启动，无法产出当前源码的可复现 UI 截图；按验收条件不得以旧包截图冒充
  - 权限反向测试、多租户隔离、消息幂等/乱序/离线补偿、文件逐动作权限、迁移/回滚：本批为非目标（仅 UI 视觉调整，无服务端协议、权限、数据迁移变更），`ui-replica.diff` 未触及任何服务端/迁移文件
  - 依赖 CVE / 许可证新鲜审计：沿用既有 `BLOCKED_FRESH_NVD_UPDATE`，本环境无离线 NVD 数据源
  - TalkBack 运行时走查与最小触控目标实机测量：仅做语义代码与单元测试核对
  - 工作区风险：HEAD 之后存在大量跨批次未提交改动（身份、群协作、通知等），本次验收对象为当前工作区状态而非干净提交；本批 6 个 UI 文件之外的变更不属于本交接单范围，未纳入判定

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 待验收交付定位 | `ls -lt docs/handoffs` 与 `docs/reports` 对比 | 找到最新且无报告的交接单 | 最新为 HC-ANDROID-UI-REPLICA-001（15:46:23），无对应报告；HC-IDENTITY-UX-001（14:54）更早，按"最新"规则不纳入 | PASS | 目录清单 |
| 需求 ID 与验收条件 | 读取 `docs/acceptance/HC-ANDROID-UI-REPLICA-001.md` | 存在对应条件 | 存在，7 条 + 范围约束 | PASS | 条件文件 |
| Commit/工作区状态 | `git rev-parse HEAD`、`git status --short` | 记录 hash 与差异 | HEAD `e023a3e...`；129 项已跟踪修改 + 未跟踪文件 | PASS（记录风险） | 执行记录 |
| 只读基线 | 688 个源码文件 SHA-256 清单，验收前后比对 | 前后一致 | 聚合哈希 `50a77019...` 前后一致，产品文件未被改动 | PASS | `target/acceptance-evidence/hc-ui-replica-001/baseline.sha256`、`final.sha256` |
| AC-7 Debug Kotlin 编译 | `./gradlew :app:compileDebugKotlin`（JDK21） | BUILD SUCCESSFUL | BUILD SUCCESSFUL（1 条弃用告警：`Icons.Filled.Assignment`） | PASS | `gradle-gates.log` |
| AC-7 app 单元测试 | `./gradlew :app:testDebugUnitTest` | 全通过 | 36 个测试类，230 项，0 失败/0 错误/0 跳过 | PASS | `gradle-gates.log`；`app/build/test-results/testDebugUnitTest/*.xml` |
| AC-7 core-sync 单元测试 | 同上 | 全通过 | 11 项，0 失败/0 错误/0 跳过；合计 241 项 | PASS | 同上 |
| AC-7 Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL | BUILD SUCCESSFUL，生成 HTML/SARIF 报告 | PASS | `gradle-gates.log`；`app/build/reports/lint-results-debug.html` |
| AC-7 git diff --check | `git diff --check`（全仓及 6 文件） | 无空白错误 | exit 0，仅 CRLF 提示 | PASS | 执行记录 |
| AC-1 消息首页结构 | 静态核对 `ConversationScreen.kt`、`HaoChatApp.kt` HomeScreen | 紧凑标题、搜索、业务快捷入口、分段筛选、高密度会话列表 | 均存在：TopAppBar 双行标题+状态点；Surface 包裹 TextField 搜索；`MessageBusinessShortcuts`；`ConversationFilterBar`（全部/置顶/未读/单聊/群聊）；`ListItem` 高密度行 | PASS（静态） | `ConversationScreen.kt:70-222`、`HaoChatApp.kt:285-343`；`ConversationPresentationTest` |
| AC-2 会话状态可见可操作 | 静态核对 `ConversationRow` | 置顶/未读/群类型/免打扰/时间可见，可点击与长按 | `PushPin`/`NotificationsOff` 图标、`conversationUnreadBadge`、`conversationTags`（内部群/外部/访客）、`formatConversationTime`；`combinedClickable(onClick,onLongClick)` | PASS（静态） | `ConversationScreen.kt:253-327`；`ConversationPresentationTest`、`AccessibilityPresentationTest` |
| AC-3 悬浮导航 | 静态核对 `FloatingHomeNavigation` | 悬浮容器、中性选中态、不遮挡内容 | Surface RoundedCornerShape(28dp)+shadowElevation 12dp；选中用 `surfaceVariant`/`onSurface` 中性色；Scaffold `padding` 应用于内容 Row | PASS（静态） | `HaoChatDesignSystem.kt:308-387`、`HaoChatApp.kt:338-351` |
| AC-4 群聊画布与气泡 | 静态核对 `ChatScreen.kt`、`Theme.kt` | 浅灰消息背景、白色接收气泡、品牌色发送气泡、群身份+在线状态 | 背景 `surfaceVariant`（#EEEFF2）；接收气泡 `surface`（#FFFFFF）；发送气泡 `primary`（#3370FF）；标题含"内部群"标记+HaoChatStatusDot+连接状态 | PASS（静态） | `ChatScreen.kt:146-181,345-419`、`Theme.kt` |
| AC-5 输入区与更多面板 | 静态核对 `ChatScreen.kt`、`ChatComponents.kt` | 语音/文本/表情/更多+有内容时发送；更多面板保留真实协作 | Mic/表情占位按钮（showError 明确提示）；草稿非空才显示 Send；更多面板保留图片/拍摄/文件/重要/提及/投票/签到/收集/搜索/群详情 | PASS（静态） | `ChatScreen.kt:219-335`；`ChatComponents.kt` |
| AC-6 TalkBack 与触控目标 | 静态核对语义与 `AccessibilityPresentationTest` | 语义不退化 | 行/气泡/导航均带 `contentDescription` 与 Role；`AccessibilityPresentationTest` 7 项通过；未做实机 TalkBack 走查 | PASS（静态，运行时未覆盖） | `AccessibilityPresentationTest.kt` |
| 范围约束：通话入口为明确不可用占位、不伪装为可用 | 阅读 `ChatScreen.kt:189-191` 与 `MainViewModel.kt:2271-2280`，对比语音/表情占位 | 点击通话入口给出"能力未实现"明确提示，不伪装为可用功能 | 通话按钮 `IconButton(viewModel::openCurrentChatMessageDiscovery)`，点击打开"查找聊天记录与收藏"页，无不可用提示，语义标为"发起通话" | **FAIL** | `DEF-01-01-call-entry.txt` |
| 非目标：不生成 APK / 不改服务端协议与迁移 | diff 文件范围核对 | 仅 UI 变更 | `ui-replica.diff` 仅 6 个 Kotlin UI 文件，无服务端/迁移文件 | PASS | diff 清单 |

## 企业级专项

- 权限反向测试：本批为纯 Android UI 视觉调整，`ui-replica.diff` 未触及服务端权限/鉴权代码；不在本批范围，未执行（既有权限测试随 `testDebugUnitTest` 通过，属回归而非本批验证）
- 多租户隔离：同上，本批无服务端/接口/数据变更，未执行
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未触及文件动作逻辑；`ChatComponents.kt` 中图片/拍摄/文件入口仍走既有 picker 与 `fileReading` 状态，无新增授权路径；未做逐动作浏览器/真机探针
- 消息幂等、重复、乱序、断网和离线补偿：本批未触及消息收发逻辑，未执行
- 数据迁移与回滚：非目标（`ui-replica.diff` 无 `src/main/resources/db/migration` 变更），未执行；既有 V1～V36 迁移不属于本批
- 日志、敏感数据与密钥：本批未新增凭据/日志逻辑；`HaoChatApp.kt` 的 `isSensitiveSurface`/`setSensitiveContentProtected` 随本批源码一并编译通过，但该功能来自更早批次，本批未改动；无明文密钥写入 UI 代码
- 依赖安全与许可证：本批未新增依赖；无新鲜 NVD/CVE 审计数据，仍为既有限制，不可解释为生产安全审计通过
- Agent 工具授权、人工审批、失败兜底和审计：本批不涉及 Agent 功能，不适用

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-01-01 | 阻断 | "发起通话"入口被伪装为可用功能，点击后跳转到消息发现页而非给出能力不可用提示 | 1. 启动 app 并进入任意单聊/群聊会话；2. 点击顶部栏电话图标（ TalkBack 语义"发起通话"）；3. 观察到打开"查找聊天记录与收藏/消息发现"页面，而非"通话能力尚未实现"提示 | 违反验收条件"范围"段"通话入口仅作为明确不可用的视觉占位，不能伪装为可用功能"及交接单"行为与安全"段"入口给出明确提示"；对无障碍用户语义误导（宣称"发起通话"却执行搜索）；语音、表情占位均已给出明确提示，唯独通话入口不一致 | `DEF-01-01-call-entry.txt`：`ChatScreen.kt:189-191` 通话按钮绑定 `openCurrentChatMessageDiscovery`；`MainViewModel.kt:2271-2280` 该方法仅设置 `messageDiscoveryOpen=true`；对比 `ChatScreen.kt:298,311` 语音/表情 `showError` 提示 | 将通话按钮改为与语音/表情一致的 `showError("通话能力尚未启用")` 等明确不可用提示，或置为 disabled 且标注不可用；同步修正 TalkBack 语义 |
| OBS-01 | 观察 | 需求规格 xlsx 缺失，视觉条件仅静态核对 | 查找 `HaoChat企业级需求规格说明书_最新版.xlsx` 未果；本批未生成 APK，磁盘/模拟器 APK 均早于本批源码，后端 8080 未启动 | 无法对 AC-1～AC-6 产出当前源码的可复现截图证据；本次判定以源码+单元测试为主 | 需求查找记录；APK/源码 mtime 对比 | 提供需求资料与参考图，或在受控环境构建并安装当前源码 APK 后补做截图走查 |
| OBS-02 | 观察 | 工作区跨批次未提交改动 | `git status --short` 显示 129 项已跟踪修改及大量未跟踪文件；HEAD 之后无本批提交 | 验收对象为工作区状态而非单一 commit；不同批次改动混合，问题归属需按 diff 区分 | 执行记录 | 为本批建立单独提交或变更清单后再做发布级验收 |

## 发布建议

- 是否允许进入下一阶段：**否**
- 必须修复项：DEF-01-01（通话入口伪装为可用功能），修复后以新建重验报告方式复验，不覆盖本报告
- 可接受风险及批准人：无（OBS-01、OBS-02 为观察项，需由需求方/发布负责人决定是否接受静态证据与工作区状态）
- 重验范围：
  1. DEF-01-01 修复后的通话入口行为与 TalkBack 语义
  2. 若补齐需求资料与当前源码 APK，补做 AC-1～AC-6 的可复现视觉走查
  3. 依赖 CVE/许可证审计（既有限制）单独跟踪，不并入本批 PASS 判定

## 附：证据路径

- `target/acceptance-evidence/hc-ui-replica-001/gradle-gates.log`：独立编译/测试/Lint 日志（BUILD SUCCESSFUL）
- `target/acceptance-evidence/hc-ui-replica-001/baseline.sha256`、`final.sha256`：688 个源码文件验收前后 SHA-256 清单，聚合哈希一致
- `target/acceptance-evidence/hc-ui-replica-001/DEF-01-01-call-entry.txt`：通话入口缺陷的代码证据与对比
- `F:\HaoChat-LocalData\iterations\2026-12-12-ui-replica\ui-replica.diff`：开发方本批 6 文件变更
- `F:\HaoChat-LocalData\iterations\2026-12-12-ui-replica\{android-compile,android-tests,android-lint,git-diff-check,forbidden-files,final-summary}.log`：开发方自测日志（仅参考，不作为通过依据）
