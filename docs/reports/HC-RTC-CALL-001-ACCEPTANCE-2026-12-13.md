# HC-RTC-CALL-001 独立验收报告

## 结论摘要

- 最终结论：**PASS**（仅限本批代码闭环与 15 条验收条件；不构成生产发布批准，也不宣称真实媒体端到端通过）
- 需求名称与版本：一对一语音通话 MVP 与可部署媒体边界，v1.0
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（`master`）。交接单声明基线 `e023a3e`、未 commit/push，与实测一致；服务端 JAR SHA-256 `387ec04e...e24`，与 HEAD 工作区产物一致。
- 验收时间：2026-12-13 19:20–20:14（Asia/Shanghai）
- 验收者：WorkBuddy 独立验收角色（`haochat-acceptance-reviewer`）
- 环境：
  - Windows 11 / Git Bash；系统 JDK 17，全部构建使用项目自带 JDK 21 `F:/HaoChat/.tools/jdk21-extracted/jdk-21.0.13.1+2`（实测 `openjdk 21.0.13.1`）。
  - Maven Wrapper（Spring Boot 4.2.0 父 POM）+ 本地 Docker PostgreSQL 17.7 / Redis 8.4.0（Testcontainers 集成测试可用）。
  - Gradle Wrapper 9.6.0 + JDK21，`GRADLE_USER_HOME=F:/HaoChat-LocalData/gradle-home`。
  - 独立服务端实例：`http://127.0.0.1:18112`，独立数据库 `haochat_rtc_acc`，`HAOCHAT_BOOTSTRAP_TOKEN` 仅在本进程注入；验收后实例与库已停止/清理，8080 既有服务未触碰。
- 工作区状态：HEAD 无新提交；173 项已跟踪修改为跨批次历史未提交内容，验收前后未变化。产品文件基线 739 项 SHA-256 验收前后 739/739 一致（聚合 `917e317a...b23e992`）；未修改任何产品代码、测试、需求、架构、迁移或交接单。

## 资料与范围

- 需求文件：`C:/Users/m1839/OneDrive/桌面/ch/我的公司/即时通讯软件/HaoChat企业级需求规格说明书_最新版.xlsx`（只读核查，存在，56,602 B）。
- 验收条件：`docs/acceptance/HC-RTC-CALL-001.md`（15 条）。
- 开发交接单：`docs/handoffs/HC-RTC-CALL-001-development.md`（2026-12-13 17:03，最新且无对应报告）。
- 架构决策：`docs/architecture/ADR-0004-ONE_TO_ONE_RTC_CALLS.md`、`ADR-0003-SUPPLIER_NEUTRAL_RTC`。
- 契约/文档：`docs/contracts/rtc-signaling-v1.yaml`、`docs/RTC_CONFIGURATION_GUIDE.md`、`docs/RTC_CALL_MIGRATION_AND_ROLLBACK.md`、`STRUCTURE.md`、`docs/PROJECT_PLAN_M1.md`（SHA-256 `dcf7b583...`，与仓库外副本一致）、`docs/SESSION_HANDOFF.md`。
- 事实来源处理：用户指令 > 规格工作簿 > 验收条件 > 架构决策 > 交接单；未从缺失明细自行推导业务规则。
- 本次覆盖：AC-01～AC-15 的代码闭环部分；服务端全量测试、RTC 聚焦测试、V37→V38 增量迁移与空库 V1→V38、Android 编译/单测/lint、契约与文档一致性、凭据/禁止文件/diff 扫描，以及 54 项独立实时 API/DB 探针（含权限反向、跨租户、幂等/乱序/过期、忙线、多设备接听决胜、媒体 fail-closed、审计脱敏）。
- 本次未覆盖及原因：
  - 真实媒体端到端（relay 候选/NAT 穿透/真实弱网重连）：无公网域名、TLS、TURN、双独立网络设备；AC-15 明确要求与代码闭环分开记录，见 R-02。
  - APK 打包/设备安装/真机走查（麦克风永久拒绝、蓝牙耳机、音频焦点抢占、来电通知、OEM 后台）：交接单非目标且明确列为需真实设备复验，见 R-03。
  - 新鲜 NVD/CVE 与许可证正式审计：沿用项目既有外部依赖阻塞，见 R-01。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 环境与只读基线 | `git rev-parse HEAD`；`git status --porcelain`；739 文件 `sha256sum -c` | HEAD 不变；产品文件未改 | HEAD `e023a3e`；739/739 OK；173 项历史未提交修改不变 | PASS | `baseline-before.sha256`、`baseline-check-final.txt` |
| AC-01 租户/成员/设备/拉黑/开关 | 独立探针：默认租户创建 403；开启后成员创建；跨租户/非参与者/未认证读取 404/401；忙线 409；拉黑入口禁用 | 服务端拒绝越权并 fail closed | 全部符合；`RTC_FEATURE_DISABLED`/`RTC_USER_BUSY` 语义正确 | PASS | `rtc-reverse-probe.json`；`ChatScreen.kt:213` |
| AC-02 版本/幂等/乱序/过期 | 重复 create/ring 返回原结果；`expectedVersion=999` → 409；终态后旧版本 → 409 | 单调版本，重复幂等，旧版本拒绝 | create/ring 幂等命中；`RTC_VERSION_CONFLICT` 409 | PASS | `rtc-reverse-probe.json`；DB `version=4, seq=4, events=4, cmds=4` |
| AC-03 多设备接听决胜 | 为同一成员植入第二台 TRUSTED 设备；device2 accept 成功，device1 以同版本 accept 与 connected | 赢家绑定 acceptedDeviceId，输家明确终态 | device2 赢（CONNECTING，acceptedDeviceId 绑定）；device1 → 409 `RTC_ANSWERED_ELSEWHERE`；`connected` → 409 | PASS | `rtc-multidevice-probe.json`（15/15）；DB `...\|3\|3` |
| AC-04 离线/终态与审计落库 | 终态后查历史与审计；离线成员会话置 revoked 后创建 | 不建可接听假象；终态/迁移写租户隔离审计 | hangup→ENDED 且历史可查；每条迁移写入事件/命令/审计；审计 metadata 无 SDP | PASS | `rtc-reverse-probe.json`；`audit_events` 样本 |
| AC-05 信令 Outbox/契约 | signal 请求校验 `contractVersion=rtc.signaling.v1`、eventId/sequence/expiresAt | 契约字段齐全 | 返回 `rtc.signaling.v1` + eventId + sequence；`rtc.signal.v1` 主题发布 | PASS | `rtc-reverse-probe.json`；`rtc-signaling-v1.yaml` |
| AC-06 信令大小/类型/过期/隐私 | 过期句柄 → 410；70,000 字符 payload → 413；非参与者 → 404；重复 key → 原 envelope；审计检索无 `v=0`/`candidate:` | 拒绝越界，正文不入通用审计 | 410/413/404/幂等全部符合；审计无 SDP 正文 | PASS | `rtc-reverse-probe.json` |
| AC-07 媒体适配器 fail closed | 默认 `disabled` 适配器下 `connected` 与 `media-session` | 未配置媒体安全拒绝，不签发 TURN 密钥 | 两者均 503 `RTC_MEDIA_UNAVAILABLE`；`webrtc-ice-v1` 仅 HMAC 短期凭据，共享密钥仅在环境变量 | PASS | `rtc-reverse-probe.json`；`ConfiguredWebRtcMediaAdapter.java:55-60`；`.env.example` |
| AC-08 Android 呼叫入口与 UI | 静态核对 `ChatScreen.kt` 入口仅 `!chat.group` 显示；`RtcCallScreen.kt` 覆盖 OUTGOING/INCOMING/RINGING/CONNECTING/CONNECTED/RECONNECTING/ENDED/ERROR | 群聊无一对一入口；文案明确 | 入口 `if(!chat.group)`；各状态文案齐全；无媒体时显示“媒体服务未配置，已安全停止连接” | PASS | `ChatScreen.kt:212-216`；`RtcCallScreen.kt:48-57`；`MainViewModel.kt:763-782` |
| AC-09 Android 麦克风/音频/生命周期 | 静态核对 RECORD_AUDIO 按需申请、听筒/扬声器、静音、蓝牙权限声明；服务端未配置媒体不得进入 CONNECTED | 权限按需；不虚报接通 | 麦克风 `rememberLauncherForActivityResult` 按需；权限声明齐全；服务端 `connected` 503、UI 落 ERROR | PASS（含 OBS-01） | `RtcCallScreen.kt:44-46,73-88`；`AndroidManifest.xml:3-10`；OBS-01 |
| AC-10 来电通知与打开入口 | 静态核对独立频道 `haochat_incoming_calls`、POST_NOTIFICATIONS 校验、FLAG_IMMUTABLE、仅传 callId | 敏感令牌不进 PendingIntent/正文/URL | 仅 putExtra(callId)，私有可见性，FLAG_IMMUTABLE；无令牌 | PASS | `RtcIncomingCallNotification.kt` |
| AC-11 管理端受限 + 无 Web 通话客户端 | 成员 PATCH/GET 策略 403；缺确认词 400；管理审计 200；静态扫描 WebRTC API | 仅企业管理员写并审计，无 Web 通话端 | 全部符合；静态文件仅配置+审计页，无 `RTCPeerConnection/getUserMedia` | PASS | `rtc-reverse-probe.json`；`governance.html:16,40-41` |
| AC-12 V38 增量迁移与回滚 | 聚焦 `RtcCallIncrementalMigrationTest`；空库 V1→V38（全量 verify 内）；只读 V38 SQL | 空库与 V37→V38 通过；默认关闭；历史不变 | 1 项迁移测试 PASS（默认 disabled/20 并发）；V1→V38 38 迁移成功；V38 仅新增表/约束/索引，回滚文档完整 | PASS | `rtc-focused.log`；`mvn-verify.log`；`V38__one_to_one_rtc_calls.sql` |
| AC-13 契约/ADR/配置指南/仓库无密钥 | YAML 结构解析、路径比对；凭据模式与禁止文件扫描；diff 检查 | 文档齐全一致；无密钥/APK/JKS | OpenAPI 7 条 RTC 路径、59 paths，`rtc_missing=[]`；凭据命中 0；禁止文件 0；`git diff --check` 仅 LF/CRLF 警告、退出 0 | PASS | `contract-parse.log`（仓库外证据）；`credential-scan.log`；`forbidden-files.log`；`git-diff-check.log` |
| AC-14 自动化覆盖 | JDK21 全量 `./mvnw -q -B verify`；聚焦 4 类测试；Android `--rerun-tasks` 四门槛 | 全通过，计数吻合 | Maven 150 项 0/0/0；聚焦 15 项 0/0/0（ModuleBoundaries 9 + Flow 3 + Disabled 2 + Migration 1）；Android app 244、core-sync 11 项 0/0/0，40/40 tasks，Lint BUILD SUCCESSFUL | PASS | `mvn-verify.log`、`rtc-focused.log`、`android-gates.log` |
| AC-15 外部 BLOCKED 分离 | 核对交接单与配置指南对公网 TURN/TLS/真机的声明 | 代码闭环与外部 BLOCKED 分开，不宣称媒体 E2E 通过 | 交接单声明 `BLOCKED_EXTERNAL_RTC_INFRASTRUCTURE`；报告将其单列为 R-02 | PASS | 交接单第 44/58 行；`RTC_CONFIGURATION_GUIDE.md:5` |
| 工具输入修正（非产品缺陷） | 首轮 `JAVA_HOME` 用 Windows 盘符路径未生效，实跑 JDK17；改用 `/f/...` Unix 路径后重跑 | N/A | 修正后 `java -version` = 21.0.13.1，全量/聚焦/探针均以 JDK21 完成 | 不适用 | `mvn-verify.log`；本工具链日志 |

测试计数说明：全量 `verify` 使用 `-q`，汇总由 `target/surefire-reports/*.txt` 聚合得 150/0/0/0；Android 由 `CLIENT` 的 `build/test-results/**/*.xml` 聚合得 app 244、core-sync 11，均 0/0/0。日志末尾 Testcontainers 关闭后的 Hikari connection-refused/JaCoCo 警告及 Gradle Metaspace 到期警告不影响 BUILD SUCCESS。

## 企业级专项

- 权限反向测试：54 项独立实时探针全 PASS（39 + 15）。覆盖未认证 401、跨租户 404、非参与者 404、成员写/读管理策略 403、非发起人取消 403、错误确认词 400、非参与者信令 404、输家接听/连接 409、忙线 409、默认关闭/媒体 503。
- 多租户隔离：两个独立租户 A/B 全程隔离；探针创建两个隔离租户 + 一个多设备租户；V38 全部运行表含 `tenant_id` 与 `(tenant_id,id)` 复合外键；跨租户读取统一 404，不泄露对象存在性。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未改动文件域；全量 verify 中既有文件授权测试通过；本批信令正文写入 RTC 私有表、通用审计仅元数据。
- 消息幂等、重复、乱序、断网和离线补偿：呼叫命令租户/用户/幂等键唯一约束；重复 create/ring/signal 返回原持久结果；旧版本 409、过期信令 410；断线→RECONNECTING→CONNECTED 有独立命令与审计。
- 数据迁移与回滚：V37→V38 增量测试与空库 V1→V38 通过；已有租户默认 `enabled=false`、`media_enabled=false`、并发 20；回滚文档明确“关策略+回退代码保留审计 / 升级前备份恢复 / 禁止篡改 Flyway 历史”。
- 日志、敏感数据与密钥：审计 metadata 仅 state/version/conversationId/endReason；探针确认无 `v=0`/`candidate:` 正文；TURN 共享密钥仅环境变量，`webrtc-ice-v1` 仅签发 HMAC 短期凭据；仓库无密钥、APK、JKS/keystore。
- 依赖安全与许可证：本批服务端未新增 Maven/Gradle 第三方依赖；coturn 镜像需部署前固定 digest 并审计；新鲜 NVD/许可证审计沿用既有外部阻塞 R-01。
- Agent 工具授权、人工审批、失败兜底和审计：本批不包含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| OBS-01 | 一般（观察/未验证风险） | 音频焦点控制器已实现但接入点未在通话生命周期调用 | 1. `grep -rn "\.activate(\|requestAudioFocus" clients/android/app/src/main/kotlin/`，仅命中 `RtcCallAudioController.kt` 定义处与VoiceMessage 控制器；2. `RtcCallScreen.kt` 仅创建 `RtcCallAudioController` 并调用 `routeSpeaker`，未调用 `activate()/release()` | 交接单第 19 行将“音频焦点”列为已实现；当前 fail-closed 配置下无真实媒体流、不会进入 CONNECTED，故不产生可复现功能失败；一旦启用媒体，通话将不请求/释放音频焦点 | `audio-focus-callsites.txt`；`RtcCallScreen.kt:43,85`；交接单第 19/61 行 | 媒体启用前在 CONNECTING→CONNECTED 调用 `activate()`、终态调用 `release()`，并纳入真机音频焦点抢占复验 |
| R-01 | 一般（未覆盖/外部） | 新鲜 NVD/CVE 与许可证审计不可用 | NVD 返回 403/404；本批服务端未新增依赖，coturn 镜像未固定 digest | 无法对本批依赖与媒体组件作正式安全结论；生产候选前风险 | 既有项目审计记录；交接单第 60 行 | 在可用 NVD 凭据/镜像下重跑，或由安全负责人出具离线审计结论 |
| R-02 | 一般（外部 BLOCKED，AC-15 要求分离记录） | 真实媒体端到端阻塞 | 无公网域名、TLS、TURN、双独立网络设备 | 不能验证 relay 候选、NAT 穿透与真实弱网重连；**不得据此宣称真实媒体通话可用** | 交接单第 44/58 行；`RTC_CONFIGURATION_GUIDE.md:5`；`BLOCKED_EXTERNAL_RTC_INFRASTRUCTURE` | 部署 coturn + 公网 TLS 双设备复验后再单独验收媒体面 |
| R-03 | 一般（未覆盖） | APK/真机与系统级行为未验证 | 本批非目标：未打包、未安装、未做真机走查 | 麦克风永久拒绝、蓝牙耳机、音频焦点抢占、来电通知与 OEM 后台行为未验证 | 交接单第 22/61 行 | 媒体启用批次补做真机 E2E 与权限降级复验 |
| TOOL-01 | 不适用（验收工具输入） | 首轮 JDK 路径输入错误 | `JAVA_HOME` 设为 Windows 盘符路径导致 bash 未生效，实跑 JDK17 | 未影响最终结论；已修正为 Unix 路径并以 JDK21 重跑全部检查 | `mvn-verify.log`；本工具链日志 | 后续自动化统一使用 `/f/...` 形式 JAVA_HOME 并校验 `java -version` |

## 发布建议

- 是否允许进入下一阶段：是。本批代码闭环、服务端可靠性/权限/隔离、Android 静态与单测、迁移与契约均通过，可进入用户审核/部署准备；**本结论不构成生产发布批准，也不代表真实语音通话可用**。
- 必须修复项：本批无阻断项。OBS-01 在启用媒体前必须完成音频焦点接线与真机复验。
- 可接受风险及批准人：R-01（NVD/许可证）、R-02（真实媒体 E2E）、R-03（APK/真机系统级行为）均需在部署/生产候选评审时由用户或安全/变更负责人确认。
- 重验范围：媒体面可用后，另建报告重验 AC-07/AC-09/AC-10 的真实媒体与真机部分（含音频焦点、蓝牙、通知与音频焦点抢占），保留本报告不覆盖历史证据。
