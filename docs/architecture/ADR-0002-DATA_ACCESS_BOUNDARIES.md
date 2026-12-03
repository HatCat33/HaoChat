# ADR 0002 数据访问边界与表所有权

- 状态：已接受
- 日期：2026-12-03
- 适用范围：HaoChat 服务端所有业务模块

## 背景

早期版本为快速形成完整业务闭环，多个 Controller 和业务 Service 直接使用 `JdbcTemplate`。显式 SQL 有利于控制 PostgreSQL 查询、事务和锁，但 SQL 与业务编排混合后，字段重命名、表拆分和权限口径变更会扩散到大量文件，不符合企业级长期维护要求。

## 决策

采用“模块端口 + JDBC Repository 实现”的数据访问结构：

```text
web/controller -> application/service -> repository port -> infrastructure/jdbc repository -> PostgreSQL
```

- Controller 只处理协议、校验、认证上下文和响应转换。
- Application Service 负责编排、业务规则、事务边界和跨模块公开 API。
- Repository 接口使用领域语义，不暴露 SQL、表名或 JDBC 类型。
- JDBC/MyBatis 实现位于模块 `infrastructure` 包，集中 SQL、行映射和数据库细节。
- 应用 `*Service` 是稳定抽象端口；`Jdbc*Service` 位于基础设施并实现/继承端口。业务包不得依赖或继承基础设施实现。
- Flyway 是结构版本的唯一事实来源；已发布迁移永不改写。
- 复杂查询继续使用显式 SQL，不强制引入 JPA。

## 表所有权

每张业务表只允许一个模块拥有写入权。跨模块所需能力通过公开 API 或领域事件完成。通用审计写入通过共享 `AuditLogPort`，业务模块不得各自拼接 `audit_events` SQL。

身份模块为高频只读身份信息提供 `identity_user_projection` 和 `identity_tenant_projection` 稳定数据库投影。其他模块只能读取投影，不能直接访问 `users`、`tenants`；身份写入必须通过 `IdentityAdministration` 等受控端口。投影只公开业务必需字段，不公开密码哈希、令牌等秘密字段。

组织报表范围通过 `OrganizationReportingScope` 提供，考勤不得直接读取部门表；消息行为通过 `MessagePolicyReader` 提供，消息、群聊和通知不得直接读取策略表；审计写入和查询分别通过 `AuditLogPort`、`AuditQueryPort` 提供。

## 兼容与迁移

本决策不改变现有 HTTP/WebSocket 契约或业务数据。V27 新增只读兼容投影。后续字段变化的标准路径为：新增 Flyway 迁移、保持旧字段/投影兼容、修改所属模块 Repository/投影映射、运行迁移和行为回归；业务 Service 原则上不感知物理字段名。已发布迁移不得改写。

## 自动约束

ArchUnit 必须阻止 Controller/Service 依赖 JDBC，阻止非基础设施包包含数据库访问类型，并扫描 SQL 表引用，阻止非 owner 模块访问 `users`、`tenants`、`departments`、`department_memberships`、`tenant_message_policies` 和 `audit_events`。
