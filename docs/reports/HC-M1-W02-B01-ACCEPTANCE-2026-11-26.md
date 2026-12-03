# HC-M1-W02-B01 独立验收报告

## 结论摘要

- 最终结论：**FAIL**
- 需求名称与版本：第 2 周第一批——企业租户与账号安全主线 / `HC-M1-W02-B01`
- 被验收 Commit/hash：**无**。仓库仍无初始提交，`git rev-parse HEAD` 报 `unknown revision`；全部文件未跟踪。
- 验收时间：2026-11-26 12:36–12:49（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收，依据 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows 11；OpenJDK 21.0.13.1（项目自带 `.tools/jdk21-extracted/jdk-21.0.13.1+2`，系统 PATH 默认 JDK 17，按命令设置 `JAVA_HOME`）；Maven Wrapper 3.9.11；Docker Desktop 26.1.4；Compose v2.27.1；PostgreSQL 17.7-alpine；Redis 8.4.0-alpine；应用使用 18080 端口（8080 仍被 PID 16648 占用，未终止）。

判定说明：**W02 自身 10 条验收条件 AC-01～AC-10 全部通过**，未发现本批新引入的功能、权限或数据问题。但在失败路径复核中，`HC-M1-W01-B01` 的 DEF-01（未匹配路径/不支持方法被通用异常处理器映射为 HTTP 500）仍可复现，且 W02 改动了同一个 `GlobalExceptionHandler`。按 `CODEBUDDY.md`“存在可复现的功能问题即 FAIL，不得降级为提醒”以及项目计划“FAIL 后下一批优先修复”的规则，本次判定为 **FAIL**。若用户仅按批次范围评价，W02 交付本身可视为全部通过；本报告不撤销 W01 的 FAIL。

## 资料与范围

- 需求文件：`HaoChat企业级需求规格说明书_最新版.xlsx` 仍未在项目及可访问目录提供。依据用户本次指令（优先级 1）和已批准的 `docs/acceptance/HC-M1-W02-B01.md`（优先级 3）执行，业务规则无需推测；工作簿交叉核对列为未覆盖。
- 验收条件：`docs/acceptance/HC-M1-W02-B01.md`（AC-01～AC-10）
- 开发交接单：`docs/handoffs/HC-M1-W02-B01-2026-11-26-development.md`
- 其他依据：`docs/PROJECT_PLAN_M1.md`、`docs/architecture/ADR-0001-JAVA_BACKEND.md`、`CODEBUDDY.md`、`pom.xml`、`compose.yaml`、`V2__tenant_identity_security.sql`
- 本次覆盖：AC-01～AC-10；正常路径（租户初始化、登录、建成员、刷新、退出、查询当前用户）；失败路径（无令牌、无效令牌、越权、跨租户、重复账号、错误密码限流、旧刷新令牌重用、停用后旧令牌）；边界（相同用户名跨租户、5 次失败阈值、锁定剩余时间）；数据库落库核验（BCrypt 哈希、邀请/审计、会话撤销、迁移版本）；日志与仓库密钥扫描。
- 本次未覆盖及原因：
  - 组织树、部门、角色管理后台、消息、文件、Agent、审批考勤、音视频、生产部署：交接单与验收条件明确排除本批。
  - 15 分钟锁定的实际到期：已核验 `locked_until - CURRENT_TIMESTAMP ≈ 00:14:18` 且单元测试断言 429，未等待真实 15 分钟。
  - 邀请链接真实投递：交接单明确为内部管理员创建流程，邮件/链接邀请后续批次实现。
  - 需求规格工作簿交叉核对：文件未提供。
  - 依赖 CVE 与许可证自动扫描：仓库未配置扫描入口，未安装新工具（角色边界禁止改变环境）。
  - 回滚演练：V2 仅新增表/索引，交接单要求共享环境走后续正式回滚迁移；仓库无回滚脚本，未演练。
  - 多实例高并发下限流迁移到 Redis/集中策略：交接单列为已知风险，本批为单体内测，未验证。

## 执行记录

| 用例/检查       | 命令或步骤                                                                                   | 预期                           | 实际                                                                                                                    | 结果           | 证据                                                                                   |
| ----------- | --------------------------------------------------------------------------------------- | ---------------------------- | --------------------------------------------------------------------------------------------------------------------- | ------------ | ------------------------------------------------------------------------------------ |
| AC-01       | `$env:JAVA_HOME='F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2'; .\mvnw.cmd verify` | JDK 21 下编译成功、全部测试通过          | `BUILD SUCCESS`；`Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`（身份 3、迁移 1、请求 ID 2、架构 1）；enforcer Java/Maven 规则通过   | PASS         | `target/w02-verify.log`；`target/surefire-reports/TEST-*.xml`                         |
| AC-02       | `docker compose ps -a`；启动 jar；`curl /actuator/health`；查询 `flyway_schema_history`        | v1/v2 迁移且服务健康                | 容器 healthy 且绑定 127.0.0.1；应用日志 `Successfully validated 2 migrations`、本地库 v1/v2 `success=t`；健康检查 HTTP 200 `status=UP`   | PASS         | `target/w02-app-review.log`；`target/w02-probe.log`；`docker compose ps`               |
| AC-03       | `POST /api/v1/identity/bootstrap` 创建租户 A 与管理员                                           | 创建租户/管理员，密码仅 BCrypt 保存       | HTTP 201，返回 tenantId/userId；DB `password_hash` 前缀 `$2a$12$`、长度 60；审计含 `TENANT_BOOTSTRAPPED`                           | PASS         | `target/w02-probe.log`；`target/w02-acceptance-summary.json`                          |
| AC-04       | 管理员 A `POST /api/v1/identity/users` 创建成员                                                | 只写当前租户，生成邀请/审计               | HTTP 201，返回 tenantId 与 A 相同、role=MEMBER；DB 邀请记录 `accepted=t`，审计 `USER_CREATED`；同租户重复账号 HTTP 409                       | PASS         | `target/w02-probe.log`；DB 查询输出                                                       |
| AC-05       | 两个租户用相同用户名 `admin` 登录并调用 `/me`；A 管理员尝试停用 B 管理员                                          | 令牌与 `/me` 严格归属各自租户，跨租户管理操作失败 | 两次 `/me` 均 HTTP 200、username 同为 `admin`、tenantId 不同；A 停用 B 管理员返回 HTTP 404 `RESOURCE_NOT_FOUND`；B 可再创建同名 `member`      | PASS         | `target/w02-probe.log`（`AC05_*`）                                                     |
| AC-06       | 对 `lockuser` 连续 5 次错误密码，第 6 次用正确密码                                                      | 5 次后 HTTP 429，15 分钟内拒绝       | 前 5 次 401，第 6 次（正确密码）429；DB `failed_count=5`、`locked=true`、`remaining≈00:14:18`；审计 `LOGIN_FAILED`×5、`LOGIN_BLOCKED`×1 | PASS         | `target/w02-probe.log`；DB 查询输出；`IdentityFlowTest`                                    |
| AC-07       | 登录 → 刷新 → 旧刷新令牌重用 → 退出 → 旧访问令牌调用 `/me`                                                  | 刷新轮换，退出后访问令牌 401             | 刷新 HTTP 200 且新 refresh 不同；旧 refresh 重用 401；退出 204；退出所用访问令牌 `/me` 返回 401；审计 `TOKEN_REFRESHED`、`LOGOUT`                 | PASS         | `target/w02-probe.log`（`AC07_*`）                                                     |
| AC-08       | 管理员停用成员后，用该成员旧访问令牌与旧刷新令牌访问                                                              | 立即 401，所有会话撤销                | 停用 204；旧 access `/me` 401；旧 refresh 401；DB 该用户会话 `total=1, revoked=1`                                                 | PASS         | `target/w02-probe.log`（`AC08_*`）；DB 查询输出                                             |
| AC-09       | 普通成员调用创建成员/停用用户；无令牌与无效令牌访问 `/me`                                                        | 403 / 401                    | 成员创建 403 `ACCESS_DENIED`；成员停用 403；无令牌 401；无效令牌 401                                                                    | PASS         | `target/w02-probe.log`（`AC09_*`）                                                     |
| AC-10       | 检查应用日志与仓库中的密码/令牌/私钥                                                                     | 不记录密码、访问令牌、刷新令牌或私钥           | 探针以 SHA-256 指纹比对本次所有令牌与密码，日志命中数 0；响应体不含令牌以外的敏感信息；仓库模式扫描无私钥/令牌；密码仅以 `$2a$12$` 哈希落库                                     | PASS         | `target/w02-probe.log`（`AC10_LOG_SECRET_HITS`）；`target/w02-app-review.log`；Grep 扫描输出 |
| 既有失败路径 E-01 | `GET /definitely-not-found`                                                             | 404 `RESOURCE_NOT_FOUND`     | HTTP 500 `INTERNAL_ERROR`，应用日志记录 `NoResourceFoundException` 堆栈                                                        | **FAIL（既有）** | `target/w02-probe.log`（`FAILURE_PATH_UNKNOWN_ROUTE`）；`target/w02-app-review.log`     |

补充观察：刷新令牌轮换会撤销旧会话，因此刷新前的访问令牌在刷新后也失效（探针首次运行时因继续使用该旧令牌导致后续用例出现 401，属验收脚本问题；改用重新登录后的管理员令牌后 AC-08/AC-09 全部通过）。该行为符合“轮换撤销旧会话”的安全方向，不作为缺陷。

## 企业级专项

- 权限反向测试：`MEMBER` 创建成员/停用用户均 403；无令牌/无效令牌 401；跨租户停用返回 404；同租户重复账号 409。服务端授权生效，未依赖前端隐藏。
- 多租户隔离：两个租户同名 `admin` 的 `/me` 返回不同 tenantId；用户唯一约束 `(tenant_id, username)`；管理操作带当前租户条件；跨租户停用被拒。通过。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批无文件能力；不适用。
- 消息幂等、重复、乱序、断网和离线补偿：本批无消息能力；不适用。
- 数据迁移与回滚：全新 Testcontainers PostgreSQL 上 Flyway 依次应用 v1、v2（`Successfully applied 2 migrations ... now at version v2`）；本地库 v1/v2 均成功；V2 仅新增表与索引。回滚仅有文档方案，无脚本、未演练。
- 日志、敏感数据与密钥：结构化日志带 requestId；本次令牌/明文密码在应用日志中命中 0；DB 密码为 BCrypt 哈希；仓库无私钥/令牌。未知路径的堆栈只写本地日志，未通过 HTTP 泄露。
- 依赖安全与许可证：Spring Boot 4.2.0、Spring Security（starter）、Flyway PostgreSQL、Testcontainers 2.0.3、ArchUnit 1.4.1、PostgreSQL 17.7、Redis 8.4.0、Maven 3.9.11、JDK 21.0.13.1；未做在线 CVE/许可证比对。
- Agent 工具授权、人工审批、失败兜底和审计：本批不含 Agent，不适用。
- 身份审计：DB 核验租户初始化、登录成功/失败/限流、刷新、退出、创建成员、停用成员事件均已落库并带 requestId。

## 缺陷与阻塞项

| 编号                 | 严重级别  | 标题                        | 复现步骤                                                                        | 影响                                                      | 证据                                                 | 建议                                                                                                        |
| ------------------ | ----- | ------------------------- | --------------------------------------------------------------------------- | ------------------------------------------------------- | -------------------------------------------------- | --------------------------------------------------------------------------------------------------------- |
| DEF-01（既有，W01 未修复） | 严重    | 通用异常处理器仍把 404/405 映射为 500 | 1. 启动应用；2. `curl -i http://127.0.0.1:18080/definitely-not-found`；3. 观察状态与正文 | 未匹配路径/不支持方法被当成服务端错误，误导客户端与监控；ERROR 堆栈刷屏。W02 修改了同一文件但未修复 | `target/w02-probe.log`；`target/w02-app-review.log` | 对 `NoResourceFoundException`/`HttpRequestMethodNotSupportedException` 增加 404/405 处理器；补自动化测试；在 W02 重验中一并验证 |
| DEF-02（既有）         | 一般    | 仍无初始提交，无法绑定不可变代码快照        | `git rev-parse HEAD` 报 `unknown revision`；`git status --short` 全部 `??`      | 报告只能绑定工作区状态；无法区分后续改动                                    | 本次命令输出；交接单同样声明                                     | 建立 Git 基线提交，重验报告引用具体 commit                                                                               |
| R-01               | 资料限制  | 需求规格工作簿未提供                | 在项目及可访问目录查找 `HaoChat企业级需求规格说明书_最新版.xlsx`，未找到                                | 无法与工作簿逐条交叉核对；本批按已批准验收条件执行                               | 本次查找记录                                             | 后续验收提供可读路径                                                                                                |
| R-02               | 未验证风险 | 15 分钟锁定未做真实到期等待；邀请令牌未投递   | 观察 DB `locked_until` 剩余约 14 分 19 秒；邀请记录 `accepted_at` 直接置为当前时间              | 自动解锁与真实邀请流程未获运行证据；交接单已声明邀请为后续批次范围                       | `target/w02-probe.log`；交接单                         | 后续批次补到期自动解锁与邀请投递验证                                                                                        |

本次引入的问题：无。既有问题：DEF-01、DEF-02。未验证风险：R-01、R-02、依赖 CVE/许可证、回滚演练、多实例限流策略。

工作区状态：`git status --short` 仍列出全部文件未跟踪（含新增 `.workbuddy/`）；验收未修改产品代码、测试、需求、架构或交接单，仅在 `target/` 下产生构建/证据产物并新建本报告。验收用应用进程已停止，Docker 依赖容器保持原状；验收过程中在本地开发库创建了带 `accreviewa*/accreviewb*` 前缀的临时租户数据，未删除。

## 发布建议

- 是否允许进入下一阶段：否（按 FAIL 规则，先修复既有 DEF-01 并建立 Git 基线；W02 的 10 条验收条件本身已通过）。
- 必须修复项：DEF-01（404/405 错误映射）；建议同时处理 DEF-02（Git 基线）与 R-01（需求工作簿）。
- 可接受风险及批准人：限流计数仍在 PostgreSQL 且无 IP/设备策略；邀请为内部创建流程；8080 被未知进程占用、JDK 21 位于项目 `.tools/`；无回滚脚本与依赖 CVE 扫描。以上需用户确认。
- 重验范围：DEF-01 的 404/405 用例与自动化回归；AC-01 全量 `verify` 回归；如建立新提交，须在新 commit 上新建重验报告，不覆盖 W01/W02 历史报告。

## 复现命令汇总

```bash
# 构建与测试（PowerShell）
$env:JAVA_HOME='F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2'; .\mvnw.cmd verify

# 启动服务
"<jdk21>/bin/java" -jar target/haochat-server-0.1.0-SNAPSHOT.jar --server.port=18080

# AC-03/04/05/06/07/08/09 与反向测试（完整脚本，令牌只输出 SHA-256 指纹）
python target/w02_acceptance_probe.py

# 关键单点复现
curl -i -X POST http://127.0.0.1:18080/api/v1/identity/bootstrap -H 'Content-Type: application/json' \
  -d '{"tenantCode":"accreviewXX","tenantName":"验收租户","username":"admin","displayName":"管理员","password":"<本地测试强密码>"}'
curl -i http://127.0.0.1:18080/api/v1/identity/me -H 'Authorization: Bearer <access-token>'
curl -i http://127.0.0.1:18080/definitely-not-found

# 数据库核验
docker compose exec -T postgres psql -U haochat -d haochat -c 'SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;'
```
