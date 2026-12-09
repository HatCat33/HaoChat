# HC-EP-13 独立验收报告

## 结论摘要

- 最终结论：PASS
- 需求名称与版本：Android 聊天、受控文件与后台通知恢复（HC-EP-13）
- 被验收 Commit/hash：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`（HEAD、交接单开发基线）
- 验收时间：2026-12-05 00:55–01:52（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收角色，非开发方）
- 环境：Windows 11、Git Bash；项目自带 JDK 21（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；系统 JDK 17；Gradle Wrapper 9.6.0（distributionSha256Sum `bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01`）；Android SDK `E:\download\Programming\Android_Sdk`（platform 35、build-tools 36.0.0）；Pixel 3 API 35 AVD；Docker PostgreSQL 17.7 与 Redis 8.4 已运行。
- 一句话结论：7 条阻断级验收条件均有可复现证据；发现 2 项资料/证据一致性观察项与 4 项未覆盖风险，均不构成阻断发布。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（按现行资料目录只读确认存在；具体判定以已批准验收条件为准）。
- 验收条件：`docs/acceptance/HC-EP-13.md`（7 条）。
- 开发交接单：`docs/handoffs/HC-EP-13-development.md`（2026-12-04 23:01:02，最新且无对应报告）。另有 `HC-EP-14-ANDROID`（23:01:02，早 10 毫秒）、`HC-EP-12`、`HC-REPO-001` 亦无报告，按本次指令“最新”仅验收 HC-EP-13；兄弟交接单不在本报告范围。
- 本次覆盖：Android 单元测试、Lint、Debug/Release 构建、服务端全量回归、Pixel 3 API 35 真机模拟运行（登录态恢复、会话列表、单聊/群聊、文本发送、文件上传/文件卡片/预览/下载、通知中心、实时连接状态）、票据与审计落库、静态安全审查、回滚方案核对。
- 本次未覆盖及原因：API 26–34 真机/AVD 运行（仅有构建与策略自动化证据）；NVD CVE 联网审计（官方接口判定 Key 无效，外部 BLOCKED）；许可证清单；生产规模迁移、备份恢复、TLS 与多实例演练；截图/录屏平台强制能力（客户端无法实现）。

## 工作区与完整性基线

- Git 状态：`git log -1` 为 `0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`（2026-12-04 15:02:43）；`git status --porcelain` 共 45 项（20 个已跟踪文件修改来自此前批次，25 项为未跟踪，包括整个 `clients/` 目录与 4 份新验收单/交接单）。
- 客户端源码不在 Git 跟踪中：`git ls-files clients/android` 为空，因此无法用 commit 证明 Android 源码完整性。改为文件级基线：`target/acceptance-evidence/hc-ep13/android-source-baseline.sha256`（51 个文件，清单聚合 SHA-256 `1b32c5d24fb18439cbb66eae7a48a9dbe918e85b627ddf61e62c3ea5b97aaaf3`）；验收结束后 `android-source-final.sha256` 与基线逐行一致，产品代码/测试未被验收方修改。
- 验收方仅新建本报告；构建与证据写入 `target/acceptance-evidence/hc-ep13/`（51 个文件）。本机审核数据（demo 租户）在运行时探针中新增了 2 个上传文件、2 条文件消息、1 条文本已读推进，属于本机测试数据，不涉及真实客户数据；未修改 `demo-accounts.json` 或任何产品文件。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 待验收交付筛选 | 对照 `docs/handoffs/` 与 `docs/reports/` 及文件 mtime | 仅取最新无报告交接单 | HC-EP-13 为 23:01:02.398，HC-EP-14-ANDROID 为 23:01:02.388；取 HC-EP-13 | PASS | 目录 `ls --time-style=long-iso` 输出 |
| Android 全量门槛 | `JAVA_HOME=<JDK21> ./gradlew test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel` | BUILD SUCCESSFUL | BUILD SUCCESSFUL in 3m34s，105 tasks；Debug/Release APK 均产出 | PASS | `target/acceptance-evidence/hc-ep13/gradle-full-gate.log` |
| Android 单元测试 | 同上；读取 `TEST-*.xml` | 全部通过 | 13 项（app 2 + core-sync 11），0 失败/0 错误/0 跳过 | PASS | `clients/android/{app,core-sync}/build/test-results/test*/TEST-*.xml` |
| Android Lint | 同上；读取 `lint-results-debug.xml` | 无错误 | `<error` 计数 0，报告已生成 | PASS | `clients/android/app/build/reports/lint-results-debug.*` |
| 服务端全量回归 | `JAVA_HOME=<JDK21> ./mvnw -B verify` | 全绿 | 118 项，0 失败/0 错误/0 跳过；BUILD SUCCESS；JAR `0fb5a49e4f59b8249eb073bc7a513f062bcb1e7021ea67a9ee211764ed42be5f` | PASS | `target/acceptance-evidence/hc-ep13/server-verify-rerun.log` |
| 交付物哈希 | `sha256sum` Debug/Release APK | 构建可复现 | 全量门槛 Debug `e4bd3c2f6b798c7e4d2bc0b9d057aeb8dadd14d9aa33d84d46bdf3a2235c342e`（18,608,250 B）；Release unsigned `21e56495…de18`（1,490,438 B）；与交接单声称的 `F7958EA7…`（23,504,355 B）不一致，见 OBS-01 | 观察 | `gradle-full-gate.log`、命令输出、OBS-01 |
| AVD 运行构建 | `./gradlew assembleDebug -PHAOCHAT_API_BASE_URL=http://10.0.2.2:18104/` | 仅覆盖 API 地址、不改源码 | BUILD SUCCESSFUL；BuildConfig `API_BASE_URL=http://10.0.2.2:18104/`；APK `41f561b24d17b9d8ea3e927e5ee5135a5679a88c62eb991f1c28f178cf132d8b` | PASS | `gradle-avd-apk.log`、生成的 `BuildConfig.java` |
| AC-1 权限声明 | `aapt dump badging` Debug/Release APK | 无危险权限 | 除 INTERNET、POST_NOTIFICATIONS 外，仅 WorkManager 引入 WAKE_LOCK、ACCESS_NETWORK_STATE、RECEIVE_BOOT_COMPLETED、FOREGROUND_SERVICE 及动态广播权限；无存储/位置/通讯录权限。见 OBS-02 | PASS（带观察） | `aapt` 输出、OBS-02 |
| AC-2 会话与排序 | AVD 打开单聊/群聊，检查消息顺序、已读、摘要 | 按服务端序号排序、去重、已读推进 | 单聊 13:22/13:24/13:48/16:50 顺序正确；发送 `ACCEPTANCE_PROBE_1205` 后出现在 17:41；返回列表后摘要刷新为新消息且未读清零；群聊显示发送者“体验管理员”；`CursorSyncEngineTest` 11 项覆盖乱序、重复、分页补偿、停滞保护 | PASS | `avd-dm-chat.png/xml`、`avd-dm-after-send2.png/xml`、`avd-back-to-list2.xml`、`avd-group-chat.png/xml` |
| AC-2 实时补偿 | AVD 观察连接状态 | 断网提示可恢复，恢复后实时在线 | 离线时显示“正在恢复连接/网络连接不可用，正在等待恢复”；服务端启动后约 1 分钟变为“实时在线”；`connection.recovered` 触发补偿路径有单测覆盖 | PASS | `avd-login.png`、`avd-online-later.xml` |
| AC-3 上传与 fileId | AVD 选择 txt/pdf → 上传 → 发送文件消息 | multipart、成功后用真实 fileId，不伪造 | 选择 `acceptance.txt`(21 B) 与 `acceptance.pdf`(130 B) 后卡片出现并带真实元数据；`HaoChatApi.uploadFile` 使用 `MultipartBody`，`MainViewModel.sendFile` 仅在 `uploadFile` 返回后调用 `sendFileMessage(file.id)`；服务端审计 `FILE_UPLOADED=2`、`GROUP_FILE_MESSAGE_SENT=2` | PASS | `avd-picker-downloads.xml`、`avd-file-card.png/xml`、`avd-pdf-card.xml`、审计查询输出 |
| AC-4 票据与令牌 | 静态审查 + 运行审计 | 分动作票据；Access Token 不入 URL/持久日志 | `writeFileContent` 对 PREVIEW/DOWNLOAD 分别 POST `/access-ticket`；内容 URL 只带短时 ticket，Authorization 仅在 Header；源码无 `Log.*`/`println` 输出凭据；服务端审计 `FILE_PREVIEW_TICKET_ISSUED=1`、`FILE_DOWNLOAD_TICKET_ISSUED=1`；服务器日志无 token-in-URL 命中 | PASS | `HaoChatApi.kt:137-175`、审计查询输出、`server-app-18104-rerun.log` |
| AC-5 动作权限与大小边界 | AVD 文件卡片 + 下载/预览实操 | 无权限不显示动作；拒绝可恢复；预览内部缓存；下载流式落盘且有边界 | txt 仅显示“下载”，pdf 显示“预览”和“下载”（与授予权限一致）；点击下载经系统“另存为”保存，设备文件 21 B 且内容一致；点击预览在 `cache/controlled-files/preview-*.bin` 生成 130 B、0600 文件；`copyLimited` 单测覆盖 10 MB/100 MB 边界，超限映射 413 与可恢复提示 | PASS | `avd-file-card.xml`、`avd-saveas.xml`、`avd-after-download.xml`、`avd-after-preview.xml`、`run-as` 文件列表、`CursorSyncEngineTest` |
| AC-6 通知与后台 | AVD 通知中心 + 源码/单测 | 列表、全部已读、前台通知、后台周期补拉有证据 | 通知中心可打开，显示“暂无通知/全部已读”；`NotificationSyncWorker` 15 分钟周期、网络约束、指数退避、锁屏 PRIVATE、最多 200 个已提示 ID；`SessionLifecyclePolicy` 单测覆盖 API 26–35 权限策略与未登录不启用后台 | PASS | `avd-notifications.png/xml`、`NotificationSyncWorker.kt`、`CursorSyncEngineTest` |
| AC-7 文档与回滚 | 阅读 `docs/ANDROID_RUN_GUIDE.md`、`docs/ANDROID_COMPATIBILITY_MATRIX.md` | 说明通知/后台/截图录屏/下载边界与回滚 | 文档逐项说明；回滚为撤销 `clients/android/` 或卸载应用，服务端数据不变，系统“另存为”导出文件不随卸载删除；明确 API 26–34 未运行与 NVD BLOCKED | PASS | 两份文档第 17、21、37、38、59–69 行 |
| 服务端反向/迁移 | 全量 verify 中的权限、租户、迁移测试 | 无越权、无跨租户、迁移可重复 | 118 项通过，含 V1→V29 全量迁移与 V28→V29 增量迁移；本批无服务端变更 | PASS | `server-verify-rerun.log` |
| 密钥与日志 | `grep` 源码与服务器日志 | 无明文凭据、无 token 入 URL | 无命中；会话由 Android Keystore AES-GCM 加密后存 SharedPreferences；Release 使用 `https://invalid.local/` 且 `usesCleartextTraffic=false`，产物未签名 | PASS | 源码扫描输出、`output-metadata.json`、`BuildConfig.java` |

## 企业级专项

- 权限反向测试：客户端不伪造文件权限；文件卡片仅按服务端返回的 `permissions` 渲染 PREVIEW/DOWNLOAD。txt（仅有 DOWNLOAD）未出现预览按钮，pdf（PREVIEW+DOWNLOAD）出现两个按钮。服务端拒绝路径由 `ApiException` 映射为可恢复提示并清理临时文件，未发现客户端越过服务端授权的入口。服务端 118 项回归覆盖越权/角色/归属反向测试。
- 多租户隔离：本批无服务端数据范围或 API 契约变更；登录时才提交 tenantCode，后续请求只携带租户绑定的令牌；服务端回归覆盖跨租户隔离。运行时探针仅使用本机 demo 租户。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：客户端只实现查看元数据、PREVIEW、DOWNLOAD 三种动作；编辑/转发/外发/删除/恢复不在本需求范围且界面无入口。审计确认两次票据签发与两次文件动作落库。预览写入应用内部缓存并经 FileProvider 只读 URI 暴露；下载由用户通过系统“另存为”明确选择位置，失败时尝试删除不完整文档。
- 消息幂等、重复、乱序、断网和离线补偿：11 项同步核心单测覆盖序号排序去重、游标保持、分页补偿、停滞保护、登录令牌单飞与退避封顶；AVD 验证断网提示与恢复后实时在线、消息顺序、已读与摘要刷新。
- 数据迁移与回滚：EP-13 无服务端迁移；服务端全量迁移测试仍通过。回滚可撤销 `clients/android/` 或卸载 APK，不影响服务端数据；系统导出文件不随卸载删除。
- 日志、敏感数据与密钥：静态扫描无凭据日志；会话密文由 Keystore AES-GCM 保护；WebSocket 与文件访问均使用一次性短时票据；Access Token 只进入 Authorization Header。
- 依赖安全与许可证：NVD 官方接口 Key 无效，CVE 结论外部 BLOCKED；许可证清单未生成，均不得据此宣称生产候选通过。
- Agent 工具授权、人工审批、失败兜底和审计（如适用）：本批不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| OBS-01 | 一般（证据一致性） | 交接单 APK 哈希/大小与当前源码构建不一致，且 Debug 默认 API 地址在交接后被改 | 1) 读取交接单声称的 `F7958EA7…`/23,504,355 B；2) 在 HEAD `0f6f235` 上用 JDK21 执行全量 Gradle 门槛；3) 得到 `e4bd3c2f…`/18,608,250 B；4) 查看 `clients/android/app/build.gradle.kts` mtime 为 2026-12-05 00:33，默认地址由文档所述 `10.0.2.2` 变为 `10.202.133.63`；5) `git ls-files clients/android` 为空，无法用 commit 复核 | 不影响 7 条验收条件，但交付物不可按交接单哈希复核，影响审计追溯 | `gradle-full-gate.log`、`BuildConfig.java`、`docs/ANDROID_RUN_GUIDE.md:26`、文件 mtime | 开发方建立 Android 源码 Git 基线并重发交接单，明确最终 APK 的构建参数与哈希；统一文档与代码中的默认 API 地址 |
| OBS-02 | 一般 | 合并清单权限多于交接单描述 | `aapt dump badging app-debug.apk`，可见 INTERNET、POST_NOTIFICATIONS 外还有 WAKE_LOCK、ACCESS_NETWORK_STATE、RECEIVE_BOOT_COMPLETED、FOREGROUND_SERVICE 与动态广播权限 | 表述不准确；这些权限来自 WorkManager 且为 AC-6 后台周期补拉所需，无危险权限，不影响验收 | `aapt` 输出 | 修正交接单/文档表述为“应用自身仅声明互联网与通知权限，后台任务依赖 WorkManager 引入必要系统权限” |
| OBS-03 | 一般（验收工具） | 首次服务端 verify 在 repackage 阶段失败 | 首次 `./mvnw -B verify` 运行期间，验收方并发启动同一 JAR，导致 Maven 无法重命名 JAR；118 项测试已全部通过 | 非产品缺陷；已在不并发启动 JAR 的条件下重跑，BUILD SUCCESS | `server-verify.log`、`server-verify-rerun.log` | 验收脚本避免与 Maven 打包并发访问同一产物 |
| R-01 | 风险（未覆盖） | API 26–34 无运行证据 | 仅有构建与策略自动化；本轮仅 Pixel 3 API 35 | 兼容风险未消除 | `docs/ANDROID_COMPATIBILITY_MATRIX.md:7-17` | 放行前补 API 26/28/30/33/34 冷启动、登录、通知、后台恢复、文件选择与 Keystore 恢复 |
| R-02 | 风险（外部 BLOCKED） | 依赖 CVE 与许可证 | NVD Key 被官方接口判定无效 | 不能宣称依赖安全/生产候选 | 交接单第 39 行 | 提供有效 Key 后重跑 `Invoke-DependencyAudit.ps1 -FailOnWarning` 并生成许可证清单 |
| R-03 | 风险（未覆盖） | 生产规模迁移、备份恢复、TLS、多实例 | 本批为 Android 客户端，未演练 | 生产发布阻断项仍在 | 历史报告风险延续 | 进入生产候选前单独验收 |
| R-04 | 平台边界 | 外部预览应用的截图/录屏不可由客户端强制禁止 | 系统权限模型所限 | 已记录，非产品失败 | 交接单第 36 行、运行指南第 66 行 | 依赖服务端水印、审计与动作权限；不擅自启用全局安全窗口 |

## 发布建议

- 是否允许进入下一阶段：是（HC-EP-13 验收通过，可进入 EP-14 收尾/后续验收）。不得据此发布生产包：Release 未签名且 API 地址为无效占位。
- 必须修复项：无阻断项。OBS-01/OBS-02 建议在下一交接单中纠正；R-01/R-02 为进入生产候选前必须关闭的风险。
- 可接受风险及批准人：R-03/R-04 维持既有风险登记；批准人应为项目负责人，WorkBuddy 未代为批准。
- 重验范围：若开发方修复 OBS-01（重建 Git 基线/重发哈希或修正默认 API 地址），仅需重跑 Android 全量门槛、哈希核对与 AVD 冒烟（登录、会话、文件预览/下载）；其余结论可复用本报告。
- 报告属性：本报告为验收方新建产物，保留历史报告不覆盖；`docs/handoffs/HC-EP-14-ANDROID-development.md`、`HC-EP-12` 与 `HC-REPO-001` 仍待各自独立验收。
