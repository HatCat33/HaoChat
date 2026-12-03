# HC-M1-W01-B01-FIX01 独立验收报告（DEF-01 重验）

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：DEF-01 统一 HTTP 404/405 错误语义修复 / `HC-M1-W01-B01-FIX01`
- 被验收 Commit/hash：**无**。仓库仍无初始提交，`git rev-parse HEAD` 报 `unknown revision`，`git log` 报 `your current branch 'master' does not have any commits yet`；`git status --short` 显示 `.codebuddy/`、`.env.example`、`.gitignore`、`.mvn/`、`.workbuddy/`、`AGENTS.md`、`CODEBUDDY.md`、`README.md`、`compose.yaml`、`docs/`、`mvnw`、`mvnw.cmd`、`pom.xml`、`src/`、`tools/` 全部未跟踪。本报告只能绑定当时工作区文件状态，不可绑定不可变快照（沿用既有 DEF-02 风险）。
- 验收时间：2026-11-27 09:31–09:37（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收，依据 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows 11；OpenJDK 21.0.13.1（项目自带 `.tools/jdk21-extracted/jdk-21.0.13.1+2`，系统 PATH 默认 JDK 17.0.10，按命令设置 `JAVA_HOME`）；Maven Wrapper 3.9.11；Docker Desktop 26.1.4；Docker Compose v2.27.1-desktop.1；PostgreSQL 17.7-alpine；Redis 8.4.0-alpine；Python 3.13.14；应用使用 18080 端口（8080 已被 PID 8072 占用，未终止）。
- 环境动作披露：验收开始时 Docker Desktop 守护进程未运行（`docker version` 连接 npipe 失败）。验收方启动了**已安装**的 Docker Desktop 守护进程以执行 AC-01 迁移集成测试与 AC-06 主线探针；未安装任何新依赖、未改环境变量、未访问生产系统。

判定说明：本次为 `docs/acceptance/HC-M1-W01-B01-FIX01.md` 中 6 条验收条件的重验。AC-01～AC-06 全部通过，其中 AC-01（阻断）、AC-02（阻断）、AC-03（阻断）、AC-06（阻断）证据完整；失败路径 404/405 语义、请求 ID 回传、日志降噪、原 400 参数校验不回归、W02 身份/跨租户/角色/令牌主线均获得可复现证据。DEF-01 已修复，无本次新引入的功能、权限、安全、数据完整性或迁移问题。按结论规则判定为 **PASS**；据此**关闭 `HC-M1-W01-B01` 的 DEF-01**，并**解除 `HC-M1-W02-B01` 因该既有缺陷产生的阻断**（W02 自身 10 条 AC 在其原报告中已判定全部通过）。DEF-02（无 Git 基线）与 R-01（需求工作簿未提供）为既有遗留风险，不属于本次修复范围，不构成本次阻断。

## 资料与范围

- 需求文件：`HaoChat企业级需求规格说明书_最新版.xlsx` 仍未在项目目录及本次可访问目录中发现。依据用户本次指令（事实来源优先级 1）、已批准的 `docs/acceptance/HC-M1-W01-B01-FIX01.md`（优先级 3）及两份历史 FAIL 报告，本次范围与业务规则可确定，无需推测；工作簿交叉核对列为未覆盖。
- 验收条件：`docs/acceptance/HC-M1-W01-B01-FIX01.md`（AC-01～AC-06）
- 开发交接单：`docs/handoffs/HC-M1-W01-B01-FIX01-2026-11-26-development.md`（交接时间 2026-11-26 13:38）
- 原失败依据：`docs/reports/HC-M1-W01-B01-ACCEPTANCE-2026-11-26.md`（DEF-01）、`docs/reports/HC-M1-W02-B01-ACCEPTANCE-2026-11-26.md`（DEF-01 既有阻断）
- 其他依据：`docs/PROJECT_PLAN_M1.md`、`docs/architecture/ADR-0001-JAVA_BACKEND.md`、`CODEBUDDY.md`、`pom.xml`、`compose.yaml`、`application.yml`、`V1__initialize_platform_schema.sql`、`V2__tenant_identity_security.sql`
- 本次覆盖：AC-01 全量 `verify`（9 项测试）；AC-02/03 真实 HTTP 404/405 与请求 ID 双向回传；AC-04 应用日志异常堆栈扫描；AC-05 空消息 400、稳定错误码、请求 ID 清洗；AC-06 W02 身份主线（租户初始化、建成员、登录、令牌轮换、退出、停用失效、限流、角色拒绝、跨租户隔离）；原 DEF-01 探针端点 `/actuator/env`、`/actuator/configprops`；数据库迁移 v1/v2；日志/仓库密钥扫描；工作区只读核验。
- 本次未覆盖及原因：
  - 需求规格工作簿交叉核对：文件未提供（R-01，既有）。
  - 依赖 CVE 与许可证在线扫描：仓库未配置扫描入口，角色边界禁止安装新工具；交接单已声明为既有工程治理待办。
  - 迁移回滚演练：本批无数据库变更；仅首次建库/增量建表，仓库无回滚脚本、无生产/共享数据，未演练。
  - 15 分钟锁定真实到期等待：已核验 DB `locked_until > CURRENT_TIMESTAMP = true` 并断言第 6 次 429，未等待真实 15 分钟（承接 W02 未覆盖项）。
  - Web 用户端、管理端、CI、生产部署、组织树、消息、文件、Agent、审批考勤、音视频：交接单与验收条件明确排除本批。
  - 不可变 commit 绑定：仓库无初始提交（DEF-02，既有）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 | `$env:JAVA_HOME='F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2'; .\mvnw.cmd verify` | JDK 21 下 9 项测试全通过，0 失败/错误/跳过 | `BUILD SUCCESS`；`Tests run: 9, Failures: 0, Errors: 0, Skipped: 0`（架构 1、身份 3、迁移 1、请求 ID 4）；enforcer Java/Maven 规则通过；检测到 `Java version 21.0.13.1`；Testcontainers 连接 Docker 26.1.4 并在 PostgreSQL 17.7 上真实执行 v1/v2 迁移，未跳过 | PASS | `target/fix01-acceptance-verify.log`；`target/surefire-reports/TEST-*.xml` |
| AC-02 | 启动 jar 后 `curl -i -H 'X-Request-Id: fix01-acc-notfound' http://127.0.0.1:18080/definitely-not-found` | 404；`code=RESOURCE_NOT_FOUND`；响应头与正文回传同一请求 ID | `HTTP/1.1 404`；`X-Request-Id: fix01-acc-notfound`；正文 `{"code":"RESOURCE_NOT_FOUND","message":"请求的资源不存在","requestId":"fix01-acc-notfound",...}` | PASS | `target/fix01-acceptance-live.log` |
| AC-03 | `curl -i -X GET -H 'X-Request-Id: fix01-acc-method' http://127.0.0.1:18080/api/v1/system/echo` | 405；`code=METHOD_NOT_ALLOWED`；请求 ID 双向回传 | `HTTP/1.1 405`；`X-Request-Id: fix01-acc-method`；正文 `{"code":"METHOD_NOT_ALLOWED","message":"请求方法不受支持","requestId":"fix01-acc-method",...}` | PASS | `target/fix01-acceptance-live.log` |
| AC-04 | 全部探针完成后扫描应用日志 `Unhandled request failure`、`NoResourceFoundException`、`HttpRequestMethodNotSupportedException`、`level=ERROR` | 均不出现 | 四项计数全部为 0；404/405 进入专门处理器，不再由通用 `Exception` 处理器记录 ERROR 堆栈 | PASS | `target/fix01-acceptance-app.log`；本次扫描命令输出 |
| AC-05 | `curl -i -X POST -H 'Content-Type: application/json' -H 'X-Request-Id: fix01-acc-validation' -d '{"message":""}' .../api/v1/system/echo`；另以单元测试 `replacesUnsafeRequestId` 验证非法 ID 清洗 | 400、`REQUEST_VALIDATION_FAILED`、字段错误、请求 ID 回传；非法 ID 被清洗 | 空消息返回 400、`code=REQUEST_VALIDATION_FAILED`、`violations=[{"field":"message","message":"消息不能为空"}]`、请求 ID 一致；带 CRLF 的非法头在 HTTP 层被容器拒绝（400、未回显该头），单元测试 `replacesUnsafeRequestId` 在 `verify` 中通过 | PASS | `target/fix01-acceptance-live.log`；`target/surefire-reports/TEST-com.haochat.shared.api.RequestIdFilterTest.xml` |
| AC-06 | `python target/w02_acceptance_probe.py`（针对当前 18080 实例） | 登录、令牌轮换、停用失效、角色拒绝、跨租户隔离保持通过 | 探针 45 行全部符合预期：两租户同名 `admin` 的 `/me` tenantId 不同；跨租户停用 404；5 次错密码后正确密码 429；刷新 `rotated=True`、旧 refresh 401、退出后 access 401；停用成员旧 access/refresh 均 401、会话 `total=1,revoked=1`；普通成员建人/停用均 403 `ACCESS_DENIED`；无令牌/无效令牌 401；`FAILURE_PATH_UNKNOWN_ROUTE` 由 500 变为 404 `RESOURCE_NOT_FOUND` | PASS | `target/fix01-acceptance-identity-probe.log`；`target/w02-acceptance-summary.json`（本次重跑覆盖，非历史报告）；DB 查询输出 |
| 原 DEF-01 探针复核 | `curl -i .../actuator/env`、`.../actuator/configprops` | 404 `RESOURCE_NOT_FOUND`，不泄露配置值 | 均 `HTTP/1.1 404`、`code=RESOURCE_NOT_FOUND`，正文无配置内容；日志仍无 ERROR | PASS | 本次命令输出；`target/fix01-acceptance-app.log` |
| 迁移核验 | `docker compose exec -T postgres psql ... SELECT version, success FROM flyway_schema_history` | v1、v2 成功 | `1|t`、`2|t`；应用启动日志 `Successfully validated 2 migrations`、`Schema "public" is up to date` | PASS | 本次命令输出；`target/fix01-acceptance-app.log` |
| 容器绑定 | `docker inspect --format ... haochat-postgres-1 haochat-redis-1` | 两容器 healthy 且仅绑定本机 | `127.0.0.1:5432`、`127.0.0.1:6379`，均 `healthy` | PASS | 本次命令输出 |
| 日志/密钥扫描 | 应用日志令牌指纹比对 + 仓库模式扫描 | 不记录密码/令牌/私钥 | `AC10_LOG_SECRET_HITS: count=0`；仓库 `PRIVATE KEY`/`AKIA`/`ghp_` 模式扫描无命中 | PASS | `target/fix01-acceptance-identity-probe.log`；本次 Grep 输出 |
| 工作区只读核验 | `git status --short` 前后对比 | 验收方不改产品代码/测试/需求/架构/交接单 | 前后均为同一批 `??` 未跟踪项；验收方仅在 `target/` 生成构建/证据产物并新建本报告；未改任何受保护文件 | PASS | 本次命令输出 |

## 企业级专项

- 权限反向测试：AC-06 探针中普通成员创建成员/停用用户均返回 403 `ACCESS_DENIED`；无令牌/无效令牌访问 `/me` 返回 401；跨租户停用被拒 404；同租户重复账号 409。服务端授权生效，不依赖前端隐藏。本修复不新增授权点，原身份权限回归无退化。
- 多租户隔离：两租户同名 `admin` 的令牌与 `/me` 严格归属各自 tenantId；用户唯一约束 `(tenant_id, username)`；管理操作带当前租户条件。通过。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批无文件能力；不适用。
- 消息幂等、重复、乱序、断网和离线补偿：本批无消息能力；不适用。AC-06 的令牌/会话失效与异常路径均按预期。
- 数据迁移与回滚：本批无数据库变更；`verify` 中全新 Testcontainers PostgreSQL 依次应用 v1、v2，本地开发库 v1/v2 `success=t`；回滚为恢复异常处理器与测试改动，无数据库回滚。回滚脚本缺失列为既有未覆盖项。
- 日志、敏感数据与密钥：404/405 不再进入通用 ERROR 处理器，探针全程 `level=ERROR` 计数为 0；本次令牌/明文密码在应用日志命中 0；仓库无私钥/令牌；错误响应体不含堆栈或配置。
- 依赖安全与许可证：Spring Boot 4.2.0、Maven 3.9.11、ArchUnit 1.4.1、Testcontainers 2.0.3、PostgreSQL 17.7、Redis 8.4.0、JDK 21.0.13.1；未做在线 CVE/许可证比对（既有待办）。
- Agent 工具授权、人工审批、失败兜底和审计：本批不含 Agent，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-01（已关闭） | 严重 | 通用异常处理器把 404/405 映射为 500 | 复验：启动应用后 `curl -i http://127.0.0.1:18080/definitely-not-found` 与 `curl -i -X GET .../api/v1/system/echo` | 本次复现：分别返回 404 `RESOURCE_NOT_FOUND`、405 `METHOD_NOT_ALLOWED`，请求 ID 回传，日志无 ERROR 堆栈。修复确认 | `target/fix01-acceptance-live.log`；`target/fix01-acceptance-app.log`；`target/surefire-reports/TEST-com.haochat.shared.api.RequestIdFilterTest.xml` | 关闭 `HC-M1-W01-B01` 的 DEF-01，解除 `HC-M1-W02-B01` 的既有缺陷阻断 |
| DEF-02（既有） | 一般 | 无初始提交，无法绑定不可变代码快照 | `git rev-parse HEAD` 报 `unknown revision`；`git status --short` 全部 `??` | 本报告绑定工作区状态、无法区分后续改动边界；不影响本次 HTTP 语义结论 | 本次命令输出；交接单同样声明 | 由用户授权后建立 Git 基线提交，后续报告引用具体 commit |
| R-01（既有） | 资料限制 | 需求规格工作簿未提供 | 在项目与可访问目录查找 `HaoChat企业级需求规格说明书_最新版.xlsx`，未找到 | 无法与工作簿逐条交叉核对；本次按已批准验收条件执行 | 本次查找记录 | 后续验收提供可读路径 |
| R-02（未验证风险） | 未验证风险 | 15 分钟锁定未真实到期等待；依赖 CVE/许可证未扫描；回滚未演练 | DB `locked_until > CURRENT_TIMESTAMP = true`；仓库无扫描入口与回滚脚本 | 自动解锁、依赖漏洞面与回滚能力未获运行证据 | `target/fix01-acceptance-identity-probe.log`；交接单 | 后续批次补到期自动解锁、在线依赖扫描与回滚演练 |

本次新引入的问题：无。既有问题：DEF-02、R-01。未验证风险：R-02。

工作区状态：`git status --short` 验收前后一致，全部文件仍未跟踪；验收方未修改产品代码、测试、需求、架构、迁移或交接单，仅在 `target/` 生成构建与证据产物并新建本报告。验收方在本地开发库创建了带 `accreviewa1530`/`accreviewb1530` 前缀的临时租户数据（未删除，与 W02 报告同类处理）；验收用应用进程已停止，Docker 依赖容器保持运行。

## 发布建议

- 是否允许进入下一阶段：是（本次重验 PASS，DEF-01 已修复并关闭；W02 自身 10 条验收条件原报告已判定全部通过，其既有缺陷阻断可解除）。
- 必须修复项：无（DEF-01 已关闭）。建议后续处理既有 DEF-02（建立 Git 基线）与 R-01（提供需求工作簿）。
- 可接受风险及批准人：无 Git 基线、需求工作簿缺失、8080 被未知进程占用、JDK 21 位于项目 `.tools/`、依赖 CVE/许可证未扫描、回滚脚本缺失、15 分钟锁定未真实到期等待；以上均为既有/环境限制，需用户确认。
- 重验范围：如后续建立新 commit，须在新 commit 上复跑 AC-01 全量 `verify` 与 AC-02/03 的 404/405 探针，并新建报告，不覆盖本报告及 W01/W02 历史报告。

## 复现环境命令汇总

```bash
# 环境（Bash/Git Bash）
cd /f/HaoChat
"/c/Program Files/Docker/Docker/Docker Desktop.exe"   # 守护进程未运行时启动（已安装）
docker compose config --quiet && docker compose up -d
docker inspect --format '{{.Name}} {{range .NetworkSettings.Ports}}{{range .}}{{.HostIp}}:{{.HostPort}} {{end}}{{end}}' haochat-postgres-1 haochat-redis-1

# AC-01（PowerShell）
$env:JAVA_HOME='F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2'
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
.\mvnw.cmd verify 2>&1 | Tee-Object -FilePath 'target\fix01-acceptance-verify.log'

# 启动应用（Bash）
"/f/HaoChat/.tools/jdk21-extracted/jdk-21.0.13.1+2/bin/java" -jar target/haochat-server-0.1.0-SNAPSHOT.jar --server.port=18080 > target/fix01-acceptance-app.log 2>&1

# AC-02/03/05 及原 DEF-01 探针
curl -s -i -H 'X-Request-Id: fix01-acc-notfound' http://127.0.0.1:18080/definitely-not-found
curl -s -i -X GET -H 'X-Request-Id: fix01-acc-method' http://127.0.0.1:18080/api/v1/system/echo
curl -s -i -X POST -H 'Content-Type: application/json' -H 'X-Request-Id: fix01-acc-validation' -d '{"message":""}' http://127.0.0.1:18080/api/v1/system/echo
curl -s -i -H 'X-Request-Id: fix01-acc-actuator' http://127.0.0.1:18080/actuator/env
curl -s -i -H 'X-Request-Id: fix01-acc-actuator' http://127.0.0.1:18080/actuator/configprops

# AC-04 日志扫描
grep -cE 'Unhandled request failure|NoResourceFoundException|HttpRequestMethodNotSupportedException|level=ERROR' target/fix01-acceptance-app.log

# AC-06 W02 身份主线回归
python target/w02_acceptance_probe.py

# 迁移核验
docker compose exec -T postgres psql -U haochat -d haochat -c 'SELECT version, success FROM flyway_schema_history ORDER BY installed_rank;'
```
