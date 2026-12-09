# HC-NIGHT-20261209-ANDROID-UX67-UX90 独立验收报告

## 结论摘要

- 最终结论：**PASS**（仅针对 UX67–UX90 本批客户端验收；不构成生产候选或发布批准）
- 需求名称与版本：Android 群成员、考勤月历、可访问性与多人选择连续性，v1.0（需求 ID：UX67–UX90，共 24 项）
- 被验收 Commit/hash：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`（与交接单基线一致；交接单明确未提交、未推送、未发布）
- 工作区状态：`master`；工作区不干净，存在前序批次已修改/未跟踪文件。验收前后对 507 个源码/文档文件做 SHA-256 基线比对，结果完全一致，本次未修改产品代码、测试、需求、架构、交接单或历史报告。
- 验收时间：2026-12-09（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者）
- 环境：Windows；JDK 21（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Gradle Wrapper 9.6.0；Android SDK `E:/download/Programming/Android_Sdk`；后端 `http://127.0.0.1:8080` 健康 `UP`；验收期间无 ADB 设备在线，未启动模拟器，未执行业务写操作。
- 结论理由：四份合并验收单共 27 条验收条件均可追溯到源码与自动化测试；验收方独立重跑 183 项单元测试（0 失败/0 错误/0 跳过）、Lint（0 Error）、Debug/Release 构建并逐条核对实现；交付 APK 内容与重建包、设备实装包在条目级完全一致；本批未触及服务端接口、迁移、权限或角色。存在依赖 CVE 新鲜审计外部阻塞、Debug 包字节级不可复现、UI 运行时未由验收方独立重放等非阻断风险，已在“缺陷与阻塞项”列明，不构成本 UX 批次的发布缺陷。

## 资料与范围

- 需求文件：项目规则所列需求资料目录中的《HaoChat企业级需求规格说明书_最新版.xlsx》；本次工作区未定位到该文件（沿用既有风险 R-22），本批范围以合并验收单与交接单的明确条目为准。
- 验收条件：
  - `docs/acceptance/HC-NIGHT-20261209-ANDROID-GROUP-UX67-UX72.md`（7 条）
  - `docs/acceptance/HC-NIGHT-20261209-ANDROID-ATTENDANCE-UX73-UX78.md`（6 条）
  - `docs/acceptance/HC-NIGHT-20261209-ANDROID-A11Y-UX79-UX84.md`（8 条）
  - `docs/acceptance/HC-NIGHT-20261209-ANDROID-GROUP-SELECT-UX85-UX90.md`（8 条）
- 开发交接单：`docs/handoffs/HC-NIGHT-20261209-ANDROID-UX67-UX90-development.md`（2026-12-09 04:04 交接，为 `docs/handoffs/` 中最新且无对应验收报告者）。
- 报告模板：`docs/reports/ACCEPTANCE_REPORT_TEMPLATE.md`。
- 本次覆盖：
  - 最新待验收交接单识别与报告唯一性检查；四份验收条件与 24 个需求 ID 可追溯性检查。
  - Git 基线/工作区、源码只读基线、JDK/Gradle/SDK/后端环境核对。
  - Android `app`、`core-sync` 全量单元测试独立重跑、Lint、Debug/Release 全量构建。
  - 交付 APK 与重建 APK、设备实装 APK 的哈希与逐条目内容比对。
  - UX67–UX90 全部 27 条验收条件的源码映射与单元断言核验。
  - 服务端只读鉴权反向探针、依赖审计证据复核、敏感文件与密钥边界检查。
  - 开发者保存的 API 34 ATD / API 35 Pixel 3 UIAutomator XML 证据复核。
- 本次未覆盖及原因：
  - 验收方未独立重放真机/模拟器上的完整 UI 流程：验收开始时无 ADB 设备在线，启动模拟器与登录涉及测试账号和新设备验证流程，且本批为纯展示层交付，确定性语义已由 183 项单元测试与已保存 UI 树覆盖。
  - API 26–33 运行矩阵、TalkBack 人工走查、生产签名与发布：交接单明确列为非目标或已知风险。
  - 依赖 CVE / 许可证新鲜审计：NVD 官方返回 Invalid API Key，外部依赖不足；沿用既有 BLOCKED 结论，不作为本 UX 批次阻断项。
  - 需求规格工作簿未在工作区定位，沿用 R-22，未自行补写业务规则。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 最新待验收交接单 | 按 mtime 倒序列出 `docs/handoffs`，与 `docs/reports` 交叉比对 | 最新且无报告 | `HC-NIGHT-20261209-ANDROID-UX67-UX90`（04:04）为最新，无同 ID 报告；更新一代交接单不存在 | PASS | 目录清单；`docs/reports` 无 `UX67` 报告 |
| Git 基线 | `git rev-parse HEAD`；`git status --porcelain`；`git diff --check` | HEAD 与交接单一致；无空白错误 | HEAD `0f6f235…`；工作区既有不干净状态；`git diff --check` 仅 LF→CRLF 提示，无错误 | PASS | 命令输出；`source-baseline-before.sha256` |
| 源码只读基线 | 507 个源码/文档文件验收前后 SHA-256 比对 | 完全一致 | `diff` 无输出 | PASS | `target/acceptance-evidence/hc-night-ux67-ux90/source-baseline-{before,after}.sha256` |
| Android 全量测试 | `JAVA_HOME=<JDK21> ./gradlew test lintDebug assembleDebug assembleRelease --rerun-tasks --no-daemon --no-parallel` | 0 失败/错误/跳过 | `app` 172 项、`core-sync` 11 项，合计 183 项，0 失败/0 错误/0 跳过；BUILD SUCCESSFUL in 14m26s，105/105 tasks | PASS | `gradle-verify.log`；`clients/android/*/build/test-results/**/TEST-*.xml` |
| Lint | 读取 `lint-results-debug.xml` | 0 Error | 18 issues，0 Error，18 Warning（与交接单一致） | PASS | `clients/android/app/build/reports/lint-results-debug.xml` |
| 交付 APK 身份 | `sha256sum` 交接单声明、当前交付包与备份包 | 一致 | Debug `37640f60…a013e6336d`、Release `98369a8b…b4`，大小 20,244,261 / 1,801,778 字节，均与交接单一致 | PASS | `delivered-debug.apk`、`delivered-release-unsigned.apk` |
| 重建 APK 身份 | 重建包 SHA-256 与交付包比对；逐 ZIP 条目 SHA-256 比对 | 字节一致 | 重建 Debug `5102d6dc…08e0567a`（19,493,030 字节）与交付包不同；139/139 条目内容 SHA-256 完全一致。Release 与交接单字节一致 | PASS（内容级）/见 R-27 | `gradle-verify.log`；ZIP 条目比对输出（0 content_diffs） |
| UX67 角色稳定排序 | 查看 `groupMemberComparator`/`groupRoleSortOrder`/`groupRoleLabel` 与 `GroupCenterPresentationTest` | 群主→管理员→成员→未来角色；未来角色仍展示 | 单测断言 `o,a,m1,m2,future` 顺序与 `groupRoleLabel("AUDITOR")=="AUDITOR"` 通过 | PASS | `GroupCenterScreen.kt:492,762`；`GroupCenterPresentationTest.kt` |
| UX68 可见筛选计数 | 查看 `groupMemberFilterCounts`、`filterGroupMembers`；单测 | 计数来自服务端可见成员，搜索与筛选可组合 | 单测断言 `ALL=5, MANAGERS=2, MUTED=1`；组合筛选通过 | PASS | `GroupCenterScreen.kt:473,510`；`GroupCenterPresentationTest.kt` |
| UX69 本人标注与只读 | 查看 `GroupCenterScreen.kt:232-257`；`AccessibilityPresentationTest` | 本人显示“我”且无治理动作 | `canManageGroupMember(..., isSelf=true)==false`；无障碍标签含“我，只读” | PASS | 源码与 `AccessibilityPresentationTest.kt` |
| UX70 管理入口边界 | `GroupCenterPresentationTest` 角色矩阵 | 群主不能管本人/另一群主；管理员只管成员；普通成员无入口 | 7 项断言全部通过；入口箭头仅在 `manageable` 时渲染 | PASS | `GroupCenterScreen.kt:469`；测试 XML |
| UX71 禁言状态 | `groupMuteStatusLabel` + 单测（指定 Asia/Shanghai） | 设备时区展示；过期/非法值安全回退 | `禁言至 12月10日 09:00` / `禁言已到期` / `已禁言` 断言通过 | PASS | `GroupCenterScreen.kt:516`；测试 XML |
| UX72 策略说明与二次确认 | `groupMemberAccessGuidance`、确认弹窗源码、既有服务端确认词测试 | 明示 MANAGERS_ONLY；高风险动作仍走确认和服务端校验 | 文案含“仅群主管理员可见”策略限制；动作弹窗与服务端 confirmationToken 路径未改动 | PASS | `GroupCenterScreen.kt:427,527`；`GroupCenterPresentationTest.kt` |
| UX73 周一开头跨月网格 | `attendanceCalendarDays` + 单测 | 2026-12 首格 11-30、末格 2027-01-03，35/42 格 | 单测断言 35 格、首末日期与灰显标记通过 | PASS | `HaoChatApp.kt:3328`；`AttendancePresentationTest.kt` |
| UX74 回到本月/未来禁用 | `AttendanceOverview` 源码；API35 UI 树 | 本月右箭头禁用；历史月可返回 | 源码 `enabled = attendanceMonth != now`；UI 树显示“2026年11月”“回到本月” | PASS | `HaoChatApp.kt:2834,2839`；`attendance-previous-month.xml` |
| UX75/UX84 月历状态与禁用语义 | `AttendanceMonthCalendar` + `AccessibilityPresentationTest` | 相邻月不可选；今天/选中/普通独立状态；最小 48dp | `daySelectable=inSelectedMonth && date!=null`、`.disabled()`、`heightIn(min=48.dp)`；断言“非本月，不可选择”通过 | PASS | `HaoChatApp.kt:3093-3099`；`AccessibilityPresentationTest.kt:77-83` |
| UX76/UX77 服务端结果专用 | `attendanceCalendarDays`、`AttendanceCalendarDay` + 单测 + UI 树 | 状态仅来自选定月结果；`corrected` 才显示“修” | 相邻月 result=null；单测断言 `corrected=true` 与相邻月无状态；UI 树显示“修 已纠正” | PASS | `HaoChatApp.kt:3344-3348`；`AttendancePresentationTest.kt:108-131` |
| UX78 无结果解释 | `HaoChatApp.kt:3167`、`attendanceCalendarCollapseSummary` | 说明未返回不等于缺卡/异常，折叠保留上下文 | 文案“服务端未返回这一天的考勤结果。未返回不等于缺卡或异常。”存在；折叠摘要优先显示选中日或月汇总 | PASS | 源码；`AttendancePresentationTest.kt` |
| UX79 会话读屏语义 | `conversationAccessibilityState` + 单测 | 免打扰仍朗读真实未读数、草稿/置顶/时间组合 | 单测断言 126 条未读 + 消息免打扰 + 有草稿 + 已置顶通过 | PASS | `AccessibilityPresentation.kt:10`；测试 XML |
| UX80 紧凑图标尺寸 | Compose `IconButton`/`heightIn(min=actionHeight)` 源码核对 | Material 最小交互尺寸，视觉图标尺寸不变 | 会话/消息更多、回复/提及取消均使用 `IconButton`（默认 48dp）；月历格 48dp；日期详情关闭图标 30dp 见 R-31 | PASS（AC 范围） | `HaoChatApp.kt:903,918,960,3095`；`AdaptivePresentation.kt` |
| UX81 消息操作不读正文 | `messageActionAccessibilityLabel` + 单测 | 只含发送者、序号、状态，不含正文/令牌/文件 | 单测断言完整标签且 `assertFalse(label.contains(message.content))` 通过 | PASS | `AccessibilityPresentation.kt:19`；`AccessibilityPresentationTest.kt:34-53` |
| UX82 群成员读屏语义 | `groupMemberAccessibilityLabel` + 单测 | 姓名/账号/角色/本人/禁言/可管理；只读不伪装可点击 | 单测断言“李雷，账号lilei，管理员，我，只读”等通过 | PASS | `AccessibilityPresentation.kt:28`；测试 XML |
| UX83 月历展开与日期语义 | `attendanceCalendarExpansionState` + 单测 | 展开/收起状态；日期含今天/选中/状态/纠正 | 断言“月历已展开/已收起”与“2026年12月9日，今天，已选中，正常，已纠正”通过 | PASS | `AccessibilityPresentation.kt:42,60`；测试 XML |
| UX85 姓名摘要 | `groupCandidateSelectionHeadline` + API35 UI 树 | 显示姓名而非仅数量 | UI 树“已选择 2 人：体验成员、体验成员二”；单测覆盖溢出截断 | PASS | `GroupSelectionPresentation.kt:34`；`new-group-ready.xml` |
| UX86 单项移除/清空 | `GroupCandidateSelectionPanel`、`onRemove/onClear` 源码 | 计数、摘要、复选框、确认按钮同步 | `selected` Map 为唯一来源，`onRemove/onClear` 直接更新，按钮 `enabled=selected.isNotEmpty()` | PASS（源码与单测） | `GroupCenterScreen.kt:63-96,690-700` |
| UX87 跨部门/搜索保留 | 选择 Map 与 `visible` 解耦；API35 UI 树 | 切换后保留姓名与 ID，提交去重 | `selected` 按 ID 保存 `DirectoryMember` 快照，query/department 变化不清理；UI 树显示搜索后摘要仍在 | PASS（见 R-30） | `GroupCenterScreen.kt:61-64,633-636`；`new-group-search-preserves-selection.xml` |
| UX88/UX89 提交前确认 | `groupCandidateConfirmationText` + 单测 + UI 树 | 群名去空白、姓名、人数；邀请说明服务端再次校验；可返回修改 | 单测断言“将创建‘项目协作群’…共 2 人”与邀请文案；UI 树显示确认文案和“返回修改” | PASS | `GroupSelectionPresentation.kt:41`；`new-group-confirm-step.xml` |
| UX90 候选边界与服务端权威 | `eligibleGroupCandidates` 单测；服务端文件 mtime 检查 | 排除本人/非在职/已有成员；服务端最终校验 | 单测断言排除 DISABLED 与本人/已存在成员；`src/` 下无文件在 2026-12-08 后修改，服务端校验未变 | PASS | `GroupCenterPresentationTest.kt:106-113`；`find src -newermt` 输出 |
| 位置权限 | `grep requestPermissions`；Manifest | 仅外勤明确提交路径请求 | 仅 `AttendanceClockDialog.kt:105-108` 出现运行时申请，考勤浏览/换月/选择日期路径无申请 | PASS | 源码检索输出；`AndroidManifest.xml` |
| 服务端鉴权反向 | 只读 HTTP 探针（未认证与伪造租户） | 全部拒绝 | 6/6 PASS：5 个受保护端点 401、伪造租户登录 401 | PASS | `server-unauth-probe.json` |
| 本批服务端变更 | `find src -newermt "2026-12-08 00:00"`；迁移目录检查 | 无新增接口/迁移/角色/权限 | 无服务端文件在窗口内修改；无新增迁移 | PASS | 命令输出 |
| 敏感文件与密钥边界 | `git ls-files` 过滤；源码密钥扫描 | 无 APK/build/target/账号/密钥入库 | 过滤无输出；源码与交接单未发现密钥字面量 | PASS | 命令输出 |
| API 34/35 UI 证据复核 | 读取既有 UIAutomator XML、fatal/ANR 扫描 | 页面可达、无产品崩溃 | 群详情显示“当前可见 3 人 · 管理者 1 人”；考勤显示跨月与“回到本月”；`haochat-fatal-anr-scan.txt` 为 PASS | PASS（证据级） | `target/android-device/pixel3-api35-business/*.xml` |
| 依赖 CVE 新鲜审计 | 复核 `target/dependency-audit.log` | 有效审计结论 | 2026-12-09 03:04 使用需求目录 Key 重跑，NVD 返回 `Invalid API Key`，BUILD FAILURE | BLOCKED（外部，非本 UX 阻断） | `target/dependency-audit.log` |

## 企业级专项

- 权限反向测试：本次只读探针 6/6 PASS（未认证访问审批/考勤/文件/设备/群端点 401，伪造租户登录 401）；本批为纯客户端展示层，服务端权限、确认词与审计逻辑未改动，沿用 `HC-NIGHT-20261205-ANDROID-UX04-UX24` 的 18/18 PASS 服务端反向证据。客户端角色降级边界由 `canManageGroupMember` 7 项断言覆盖。
- 多租户隔离：客户端仅展示服务端授权响应，未新增缓存或本地账号清单；伪造租户登录被拒绝。本批未做跨租户业务数据端到端写矩阵（无服务端变更、无业务写操作）。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未触及文件逻辑；未认证 `/api/v1/files` 返回 401，沿用前批文件权限结论。
- 消息幂等、重复、乱序、断网和离线补偿：本批未触及消息链路；消息操作辅助标签不含正文/令牌，由单测断言。沿用前批消息实时/Outbox 与迁移测试结论。
- 数据迁移与回滚：本批无数据库迁移、无接口变化；回滚为回退 Android 展示层、测试与文档，服务端数据不受影响。`src/` 文件 mtime 核对确认本窗口无服务端改动。
- 日志、敏感数据与密钥：源码与交接单无密钥字面量；Git 未跟踪 APK、build、target、账号或本地配置；报告不记录账号口令或 NVD Key 明文。日期详情关闭图标尺寸问题见 R-31。
- 依赖安全与许可证：NVD 官方 Key 无效导致新鲜 CVE 审计 BLOCKED，交接单已如实标注；本报告不宣称生产候选或发布批准。
- Agent 工具授权、人工审批、失败兜底和审计：本批非 Agent 功能交付，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| R-27 | 一般 | Debug APK 字节哈希不可复现但内容一致 | 1. 记录交接单 Debug SHA `37640f60…`；2. 用 JDK21 `--rerun-tasks` 重建；3. 比对 SHA 得 `5102d6dc…`；4. 逐 ZIP 条目 SHA-256 比对，139/139 一致 | 影响字节级身份链，不影响产物内容；Release 包字节一致 | `delivered-debug.apk`、`gradle-verify.log`、ZIP 比对输出（0 content_diffs） | 发布前启用可复现构建配置或以条目级内容哈希作为身份依据 |
| R-28 | 一般（外部 BLOCKED） | 依赖 CVE 新鲜审计未完成 | 1. 查看 `target/dependency-audit.log`；2. NVD 返回 `Invalid API Key`，BUILD FAILURE | 不能作为生产候选或发布依据；不阻断本 UX 批次 | `target/dependency-audit.log`；交接单已知风险 | 提供 NVD 官方签发的有效 Key 后单独重跑审计并另建报告 |
| R-29 | 一般 | 验收方未独立重放 UI 运行时流程 | 1. 验收开始时 `adb devices` 无设备；2. 未启动模拟器/真机登录；3. UI 结论来自已保存 XML 与单测 | TalkBack 人工走查、API 26–33 兼容与完整交互顺序未独立确认 | 设备清单命令输出；`target/android-device/pixel3-api35-business/*.xml` | 生产候选前安排真机/AVD 与 TalkBack 走查 |
| R-30 | 一般 | 开发者 UI 快照命名与内容不完全对应 | 查看 `new-group-two-selected.xml` 显示“尚未选择同事”，而 `new-group-ready.xml` 显示 2 人摘要 | 证据归档质量问题；最终状态与单测均正确，非产品缺陷 | 两个 UI XML 与 mtime | 后续快照命名与内容对齐，避免歧义 |
| R-31 | 一般 | 日期详情关闭图标使用 30.dp | 查看 `HaoChatApp.kt:3164` `IconButton(onDismiss, Modifier.size(30.dp))` | 不在本批 AC 明确范围（月历格为 48dp），但低于 48dp 触控目标惯例 | 源码位置 | 若扩展无障碍验收范围，统一为 Material 最小交互尺寸 |
| R-22（沿用） | 一般 | 需求规格工作簿未在本工作区定位 | 在 `docs/` 与项目根目录搜索 xlsx 无结果 | 本批以合并验收单为准，未自行补写业务规则 | 文件搜索输出 | 归档需求工作簿或提供经批准的只读路径 |

既有风险 R-04（CVE 审计）在本批次以 R-28 记录；DEF-02（无 Git 基线）已解除，本次 HEAD 与交接单一致；本批未发现阻断或严重缺陷。

## 发布建议

- 是否允许进入下一开发阶段：是。本报告仅关闭 `HC-NIGHT-20261209-ANDROID-UX67-UX90` 的 UX 合并验收。
- 是否允许生产发布：否。需先闭环 R-28 依赖审计及 R-29 真机/TalkBack 覆盖。
- 必须修复项：本 UX 批次无。
- 可接受风险及批准人：R-27、R-29～R-31、R-22 作为后续阶段/生产候选前风险保留；本报告不代替用户或发布负责人的风险批准。
- 重验范围：仅在产品代码、权限条件、Release 配置或依赖审计数据源变化时另建重验报告；历史报告不得覆盖。
