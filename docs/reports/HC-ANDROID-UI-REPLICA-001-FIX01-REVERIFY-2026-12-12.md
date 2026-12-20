# HC-ANDROID-UI-REPLICA-001-FIX01 独立验收（重验）报告

## 结论摘要

- 最终结论：**PASS**（仅限本批 6 条重验条件；不构成生产发布批准）
- 需求名称与版本：HC-ANDROID-UI-REPLICA-001-FIX01（DEF-01-01 修复重验，无版本号）
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（master）；工作区不干净，134 项已跟踪修改及大量未跟踪文件，验收对象为当前工作区
- 验收时间：2026-12-12 16:48–17:06（GMT+8）
- 验收者：WorkBuddy（独立验收，`haochat-acceptance-reviewer` 角色，只读）
- 环境：
  - JDK：项目自带 Temurin 21.0.13.1+2（`F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2`）；系统默认 JDK 17 不满足构建
  - Gradle Wrapper 9.6.0；Android SDK `E:\download\Programming\Android_Sdk`（`clients/android/local.properties`）
  - 模拟器 emulator-5554（API 34）在线，但原验收条件“非目标：不生成 APK、不安装真机”，本次未使用
  - 后端 `http://127.0.0.1:8080/actuator/health` 不可达（HTTP 000），本批无需后端
  - Windows / Git Bash；Gradle 运行前显式设置 `TEMP`/`TMP` 为已存在的 `C:/Users/m1839/AppData/Local/Temp`

## 资料与范围

- 需求文件：`HaoChat企业级需求规格说明书_最新版.xlsx` 在仓库及 `F:\HaoChat-LocalData` 中均未找到；本批以专用验收条件文件为准（见 OBS-01）
- 验收条件：`docs/acceptance/HC-ANDROID-UI-REPLICA-001-FIX01.md`（6 条）；原 `docs/acceptance/HC-ANDROID-UI-REPLICA-001.md` 的“范围/非目标”作为约束
- 开发交接单：`docs/handoffs/HC-ANDROID-UI-REPLICA-001-FIX01-development.md`（2026-12-12 16:37:10，最新且无对应报告）
- 原失败报告：`docs/reports/HC-ANDROID-UI-REPLICA-001-ACCEPTANCE-2026-12-12.md`（保留未改，mtime 16:17:32）
- 本批源码变更：`ChatScreen.kt`、`ChatPresentation.kt`，新增 `ChatUnavailableActionPresentationTest.kt`；未触及服务端、权限、协议、迁移或构建配置
- 本次覆盖：AC-1～AC-6（通话入口绑定、提示文案、TalkBack 语义、三类占位集中逻辑、自动化回归与四项质量闸门、原报告保留）
- 本次未覆盖及原因：
  - 真机/模拟器点击与 TalkBack 运行时走查：原条件明确“不生成 APK、不安装真机”，且后端未启动；不以旧包截图冒充当前源码
  - 原 AC-1～AC-6 视觉项重新走查：不属于 FIX01 重验范围，沿用原报告静态结论
  - 服务端权限/多租户/消息可靠性/文件逐动作权限/迁移回滚：本批无服务端或数据变更，不适用
  - 依赖 CVE/许可证新鲜审计：环境无离线 NVD 数据源，沿用既有限制

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 待验收交付定位 | `ls -lt docs/handoffs/` 对比 `docs/reports/` | 最新交接单无对应报告 | FIX01 交接单 16:37:10 无报告；原 UI-REPLICA-001 报告 16:17:32 已存在 | PASS | 目录清单 |
| 验收条件与需求 ID | 读取 `docs/acceptance/HC-ANDROID-UI-REPLICA-001-FIX01.md` | 6 条条件可映射 | 6 条，覆盖 DEF-01-01 全部修复点 | PASS | 条件文件 |
| Commit/工作区状态 | `git rev-parse HEAD`、`git status --short` | 记录 hash 与差异 | HEAD `e023a3e…`；134 项已跟踪修改 + 未跟踪文件，验收前后数量不变 | PASS（记录风险） | 执行记录 |
| 只读基线 | `find … -print0 \| sort -z \| xargs -0 sha256sum`（排除 `.git`/`target`/`build`/`.gradle`）前后比对 | 产品文件未被改动（本报告本身除外） | 711 个产品文件聚合 SHA-256 `5e6a280d…` 前后一致；仅 Gradle 缓存文件变化，报告创建后另行新增 | PASS | `baseline-product.sha256`、`final-product.sha256`、`baseline-diff.txt` |
| AC-1 通话按钮不调用无关功能 | 静态核对 `ChatScreen.kt:183-196`，全仓 grep `Icons.Default.Call` | 通话按钮仅反馈不可用；搜索仍独立绑定发现页 | `ChatScreen.kt:189` 通话 onClick 为 `showError(unavailableChatActionNotice(CALL))`；`openCurrentChatMessageDiscovery` 仅位于搜索与更多面板；全仓仅 1 处 Call 图标 | PASS（静态） | `static-checks.txt` |
| AC-2 点击仅显示明确反馈 | 核对 `ChatPresentation.kt:13-17`、`MainViewModel.kt:2376,2535`、`HaoChatApp.kt:101-106` | 显示“通话能力尚未启用”，无导航副作用 | 文案由集中函数返回；`showError`→`updateError` 仅写 `state.error`；根层 `Snackbar` 显示 `Text(error)`；未调用导航方法 | PASS（静态） | `static-checks.txt` |
| AC-3 TalkBack 语义 | 核对 `ChatPresentation.kt:19-23`、`ChatScreen.kt:190` 及回归 XML | 语义“通话暂不可用”，不得出现“发起通话” | `contentDescription` 为 `unavailableChatActionContentDescription(CALL)` = “通话暂不可用”；源码中无“发起通话”字样；回归用例 2 项通过 | PASS | `ChatUnavailableActionPresentationTest.xml` |
| AC-4 三类占位集中逻辑 | 核对 `ChatScreen.kt:189,299,315` 与 `ChatPresentation.kt:11-23`，运行新增单测 | 通话/语音/表情统一返回明确提示 | 三处均调用集中函数；单测断言 CALL/VOICE/EMOJI 三类文案，2 项 0 失败/0 错误 | PASS | `test-counts.txt` |
| AC-5 编译、测试、Lint、空白检查 | `JAVA_HOME=<JDK21> TEMP/TMP=<有效目录> ./gradlew --rerun-tasks :app:compileDebugKotlin :app:testDebugUnitTest :core-sync:test :app:lintDebug --no-daemon` | BUILD SUCCESSFUL，40 项任务全执行 | BUILD SUCCESSFUL，40/40 executed；app 232 项、core-sync 11 项，均 0 失败/0 错误/0 跳过；Lint 生成 HTML/SARIF；`git diff --check` exit 0 | PASS | `gradle-gates-rerun.log`、`test-counts.txt`、`git-diff-check-final.log` |
| 执行过程校正说明 | 首轮命令误用 `:core-sync:testDebugUnitTest`（任务不存在）；第二轮任务 UP-TO-DATE；第三轮 `--rerun-tasks` 独立重跑 | 以独立执行结果为准 | 首轮失败与缓存轮均记录，最终以强制重跑 40/40 executed 为证据 | PASS（记录） | `gradle-gates.log`、`gradle-gates-rerun.log` |
| AC-6 历史报告保留 | `ls -l` 原报告 + 新建本重验报告 | 原报告不被覆盖，另建新报告 | 原报告 mtime 仍为 16:17:32；本文件为新建，无同名历史报告 | PASS | 目录清单 |
| 非目标与禁止文件 | APK mtime 对比、`git status`、开发方 forbidden-files 日志 | 不生成 APK/包、不提交推送 | APK 仍为 12-10/12-12 11:56 旧产物；无 commit/push；未触及构建配置 | PASS | `static-checks.txt`、开发方日志（仅参考） |

## 企业级专项

- 权限反向测试：本批仅 Android UI 占位语义与文案，未触及服务端鉴权/角色模型；不适用，未执行
- 多租户隔离：本批无服务端接口/数据变更；不适用，未执行
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未触及文件动作逻辑；不适用，未执行
- 消息幂等、重复、乱序、断网和离线补偿：本批未触及消息收发或事件处理；不适用，未执行
- 数据迁移与回滚：无数据库迁移、接口协议或配置变更；不适用，未执行
- 日志、敏感数据与密钥：新增内容仅为提示文案、语义描述和测试断言；静态核对未见新增日志、凭据或明文密钥
- 依赖安全与许可证：本批未新增依赖；无新鲜 NVD/CVE 审计数据，仍为未覆盖风险，不可解释为生产安全审计通过
- Agent 工具授权、人工审批、失败兜底和审计：本批不涉及 Agent 功能，不适用

## 缺陷与阻塞项

阻断级缺陷：**无**（DEF-01-01 已修复并通过重验）。

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| OBS-01 | 观察 | 需求规格 xlsx 仍缺失 | 在仓库与本地迭代目录检索 `*需求规格说明书*` 无结果 | 无法对照需求原文复核视觉设计；本批有完整专用验收条件，不构成阻断 | 执行记录 | 补齐需求资料后单独复核视觉项 |
| OBS-02 | 观察 | 工作区跨批次未提交改动 | `git status --short` 显示 134 项已跟踪修改及未跟踪文件 | 验收对象为工作区状态而非单一 commit，问题归属需按 diff 区分 | 执行记录 | 为本批建立独立提交或变更清单 |
| OBS-03 | 观察 | 运行时点击/TalkBack 未实机走查 | 原条件禁止生成 APK 和安装真机，且 8080 后端未启动 | 交互行为以源码绑定 + 单测为证据，未取得运行时截图/录屏 | `static-checks.txt`、健康检查 000 | 若后续授权生成 APK，补做点击与 TalkBack 走查 |
| OBS-04 | 观察 | 依赖 CVE/许可证未审计 | 环境无 NVD/许可证新鲜数据源 | 不能据此批准生产安全合规 | 既有 `BLOCKED_FRESH_NVD_UPDATE` 限制 | 由发布流程单独跟踪审计 |

## 发布建议

- 是否允许进入下一阶段：**是**（仅限 DEF-01-01 修复重验通过，可进入合入/后续迭代；不等于生产发布批准）
- 必须修复项：无
- 可接受风险及批准人：OBS-01～OBS-04 需由需求方/发布负责人确认是否接受静态证据与既有审计限制
- 重验范围：
  1. 若后续允许生成 APK，补做通话入口点击提示与 TalkBack 语义的实机走查
  2. 依赖 CVE/许可证审计单独跟踪，不并入本批 PASS 判定
  3. 需求规格资料补齐后，如需发布级视觉确认，重跑原 AC-1～AC-6 截图走查

## 附：证据路径

- `target/acceptance-evidence/hc-ui-replica-fix01/gradle-gates-rerun.log`：独立强制重跑（40/40 executed，BUILD SUCCESSFUL）
- `target/acceptance-evidence/hc-ui-replica-fix01/gradle-gates.log`：首轮错误任务名及缓存轮记录
- `target/acceptance-evidence/hc-ui-replica-fix01/test-counts.txt`：app 232 项、core-sync 11 项、新增回归 2 项的 XML 汇总
- `target/acceptance-evidence/hc-ui-replica-fix01/ChatUnavailableActionPresentationTest.xml`：新增回归用例原始结果（2 项，0 失败/0 错误/0 跳过）
- `target/acceptance-evidence/hc-ui-replica-fix01/static-checks.txt`：通话按钮绑定、文案、Snackbar 与禁止文件静态证据
- `target/acceptance-evidence/hc-ui-replica-fix01/baseline-product.sha256`、`final-product.sha256`：711 个产品文件前后 SHA-256
- `target/acceptance-evidence/hc-ui-replica-fix01/baseline.sha256`、`final.sha256`、`baseline-diff.txt`：全量清单及差异（仅 Gradle 缓存）
- `target/acceptance-evidence/hc-ui-replica-fix01/git-diff-check.log`、`git-diff-check-final.log`：空白检查 exit 0
- 开发方日志（仅参考，不作为通过依据）：`F:\HaoChat-LocalData\iterations\2026-12-12-ui-replica-fix01\`
