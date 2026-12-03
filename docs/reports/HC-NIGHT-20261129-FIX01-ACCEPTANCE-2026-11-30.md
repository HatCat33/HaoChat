# HC-NIGHT-20261129-FIX01 独立验收报告（DEF-03-01 重验）

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：禁止将审批申请人加签为本轮处理人 / `HC-NIGHT-20261129-FIX01`（原阻断缺陷 `DEF-03-01`，原验收条件 `HC-EP-08C` 第 2 条）
- 被验收 Commit/hash：仓库仍无首个提交（`git log`：`master does not have any commits yet`；`git status` 16 项未跟踪）。采用交付指纹：171 个产品/测试/文档文件基线清单 SHA-256 `8ce1ab70da85f8fa704676f7b829c444ea6c4899eadceae2f0e019dcab5fd0d8`（验收前后 171/171 OK）；最终 JAR SHA-256 `063d510e5ff13c5355aa8730d68519118e1d2cc1af86c4834569b3271bd073ad`，与交接单一致，全量 `verify` 重新打包后不变。
- 验收时间：2026-11-30 15:10–15:34（Asia/Shanghai）
- 验收者：WorkBuddy（遵循 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`，只读独立验收）
- 环境：Windows 11 / Git Bash；系统 JDK 17.0.10 未用于构建，构建与启动使用项目自带 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；Docker 26.1.4，PostgreSQL 17.7-alpine、Redis 8.4.0-alpine；Node 22.23.4；Chrome headless。既有 8080/18080 服务未触碰；独立验收实例 `127.0.0.1:18100` + 独立库 `haochat_fix01b_check`，验收后已停止。
- 判定说明：6 条验收条件全部有可复现证据。独立 API/DB 探针 24/24；`ApprovalFlowTest` 9/9；全量 Java 回归 73/73（0 失败、0 错误、0 跳过）；三账号审批/考勤真实浏览器 23/23（含“加签候选排除申请人”）；会话隔离浏览器 6/6。原 `DEF-03-01` 已不可复现，服务端返回 HTTP 400 且无任何副作用。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（历史验收已只读取证；本次未发现与验收条件冲突的业务规则；文件不在仓库内，本批未重复解析）。
- 验收条件：`docs/acceptance/HC-NIGHT-20261129-FIX01.md`（6 条），上游 `docs/acceptance/HC-EP-08C.md` 第 2 条“新增处理人不能是发起人本人”。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261129-FIX01-2026-11-30-development.md`（2026-11-30 14:56，是 `docs/handoffs/` 中唯一尚无对应验收报告的最新交付；其余 11 份开发交接单均已有历史报告）。
- 原失败报告：`docs/reports/HC-NIGHT-20261129-ACCEPTANCE-2026-11-30.md`（保留未改动，`DEF-03-01` 为本报告重验对象）。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Maven Wrapper、Spring Security、Flyway、PostgreSQL、JUnit/Testcontainers）。
- 报告模板：`docs/reports/ACCEPTANCE_REPORT_TEMPLATE.md`。本报告为新建，未覆盖任何历史报告。
- 本次覆盖：服务端加签拒绝分支、拒绝后待办/加签历史/通知/轨迹/审计/附件权限零副作用、客户端伪造字段无效、合法加签与会签推进、非待办人/跨租户/已处理/离职成员/重复处理人/空输入反向规则、Web 候选过滤、全量 Java 回归、真实浏览器审批与考勤流程、会话隔离、V1→V19 全新迁移与 JAR/文件指纹、日志脱敏与静态安全。
- 本次未覆盖及原因：R-01 无 Git 基线提交，无法给出提交级 diff，以文件哈希清单替代；R-02 项目无 CVE/许可证扫描入口且验收角色不得安装工具，未形成扫描证据；R-03 备份恢复、生产规模增量、并发/容量、TLS/反向代理、多实例 WebSocket、真实短信/邮件渠道未演练；R-04 消息幂等/乱序/离线补偿与文件逐动作深度浏览器探针未在本批重跑（本批未改消息内核，拒绝分支对附件权限的副作用已用数据库快照覆盖）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 交付识别与只读边界 | 列出 `docs/handoffs/`、`docs/reports/`；171 文件基线 `sha256sum -c` 前后比对；`git status/log` | 仅 FIX01 待验收；产品/测试/需求/架构/交接单与历史报告不变 | 基线 171/171 前后一致；相对上一批基线 8 个文件变化（4 个为本次修复：`ApprovalService.java`、`chat/index.html`、`ApprovalFlowTest.java`、`Verify-HaoChatThreeAccountApprovalBrowser.mjs`；4 个为会话说明与自动化脚本）；仓库无提交 | PASS | `target/acceptance-evidence/hc-fix01-product-sha256-before.txt`、`hc-night-1130-product-sha256-before.txt` |
| 定向 Java 回归 | `JAVA_HOME=<项目JDK21> ./mvnw.cmd -B -Dtest=ApprovalFlowTest test` | 交接单声称 9 项 0 失败 | `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS | PASS | `target/acceptance-reviewer-targeted-fix01-20261130.log` |
| 全量 Java 回归与打包 | `JAVA_HOME=<项目JDK21> ./mvnw.cmd -B verify` | 73 项 0/0/0，JAR 可复现 | `Tests run: 73, Failures: 0, Errors: 0, Skipped: 0`；BUILD SUCCESS；JAR SHA 与交接单一致 | PASS | `target/acceptance-reviewer-verify-fix01-20261130.log`、`target/surefire-reports/` |
| 独立实例、健康与迁移 | 以 JDK21 启动 JAR（18100，独立库 `haochat_fix01b_check`）；`curl /actuator/health` | `UP`，V1→V19 全新迁移成功 | `{"groups":["liveness","readiness"],"status":"UP"}`；日志 `Successfully applied 19 migrations ... now at version v19` | PASS | `target/acceptance-evidence/hc-fix01b-main-app.out.log`、`hc-fix01b-main-app-browser.out.log` |
| AC-01 服务端拒绝 | 当前待办人调用 `POST /api/v1/approvals/tasks/{taskId}/countersign`，`userId` = 申请人 | HTTP 400 | HTTP 400，`REQUEST_REJECTED`，消息“不能将审批申请人加签为处理人”，requestId `89820ee8-…` | PASS | `hc-fix01b-api-probe.log` check `AC01-申请人作为加签目标返回400` |
| AC-02 零副作用 | 拒绝前后数据库六类快照：待办、加签历史、加签通知、审批轨迹、通用审计、文件权限；并重复拒绝和伪造 `applicantUserId` 字段 | 全部不变 | `tasks=1, countersigns=0, notifications=0, traces=0, audit=0, file_permissions=64` 前后完全相同；重复拒绝与伪造字段仍 400 且快照不变 | PASS | `hc-fix01b-api-probe.log` checks `AC02-*`；`hc-fix01b-api-probe.py` |
| AC-03 合法加签与会签 | 加签同租户在职管理员；检查历史/通知/轨迹/审计字段；两人依次同意 | 200；历史来自服务端身份；全部同意后 `APPROVED` | 200；`added_user_id`/`added_by` 为服务端审批人与管理员；通知发给新增处理人；轨迹设备/会话/请求 ID 非空；审计 `APPROVAL_TASK_COUNTERSIGNED`；一人同意仍 `PENDING`，两人同意 `APPROVED` | PASS | `hc-fix01b-api-probe.log` checks `AC03-*` |
| AC-04 Web 候选过滤 | 三账号真实浏览器脚本读取“会签加签成员”下拉选项 | 不含申请人/当前操作者/本轮已有处理人 | 脚本断言 `加签候选不应包含申请人` 未触发；静态核验 `index.html` 过滤条件含 `option.value===instance.applicantUserId`，并保留本人与本轮处理人过滤 | PASS | `hc-fix01b-three-account-approval-browser.log`；`src/main/resources/static/chat/index.html` |
| AC-05 既有拒绝规则 | 非当前待办人、跨租户、已处理待办、离职成员、重复处理人、空目标、空原因反向探针 | 404/409/400 保持原契约 | 非待办人 404、跨租户 404、已处理 409、离职成员 400、重复处理人 409、空目标 400、空原因 400、合法加签 200 | PASS | `hc-fix01b-api-probe.log` checks `AC05-*`（24/24） |
| AC-06 浏览器与安全 | 三账号审批/考勤脚本、会话隔离脚本、`node --check`、密钥扫描、`innerHTML` 计数、日志敏感串扫描 | 全部通过；0 敏感命中 | 23/23、6/6 PASS；两个脚本语法 OK；密钥式赋值 0 命中；聊天页 `innerHTML=0`、`textContent=274`；应用与构建日志 0 敏感命中 | PASS | `hc-fix01b-three-account-approval-browser.log`、`hc-fix01b-session-browser.log`、本报告执行记录 |
| 环境清理与指纹 | 停止 18100；复核端口、基线与 JAR | 无残留、产品文件未变 | 18100 无 LISTENING（仅 TIME_WAIT）；8080/18080 未触碰；171/171 OK；JAR SHA 不变；`demo-accounts.json` 未被本次验收修改（mtime 14:49 早于验收开始） | PASS | `netstat` 输出、`sha256sum -c`、`stat` 输出 |

探针曾因验收脚本输入问题失败（multipart 字段名、待办响应解包、把操作者自己作为加签目标、跨租户目标选成操作者本人、上一轮遗留的离职成员状态），均为验收工具/数据输入问题，已逐项修正并重跑；最终以 `hc-fix01b-api-probe.log`（24/24 PASS）为准，不作为产品缺陷，也不作为通过依据。

## 企业级专项

- 权限反向测试：独立探针覆盖非当前待办人 404、跨租户 404、已处理待办 409、失效成员 400、重复处理人 409、空目标/空原因 400；申请人身份取自服务端锁定实例，请求体伪造 `applicantUserId`/`tenantId` 不改变判定；客户端过滤不作为授权依据。
- 多租户隔离：新建租户 A/B；B 管理员对 A 待办加签返回 404；B 成员作为目标不改变 A 实例的加签身份；浏览器回归使用独立于生产的 demo 租户。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：拒绝路径对文件权限表零副作用（快照 64→64）；合法加签与敏感附件预览行为由浏览器脚本与既有 API 探针覆盖；逐动作深度浏览器探针未重跑（R-04）。
- 消息幂等、重复、乱序、断网和离线补偿：重复加签拒绝保持 400 且无重复记录；重复打卡由浏览器脚本验证 409；消息专项探针未重跑（R-04）。
- 数据迁移与回滚：全新库 V1→V19 成功；本次无新迁移、无配置变化、Flyway 仍为 V19；回滚仅需恢复应用代码与 Web 静态资源，不得删除或改写审批、加签历史、审计及历史报告。备份恢复/生产规模未演练（R-03）。
- 日志、敏感数据与密钥：应用日志与 Maven 日志敏感串 0 命中；源码密钥式赋值 0 命中；聊天页无 `innerHTML`，动态文本使用 `textContent`；审批敏感表单未复制进日志或加签历史。
- 依赖安全与许可证：无 CVE/许可证扫描入口且验收角色不得安装工具，未形成扫描证据（R-02）。
- Agent 工具授权、人工审批、失败兜底和审计：本批交付不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| — | — | 本次重验未发现可复现的新缺陷或遗留阻断缺陷 | 原 `DEF-03-01` 复现步骤（当前待办人对申请人发起加签）现返回 HTTP 400 且数据库六类计数不变 | `HC-EP-08C` 第 2 条与 FIX01 六条验收条件均满足 | `hc-fix01b-api-probe.log`、`hc-fix01b-three-account-approval-browser.log` | 保留原 FAIL 报告；按交接单等待用户审核后再启动后续 EP |

既有风险（非本次缺陷，沿用原报告）：R-01 无 Git 基线提交；R-02 无 CVE/许可证扫描；R-03 备份恢复/生产规模/TLS/多实例/真实渠道未演练；R-04 消息幂等与文件逐动作专项未重跑。非阻断观察：本次多轮探针失败均为验收脚本输入问题，已在最终日志中修正。

## 发布建议

- 是否允许进入下一阶段：**否（验收层面 PASS，但按交接单仍须先经用户审核，用户通过前不得开始后续 EP）**
- 必须修复项：无。
- 可接受风险及批准人：R-01～R-04 需产品/安全负责人书面批准后方可进入生产阶段；本报告不代替批准。
- 重验范围：若后续对 `ApprovalService.countersign` 或 Web 加签候选过滤再次改动，需重跑本报告中的服务端 400/零副作用探针、24 项 API/DB 反向探针、73 项 Java 全量回归与三账号浏览器 23 项检查；原 FAIL 报告 `docs/reports/HC-NIGHT-20261129-ACCEPTANCE-2026-11-30.md` 与本报告均须保留。
