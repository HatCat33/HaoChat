# HC-M1-W01-B01 开发交接单

## 交付标识

- 需求名称：第 1 周周三批次——工程与运行底座
- 需求版本：HC-M1-W01-B01
- Git 分支：`master`
- Commit/hash：仓库尚无初始提交，本批未创建提交
- 交接时间：2026-11-26 01:50（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：Java 21、Spring Boot 4.2.0、Maven Wrapper 工程；PostgreSQL/Redis 本地容器；Flyway v1 迁移；统一参数错误结构；请求 ID；结构化日志；Actuator 健康与指标端点；基础及模块边界测试。
- 明确未实现：登录、租户、组织、业务权限、消息、文件、Agent、审批考勤、音视频、Web 用户端、管理端、CI 和生产部署。
- 关键设计决定：M1 采用模块化单体；本地依赖仅监听 `127.0.0.1`；Flyway 使用独立 PostgreSQL 数据库支持模块；无 Docker 时迁移集成测试明确跳过，有 Docker 时必须真实执行。
- 变更文件/模块：根构建和运行配置、`src/main` 服务骨架、`src/test` 自动化测试、验收条件和本交接单。

## 权限与数据

- 受影响角色和数据范围：本批无用户、租户或业务数据。
- 服务端授权点：本批未引入业务接口授权；`/api/v1/system/echo` 仅用于验证基础设施，不承载业务能力。
- 文件查看/编辑/删除/下载/转发/外发等权限：本批未实现，后续文件模块必须逐动作、默认拒绝并审计。
- 多租户隔离方式：本批未实现；后续租户模块不得跨租户访问。
- 审计事件：本批仅建立请求 ID 和结构化运行日志，未引入业务审计事件。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 编译与自动化测试 | JDK 21 下执行 `.\mvnw.cmd verify` | PASS：4 项通过，0 失败，0 跳过 | `target/surefire-reports/` |
| Compose 配置 | `docker compose config --quiet` | PASS | `compose.yaml` |
| 本地依赖 | `docker compose up -d`、`docker compose ps` | PASS：PostgreSQL、Redis 均 healthy 且仅绑定本机 | Docker Compose 运行状态 |
| 数据库迁移 | Testcontainers PostgreSQL 17.7 集成测试及本地应用启动 | PASS：Flyway 校验并应用 v1，`platform_schema_version` 含 `haochat-server` | `DatabaseMigrationTest`、`target/acceptance-app.out.log` |
| 健康检查 | 临时端口请求 `/actuator/health` | PASS：HTTP 200，`status=UP`，无敏感详情 | `target/acceptance-app.out.log` |
| 参数错误与请求 ID | 空消息并传入 `X-Request-Id: acceptance-live-004` | PASS：HTTP 400、稳定错误码、字段错误，响应头和正文均回传相同请求 ID | `RequestIdFilterTest`、运行验收记录 |
| 模块边界 | ArchUnit 自动化测试 | PASS | `target/surefire-reports/` |
| 敏感内容检查 | 扫描令牌、私钥、密钥和密码特征 | PASS：仅发现明确标注的本地开发数据库密码和 Maven Wrapper 变量，无真实密钥或生产数据 | `.env.example`、`compose.yaml`、`application.yml` |

## 部署、迁移与回滚

- 配置变化：新增数据库与 Redis 环境变量；默认值仅用于本机开发。
- 数据迁移步骤：应用启动时自动执行 `V1__initialize_platform_schema.sql`。
- 向后兼容：首次建库迁移，无旧版本数据兼容问题。
- 回滚步骤：停止应用；本批未提供自动降级迁移。仅在确认无业务数据的本地开发环境中，由人工删除本批创建的两张表后回退代码；不得在共享或生产环境直接删除。
- 预期停机或影响：无生产部署；本机 PostgreSQL 和 Redis 容器保持运行供 WorkBuddy 验收，应用验收进程已停止。

## 已知风险

- 已知问题：本机端口 8080 已被其他程序占用，运行验收使用 18080；未终止未知进程。WorkBuddy 可继续使用 18080，或在确认 8080 空闲后使用默认端口。
- 未覆盖项及原因：Web 用户端、管理端和 CI 属于第 1 周后续批次；本批按 `HC-M1-W01-B01` 范围未实现。
- 需要验收方重点验证：全新环境构建、Docker 可用时迁移不跳过、容器仅本机可访问、错误响应不泄露堆栈或敏感详情。
- 需要人工决策：无。
