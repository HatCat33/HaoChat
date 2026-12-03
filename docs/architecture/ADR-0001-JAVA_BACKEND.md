# ADR 0001 Java 服务端技术基线

- 状态：已接受
- 日期：2026-11-26
- 适用范围：HaoChat 服务端与未来可复用的企业 Agent Gateway

## 决策

HaoChat 服务端采用 Java 21 LTS、Spring Boot、Maven Wrapper 和 PostgreSQL。首期采用模块化单体，不在项目启动阶段全面拆分微服务。

模块边界可使用 Spring Modulith 或等价的自动化规则检查。各模块只通过公开 Java 接口、应用服务或领域事件协作，禁止跨模块直接访问内部数据表。

## 主要框架

- Spring Security：认证、授权和服务端权限校验
- Spring Data JDBC 或 MyBatis：可控的数据访问，具体选择在骨架阶段验证后固定
- Flyway：数据库迁移与版本管理
- Spring WebSocket：实时连接和信令接入
- Bean Validation：接口和领域输入校验
- OpenAPI：外部接口契约
- Micrometer 与 OpenTelemetry：指标、日志关联和链路追踪
- JUnit 5、Mockito、Testcontainers：单元和集成测试
- Spotless、Checkstyle、SpotBugs、JaCoCo：格式、静态检查和覆盖率

## 版本策略

- Java 固定为 21 LTS，不允许开发机、构建机和生产环境使用不同的主版本。
- Spring Boot 在创建骨架时选择仍受支持的稳定版本，并锁定依赖清单。
- 项目提交 Maven Wrapper，构建和验收统一使用 `mvnw.cmd`，不依赖本机全局 Maven。
- 依赖升级通过自动化测试、安全扫描和兼容性检查后合入。

## 后果

这项选择更适合复杂企业权限、审批、审计、事务和长期维护，也符合用户现有 IDEA 使用习惯。代价是运行时资源通常高于 Go，需要在消息连接、内存、启动时间和容器规格上建立压测基线；如 WebSocket 网关达到独立扩容条件，可在保持协议和领域边界的前提下单独部署。
