# HC-EP-09C 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：休息日与节假日日历（`HC-EP-09C`）
- 被验收 Commit/hash：不适用——仓库无首个提交（`git rev-parse HEAD` 报 `unknown revision`），按交接单以文件时间戳、JAR SHA-256 与日志作交付指纹
  - 最终 JAR `target/haochat-server-0.1.0-SNAPSHOT.jar` SHA-256：`EFD2C7167BAB0FFABFECADC11C9C364B41704FED4A7A284675F284395BD7958C`（与交接单一致）；验收方重跑 `mvnw verify` 后哈希不变，构建可复现
- 验收时间：2026-12-01 12:41–13:02（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者，角色 `.codebuddy/agents/haochat-acceptance-reviewer.md`，遵循 `CODEBUDDY.md`）
- 环境：Windows；系统 Java 17.0.10，项目内 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper（`mvnw.cmd`）；Spring Boot 4.2.0；Docker 容器 `haochat-postgres-1`（postgres:17.7-alpine，127.0.0.1:5432，healthy）、`haochat-redis-1`（redis:8.4.0-alpine，healthy）；验收前 `git status` 全为未跟踪文件（无基线，见 DEF-02）

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`。只读核对到 ATT-001（考勤组与班次，必须/P1 第二阶段）："支持固定班、排班、弹性班、休息日和法定节假日""人员变动和班次变更有生效日期；历史统计不被回写"；ATT-002（打卡方式，GPS/Wi-Fi/外勤）；ATT-005（考勤报表，P1 第二阶段）。未发现与 HC-EP-09C 六条验收条件冲突的规则；排班/弹性班/报表属交接单明确排除范围（见 R-12 同类分期张力）。注：前期报告记录的旧路径（"即时通讯转件"）已不存在，本次按工作区搜索定位到新路径。
- 验收条件：`docs/acceptance/HC-EP-09C.md`（6 条可验证 AC + 接口与迁移约束）。
- 开发交接单：`docs/handoffs/HC-EP-09C-2026-12-01-development.md`（交接时间 2026-12-01 12:05）。这是 `docs/handoffs/` 中最新且此前无对应验收报告的单；本次未重复验收历史批次。
- 架构基线：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Spring Security、Flyway、Maven Wrapper、Testcontainers）。
- 本次覆盖：AC-01～AC-06 全部；Java 21 全量回归 75 项；V1–V20 全新迁移（DatabaseMigrationTest）；独立 V19→V20 增量迁移（克隆隔离库 + 最终 JAR 真实启动）；管理员/成员 HTTP 真实探针（权限反向、重复 409、类型校验 400、跨度 400、跨租户隔离、周末调休优先、非工作日打卡 409 零副作用、审计字段、不可变性）；今日视图 `calendarDay` 来源字段；前端静态安全（innerHTML/localStorage）；日志敏感模式扫描；三账号真实浏览器 UI 重放与诊断。
- 本次未覆盖及原因：生产规模迁移/锁等待/容量/备份恢复（禁访问生产）；CVE 与在线许可证扫描（仓库无扫描入口，角色边界禁止安装新工具，R-04）；基于 Git 的提交级 diff/回滚点（无提交，DEF-02）；真实国家节假日外部数据源、排班班次、弹性班、异常判定、报表（交接单明确排除）；公网/反向代理/TLS（R-13 同类，用户自行验证）；浏览器脚本 UI 文案逐字自动化（本次以重放 + 诊断探针覆盖核心断言，见 R-14）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 全量构建与回归 | `JAVA_HOME=<项目JDK21> mvnw.cmd -B verify`（输出重定向到 `target/acceptance-reviewer-verify-ep09c-20261201.log`） | 全部通过、0 跳过 | Tests run: 75, Failures: 0, Errors: 0, Skipped: 0；BUILD SUCCESS；耗时 8m50s | PASS | `target/acceptance-reviewer-verify-ep09c-20261201.log` |
| 考勤定向测试 | 全量中的 `AttendanceFlowTest` | 6 项含跨租户同日差异规则 | Tests run: 6, Failures: 0, Errors: 0 | PASS | 同上日志 `AttendanceFlowTest` 段 |
| 全新库迁移 | 全量中的 `DatabaseMigrationTest`（Testcontainers PG 17.7） | V1–V20 建表完整 | Tests run: 1，断言 7 张考勤相关表含 `attendance_calendar_days` | PASS | 同上日志；`src/test/java/com/haochat/migration/DatabaseMigrationTest.java:82-86` |
| V19→V20 增量迁移 | `CREATE DATABASE accreviewep09cinc TEMPLATE haochat_fix01`（基线 V19、无日历表）；用最终 JAR + JDK21 启动 `--server.port=18092 --spring.datasource.url=.../accreviewep09cinc` | 仅应用 1 个迁移到 V20，健康 UP，既有数据保留 | 日志 "Current version: 19" → "Migrating to version 20" → "Successfully applied 1 migration...now at v20"；`GET /actuator/health` = `{"status":"UP"}`；既有 shifts=1/groups=2/members=2/clock_records=2 不变 | PASS | `target/acceptance-reviewer-ep09c-inc-app.out.log`；迁移后 psql 查询 V20 表 10 列 + 5 约束齐全 |
| AC-01 成员管理接口 403 | `POST /api/v1/attendance/calendar-days`（member2 token）与 `GET .../calendar-days?from..to`（member token） | 403 | HTTP 403 `ACCESS_DENIED 仅企业管理员可管理考勤规则`（两次） | PASS | HTTP 探针；`AttendanceService.requireAdmin()` |
| AC-02 必填/类型白名单/重复 409 | 管理员 `POST` 合法规则→400 非法类型 `HOLIDAY`→409 同日覆盖尝试；`GET` 跨度 >366 天 | 201/400/409/400 | 201 PUBLIC_HOLIDAY；400 "日期类型只能是 WORKDAY、REST_DAY 或 PUBLIC_HOLIDAY"；409 "该日期已有日历规则，历史规则不能覆盖"；400 "跨度超过 366 天" | PASS | HTTP 探针；`AttendanceService.createCalendarDay()/calendarDays()` |
| AC-02 不可变性 | psql 查询同日规则与 `audit_events` | 仅 1 条规则、原始 PUBLIC_HOLIDAY 未被覆盖，审计字段非空 | `2026-12-25|PUBLIC_HOLIDAY|圣诞节测试|created_by=t|device_id=t|session_id=t|request_id=t` | PASS | 隔离库 psql 查询 |
| AC-03 今日来源/显式优先 | 成员 `GET /today`（默认工作日）；管理员建周末 `WORKDAY` 后 `GET /calendar-days` | `source=WEEKDAY_DEFAULT`；显式 `WORKDAY` 覆盖周末、`nonWorking=false` | 默认：`source=WEEKDAY_DEFAULT, nonWorking=false`；2026-12-05（周六）显式：`source=EXPLICIT, dayType=WORKDAY, nonWorking=false` | PASS | HTTP 探针；`AttendanceService.calendarDay()/calendarDays()` |
| AC-04 非工作日打卡 409 零副作用 | 建 2026-12-01 为 `REST_DAY`，成员 `POST /clock-records`（WIFI/IN） | 409，无原始记录、无打卡审计 | HTTP 409 "今天是验收休息日，无需打卡"；该租户 clock_records=0、`ATTENDANCE_CLOCK_RECORDED`=0 | PASS | HTTP 探针 + 隔离库 psql |
| AC-04 工作日打卡与重复拒绝 | 三账号浏览器脚本重放（含诊断注入）；HTTP 直接复现 | 工作日按钮可用、重复 409、Wi-Fi/外勤成功 | 脚本重放在"重复打卡"UI 断言超时，诊断确认因审核库残留打卡记录使脚本跳过填 Wi-Fi，前端收到 400 "Wi-Fi 标识不能为空"；补齐 Wi-Fi 后 UI 显示"打卡失败：今天已完成该类型打卡"；HTTP 复现 409 且 clock 计数恒为 2 | PASS（重放超时非产品缺陷，见 R-14） | `target/acceptance-reviewer-ep09c-browser-replay.log`；UI 诊断 `DUP_IN_DIAG`；HTTP 409 探针 |
| AC-05 Web 管理入口与成员 UI | 只读检查 `src/main/resources/static/chat/index.html`；三账号浏览器日志 | 管理员可按日建/查当月日历；成员今日页显示日历状态、非工作日禁用按钮并给原因 | `renderClock()` 按 `today.calendarDay.nonWorking` 禁用 `.clock-action` 并写 title；`createAttendanceCalendar()`/`renderAttendance()` 具备建/查；开发者三账号日志 26/26 PASS 含"管理员创建当天工作日历/重复日历规则不可覆盖/成员看到当日班次和工作日历" | PASS | index.html:371-378, 418；`target/user-review/ep09c-three-account-browser.log` |
| AC-06 审计与跨租户隔离 | 管理员 A/B 分别登录，B 查 12 月日历与今日 | B 看不到 A 的 `PUBLIC_HOLIDAY`；审计记录租户/操作者/设备/会话/请求 ID | B 返回 `[]`、今日为 `WEEKDAY_DEFAULT`；A 的 `ATTENDANCE_CALENDAR_DAY_CREATED` 四字段全非空 | PASS | HTTP 探针；`target/acceptance-reviewer-ep09c-crossTenantB.json`；psql |
| 会话隔离/群聊回归 | 开发者浏览器日志（会话 6/6、群聊 8/8） | 无回归 | 三账号群聊 8/8 PASS、会话隔离 6/6 PASS | PASS（既有证据） | `target/user-review/ep09c-three-account-chat-browser.log`、`ep09c-session-browser.log` |
| 日志脱敏/密钥 | `grep -rniE "password|secret|api[_-]?key|authorization: bearer"` 扫描本次构建与应用日志 | 0 命中 | 0 命中（排除测试账号明文环境变量与日志字段定义） | PASS | 本次扫描 + `target/user-review/haochat.err.log` 空 |
| 前端静态安全 | `grep -oE "innerHTML\s*=\|localStorage" index.html` | 0 命中 | 0 命中 | PASS | 交接单静态检查 + 本次复核 |
| 依赖安全/许可证 | 无现成扫描入口 | 扫描 | 未执行 | 未覆盖（R-04） | 交接单"验证记录"第 52 行 |

## 企业级专项

- 权限反向测试：成员 `POST`/`GET` 日历管理均 403；成员查看打卡记录 403（`AttendanceFlowTest.permissionsTenantBoundariesAndOverlapsFailClosed`、HTTP 探针）。租户范围仅取认证会话，客户端无法指定 tenant_id（SQL 全部以 `actor.tenantId()` 过滤）。
- 多租户隔离：租户 A 建 2026-12-25 `PUBLIC_HOLIDAY` 与 12-05 `WORKDAY`，租户 B 同区间返回 `[]` 且今日视同默认工作日；跨租户同日差异规则断言见 `AttendanceFlowTest.explicitWeekendWorkdayOverridesDefaultCalendar`。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本需求未新增或改变文件能力；既有文件流程回归 `SecureFileApiTest`/`SecureFileFlowTest` 在全量 75 项中通过，本批无改动。
- 消息幂等、重复、乱序、断网和离线补偿：本需求未触及消息链路；既有 `DirectMessagingApiTest`/`MessageCollaborationApiTest`/群聊浏览器重放在本批回归中通过。
- 数据迁移与回滚：V20 仅新增 `attendance_calendar_days`（10 列、5 约束含 `UNIQUE(tenant_id,calendar_date)`、`day_type` CHECK），未改写班次/考勤组/打卡；V19→V20 增量独立验证通过且既有数据保留。回滚方案为"停写入、回退应用、保留 V20 表与 Flyway 历史"（交接单 §回滚）；生产规模回滚与备份恢复未演练（R-05）。
- 日志、敏感数据与密钥：日志模板仅输出 requestId/级别/消息；错误响应 `include-message: never`、`include-stacktrace: never`；审计与规则表记录 device/session/request ID；本次日志敏感模式扫描 0 命中。
- 依赖安全与许可证：未扫描（R-04，既有生产前风险）。
- Agent 工具授权、人工审批、失败兜底和审计：本批不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-02 | 既有/阻断（流程） | 仓库无首个 Git 提交 | `git rev-parse HEAD` 报 `unknown revision`；`git status` 全为未跟踪 | 无法提供提交级 diff、版本标签与 Git 回滚点；只能以文件时间戳/JAR 哈希取证 | 本次 git 命令输出 | 发布前建立首个提交与标签，纳入变更管理 |
| R-04 | 既有/重要 | CVE 与许可证未扫描 | 仓库无扫描入口，角色边界禁止安装新工具 | 依赖漏洞/许可证风险未知 | 交接单"验证记录"第 52 行 | 由具备权限的 CI/安全岗用已批准工具扫描后再上线 |
| R-05 | 既有/重要 | 回滚与备份恢复未演练 | 仅有文档步骤 | 生产故障恢复时间不可量化 | 交接单 §部署/迁移/回滚 | 用生产快照在预发演练一次回退与恢复 |
| R-12 | 既有/一般 | 工作簿分期与本批范围张力 | 工作簿 ATT-001 将排班/弹性班列为必须(P1)，交接单明确排除 | 若按单批全量规格理解会产生范围争议 | 工作簿 ATT-001 + 验收条件第 9 行 | 后续交接单显式说明剩余 P1 计划 |
| R-14 | 本次新增/一般 | 浏览器重放脚本对审核库残留状态敏感 | 在开发者 11:53 已产生打卡记录的审核库上重放 `Verify-HaoChatThreeAccountApprovalBrowser.mjs`：脚本因 `hasClockIn=true` 跳过填写 Wi-Fi，第二次打卡收到 400 "Wi-Fi 标识不能为空"而非预期 409，断言超时 | 仅影响自动化重放的稳定性；产品行为经 HTTP 与 UI 诊断复核正确（补齐 Wi-Fi 后 UI 正确显示 409 文案，且零副作用） | `target/acceptance-reviewer-ep09c-browser-replay.log`；UI 诊断 `DUP_IN_DIAG` | 脚本在重复打卡步骤前无条件设置 Wi-Fi，或使用全新租户重放 |
| R-15 | 本次新增/一般 | 需求工作簿路径漂移 | 前期报告路径 `...即时通讯转件\..._最新版.xlsx` 已不存在；实际位于 `...即使通讯软件\..._最新版.xlsx` | 若按旧路径取证会误判资料缺失 | 本次有界搜索结果 | 更新会话交接/报告中的工作索引路径 |

本次未发现可复现的功能、安全、权限、数据完整性、迁移或回滚阻断级问题；无 FAIL 项。

## 发布建议

- 是否允许进入下一阶段：是（在既有 DEF-02 流程项按组织要求补齐提交基线的前提下）。HC-EP-09C 六条验收条件均通过，可进入用户审核闸门。
- 必须修复项：无产品代码缺陷。DEF-02（Git 基线）为既有流程项，建议在发布 tagged release 前解决。
- 可接受风险及批准人：R-04（CVE/许可证未扫描）、R-05（回滚未演练）为既有生产前风险，需安全/运维责任人批准后方可上线；R-12/R-14/R-15 为一般/工具层风险，可由项目负责人在后续迭代消化。
- 重验范围：仅当修复产品代码或迁移脚本时，重跑 `AttendanceFlowTest`、`DatabaseMigrationTest` 与 V19→V20 增量探针；若仅处理 DEF-02/R-14/R-15，则无需重验产品功能。开发方若后续修复，保留本报告，另建重验报告，不覆盖历史证据。
