# HC-WINDOW-20261202-EP09D-EP10ABC-FIX01 独立验收报告（DEF-03 重验）

## 结论摘要

- 最终结论：**PASS**（原阻断缺陷 DEF-03 已修复并通过独立重验；既有流程/生产前风险仍未关闭）
- 需求名称与版本：考勤查询参数错误语义修复，`HC-WINDOW-20261202-EP09D-EP10ABC-FIX01`；原需求 `HC-EP-09D` / `HC-EP-10A` / `HC-EP-10B` / `HC-EP-10C`
- 原失败报告：`docs/reports/HC-WINDOW-20261202-EP09D-EP10ABC-ACCEPTANCE-2026-12-02.md`（结论 FAIL，mtime 保持 2026-12-02 18:33，本次未修改、未覆盖）
- 被验收 Commit/hash：
  - Git 仓库仍无首个提交，`git rev-parse HEAD` 报 `unknown revision`；工作区文件全部未跟踪（DEF-02 仍存在）。
  - 交付 JAR：`target/haochat-server-0.1.0-SNAPSHOT.jar` SHA-256 = `D045597A098B3CDB4B2D616A614E722786AA8F58170F0146E59131416BF7D151`，与交接单一致；本次全量验证使用 `-Dspring-boot.repackage.skip=true`，验证前后哈希未变。
  - 源码指纹：`src/main/java/com/haochat/shared/api/GlobalExceptionHandler.java` 与 `src/test/java/com/haochat/shared/api/RequestIdFilterTest.java` mtime 均为 2026-12-02 18:36，早于交接时间 18:54；其余 `src/` 文件最新为 17:32。交接后源码无改动。
- 验收时间：2026-12-02 19:09–19:35（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者，角色 `.codebuddy/agents/haochat-acceptance-reviewer.md`，遵循 `CODEBUDDY.md`）
- 环境：Windows；系统 Java 17.0.10，项目内 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper；Spring Boot 4.2.0；Docker 容器 `haochat-postgres-1`（PostgreSQL 17.7）与 `haochat-redis-1`（Redis 8.4）健康。独立隔离库 `accreviewfix01`（18096）与 `accreviewfix02`（18098）均从 V1 迁移至 V23；开发方 18080 实例与 8080 占用未改动。
- 结论依据：FIX01 的 8 条验收条件全部通过；原 9 个 500 场景全部变为结构化 400，合法基线 200；Java 21 全量 86 项测试 0 失败；独立三账号浏览器 36 项通过；应用日志无异常堆栈与敏感信息。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`。本批仅修正参数绑定错误语义，原报告已完成工作簿交叉核对且未发现冲突；本批未重新解释业务规则。
- 验收条件：`docs/acceptance/HC-WINDOW-20261202-EP09D-EP10ABC-FIX01.md`（8 条）；原批次 `HC-EP-09D`（6 条）、`HC-EP-10A`（6 条）、`HC-EP-10B`（6 条）、`HC-EP-10C`（4 条）作为回归基线。
- 开发交接单：`docs/handoffs/HC-WINDOW-20261202-EP09D-EP10ABC-FIX01-development.md`（2026-12-02 18:55），是 `docs/handoffs/` 中最新且无对应验收报告的交接单。
- 架构基线：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Spring Security、Flyway、Maven Wrapper、Testcontainers）。
- 本次覆盖：8 条 FIX01 AC；Java 21 全量 86 项测试（含 `RequestIdFilterTest` 7 项、`AttendanceFlowTest` 14 项、`DatabaseMigrationTest` 1 项）；独立全新库 V1–V23 迁移；16 项 HTTP 探针（原 9 个失败场景 + 3 个新增失败场景 + 2 个合法基线 + 未认证拒绝 + 不安全 request ID 清洗）；全新企业三账号真实浏览器 36 项；错误日志与敏感信息扫描；前端静态安全扫描。
- 本次未覆盖及原因：原 68 项业务探针未在本批逐条重跑（本修复仅位于控制器参数绑定与全局异常处理，业务链路由 86 项全量回归与浏览器 36 项覆盖）；V22→V23 增量迁移沿用原报告证据，本批无 schema 变更；生产规模迁移、备份恢复、公网/代理/TLS、CVE 与许可证扫描（无现成扫描入口，角色边界禁止安装新工具，R-04）；Git 提交级 diff（DEF-02）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 交付指纹 | `sha256sum target/haochat-server-0.1.0-SNAPSHOT.jar`；`git rev-parse HEAD`；`git status --short`；`find src -newermt` | 哈希与交接单一致；源码交接后未改 | 哈希 `D045597A…7D151` 一致；无 Git 提交；仅 2 个修复文件 mtime 18:36 | PASS（DEF-02 仍为既有流程项） | 本次命令输出 |
| Java 21 全量验证 | `JAVA_HOME=.tools/jdk21-extracted/jdk-21.0.13.1+2 ./mvnw -B -Dspring-boot.repackage.skip=true verify` | 全部通过、0 跳过、BUILD SUCCESS | `Tests run: 86, Failures: 0, Errors: 0, Skipped: 0`；`BUILD SUCCESS`，9m59s；JAR 哈希前后不变 | PASS | `target/acceptance-evidence/workbuddy-verify-fix01-20261202.log` |
| 定向参数回归 | 全量中的 `RequestIdFilterTest` | 7 项通过，含缺参/非法日期/非法 UUID | 7 项通过；缺参断言 `REQUEST_PARAMETER_INVALID` / `查询参数错误` / `from` / `必填查询参数缺失`，非法日期与 UUID 断言对应字段提示 | PASS | 同上日志；`target/surefire-reports/TEST-com.haochat.shared.api.RequestIdFilterTest.xml` |
| 全新库迁移 | 独立库 `accreviewfix01` 启动最终 JAR，`/actuator/health`；核对 Flyway 日志 | V1–V23 成功，health UP | `Successfully applied 23 migrations … now at version v23`；health `UP` | PASS | `target/acceptance-evidence/workbuddy-fix01-app-20261202.log`；健康探针输出 |
| 原 9 个失败场景重放 | 对 18096 实例发起原报告 9 个请求，带 `X-Request-ID: wbfix01-<case>`，校验状态/错误码/提示/violations/请求 ID/不回显 | 9 项均 400 且 `REQUEST_PARAMETER_INVALID` | 9/9 符合；`from`/`to`/`date`/`userId` 字段名与“必填查询参数缺失”“参数格式错误，应为 YYYY-MM-DD 日期”“参数格式错误，应为 UUID”提示均正确；header/body request ID 一致 | PASS | `target/acceptance-evidence/workbuddy-fix01-http-probes.json` |
| 合法基线 | `GET /api/v1/attendance/results?from=2026-12-01&to=2026-12-01`（含/不含 `userId`） | 200 且 request ID 回传 | 2/2 返回 200，request ID 一致 | PASS | 同上探针文件 |
| 扩展失败路径 | `summary` 缺 `to`、`calendar-days` 非法日期、`clock-records` 日期含 `<script>` | 400、字段提示正确、不回显输入 | 3/3 PASS；`<script>alert(1)</script>` 未被回显 | PASS | 同上探针文件 |
| 请求 ID 安全 | 发送含空格与 `<` 的 `X-Request-ID`，检查响应头 | 替换为安全 UUID | 返回合规 UUID，无注入字符 | PASS | 同上探针文件 |
| 错误日志降噪 | `grep -cE 'level=ERROR|MissingServletRequestParameterException|MethodArgumentTypeMismatchException|Unhandled request failure'` 扫描 3 份实例日志 | 0 命中 | 3 份日志均 0 命中 | PASS | `workbuddy-fix01-app-20261202.log`、`workbuddy-fix01-app-restart-20261202.log`、`workbuddy-fix02-app-20261202.log` |
| 敏感信息扫描 | `grep -icE 'password=|Bearer |accessToken|refreshToken|not-a-uuid|2026-13-01|<script'` 扫描同上日志 | 0 命中 | 3 份日志均 0 命中 | PASS | 同上日志 |
| 真实浏览器主链路 | 新建隔离企业 `accreviewfix02` + admin/member/member2；`Verify-HaoChatThreeAccountApprovalBrowser.mjs` 副本，`HAOCHAT_CHAT_URL=http://127.0.0.1:18098/chat` | 36 项 PASS | `{"status":"PASS"}`；36 项含排班/弹性班、打卡、异常结果、人工纠正、汇总、审批流与敏感附件最小权限 | PASS（R-17 解除） | `target/acceptance-evidence/workbuddy-fix02-browser.log`、`workbuddy-fix02-demo-accounts.json` |
| 前端静态安全 | `grep -cE 'innerHTML=|localStorage|eval(' src/main/resources/static/chat/index.html` | 0 命中 | 0 命中 | PASS | 本次命令输出 |
| 依赖安全/许可证 | 无现成扫描入口，角色边界禁止安装工具 | 扫描 | 未执行 | 未覆盖（R-04） | 交接单「已知风险」 |

## 企业级专项

- 权限反向测试：本修复不改变授权。全量 86 项回归中的成员越权、角色降级与跨租户反向用例通过；HTTP 控制探针确认未认证且参数合法时仍返回 401，未认证且参数缺失时返回 400 并被拒绝（无 2xx、无数据泄漏，详见 R-18）。本批未逐条重跑原 68 项业务探针。
- 多租户隔离：本修复未改租户过滤逻辑；全新企业 `accreviewfix01`/`accreviewfix02` 独立建库与 bootstrap，数据互不可见；全量回归通过。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批无变更；`SecureFileApiTest`/`SecureFileFlowTest` 在全量回归中通过，浏览器脚本覆盖敏感附件仅可预览不可下载。
- 消息幂等、重复、乱序、断网和离线补偿：本批无变更；消息与群聊测试在全量回归中通过，未做本批专项深挖。
- 数据迁移与回滚：本批无 schema 变更，Flyway 仍为 V23；全新库 V1–V23 在最终 JAR 上验证通过。回滚方案为回退 `GlobalExceptionHandler` 与 `RequestIdFilterTest` 两个文件，无需数据回滚；生产规模回滚与备份恢复未演练（R-05），无 Git 回滚点（DEF-02）。
- 日志、敏感数据与密钥：错误响应 `include-message: never`、`include-stacktrace: never`；request ID 在 header/body 一致且对不安全输入清洗；日志模板无口令/令牌，实测 0 命中。
- 依赖安全与许可证：未扫描（R-04，既有生产前风险）。
- Agent 工具授权、人工审批、失败兜底和审计：本批不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-03（已关闭） | 原阻断，本次修复 | 必填查询参数缺失或格式错误返回 500 | 原复现：有效 token 请求 `GET /api/v1/attendance/results?to=2026-12-01` → 500 `INTERNAL_ERROR`。重验：同一请求 → 400 `REQUEST_PARAMETER_INVALID`，`violations=[{field:"from",message:"必填查询参数缺失"}]`，request ID 一致 | 9 个原失败请求全部转为结构化 400，合法基线仍 200；无 ERROR 堆栈 | `target/acceptance-evidence/workbuddy-fix01-http-probes.json`；`workbuddy-verify-fix01-20261202.log` | 关闭 DEF-03；保留原 FAIL 报告与本报告作为证据链 |
| DEF-02 | 既有/阻断（流程） | 仓库无首个 Git 提交 | `git rev-parse HEAD` 报 `unknown revision`；`git status --short` 全为 `??` | 无法提供提交级 diff、版本标签与 Git 回滚点 | 本次 git 命令输出 | 发布前建立首个提交与标签 |
| R-04 | 既有/重要 | CVE 与许可证未扫描 | 仓库无扫描入口，角色边界禁止安装新工具 | 依赖漏洞/许可证风险未知 | 交接单「已知风险」 | 由有权限的 CI/安全岗用批准工具扫描 |
| R-05 | 既有/重要 | 回滚与备份恢复未演练 | 仅有文档步骤 | 生产恢复时间不可量化 | 交接单 §部署/迁移/回滚 | 用生产快照在预发演练 |
| R-16 | 既有/一般 | JAR 哈希不可复现 | 原报告重打包后哈希变化；本次以 `-Dspring-boot.repackage.skip=true` 避免重建，哈希与交接单一致 | 以 JAR 哈希作交付指纹的可靠性下降 | 原报告 R-16；本次哈希命令输出 | 配置 Maven 可复现构建或改用签名/内容哈希 |
| R-12 | 既有/一般 | 工作簿分期与本批范围张力 | 工作簿仍含补卡/申诉、部门报表、Excel 导出等条目 | 后续范围沟通需显式说明剩余 P1 | 工作簿 + 交接单「未实现」 | 后续交接单继续显式列出剩余范围 |
| R-18 | 本次新增/一般（观察） | 未认证且参数缺失时返回 400 而非 401 | `GET /api/v1/attendance/results?to=2026-12-01` 不带 token → 400 参数错误；同接口带合法参数不带 token → 401 | 参数绑定先于服务层认证；本次修复把原先的 500 改为 400，授权未被放宽，但错误优先级与“先认证后校验”的直觉不同 | `workbuddy-fix01-http-probes.json` 中 `unauthenticated-missing-parameter`；`src/main/java/com/haochat/security/SecurityConfig.java:28` | 若要求严格 401 优先级，另立批次在过滤器/切面层调整校验顺序，不作为 DEF-03 重验阻断 |
| R-19 | 本次新增/一般（环境） | 首个隔离实例 JVM 因本机内存分配失败退出 | 全量 verify 与浏览器并行期间，18096 实例报 `Native memory allocation (malloc) failed`；随后以 `-Xmx768m` 重启并成功完成全部探针 | 验收环境资源竞争，非产品缺陷；未影响任何被测行为 | `target/acceptance-evidence/workbuddy-fix01-app-20261202.log` 末尾；`workbuddy-fix01-app-restart-20261202.log` | 后续验收避免并行重负载或预置堆上限 |

说明：第一次浏览器重放因脚本写死“体验成员”显示名、而该次账号使用英文名导致断言超时，属验收脚本与测试数据不匹配；未作为失败证据，改用全新企业 `accreviewfix02` 及脚本预期显示名后 36 项全部通过。该脚本硬编码显示名的脆弱性记为工具层观察，非产品缺陷。

## 发布建议

- 是否允许进入下一阶段：**是**，仅限 DEF-03 修复重验通过，可进入用户审核闸门；按 FIX01 验收条件，在 WorkBuddy PASS 且用户审核通过前不得继续后续新功能。
- 必须修复项：DEF-03 已修复并关闭；无本次新增必须修复项。DEF-02 为既有流程项，建议在 tagged release 前解决。
- 可接受风险及批准人：R-04、R-05 需安全/运维责任人批准；R-16、R-12、R-18、R-19 由项目负责人后续消化。
- 重验范围：本次为 FIX01 重验，保留原 FAIL 报告；若后续修复 DEF-02/R-16 或调整参数校验优先级，应另建报告，不覆盖本报告。
