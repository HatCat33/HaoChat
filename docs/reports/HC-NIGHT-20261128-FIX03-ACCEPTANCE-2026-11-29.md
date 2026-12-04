# HC-NIGHT-20261128-FIX03 独立验收报告（DEF-02-01 重验）

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：新设备验证成功审计上下文补齐 / `HC-NIGHT-20261128-FIX03`（重验 FIX02 的阻断缺陷 `DEF-02-01`）
- 被验收 Commit/hash：仓库仍无首个提交（`git log` 报 `master does not have any commits yet`，`git status` 16 项未跟踪）。以交付文件基线清单 SHA-256 `0d19bdadfd4bfb45090bd7b119a6aabb38d9e32be7ac6450df9e4543a5616a22`、最终 JAR SHA-256 `aa9ce8180a5391194c44eb07d34b47c783fe5e1ccd488f1cade4cedaf5ff2666`（与交接单一致）作为交付指纹。
- 验收时间：2026-11-29 23:29–23:46（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收角色，遵循 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows 11 / Git Bash；系统 Java 17.0.10 未用于构建，构建与启动均使用项目自带 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；Docker 26.1.4；PostgreSQL 17.7-alpine、Redis 8.4.0-alpine；Node 22.23.4；Chrome/Edge headless。既有 8080/18080 服务未触碰；本次独立验收实例使用 18096，测试后已停止，`demo-accounts.json` 已还原。
- 判定说明：6 条可验证验收条件全部取得可复现通过证据；20 项独立 API/数据库反向探针全部通过；Java 60 项回归、会话浏览器 6 项、三账号浏览器 8 项均通过。未覆盖项为既有风险 R-01～R-04，不影响本次小范围审计上下文修复的发布判定，但进入生产前仍需责任人批准。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（只读存在性核验；本批仅修补审计上下文，未见与验收条件直接矛盾的业务规则需要补写）。
- 验收条件：`docs/acceptance/HC-NIGHT-20261128-FIX03.md`（6 条可验证条件 + 兼容/迁移/回滚约束）。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261128-FIX03-2026-11-29-development.md`（2026-11-29 23:27 新建，是 `docs/handoffs/` 中唯一无对应报告的最新交付）。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Maven Wrapper、Spring Security、Flyway、PostgreSQL、WebSocket、JUnit/Testcontainers）。
- 报告模板：`docs/reports/ACCEPTANCE_REPORT_TEMPLATE.md`。本报告为新建，FIX02 的 FAIL 报告及全部历史报告均保留未改动。
- 本次覆盖：Java 21 全量 60 项回归与 IdentityFlowTest 10 项定向回归；JAR 哈希复现；服务健康；全新库 V1–V11 迁移与既有库 v11 校验；真实新设备挑战 → 审核验证码 → 验证成功 API 链路；新审计的 device_id/session_id/tenant/user/target/requestId 逐字段数据库核验；access token SHA-256 与会话绑定核验；客户端伪造 deviceId/sessionId/tenantCode 被忽略核验；重放/错误码/越权反向检查；历史审计 22 行前后完全一致核验；真实浏览器会话隔离 6 项与三账号聊天/群聊 8 项；日志脱敏与前端 DOM 静态检查；产品文件只读基线 132/132。
- 本次未覆盖及原因：R-01 无 Git 基线提交，无法给出提交级 diff，以文件哈希清单替代；R-02 项目无 CVE/许可证扫描入口且验收角色不得安装工具，未形成扫描证据；R-03 备份恢复、生产规模增量、并发/容量、TLS/反向代理、多实例 WebSocket、真实短信/邮件渠道未演练；R-04 消息重复/乱序/离线补偿与文件逐动作深度浏览器探针未在本次小修复中重跑，本批未改动消息幂等/文件权限核心逻辑。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 交付识别与只读边界 | 列出 `docs/handoffs/`、`docs/reports/`；对 FIX02 的 132 文件基线清单执行 `sha256sum -c`；`git status/log` | 仅 FIX03 待验收；产品/测试/需求/架构/交接单与历史报告不变；仅新建本报告 | FIX03 唯一待验收；报告创建前后 132/132 基线文件 `OK`；相对 FIX02 基线仅 `docs/SESSION_HANDOFF.md`、`IdentityService.java`、`IdentityFlowTest.java` 三个文件变化；仓库无提交 | PASS | `target/acceptance-evidence/hc-fix03-product-sha256-before.txt` |
| 定向身份回归 | `JAVA_HOME=<项目JDK21> ./mvnw.cmd -B -Dtest=IdentityFlowTest test` | 交接单声称 10 项 0 失败 | `Tests run: 10, Failures: 0, Errors: 0`，BUILD SUCCESS；新增断言要求审计同时匹配租户、用户、事件、挑战目标、设备 ID 和会话 ID | PASS | `target/acceptance-reviewer-identity-fix03-20261129.log`；`src/test/java/com/haochat/identity/IdentityFlowTest.java:159-167` |
| 完整 Java 回归与打包 | `JAVA_HOME=<项目JDK21> ./mvnw.cmd -B verify` | 60 项 0 失败/0 错误，JAR 可复现 | `Tests run: 60, Failures: 0, Errors: 0, Skipped: 0`；BUILD SUCCESS；重新打包后 JAR SHA-256 仍为 `aa9ce818...`，与交接单一致 | PASS | `target/acceptance-reviewer-verify-fix03-20261129.log` |
| 数据库迁移 | `verify` 内 Testcontainers PostgreSQL；独立实例启动校验 | V1–V11 成功，既有库 v11 无需迁移 | 日志多次 `Successfully applied 11 migrations ... now at version v11`；独立实例日志 `Successfully validated 11 migrations`、`Schema "public" is up to date`；迁移脚本哈希未变 | PASS | `target/acceptance-reviewer-verify-fix03-20261129.log`；`target/acceptance-evidence/hc-fix03-main-app.out.log` |
| 服务健康与 JAR 一致性 | 启动独立实例（18096），`curl /actuator/health`；`sha256sum` JAR | `UP`，JAR 与交接单一致 | `{"groups":["liveness","readiness"],"status":"UP"}`；JAR 哈希一致；18080 开发者服务保持运行未触碰 | PASS | `target/acceptance-evidence/hc-fix03-main-app.out.log`；本报告执行记录 |
| AC-01 审计设备 ID | 全新租户登录第一设备 → 第二设备 428 → `POST /device-challenges` 取 `reviewCode` → `POST /device-challenges/{id}/verify`；查询 `audit_events` 与 `account_devices` | `device_id` 等于被验证设备 | 审计 `device_id=2b915b57-...-b7`，与 `DEVICE_B` 哈希对应的设备 ID 完全一致 | PASS | `target/acceptance-evidence/hc-fix03-audit-probe.py`、`.log`（checks 12） |
| AC-02 审计会话 ID | 查询验证后唯一活动会话；计算 `SHA-256(accessToken)` 与 `auth_sessions.access_token_hash` 比对 | `session_id` 等于新令牌绑定会话，会话真实存在 | 活动会话仅 1 条，`id=4014134c-...-e37a`；哈希匹配；审计 `session_id` 同值且会话 `revoked_at IS NULL` | PASS | `hc-fix03-audit-probe.log`（checks 9–11、14） |
| AC-03 上下文与敏感数据 | 验证请求注入伪造 `deviceId/sessionId/tenantCode`；设置 `X-Request-Id`；查询审计字段与 `metadata` | 服务端值生效；无验证码/令牌进入审计 | 审计 tenant/user 为 bootstrap 返回值，`target_type=DEVICE_CHALLENGE`、`target_id=challengeId`、`request_id=fx03-verify-cda62fd60f`；伪造 ID 未采用；`metadata={}` | PASS | `hc-fix03-audit-probe.log`（checks 5、15–17） |
| AC-04 历史审计不变 | 探针前/后查询全部既有 `DEVICE_CHALLENGE_VERIFIED` 行的 id/设备/会话/target/request/metadata/created_at | 旧事件不被回填、覆盖或删除 | 22 行前后逐字段完全一致；新事件仅 1 条属于本次探针租户 | PASS | `hc-fix03-audit-probe.log`（checks 11、18） |
| 失败路径与重放 | 同一挑战再次 verify；对已用挑战提交错误码；第二租户令牌远程退出第一租户设备 | 409 / 409 / 404，且目标租户会话仍可用 | 409、409、404；受害者令牌 `/me` 仍 200 | PASS | `hc-fix03-audit-probe.log`（checks 7、8、19、20） |
| AC-05 真实浏览器会话隔离 | `node tools/review/Verify-HaoChatSessionIsolationBrowser.mjs`（全新租户，本机审核验证码开启） | 6 项 PASS | `status: PASS`，6/6：身份展示、同设备旧窗口失效、活动会话数、双设备并存、当前窗口退出不误伤、整设备退出回登录页 | PASS | `target/acceptance-evidence/hc-fix03-session-browser.log` |
| AC-05 三账号聊天/群聊 | `HAOCHAT_CHAT_URL=http://127.0.0.1:18096/chat node tools/review/Verify-HaoChatThreeAccountBrowser.mjs` | 8 项 PASS，三账号实时消息与角色变更生效 | `status: PASS`，8/8；建群、群消息、管理员设置、退群、群主转让与解散均通过 | PASS | `target/acceptance-evidence/hc-fix03-three-account-browser.log`；`hc-fix03-browser-accounts.log` |
| 日志与敏感数据 | 对本次应用日志、Maven 日志、探针结果执行 `Bearer|password=|refreshToken|accessToken|验证码|PREFIX!` 计数；审计 metadata 检查 | 无令牌/验证码泄露 | 应用日志 0、Maven 日志 0；探针日志唯一命中为验收脚本用例标题 `hash(accessToken) == access_token_hash`，非敏感值；审计 `metadata={}` | PASS | 本报告执行记录；`hc-fix03-audit-probe.log:94` |
| 前端静态安全 | `grep -c innerHTML` / `textContent` 于 `src/main/resources/static/chat/index.html` | 不使用 innerHTML | `innerHTML=0`、`textContent=77` | PASS | `src/main/resources/static/chat/index.html` |
| 环境清理 | 停止 18096 实例；还原 `target/user-review/demo-accounts.json`；复核基线 | 无残留进程/文件被改 | 18096 未监听；accounts 文件哈希与备份一致 `0da01bd4...`；基线 132/132 OK | PASS | 本报告执行记录 |

首轮探针曾因验收脚本缺少设备名称/平台请求头、以及数据库列名使用 `device_identifier` 而失败，均属验收工具输入问题；修正后以最终 `hc-fix03-audit-probe.log` 20/20 为证据，不作为产品缺陷，也不作为通过依据。

## 企业级专项

- 权限反向测试：20 项独立探针中覆盖跨租户设备远程退出 404、验证挑战重放 409、错误验证码 409；被拒绝后目标租户会话仍可用。客户端伪造设备/会话/租户字段不能影响服务端审计归属。三账号浏览器脚本进一步验证普通成员退群、管理员权限实时生效、群主转让与显式确认解散。
- 多租户隔离：探针创建全新租户 A/B，租户 B 令牌不能操作租户 A 设备（404）；审计 tenant/user 均取自服务端锁定的挑战与令牌。测试租户独立于生产数据，浏览器脚本使用全新 admin/member/member2。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批仅改审计写入点，未改动文件权限核心逻辑，未重跑逐动作浏览器探针（R-04）；60 项全量回归中包含文件相关测试并全部通过。
- 消息幂等、重复、乱序、断网和离线补偿：本批未改动消息幂等/补偿逻辑，未重跑专项探针（R-04）；三账号脚本验证了实时群消息投递与连接状态，重放挑战（重复请求）得到 409。
- 数据迁移与回滚：迁移脚本哈希与 FIX02 基线一致，无新增迁移；全新库 V1–V11 通过，既有库 v11 校验通过。回滚按交接单停止应用并恢复旧版本代码即可，历史审计不得删除或改写；备份恢复演练未覆盖（R-03）。
- 日志、敏感数据与密钥：应用/Maven 日志无敏感命中；审计仅写固定列，`metadata={}`，验证码与访问/刷新令牌不入库；bootstrap token 仅通过本地请求头传递。
- 依赖安全与许可证：项目未提供 CVE/许可证扫描入口且验收角色不得安装新工具，未形成扫描证据（R-02）。
- Agent 工具授权、人工审批、失败兜底和审计：本批交付不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
|  |  | 本次未发现可复现缺陷 |  |  | 20/20 API+DB 探针、60 项 Java、6+8 项浏览器均通过 |  |

既有风险（非本次缺陷）：R-01 无 Git 基线提交；R-02 无 CVE/许可证扫描；R-03 备份恢复/生产规模/TLS/多实例/真实渠道未演练；R-04 消息幂等与文件逐动作专项未本批重跑。

DEF-02-01 复验步骤（可复现）：1) 使用项目 JDK 21 执行 `./mvnw.cmd -B verify`，确认 60 项通过且 JAR SHA-256 为 `aa9ce818...`；2) 以 `HAOCHAT_BOOTSTRAP_TOKEN=accreview-fix03-token`、`HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED=true` 在 18096 启动 JAR；3) 执行 `python target/acceptance-evidence/hc-fix03-audit-probe.py http://127.0.0.1:18096 accreview-fix03-token`；4) 检查输出中 checks 12–18：`DEVICE_CHALLENGE_VERIFIED` 的 `device_id=2b915b57-...`、`session_id=4014134c-...`，与唯一活动会话及设备一致，且 22 条历史记录逐字段未变。

## 发布建议

- 是否允许进入下一阶段：**是**（FIX03 重验 PASS；按交接单要求停止新增功能并等待用户人工审核）。
- 必须修复项：无。
- 可接受风险及批准人：R-01～R-04 需产品/安全负责人书面批准后方可进入生产阶段；本报告不代替批准。
- 重验范围：若后续改动审计写入、会话签发或设备验证链路，须重跑本报告的 20 项探针、60 项 Java 回归、两组浏览器脚本、历史审计不变性检查及 JAR 哈希核验；保留本报告与全部历史报告，另建新报告。
