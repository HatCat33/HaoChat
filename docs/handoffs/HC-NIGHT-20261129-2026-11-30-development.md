# HC-NIGHT-20261129 开发交接单

## 交付标识

- 需求名称：审批运行与操作、内置模板、敏感附件、固定班考勤组及 Wi-Fi/外勤原始打卡
- 需求版本：`HC-EP-07`、`HC-EP-08A` 至 `HC-EP-08E`、`HC-EP-09A` 至 `HC-EP-09B`
- Git 分支：`master`（仓库尚无首个提交）
- Commit/hash：不适用；按用户约束未创建 Git commit
- 交接时间：2026-11-30 12:45（Asia/Shanghai）
- 开发者：Codex

## 范围、非目标与验收条件

- 已批准范围：以 `docs/acceptance/HC-EP-07.md`、`HC-EP-08A.md` 至 `HC-EP-08E.md`、`HC-EP-09A.md` 和 `HC-EP-09B.md` 为可验证验收条件。
- 已实现：审批定义、版本冻结、条件节点、抄送、单人/或签/会签、实例/待办/轨迹、同意/拒绝、撤回、催办、转交、退回上一节点、会签加签、五类内置模板复制、审批敏感附件最小预览授权。
- 已实现：固定班次、带生效日期的固定班考勤组、成员当日班次、Wi-Fi 与主动外勤打卡、隐私确认、不可变原始记录、管理员按日人员/记录查询。
- 已实现 Web 入口：管理员可视化配置审批与考勤；成员可发起、处理和查看审批，可查看当日班次并完成 Wi-Fi/外勤上下班打卡；包含输入校验、空/成功/失败反馈和高风险确认。
- 明确未实现：EP-08 的真实下游异常补偿。当前没有可联动下游，禁止以空队列或无实际补偿对象的占位实现冒充完成。
- 明确未实现：排班班次、弹性班、休息日/节假日、Wi-Fi 白名单/GPS 围栏命中、照片水印、异常判定、补卡联动和考勤报表；这些仍属于 EP-09/EP-10 后续范围。
- 非目标：移动端路线调整、生产发布、真实短信/邮件渠道、CVE/许可证工具引入、备份恢复和容量演练。

## 实现范围

- 关键设计决定：审批实例固定引用发布版本；审批历史、任务轮次、转交/加签/附件绑定和考勤原始记录只追加不覆盖。
- 关键设计决定：审批附件通过文件模块公开接口授予 `APPROVAL` 来源的最小预览权，不授予下载、转发、编辑、删除、恢复或权限管理能力。
- 关键设计决定：考勤按 `Asia/Shanghai` 工作日和生效日期解析归属；同成员同工作日同打卡类型由数据库唯一约束和服务校验共同保证幂等冲突语义。
- 审批接口：`/api/v1/approvals` 下的 definitions、templates、instances、tasks，以及 publish、disable、decision、withdraw、remind、transfer、return、countersign 动作。
- 考勤接口：`/api/v1/attendance` 下的 shifts、groups、today、clock-records；`GET /clock-records?date=YYYY-MM-DD` 仅企业管理员可用。
- 错误与兼容：未认证 401、已认证但无动作权限 403、跨租户资源 404、非法结构/字段 400、状态冲突/重复动作 409；接口和字段均为新增，旧客户端可忽略，新迁移不修改既有消息、身份、组织表字段。
- 主要服务端文件：`ApprovalController.java`、`ApprovalService.java`、`AttendanceController.java`、`AttendanceService.java`、`SecureFileAccess.java`、`SecureFileService.java`。
- 数据迁移：`V12__approval_definition_and_runtime.sql` 至 `V19__attendance_clock_records.sql`。
- Web 与测试：`src/main/resources/static/chat/index.html`、`ApprovalFlowTest.java`、`AttendanceFlowTest.java`、`DatabaseMigrationTest.java`、`Verify-HaoChatThreeAccountApprovalBrowser.mjs`、`Verify-HaoChatSessionIsolationBrowser.mjs`。

## 权限与数据

- 受影响角色和数据范围：租户管理员管理审批定义、班次和考勤组；在职成员按参与关系发起/处理审批并仅查看本人考勤；企业打卡记录列表仅租户管理员可按日查看。
- 服务端授权点：所有请求从认证会话注入租户、用户、设备和会话上下文；定义管理、具体任务动作、参与关系、成员在职状态和管理员查询均在服务端校验。
- 文件权限：审批只新增元数据与在线预览能力；下载、转发、编辑、删除、恢复、彻底删除和权限管理仍默认拒绝并由文件模块分别授权与审计。
- 多租户隔离方式：所有审批、附件、成员、班次、考勤组和打卡查询均带服务端租户条件；跨租户资源按 404 隐藏，客户端不得指定有效租户范围。
- 审计事件：审批定义/实例/任务动作、模板复制、班次/考勤组创建和 `ATTENDANCE_CLOCK_RECORDED` 均记录操作者、租户、目标、设备 ID、会话 ID、请求 ID 和服务端时间；不记录令牌、密码或完整敏感附件内容。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 定向 Java 回归 | 项目 Java 21 执行 `AttendanceFlowTest,ApprovalFlowTest,DatabaseMigrationTest` | PASS：4+9+1，共 14 项；0 失败、0 错误、0 跳过 | `target/surefire-reports/`；自动编排日志 |
| 全量构建与回归 | 项目 Java 21 执行 `mvnw.cmd -B verify` | PASS：16 个套件、73 项；0 失败、0 错误、0 跳过；BUILD SUCCESS | `target/surefire-reports/`；`target/automation/codex-20261130-105051-NightDevelop-round1.log` |
| 全新库迁移 | Testcontainers PostgreSQL 17.7 执行 V1 至 V19 | PASS | `DatabaseMigrationTest` Surefire 报告与自动编排日志 |
| 既有库增量迁移 | 审核库从 V18 升至 V19，独立实例 18097 健康检查 | PASS；服务 `UP` | 自动编排日志；本机审核数据库 |
| 三账号审批与考勤浏览器 | admin/member/member2 真实 Chrome 流程 | PASS：22 项，含打卡、重复拒绝、管理员查询及审批全链路 | 自动编排日志第 82522 行附近；浏览器运行目录 `target/browser-ep07-review-*` |
| 三账号群聊回归 | 真实 Chrome 建群、实时消息、角色、退出、转让、解散 | PASS：8 项 | 自动编排日志第 83833 行附近 |
| 会话隔离回归 | 真实 Chrome 双设备/旧窗口/退出流程 | PASS：6 项 | 自动编排日志第 85252 行附近 |
| 数据库审计核验 | 查询两条原始打卡及对应审计事件 | PASS：设备 ID、会话 ID、请求 ID 均非空 | 本机审核 PostgreSQL；自动编排日志 |
| 前端脚本语法 | Node 对浏览器验证脚本执行语法检查并真实运行 | PASS | 自动编排日志 |
| 静态敏感信息扫描 | `rg` 扫描源码中的密钥式赋值 | PASS：无命中 | 2026-11-30 收尾记录 |
| 依赖安全/许可证 | 仓库没有现成扫描入口，本窗口未安装新工具 | 未执行 | 既有风险 R-02，生产前必须补齐 |

- 最终 JAR：`target/haochat-server-0.1.0-SNAPSHOT.jar`
- JAR SHA-256：`E014B19A8E2B05B47CAD0EFE0B778332678A1EA2B07CAABF257BBCC3895C4275`
- 项目计划双副本在交接前已同步修改，交付结束时需再次校验内容哈希一致。

## 部署、迁移与回滚

- 配置变化：无生产配置变更；本机审核验证码开关仅限开发/验收，禁止用于生产。
- 数据迁移步骤：停止写入后备份数据库；使用本交付 JAR 启动，由 Flyway 按顺序执行 V12 至 V19；检查 `flyway_schema_history`、健康端点和审批/考勤冒烟流程。
- 向后兼容：迁移只新增审批、通知、附件权限来源和考勤相关表/列/约束；旧客户端可忽略新接口与页面入口；历史审批、文件、消息和身份数据不改写。
- 回滚步骤：先停止审批与考勤写入，恢复上一应用版本；保留 V12 至 V19 表、列及历史数据，不手工删除 Flyway 历史、不删除审批轨迹或打卡原始记录。需要再次前向发布时复用原迁移版本。
- 预期停机或影响：迁移已在全新库和既有审核库验证；生产仍应在维护窗口完成备份与迁移，具体锁等待和大数据量耗时尚未演练。

## 已知风险

- 已知问题：仓库尚无首个 Git 提交，无法提供提交级 diff 和可回滚版本标签；本交付以文件、测试报告和 JAR 哈希作为指纹。
- 未覆盖项及原因：真实下游审批补偿尚无集成对象；生产规模迁移、备份恢复、并发/容量、TLS/反向代理、多实例实时连接、CVE 和许可证扫描尚未执行。
- 需要验收方重点验证：跨租户审批/考勤 404、普通成员管理接口 403、审批附件仅预览、审批重复动作和重复打卡 409、V18→V19 增量迁移、外勤隐私确认与审计上下文。
- 静态关注项：既有 `static/admin/organization.html` 使用 `innerHTML` 渲染经过 `escapeHtml` 的字段，本窗口未修改该页；建议 WorkBuddy 复核转义覆盖而非把本批无关重构混入交付。
- 需要人工决策：移动端是否从 EP-12 前移仍未决定；下一批在本次 WorkBuddy `PASS` 且用户审核通过前不得启动。
