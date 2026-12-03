# HC-ARCH-001 数据访问分层与表结构变更隔离验收条件

## 目标

在不改变现有 HTTP、WebSocket、数据库结构和业务行为的前提下，将数据访问从 Controller 与业务 Service 中分离，建立可持续维护的模块化数据访问边界。

## 必须完成

1. Controller 不得直接依赖 `JdbcTemplate`、`JdbcOperations`、数据源或任何数据库驱动类型。
2. 应用/业务 Service 不得包含 SQL 文本或直接依赖 Spring JDBC；SQL 只能存在于各模块 `infrastructure` 下的 JDBC Repository 实现和 Flyway 迁移中。
3. 每个业务模块通过语义化 Repository 接口访问数据；接口不得暴露 SQL 字符串、表名、`ResultSet`、`RowMapper` 或通用 `query/update` 方法。
4. 身份、组织、消息、群聊、文件、通知、协作、审批、考勤和治理分别声明拥有的表；禁止模块直接访问其他模块拥有的内部表。
5. 跨模块读写通过公开 Java API、应用服务或领域事件完成；确需共享的身份/租户/审计能力应使用明确的共享端口，不复制跨表 SQL。
6. 新增 ArchUnit/静态契约测试，自动阻止 Controller/Service 直接 JDBC、SQL 逃逸到业务层和非法基础设施依赖。
7. 现有 HTTP 状态、错误码、租户隔离、权限、事务、幂等、锁和审计行为保持兼容。
8. Flyway V1–V27 全新迁移和既有增量迁移保持通过，不为了重构修改历史迁移；V27 仅新增身份稳定只读投影。
9. Java 21 全量测试、三账号浏览器主链路、考勤/治理工作区和日志脱敏全部通过。
10. 更新 `STRUCTURE.md`、架构决策和开发交接单，明确新增表或字段时的标准改动路径。

## 非目标

- 不切换数据库产品，不引入微服务，不修改现有业务需求。
- 不以全量 JPA 替换显式 SQL；复杂查询仍可使用 JDBC/MyBatis，但必须封装在模块基础设施层。
- 不开始 EP-12、手机版设计或移动端代码。

## 完成标准

- 搜索 `src/main/java` 时，`JdbcTemplate`/`JdbcOperations` 仅出现在 `..infrastructure..` 与必要的共享基础设施包。
- 搜索业务 Controller/Service 时，不存在 `SELECT`、`INSERT INTO`、`UPDATE <table>` 或 `DELETE FROM` SQL 文本。
- 架构规则和全部行为回归同时通过，才允许提交 WorkBuddy 验收。
