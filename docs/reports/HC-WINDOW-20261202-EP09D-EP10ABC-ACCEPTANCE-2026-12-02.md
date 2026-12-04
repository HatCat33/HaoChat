# HC-WINDOW-20261202-EP09D-EP10ABC 独立验收报告

## 结论摘要

- 最终结论：**FAIL**
- 需求名称与版本：排班与弹性班、异常日结果、人工纠正、区间汇总（`HC-EP-09D`、`HC-EP-10A`、`HC-EP-10B`、`HC-EP-10C`）
- 被验收 Commit/hash：
  - Git 仓库仍无首个提交，`git rev-parse HEAD` 报 `unknown revision on master`；工作区全部文件为未跟踪（DEF-02）。以交接文件、源码时间戳和 JAR 哈希作交付指纹。
  - 验收开始时 `target/haochat-server-0.1.0-SNAPSHOT.jar` SHA-256 = `097E70039C772C619969B42BAE55299E2D0C1EFC0C910135C952CD7C2461F218`，与交接单一致。
  - 验收方独立重跑全量构建后，重打包 JAR SHA-256 = `731192893FA85C450090403EF8E1280E9E8C3B2F809BCE58DEA60C070180B436`；源码在交接后无修改（`src/` 最新 mtime 为 2026-12-02 17:32），差异来自未固定构建时间戳导致 JAR 不可复现（R-16）。功能探针使用重打包后的 JAR。
- 验收时间：2026-12-02 18:08–18:34（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者，角色 `.codebuddy/agents/haochat-acceptance-reviewer.md`，遵循 `CODEBUDDY.md`）
- 环境：Windows；系统 Java 17.0.10，项目内 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper；Spring Boot 4.2.0；PostgreSQL/Redis Docker 容器（postgres:17.7-alpine、redis:8.4.0-alpine，均 healthy）。验收用隔离库 `accreviewep10abc`、`accreviewep10inc_v22`，端口 18094/18095。验收前为释放被占用的 JAR，停止了本机 18080 审核实例；依赖容器保持运行。
- 失败摘要：可复现的 HTTP 错误语义缺陷 DEF-03——缺少或格式错误的必填查询参数返回 500 `INTERNAL_ERROR` 并记录 ERROR 堆栈，而非 400 参数校验错误；影响本批 `/results`、`/summary`、`/result-corrections`、`/groups/{id}/schedules` 等接口。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`。只读解析共享字符串，核对到「支持固定班、排班、弹性班、休息日和法定节假日」「识别迟到、早退、缺卡；支持补卡申请、异常申诉和管理员纠正」「提供个人、部门和企业日报/月报、异常统计及 Excel 导出」。未发现与四条验收条件直接矛盾的业务规则。请假抵扣/补卡申诉/部门报表/Excel 仍按交接单明确排除（R-12 剩余张力）。
- 验收条件：`docs/acceptance/HC-EP-09D.md`（6 条）、`HC-EP-10A.md`（6 条）、`HC-EP-10B.md`（6 条）、`HC-EP-10C.md`（4 条），共 22 条可验证条件及接口/迁移约束。
- 开发交接单：`docs/handoffs/HC-WINDOW-20261202-EP09D-EP10ABC-development.md`（2026-12-02 17:54）。这是 `docs/handoffs/` 中最新且此前无对应验收报告的单；本次未重复验收历史批次。
- 架构基线：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Spring Security、Flyway、Maven Wrapper、Testcontainers）。
- 本次覆盖：四条需求全部 AC 映射；Java 21 全量测试 83 项；V1–V23 全新迁移；独立 V22→V23 增量迁移（保留库 + 最终 JAR 真实启动）；验收方独立 HTTP 探针 68 项（67 PASS / 1 FAIL），覆盖权限反向、跨租户、班次/排班/弹性校验、异常候选、纠正前后值链与并发、原始打卡不可变、汇总口径、31/366 天边界、审计上下文与请求 ID 回传；日志敏感模式与前端静态安全扫描；需求工作簿只读交叉核对。
- 本次未覆盖及原因：生产规模迁移/锁等待/容量/备份恢复（禁访问生产）；CVE 与许可证扫描（无现成扫描入口，角色边界禁止安装新工具，R-04）；Git 提交级 diff/回滚点（无提交，DEF-02）；真实浏览器 UI 独立重放（本次以开发者三账号浏览器日志 + 静态源码复核代替，R-17）；公网/反向代理/TLS；31 天且企业成员较多时的汇总压测；消息与文件链路仅随全量回归通过，未针对本批做深度专项（本批未改动这些模块）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 全量测试 | `mvnw.cmd -B verify`（项目 JDK21；输出 `target/acceptance-evidence/workbuddy-verify-ep09d-ep10abc-20261202-bash.log`） | 全部通过、0 跳过 | Tests run: 83, Failures: 0, Errors: 0, Skipped: 0；`AttendanceFlowTest` 14 项、`DatabaseMigrationTest` 1 项均通过 | PASS（测试） | 同上日志；`Results:` 段 |
| 构建产物 | 同上 `verify` 末尾 `repackage` | BUILD SUCCESS | 首次因 18080 实例锁定 JAR 导致 `Unable to rename ...jar.original`；停止该实例后 `mvnw.cmd -B -DskipTests package` BUILD SUCCESS | PASS（环境处理） | `target/acceptance-evidence/workbuddy-repackage-20261202.log` |
| 全新库迁移 | 全量中的 `DatabaseMigrationTest`（Testcontainers PG 17.7） | V1–V23 建表与列/约束完整 | 日志显示 23 个迁移成功应用至 v23；断言考勤相关 9 表与纠正表 8 列通过 | PASS | 全量日志中 `flywaydb` 段；`src/test/java/com/haochat/migration/DatabaseMigrationTest.java:82-92` |
| V22→V23 增量迁移 | 新建 `accreviewep10inc_v22`；最终 JAR + `--spring.flyway.target=22` 启动至 v22，建租户/成员并插入纠正行；停止后同一 JAR 不带 target 重启 | 仅应用 V23，schema=23，既有数据保留，顺序号/唯一索引齐全 | 日志 `Current version: 22` → `Migrating ... version 23` → `Successfully applied 1 migration ... v23`；health=UP；schema 23；`correction_order=1`；唯一索引存在；tenant/user/correction 数量 1/2/1 前后不变 | PASS | `target/acceptance-evidence/workbuddy-migration-console-20261202-rerun.log`、`workbuddy-v22-app-20261202.log`、`workbuddy-v23-app-20261202.log` |
| 独立 HTTP 探针 | `tools` 临时脚本（非产品代码）对隔离库 18094 端口发起 68 个请求 | 各 AC 对应状态/字段 | 67 PASS / 1 FAIL；唯一失败为 `10A-02a`（缺 `from` 期望 400，实际 500） | FAIL（见 DEF-03） | `target/acceptance-evidence/workbuddy-http-probes-20261202.json`、`workbuddy-probes-console-20261202-final.log` |
| 09D：权限与边界 | 成员 POST shifts/groups/schedules；跨租户班次/成员建组；跨租户查排班组 | 403 / 404 / 400 | 成员写请求 403；跨租户班次 404、跨租户成员 400；B 管理员查 A 排班组 404 | PASS | 探针 `09D-01a~d`、`09D-03d~e` |
| 09D：校验与排班不可覆盖 | 固定班同上下班/弹性班合法窗口与 1–1440 分钟；组类型错配；同组同日重复排班；366/367 天跨度 | 400 / 201 / 409 / 200 / 400 | 全部符合；重复失败后原排班不变 | PASS | 探针 `09D-02a~d`、`09D-03a~c`、`09D-04a~f` |
| 09D：今日视图与审计 | 排班组无当日班次→原因+打卡 409；排班后解析实际班次并 Wi-Fi/外勤打卡；审计字段 | 明确原因、201/409、审计非空 | `今天尚未安排班次`；排班后 groupType=SCHEDULED 且 shiftId 正确；重复打卡 409；审计 request/device/session/creator 全非空 | PASS | 探针 `09D-05a~f`、`09D-06a~b` |
| 10A：异常候选与只读计算 | 预置原始打卡后查询成员结果；跨租户/他人/31 天边界 | 10 类候选码正确，越权 403/404，31 天允许、32 天 400 | `LATE_EARLY`、`LATE_INSUFFICIENT`、`NORMAL`、`MISSING_IN/OUT/BOTH`、`UNASSIGNED`、`NON_WORKING` 全部符合；原始打卡查询前后不变 | PASS | 探针 `10A-01a~c`、`10A-02b~d`、`10A-03*`、`10A-04a~c`、`10A-05a~b` |
| 10A：必填日期失败路径 | `GET /api/v1/attendance/results?to=2026-12-01`（缺 `from`） | 400 参数校验错误 | 500 `INTERNAL_ERROR`；应用日志出现 `MissingServletRequestParameterException` ERROR 堆栈 | FAIL | `target/acceptance-evidence/workbuddy-error-semantics-20261202.json`；`workbuddy-probe-app-20261202-final.log:179-` |
| 10B：纠正链与不可变 | 两次顺序纠正、成员/跨租户反向、非工作日/未排班/非法状态/空原因、3 路并发纠正 | 前后值链连续、原始打卡不变、拒绝路径正确 | 5 条纠正历史链连续（`MISSING_BOTH→NORMAL→MISSING_OUT→…`）；原始打卡字符串前后一致；反向与拒绝路径全部符合 | PASS | 探针 `10B-01a~b`、`10B-02`、`10B-03`、`10B-04a~d`、`10B-05a~d`、`10B-06a~d` |
| 10C：汇总口径 | 个人/企业汇总、纠正天数、他人/跨租户/32 天 | 最终纠正状态进汇总且 `correctedDays` 标识 | 个人汇总 `totalDays=1, workingDays=1, normalDays=0, correctedDays=1`；企业成员分别 10 条；越权 403/404；32 天 400 | PASS | 探针 `10C-01a~b`、`10C-02a~c`、`10C-03` |
| Web UI | 只读检查 `chat/index.html`；复核开发者三账号浏览器日志 | 管理端闭环、成员近 7 天结果与纠正原因可见 | `chat/index.html` 中 `innerHTML=`/`localStorage` 0 命中；浏览器日志 36 项 PASS 含排班、弹性、异常、纠正、个人/企业汇总 | PASS（静态+既有证据） | `src/main/resources/static/chat/index.html`；`target/user-review/ep10abc-v23-browser-delivery.log` |
| 日志脱敏/密钥 | grep 敏感模式扫描本次构建与应用日志 | 0 命中 | 0 命中（`password=`/Bearer token/accessToken/身份证/手机号模式） | PASS | 本次扫描（DEF-03 的 ERROR 堆栈不含敏感值） |
| 依赖安全/许可证 | 无现成扫描入口 | 扫描 | 未执行 | 未覆盖（R-04） | 交接单「验证记录」第 52 行 |

## 企业级专项

- 权限反向测试：成员创建班次/考勤组/排班、纠正、查询他人结果与纠正历史、汇总他人均 403；跨租户成员与班次分别被 404/400 拒绝；租户范围取自认证主体，SQL 全部以 `actor.tenantId()` 过滤。结果见探针 `09D-01a~d`、`10A-01a~b`、`10B-04a~d`、`10C-02a`。
- 多租户隔离：租户 A/B 分别 bootstrap；B 管理员无法查看 A 的排班组与成员；跨租户userId 在结果/纠正/汇总接口均返回 404。排班组与班次查询均带 `tenant_id` 条件。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未新增或改变文件能力；`SecureFileApiTest`/`SecureFileFlowTest` 在 83 项回归中通过，未做本批专项深挖。
- 消息幂等、重复、乱序、断网和离线补偿：本批未触及消息链路；`DirectMessagingApiTest`、`MessageCollaborationApiTest`、群聊回归通过。
- 数据迁移与回滚：V21 扩展班次/组类型并新增排班表，V22 新增纠正表，V23 增加单调顺序号；全新 V1–V23 与独立 V22→V23 均通过且数据保留。回滚方案为「停写入、回退应用、保留 V21/V22/V23 结构与 Flyway 历史」；生产规模回滚与备份恢复未演练（R-05）。注意无 Git 提交，应用 JAR 哈希本次重建后变化（R-16），Git 级回滚点不可用（DEF-02）。
- 日志、敏感数据与密钥：日志模板仅输出 requestId/级别/消息；错误响应 `include-message: never`、`include-stacktrace: never`；审计与纠正表记录 creator/device/session/request。DEF-03 触发服务端 ERROR 堆栈，但不含口令或令牌。
- 依赖安全与许可证：未扫描（R-04，既有生产前风险）。
- Agent 工具授权、人工审批、失败兜底和审计：本批不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-03 | 本次新增/阻断 | 必填查询参数缺失或格式错误返回 500 | 1）以任一有效 token 登录；2）请求 `GET /api/v1/attendance/results?to=2026-12-01`（不带 `from`）；3）观察 HTTP 500 `INTERNAL_ERROR`，服务端日志出现 `MissingServletRequestParameterException` ERROR 堆栈。同类复现：`results` 缺 `to`/非法日期、`summary` 缺 `from`、`calendar-days` 缺 `from`、`result-corrections` 缺/非法 `userId`、`clock-records` 缺 `date`、`schedules` 缺 `from` 均 500；合法参数同接口返回 200 | 本批 AC-10A#2「起止日期必填」、AC-10B/10C 与 AC-09D 查询契约的失败路径语义错误；客户端无法区分参数错误与服务端故障，错误会触发 ERROR 告警 | `target/acceptance-evidence/workbuddy-error-semantics-20261202.json`（9 个 500 + 1 个 200 基线）；`workbuddy-probe-app-20261202-final.log:179-`；`GlobalExceptionHandler.java` 未处理 `MissingServletRequestParameterException`/`MethodArgumentTypeMismatchException` | 在 `GlobalExceptionHandler` 增加 400 映射（含参数名与原因），补充失败路径自动化测试；修复后另建重验报告，不覆盖本报告 |
| DEF-02 | 既有/阻断（流程） | 仓库无首个 Git 提交 | `git rev-parse HEAD` 报 `unknown revision`；`git status --short` 全为 `??` | 无法提供提交级 diff、版本标签与 Git 回滚点；只能以文件时间戳/JAR 哈希取证 | 本次 git 命令输出 | 发布前建立首个提交与标签，纳入变更管理 |
| R-04 | 既有/重要 | CVE 与许可证未扫描 | 仓库无扫描入口，角色边界禁止安装新工具 | 依赖漏洞/许可证风险未知 | 交接单「验证记录」第 52 行 | 由具备权限的 CI/安全岗用已批准工具扫描后再上线 |
| R-05 | 既有/重要 | 回滚与备份恢复未演练 | 仅有文档步骤 | 生产故障恢复时间不可量化 | 交接单 §部署/迁移/回滚 | 用生产快照在预发演练一次回退与恢复 |
| R-16 | 本次新增/一般（流程） | JAR 哈希不可复现 | 验收开始时 JAR 哈希与交接单一致（097E…）；停止占用 JAR 的本机实例后，`mvnw -B -DskipTests package` 重建得到 731192…；`pom.xml` 未配置 `outputTimestamp`/reproducible 构建 | 以 JAR 哈希作为交付指纹的可靠性下降（叠加 DEF-02）；源码在交接后无修改，功能探针使用重建 JAR 且 83 项测试通过 | `workbuddy-repackage-20261202.log`；两次 `sha256sum` 输出；`src/` mtime 检查 | 配置 Maven 可复现构建（固定输出时间戳）或改用内容哈希/签名；在同批交接中记录重建前后哈希 |
| R-17 | 本次新增/一般 | Web UI 未独立浏览器重放 | 本次仅静态复核 `chat/index.html` 并引用开发者三账号浏览器日志，未对验收隔离库重跑 `Verify-HaoChatThreeAccountApprovalBrowser.mjs` | UI 层证据独立性弱于 HTTP/DB 证据；不影响 DEF-03 的判定 | 执行记录中 Web UI 行；`target/user-review/ep10abc-v23-browser-delivery.log` | 修复 DEF-03 后使用全新隔离租户重放浏览器脚本，保留独立日志 |
| R-12 | 既有/一般 | 工作簿分期与本批范围张力 | 工作簿仍含补卡/申诉、部门日报/月报、Excel 导出等条目；本批仅交付 31 天只读汇总 | 后续范围沟通需显式说明剩余 P1 | 工作簿「审批考勤」相关条目 + 交接单「未实现」段 | 后续交接单继续显式列出剩余范围与计划 |

除 DEF-03 外，本次未发现可复现的功能、安全、权限、数据完整性或迁移失败。

## 发布建议

- 是否允许进入下一阶段：**否**。DEF-03 为本批接口失败路径的可复现功能缺陷，须修复并重验后再进入用户审核闸门。
- 必须修复项：DEF-03（必填/非法查询参数统一返回 400 参数校验错误，并补自动化测试）。DEF-02（Git 基线）为既有流程项，建议在 tagged release 前解决。
- 可接受风险及批准人：R-04、R-05 为既有生产前风险，需安全/运维责任人批准；R-16、R-17、R-12 为一般/流程或工具层风险，可由项目负责人后续消化。
- 重验范围：仅针对 DEF-03 修复，重跑 `GlobalExceptionHandler` 相关的失败路径自动化、本报告的 `workbuddy-error-semantics-20261202.json` 全部用例（9 个 500 用例应变为 400），并回归 `AttendanceFlowTest`、`DatabaseMigrationTest`；若同时修复 R-16，则额外核对固定时间戳后的 JAR 哈希可复现性。开发方修复后保留本报告，另建重验报告，不覆盖历史证据。
