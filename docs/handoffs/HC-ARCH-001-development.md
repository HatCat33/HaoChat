# HC-ARCH-001 开发交接单

## 交付标识

- 需求名称：企业级数据访问分层与表结构变更隔离
- 需求版本：1.0
- Git 分支：仓库尚无可用首个提交，未创建提交
- Commit/hash：不适用
- 交接时间：2026-12-03 20:52（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：Controller/Service 移除 SQL/JDBC；SQL 收敛至 `infrastructure`；10 个核心应用 Service 改为稳定抽象端口，JDBC 实现反向实现端口；身份、组织、治理审计统一走共享端口；身份/租户稳定只读投影；组织报表范围、消息策略和身份受控写入端口；物理表所有权和依赖方向自动检查。
- 明确未实现：未进入 EP-12、手机版、RTC 或新业务功能；未更换 PostgreSQL/JDBC；未拆微服务。
- 关键设计决定：复杂 SQL 保留在基础设施；跨模块优先使用 Java 端口；高频身份只读数据使用 V27 数据库视图兼容层；历史 V1–V26 未修改。
- 变更文件/模块：所有业务模块数据访问实现、`shared.audit`、`identity.api`、`organization` 公开范围端口、`collaboration.MessagePolicyReader`、V27、架构测试和结构文档。

## 权限与数据

- 受影响角色和数据范围：没有新增角色或放宽范围；保留企业管理员、组织数据范围、平台治理和普通成员原授权语义。
- 服务端授权点：原 Controller/Service 授权点不变；数据端口只接受已经校验的租户/用户范围。
- 文件权限：未改变查看、预览、下载、编辑、转发、外发、删除、恢复等动作权限。
- 多租户隔离方式：所有投影和端口查询继续显式携带 `tenantId`；跨租户反向测试保留。
- 审计事件：事件名称和上下文保持兼容；统一由 `AuditLogPort` 写入，匿名和跨租户治理事件使用显式 `AuditEntry`。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 架构与定向集成测试 | `mvnw.cmd -B -Dtest=... test` | PASS，42 项，0 跳过 | Maven 控制台；全量日志包含同规则 |
| 全量测试与打包 | 停止审核服务后 `mvnw.cmd -B verify` | PASS，103 项，0 失败/错误/跳过，BUILD SUCCESS | `target/hc-arch-001-verify-ports.log` |
| Flyway 空库/增量 | Testcontainers 空库 V1–V27；审核库 V26→V27 | PASS | 全量日志；`target/user-review/haochat.out.log` |
| 三账号聊天/审批 | `Verify-HaoChatThreeAccountApprovalBrowser.mjs` | PASS，36 项 | `target/user-review/hc-arch-001-three-account-browser-ports.log` |
| 考勤/治理工作区 | `Verify-HaoChatAttendanceGovernanceBrowser.mjs` | PASS，10 项 | `target/user-review/hc-arch-001-attendance-governance-browser-ports.log` |

## 部署、迁移与回滚

- 配置变化：无。
- 数据迁移步骤：服务启动时 Flyway 自动执行 V27，创建两个只读视图。
- 向后兼容：HTTP/WebSocket 契约、表数据和历史迁移不变；审核数据库已从 V26 增量升级至 V27。
- 回滚步骤：应用代码可回退到上一构建且不会读取新视图；V27 只增加视图，不改数据。需要清理时应通过后续 Flyway 删除视图，禁止修改历史或手工篡改 Flyway 历史。
- 预期停机或影响：视图创建不搬迁数据，预期无业务停机；生产前仍需按正式数据库容量演练。

## 已知风险

- 已知问题：测试套件复用多个 Testcontainers Spring Context 时，已销毁容器的旧 Hikari 连接池会打印连接拒绝/关闭告警；102 项仍全部通过。该日志噪声不等于业务失败，后续可单独治理测试 Context 生命周期。
- 未覆盖项及原因：尚无生产规模查询计划、备份恢复演练、CVE/许可证最终审计；不属于本次代码分层重构。
- 需要验收方重点验证：跨模块物理表扫描没有宽泛白名单；V26→V27 增量升级；身份字段、消息策略、组织报表和审计行为兼容。
- 需要人工决策：WorkBuddy 独立验收后由用户决定是否批准进入下一阶段。

- 构建 JAR SHA-256：`E8C862379AF89E85C42B7E7486E6AF225C61DDA256326BACF775E877829472E8`
