# HC-M1-W01-B01 独立验收报告

## 结论摘要

- 最终结论：**FAIL**
- 需求名称与版本：第 1 周周三批次——工程与运行底座 / `HC-M1-W01-B01`
- 被验收 Commit/hash：**无**。仓库尚无初始提交，`git rev-parse HEAD` 报 `unknown revision`；工作区全部文件为未跟踪状态（见下）。
- 验收时间：2026-11-26 05:01–05:10（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收，依据 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows 11；OpenJDK 21.0.13.1（项目自带 `.tools/jdk21-extracted/jdk-21.0.13.1+2`，系统 PATH 默认 JDK 17，验收时按命令设置 `JAVA_HOME`）；Maven Wrapper 3.9.11；Docker Desktop 26.1.4；Docker Compose v2.27.1-desktop.1；PostgreSQL 17.7-alpine；Redis 8.4.0-alpine；应用使用 18080 端口（8080 已被 PID 16648 占用，未终止该进程）。

判定说明：9 条既定验收条件 AC-01～AC-09 全部通过；但在 CODEBUDDY.md 要求的失败路径检查中发现可复现的功能缺陷 DEF-01（未匹配路径/不支持的方法返回 HTTP 500 而非 404/405）。按“存在可复现的功能问题即 FAIL、不得降级为提醒”的结论规则，本次判定为 **FAIL**。

## 资料与范围

- 需求文件：`HaoChat企业级需求规格说明书_最新版.xlsx` 未在项目目录及本次可访问目录中发现。依据用户本次指令（事实来源优先级 1）和已批准的 `docs/acceptance/HC-M1-W01-B01.md`，本批范围与业务规则均可确定，无需推测；该工作簿未能交叉核对，列为未覆盖项。
- 验收条件：`docs/acceptance/HC-M1-W01-B01.md`（AC-01～AC-09）
- 开发交接单：`docs/handoffs/HC-M1-W01-B01-2026-11-26-development.md`
- 其他依据：`docs/PROJECT_PLAN_M1.md`（需求 ID 与批次范围）、`docs/architecture/ADR-0001-JAVA_BACKEND.md`（已接受）、`CODEBUDDY.md`、`pom.xml`、`compose.yaml`
- 本次覆盖：AC-01～AC-09；正常路径（echo 成功）、边界条件（100/101 字符、请求 ID 合法/非法/超长）、失败路径（空消息、格式错误、未匹配路径、不支持的方法）、真实容器数据库迁移、容器本机绑定、敏感内容静态扫描、管理端点暴露面、结构化日志与请求 ID 回传。
- 本次未覆盖及原因：
  - Web 用户端、管理端、CI、生产部署、登录/租户/组织/业务权限/消息/文件/Agent/审批考勤/音视频：交接单与验收条件明确排除本批。
  - 需求规格工作簿交叉核对：文件未提供。
  - 依赖漏洞与许可证自动扫描：仓库未配置扫描入口，未安装新工具（角色边界禁止改变环境）；仅记录版本。
  - 迁移回滚演练：仅首次建库，交接单回滚方案为人工删除本地表，仓库未提供可重复执行的回滚脚本，无生产/共享数据，未演练。
  - 长时间稳定性、并发压测、断网重连与离线补偿：本批无消息能力，不适用。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 | `$env:JAVA_HOME='F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2'; .\mvnw.cmd verify` | JDK 21 下编译成功、自动化测试通过 | `BUILD SUCCESS`；`Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`；enforcer 的 Java/Maven 规则均通过；检测到 `Java version 21.0.13.1` | PASS | `target/acceptance-reviewer-verify.log`；`target/surefire-reports/TEST-*.xml` |
| AC-02 | `docker compose config --quiet` | 配置合法 | 退出码 0，输出 `COMPOSE_CONFIG_OK` | PASS | 本次命令输出；`compose.yaml` |
| AC-03 | `docker compose ps -a`；`docker inspect --format ... haochat-postgres-1 haochat-redis-1` | 两容器健康、仅绑定本机 | 两容器 `Up (healthy)`；绑定 `127.0.0.1:5432`、`127.0.0.1:6379` | PASS | `target/acceptance-reviewer-infra.log`；`docker ps` 输出 |
| AC-04 | `verify` 中的 `DatabaseMigrationTest`（Testcontainers PostgreSQL 17.7）+ 启动应用 + 数据库查询 | Flyway 自动建表 | 全新容器日志：`Successfully applied 1 migration ... now at version v1`；应用日志：`Successfully validated 1 migration`、`Schema "public" is up to date`；`platform_schema_version` 含 `haochat-server`，`flyway_schema_history` v1 `success=t` | PASS | `target/acceptance-reviewer-verify.log`；`target/acceptance-reviewer-app.log`；`target/acceptance-reviewer-infra.log` |
| AC-05 | `curl -i http://127.0.0.1:18080/actuator/health` | 依赖正常返回 UP、无敏感详情 | HTTP 200，`{"groups":["liveness","readiness"],"status":"UP"}`，无组件明细；`/actuator/info` 返回 `{}` | PASS | `target/acceptance-reviewer-live.log`；`target/acceptance-reviewer-infra.log` |
| AC-06 | `curl -X POST .../api/v1/system/echo -d '{"message":""}'` | HTTP 400、稳定错误码、字段错误 | HTTP 400；`code=REQUEST_VALIDATION_FAILED`；`violations=[{"field":"message","message":"消息不能为空"}]` | PASS | `target/acceptance-reviewer-live.log` |
| AC-07 | 同上并带 `X-Request-Id: acceptance-review-004` | 响应头与正文回传相同请求 ID | 响应头与正文 `requestId` 均为 `acceptance-review-004`；缺失/非法/超长 ID 均回传自动生成的 UUID | PASS | `target/acceptance-reviewer-live.log`；`RequestIdFilterTest` |
| AC-08 | 对仓库（排除 `target/`）执行令牌/私钥/密钥/密码模式扫描 | 无账号令牌、私钥、生产或客户数据 | 仅命中 `.env.example`、`compose.yaml`、`application.yml` 中明确标注的本地开发密码，以及 `mvnw*` 的 Maven Wrapper 变量；未发现真实密钥或客户数据 | PASS | Grep 扫描输出；`.env.example`；`compose.yaml`；`application.yml`；`.gitignore` |
| AC-09 | `verify` 中 `ModuleBoundariesTest` | API 不依赖其他模块 internal 实现 | ArchUnit 规则 `noClasses ... api.. -> internal..` 通过，1 项测试 0 失败 | PASS | `target/surefire-reports/TEST-com.haochat.architecture.ModuleBoundariesTest.xml`；`target/acceptance-reviewer-verify.log` |
| 边界 E-01 | 100 字符与 101 字符 `message` | 边界正确 | 100 字符 HTTP 200；101 字符 HTTP 400 且 violation 为“消息不能超过 100 个字符” | PASS | `target/acceptance-reviewer-live.log` |
| 失败路径 E-02 | `GET /actuator/env`、`GET /actuator/configprops`、`GET /definitely-not-found`、`GET /api/v1/system/echo` | 未暴露端点/未知路径 404，方法不支持 405，且不泄露详情 | 均返回 **HTTP 500**、`code=INTERNAL_ERROR`；应用日志以 ERROR 记录完整堆栈，根因 `NoResourceFoundException` / 方法不支持异常被通用 `@ExceptionHandler(Exception.class)` 捕获 | **FAIL** | `target/acceptance-reviewer-infra.log`；`target/acceptance-reviewer-app.log`；`target/acceptance-reviewer-live.log` |

## 企业级专项

- 权限反向测试：本批无业务授权点；以未认证请求访问基础设施端点作为反向检查。`/actuator/health`、`/actuator/info` 按设计公开且无敏感字段；`/actuator/env`、`/actuator/configprops` 未暴露，响应中未返回任何配置值，但状态码错误为 500（见 DEF-01）。登录、越权、跨租户、角色降级与资源归属测试本批不适用。
- 多租户隔离：本批未实现租户，无租户数据或跨租户接口；不适用。后续批次必须补跨租户反向测试。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未实现任何文件能力；不适用。
- 消息幂等、重复、乱序、断网和离线补偿：本批无消息能力；不适用。
- 数据迁移与回滚：V1 在全新 PostgreSQL 容器真实执行并通过断言；现有本地库版本为 v1，应用启动校验通过。回滚仅有交接单中的人工删表说明，仓库无回滚脚本、未做恢复演练；本地开发环境无业务数据，列为未覆盖风险。
- 日志、敏感数据与密钥：控制台日志格式为结构化键=值并带 `requestId`；错误响应体仅含稳定码、消息、请求 ID、时间戳和字段错误，不含堆栈/配置；堆栈仅写入本地日志。静态扫描未发现真实令牌或私钥。
- 依赖安全与许可证：锁定 Spring Boot 4.2.0、Maven 3.9.11、ArchUnit 1.4.1、Testcontainers 2.0.3、PostgreSQL 17.7、Redis 8.4.0；未配置 CVE/许可证自动扫描，未执行在线漏洞库比对。
- Agent 工具授权、人工审批、失败兜底和审计（如适用）：本批不含 Agent，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-01 | 严重 | 通用异常处理器把 404/405 类失败映射为 500 | 1. 以 JDK 21 启动应用；2. 执行 `curl -i http://127.0.0.1:18080/definitely-not-found`（或 `curl -i -X GET http://127.0.0.1:18080/api/v1/system/echo`、`curl -i http://127.0.0.1:18080/actuator/env`）；3. 观察 HTTP 状态与正文 | 正常“资源不存在/方法不支持”被上报为服务端错误，误导客户端与监控告警；ERROR 级堆栈刷屏；属于统一错误结构的失败路径语义错误。HTTP 响应体未泄露堆栈或配置 | `target/acceptance-reviewer-infra.log`；`target/acceptance-reviewer-app.log`（`NoResourceFoundException` 堆栈）；`target/acceptance-reviewer-live.log` | 为 `NoResourceFoundException`/`NoHandlerFoundException`/`HttpRequestMethodNotSupportedException` 增加专门处理器，分别返回 404/405 与稳定错误码；通用 `Exception` 处理器保持最后兜底；补对应自动化测试 |
| DEF-02 | 一般 | 无初始提交，验收无法绑定不可变代码快照 | 在 `F:\HaoChat` 执行 `git rev-parse HEAD` 报 `unknown revision`；`git status --short` 显示全部文件 `??` | 本报告只能绑定工作区文件，无法证明后续改动边界；历史证据可追溯性不足 | 本次命令输出；交接单“Commit/hash：仓库尚无初始提交” | 用户/开发方在修复 DEF-01 后建立基线提交，重验报告引用具体 commit |
| 阻塞 R-01 | 资料限制 | 需求规格工作簿未提供 | 在项目与可访问目录中查找 `HaoChat企业级需求规格说明书_最新版.xlsx`，未找到 | 无法与工作簿逐条交叉核对；本批按已批准验收条件执行，未推测业务规则 | 本次查找记录；`docs/acceptance/HC-M1-W01-B01.md` | 后续验收将工作簿放入项目或提供可读路径 |

工作区状态：`git status --short` 列出 `.codebuddy/`、`.env.example`、`.gitignore`、`.mvn/`、`AGENTS.md`、`CODEBUDDY.md`、`README.md`、`compose.yaml`、`docs/`、`mvnw`、`mvnw.cmd`、`pom.xml`、`src/`、`tools/` 全部未跟踪；验收过程未修改产品代码、测试、需求、架构或交接单，仅在 `target/` 下产生构建/日志产物并新建本报告。`target/` 与 `.tools/` 已被 `.gitignore` 忽略。

## 发布建议

- 是否允许进入下一阶段：否（本次 FAIL；按项目计划第八节，下一批次应优先修复 DEF-01，不叠加高风险新功能）。
- 必须修复项：DEF-01（失败路径错误映射）；建议同时处理 DEF-02（建立 Git 基线）与 R-01（提供需求规格工作簿）。
- 可接受风险及批准人：8080 被未知进程占用、JDK 21 位于项目 `.tools/` 而未加入 PATH，本次以显式 `JAVA_HOME` 和 18080 端口完成验收；回滚脚本缺失因本批无业务数据暂列可接受风险。以上需用户确认。
- 重验范围：DEF-01 的 404/405 用例与自动化回归；AC-06/AC-07 错误响应回归；AC-01 全量 `verify` 回归；如建立新提交，需在新 commit 上重验并新建重验报告，不覆盖本报告。

## 复现环境命令汇总

```bash
# 环境
java -version                       # 系统默认 17；JDK 21 位于 .tools/jdk21-extracted/jdk-21.0.13.1+2
docker compose version

# AC-01 / AC-09（PowerShell）
$env:JAVA_HOME='F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2'; .\mvnw.cmd verify

# AC-02 / AC-03
docker compose config --quiet
docker compose ps -a
docker inspect --format '{{.Name}} {{range .NetworkSettings.Ports}}{{range .}}{{.HostIp}}:{{.HostPort}} {{end}}{{end}}' haochat-postgres-1 haochat-redis-1

# AC-05 / AC-06 / AC-07 / 失败路径 E-02
"<jdk21>/bin/java" -jar target/haochat-server-0.1.0-SNAPSHOT.jar --server.port=18080
curl -i http://127.0.0.1:18080/actuator/health
curl -i -X POST http://127.0.0.1:18080/api/v1/system/echo -H 'Content-Type: application/json' -H 'X-Request-Id: acceptance-review-004' -d '{"message":""}'
curl -i http://127.0.0.1:18080/definitely-not-found
curl -i -X GET http://127.0.0.1:18080/api/v1/system/echo

# AC-04 数据库核验
docker compose exec -T postgres psql -U haochat -d haochat -c 'SELECT component FROM platform_schema_version;'
docker compose exec -T postgres psql -U haochat -d haochat -c 'SELECT version, success FROM flyway_schema_history;'
```
