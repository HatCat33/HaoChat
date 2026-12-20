# HC-NIGHT-20261211-12-ANDROID-COLLAB-UX367-UX750 独立验收报告

## 结论摘要

- 最终结论：**PASS**（仅限本批 15 条验收条件；不构成生产发布批准）
- 需求名称与版本：Android 企业协作连续迭代，UX367–UX750（8 个子批次合并）
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（`master`，与 `origin/master` 一致）
- 验收时间：2026-12-12 10:42–11:45（Asia/Shanghai）
- 验收者：WorkBuddy 独立验收角色（`haochat-acceptance-reviewer`）
- 环境：
  - Windows 11 / Git Bash；系统 JDK 17，构建使用项目自带 JDK 21 `F:/HaoChat/.tools/jdk21-extracted/jdk-21.0.13.1+2`。
  - Maven Wrapper（Spring Boot 4.2.0 父 POM）+ 本地 Docker PostgreSQL 17.7 / Redis 8.4.0。
  - Gradle Wrapper 9.6.0，`GRADLE_USER_HOME=F:/HaoChat-LocalData/gradle-home`，Android SDK 见 `clients/android/local.properties`。
  - 独立服务端实例：`http://127.0.0.1:18110`，独立数据库 `haochat_wb_20261212`，验收后进程已停止、数据库已删除；8080/既有服务未触碰。
  - 服务端 JAR SHA-256：`F:/HaoChat/target/acceptance-evidence/hc-collab-ux367-ux750/jar.sha256`。
- 工作区状态：初始 102 项未提交变更（含本批 8 份交接、8 份验收条件与产品改动）；验收期间检测到 1 项外部改动，最终 103 项，详见 OBS-01。未提交、未推送、未打包 APK、未安装、未发布生产。

## 资料与范围

- 需求文件：`C:/Users/m1839/OneDrive/桌面/ch/我的公司/即时通讯软件/HaoChat企业级需求规格说明书_最新版.xlsx`（只读核查，存在，56,602 B；共享字符串中无 UX 编号，见 R-02）。
- 验收条件：`docs/acceptance/HC-NIGHT-20261211-12-ANDROID-COLLAB-UX367-UX750.md`（15 条）及 8 份子批次验收条件。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261211-12-ANDROID-COLLAB-UX367-UX750-development.md`（2026-12-12 07:41，最新且无对应报告）。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`、`ADR-0002-DATA_ACCESS_BOUNDARIES.md`。
- 事实来源处理：用户指令 > 规格工作簿 > 验收条件 > 架构决策 > 交接单；未从缺失的 UX 明细中自行推导业务规则。
- 本次覆盖：AC-01～AC-15 中除明确列为“未覆盖/风险”的部分；服务端全量测试、Android 单测/Lint、六项质量闸门、V1→V35 与逐版本增量迁移、67 项独立实时 API 反向探针、跨租户/群外/角色越权、隐私裁剪、受控触达限频、业务空间角色、文件逐动作授权回归、日志与密钥静态检查、文档一致性。
- 本次未覆盖及原因：
  - APK 构建、安装、模拟器/真机 E2E、TalkBack、360dp、2.0 字体、深色主题、API 26–33：AC-14 明确本批未获打包指令且不得用旧包冒充。
  - NVD 新鲜 CVE 与许可证正式审计：NVD 返回 403/404，外部依赖不可用；AC-14 将其保留为生产候选前风险。
  - 生产规模、TLS、备份恢复演练：无生产环境与授权数据。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 Android/Web 职责 | 只读检查 `src/main/resources/static/admin/organization.html` 与 `chat/index.html`、OpenAPI 与结构文档 | Web 仅企业管理配置，不提供聊天客户端 | 管理页无 messaging/messages API 调用；聊天页独立存在 | PASS | 命令输出见 `target/acceptance-evidence/hc-collab-ux367-ux750/worktree.diff`；`docs/STRUCTURE.md` |
| AC-02 服务端授权与跨租户 | `mvnw -B verify` + 独立 API 探针 | 越权/跨租户/群外拒绝且不泄露对象存在性 | 137 项服务端测试 0/0/0；67 项实时探针全通过，跨租户路径 404、越权 403 | PASS | `server-verify-rerun.log`、`live-reverse-probe-clean.log/json` |
| AC-03 文件逐动作授权 | `SecureFileApiTest` / `SecureFileFlowTest` 在全量 verify 中执行 | 预览/下载/转发/外发/管理独立授权 | 7 项测试通过；未发现权限合并 | PASS | `server-verify-rerun.log` |
| AC-04 外部联系/黑名单/隐私服务端裁剪 | `externalClassificationFavoritesAndBlacklistAreTenantScopedAndAudited`、通知偏好探针 | 服务端裁剪、策略优先 | 测试通过；企业关闭预览时个人 `effectivePreviewEnabled=false` | PASS | `server-verify-rerun.log`、`live-reverse-probe-clean.json` |
| AC-05 业务空间角色 | `BusinessSpaceApiTest` + 实时探针 | 管理员/空间管理员/成员独立，跨租户管理拒绝 | 2 项测试通过；普通成员创建 403，跨租户改写 404，跨租户列表为空 | PASS | 同上 |
| AC-06 群投票 | `groupPollEnforcesManagerMembershipAndChoiceRules` + 探针 | 仅聚合票数与本人选择；截止/关闭/非法选项/越权有证据 | 单选双选项 400、成员发起/关闭 403、群外/跨租户 404、字段仅 `voteCount/selectedByMe`、关闭后 409 | PASS | 同上 |
| AC-07 群签到 | `groupCheckInEnforcesLocationPurposeMinimumVisibilityAndMakeupApproval` + 探针 | 普通成员无中心坐标/他人明细；用途确认、补签、CSV 权限 | 成员视图 `latitude=null`、`records=[]`，未确认用途 400，导出 403/管理员 200，补签审批通过 | PASS | 同上 |
| AC-08 群资料收集 | `groupCollectionRestrictsSubmissionVisibilityAndManagerExport` + 探针 | 本人材料隔离、Map 边界、关闭后写入拒绝 | 空 Map 400；成员 `submissions=[]`、导出 403；管理员可见并导出；关闭后 409 | PASS | 同上 |
| AC-09 受控重要通知 | `controlledImportantMessageRequiresManagerReasonAndHidesPendingMemberDetails` + 探针 | 角色/原因/范围/限频/确认/审计 | 成员发起 403、缺原因 400、原因过短 400、成功 201、发送者确认 403、成员无待确认身份、4th 条 429、单聊 `important=true` 403 | PASS | 同上 |
| AC-10 迁移与回滚 | 全量 verify 中 8 项迁移测试 + `git status` 迁移目录检查 | V30–V35 连续追加，历史 Flyway 未改 | V1→V35 与 V28→V29…V34→V35 全部通过；已跟踪迁移无改动，V30–V35 为新增未跟踪文件 | PASS | `server-verify-rerun.log`；`git status --porcelain src/main/resources/db/migration` |
| AC-11 Android/服务端/Lint/闸门/diff/输入边界 | `./gradlew --no-daemon --rerun-tasks :app:testDebugUnitTest :core-sync:test :app:lintDebug`；`Invoke-HaoChatAndroidQualityGates.ps1`；`git diff --check` | 全通过，失败证据保留且最终重跑覆盖 | Android 240 项 0/0/0，Lint BUILD SUCCESSFUL；闸门 6/6；`git diff --check` 退出码 0（仅 LF/CRLF 提示） | PASS | `android-tests-lint-final.log`、`quality-gates-final/summary.json`、`baseline-check-final.txt` |
| AC-12 文档一致性 | 逐批比对 8 份 acceptance/handoff、合并文档、OpenAPI、STRUCTURE、SESSION_HANDOFF | 齐全一致 | 8/8 成对存在；合并文档与 SESSION_HANDOFF 对应；OpenAPI 缺 announcements 独立路径，受控触达已在 messages 路径描述（R-03） | PASS（含观察） | `docs/acceptance/`、`docs/handoffs/`、`src/main/resources/static/openapi/haochat-v1.yaml` |
| AC-13 不修改历史/敏感物 | `sha256sum -c baseline-files.sha256`、`git status`、diff 密钥模式扫描 | 历史报告/需求未改；无密钥/日志/APK 入库 | 596 文件基线最终仅 OBS-01 一项变化；历史报告与需求未动；敏感路径与密钥字面量 0 命中 | PASS（OBS-01 除外） | `baseline-files.sha256`、`baseline-check-final.txt`、`worktree.diff` |
| AC-14 不要求 APK/截图，保留风险 | 本批未执行 assembleDebug/安装 | 不打包、不安装、不以旧包冒充 | 未生成 APK、未安装、未使用旧截图；风险见 R-01/R-02/R-03 | PASS | 本次 Gradle 命令记录；`docs/handoffs/...development.md` |
| AC-15 未提交/未推送/未发布 | `git rev-parse HEAD`、`git status --porcelain` | HEAD 不变、无 commit/push/publish | HEAD 仍为 `e023a3e`；103 项未提交；无生产部署 | PASS | 命令输出；`baseline-check-final.txt` |
| 首轮工具输入错误（非产品缺陷） | 未在 `env -i` 中传 `TEMP/TMP` 时运行 Gradle/Maven | N/A | `C:\WINDOWS\...alive` / `tomcat.0...` 写入被拒，导致 Android 编译失败、服务端 26 个 ApplicationContext 错误 | 不适用 | `android-tests-lint.log`、`server-verify.log`；修正后重跑日志为准 |
| 首轮探针输入错误（非产品缺陷） | 业务空间 PUT 缺 `status`；单聊重要消息期望 400 | N/A | 实测 400（校验）与 403（服务条款拒绝）；按代码/测试修正探针预期后 67/67 通过 | 不适用 | `live-reverse-probe-rerun.log`、`live-reverse-probe-final.log`、`live-reverse-probe-clean.log` |

测试计数说明：首轮服务端 `server-verify.log` 的 26 个错误全部来自 `java.io.tmpdir=C:\WINDOWS\` 的 `AccessDeniedException`；修正环境后 `server-verify-rerun.log` 为 `Tests run: 137, Failures: 0, Errors: 0, Skipped: 0`、`BUILD SUCCESS`、`EXIT_CODE=0`。日志末尾的 `Surefire is going to kill self fork JVM` 出现在 Testcontainers 关闭后，最终结果仍为成功。

## 企业级专项

- 权限反向测试：独立实时探针 67/67 PASS，覆盖未认证访问、成员创建投票/签到/收集/空间/受控通知被拒、群外与跨租户 404、普通成员关闭/导出/管理被拒、企业管理员非群成员范围检查、错误确认词、发送者自确认被拒、关闭后写入 409、限频 429。服务端测试另有 11 项权限反向补充、10 项群协作跨租户、14 项租户限定写入、10 项群消息读取限定。
- 多租户隔离：探针创建两个独立租户并验证跨租户空间列表为空、跨租户管理 404、跨租户投票/签到/收集 404；迁移层 V32–V35 父子关系使用 `(tenant_id,id)` 复合外键，测试通过。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：`SecureFileApiTest` 3 项、`SecureFileFlowTest` 4 项在全量 verify 中通过；包含跨租户文件、票据绑定、群移除后失效、版本与留存。
- 消息幂等、重复、乱序、断网和离线补偿：`duplicateClientMessageIdReturnsSameMessageAndUnreadStateIsConsistent`、`reliableGroupMessagesAreIdempotentOrderedAndReadCursorOnlyMovesForward`、`offlineSyncReturnsOnlyMessagesAfterCursorInOrder`、`duplicateEventIsDeliveredOnceAndTenantMismatchIsRejected` 等测试通过；实时探针确认受控通知确认幂等（重复确认 200）。
- 数据迁移与回滚：历史 Flyway 文件未修改；V30–V35 新增且空库/逐版本增量测试通过；回滚文档明确保留业务事实与表结构、依赖升级前备份，业务层优先停用/关闭任务。
- 日志、敏感数据与密钥：变更 diff 未发现 password/token/secret/api-key 字面量；`git status` 未发现 APK、日志、密钥、target/build/.tools 进入变更；控制台日志格式未记录令牌/密码。
- 依赖安全与许可证：NVD 403/404，缓存结果不能建立新鲜度，结论保持 `BLOCKED_FRESH_NVD_UPDATE`；许可证未形成独立结论，见 R-01。
- Agent 工具授权、人工审批、失败兜底和审计：本批不包含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| OBS-01 | 一般（范围外工作区变更） | 验收期间 `clients/android/app/build.gradle.kts` 被外部进程改写 | 1. 对比 `baseline-files.sha256` 与 `baseline-check-final.txt`；2. `git diff -- clients/android/app/build.gradle.kts`；3. 可见 Debug 默认 `http://10.0.2.2:8080/` 被改为 `http://127.0.0.1:8080/`，mtime 2026-12-12 11:11:20 | 与本批交接前基线不一致，且与 `docs/ANDROID_RUN_GUIDE.md` 和 `HC-EP-14-ANDROID-UX01.md` 的默认地址约定矛盾；本批 AC-14 不打包/不安装，故不作为本批阻断项，但 Android 最终测试与闸门已在变更后重跑 | `baseline-files.sha256`、`baseline-check-final.txt`、当前哈希 `b7713566...` | 开发方确认该改动是否属于本批；若非有意交付，恢复 `10.0.2.2` 并更新交接说明 |
| R-01 | 一般（未覆盖） | NVD 新鲜 CVE 与许可证审计不可用 | 运行 `tools/quality/Invoke-DependencyAudit.ps1`，NVD 返回 403/404；缓存显示 0 项但无新鲜度 | 无法对依赖安全与许可证作正式结论；AC-14 保留为生产候选前风险 | `F:/HaoChat-LocalData/test-results/night-20261212-dependency-audit`、交接单“依赖 CVE 审计”行 | 在可用 NVD 凭据/镜像下重跑，或由安全负责人出具离线审计结论 |
| R-02 | 一般（资料限制） | 需求工作簿无 UX367–UX750 编号 | 解压 xlsx 读取 `xl/sharedStrings.xml`，正则 `UX\d{3}` 命中 0 条 | 本批 384 个 UX 条目无法逐条追溯到工作簿；判定以已批准验收条件为准，未自行补规则 | 本次只读扫描输出；既有报告 R-32 | 需求负责人补充经批准的 UX 明细映射 |
| R-03 | 一般（观察） | OpenAPI 未列 `/groups/{groupId}/announcements*` 独立路径 | `grep -n announcements src/main/resources/static/openapi/haochat-v1.yaml` 无结果；受控触达仅在 messages 路径描述 | Android 公告确认接口未在契约文档中独立列出；不影响已测试的 messages 受控触达路径 | OpenAPI 文件与 `GroupController.java:217-233` | 下一批同步 OpenAPI 或说明公告接口非公开契约 |
| TOOL-01 | 不适用（验收工具输入） | 首轮临时目录与探针输入错误 | 见“执行记录”中两行 | 未影响最终结论，失败证据保留 | `android-tests-lint.log`、`server-verify.log`、`live-reverse-probe-rerun.log` | 后续自动化显式设置 `TEMP/TMP` 与 `java.io.tmpdir`，并核对 DTO 必填字段 |

## 发布建议

- 是否允许进入下一阶段：是。允许进入用户审核/生产候选准备；本结论不构成生产发布批准。
- 必须修复项：本批无阻断项；OBS-01 需在下一批交付前由开发方确认并处理。
- 可接受风险及批准人：R-01（NVD/许可证）、R-02（UX 编号追溯）、R-03（OpenAPI 公告路径）、AC-14 明确排除的 APK/E2E/API 26–33/TalkBack/360dp/2.0 字体/深色主题/系统级推送，均需由用户或变更/安全负责人在生产候选评审时确认。
- 重验范围：修复 OBS-01 后重跑 Android app/core-sync 单测、Lint 与六项闸门；NVD/许可证可用后补依赖审计；若后续获打包授权，再按 UX367–UX750 执行 APK 与 E2E 验收并另建重验报告，不覆盖本报告。
- 证据根目录：`F:/HaoChat/target/acceptance-evidence/hc-collab-ux367-ux750/`。
