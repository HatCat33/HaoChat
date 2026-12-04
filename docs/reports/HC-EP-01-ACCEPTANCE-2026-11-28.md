# HC-EP-01 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：群生命周期与可靠群消息 / HC-EP-01
- 被验收 Commit/hash：**无**。仓库已初始化但 `master` 分支尚无提交（`git log` 报 `does not have any commits yet`），工作区 16 个顶层条目全部未跟踪。本次以文件 SHA-256 指纹、日志与数据库查询结果绑定证据（见“环境绑定”）。
- 验收时间：2026-11-28 13:55–14:16（Asia/Shanghai）
- 验收者：WorkBuddy（`haochat-acceptance-reviewer`，独立验收）
- 环境：Windows；项目内 JDK 21.0.13.1（系统 Java 17 未用于构建）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；PostgreSQL 17.7（Docker `haochat-postgres-1`）；Redis（`haochat-redis-1`）；Docker Desktop 26.1.4；Node 22.22.2；Chrome 118+（`C:\Program Files\Google\Chrome\Application\chrome.exe`）。验收端口 18090（主探针）与 18091（增量迁移），8080/18080 仍被既有进程占用，未触碰。
- 判定说明：`docs/acceptance/HC-EP-01.md` 的 11 条验收条件均获得可复现证据，其中 9 条阻断级（AC-01～AC-08、AC-10）与 2 条重要级（AC-09、AC-11）全部通过。未发现本批新引入的功能、权限、数据完整性或迁移阻断问题。既有 DEF-02、R-04、R-05 及本次新增 R-11～R-13 均列明，不擅自降级或掩饰。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`。本次在 `docs/SESSION_HANDOFF.md` 记录的需求目录中定位并只读核对；此前报告中的 R-01（工作簿未提供）在本次解除。工作簿 GRP-001/002、MSG-001/008/010、IAM-001、SEC-003 等条目为群生命周期、角色、幂等/顺序/离线补偿、租户隔离、服务端鉴权与审计提供框架依据；未发现与 HC-EP-01 验收条件的直接业务规则矛盾。工作簿中若干 P0 条目（自定义群角色、入群审批、公告、禁言、@提醒、文件消息等）被已批准验收条件明确列为本批“不包含”，作为范围张力记录为 R-12，不自行改写业务规则。
- 验收条件：`docs/acceptance/HC-EP-01.md`（批准日期 2026-11-28，11 条 AC、权限规则、迁移与回滚要求）。
- 开发交接单：`docs/handoffs/HC-EP-01-2026-11-28-development.md`（交接时间 2026-11-28 13:55）。这是 `docs/handoffs/` 中最新且此前无对应验收报告的交付；本次未重复验收历史批次。
- 前置批次：`HC-M1-B04` 已有 PASS 报告，且 `docs/user-reviews/HC-M1-B04-ACCEPTANCE-2026-11-27-USER-REVIEW-20261127-160026.md` 记录用户结论“通过”；前置条件满足。
- 本次覆盖：Java 21 全量回归；V1–V5 全新迁移与独立 V4→V5 增量迁移；建群去重与角色、管理员/群主/普通成员权限正反路径、退出/转让/解散及显式确认；同 `clientMessageId` 幂等、并发序号、214 条游标分页、未读/已读游标单调；跨租户/非成员/已退出/被移除成员 5 类反向主体 × 4 类端点；双 WebSocket 在线扇出与离线游标补偿；三账号真实 Chrome UI 主流程；群审计事件与日志脱敏。
- 本次未覆盖及原因：需求工作簿中本批排除的 P0 功能（R-12）；生产反向代理/TLS/负载均衡/公网 WebSocket 与内网穿透（交接单声明由用户自行验证，R-13）；备份恢复与回滚演练（仅文书方案，禁止访问生产，R-05）；在线 CVE/许可证扫描（仓库无扫描入口，角色边界禁止安装新工具，R-04）；浏览器脚本未逐项动态验证的 UI 提示文案、空状态与注入 payload（后端与页面静态证据已覆盖核心语义，R-11）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 全量回归 | `JAVA_HOME=<项目内 JDK21> ./mvnw.cmd -B verify` | V1–V5 迁移成功；全部测试 0 失败/0 错误/0 跳过 | EXIT=0；`Tests run: 36, Failures: 0, Errors: 0, Skipped: 0`；BUILD SUCCESS；10 个测试类全部通过 | PASS | `target/acceptance-evidence/hc-ep-01-verify.log`；`target/surefire-reports/TEST-*.xml` |
| AC-01 全新库迁移 | 同一次 `verify` 的 Testcontainers PostgreSQL 17.7 | V1、V2、V3、V4、V5 全部成功 | 多个测试上下文均出现 `Migrating schema ... version 1..5` 与 `Successfully applied 5 migrations ... now at version v5` | PASS | 同上，`grep -n "Migrating schema\|Successfully applied"` |
| AC-01 启动引导令牌 | 无令牌 `POST /api/v1/identity/bootstrap`；再带 `X-HaoChat-Bootstrap-Token` | 无令牌 404；有令牌 201 | 404 / 201 | PASS | `hc-ep-01-probe.log` 前两条 |
| AC-02 建群与去重 | `POST /api/v1/groups`，`memberIds=[member,member2,member2]`；`GET /groups/{id}/members` | 创建者 OWNER；受邀者 MEMBER；重复成员不重复写入 | 201；`role=OWNER`；`memberCount=3`；角色 `[OWNER,MEMBER,MEMBER]` | PASS | `hc-ep-01-probe.log`；库 `accreviewep01` |
| AC-02 跨租户建群 | 租户 A 管理员将租户 B 用户加入建群请求 | 404，不泄露群是否存在 | 404；响应体不含群名或探针标记 | PASS | 同上 |
| AC-03 角色与授权 | 提升管理员、管理员邀请/移除、普通成员邀请、管理员管理群主/其他管理员、群主取消管理员 | 权限矩阵全部服务端生效 | 提升 200；管理员邀请 200/7 人；普通成员邀请 403；管理员移除/降级群主 403；管理员管理其他管理员 403；群主取消管理员 200；管理员移除普通成员 204 | PASS | `hc-ep-01-probe.log`；`GroupFlowTest.lifecycleAndRolesEnforceOwnerManagerAndMemberBoundaries` |
| AC-04 退出/转让/解散 | 普通成员退出；转让群主；原群主解散；错误确认；正确确认；解散后访问 | 退出后不可访问；转让后角色正确；解散需显式确认且全员失效 | 退出 204；原群主转为 ADMIN、新群主 OWNER（实现约定，见 `GroupService.transferOwner`）；原群主解散 403、退出后读 404；错误确认 400；正确确认 204；3 类剩余成员读/发/看成员均 404 | PASS | `hc-ep-01-probe.log`；`GroupFlowTest`；`V5__group_messaging.sql` |
| AC-05 幂等与并发序号 | 同 `clientMessageId` 连续 POST 两次，第二次内容不同；8 条并发发送 | 仅一条、ID/序号/首次内容不变；并发序号唯一连续 | 两次均 201、同一 ID、内容保持首次、`sequence=1`；8 条全部 201，序号 `[2..9]` | PASS | `hc-ep-01-probe.log`；`GroupFlowTest.reliableGroupMessagesAreIdempotentOrderedAndRead` |
| AC-06 超过 200 条游标补齐 | 连续/并发发送 205 条（累计 214 条），按 `afterSequence` + `limit=200` 分两页同步 | 全部补齐、有序、无重复无缺口 | 分两页 200 + 14；序号精确为 1..214；ID 唯一数 214 | PASS | `hc-ep-01-probe.log`；`GroupFlowTest.cursorPaginationCompletesMoreThanTwoHundredMessages` |
| AC-07 未读/已读游标 | 成员查询未读；推进到 214；再提交 1 | 未读归零；已读游标不回退 | 未读 214→0；推进返回 214；回退提交仍返回 214 | PASS | `hc-ep-01-probe.log`；`GroupService.markRead` 使用 `GREATEST` |
| AC-08 反向访问 | 租户 B 管理员、租户 B 成员、同租户非成员、被移除成员、已退出成员，各测 `members`/`messages`/`send`/`read` | 20 次全部拒绝且不泄露存在性 | 20 次全部 404；响应体均不含群名、成员或消息标记 | PASS | `hc-ep-01-probe.log` 中 `AC08-REVERSE-ACCESS`；`GroupFlowTest.crossTenantAndNonMemberCannotSeeGroup` |
| AC-09 实时双客户端 | 为管理员与另一成员各申请一次性票据并建立 `/ws/chat` 连接，由管理员发群消息 | 两个在线成员均收到 `group.message.created` | 双方均收到，事件 `payload.content` 等于探针标记；随后关闭连接再发消息，成员重连后按游标补齐 | PASS | `hc-ep-01-probe.log` 中 `AC09-TWO-LIVE-CLIENTS-RECEIVE` 与 `AC09-OFFLINE-CURSOR-COMPENSATION` |
| AC-10 三账号真实浏览器 | `HAOCHAT_CHAT_URL=http://127.0.0.1:18090/chat node tools/review/Verify-HaoChatThreeAccountBrowser.mjs` | 不读接口文档完成查找、勾选建群、实时收发、角色、退出、转让、解散；窄屏入口可见 | `status=PASS`；8 项检查全部通过（管理员 390×844 手机宽度，另两账号桌面宽度） | PASS | `target/acceptance-evidence/hc-ep-01-browser.log`；脚本 `tools/review/Verify-HaoChatThreeAccountBrowser.mjs` |
| AC-10 页面静态安全 | `GroupApiTest.websocketDeliversGroupMessageAndChatPageContainsGroupFlow` | 页面含输入说明/空状态/操作入口；使用 `textContent`；无 `innerHTML`/`localStorage`/`prompt(` | 断言全部通过 | PASS | `target/surefire-reports/TEST-com.haochat.group.GroupApiTest.xml` |
| AC-11 审计事件 | `SELECT event_type,count(*) FROM audit_events GROUP BY event_type`；检查 `metadata::text` | 生命周期、角色、消息操作有审计；不记录正文 | 9 类群审计事件均存在：`GROUP_CREATED` 3、`GROUP_MESSAGE_SENT` 217、`GROUP_DISSOLVED` 2 等；`metadata` 样例 `{}`；含 `EP01-`/`MARKER` 的记录数 0 | PASS | Docker 库 `accreviewep01` 查询输出 |
| AC-11 日志脱敏 | 在验收应用日志中计数三个体验密码、`Bearer eyJ`、消息标记、引导令牌、`level=ERROR` | 均为 0；stderr 为空 | 全部计数 0；stderr 0 字节 | PASS | `target/acceptance-evidence/hc-ep-01-app.out.log` / `.err.log` |
| 增量迁移 V4→V5 | 应用以 `--spring.flyway.target=4` 启动于 `accreviewep01inc`；引导租户；停止；去除 target 后重启 | V4 库保留原数据，V5 增量执行成功 | V4 阶段 history=1..4、租户/用户=1/1、群表=0；重启后 history=1..5、群表 3 张、约束 9 项、租户/用户仍 1/1 | PASS | `target/acceptance-evidence/hc-ep-01-inc-v4.out.log`、`hc-ep-01-inc-v5.out.log`；Docker 库查询输出 |
| 只读边界 | 验收前后 `sha256sum -c` 与 `git status --short` 对照 | 产品代码、测试、需求、架构、交接单未变；历史报告未覆盖 | 9 个关键文件校验全部 OK；Git 仍为 16 个未跟踪顶层条目；`docs/reports/` 仅新增本报告 | PASS | 本报告“环境绑定”；`C:/Users/m1839/AppData/Local/Temp/hc-ep01-hashes-before.txt` |

说明：独立探针脚本在正式取信前经历两次脚本级修正（登录返回字段名、以及误把受邀用户当作“非成员”），期间出现的 400/401 是服务端对 `undefined` UUID 和未认证请求的正确拒绝；修正后在全新库重跑，最终证据以 `hc-ep-01-probe.log` 的 27/27 PASS 为准，不以失败运行充当通过证据，也不把脚本错误记作产品缺陷。

环境绑定（SHA-256，验收开始时记录，验收后复核全部 `OK`）：

- `CODEBUDDY.md` = `6eff3217e9c55e1b30fae0b12bcbc8b87644ec04334958b7de6369c442b391d1`
- `docs/acceptance/HC-EP-01.md` = `4efeebed0113dc297a2c72541cb3ab1864970f8b6264dfc621c4372f934b7835`
- `docs/handoffs/HC-EP-01-2026-11-28-development.md` = `980c3ca4e2023c3c8709dd8db3a8438df26da5938c6b1a2787e025cbbbc737ad`
- `src/main/java/com/haochat/group/GroupService.java` = `a4f9165ae36c1d9198df1ceef0b8eef3dca8dcdb328a6c44158fed43b5dbb1fa`
- `src/main/java/com/haochat/group/GroupController.java` = `b463e6da27081670403df2a0a0e1796ea710002d4b34752752ee47dee52d1308`
- `src/main/resources/db/migration/V5__group_messaging.sql` = `b0bb48266f8362dd9ed8eedbaee7f3b74d653f419b59b0517cf477fd68576027`
- `src/main/resources/static/chat/index.html` = `516ecaad715cf1eba8a58e3c29b578a615cea96acd7176429818a2ba24dc73f9`
- `src/test/java/com/haochat/group/GroupApiTest.java` = `31667378d24e85fe502be98fc02382ad9cb8133b5b64e5a41ab0da5765088f68`
- `src/test/java/com/haochat/group/GroupFlowTest.java` = `0b17e6e5de196a740e8b6ab93db325579b2a506545d9b1613005c2976329f70c`

## 企业级专项

- 权限反向测试：5 类反向主体（跨租户管理员、跨租户成员、同租户非成员、被移除成员、已退出成员）× 4 类端点（成员列表、消息同步、发送消息、推进已读）= 20 次全部 404；响应体不泄露群名、成员或消息正文。另验证普通成员邀请 403、管理员不能移除/降级群主、不能管理其他管理员、非群主不能解散 403、错误解散确认 400。
- 多租户隔离：主验收租户 `demo-20261128134138`、租户乙 `accep01b46295337`、增量迁移租户 `accep01inc`。跨租户建群被拒；跨租户读取/发送/已读均 404；群成员与消息查询同时限定 `tenant_id`。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批明确不包含文件能力，未改变文件权限模型，不适用。
- 消息幂等、重复、乱序、断网和离线补偿：同 `clientMessageId` 只落一条且保留首次内容；8 条并发序号 2..9；214 条分两页补齐且序号 1..214、ID 唯一；已读游标只前进；两个在线 WebSocket 客户端均收到实时事件；断连后消息可通过 REST 游标补齐，WebSocket 不是唯一数据源。
- 数据迁移与回滚：Testcontainers 全新库 V1→V5 成功；独立 V4 基线库增量 V5 成功，历史版本 1..5 全为 success，原租户/用户数据保留，群表与约束齐全。回滚仅有“停止新版本 + 恢复升级前备份 + 回退应用版本、禁止手工修改 Flyway 历史”的文书方案，**未做备份恢复演练**（R-05）。
- 日志、敏感数据与密钥：验收日志中三个体验密码、`Bearer eyJ`、消息标记、引导令牌出现次数均为 0；`level=ERROR` 为 0；stderr 0 字节。群审计 `metadata` 不含消息正文。
- 依赖安全与许可证：Java 21.0.13.1、Spring Boot 4.2.0、Maven Wrapper 3.9.11、PostgreSQL 17.7、Redis（容器）、Node 22.22.2；仓库无 CVE/许可证扫描入口，未做在线比对（R-04）。
- Agent 工具授权、人工审批、失败兜底和审计：本批不包含 Agent 能力，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-02（既有） | 一般 | 仓库无 Git 提交，无法绑定不可变 commit | `git log --oneline -5` → `does not have any commits yet`；`git status --short` 显示 16 个未跟踪顶层条目 | 只能绑定工作区 SHA-256 与日志，历史可追溯性不足 | 本报告“环境绑定” | 经用户授权后建立基线提交，后续验收绑定 commit |
| R-04（既有） | 未验证风险 | 依赖 CVE 与许可证未扫描 | 仓库无扫描入口；角色边界禁止安装新工具 | 依赖漏洞与许可证合规面未知 | 交接单“已知风险” | 引入扫描任务后重验 |
| R-05（既有） | 未验证风险 | 回滚与备份恢复未演练；生产规模迁移耗时未知 | 仓库无回滚脚本；禁止访问生产 | 升级失败时恢复时间不可量化 | 交接单“部署、迁移与回滚” | 用数据副本演练后再上线 |
| R-11（本次新增） | 一般 / 未覆盖 | 浏览器脚本未逐项动态验证 UI 提示文案与注入场景 | 阅读 `tools/review/Verify-HaoChatThreeAccountBrowser.mjs`：用 `window.confirm=()=>true` 跳过确认弹窗；未注入 HTML payload；未逐字断言空状态/失败提示 | AC-10 的“提示准确/安全渲染”依赖页面静态断言与后端探针，UI 动态文案与注入防护未完全自动化 | `hc-ep-01-browser.log`；`GroupApiTest` 静态断言 | 下批补充针对确认文案、空状态、失败提示与 XSS payload 的真实浏览器用例 |
| R-12（本次新增） | 一般 / 范围声明 | 需求工作簿部分 P0 条目被本批验收条件排除 | 工作簿 `GRP-002` 自定义角色、`GRP-001` 入群审批、`GRP-003` 公告/二维码、`GRP-005` 禁言、`MSG-009` @提醒等标为 P0；`docs/acceptance/HC-EP-01.md` 第 13 行写“本次不包含” | 若把工作簿视为单批次全量规格会产生范围歧义；本批按已批准验收条件执行 | 工作簿只读核对结果；验收条件第 13 行 | 在下一批交接单显式说明分期边界与剩余 P0 计划 |
| R-13（本次新增） | 未验证风险 | 公网/反向代理/TLS/负载均衡未覆盖 | 交接单“已知风险”：内网穿透由用户自行启动验证 | 外网实时连接与三账号收发不在本地 PASS 证据内 | 交接单第 49–51 行 | 用户自行完成隧道验证后再决定外网体验范围 |

本次新引入的阻断/严重缺陷：**无**。既有问题：DEF-02、R-04、R-05。本次新增一般/未覆盖项：R-11～R-13。AC-10 的浏览器主流程、AC-09 的双客户端与补偿、AC-11 的审计与脱敏均已由本次证据覆盖，未以开发者自测或截图替代。

## 发布建议

- 是否允许进入下一阶段：**是**。HC-EP-01 的 9 条阻断级与 2 条重要验收条件均有本次可复现证据；按交接单要求，WorkBuddy PASS 后仍需用户审核通过，未获用户通过前不得进入 HC-EP-02。
- 必须修复项：无本批新增阻断项。
- 可接受风险及批准人：DEF-02、R-04、R-05、R-11～R-13 需由用户/发布负责人确认接受方式；其中 R-13 的外网体验由用户自行验证。
- 重验范围：若修复产品代码或迁移，需重跑 `mvnw.cmd verify`、群权限与消息探针、V4→V5 增量迁移和三账号浏览器流程；若仅补充 R-11 测试用例，可只重跑浏览器专项并另建重验报告，不覆盖本报告。
