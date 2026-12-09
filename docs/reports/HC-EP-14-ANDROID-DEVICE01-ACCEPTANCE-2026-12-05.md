# HC-EP-14-ANDROID-DEVICE01 独立验收报告

## 结论摘要

- 最终结论：**BLOCKED**
- 需求名称与版本：Android 16（API 36）真机核心流程只读验证；交接单任务编号 `HC-EP-14-ANDROID-DEVICE01`，交付性质为「补充真机验证记录」，无代码/接口/数据库/生产配置变更
- 被验收 Commit/hash：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`（HEAD）；客户端 `clients/android/` 未被 Git 跟踪，无法用 commit 证明，采用文件级只读核对
- 验收时间：2026-12-05 18:31–18:45（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收角色，非开发方）
- 环境：Windows 11 / Git Bash；小米 13 `2211133C`（`fuxi`）、Android 16 / API 36、序列号 `81953018`，USB ADB 连接；系统 JDK 17、Gradle Wrapper 9.6.0、daemon JVM 为项目自带 JDK 21；本机 xlsx 需求规格说明书存在
- 一句话结论：交付物身份（设备、APK 哈希、源码默认配置）可独立复核且与交接单完全一致，但**该任务 ID 在 `docs/acceptance/` 中没有对应的验收条件文件**，且交接单声称的 15 项真机流程所依赖的运行时环境（后端、adb reverse、会话数据）在验收时已拆除，无法形成可复现证据，按 `CODEBUDDY.md`「资料缺失或环境不足即 BLOCKED」判定。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（已确认存在，56,602 B；本次判定以已批准验收条件为准，不自行从 xlsx 推导业务规则）。
- 验收条件：`docs/acceptance/` 下**不存在** `HC-EP-14-ANDROID-DEVICE01.md`（目录清单已核对）。相邻且可参考但**不构成本任务批准条件**的文件：`HC-EP-14-ANDROID.md`（7 条，范围 API 26–35）、`HC-EP-14-ANDROID-UX01.md`（9 条）、`UX02.md`（6 条）、`UX03.md`（5 条）、`HC-EP-13.md`（7 条）。按 `CODEBUDDY.md`「资料缺失……不得猜测业务规则」，不把这些兄弟条件移用为 DEVICE01 的判定基准。
- 开发交接单：`docs/handoffs/HC-EP-14-ANDROID-DEVICE01-development.md`（2026-12-05 14:37:23，为 `docs/handoffs/` 中最新且无对应报告者）。同一批更晚之前还有 `HC-EP-14-ANDROID-UX01/UX02/UX03`、`HC-EP-14-ANDROID`、`HC-EP-12`、`HC-REPO-001` 无报告，依「最新」原则本次仅验收 DEVICE01。
- 本次覆盖：设备身份与 APK 哈希三方对齐、源码默认 API 地址与 Manifest 明文策略、运行期无崩溃/ANR（当前日志窗口）、强制停止后冷启动会话恢复、离线提示文案、受控预览缓存产物、权限申请状态、工作区只读边界。
- 本次未覆盖及原因：交接单 15 项真机流程中的绝大多数——登录与实时在线、旧会话失效拒绝、会话统计 2/0/1/1 与筛选、会话搜索、通讯录 4 成员/member2 检索、聊天日期层级与“内部群”、系统返回保留状态、会话偏好菜单入口、断网到恢复的完整闭环、PDF 系统打开方式选择器——均依赖验收时已拆除的后端与会话数据；无批准条件文件可映射；用户凭据由用户本人输入且未记录，验收方不得读取或使用真实客户数据。

## 工作区与完整性基线

- Git 状态：`git rev-parse HEAD` = `0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`（仅 2 条提交）。`git status --short` 共 53 项，其中 20 项已跟踪文件修改与 33 项未跟踪，均来自此前批次；本交接单本身为未跟踪文件，无本次新增产品变更。
- 客户端源码不在 Git 跟踪中（`git ls-files clients/android` 为空）。验收方以只读方式核对：交接单声称 APK SHA-256 `620623DA…E04CE`，本地 `clients/android/app/build/outputs/apk/debug/app-debug.apk`（18,736,619 B，mtime 14:23:03）与手机已安装包 `/data/app/…/base.apk` 的 SHA-256 均为 `620623da7cff6eaf5…2e04ce`，三方完全一致。
- 源码默认配置未因真机联调被改写：`build.gradle.kts:22` Debug 默认 `http://10.0.2.2:8080/`、`build.gradle.kts:28` Release `https://invalid.local/`、Manifest `usesCleartextTraffic="false"`；真机的 `127.0.0.1:8080` 来自未提交的构建属性覆盖（BuildConfig 中可见），与交接单「没有修改源码默认地址或 Release 配置」一致。
- 验收方仅新建本报告，证据写入 `target/acceptance-evidence/hc-ep14-device01/`（被 Git 忽略）；未修改产品代码、测试、需求、架构、迁移或交接单。验收前后 `git status --short` 中已跟踪修改项保持一致。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 待验收交付筛选 | 比对 `docs/handoffs/` 与 `docs/reports/` 的清单与 mtime | 取最新无报告交接单 | DEVICE01 为 2026-12-05 14:37:23，为最新；无对应报告 | PASS | 目录 `ls --time-style=full-iso` 输出 |
| 对应验收条件存在性 | `ls docs/acceptance/ \| grep -i DEVICE01` | 存在本任务 ID 的批准验收条件 | 无匹配文件；只有 HC-EP-14-ANDROID 与 UX01/02/03 | BLOCKED | 目录清单；见 B-01 |
| 设备身份 | `adb shell getprop ro.product.model/device/build.version.release/sdk/serialno` | 小米 13 / 2211133C / Android 16 / API 36 | `2211133C` / `fuxi` / `16` / `36` / `81953018`，完全一致 | PASS | `target/acceptance-evidence/hc-ep14-device01/device-identity.txt` |
| 已安装 APK 哈希 | 本地 `sha256sum` 与设备 `sha256sum base.apk` 对照交接单 | 构建物与安装物同哈希且等于交接单值 | 本地、设备均 `620623da…2e04ce`，与交接单声称一致 | PASS | `…/apk-sha256.txt` |
| 源码默认地址与明文策略 | 读取 `build.gradle.kts:21-28`、`AndroidManifest.xml:14` 与 BuildConfig | Debug 默认 10.0.2.2、Release 无效 HTTPS、拒明文 | 源码默认未被改写；Debug BuildConfig 显示联调覆盖值 `127.0.0.1:8080/` | PASS | 命令输出；BuildConfig.java |
| 崩溃/ANR 扫描 | `adb logcat -d` 过滤 `FATAL EXCEPTION`、`ANR in com.haochat` | 无产品崩溃或 ANR | 当前可读日志窗口内无命中（crash buffer 0 B，窗口不覆盖 14:xx 验证时段，属部分证据） | PASS（部分） | `…/logcat-filtered.txt` |
| 会话/离线展示 | `uiautomator dump` 读取当前前台文案 | 离线时显示恢复提示且不崩溃 | 显示“正在恢复连接”“网络连接不可用，正在等待恢复”“暂无会话”；无崩溃 | PASS | `…/ui-conversation-list.xml` |
| Keystore 会话恢复 | `adb shell am force-stop` → `monkey` 冷启动 → 读取前台 | 恢复登录态直接进入消息页，不回到登录页 | 冷启动后 `mCurrentFocus` 仍为 `MainActivity`，消息页可见（离线空态），未回到登录页 | PASS | `…/ui-coldstart-texts.txt`、命令输出 |
| 受控预览产物 | `run-as com.haochat.mobile ls -l cache/controlled-files/` | 预览写入内部缓存且权限收紧 | 存在 `preview-e983e147….bin`，130 B、`-rw-------`，mtime 14:35（与验证窗口一致） | PASS（部分） | 命令输出 |
| 通知权限状态 | 读取 `shared_prefs/haochat-permission-state.xml` | 登录后仅申请一次 | `notification-requested=true` | PASS（部分） | 命令输出 |
| 后端/映射可用性 | `netstat`、adb reverse --list、`docker ps` | 后端可达以便复跑 15 项流程 | 8080/18080/18092 无监听；`adb reverse` 为空；haochat postgres/redis 容器已退出 | BLOCKED | 命令输出；见 B-02 |
| 会话数据与账号 | 读取前台会话列表、检查凭据可得性 | 具备交接单所述 2/0/1/1 数据并可复现检索 | 当前 0 会话；用户凭据由用户本人输入且未记录，验收方不得读取/使用 | BLOCKED | `ui-coldstart-texts.txt`；见 B-02/B-03 |
| 工作区只读边界 | 验收前后 `git status --short` | 未改动产品文件 | 已跟踪修改项一致；仅新增本报告与 target/ 证据 | PASS | 命令输出 |

## 企业级专项

- 权限反向测试：本交接单无服务端/客户端权限模型变更；交接单声明未执行置顶/免打扰等状态变更。设备侧仅做只读观察与冷启动，未越权操作。因后端不可达与无验收条件文件，无法执行服务端越权/角色降级/资源归属反向探针（`BLOCKED`，本批适用范围为零变更）。
- 多租户隔离：本批无租户/数据范围/API 契约变更；未使用或切换租户。无新增风险，也未取得运行时隔离证据（`BLOCKED`，依赖后端）。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：内部缓存中存在受控预览文件（130 B、0600），与受控预览机制一致；但下载/另存为/第三方应用渲染交接单自述未执行，验收时亦无法复现。系统选择器调起仅能采信交接单自述，非可复现证据（`BLOCKED`）。
- 消息幂等、重复、乱序、断网和离线补偿：冷启动与离线提示可复现，符合“断网时保留页面并提示恢复”；“恢复后同一进程自动回到实时在线”依赖后端，未复现。消息收发交接单自述未执行（`BLOCKED`）。
- 数据迁移与回滚：交接单明确无代码/接口/数据库/配置变更；回滚为不提交、不发布、断开 USB 后 `adb reverse` 失效。静态核对一致，`PASS`（仅静态核对，无运行变更）。
- 日志、敏感数据与密钥：日志中无 token/密码/凭据输出；会话由 `haochat_secure_session.xml`（Keystore 密文）持久化；未读取凭据内容。交接单自述用户亲自输入且未记录（`PASS`，静态与只读核对）。
- 依赖安全与许可证：本批无依赖变更；NVD Key 无效的外部 `BLOCKED` 风险沿袭历史报告，未重跑。
- Agent 工具授权、人工审批、失败兜底和审计：不适用（本批无 Agent 功能）。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| B-01 | 阻断（资料） | 本任务 ID 无对应验收条件文件 | 1) `ls docs/acceptance/`；2) 无 `HC-EP-14-ANDROID-DEVICE01.md`；3) 相近文件 HC-EP-14-ANDROID/UX01/02/03 均未把 API 36 真机流程列为条件 | 无法按需求 ID 建立可判定的验收基线，按规则必须 BLOCKED | 目录清单、`CODEBUDDY.md` 事实来源与 BLOCKED 规则 | 由需求/架构方为 DEVICE01 建立批准验收单，明确 API 36 真机各项的判定标准；不得以兄弟条件代替 |
| B-02 | 阻断（环境） | 运行时验证环境已拆除，15 项流程不可复现 | 1) `netstat`：8080/18080/18092 无监听；2) `adb reverse --list` 为空；3) `docker ps`：haochat postgres/redis 已退出；4) 前台会话数 0 | 只能核对交付物身份，不能独立证明“核心流程通过” | 命令输出、`ui-coldstart-texts.txt` | 在受控测试环境重建后端、adb reverse 与交接单同等会话数据后申请重验；本次不擅自改变环境 |
| B-03 | 阻断（账号/数据） | 用户凭据未记录、验收方不得使用真实客户数据 | 1) 交接单第 16 行声明用户亲自输入且未记录；2) 验收角色禁止访问生产/真实数据 | 无法独立执行登录与旧会话失效等账号相关检查 | 交接单第 16 行、`haochat-acceptance-reviewer.md` 边界 | 提供专用测试账号与授权，或由用户提供不涉密的可复现录制/哈希化证据 |
| OBS-01 | 一般（观察） | 交接单声称的 15 项“PASS”缺少可复现证据附件 | 交接单仅有结果表，无逐步日志/截图/录屏路径或哈希 | 无法从「开发者说已测试」升级为可复现证据 | 交接单第 19–44 行 | 后续真机验证交接单附证据路径与采集时间，便于独立复核 |
| OBS-02 | 一般（观察） | 当前 APK 与 UX03 交接单哈希不同但均被真机使用 | 本次 APK `620623da…`；UX03 交接单为 `CE2F2E06…`；二者均 18,736,619 B | 不同联调构建对应不同哈希，属预期，但交接链应指明被验证 APK 的唯一来源 | `SESSION_HANDOFF.md:35-37`、`apk-sha256.txt` | 真机交接单记录构建参数与 APK 哈希，避免与相邻批次混淆 |

## 发布建议

- 是否允许进入下一阶段：**否（本次结论 BLOCKED，不构成放行或拒绝发布的结论）**。本批为只读验证记录、无产品变更，不影响既有 HC-EP-13/EP-14 结论；但不得据此宣称“API 36 真机核心流程已通过独立验收”。
- 必须补齐项：B-01 批准验收条件；B-02 可重建的测试环境与同等会话数据；B-03 测试账号与授权。三项齐备后按 15 项流程逐条重验。
- 可接受风险及批准人：无（BLOCKED 不作风险接受）。
- 重验范围：15 项真机流程全量；重点为旧会话失效、会话统计/筛选/搜索、通讯录服务端检索、日期层级与内部群、Keystore 恢复、断网到实时在线闭环、PDF 系统选择器；并重新核对 APK 哈希、设备身份、无崩溃/ANR 与工作区只读边界。
- 报告属性：本报告为验收方新建产物，保留历史报告不覆盖；同批 `HC-EP-14-ANDROID-UX01/UX02/UX03`、`HC-EP-14-ANDROID`、`HC-EP-12`、`HC-REPO-001` 仍待各自独立验收，不在本报告范围。
