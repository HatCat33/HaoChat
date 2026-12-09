# HC-NIGHT-20261205-ANDROID-UX04-UX24 独立验收报告

## 结论摘要

- 最终结论：BLOCKED
- 需求名称与版本：Android 企业协作体验整夜合并交付，UX04 至 UX24
- 被验收 Commit/hash：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 工作区状态：`master` 分支，工作区不干净；存在多项已修改文件与未跟踪的 `clients/`、`docs/acceptance/`、`docs/handoffs/` 等。交接单明确本批未提交、未推送、未发布，属于预期的工作区交付形态。
- 验收时间：2026-12-06 10:33–11:25（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者）
- 环境：Windows；JDK 21（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Android SDK `E:/download/Programming/Android/androidsdk`；Gradle Wrapper；API 35 模拟器 `emulator-5580`（Pixel 2 API 35，1080x1920）；后端 `http://127.0.0.1:8080`；凭据来源于用户指定的 `target/user-review/demo-accounts.json`，本报告不记录明文账号密码。
- 结论理由：自动化测试、Lint、Android 构建、后端 `mvn verify` 与服务端权限反向探针均通过，且已保存多个页面可达的 UI 证据；但存在阻断性证据缺陷，不能形成 PASS 结论：
  1. 验收只读基线记录显示 `clients/android/app/build.gradle.kts` 在验收过程中发生变化；当前 Debug APK 的 SHA-256 与交接单声明及设备实装 APK 不一致。
  2. 用户要求停止继续调试后，干净设备上“安装 → 登录 → 新设备验证 → 四主导航”的完整 E2E 没有闭环；已有页面证据不能替代完整链路证据。
  3. 交接单自述依赖 CVE 新鲜审计仍因 NVD 接口问题处于外部 BLOCKED，不能据此进入生产候选。
- 按验收规则，不以“代码看起来正确”“开发者声称已测”或部分截图替代完整可复现证据，也不把阻断项降级为提醒。

## 资料与范围

- 需求文件：项目规则所列需求资料目录中的《HaoChat企业级需求规格说明书_最新版.xlsx》；本合并批次的具体范围以整夜合并验收单和交接单为准。
- 验收条件：
  - `docs/acceptance/HC-NIGHT-20261205-ANDROID-UX04-UX24.md`
  - `docs/acceptance/HC-EP-14-ANDROID-UX04.md` 至 `HC-EP-14-ANDROID-UX24.md`（共 21 份）
- 开发交接单：
  - `docs/handoffs/HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`
  - UX04 至 UX24 的 21 份原子开发交接单
- 报告模板：`docs/reports/ACCEPTANCE_REPORT_TEMPLATE.md`
- 本次覆盖：
  - 最新无报告交接单识别与报告唯一性检查。
  - 21 份验收条件与同编号交接单可追溯性检查。
  - Android `app`、`core-sync` 全量单元测试、Lint、Debug/Release 构建。
  - Android APK 大小与 SHA-256 核对、设备端 APK 回读哈希核对。
  - API 35 模拟器已保存的 UI 树与截图证据复核：消息、工作台、审批、考勤、安全文件、公告、通知、搜索与收藏、群聊/群详情、通讯录、我的、设备安全。
  - 后端 `mvn verify` 全量验证。
  - 服务端权限反向探针：未认证访问、角色降级、伪造用户/租户参数、文件策略写权限、考勤规则写权限。
  - Git 提交状态、APK/构建产物/账号文件/日志是否纳入版本控制检查。
- 本次未覆盖及原因：
  - 干净设备上完整“安装 → 登录 → 新设备验证 → 四主导航”E2E 未闭环：用户要求停止继续调试，模拟器进程已取消，未重启。
  - 位置权限完整隐私链路（冷启动、登录、工作台、考勤页不请求位置；外勤确认后请求一次）未形成独立可复现文件证据；用户要求停止后未补做。
  - API 26 至 34 真机/AVD 运行证据：验收单明确列为非目标。
  - Windows、iOS 真机构建、音视频、生产签名与发布：验收单明确列为非目标。
  - 依赖 CVE 新鲜审计与许可证完整性审计：交接单记录外部 NVD 审计 BLOCKED，本次未获得可用的新结果。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 最新待验收交接单 | 列出 `docs/handoffs`、`docs/reports`，按交接单 ID 搜索已有报告 | 最新交接单存在且尚无对应报告 | 找到 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`；`docs/reports/` 无同 ID 报告 | PASS | 目录检查；`grep -rl HC-NIGHT-20261205-ANDROID-UX04-UX24 docs/reports/` 返回无结果 |
| 21 份条件可追溯 | 逐份检查 `HC-EP-14-ANDROID-UX04..24` 的验收单与交接单 | 每个编号两份资料均存在 | 21 份全部存在 | PASS | `docs/acceptance/`、`docs/handoffs/` 文件检查 |
| Android 单元测试 | `gradlew test lintDebug assembleDebug assembleRelease --no-daemon` | 0 失败、0 错误、0 跳过 | `app` 144 项、`core-sync` 11 项，合计 155 项；0 失败/错误/跳过 | PASS | `target/acceptance-evidence/hc-night-ux04-ux24/gradle-all.log`；`clients/android/*/build/test-results/**/TEST-*.xml` |
| Android Lint | 读取 `lint-results-debug.xml` | 无错误 | 13 个问题，0 Error，13 Warning | PASS | `clients/android/app/build/reports/lint-results-debug.xml` |
| Debug/Release 构建 | 同上 Gradle 统一任务 | 构建成功 | `BUILD SUCCESSFUL in 49s` | PASS | `target/acceptance-evidence/hc-night-ux04-ux24/gradle-all.log` |
| Release 安全配置 | 检查 `app/build.gradle.kts` Release 配置 | 无效 HTTPS 占位、拒绝明文、未签名 | Release `API_BASE_URL` 为 `https://invalid.local/`；产物为 `app-release-unsigned.apk` | PASS | `clients/android/app/build.gradle.kts`；APK 文件 |
| APK 哈希一致性 | 对比交接单声明、当前构建产物、设备回读 APK | 三者一致 | 交接单/设备回读均为 `dc60a248...`；当前重建 Debug 为 `79fafcb3...`，不一致 | BLOCKED | `source-baseline-before.sha256`、`baseline-changes.txt`、SHA-256 输出 |
| 只读基线 | 对比进入验收前后源码/文档基线 | 产品代码、测试、需求、架构、交接单只读 | `clients/android/app/build.gradle.kts` 哈希发生变化 | BLOCKED | `target/acceptance-evidence/hc-night-ux04-ux24/baseline-changes.txt` |
| API 35 页面可达 | 复核已保存 UI XML/截图 | 主要页面可达，无阻断级文字异常 | 消息、工作台、审批、考勤、安全文件、公告、通知、搜索/收藏、群聊/群详情、通讯录、我的、设备安全均有 UI 树证据 | PASS（页面级） | `ui-*.xml`、`screen-home.png`、`screen-attendance.png` |
| 小屏考勤快捷区 | 1080x1920 考勤页 UI 树与截图 | 三个入口完整、等宽、固定高度，仅打卡为主操作 | 已保存考勤页截图与 UI 树；证据显示“请假 / 补卡/申诉 / 打卡”存在，未见截断/重叠 | PASS（证据级） | `ui-attendance.xml`、`screen-attendance.png` |
| 新设备验证完整链路 | 干净设备安装最终 APK → 登录 → 新设备验证 → 四主导航 | 全流程可复现并保存证据 | 用户要求停止调试；未形成干净设备完整 E2E 证据 | BLOCKED | 用户指令；设备进程取消；未补齐证据 |
| 崩溃/ANR | 复核启动与巡检期间日志 | 无 `FATAL EXCEPTION`、无产品 ANR | 页面级证据未显示阻断崩溃；但因 E2E 未闭环，不能覆盖全流程 | BLOCKED | 已保存 UI 证据；日志未形成完整 E2E 归档 |
| 后端全量验证 | `JAVA_HOME=... ./mvnw -B verify` | 通过 | `Tests run: 118, Failures: 0, Errors: 0, Skipped: 0`；`BUILD SUCCESS` | PASS | `target/acceptance-evidence/hc-night-ux04-ux24/maven-verify.log` |
| 服务端权限反向 | `python server-reverse-probe.py` | 未认证拒绝；普通成员写操作拒绝；跨租户/伪造参数不能越权 | 18 项全部 PASS，0 FAIL | PASS | `server-reverse-probe.log`、`server-reverse-probe.json`、`server-reverse-probe.py` |
| Git 与敏感文件 | `git status`、`git ls-files` 检查 | 未提交/未推送；APK/build/target/账号/日志/本地配置未跟踪 | 交接单声明未提交/未推送；`git ls-files` 未发现 `target/`、`build/`、`local.properties`、`demo-accounts`、`.apk` 被跟踪 | PASS（版本控制层面） | Git 命令输出 |
| 文档一致性 | 抽查交接单、验收单、运行/兼容文档存在性与关键声明 | 与实际状态一致 | 资料存在；但因 E2E 与产物一致性阻断，无法确认全部文档声明与实际状态一致 | BLOCKED | 文档目录检查；交接单声明 |

## 企业级专项

- 权限反向测试：18/18 PASS。未认证访问审批、考勤、文件、设备端点均返回 401；普通成员访问自身允许端点返回 200；生命周期用户、考勤规则创建、文件策略写入等管理操作返回 403；伪造不可能 `userId` 被服务端拒绝；伪造租户登录被拒绝。证据：`server-reverse-probe.log`、`server-reverse-probe.json`。
- 多租户隔离：服务端探针显示伪造/跨租户登录被拒绝，普通成员读取仍受服务端范围限制；但未完成跨租户业务数据端到端读写矩阵，覆盖不完整。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：UI 证据显示受控文件“可安全预览 / 可另存为”等权限提示；服务端探针确认普通成员不能修改文件策略；文件动作的完整矩阵未逐项独立执行。
- 消息幂等、重复、乱序、断网和离线补偿：后端全量测试通过（含消息实时/Outbox/迁移相关测试）；最终 APK 上未做断网、重连、重复/乱序消息端到端复验。
- 数据迁移与回滚：后端 `DatabaseMigrationTest`、`RealtimeOutboxIncrementalMigrationTest` 通过；交接单声明本批无服务端迁移、无配置变化；回滚方案为回退 Android 展示层与文档，服务端已接受业务动作不随客户端回滚撤销。
- 日志、敏感数据与密钥：`git ls-files` 未发现 APK、构建产物、target、本地配置、账号文件或日志被跟踪；本报告不记录明文凭据；Debug 构建默认使用局域网地址，Release 使用无效 HTTPS 占位。
- 依赖安全与许可证：交接单记录依赖 CVE 新鲜审计因 NVD 官方接口问题处于外部 BLOCKED；本次未获得可用审计结论，不能宣称生产候选。
- Agent 工具授权、人工审批、失败兜底和审计（如适用）：本批非 Agent 功能交付，未适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| B1 | 阻断 | 验收只读基线被修改且 Debug 产物哈希不一致 | 1. 查看 `baseline-changes.txt`；2. 对比交接单声明 Debug SHA-256；3. 对当前 Debug APK 与设备回读 APK 执行 `sha256sum` | 无法证明“本批自动化/UI 证据对应的最终 APK”与“交接单声明交付 APK”一致，PID 产物身份链断裂 | `baseline-changes.txt`；交接单第 39 行；当前 Debug `79fafcb3...`；交接单/设备 `dc60a248...` | 恢复 `clients/android/app/build.gradle.kts` 到交接时内容；清理构建产物后重新构建；重新生成 SHA-256 并全量重验 |
| B2 | 阻断 | 干净设备完整 E2E 未闭环 | 1. 用户要求停止继续调试；2. 模拟器进程取消；3. 无新设备验证完整 UI/日志证据 | 合并验收条件 3 未能独立确认，页面可达证据不能替代完整链路 | 用户停止指令；已取消模拟器；`ui-*.xml` 仅为页面级证据 | 使用用户指定凭据，在干净 API 35 设备重跑安装、登录、新设备验证、四主导航并归档证据 |
| B3 | 阻断 | 依赖 CVE 新鲜审计未完成 | 1. 查看交接单“已知风险”；2. 发现 NVD 接口/Key 问题导致外部 BLOCKED | 不能形成生产候选或发布建议 | 交接单第 63 行 | 提供有效 NVD Key 或批准替代 SBOM/漏洞审计来源后重跑，并形成独立报告 |
| B4 | 一般/可接受风险 | API 26 至 34 未覆盖 | 查看兼容矩阵与验收单非目标 | 低版本兼容风险未验证，但本批明确列为非目标 | 交接单第 60 行；验收单非目标 | 若需发布候选，另行安排低版本 AVD/真机验收 |

## 发布建议

- 是否允许进入下一阶段：否。当前结论为 BLOCKED，不能作为 PASS 验收结论，不能据此进入生产候选或发布。
- 必须修复项：
  1. 恢复并锁定只读基线，重新构建最终 Debug APK，确保交接单、当前产物、设备实装包三方 SHA-256 一致。
  2. 在干净 API 35 设备完成安装、登录、新设备验证、四主导航完整 E2E，并保存 UI 树、截图、日志与崩溃检查证据。
  3. 补齐位置权限隐私链路的独立证据，或明确由批准人接受该项未覆盖风险。
  4. 完成依赖 CVE/许可证审计或提供经批准的替代证据。
- 可接受风险及批准人：API 26 至 34 未覆盖、WorkManager 周期补拉非即时推送、Release 未签名且使用无效 HTTPS 占位，均为交接单声明的已知风险；未提供批准人，不能视为已批准。
- 重验范围：`HC-NIGHT-20261205-ANDROID-UX04-UX24` 全量合并验收；原报告保留，不覆盖历史证据；修复后另建重验报告。
