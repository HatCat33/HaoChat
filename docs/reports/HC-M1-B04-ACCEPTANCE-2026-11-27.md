# HC-M1-B04 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：单聊可靠闭环 / HC-M1-B04
- 被验收 Commit/hash：**无**。仓库仍无初始提交（`git log` 报 `does not have any commits yet`，`git rev-parse HEAD` 失败）；本次以工作区状态与关键文件 SHA-256 绑定，见“环境绑定”段及 DEF-02。
- 验收时间：2026-11-27 15:38–15:52（Asia/Shanghai）
- 验收者：WorkBuddy（按 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md` 独立验收）
- 环境：Windows / Git Bash；系统 Java 17.0.10，验收使用项目内 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper（enforcer 校验 Java `[21,22)`、Maven `>=3.9.9`）；Spring Boot 4.2.0；Docker 26.1.4；PostgreSQL 17.7-alpine；Redis 8.4.0-alpine；验收端口 18084（主库）与 18086（增量迁移库）。8080 与 18080 被既有进程占用，未触碰。

判定说明：AC-01～AC-08 八条阻断级验收条件全部取得可复现证据；AC-09、AC-10 两条重要条件通过。未发现本批引入的功能、权限、租户隔离、数据完整性、迁移或日志泄密问题。已知/未覆盖风险（无 Git 基线、需求工作簿缺失、未做 CVE/许可证扫描、未做备份恢复与回滚演练、未做长连接压测与真实双浏览器 UI 自动化、交接单接口路径与实现不一致等）均明确列出，不掩饰、不降级为“已通过”。按结论规则判为 PASS。

## 资料与范围

- 需求文件：`HaoChat企业级需求规格说明书_最新版.xlsx` 仍未在项目中提供（R-01，既有）。本次业务规则以用户指令、`docs/acceptance/HC-M1-B04.md`（已批准，2026-11-27）和开发交接单为准，未自行补写业务规则。
- 验收条件：`docs/acceptance/HC-M1-B04.md`（10 条 AC，其中 AC-01～AC-08 为阻断级）。
- 开发交接单：`docs/handoffs/HC-M1-B04-2026-11-27-development.md`（2026-11-27 12:15，最新且此前无对应验收报告）。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Maven Wrapper、模块化单体、Spring Security、Flyway、Spring WebSocket、Testcontainers）。
- 前置批次：`HC-M1-B03` 已有 PASS 报告，验收条件中记录用户已审核通过；本次未重复验收历史交付。
- 本次覆盖：单聊会话创建/列表、文本消息幂等发送、并发序号、超过 200 条游标补齐、未读/已读游标不回退、一次性短期 WebSocket 票据、实时推送、票据复用与过期拒绝、停用账号断连及 REST 失效、跨租户/同租户非成员反向测试、`/chat` 页面安全渲染与输入校验、V1-V4 全新迁移及 V3→V4 增量迁移、审计事件与日志脱敏。
- 本次未覆盖及原因：需求工作簿逐条交叉核对（文件未提供）；在线 CVE/许可证扫描（仓库无扫描入口，角色边界禁止安装新工具）；生产规模迁移耗时、备份恢复与回滚演练（无数据副本，禁止访问生产）；长连接容量压测、跨设备推送、移动/桌面客户端与设备断网矩阵（本批声明未覆盖或未要求）；真实双浏览器 UI 自动化（以真实 HTTP/WebSocket 主流程与页面静态安全证据替代，见 R-09）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 全量构建与测试 | `JAVA_HOME=<项目内 JDK21> ./mvnw.cmd verify -Dstyle.color=never` | V1-V4 迁移成功；27 项测试全部通过、0 跳过 | EXIT=0；`Tests run: 27, Failures: 0, Errors: 0, Skipped: 0`；BUILD SUCCESS；8 个测试类全部通过 | PASS | `/tmp/b04-acceptance-verify.log`；`target/surefire-reports/*.txt` |
| AC-01 全新库迁移 | 上一步 Testcontainers PostgreSQL 17.7 | V1、V2、V3、V4 全部成功 | 日志多次出现 `Migrating schema ... version 1/2/3/4` 与 `Successfully applied 4 migrations ... now at version v4` | PASS | `/tmp/b04-acceptance-verify.log` |
| V3→V4 增量迁移（独立复验） | 新建 `accreviewb04inc`，手工执行 V1-V3 SQL；应用以 `--spring.flyway.baseline-on-migrate=true --spring.flyway.baseline-version=3` 启动 | V4 在既有 V3 库增量执行成功 | `Successfully baselined schema with version: 3`；`Successfully applied 1 migration ... now at version v4`；四张消息表存在；`flyway_schema_history` 为 `3:<< Flyway Baseline >>:true`、`4:direct messaging:true` | PASS | `/tmp/b04-app-inc.out.log`；Docker 库 `accreviewb04inc` 查询 |
| AC-02 幂等发送 | 真实 HTTP：同 `clientMessageId` 连续 POST 两次，内容不同 | 仅 1 条消息，返回同一 ID/序号，原内容不被覆盖 | 会话 `083d1aff-...` 仅 1 条；`messageId=bb61f737-...`，`sequence=1`，内容为首次内容 | PASS | `/tmp/b04-probe-rerun.log` |
| AC-03 并发连续序号 | 两账号对全新会话并发提交 10 条，再按游标同步 | 序号唯一、连续 1..10，无重复无缺口 | 10 个 201；序号 `[1..10]`；同步结果同序且 10 个唯一 ID | PASS | `/tmp/b04-probe-rerun.log` |
| AC-04 超过 200 条补齐 | 全新会话连续发送 205 条；接收方以 `limit=200` 循环按游标同步 | 自动分多页补齐全部 205 条，有序、不重复 | 分 2 页（200+5）补齐 205 条；序号精确为 1..205；205 个唯一 ID | PASS | `/tmp/b04-probe-rerun.log`；页面静态 `while(true)` 与 `limit=200` 见 AC-09 |
| AC-05 未读/已读游标 | 查询未读；已读推进到 205；再提交较小序号 10 | 未读由 205 归零；已读游标不回退 | 未读 205；已读 205 后为 0；提交 10 后仍返回 205，未读保持 0 | PASS | `/tmp/b04-probe-rerun.log` |
| AC-06 票据与实时推送 | 申请票据、建立 WebSocket、发送新消息、复用票据；再将票据过期时间改为过去后重连 | 票据不含访问令牌、60 秒过期、一次性；新消息实时到达；复用/过期被拒 | 票据长度 43、有效期 60.0s、无 `=`/`.`；实时事件 `message.created` 到达且内容正确；DB `consumed_at` 非空；复用和过期连接均失败 | PASS | `/tmp/b04-probe-rerun.log`；Docker 库 `accreviewb04` |
| AC-07 停用账号 | 成员建立 WebSocket；管理员停用；成员访问 REST；管理员向该成员发送 | 连接主动断开、令牌失效、不能继续发送 | WebSocket close code 1008（`POLICY_VIOLATION`）；`/identity/me` 401；新建会话与向停用成员发送均 404 | PASS | `/tmp/b04-probe-rerun.log` |
| AC-08 跨租户/非成员反向 | 租户乙管理员与同租户非成员分别读取、发送、已读、建会话 | 全部 404/不可见，不泄露存在性 | 7 项反向用例全部 404；响应不含会话 UUID，也不含消息正文 | PASS | `/tmp/b04-probe-rerun.log` |
| AC-09 页面与登录主流程 | 真实服务启动后 GET `/chat`、`/`、`/chat/index.html`；检查页面静态安全；REST 查找同事 | 页面 200；无手工令牌粘贴；文本节点渲染；同事查找可用 | `/chat` 与 `/` 均 200；页面含 `sessionStorage`、`current-password`、`bubble.textContent=message.content`、`while(true)`、`limit=200`；不含 `localStorage`、`innerHTML`、`Bearer eyJ`、`accessToken value=`；目录查找命中目标成员 | PASS（重要） | `/tmp/b04-probe-rerun.log`；`/tmp/b04-app.out.log` |
| AC-10 输入校验与日志脱敏 | 发送空白/4001 字文本、未认证访问；检查应用日志与审计 | 400/401；日志不出现密码、令牌或消息正文 | 空白/超长均 400 `REQUEST_VALIDATION_FAILED`；未认证 401；日志中未出现测试密码、令牌前缀、消息标记或 `Bearer eyJ`；无 ERROR/Exception | PASS（重要） | `/tmp/b04-probe-rerun.log`；`/tmp/b04-app.out.log` |
| 审计事件 | 查询验收库 `audit_events` | 三类消息审计事件存在且不含正文 | 包含 `DIRECT_CONVERSATION_OPENED`、`DIRECT_MESSAGE_SENT`、`DIRECT_MESSAGES_READ`；另有身份/停用事件 | PASS | `/tmp/b04-probe-rerun.log`；Docker 库 `accreviewb04` |
| 只读边界 | 验收前后 SHA-256 与 `git status` 对照 | 产品代码、测试、需求、架构、交接单未被修改 | 10 个关键文件哈希前后一致；Git 状态仍为 15 个未跟踪顶层条目，无 tracked 改动 | PASS | 本报告“环境绑定”段 |

说明：首次探针脚本因复用同一用户会话导致序号基线偏移，并把 Spring `CloseStatus.POLICY_VIOLATION`（实际 1008）误写为 4403，产生 4 条脚本级失败；已修正为每用例独立成员/会话与正确 close code 后重跑，最终结果 9/9 PASS。上述失败不是产品缺陷，最终证据以 `/tmp/b04-probe-rerun.log` 为准。

环境绑定（SHA-256，验收开始时记录，验收过程只读）：

- `docs/handoffs/HC-M1-B04-2026-11-27-development.md` = `e43a8989ae5961aad448dff6b817ffae33368c7bd43c6a37d332f6eab9544c40`
- `docs/acceptance/HC-M1-B04.md` = `9b6d069fe2ac54046d0ff70771a6593c2dc9b3d362b2f25bf8fddba2600120d8`
- `src/main/java/com/haochat/messaging/DirectMessagingService.java` = `9b1a42c67c960266eed8fa09d08082c2fb877886101298f1005456c0bf7f9cd4`
- `src/main/java/com/haochat/messaging/DirectMessagingController.java` = `23b91e3ef538acc9ac70c544a43a2adf3d4aa9697d40d074e50fc38b2df3616d`
- `src/main/java/com/haochat/messaging/RealtimeTicketService.java` = `533fe2c97cd7ce822f566cdf6f66fccd727385028d46dbc262f7b82eb230fad0`
- `src/main/java/com/haochat/messaging/MessagingRealtimeGateway.java` = `efdc025ffd7f3e262f41234f70e72795d2acc1e241791dc441907e2b1255a8a1`
- `src/main/resources/db/migration/V4__direct_messaging.sql` = `6ea9171efb7c2e77b3bd69502eec736125c07ee3f22dc9df01bb1d870a4883d3`
- `src/main/resources/static/chat/index.html` = `1211b5e9c45d8ca2fdabb40116f377db888b1cf5985711033c944b10ea388065`
- `src/test/java/com/haochat/messaging/DirectMessagingFlowTest.java` = `ae52aea17c493f505729fa411a9ccfc11a7e61b0fd53c56f1fdf941c76d04dd6`
- `src/test/java/com/haochat/messaging/DirectMessagingApiTest.java` = `12db7f05dac928e46c0ae564064c3935773b73c42982589de6679d79d1f8fd33`

## 企业级专项

- 权限反向测试：租户乙管理员读取/发送/已读/建会话均 404；同租户非成员读取/发送/已读均 404；停用成员的 REST 令牌 401，WebSocket 被主动断开，管理员无法继续向其发送。
- 多租户隔离：主验收租户 `accb04a1795765653640284`、租户乙 `accb04b1795765672102978`；会话、消息、成员、票据查询均带 `tenant_id`；跨租户外部 UUID 返回统一 404，不泄露存在性。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批明确不包含文件能力，未改变相关规则，不适用。
- 消息幂等、重复、乱序、断网和离线补偿：同一 `clientMessageId` 只落一条；并发 10 条序号 1..10；205 条离线消息按 200+5 两页补齐且无重复/缺口；已读游标只前进；WebSocket 票据 60 秒、一次性、不含访问令牌；断连后页面代码使用 `while(true)` + 游标循环补偿。
- 数据迁移与回滚：Testcontainers 全新库 V1→V4 成功；独立 V3 基线库增量 V4 成功，Flyway 历史为 baseline v3 + v4 success。回滚仅有文书方案（停止新版本 + 恢复升级前备份 + 禁止手工修改 Flyway 历史），**未做备份恢复演练**，列为 R-05。
- 日志、敏感数据与密钥：应用日志未出现测试密码、访问/刷新令牌前缀、`Bearer eyJ`、消息正文标记 `AC10-MARKER-...`；无 ERROR/Exception；票据仅存 DB 哈希，URL 只带一次性票据。
- 依赖安全与许可证：Spring Boot 4.2.0、Java 21.0.13.1、PostgreSQL 17.7、Redis 8.4.0；仓库无 CVE/许可证扫描入口，未做在线比对，列为 R-04。
- Agent 工具授权、人工审批、失败兜底和审计（如适用）：本批不包含 Agent，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-02（既有） | 一般 | 仓库无 Git 初始提交，无法绑定不可变 commit | `git log --oneline -5` → `does not have any commits yet` | 只能绑定工作区文件指纹，历史可追溯性不足 | 本报告环境绑定段 | 经用户授权后建立基线提交，后续验收绑定 commit |
| R-01（既有） | 资料限制 | 需求规格工作簿未提供 | 项目内查找 `HaoChat企业级需求规格说明书_最新版.xlsx` 未找到 | 无法与工作簿逐条交叉核对；本次按已批准验收条件执行，未猜测规则 | 本次查找记录 | 后续验收提供可读路径 |
| R-04（既有） | 未验证风险 | 依赖 CVE 与许可证未扫描 | 仓库无扫描入口 | 依赖漏洞与许可证合规面未知 | 交接单“已知风险” | 引入扫描任务后重验 |
| R-05（既有） | 未验证风险 | 回滚与备份恢复未演练；生产规模迁移耗时未知 | 仓库无回滚脚本；禁止访问生产 | 升级失败时恢复时间不可量化 | 交接单“部署、迁移与回滚” | 用数据副本演练后再上线 |
| R-07（本次发现） | 一般 | 交接单 WebSocket 路径与实现不一致 | 交接单写 `/ws/messaging?ticket=...`；实现与测试均为 `/ws/chat?ticket=...` | 外部按交接单接入会连不上；页面与测试均使用正确路径，功能不受影响 | 交接单第 27 行；`MessagingWebSocketConfig.java:30`；`/tmp/b04-probe-rerun.log` | 下一批修正交接单接口清单为 `/ws/chat?ticket=...` |
| R-08（本次发现） | 一般 | 交接单称 V4“只新增表”表述不精确 | `V4__direct_messaging.sql` 第 1 行还执行 `ALTER TABLE users ADD CONSTRAINT users_tenant_id_id_uk ...` | 回滚说明与变更面描述不完整；增量迁移实测成功且约束与既有主键不冲突 | V4 SQL；`/tmp/b04-app-inc.out.log` | 修正交接单变更描述，回滚方案覆盖该约束 |
| R-09（本次未覆盖） | 未验证风险 | 未做真实双浏览器 UI 自动化 | 本次以真实 HTTP/WebSocket 主流程 + 页面静态安全/循环同步检查替代 | AC-09 的浏览器交互层未自动化复现 | `/tmp/b04-probe-rerun.log` AC-09 | 需要时补充 Playwright/浏览器自动化重验 |
| R-10（既有） | 未验证风险 | 长连接容量、跨设备推送、移动/桌面端与设备断网矩阵未验证 | 交接单明确未实现/未验证 | 大规模长连接与多端可靠性未知 | 交接单“已知风险” | 后续专项压测与多端批次 |

本次新引入的阻断/严重缺陷：无。既有问题：DEF-02、R-01、R-04、R-05。本次新增文档类一般问题：R-07、R-08；未覆盖风险：R-09、R-10。R-07/R-08 不改变已批准验收条件，不构成阻断。

## 复现步骤（关键证据）

以下租户与对象保留在验收专用 Docker 数据库 `accreviewb04` 中，应用已停止，可用相同参数重启：

1. 启动主验收库应用：`F:/HaoChat/.tools/jdk21-extracted/jdk-21.0.13.1+2/bin/java -jar F:/HaoChat/target/haochat-server-0.1.0-SNAPSHOT.jar --server.port=18084 --spring.datasource.url=jdbc:postgresql://localhost:5432/accreviewb04 --spring.datasource.username=haochat --spring.datasource.password=local-haochat-password`。
2. 登录：`POST /api/v1/identity/login`，租户 `accb04a1795765653640284`，管理员 `admin` / `StrongB04!Admin`，成员 `bulkuser` / `StrongB04!Member`，租户乙 `accb04b1795765672102978` / `admin` / `StrongB04!TenantB`。令牌仅存于本次验收进程，日志未落明文。
3. 幂等：同一 `clientMessageId` 对会话 `083d1aff-3596-4c94-ad3e-b726fd65fb9e` 连续发送两次，响应 ID/序号一致。
4. 205 条补齐：会话 `2cc849de-f0eb-4f93-a6c3-8eaceb882e82`，以 `memberBulk` 令牌按 `afterSequence` 循环请求 `limit=200`，得到 200+5 两页，序号 1..205。
5. 实时与票据：`POST /api/v1/messaging/realtime-ticket` 后用 `ws://127.0.0.1:18084/ws/chat?ticket=<ticket>` 建连；复用同一票据或把该票据 `expires_at` 改为过去后重连均失败。
6. 停用断连：用 `disableuser` 票据建连后，管理员 `DELETE /api/v1/identity/users/<disableuser-id>`，连接以 1008 关闭，成员令牌返回 401。
7. 跨租户：租户乙令牌用甲会话 UUID 读/发/已读/建会话均 404；同租户 `outsider` 同样 404。
8. 增量迁移：`accreviewb04inc` 保留 V3 基线 + V4 成功历史；用 `--spring.flyway.baseline-on-migrate=true --spring.flyway.baseline-version=3` 可复现。

## 发布建议

- 是否允许进入下一阶段：**是**。HC-M1-B04 的 8 条阻断级与 2 条重要验收条件均有可复现证据；按交接单要求，`PASS` 后仍需用户审核通过方可进入 M1-B05。
- 必须修复项：无本批新增阻断项。生产放行前仍需用户确认 DEF-02、R-01、R-04、R-05、R-09、R-10 的接受方式；R-07/R-08 应在下批交接单中修正文档表述。
- 可接受风险及批准人：无 Git 基线、需求工作簿缺失、未做 CVE/许可证扫描、未做备份恢复与回滚演练、未做真实双浏览器 UI 自动化、长连接容量未验证、交接单接口路径/迁移描述不精确；均需用户确认后方可作为生产放行依据。
- 重验范围：若补充工作簿、Git 基线、安全扫描、回滚演练或浏览器自动化，应另建重验报告，不覆盖本报告。
