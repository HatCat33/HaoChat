# HC-NIGHT-20261129 独立验收报告（HC-EP-07 / HC-EP-08A–08E / HC-EP-09A–09B）

## 结论摘要

- 最终结论：**FAIL**
- 需求名称与版本：审批运行与操作、内置模板、敏感附件、固定班考勤组及 Wi-Fi/外勤原始打卡 / `HC-EP-07`、`HC-EP-08A`～`HC-EP-08E`、`HC-EP-09A`～`HC-EP-09B`（合并交接批次 `HC-NIGHT-20261129`）
- 被验收 Commit/hash：仓库仍无首个提交（`git log` 报 `master does not have any commits yet`，`git status` 16 项未跟踪）。采用交付文件指纹：164 个产品/测试/文档文件基线清单 SHA-256 `1d4c1fdc9f7f15b7eef1921ea6726ad4af8f9c720c2d002575769b5d152e0178`；最终 JAR SHA-256 `e014b19a8e2b05b47cad0efe0b778332678a1ea2b07caabf257bbcc3895c4275`（与交接单一致，全量 `verify` 重新打包后仍一致）。
- 验收时间：2026-11-30 13:01–13:35（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收角色，遵循 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows 11 / Git Bash；系统 Java 17.0.10 未用于构建，构建与启动均使用项目自带 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；Docker 26.1.4；PostgreSQL 17.7-alpine、Redis 8.4.0-alpine；Node 22.23.4；Chrome headless。既有 8080 服务未触碰；独立验收实例 18098（主流程）与 18099（迁移演练），验收后均已停止。
- 判定说明：全量 Java 回归 73 项、定向回归 14 项、三账号真实浏览器审批/考勤 22 项、会话隔离 6 项、群聊回归 8 项均通过；独立 API/数据库探针 73 项中 72 项通过。**DEF-03-01（会签加签允许把发起人本人加入本轮）可复现且违反 `HC-EP-08C` 第 2 条阻断级验收条件，按规则判 FAIL。**

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（只读解析关键条目；审批节点/模板/考勤/敏感附件方向与验收条件一致，未发现需要自行补写的业务规则）。
- 验收条件：`docs/acceptance/HC-EP-07.md`、`HC-EP-08A.md`～`HC-EP-08E.md`、`HC-EP-09A.md`、`HC-EP-09B.md`，共 8 个切片的逐条可验证条件、接口契约与迁移/回滚约束。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261129-2026-11-30-development.md`（2026-11-30 12:45 新建，12:47 更新，是 `docs/handoffs/` 中唯一无对应验收报告的最新交付；检查时其余 10 份交接单均已有历史报告）。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Maven Wrapper、Spring Security、Flyway、PostgreSQL、WebSocket、JUnit/Testcontainers）。
- 报告模板：`docs/reports/ACCEPTANCE_REPORT_TEMPLATE.md`。本报告为新建，所有历史报告未改动。
- 本次覆盖：交付文件只读基线、JAR 指纹、JDK 21 定向与全量回归、V1→V19 全新库迁移、独立 V18→V19 增量迁移与数据保留、审批定义/版本冻结/条件跳过/单人·或签·会签、撤回/催办/转交/退回/加签、五类模板、敏感附件最小预览、固定班与生效组、Wi-Fi/外勤打卡及唯一约束、跨租户 404/越权 403/重复 409/非法输入 400、审计上下文、日志脱敏与前端转义、三组真实浏览器脚本。
- 本次未覆盖及原因：R-01 无 Git 基线提交，无法给出提交级 diff，以文件哈希清单替代；R-02 项目无 CVE/许可证扫描入口且验收角色不得安装工具，未形成扫描证据；R-03 备份恢复、生产规模增量、并发/容量、TLS/反向代理、多实例 WebSocket、真实短信/邮件渠道未演练；R-04 消息重复/乱序/离线补偿与文件逐动作深度浏览器探针未在本批重跑（本批未改消息幂等核心，附件最小权限已用 API+DB 探针覆盖）；EP-08 真实下游异常补偿按已批准验收条件与交接单明确不在本批范围（项目计划列为 EP-10 联动补偿）；打卡接口对省略可选 JSON 字段的请求体返回 400（前端始终提交完整字段，真实浏览器流程通过），作为非阻断健壮性观察项记录。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 交付识别与只读边界 | 列出 `docs/handoffs/`、`docs/reports/`；164 文件基线 `sha256sum` 前后比对；`git status/log` | 仅 HC-NIGHT-20261129 待验收；产品/测试/需求/架构/交接单与历史报告不变 | 交付前/后基线逐行完全一致（164/164 OK）；相对 FIX03 基线新增或修改 54 行；仓库无提交 | PASS | `target/acceptance-evidence/hc-night-1130-product-sha256-before.txt`、`...after.txt` |
| 定向 Java 回归 | `JAVA_HOME=<项目JDK21> ./mvnw.cmd -B -Dtest=AttendanceFlowTest,ApprovalFlowTest,DatabaseMigrationTest test` | 交接单声称 4+9+1 项 0 失败 | `Tests run: 14, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS；V1→V19 全新迁移成功 | PASS | `target/acceptance-reviewer-targeted-night-20261130.log` |
| 全量 Java 回归与打包 | `JAVA_HOME=<项目JDK21> ./mvnw.cmd -B verify` | 73 项 0/0/0，JAR 可复现 | `Tests run: 73, Failures: 0, Errors: 0, Skipped: 0`；BUILD SUCCESS；JAR SHA-256 与交接单一致 | PASS | `target/acceptance-reviewer-verify-night-20261130.log` |
| 服务健康与指纹 | 独立实例 18098 启动；`curl /actuator/health`；`sha256sum` JAR | `UP`，JAR 一致 | `{"groups":["liveness","readiness"],"status":"UP"}`；JAR `e014b19a...`；8080 未触碰 | PASS | `target/acceptance-evidence/hc-night-1130-main-app.out.log` |
| 独立 API/DB 探针（73 项） | `python target/acceptance-evidence/hc-night-1130-api-probe.py http://127.0.0.1:18098 accreview-night-1130-token haochat_accreview_1130 probe`（先以 `setup` 建全新租户 A/B） | 全部阻断级条件通过 | 72 PASS / 1 FAIL；唯一失败为 AC08C 发起人加签（见缺陷表） | FAIL | `target/acceptance-evidence/hc-night-1130-api-probe.py`、`.log`、`hc-night-1130-setup.json` |
| EP-07 定义/版本/条件/多人节点 | 探针 AC07-*：成员建定义 403、非法结构 400、发布版本 1、条件未命中跳过、单人/ANY/ALL、跨租户 404、重复决定 409、停用后发起 404/409 | 按验收条件逐条通过 | 15/15 通过；轨迹 `device_id/session_id/request_id` 均非空 | PASS | `hc-night-1130-api-probe.log` checks AC07-* |
| EP-08A 撤回/催办/转交 | 探针 AC08A-*：非申请人 403/409、五分钟重复催办 409、通知仅当前待办人、撤回取消全部待办、转交后原处理人 404 | 权限与状态契约成立 | 10/10 通过 | PASS | `hc-night-1130-api-probe.log` checks AC08A-* |
| EP-08B 退回上一节点 | 探针 AC08B-*：第一节点拒绝、上一节点新轮次、历史任务只追加 | 轮次与历史不可变 | 3/3 通过；退回后生成第 2 轮待办，历史 APPROVED/CANCELLED 任务保留 | PASS | `hc-night-1130-api-probe.log` checks AC08B-* |
| EP-08C 会签加签 | 探针 AC08C-*：非处理人 404、发起人本人、**本轮已有处理人**、会签语义、通知与轨迹 | 发起人不可被加签 | 4/5 通过；**发起人本人加签返回 200 且落库**（DEF-03-01） | FAIL | `hc-night-1130-api-probe.log` check `AC08C-发起人不可加签400` |
| EP-08D 内置模板 | 探针 AC08D-*：五类目录、成员复制 403、管理员复制为 DRAFT 并发布、未知模板 404 | 目录无租户数据、复制隔离 | 5/5 通过 | PASS | `hc-night-1130-api-probe.log` checks AC08D-* |
| EP-08E 敏感附件 | 探针 AC08E-*：上传、绑定、参与者预览票 200、下载 404/403、非参与者与管理员 404、文件权限集合仅 `VIEW_METADATA+PREVIEW`、文件审计上下文 | 最小预览授权与独立审计 | 8/8 通过 | PASS | `hc-night-1130-api-probe.log` checks AC08E-* |
| EP-09A 班次与考勤组 | 探针 AC09A-*：成员 403、非法班次 400、跨租户班次 404/成员 400、生效日期、重叠 409 且无半条数据 | 配置权限与事务性 | 8/8 通过 | PASS | `hc-night-1130-api-probe.log` checks AC09A-* |
| EP-09B 打卡 | 探针 AC09B-*：无组 409、WiFi/外勤互斥与隐私 400、重复 409、管理员按日查询 200、成员 403、跨租户空列表、401、原始记录与审计上下文 | 不可变原始记录与隔离 | 10/10 通过 | PASS | `hc-night-1130-api-probe.log` checks AC09B-* |
| V18→V19 增量迁移 | 18099 以 `SPRING_FLYWAY_TARGET=18` 启动，API 植入 1 班次/1 组/1 成员；停止后以默认目标重启 | V18→V19 成功、数据保留、唯一约束生效 | 日志 `Successfully applied 1 migration ... now at version v19`；`max(version::int)=19`；数据计数 1/1/1/2 保留；打卡 201、重复 409 | PASS | `hc-night-1130-mig-v18.out.log`、`hc-night-1130-mig-v18-seed.log`、`hc-night-1130-mig-v19.out.log`、`hc-night-1130-mig-v19-probe.log` |
| 三账号审批/考勤浏览器 | `HAOCHAT_CHAT_URL=http://127.0.0.1:18098/chat node tools/review/Verify-HaoChatThreeAccountApprovalBrowser.mjs` | 22 项 PASS | `status: PASS`，22/22 | PASS | `target/acceptance-evidence/hc-night-1130-three-account-approval-browser.log` |
| 会话隔离/群聊回归 | `Verify-HaoChatSessionIsolationBrowser.mjs`、`Verify-HaoChatThreeAccountBrowser.mjs` | 6 项、8 项 PASS | 均 `status: PASS`（6/6、8/8） | PASS | `hc-night-1130-session-browser.log`、`hc-night-1130-three-account-browser.log` |
| 日志脱敏与静态安全 | 对应用日志、Maven 日志统计 `Bearer / password= / refreshToken / accessToken / 验证码 / 验收口令`；源码密钥式赋值扫描；`innerHTML`/转义计数 | 无敏感值泄露 | 三类日志全部 0 命中；源码扫描 0 命中；聊天页 `innerHTML=0`、`textContent=274`；组织页 3 处 `innerHTML` 的 8 个动态字段均经 `escapeHtml` | PASS | 本报告执行记录；`src/main/resources/static/chat/index.html`、`admin/organization.html` |
| 环境清理 | 停止 18098/18099；复核基线与 `demo-accounts.json` | 无残留、产品文件未变 | 两端口不再监听；基线 164/164 一致；`demo-accounts.json` SHA-256 `2fce4c65...` 未变 | PASS | 本报告执行记录 |

首轮探针曾因验收脚本字段名（`watchers` 应为 `watcherUserIds`）、确认词（`RETURN_APPROVAL` 应为 `RETURN_APPROVAL_TASK`）、通知列名（`resource_id`）、打卡请求体省略可选字段、排序列名及结果解包错误而失败；均为验收工具输入问题，已在脚本中修正并以最终 `hc-night-1130-api-probe.log`（72/73）作为证据，不作为产品缺陷，也不作为通过依据。

## 企业级专项

- 权限反向测试：独立探针覆盖未认证 401、普通成员管理接口 403、非待办人决定/转交/加签 404、跨租户资源 404、非申请人催办 403/撤回 409、重复决定/催办/撤回/打卡 409、非法结构与互斥字段 400、下载票被拒 404/403。客户端不能通过请求体指定租户。
- 多租户隔离：探针创建全新租户 A/B；B 管理员读取 A 的定义/实例均 404、发布 A 定义 404、查询 A 的考勤记录返回空列表；通知、审计、附件权限与打卡记录均带服务端租户条件。浏览器回归使用独立于生产的 demo 租户。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：审批附件绑定后仅授予 `VIEW_METADATA+PREVIEW`，预览票 200、下载票被拒；非参与者、纯管理员、跨租户用户均 404；文件审计保留设备/会话/请求 ID。逐动作深度浏览器探针未重跑（R-04）。
- 消息幂等、重复、乱序、断网和离线补偿：本批未改动消息内核；三账号实时群聊与会话隔离浏览器回归通过；重复审批动作与重复打卡均返回 409 且不覆盖原记录。消息专项探针未重跑（R-04）。
- 数据迁移与回滚：全新库 V1→V19 与既有 V18 基线库增量到 V19 均通过，数据保留且 V19 唯一约束生效；迁移脚本只读核验。回滚按交接单停止写入、恢复旧应用版本、保留 V12–V19 表/列/历史与 Flyway 历史；备份恢复演练与生产规模锁等待未覆盖（R-03）。
- 日志、敏感数据与密钥：应用/Maven 日志 0 敏感命中；审计仅写固定列，附件内容不复制进审批表或日志；需求规格、测试口令仅在本地请求头传递。
- 依赖安全与许可证：项目未提供 CVE/许可证扫描入口且验收角色不得安装工具，未形成扫描证据（R-02）。
- Agent 工具授权、人工审批、失败兜底和审计：本批交付不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-03-01 | 阻断 | 会签加签未禁止把发起人本人加入本轮 | 1) 以项目 JDK 21 执行 `./mvnw.cmd -B verify`，用 JAR 在独立实例启动（本次 18098，全新库）；2) 管理员建定义 `加签测试…`（节点审批人 = `approver`），申请人 `member` 发起；3) 当前待办人 `approver` 调用 `POST /api/v1/approvals/tasks/{taskId}/countersign`，body `{"userId":"<发起人 member 的 userId>","reason":"发起人"}`；4) 观察返回 **HTTP 200**；5) 查库：`approval_task_countersigns.added_user_id = approval_instances.applicant_user_id`，且新增待办分配给发起人 | 违反 `HC-EP-08C.md` 第 2 条“新增处理人不能是发起人本人”；前端 `index.html` 的加签下拉也只过滤自己与本轮已有处理人，未过滤申请人，可通过 API 与 UI 触发；发起人可成为自己的审批人，破坏审批独立性 | `target/acceptance-evidence/hc-night-1130-api-probe.log` check `AC08C-发起人不可加签400`；租户 `accreview1130a9da201b8`，实例 `fd6deceb-778b-41a4-81f0-dfd35273f645`，源任务 `141c9b93-915c-48aa-9ef6-68ff00ebf4fb`，发起人/被加签人 `3777709a-07a3-41ca-bc85-3eb74bddc7cb`，审计 `APPROVAL_TASK_COUNTERSIGNED`，前端 `static/chat/index.html` 加签候选过滤逻辑 | 服务端 `ApprovalService.countersign` 增加“目标用户不得等于实例 `applicant_user_id`”校验并返回 400；前端同步过滤申请人；修复后保留本报告并另建重验报告 |

既有风险（非本次缺陷）：R-01 无 Git 基线提交；R-02 无 CVE/许可证扫描；R-03 备份恢复/生产规模/TLS/多实例/真实渠道未演练；R-04 消息幂等与文件逐动作专项未重跑；非阻断观察：打卡接口对省略可选字段的 JSON 请求体返回 `REQUEST_BODY_INVALID`（前端提交完整字段，浏览器流程通过）。

## 发布建议

- 是否允许进入下一阶段：**否**。本批存在阻断级缺陷 DEF-03-01，按交接单约定下一批不得在 `PASS` 前启动；修复后须重验并另建报告。
- 必须修复项：服务端禁止发起人被加签为本轮处理人（HTTP 400），前端加签候选同步排除发起人；补充覆盖该反向用例。
- 可接受风险及批准人：R-01～R-04 需产品/安全负责人书面批准后方可进入生产阶段；本报告不代替批准。真实下游异常补偿继续按已批准范围留待 EP-10。
- 重验范围：重跑 73 项 Java 全量回归、73 项 API/DB 探针（重点 `AC08C-发起人不可加签400`）、三账号审批/考勤 22 项浏览器流程、V18→V19 增量迁移、JAR 与文件基线哈希核验；保留本报告与全部历史报告，另建重验报告。
