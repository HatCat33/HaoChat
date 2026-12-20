# HC-DOC-COLLAB-001-FIX01 独立验收报告（原 FAIL 重验）

## 结论摘要

- 最终结论：**PASS**（仅针对 `HC-DOC-COLLAB-001-FIX01` 对 DEF-01～DEF-04 的重验范围；不构成生产发布批准）
- 需求名称与版本：企业文档中心 WorkBuddy FAIL 修复，`HC-DOC-COLLAB-001-FIX01`
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（`master`）。交接单声明基线 `e023a3e`、未 commit/push，与实测一致。
- 验收时间：2026-12-14 12:16–12:50（Asia/Shanghai）
- 验收者：WorkBuddy 独立验收角色（`haochat-acceptance-reviewer`）
- 环境：
  - Windows 11 / Git Bash；系统 JDK 17，全部构建与运行使用项目自带 JDK 21 `F:/HaoChat/.tools/jdk21-extracted/jdk-21.0.13.1+2`（实测 `21.0.13.1`）。
  - Maven Wrapper（Spring Boot 4.2.0）+ Testcontainers PostgreSQL 17.7 / Redis；Gradle Wrapper 9.6.0；Node.js 22.23.4 用于实时探针。
  - Docker Desktop 本次由验收方启动（server 26.1.4）；独立实时实例 `http://127.0.0.1:18120`，独立数据库 `haochat_fix01_acc`（隔离容器端口 15432/16379，一次性 bootstrap token）。验收后实例已停止、容器已删除；8080/5432/6379 未触碰。
  - 运行时关闭限流与实时通道以避免探针噪声（`haochat.security.rate-limit.enabled=false`、`haochat.realtime.enabled=false`、`management.health.redis.enabled=false`），均为验收实例参数，未修改任何项目配置。
- 工作区状态：HEAD 无新提交；209 项已跟踪/未跟踪修改为跨批次历史未提交内容，验收前后 `git status --porcelain` 行数一致（209）。737 个产品源文件 SHA-256 基线 `sha256sum -c` 验收前/后均 737/737 OK（聚合 `efd82b634ada133ae0ab618d89a5ab7e` 前后一致）。`git diff --check` 退出 0（仅 LF/CRLF 提示）。未修改任何产品代码、测试、需求、架构、迁移或交接单；仅新建本报告及 `target/acceptance-evidence/hc-doc-collab-fix01/` 证据。

## 资料与范围

- 需求文件：`C:/Users/m1839/OneDrive/桌面/ch/我的公司/即时通讯软件/HaoChat企业级需求规格说明书_最新版.xlsx`（存在，只读，56,602 B）；本修复为收窄范围的对原 FAIL 的缺陷修复，业务标准沿用批准工作簿 DOC-001..DOC-007、SEC-008 与“批量操作/逐项鉴权”条目（由原报告字符串索引 242–259、415–433、616–619 抽取，本次不新增业务规则）。
- 验收条件：`docs/acceptance/HC-DOC-COLLAB-001-FIX01.md`（DEF-01～DEF-04 共 22 条可验证条件）；原条件 `docs/acceptance/HC-DOC-COLLAB-001.md`（18 条，FIX01 明确不降低其标准）。
- 开发交接单：`docs/handoffs/HC-DOC-COLLAB-001-FIX01-development.md`（2026-12-14 11:40，为 `docs/handoffs/` 中时间戳最新且无对应报告者；原 FAIL 报告 01:01 早于本交接单，不构成重复）。
- 原失败报告：`docs/reports/HC-DOC-COLLAB-001-ACCEPTANCE-2026-12-14.md`（DEF-01～DEF-04，保留不覆盖）。
- 架构/契约/文档：`docs/architecture/ADR-0007-ENTERPRISE_DOCUMENT_COLLABORATION.md`、`src/main/resources/static/openapi/haochat-v1.yaml`、`docs/DOCUMENT_COLLABORATION_CONFIGURATION_AND_ROLLBACK.md`、`STRUCTURE.md`。
- 事实来源处理：用户指令 > 规格工作簿 > 验收条件 > 架构决策 > 交接单；资料无相互矛盾项，未从缺失明细自行推导业务规则。
- 本次覆盖：DEF-01 文档中心（RECENT/MINE/GROUP/BUSINESS_SPACE/FAVORITES/TRASH/SEARCH）授权查询；DEF-02 批量 MOVE 目标预检与错误映射；DEF-03 批量 DOWNLOAD/GRANT 逐项鉴权、票据绑定与非持久化；DEF-04 Android 文件夹/模板/SEARCH 服务端入口；服务端全量 `verify`、聚焦测试、Android app/core-sync 单测与 Lint；V1→V41 冷启动迁移；独立实时 API/DB 探针；凭据/密钥、OpenAPI、diff 扫描。
- 本次未覆盖及原因：真实外部 Office（ONLYOFFICE/Collabora）高保真集成（非目标，`BLOCKED_EXTERNAL_OFFICE_INTEGRATION`）；新鲜 NVD/CVE 与许可证正式审计（需 NVD API Key，R-01）；APK/AAB 打包与真机 E2E（FIX01 明确非目标）；生产规模/TLS/备份恢复演练（R-03）；Android 运行时点击/TalkBack 实机走查（无新 APK，静态与单测核对）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 环境/只读基线 | `git rev-parse HEAD`；`git status --porcelain`；737 文件 `sha256sum -c` | HEAD 不变；产品文件未改 | HEAD `e023a3e`；737/737 OK；209 项历史修改不变；聚合哈希前后一致 | PASS | `baseline.sha256` 及复验输出 |
| 聚焦服务端测试 | 全量 verify 内含 `DocumentCollaborationFlowTest` | 通过 | 9/9，0/0/0（含 center 全视图、MOVE 目标、DOWNLOAD/GRANT 批次） | PASS | `full-verify.log` |
| 全量服务端 verify | `./mvnw.cmd -B verify`（JDK21，20:25 min） | 通过 | 164 项，0 failures/errors/skips；BUILD SUCCESS | PASS | `full-verify.log` |
| Android 门槛 | `:app:testDebugUnitTest :core-sync:test :app:lintDebug --rerun-tasks`（JDK21） | 通过 | app 254 + core-sync 11 项 0/0/0；40/40 tasks；Lint BUILD SUCCESSFUL（8:58） | PASS | `android-gates.log`；test-results XML 聚合 |
| OpenAPI 解析/契约 | 解析 `haochat-v1.yaml`；检查新增结构 | 96 paths；DOWNLOAD/GRANT 结构齐全 | 96 paths、35 schemas；`DocumentDownloadAccess` 仅 ticket/versionNo/expiresAt，无 storageUrl | PASS | 静态检查输出 |
| 迁移/冷启动 | 空库启动 `haochat_fix01_acc`，Flyway V1→V41 | 41 迁移成功、max version=41 | 41 个版本全部 success，max=41；无迁移改动 | PASS | `flyway_schema_history` 查询；`runtime-server.log` |
| DEF-01 六视图 | 独立实例 `GET /api/v1/documents?view=RECENT\|MINE\|FAVORITES\|TRASH`、GROUP/BS 带 scopeId | 200 + 权限裁剪 | 全部 200；GROUP 跨租户 404；无 scope 400；运行时日志 0 次 SQL 错误 | PASS | `probe-run.log`、`probe-results.json`、`runtime-server.log` |
| DEF-01 SEARCH/去重/隔离 | `?view=SEARCH&query=搜索关键字`；短查询；跨租户 | 200 / 400 / 不泄露 | 200（n=1）；query=1 字符 400；租户 B 搜索不含 A 文档；跨租户内容 404 | PASS | `probe-run.log` |
| DEF-01 未认证 | 无 token `GET /api/v1/documents` | 401 | 401 | PASS | `probe-run.log` |
| DEF-02 MOVE 错误映射 | 批量 MOVE：缺 target / 随机 UUID / 跨租户文件夹 / 无权文件夹 / 有效文件夹 | 400 / 404 / 404 / 403 / 200 | 400/404/404/403/200 全部符合；失败后源文档未变更（content 仍 200）；0 次 FK 违规日志 | PASS | `probe-run.log`、`runtime-server.log` |
| DEF-03 DOWNLOAD | 成员批量 DOWNLOAD（有权+无权）；票据消费 | success=[true,false]；票据有值无 URL；身份绑定 | 符合；票据仅 ticket/versionNo/expiresAt；同租户跨用户消费 403；跨租户消费 404；正确身份 200 | PASS | `probe-run.log`、`probe-results.json` |
| DEF-03 票据非持久化 | DB 查询 `document_batch_results` 与 `audit_events.metadata` | 票据/存储地址不落库 | 含票据样式记录 0；审计 metadata 仅 count/operation/successCount | PASS | DB 查询输出 |
| DEF-03 GRANT | 批量 GRANT：有效 / 跨租户主体 / 过期 / 缺参 / 未知操作 | 部分成功；稳定错误码 | 有效 200；跨租户主体 `DOCUMENT_GRANT_SUBJECT_NOT_FOUND` 失败项；过期 `DOCUMENT_GRANT_EXPIRY_INVALID`；缺参 400；未知操作 400 | PASS | `probe-run.log` |
| DEF-04 Android 服务端入口 | 文件夹列表/创建、模板列表/创建、权限 | 200/201/403 | 文件夹列表 200、模板列表 200；成员建模板 403、管理员 201；客户端 API/展示单测通过 | PASS | `probe-run.log`、`android-gates.log`、静态源码 |
| 凭据/diff 扫描 | 配置与 Java 凭据模式扫描；`git diff --check` | 无明文密钥；diff 干净 | 仅配置占位符；diff-check 退出 0 | PASS | 扫描输出 |
| 工具输入修正（非产品缺陷） | 首轮探针误用 bootstrap 200 预期、票据端点、限流属性名 | N/A | 修正预期与端点、关闭限流后以最终 50/50 日志为准 | 不适用 | `probe.mjs`、历次 `probe-run.log` |

## 企业级专项

- 权限反向测试：独立探针覆盖未认证 401、跨租户内容/中心 404、跨租户群组 scope 404、跨租户 MOVE 目标 404、跨租户授权主体失败项、同租户跨用户票据 403、成员建模板 403、成员下载无权文档失败项、批量 MOVE 无权目标 403、批量未知操作 400。DEF-01/DEF-02 原有反向缺口已闭合。
- 多租户隔离：两个隔离租户 A/B；跨租户文档不出现在任何中心视图或 SEARCH；跨租户内容读取 404；跨租户 MOVE 目标 404；GRANT 跨租户主体不写入任何授权行；票据跨租户消费 404。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：AC-03/05/06/07/08/09/13 由全量 verify 中的既有测试覆盖并通过；本次聚焦 DOWNLOAD 批量票据绑定与非持久化、SOFT_DELETE/TRASH 分离；外发/Office 仍默认 fail-closed（非目标，维持）。
- 消息幂等、重复、乱序、断网和离线补偿：本批未改动消息域；文档保存幂等键与版本冲突由全量 verify 覆盖通过。票据重放（短 TTL bearer 票据）实测仍可消费，AC 未要求一次性，记为观察项 OBS-01。
- 数据迁移与回滚：无新增迁移；空库 V1→V41 41 迁移成功。回滚为紧急回退应用代码、保留 V41 数据、重新暴露原四项缺陷，符合交接单“只允许紧急回退”。
- 日志、敏感数据与密钥：审计 metadata 不含票据、存储地址或正文；运行时日志 0 次 SQL/FK 错误、0 次密钥泄露迹象；仓库仅配置占位符。
- 依赖安全与许可证：本批未新增第三方依赖；`Invoke-DependencyAudit.ps1` 需 NVD API Key，本次无凭据，沿用外部阻塞 R-01。
- Agent 工具授权、人工审批、失败兜底和审计：本批不包含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| R-01 | 一般（外部阻塞） | 新鲜 NVD/CVE 与许可证审计不可用 | 无 NVD API Key，`Invoke-DependencyAudit.ps1` 无法完成 | 无法对本批依赖作正式安全结论 | 交接单风险段；工具脚本 | 具备 NVD 凭据环境重跑或由安全负责人出具离线审计 |
| R-02 | 一般（外部 BLOCKED，非目标） | 外部 Office 高保真集成未验证 | 无 ONLYOFFICE/Collabora 服务、TLS、回调密钥 | 不宣称高保真在线编辑可用；原生格式闭环不受影响 | 交接单 `BLOCKED_EXTERNAL_OFFICE_INTEGRATION` | 选定供应商并审计许可证/CVE/TLS 后单独验收 |
| R-03 | 一般（未覆盖） | 生产规模/TLS/备份恢复/真机 APK 未演练 | 本批明确不打包 APK、不部署、不接生产 | 无法对这些维度作发布结论 | 验收条件非目标段 | 发布候选阶段由变更/安全负责人安排专项演练 |
| OBS-01 | 一般（观察） | 下载票据在有效期内可重复消费 | 用正确身份在 5 分钟 TTL 内再次以同一 ticket 调 `GET /api/v1/files/{id}/content` | AC 仅要求“短时、身份/租户/文件/动作/版本绑定”，未要求一次性；不构成阻断 | `probe-run.log` 中 `OBS-DOWNLOAD-ticket-replay act=200` | 若产品要求一次性票据，另行提出需求并增加覆盖 |
| OBS-02 | 一般（观察） | 工作簿同步受限 | 需求目录只读，外部计划副本未同步 | 不影响本次判定（按 FIX01 条件直接核对且未降低原标准） | 交接单 `BLOCKED_EXTERNAL_PLAN_SYNC_PERMISSION` | 在可写环境同步双份计划 |

本次重验未发现新的可复现阻断/严重缺陷；原 DEF-01～DEF-04 均不复现。

## 发布建议

- 是否允许进入下一阶段：**是，仅限关闭 `HC-DOC-COLLAB-001` 原 FAIL 的 DEF-01～DEF-04 阻断**（本 PASS 不构成生产发布批准，R-01/R-02/R-03 仍待相应评审）。
- 必须修复项：无（本批无新阻断项）。
- 可接受风险及批准人：R-01 需安全负责人在生产候选评审确认；R-02 在选定 Office 供应商后单独验收；R-03 由变更/安全负责人安排发布前演练；OBS-01 按产品需要决定是否收窄票据有效期语义。
- 重验范围：原 FAIL 报告保留不变；本 PASS 报告为同需求新报告。若后续再修改文档中心/批量操作/Android 文档入口，须新建报告重验，不得覆盖本报告。
