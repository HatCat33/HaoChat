# HC-WINDOW-20261202-EP10DF-EP11 独立验收报告

## 结论摘要

- 最终结论：**PASS**（本批 4 个需求 ID 的全部阻断级验收条件均通过，证据完整；既有流程/生产前风险仍未关闭）
- 需求名称与版本：`HC-EP-10D`（请假类型、余额与审批联动）、`HC-EP-10E`（补卡与异常申诉闭环）、`HC-EP-10F`（部门报表与受控导出）、`HC-EP-11`（企业治理与三类后台）；合并交接批次 `HC-WINDOW-20261202-EP10DF-EP11`
- 被验收 Commit/hash：
  - Git 仓库仍无首个提交，`git rev-parse HEAD` 报 `unknown revision`；工作区全部文件未跟踪（DEF-02 仍存在，既有流程项）。
  - 交付 JAR：`target/haochat-server-0.1.0-SNAPSHOT.jar` SHA-256 = `4FB4D1EF0FF2719E79710737F43958EC00ACABCDD994548ECF21579B2AC20138`，与交接单一致；本次全量验证用 `-Dspring-boot.repackage.skip=true`，前后哈希未变。
  - 源码指纹：`find src -newermt "2026-12-02 22:35"` 为空；关键服务 mtime 均早于交接时间 22:35（GovernanceService 21:47、AttendanceWorkflowService 19:48、AttendanceReportService 19:58），交接后源码无改动。
- 验收时间：2026-12-02 22:44–23:30（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者，角色 `.codebuddy/agents/haochat-acceptance-reviewer.md`，遵循 `CODEBUDDY.md`）
- 环境：Windows；系统 Java 17.0.10，项目内 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper；Spring Boot 4.2.0；Docker 容器 `haochat-postgres-1`（PostgreSQL 17.7）与 `haochat-redis-1`（Redis 8.4）健康。独立隔离库 `accreviewep10df`（18110）从 V1 迁移至 V26；独立增量库 `accreviewep10dfinc_v23`（18102）以真实 V1–V23 schema + flyway 历史为基线增量到 V26；开发方 18080 实例未改动；8080 占用未动。
- 结论依据：Java 21 全量 98 项测试 0 失败/0 跳过；独立 HTTP 探针 82 项（EP10D/10F/11 共 69 项 + EP10E 13 项）全部通过；V1–V26 全新迁移与 V23→V26 增量迁移均成功；审批通过原子扣减 540 分钟、重复审批不重复扣减、销假恢复原值，余额流水只追加（ADJUST/DEBIT/RESTORE）；治理高风险审计与告警证据完整；日志脱敏与前端静态扫描 0 命中。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（只读，本批未重新解释业务规则；历史报告已完成交叉核对）。
- 验收条件：`docs/acceptance/HC-EP-10D.md`（9 条）、`HC-EP-10E.md`（8 条）、`HC-EP-10F.md`（8 条）、`HC-EP-11.md`（10 条），共 35 条。
- 开发交接单：`docs/handoffs/HC-WINDOW-20261202-EP10DF-EP11-development.md`（2026-12-02 22:35），是 `docs/handoffs/` 中最新且无对应验收报告的交接单（上一批 FIX01 已于 19:35 验收）。
- 架构基线：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Spring Security、Flyway、Maven Wrapper、Testcontainers）。
- 本次覆盖：35 条 AC 映射的独立 HTTP/WebSocket 反向与正向探针；Java 21 全量 98 项；V1–V26 全新迁移与 V23→V26 增量迁移；余额/流水/告警证据的数据库层只追加核验；日志脱敏与前端静态安全扫描。
- 本次未覆盖及原因：真实双浏览器 UI 自动化未由验收方独立重放（沿用开发方 36 项三账号 + 10 项工作区浏览器证据，R-17 沿用为一般风险）；生产规模迁移、备份恢复、公网/代理/TLS、CVE 与许可证扫描（无现成扫描入口，角色边界禁止安装新工具，R-04）；Git 提交级 diff（DEF-02）；移动端/EP-12（本批明确排除）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 待验收判定 | `ls docs/handoffs/` 对比 `docs/reports/` | 最新交接单无报告才验收 | EP10DF-EP11 交接单 22:35，无报告；只验收本批 | PASS | 目录清单 |
| 交付指纹 | `sha256sum` JAR；`git rev-parse HEAD`；`git status --short`；`find src -newermt` | 哈希一致、交接后无改动 | 哈希 `4FB4D1EF…20138` 一致；无提交；交接后源码无改动 | PASS（DEF-02 既有） | 本次命令输出 |
| Java 21 全量验证 | `JAVA_HOME=.tools/jdk21… ./mvnw -B -Dspring-boot.repackage.skip=true verify` | 全部通过、0 跳过 | `Tests run: 98, Failures: 0, Errors: 0, Skipped: 0`；`BUILD SUCCESS`，8m23s；JAR 哈希不变 | PASS | `target/acceptance-evidence/workbuddy-verify-ep10df-ep11-20261202.log` |
| 本批核心测试类 | surefire 汇总 | 治理/考勤/迁移/边界通过 | GovernorFlow/Api、ModuleBoundaries(4)、AttendanceFlow(18)、DatabaseMigration(1)、RequestIdFilter(7) 等 98 项 0 失败 | PASS | `target/surefire-reports/*.txt` |
| 全新库迁移 | 隔离库 `accreviewep10df` 启动最终 JAR，`/actuator/health` | V1–V26 成功，health UP | `Successfully applied 26 migrations … now at version v26`；health `UP` | PASS | `target/acceptance-evidence/wb-ep10df-app-18100.log`（首次建库）、`wb-ep10df-final-app.log` |
| 增量迁移 V23→V26 | 以 psql 应用 V1–V23 建真实基线 + 复制 flyway 历史，启动最终 JAR 于 18102 | 仅应用 V24/V25/V26，既有数据保留 | `Successfully applied 3 migrations … now at version v26`；health `UP`；v23 基线 23 条历史 | PASS | `target/acceptance-evidence/wb-ep10df-inc-18102.log` |
| 独立 HTTP 探针（EP10D/10F/11） | `wb-ep10df-probe.py` 在 18110 对双租户 admin/member/member2 执行 69 项 | 全 PASS | 69/69 PASS（EP10D 24、EP10F 8、EP11 28 + 基础 9） | PASS | `target/acceptance-evidence/wb-ep10df-probes.json`、`wb-ep10df-probes.log`、`wb-ep10df-probe.py` |
| 独立 HTTP 探针（EP10E） | `wb-ep10e-probe.py` 在 18110 执行 13 项 | 全 PASS | 13/13 PASS（未来日期/非法类型/非法目标状态/非异常日 409/他人申请 403/策略权限） | PASS | `target/acceptance-evidence/wb-ep10e-probes.json`、`wb-ep10e-probes.log` |
| 请假审批余额联动 | EP10D 探针：发布 LEAVE 定义→成员请假→审批→查余额→重复审批→销假 | 扣减一次、不重复、恢复原值 | 余额 used 0→540（扣减 540 分钟）→重复审批仍 540→销假回 0 | PASS | `wb-ep10df-probes.log` 中 EP10D 联动段 |
| 余额流水只追加 | psql 查 `attendance_leave_balance_entries` | ADJUST/DEBIT/RESTORE 各一条、成对 | `ADJUST:1 delta=960`、`DEBIT:1 delta=540`、`RESTORE:1 delta=-540` | PASS | 本次 psql 输出 |
| 治理锁死保护 | EP11 探针：最后运营撤权/自有企业停用/自提权 | 全部 400 拒绝 | 撤权自锁 400、停用自有企业 400、普通成员后台 403、角色不可自提权 | PASS | `wb-ep10df-probes.json` EP11 段 |
| 高风险告警/证据 | 治理探针 + psql 查 risk_alert_evidence/审计 | 告警去重、证据只追加、审计完整 | alerts=3/evidence=3；BOOTSTRAPPED/ROLE_GRANTED×2/TEMPORARY_ACCESS/EXPORTED 审计齐全 | PASS | 本次 psql 输出 |
| XLSX 真实性 | EP10F 探针导出并校验 | 200、XLSX 类型、ZIP 魔数、非空、无令牌 | `504b`、spreadsheetml、4524 字节、无密码/令牌、导出 ID 回传 | PASS | `wb-ep10df-probes.json` EP10F 段 |
| 日志脱敏 | `grep -aic` 扫描最终实例日志与开发方审核日志 | ERROR/Exception/口令/令牌 0 命中 | 最终实例 0；`haochat.out.log`/`haochat.err.log` 均 0 | PASS | 本次命令输出 |
| 前端静态安全 | `grep -cE 'innerHTML=\|eval(\|localStorage'` 扫描两个页面 | 0 命中 | chat/index.html=0、attendance/index.html=0 | PASS | 本次命令输出 |
| 依赖安全/许可证 | 无扫描入口，角色边界禁止安装工具 | 扫描 | 未执行（R-04） | 未覆盖 | 交接单「已知风险」 |

## 企业级专项

- 权限反向测试：EP11 三类后台（企业管理员/平台运营/运维安全）正反权限全部验证。普通成员访问三类后台均 403；企业管理员进平台/运维后台 403；平台运营进运维后台 403、运维进平台后台 403；匿名 401；治理角色授权/撤权错误确认词 400；最后运营撤权自锁 400；停用所属企业 400；运维不能处置告警 403（安全审计员可处置）；成员查他人余额/申请 403；成员建假期类型 403；成员改补卡策略 403；成员查全员打卡 403。均服务端拒绝，未靠前端隐藏。
- 多租户隔离：验收方独立建租户 A/B，跨租户查余额返回 404「成员不存在」；跨租户 B 用户治理角色全 False；平台治理用户列表按 tenantId 隔离；两租户数据互不可见。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批无变更；`SecureFileApiTest`/`SecureFileFlowTest` 在全量 98 项中通过；三账号浏览器证据含敏感附件仅可预览不可下载。
- 消息幂等、重复、乱序、断网和离线补偿：本批无变更；消息/群聊测试在全量回归中通过，本批无专项深挖。
- 数据迁移与回滚：全新库 V1–V26 与独立 V23→V26 增量迁移均 PASS；新结构以追加为主（V24 的 ALTER 仅加列），余额流水/告警证据/审计只追加；应用回滚可退 JAR 保留 V24–V26 结构；生产规模回滚与备份恢复未演练（R-05），无 Git 回滚点（DEF-02）。
- 日志、敏感数据与密钥：错误响应 `include-message: never`、`include-stacktrace: never`；request ID header/body 一致且清洗不安全输入（DEF-03 修复回归 3 项 400）；日志模板无口令/令牌，实测 0 命中。
- 依赖安全与许可证：未扫描（R-04，既有生产前风险）。
- Agent 工具授权、人工审批、失败兜底和审计：本批不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-02 | 既有/阻断（流程） | 仓库无首个 Git 提交 | `git rev-parse HEAD` 报 `unknown revision`；`git status --short` 全 `??` | 无法提供提交级 diff、标签与 Git 回滚点 | 本次 git 命令输出 | 发布前建立首个提交与标签 |
| R-04 | 既有/重要 | CVE 与许可证未扫描 | 仓库无扫描入口，角色边界禁止安装工具 | 依赖漏洞/许可证风险未知 | 交接单「已知风险」 | 由有权限的 CI/安全岗用批准工具扫描 |
| R-05 | 既有/重要 | 回滚与备份恢复未演练 | 仅有文档步骤 | 生产恢复时间不可量化 | 交接单 §部署/迁移/回滚 | 用生产快照在预发演练 |
| R-02 | 既有/一般 | 15 分钟锁定未真实到期、CVE/许可证未扫描、回滚未演练（历史遗留合并项） | 见历史报告 | 生产前风险 | 历史验收报告 | 生产候选阶段统一处理 |
| R-12 | 既有/一般 | 工作簿分期与本批范围张力 | 工作簿仍含补卡/申诉、部门报表、Excel 导出等条目；本批已覆盖这些条目 | 后续范围沟通需显式说明剩余 P1 | 工作簿 + 交接单 | 后续交接单继续显式列出剩余范围 |
| R-16 | 既有/一般 | JAR 哈希不可复现 | 本次以 `-Dspring-boot.repackage.skip=true` 避免重建，哈希与交接单一致 | 以 JAR 哈希作交付指纹的可靠性下降 | 本次哈希命令输出 | 配置 Maven 可复现构建或改用签名/内容哈希 |
| R-17 | 既有/一般 | 未独立重放浏览器 UI | 验收方未重放 36 项三账号 + 10 项工作区浏览器脚本，沿用开发方证据 | UI 交互层证据为开发者自证 | 交接单浏览器日志 | 关键里程碑由验收方独立重放一次 |
| R-20 | 本次新增/一般（环境） | 验收期多次遇到端口占用与进程残留 | 18100 端口被遗留验收实例占用，改用 18110 后正常；不影响被测行为 | 验收环境资源竞争，非产品缺陷 | 本次 netstat/端口切换记录 | 验收前统一清理验收端口 |
| R-21 | 本次新增/一般（工具） | 独立探针脚本因 schema 契约多次调整 | 审计端点为 `/api/v1/approvals`（复数）、clock-records 为管理员端点、FIXED 班次不接受弹性参数、请假类型名需匹配模板 SELECT 选项；均为脚本测试数据适配，非产品缺陷 | 探针脚本健壮性 | `wb-ep10df-probe.py` 迭代记录 | 后续复用时先读控制器契约 |

说明：本次验收过程中出现的失败（平台运营重复 bootstrap 409、成员 token 因会话轮换 401、请假时长/余额/假期类型名校验失败、clock-records 403、策略端点 405）全部定位为验收脚本/测试数据的适配问题，修正脚本并在干净隔离库重跑后均通过；无一项被判定为产品缺陷，也未把任何真实失败降级为提醒。

## 发布建议

- 是否允许进入下一阶段：**是**，仅限本批 `HC-WINDOW-20261202-EP10DF-EP11` 通过独立验收，可进入用户审核闸门；按项目约束，在 WorkBuddy PASS 且用户批准前不得进入 EP-12 或移动端设计。
- 必须修复项：本批无新增必须修复项；DEF-02 为既有流程项，建议在 tagged release 前解决。
- 可接受风险及批准人：R-04、R-05 需安全/运维责任人批准；R-02、R-12、R-16、R-17、R-20、R-21 由项目负责人后续消化。
- 重验范围：本报告不覆盖历史报告；若后续修复 DEF-02/R-16 或本批被退回修复，应新建报告（FIX 批次或重验报告），不得覆盖本报告。
