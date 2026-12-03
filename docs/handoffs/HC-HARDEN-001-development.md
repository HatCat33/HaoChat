# HC-HARDEN-001 开发交接单

## 交付标识

- 需求名称：EP-12 前企业级加固闸门
- 需求版本：1.0
- Git 分支：master
- Commit/hash：见本次 Git 首次提交（交接单在同一提交内，提交后以 `git log -1` 为准）；JAR SHA-256：`22452BB52CC18FBC4CFC76131D10A547C85615ECF12F6D91D241E5D38CFA06AC`
- 交接时间：2026-12-04 00:35（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：API 默认认证与公开白名单、统一 JSON 401、无状态安全上下文、安全响应头；Redis 分布式限流和有界本机保底；设备活跃写入 30 秒节流；WebSocket 缺失身份/序列化/单连接失败隔离；每日自动且幂等的消息留存；V28 迁移；版本化 OpenAPI；JaCoCo 报告、独立依赖审计入口、测试 JVM 与审核 JVM 内存上限。
- 明确未实现：未进入 EP-12/移动端；未交付跨实例实时广播或 Outbox 半成品；未发布生产。
- 关键设计决定：Spring Security 负责“是否已登录”的默认拒绝，现有业务服务继续负责租户、角色、数据范围和具体动作；正式环境限流默认 Redis，Redis 故障时 30 秒本机保底并告警；自动留存使用数据库唯一索引防止多实例重复执行，系统任务 actor 可空，不伪造普通用户。
- 变更模块：`security`、`identity`、`messaging`、`collaboration`、`group`、`shared/audit`、V28、测试/构建/运行文档。

## 权限与数据

- 受影响角色和数据范围：所有 API 调用者；公开入口仅限健康、登录/刷新/Bootstrap/设备验证、静态页面、技术 echo 和 WebSocket 票据握手。
- 服务端授权点：非白名单 `/api/**` 由安全链默认要求有效令牌；业务层原有管理员、成员、治理角色、跨租户和资源动作授权保持不变。
- 文件权限：本批未放宽查看、预览、下载、上传版本、编辑、转发、外发、删除、恢复或授权；文件上传限流增加在认证之后。
- 多租户隔离：留存执行显式传入 tenantId；协作模块通过 `identity_tenant_projection` 获取活跃企业，不直读 identity 物理表。
- 审计事件：人工与自动留存均写 `MESSAGE_RETENTION_COMPLETED`，包含计数而不包含消息正文；失败记录只保存异常类名。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 全量单元/集成/架构 | Java 21 `mvnw.cmd -B verify` | PASS：108 项，0 失败/错误/跳过 | `target/hc-harden-001-final-verify.log` |
| 安全反向与限流 | 未认证 groups/me、公开 echo/login、限流 429、touch 节流 | PASS | `IdentityLifecycleApiTest`、`ApiRateLimitFilterTest`、`AccessTokenResolverTest` |
| 数据迁移 | Testcontainers 空库 V1-V28；独立库 V27→V28 | PASS：增量仅应用 V28，三列存在 | 全量日志及数据库查询证据 |
| 三账号聊天 | 真实 Chrome/Edge 无头三账号群聊与实时链路 | PASS：8 类主流程 | `Verify-HaoChatThreeAccountBrowser.mjs` 输出 |
| 考勤/治理 | 真实浏览器工作区 | PASS：10 项 | `Verify-HaoChatAttendanceGovernanceBrowser.mjs` 输出 |
| 覆盖率 | JaCoCo verify 阶段生成 | PASS | `target/site/jacoco/index.html` |
| 依赖审计 | `Invoke-DependencyAudit.ps1` | BLOCKED：NVD 拒绝无 API Key 的首次数据下载，未形成漏洞结论 | `target/dependency-audit.log` |

## 部署、迁移与回滚

- 配置变化：`HAOCHAT_RATE_LIMIT_ENABLED`、`HAOCHAT_RATE_LIMIT_BACKEND`、`HAOCHAT_RETENTION_CRON`、`HAOCHAT_RETENTION_ZONE`；默认值可直接运行。
- 数据迁移：应用启动时 V28 为留存运行表新增触发类型、计划日期、失败码和计划唯一索引；V1-V27 未修改。
- 向后兼容：原人工留存接口保持；原记录自动补为 `MANUAL`；请求属性身份上下文保持兼容并新增 Spring SecurityContext。
- 回滚：先停止新版本；代码可回到本次前构建。V28 是兼容性扩展，旧代码忽略新增列；正式回滚仍应使用升级前备份演练，不建议生产直接删除列。
- 预期停机或影响：迁移为小表元数据变更；生产执行前仍需按真实数据量评估锁时间。

## 已知风险

- Testcontainers 容器退出后，部分旧 Spring Context 的 Hikari 池产生连接关闭告警，并导致 Surefire 等待 30 秒强制结束测试 JVM；108 项结果仍为 PASS。建议后续专项治理测试 Context 生命周期。
- OpenAPI 是版本化核心入口契约，不是所有现有接口的逐字段完整枚举；后续接口变更必须持续补全。
- 跨实例实时分发与持久 Outbox 未在本批实现；多实例部署前仍是阻断项，不能把单 JVM WebSocket 当作集群能力。
- 依赖 CVE 联网审计因 NVD 首次下载需要 API Key 而 BLOCKED，未伪称通过；配置 `HAOCHAT_NVD_API_KEY` 后必须重跑。许可证清单也须在生产候选阶段独立评审。
- 需要验收方重点验证：正式 Redis 限流、V27→V28、未认证默认 401、自动留存幂等和 WebSocket 注销断开。
