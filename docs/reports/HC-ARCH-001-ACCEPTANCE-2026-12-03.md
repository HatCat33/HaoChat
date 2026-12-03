# HC-ARCH-001 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：企业级数据访问分层与表结构变更隔离，1.0
- 被验收 Commit/hash：**无可用 Git 提交**（`git log` 报错：当前分支 master 尚无提交；工作区全部文件为未跟踪状态）。以开发交接单给出的构建 JAR 哈希为准：`e8c862379af89e85c42b7e7486e6af225c61dda256326bacf775e877829472e8`；验收开始时和独立重打包后哈希均一致。
- 验收时间：2026-12-03 22:55–23:10（Asia/Shanghai）
- 验收者：WorkBuddy 独立验收方
- 环境：Windows；系统 Java 17，测试与运行使用项目内 Java 21（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Spring Boot 4.2.0；Maven Wrapper；隔离 PostgreSQL 18.4（127.0.0.1:55432，独立库 `accreviewarch001`、`accreviewarch001inc`）；应用端口 18120/18122/18124；Chrome/Edge 无头浏览器。Docker Desktop 服务处于停止状态，服务启动被系统权限拒绝，Testcontainers 不可用。
- 被验收交接单：`docs/handoffs/HC-ARCH-001-development.md`（文件 mtime 2026-12-03 21:56:37；文内交接时间 20:52）。它是 `docs/handoffs/` 中最新且此前无对应验收报告的交接单。

## 资料与范围

- 需求文件：用户本次指令指定按 `docs/acceptance/HC-ARCH-001.md` 验收；`CODEBUDDY.md` 列为最高业务资料的需求规格工作簿本次未在工作区定位到（见 R-22），未据此猜测业务规则。
- 验收条件：`docs/acceptance/HC-ARCH-001.md`（10 条必须完成、完成标准和非目标）。
- 开发交接单：`docs/handoffs/HC-ARCH-001-development.md`。
- 架构资料：`docs/architecture/ADR-0002-DATA_ACCESS_BOUNDARIES.md`、`STRUCTURE.md` 第 3、5 节。
- 本次覆盖：
  - Controller/业务层 JDBC/SQL 泄漏的源码扫描与 ArchUnit 9 项规则。
  - Java 21 全量 `verify`；因 Docker 不可用，容器注解测试 87 项被跳过，改用本机隔离 PostgreSQL 独立执行全新迁移、增量迁移、HTTP 行为、浏览器主链路和消息可靠性探针补偿。
  - V1–V27 空库迁移；V26 基线下 V26→V27 增量迁移与既有数据保留。
  - 身份稳定投影字段、组织受控写入、消息策略租户隔离、文件授权与跨租户反向测试、审计落库、消息幂等/序列/跨租户、治理与考勤权限。
  - 三账号审批/考勤浏览器 36 项、考勤/治理工作区 10 项由验收方在独立租户重放。
  - 日志脱敏、源码硬编码密钥扫描、JAR 哈希一致性。
- 本次未覆盖及原因：
  - 87 项 Testcontainers 标注测试在验收方环境被跳过（Docker 守护进程不可启动）；已用本机 PostgreSQL 18.4 与真实 JAR 替代验证关键路径，但未在 17.7-alpine 容器中由验收方重跑全部 87 项。
  - 生产规模查询计划、真实备份恢复/回滚演练、CVE/许可证最终审计，均为交接单声明的非本次范围。
  - WebSocket 长连接、多端并发、断网重连未做新的压力/故障注入；本批仅验证 HTTP 消息发送、幂等、序列与跨租户隔离。
  - 公网/代理/TLS 部署形态未覆盖。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 待验收交付识别 | 按 mtime 列出 `docs/handoffs/` 与 `docs/reports/`，并检索报告内容 | 最新交接单无对应报告 | `HC-ARCH-001` 21:56 新增，报告目录无匹配文件 | PASS | 工具输出；本报告新建前检查 |
| Git 基线/JAR 哈希 | `git status --short`、`git log -3 --oneline`、`sha256sum target/*.jar` | 记录提交与工作区；哈希与交接单一致 | 无提交；工作区未跟踪；验收开始/重打包后哈希均为 `e8c862…72e8` | PASS（基线缺失另记 DEF-02） | 本报告摘要；`target/acceptance-arch001-verify-20261203.log` |
| 源码 JDBC/SQL 泄漏扫描 | 对 `src/main/java` 检索 `JdbcTemplate`、`JdbcOperations`、`SELECT `、`INSERT INTO`、`DELETE FROM` 并排除 `/infrastructure/` | 业务层零命中 | 零命中 | PASS | 验收工具输出 |
| 物理表所有权独立扫描 | 检索 `users/tenants/departments/department_memberships/tenant_message_policies/audit_events` 的 SQL 引用 | 仅 owner 模块引用；其他模块走投影/端口 | 引用分布：identity 25、organization 21、collaboration 2、shared/audit 7；无跨模块直引 | PASS | 验收工具输出；`ADR-0002` 表所有权表 |
| Repository 端口契约 | 检查非 infrastructure 的 `*Repository.java`/`*Port.java`/`*Reader.java`/`*Scope.java` | 不暴露 SQL、表名、ResultSet、RowMapper、通用 query/update | 零命中 | PASS | 验收工具输出 |
| 架构测试 | `JAVA_HOME=...jdk21... ./mvnw.cmd -B -Dtest=ModuleBoundariesTest test` | 9 项通过 | Tests run 9，Failures 0，Errors 0，Skipped 0 | PASS | `target/acceptance-arch001-targeted-20261203.log` |
| 全量构建 | `JAVA_HOME=...jdk21... ./mvnw.cmd -B verify` | BUILD SUCCESS | Tests run 103，Failures 0，Errors 0，**Skipped 87**；BUILD SUCCESS；JAR 哈希未变 | PASS（跳过项见 R-23） | `target/acceptance-arch001-verify-20261203.log` |
| 空库 V1–V27 迁移 | 用隔离库 `accreviewarch001` 启动交付 JAR，端口 18120 | 27 个迁移成功、health UP、两个只读视图存在 | 27/27 成功；health UP；视图列与验收条件一致（12 列，无密码/令牌） | PASS | `target/acceptance-arch001-app-fresh-18120.log`；`psql` 输出 |
| 增量 V26→V27 迁移 | `accreviewarch001inc` 以 `SPRING_FLYWAY_TARGET=26` 启动（18122）→ 建基线租户/用户 → 停止 → 不带 target 启动（18124） | V27 只新增 1 个迁移，既有 1 租户/1 用户保留，视图可用 | 仅应用 1 个迁移；数据 1/1 保留；health UP；登录、`/identity/me`、组织目录均可读 | PASS | `target/acceptance-arch001-app-inc-v26-18122.log`、`target/acceptance-arch001-app-inc-v27-18124.log`；`psql` 输出 |
| 通用 HTTP 行为回归 | `python wb-arch001-probe.py http://127.0.0.1:18120 wb-arch-001-token` | 69 项全通过 | 69/69 PASS，覆盖治理角色降级、跨租户余额、审批扣减/销假、报表/导出、错误语义 400 等 | PASS | `target/acceptance-evidence/wb-arch001-probes.log`、`wb-arch001-probes.json` |
| 架构专项 HTTP 探针 | `python wb-arch001-focused-probe.py http://127.0.0.1:18120 wb-arch-001-token` | 22 项全通过 | 22/22 PASS，覆盖身份字段投影、跨租户 404、消息策略隔离、文件预览/下载/授权/撤权 | PASS | `target/acceptance-evidence/wb-arch001-focused-probes.log`、`wb-arch001-focused-probes.json` |
| 审计落库核验 | `psql ... -c "SELECT ... FROM audit_events WHERE event_type='MESSAGE_POLICY_UPDATED'"` | 事件由统一审计端口写入，含 actor/requestId | 3 条匹配记录，actor 与 requestId 均非空 | PASS | 验收工具输出 |
| 消息可靠性 | `python wb-arch001-messaging-probe.py http://127.0.0.1:18120 wb-arch-001-token` | 会话、幂等、序列、增量拉取、跨租户隔离 | 7/7 PASS；重复 clientMessageId 只产生 1 条消息；跨租户拉消息 404 | PASS | `target/acceptance-evidence/wb-arch001-messaging-probes.log`、`wb-arch001-messaging-probes.json` |
| 三账号浏览器重放 | `node wb-arch001-three-account-browser.mjs`（独立租户 `archui1796310478`，独立 accounts 文件） | 36 项 PASS | 36/36 PASS；首次因验收脚本期望成员显示名“体验成员/体验成员二”而超时，修正测试数据后通过，非产品缺陷 | PASS | `target/acceptance-evidence/wb-arch001-three-account-browser.log` |
| 考勤/治理工作区重放 | `node wb-arch001-attendance-governance-browser.mjs` | 10 项 PASS | 10/10 PASS | PASS | `target/acceptance-evidence/wb-arch001-attendance-governance-browser.log` |
| 日志与敏感信息 | `grep -Ein 'level=ERROR|exception|password|token|Bearer' ...` | 无 ERROR 堆栈、无令牌/密码回显 | 应用日志与浏览器证据日志零命中 | PASS | 验收工具输出 |
| 文档更新 | 读取 `STRUCTURE.md` 3.1/5/5.1/5.2 与 `ADR-0002` | 明确分层、表所有权、标准改动路径 | 文档已包含端口分层、V27、表所有权矩阵、7 步变更流程 | PASS | 对应文档 |

## 企业级专项

- 权限反向测试：普通成员访问企业后台/企业报表被拒绝（403）；跨租户组织成员写操作返回 404；跨租户文件详情返回 404；跨租户会话消息返回 404；消息策略非管理员 403；预览票据用于下载返回 403。未发现授权放宽。
- 多租户隔离：两个独立租户的目录检索、消息策略、治理角色、余额查询、文件、会话消息均不互相可见；V27 投影查询持续携带 `tenant_id`。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批变更未触碰文件授权语义；独立探针验证查看、预览票据、票据误用下载、授权、撤权、跨租户 404；浏览器重放验证敏感附件仅预览不可下载。编辑/转发/外发/删除/恢复未在本批做新的独立故障注入。
- 消息幂等、重复、乱序、断网和离线补偿：重复 `clientMessageId` 幂等、sequence 递增与 `afterSequence` 增量拉取、跨租户不可见均通过；断网/重连/离线补偿本批未重放。
- 数据迁移与回滚：空库 V1–V27 和 V26→V27 增量均通过，历史 V1–V26 未修改；代码可回退至旧构建且 V27 仅新增视图。正式回滚演练未执行（R-05）。
- 日志、敏感数据与密钥：应用日志无 ERROR 堆栈或令牌/密码回显；源码静态扫描未发现硬编码密码/密钥；V27 视图不包含 `password_hash`、令牌字段。
- 依赖安全与许可证：未执行 CVE/许可证最终审计（R-04）；`pom.xml` 已声明 ArchUnit 1.4.1 与 Testcontainers 2.0.3。
- Agent 工具授权、人工审批、失败兜底和审计：本批未新增 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| 无本次新增产品缺陷 | — | 架构规则、迁移、行为回归和浏览器重放均未发现可复现失败 | — | — | 上述执行记录 | — |
| DEF-02 | 既有/组织级 | 仓库尚无首个 Git 提交 | `git log -3 --oneline` 报 “does not have any commits yet” | 无法提供提交级 diff 和 Git 回滚点；JAR 哈希可复核但源码变更边界依赖交接单 | Git 输出 | 进入下一阶段前建立首个提交与标签 |
| R-04 | 既有/一般 | CVE 与许可证未做最终审计 | 检查本批报告与依赖扫描记录 | 依赖安全风险未形成独立证据 | 交接单“未覆盖项” | 发布前执行依赖审计 |
| R-05 | 既有/一般 | 生产回滚未演练 | 检查迁移与回滚证据 | 回滚方案只经静态核对 | 交接单“回滚步骤” | 用升级前备份做恢复演练 |
| R-12 | 既有/一般 | 需求工作簿分期与本次重构范围存在张力 | 对照历史需求条目与本批非目标 | 不改变本批结论 | 历史验收记录 | 由产品方在后续批次确认排期 |
| R-22 | 本次/一般 | 需求规格工作簿本次未在工作区定位 | `find /f/HaoChat ... -iname '*需求规格说明书*'` 无结果 | 本次按用户指令以 `docs/acceptance/HC-ARCH-001.md` 为事实来源，未猜测业务规则 | 验收工具输出 | 将批准版工作簿纳入项目资料目录 |
| R-23 | 本次/一般 | 验收方环境 87 项容器测试被跳过 | `verify` 日志显示 “Tests run: 103 … Skipped: 87”，Testcontainers 报无可用 Docker | 容器化 17.7 路径未由验收方重跑；已用本机 PostgreSQL 18.4 + JAR + HTTP/浏览器探针替代 | `target/acceptance-arch001-verify-20261203.log` | 恢复 Docker 后补跑全量 verify |
| R-24 | 本次/一般 | 验收方迁移验证使用 PostgreSQL 18.4 | `psql --version`；应用日志显示数据库版本 | 与项目容器 17.7-alpine 版本不同；开发方证据覆盖 17.7 | 应用日志 | 生产前按目标版本复验 |

## 发布建议

- 是否允许进入下一阶段：技术验收通过，可进入用户人工批准流程；未经批准不得进入 EP-12、手机版或移动端代码。
- 必须修复项：无阻断项。DEF-02 应在进入下一阶段前由项目方建立首个 Git 提交。
- 可接受风险及批准人：R-04/R-05/R-12 沿用既有风险；R-22/R-23/R-24 为本批未覆盖或环境差异，需由用户/发布负责人确认接受。
- 重验范围：若开发方提交 `HC-ARCH-001-FIX01` 或后续批次，应另建重验报告，不覆盖本报告；重验至少包含 Java 21 全量 `verify`、架构测试、V1–V27 与 V26→V27 迁移、身份/消息策略/审计/文件/消息探针以及三账号浏览器主链路。
