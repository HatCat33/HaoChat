# HC-EP-09C 开发交接单

## 交付标识

- 需求名称：休息日与节假日日历
- 需求版本：`HC-EP-09C`
- Git 分支：`master`（仓库尚无首个提交）
- Commit/hash：不适用；按用户约束未创建 Git commit
- 交接时间：2026-12-01 12:05（Asia/Shanghai）
- 开发者：Codex

## 范围、非目标与验收条件

- 已批准范围：以 `docs/acceptance/HC-EP-09C.md` 为可验证验收条件。
- 已实现：企业管理员按具体日期新增 `WORKDAY`、`REST_DAY` 或 `PUBLIC_HOLIDAY`；未配置日期按 Asia/Shanghai 自然星期推导，显式规则优先。
- 已实现：周末调休工作日可正常打卡；休息日和法定节假日返回 409，且不产生原始打卡或打卡审计。
- 已实现：成员今日考勤显示日历类型、来源和名称；非工作日禁用 Web 打卡入口并说明原因。
- 已实现：管理员 Web 入口创建和查看当月显式规则；同企业同日期只新增一次，重复创建返回 409，不覆盖历史。
- 明确未实现：排班班次、弹性班、国家节假日外部同步、异常判定、请假联动和考勤报表。

## 实现范围

- 关键设计决定：日历规则以租户和日期建立唯一约束并保持不可变；调整必须选择尚未配置的日期，避免回写历史。
- 关键设计决定：自然星期只是无显式规则时的服务端默认值；显式 `WORKDAY` 可覆盖周末，显式休息日/法定节假日可覆盖工作日。
- 接口：`GET /api/v1/attendance/calendar-days?from=...&to=...`、`POST /api/v1/attendance/calendar-days`，以及 `GET /api/v1/attendance/today` 新增兼容字段 `calendarDay`。
- 查询约束：仅企业管理员可管理日历；日期跨度最多 366 天；租户范围只来自认证会话。
- 数据迁移：`V20__attendance_calendar_days.sql` 仅新增日历规则表、检查约束和租户日期唯一约束，不改写既有班次、考勤组或原始打卡。
- 主要变更：`AttendanceController.java`、`AttendanceService.java`、`chat/index.html`、`AttendanceFlowTest.java`、`DatabaseMigrationTest.java`、浏览器审核与启动脚本。

## 权限与数据

- 受影响角色和数据范围：租户管理员管理本企业日历；普通成员只能通过今日考勤查看服务端解析后的本日状态。
- 服务端授权点：管理接口校验管理员角色；查询和写入都使用认证主体的租户 ID；客户端不能指定租户范围。
- 多租户隔离方式：规则表和所有查询均按 `tenant_id` 限定；跨租户同日规则测试确认企业 A 看不到企业 B 数据。
- 审计事件：`ATTENDANCE_CALENDAR_DAY_CREATED` 记录租户、操作者、目标规则、设备 ID、会话 ID、请求 ID 和服务端时间。
- 文件权限：本需求不新增或改变文件查看、下载、转发、外发、编辑、删除或授权能力。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 全量构建与回归 | 项目 Java 21 执行 `mvnw.cmd -B verify` | PASS：75 项，0 失败、0 错误、0 跳过；BUILD SUCCESS | `target/verify-ep09c-20261201.log`、`target/surefire-reports/` |
| 最终考勤定向回归 | 项目 Java 21 执行 `AttendanceFlowTest` | PASS：6 项，含跨租户同日差异规则 | `target/attendance-ep09c-final-20261201.log` |
| 全新库迁移 | Testcontainers PostgreSQL 17.7 执行 V1 至 V20 | PASS | 全量回归日志、`DatabaseMigrationTest` |
| 既有库增量迁移 | 保留审核库 V19→V20 并启动最终 JAR | PASS；schema V20，健康状态 `UP` | `target/user-review/haochat.out.log` |
| 三账号审批与考勤浏览器 | admin/member/member2 真实 Chrome | PASS：26/26，含创建、重复拒绝、成员可见和工作日可打卡 | `target/user-review/ep09c-three-account-browser.log` |
| 三账号群聊回归 | 真实 Chrome 群聊主流程 | PASS：8/8 | `target/user-review/ep09c-three-account-chat-browser.log` |
| 会话隔离回归 | 真实 Chrome 双设备与退出流程 | PASS：6/6 | `target/user-review/ep09c-session-browser.log` |
| 数据库审计核验 | 查询日历规则及对应审计事件 | PASS：设备、会话、请求 ID 均非空 | 本机审核 PostgreSQL 探针 |
| 前端静态安全 | 检查聊天页 DOM 写入与浏览器存储 | PASS：`innerHTML=0`、`localStorage=0` | 2026-12-01 收尾记录 |
| 日志敏感模式 | 扫描构建、应用和浏览器日志 | PASS：0 命中 | 2026-12-01 收尾记录 |
| 依赖安全/许可证 | 仓库没有现成扫描入口，本窗口未安装新工具 | 未执行 | 既有生产前风险 |

- 最终 JAR：`target/haochat-server-0.1.0-SNAPSHOT.jar`
- JAR SHA-256：`EFD2C7167BAB0FFABFECADC11C9C364B41704FED4A7A284675F284395BD7958C`
- 最终打包使用项目内 Java 21 和 `-DskipTests`，因为此前同一源码产品代码已完成 75 项全量回归；打包日志为 `target/package-ep09c-final-20261201.log`。

## 部署、迁移与回滚

- 配置变化：无生产配置变化；审核启动脚本新增本地验证码开关和已验证后快速重启开关，仅供本机审核。
- 数据迁移步骤：停止考勤规则写入并备份数据库；使用本交付 JAR 启动，由 Flyway 从 V19 执行 V20；检查 `flyway_schema_history`、健康端点和日历管理/今日考勤冒烟流程。
- 向后兼容：V20 只新增表；`today.calendarDay` 为新增响应字段，旧客户端可忽略；既有班次、考勤组、打卡和审批数据不改写。
- 回滚步骤：先停止日历规则写入，恢复上一应用版本；保留 V20 表和已创建规则，不删除 Flyway 历史。旧应用不会读取新表，后续前向发布继续使用 V20。
- 预期停机或影响：本地 V19→V20 已验证；生产应在维护窗口备份后迁移，生产规模锁等待和耗时尚未演练。

## 已知风险

- 已知问题：仓库尚无首个 Git 提交，无法提供提交级 diff、版本标签或 Git 回滚点；以文件、日志和 JAR 哈希作为交付指纹。
- 未覆盖项及原因：真实国家节假日数据源、排班和弹性班不在本切片；生产规模迁移、容量、备份恢复、CVE 与许可证扫描尚未执行。
- 需要验收方重点验证：普通成员管理接口 403、重复规则 409 且历史不变、跨租户不可见、周末显式工作日优先、非工作日打卡零副作用、V19→V20 增量迁移。
- 需要人工决策：本批 WorkBuddy PASS 且用户审核通过后，再决定先继续排班班次还是弹性班。
