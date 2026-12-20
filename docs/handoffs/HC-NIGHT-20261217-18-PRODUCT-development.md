# HC-NIGHT-20261217-18-PRODUCT 开发交接单

## 交付标识

- 需求名称：移动消息定位、文档协作与移动办公可靠性；版本：本批开发工作树，2026-12-17 23:13 起，12-18 03:45 冻结功能（北京时间）。
- 分支 `master`，起点 `e023a3eab0e9688b927306e24fddadf660681324`。已有其他批次未提交内容；HEAD 不是本次交付快照。未提交、推送或部署。开发者 Codex。
- 交接时间：以文末复核记录为准。验收条件 `docs/acceptance/HC-NIGHT-20261217-18-PRODUCT.md`，依赖前批 `docs/handoffs/HC-CORE-QUALITY-002-development.md`。本批和前批均待独验。12 月 17 日 WorkBuddy PASS 仅覆盖上一份指定报告的可执行范围。
- 证据根 `F:\HaoChat-LocalData\iterations\2026-12-17-18-product`，本文的 `.log`、XML、CSV 和本地目录均相对于此根。`touched-paths.csv` 按本批补丁记录列路径和哈希用于复核，不是可直接回退的 Git diff。日志、账号、安装产物、工作文件不进入仓库。

## 实现范围

| 切片 | 可复验内容 | 主要位置 |
|---|---|---|
| HC-IM-RELIABILITY-003 | 单、群历史按可见记录定位，前文最多 30、总窗口不超过 61，前后翻页、回原点和回最新分开。定位不写读标或常规快照。撤回、编辑、账号变化和群提及通知重新核对可见性。 | 服务端 `messaging`、`group/api/GroupNotificationLinks`、`notification`；Android `messaging/`、`notification/NotificationRouting.kt` |
| HC-ANDROID-CHAT-UX-005 | 会话分类与置顶折叠、群详情、查找/收藏/引用入口、表情选区替换与长度限制、待发取消、录音试听重录及确认、主题导航、通话小窗策略。 | Android `ui/ChatScreen.kt`、会话与主题组件、`MainActivity.kt`、`media/RtcCallAudioController.kt` |
| HC-DOC-COLLAB-003 | 文件夹归属、正式版本与本人草稿条件写入、幂等恢复；移动端新建位置及标题、表格和段落结构编辑、撤销重做、查找、只读版本比较、本机/正式/云稿核对、明确保存到本机后离开。 | `file/DocumentCollaborationService`、`file/infrastructure/JdbcDocumentCollaborationService`；Android `document/`、`ui/Document*`、`network/HaoChatApi.kt` |
| HC-OA-PRODUCT-003 | 审批、考勤、设备、移动管理的请求归属与失败反馈，写入成功与刷新失败分开。企业概览授权后组织、成员、角色、邀请、通话五区最多并发四区；可恢复的网络或 5xx 故障清空对应区，身份和授权错误不展示旧快照。 | Android `office/`、`ui/AdminWorkspaceScreen.kt`，Debug `AdminAndRtcPreviews.kt` |
| HC-ANDROID-AUTH-UX-003 / HC-ANDROID-TIME-001 | 登录方式跟随查询的企业，临时验证码、口令、联系信息不进入系统恢复状态。带时区的事件按设备时区展示，审计显示偏移，考勤自然日不换算。 | `ui/LoginChoices.kt`、`ui/HaoChatApp.kt`、`ui/EventTime.kt` |
| HC-ANDROID-MEDIA-PERM-001 / HC-ANDROID-EVIDENCE-001 | 既有媒体权限按用途审核；无效截图不入清单；缺产物时扫描可用输入并保留阻塞；交接索引支持新批次，排除报告模板、区别原批与 FIX；审核日志、测试与覆盖率证据可外置。 | `tools/android/`、`tools/review/Start-HaoChatReview.ps1`、`pom.xml`、`STRUCTURE.md` |

未实现：不提供实时多人共同输入或自动合并文档，不用原生文本/表格冒充外部 Office 编辑；录音消息和信令不等于实时媒体接通。没有额外厂商接入、生产发布或可验收的本批视觉截图。

## 权限与数据

- 普通成员、群成员、文档创建者与被授权人按当前租户、会话、成员关系、留存和动作权限查询。群提及通过公开模块端口取得可空定位标识，不从旧文本推测；无预览授权不下发正文。历史消息窗口只读，不把定位当作阅读确认。
- 个人文件夹按创建者隔离，管理员没有隐式写入他人个人目录的权限。服务端逐项检查文件动作；预览不授予下载、改名、编辑、创建版本、转发、外发、删除或恢复。历史读取要求内容预览及 `VERSION_READ`；恢复另查恢复权限并在移动端确认。原生编辑器取列表和新元数据权限交集。`DOCUMENT_DRAFT_NOT_FOUND:` 与统一错误码 `RESOURCE_NOT_FOUND` 同时匹配才是已确认的空草稿；其他 404、403 关闭被拒的内容。网络中断不代表云端没有草稿。
- 文档行锁串行验证当前版本。保存或草稿 `expectedDraftKey` 省略沿用旧行为，空串表示已确认无本人草稿，非空要求与上次回执一致。恢复可传 `expectedVersion`。版本或草稿冲突返回 409，核对后再决定；选用本机修改可覆盖本人云稿，不直接发布。恢复草稿按租户、用户与文件分区加密，24 小时，写入失败不自动退出。正式版本、消息、审计与管理命令回执以服务端为准。
- 审计沿用 `DOCUMENT_CREATED`、`DOCUMENT_CONTENT_VIEWED`、`DOCUMENT_DRAFT_SAVED`、`DOCUMENT_VERSION_CREATED`、`DOCUMENT_VERSION_RESTORED` 等，版本、来源和请求关联可复核；不把正文、令牌或密钥写入新增证据。管理操作沿用服务端身份、可信设备、范围、确认词和幂等约束。界面筛选只覆盖已返回数据。
- 已批准的原有 `RECORD_AUDIO`、`CAMERA`、`MODIFY_AUDIO_SETTINGS`、`BLUETOOTH`（最高 API 30）、`BLUETOOTH_CONNECT` 按项审核，非新增授权。拒绝运行时权限不应阻断文字。受保护窗口不绕过 `FLAG_SECURE`。未接通、非本人、隐藏敏感内容或无可用引擎不应启动画中画。

## 验证记录

| 检查项 | 执行方法 | 开发自测结果 | 证据 |
|---|---|---|---|
| 服务端整套 | JDK 21、`backend.cmd` 调 Maven Wrapper `-B -o -Dspring-boot.repackage.skip=true test`，最终外置参数另接 `org.jacoco:jacoco-maven-plugin:0.8.14:report@coverage-report` | 04:09 最终 196/196，52 类，0 失败/错误/跳过；与最初全套类名及用例数一致。未执行打包或 `verify` | `mvn-5261.log`、`final-surefire/`、`suites-final-server.csv`，首轮 `mvn-25851.log`、`surefire/` |
| 消息、文档与契约 | 单群 API、通知隐私、文档权限/并发、OpenAPI 严格解析和字段核对 | 上述全套含文档 14、契约 3；补 404 说明后再测契约 3 通过，不累加 | `mvn-2496.log`、`mvn-8717.log`、`mvn-13485.log`、`mvn-1345.log`、`contract-surefire/` |
| 证据落盘 | `Test-HaoChatReviewEvidence.ps1`、外置 Surefire 实跑、`jacoco:report@coverage-report` 单独读取全套数据 | 首次全套原参数未生效，已将该次报告按归属移至外置目录；显式映射后聚焦测试直接外置，原报告目录前后清单一致；覆盖率报告分析 503 类。未执行审核启动脚本。 | `review-paths.log`、`surefire-before.csv`、`surefire-after.csv`、`mvn-2214.log`、`coverage/` |
| Android | `android.cmd :core-sync:test :app:testDebugUnitTest :app:lintDebug --continue -PHAOCHAT_API_BASE_URL=http://10.0.2.2:18586/`，离线不打包 | app 348、core-sync 14，共 362，0 失败、错误、跳过；Gradle 6 个任务执行、34 个输入未变复用。Lint 0 错误，10 个基线内警告 | `gradle-6152.log`、`close-check.log`、`final-quality/lint/` |
| Android 首轮失败复核 | 首次文档分支缩进错误、过时 SDK 分支、偏好写入及画中画警告；二次回归遇到新增 JUnit 测试返回值类型错误 | 已加明确分支、按最低 API 26 简化音频焦点、使用偏好编辑扩展、按通话条件设置画中画；测试显式 `runBlocking<Unit>`。未删除断言、未放宽基线；以上最终单测和 Lint 通过 | `gradle-176.log`、`lint-before.xml`、`gradle-3517.log`、`editor-before.xml` |
| 清单、日志与截图工具 | 两种合并清单、八个媒体变体；缺 Release 和违规优先级；有效旧项目图片、真实纯色图与错误格式 | 正反例符合预期。缺失 Release 仍为阻塞。历史图片仅作工具输入 | `manifest.log`、`cases.log`、`partial.log`、`frame-regression.log` |
| 验收资料工具 | `Test-HaoChatDeliveryIdsRegression.ps1`、只读复核正式报告 | 8 个交付索引、8 个结论及文件名边界通过。旧脚本错误把括号中的 PASS 作为 HC-HARDEN-001 重验结果；新索引保留原 BLOCKED，未修改报告 | `pack-pending/`、`index-boundary.log`、`pack-classified/` |
| Android 静态总闸门 | `Invoke-HaoChatAndroidQualityGates.ps1` | 5 PASS、0 FAIL、1 BLOCKED，退出 2。语法、Lint、清单、存储、资料通过；敏感检查 97 个文件零发现，现有 Debug DEX 端点匹配，仅缺 Release DEX。仅检查已存产物，不能证明后续源码已重新打包 | `final-quality/stages.csv`、`final-quality/secret-logging/summary.json`、`final-quality/acceptance-pack/summary.json` |
| 安全与依赖 | 未调整依赖版本。Dependency-Check 13.1.0 使用 F 盘缓存副本，关闭数据更新与远端分析器，CVSS 阈值 9。Maven `-o` 被插件拒绝后，改用 `-nsu` 和禁更新参数执行 | 服务端缓存扫描完成，报告 61 项、0 标记。原库文件修改日 12 月 16 日，数据源更新时间未获证实；不是 Android 依赖审计。新鲜 NVD 仍 BLOCKED | `offline-audit-inputs.csv`、`offline-audit.log`、`offline-audit-report/dependency-check-report.json`、`offline-audit-summary.json` |

### 设备覆盖范围

- 用户批准的一次 Debug 安装已用完。02:12，隔离 `HaoChat_API_34`、`emulator-5586`、合成企业 `nightlab`、临时服务 `127.0.0.1:18586`。本地与安装后 APK 的 SHA-256 同为 `1A1132E6F2F53193245F3CC124861DA265D26D1F7E9EA84CC9A294ADF4AEC93B`。`gradle-17932.log`、`one-install.guard`、`verified.sha256`、`review-setup.log`。模拟器启动期系统未响应，等待后恢复；02:44 临时进程、数据库、Redis 和模拟器均已停止。
- 该时点实测登录、群详情六名成员、表情面板、单聊发送、工作台、文档 v1 → 云草稿 → 保存到本机离开 → 恢复 → 手动 v2 → 历史对比 → 确认恢复为 v3，三个版本均在。审批、考勤、通讯录、我的仅确认入口节点。非实际双端并发、媒体、管理员处置或像素验收。
- 设备不覆盖之后的授权复核、迟到回包、时间、企业分区、画中画与最后 Lint 修正。ATD 产生的 12 张 PNG 同一哈希且纯色，已连同本批两份无效索引隔离到 `atd-invalid/`，见 `image-check.csv`；需求目录没有有效本批截图。不能拿旧图、预览或界面节点替代视觉通过。

## 部署、迁移与回滚

- 无数据库结构变化，无需迁移；V1–V43 保持原样。未改热点默认值、生产端点和真实短信邮件配置。调试 URL 是单次命令参数。OpenAPI 位于 `src/main/resources/static/openapi/haochat-v1.yaml`；先升级服务端，再更新客户端。旧服务端缺少通知定位时退回查找，旧写入方不传条件字段时不能保证多设备并发保护。
- 测试外置参数、默认 CI 兼容性和日志位置见 `docs/HAOCHAT_RUN_GUIDE.md`。审核脚本新日志在 `F:\HaoChat-LocalData\user-review`，不移动旧演示账号、端口或 PID 标记。仅在明确获批后启动、安装或发布。
- 回滚前保存工作树并逐项比对本批路径，不对整个目录做 Git 回退。可先退移动端或工具脚本，保留后端权限、并发保护。必须回退服务端时暂停文档写入，确认旧版越权与冲突风险并按模块回退；既有业务版本、消息和审计不随代码回退删除。无计划数据库停机；切换版本需要重启对应应用，降级时可能暂停并发编辑。

## 已知风险与下一步

1. WorkBuddy 按 `docs/ANDROID_RUN_GUIDE.md` 复验定位时读标不动、撤回和成员失权、多端同版本草稿、历史恢复、切换账号、管理失败清屏、写成功刷新失败、时区及小屏操作。完成独立验收后再交用户审核。
2. `BLOCKED_EMULATOR_VISUAL_SMOKE`：使用图形正常的专用 AVD 需要新的 Debug 安装授权。没有授权不再安装，不操作真机。Release DEX 缺失也不得因此打包或降低门槛。
3. `DisabledRtcMediaEngine` 未替换；经许可证和安全评估的媒体引擎、TURN/TLS、SFU 和双网络设备未备齐。外部 Office 回调、公网 Webhook、邮件短信真实投递、生产 KMS、20 GiB 数据库及 50 GiB 文件恢复演练仍未证实。新鲜 NVD 需有效配置，原密钥此前遭拒，勿将密钥写入文档或日志。

## 合并复核

2026-12-18 04:15（北京时间）合并复核：03:45 后只做统一回归、缺陷修正与交接。服务端与 Android 两端合计 558 项测试，未将聚焦或重复运行累计计数。`evidence-summary.log`、`modified-tests.csv` 逐项匹配 23 个改动的测试类（含 194 个用例，非新增数），测试报告时间不早于对应测试源码。JaCoCo 全服务端行覆盖率 80.99%（6429/7938）、分支 57.85%（2354/4069），见 `coverage-counts.csv` 与 `final-coverage/`。外置回归前后 `target/surefire-reports` 文件名、大小、修改时间一致。

`final-check.log`：Git 跟踪区和暂存区空白检查通过、暂存文件 0，无意外生成物。额外扫描 287 个未跟踪源文件和文档，发现 6 份既有验收条件与冻结的 V37 有历史空白问题，未改动；不能据此认定整个工作树可以直接提交。两份计划 SHA-256 同为 `011D728E6E331298F06BCFFAA575A1BE9B2633F3EB38D2C6DFEA690162563EEE`。`final-index/summary.json` 仅表明本批验收条件与交接索引成对完整，仍待独验。

验收包可供 05:00 后独立复验。阻塞项仍按上文保留；本单不是 WorkBuddy 验收或发布批准。
