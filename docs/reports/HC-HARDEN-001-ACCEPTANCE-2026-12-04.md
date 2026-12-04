# HC-HARDEN-001 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：EP-12 前企业级加固闸门，v1.0（需求 ID `HC-HARDEN-001`）
- 被验收 Commit/hash：`47a5d517ef6ef5ebeb0f7c5a9a302f1721b60e24`（`chore: establish HaoChat enterprise baseline`，2026-12-04 00:54:37 +0800，仓库首次提交）
- 验收时间：2026-12-04（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者，依据 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 被验收产物 JAR：`target/haochat-server-0.1.0-SNAPSHOT.jar`，SHA-256 `22452BB52CC18FBC4CFC76131D10A547C85615ECF12F6D91D241E5D38CFA06AC`（与交接单一致，验收方复算确认）
- 环境：Windows；系统 JDK 17（验收方独立构建改用项目内 JDK 21 `.tools/jdk21-extracted/jdk-21.0.13.1+2`）；本机 PostgreSQL 18.4（`E:\download\Tools\pgsql`，隔离实例 55432）——Docker Desktop 守护进程不可用，故 Testcontainers 用例由验收方以本机隔离 PG 替代验证；无 Redis 服务（用于验证限流降级）；验收端口 18130/18131/18132/18133/18134；8080 为开发方实例未干扰

## 资料与范围

- 需求文件：`docs/acceptance/HC-HARDEN-001.md`（需求规格工作簿 `HaoChat企业级需求规格说明书_最新版.xlsx` 在工作区未定位到，见 R-22；本批以验收条件文档为准，未猜测业务规则）
- 验收条件：`docs/acceptance/HC-HARDEN-001.md`，共 12 条验收条件（AC-01～AC-12）
- 架构决策：`docs/architecture/ADR-0002-DATA_ACCESS_BOUNDARIES.md`（已接受）
- 开发交接单：`docs/handoffs/HC-HARDEN-001-development.md`（2026-12-04 00:54，最新且无对应验收报告）
- 本次覆盖：默认认证/统一 401、白名单可达、无状态与 CSRF、安全响应头、限流 429 与 Redis 降级、设备活跃节流、WebSocket 安全降级、自动留存幂等与审计、V1–V28 全新迁移与 V27→V28 增量迁移、Java 21 全量构建、架构规则、OpenAPI 契约、Git 敏感扫描、日志脱敏
- 本次未覆盖及原因：
  - 依赖 CVE 联网审计：NVD 首次下载需 API Key，环境未提供（`HAOCHAT_NVD_API_KEY` 为空），审计入口执行为 BUILD FAILURE/NoDataException，未形成漏洞结论。属外部依赖不足，开发者已在交接单如实标注 BLOCKED，非产品缺陷。
  - 正式 Redis 分布式限流：环境无 Redis 服务，仅验证了本机保底路径；Redis 模式限流由 `ApiRateLimitFilterTest` 单测与源码 Lua 脚本覆盖。
  - 跨实例实时分发 / Outbox：交接单明确声明本批未实现、非目标。
  - 浏览器 UI 三账号 / 考勤治理重放：沿用开发方 `Verify-HaoChatThreeAccountBrowser.mjs`（8 类主流程）与 `Verify-HaoChatAttendanceGovernanceBrowser.mjs`（10 项）证据；验收方以真实 HTTP/WebSocket 探针独立覆盖协议层，未重复执行无头浏览器脚本。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 未认证默认 401 | `curl GET /api/v1/groups/me`（无令牌）、`/api/v1/messages/conversations`、`/api/v1/identity/../..` | 401 + JSON `AUTHENTICATION_REQUIRED` | 401，`{"code":"AUTHENTICATION_REQUIRED","message":"需要登录","requestId":...,"violations":[]}` | PASS | 18130 探针；`SecurityConfig.java:66-73` |
| AC-02 白名单可达 | `POST /api/v1/system/echo`、`GET /actuator/health`、`POST /identity/bootstrap`、`POST /identity/login` | 非 401（可访问） | echo 200；health 503（Redis DOWN 但入口可达）；bootstrap 201；login 400/200（参数/正常） | PASS | 18130/18131 探针 |
| AC-02 非白名单 actuator 受保护 | `GET /actuator/metrics`（无令牌） | 401 | 401 AUTHENTICATION_REQUIRED | PASS | 18130 探针 |
| AC-03 有效令牌访问 | bootstrap+login 取 token 后 `GET /api/v1/groups` | 200 非 401 | 200 `[]` | PASS | `target/acceptance-harden001-probe2.log` |
| AC-03 跨租户反向 | A 建群，B token `GET /api/v1/groups/{A群id}/members` | 403/404，绝不返回 A 数据 | 404 `RESOURCE_NOT_FOUND 群不存在`；A 本人同样请求 200 | PASS | `target/acceptance-harden001-probe2.log` |
| AC-03 管理员越权守卫 | `POST /api/v1/message-policy/retention-runs` 未认证 / 错确认词 | 401 / 400 | 401 AUTHENTICATION_REQUIRED；400 `REQUEST_REJECTED` | PASS | `target/acceptance-harden001-probe2.log` |
| AC-04 无状态 | 检查 login 响应 Set-Cookie、`SecurityConfig` session 策略 | 无 Set-Cookie / STATELESS | 无 Set-Cookie；源码 `SessionCreationPolicy.STATELESS` | PASS | 18130 探针；`SecurityConfig.java:55` |
| AC-04 CSRF 与响应头 | 对 API/WS 忽略 CSRF；检查安全响应头 | 忽略 + 头存在 | `csrf.ignoringRequestMatchers("/api/**","/ws/**")`；X-Content-Type-Options=nosniff、X-Frame-Options=DENY、Referrer-Policy、Permissions-Policy 均存在 | PASS | 18130/18131 探针；`SecurityConfig.java:54,74-80` |
| AC-05 限流 429 结构 | 循环 `POST /identity/login`（限 10/60s）、bootstrap（限 3/300s） | 429 + RATE_LIMITED + Retry-After + requestId | 第 11/12 次起 429，`Retry-After: 60`，body 含 requestId，`X-RateLimit-Limit: 10` | PASS | 18130 探针输出 |
| AC-05 限流本机保底 | Redis 不可用时探测 + 日志 | 可观察、不静默取消 | 本机窗口生效（第 2 次即 429）；日志 `WARN Distributed rate limiter unavailable; using bounded local fallback for 30 seconds` | PASS | `target/acceptance-harden001-app-fresh-18130.log` |
| AC-06 设备活跃节流 | 源码 + `AccessTokenResolverTest` | 30s 内不重复写 | `DEVICE_TOUCH_INTERVAL = Duration.ofSeconds(30)`、`touchDeviceIfDue`；单测 1/1 PASS | PASS | `AccessTokenResolver.java:13,28-41`；dev verify 日志 |
| AC-07 WebSocket 安全降级 | 源码 + `MessagingRealtimeGatewayTest` | 缺 principal 关闭、单连接隔离、序列化不记正文 | 缺 principal `close(POLICY_VIOLATION)`；序列化失败仅记 `safeType(type)`；单连接发送失败 try/catch 并单独关闭；单测 1/1 PASS | PASS | `MessagingRealtimeGateway.java:37-99`；dev verify 日志 |
| AC-08 自动留存幂等 | 隔离库 V28 上两次插入同租户同日 SCHEDULED 运行 + 非法约束 | 最多 1 条有效运行 | 第 1 次 INSERT 0 1，第 2 次 INSERT 0 0，count=1；非法 trigger_type 与空 scheduled_for 被 CHECK 拒绝 | PASS | `target/acceptance-harden001-retention-idempotency.log` |
| AC-08 留存审计 | 源码 + 管理员人工留存探针 | 写 MESSAGE_RETENTION_COMPLETED 且不含正文 | 审计仅含 direct/group 红action 计数与 runId；异常仅记 `getClass().getSimpleName()`；人工留存 201 | PASS | `MessageRetentionService.java:79-88`；`target/acceptance-harden001-probe2.log` |
| AC-09 V1–V28 全新迁移 | 空库启动应用（18130），检查 flyway 日志 | 28 迁移成功 | `Successfully applied 28 migrations ... now at version v28` | PASS | `target/acceptance-harden001-app-fresh-18130.log` |
| AC-09 V27→V28 增量迁移 | `SPRING_FLYWAY_TARGET=27` 启动至基线（18133，插历史数据）→ 去 target 启动（18134） | 仅应用 V28，历史数据保留 | V27 基线 maxver=27/无 V28/tenants=1；切 V28 后 `Successfully applied 1 migration ... v28`，三列 trigger_type/scheduled_for/failure_code + 唯一索引 + 2 CHECK 存在，users/tenants 保留 | PASS | `target/acceptance-harden001-inc-v27-18133.log`、`...-inc-v28-18134.log`、psql 查询 |
| AC-10 全量构建（开发方） | Java 21 `mvnw.cmd -B verify` | 108 项 0 失败 | `Tests run: 108, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS | PASS | `target/hc-harden-001-final-verify.log` |
| AC-10 全量构建（验收方独立重跑） | Java 21 `./mvnw.cmd -B verify`（验收方发起） | 0 失败 | `Tests run: 108, Failures: 0, Errors: 0`，89 项因 Docker/Testcontainers 不可用跳过；已用本机 PG 隔离实例补偿迁移与 HTTP 验证；BUILD SUCCESS | PASS（补偿） | `target/acceptance-harden001-verify-20261204.log` |
| AC-10 架构规则 | `ModuleBoundariesTest`（含于 verify） | 9 项通过 | 9/9 PASS | PASS | dev/验收方 verify 日志 |
| AC-11 OpenAPI 契约 | 检查 `src/main/resources/static/openapi/haochat-v1.yaml` | Bearer + 统一错误 + 核心路径 | openapi 3.1.0，`bearerAuth: []`、9 条核心路径（identity/messaging/groups/files/approvals/attendance/admin），统一错误格式 | PASS | `haochat-v1.yaml` |
| AC-12 Git 敏感扫描 | `git ls-files` 检查 target/.tools/日志/私钥 | 无禁入文件 | 265 个跟踪文件，无 target/、.tools/、.log、.pem/.key/.p12/.pfx、hs_err/replay_pid（仅 `.mvn/wrapper/maven-wrapper.jar` 为合法 wrapper） | PASS | Git 扫描输出 |
| AC-12 首次基线 | `git log -1` / `git status --short` | 建立首次提交、工作区干净 | 首次提交 `47a5d517…`，验收前后工作区均干净 | PASS | Git 命令输出 |

## 企业级专项

- 权限反向测试：未认证 `/api/**` 一律 401；`/actuator/metrics` 401；跨租户 B 读 A 群成员 404（正例 A 本人 200）；管理员留存接口未认证 401、错误确认词 400。业务层管理员/成员/治理角色授权保持不变。
- 多租户隔离：留存执行显式传 tenantId；自动留存目标通过 `identity_tenant_projection` 获取活跃企业，不直读物理表；跨租户群资源不可见（404）。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未放宽（交接单声明），文件上传限流置于认证之后；`SecureFileApiTest`/`SecureFileFlowTest` 在开发方全量日志中通过（验收方因 Docker 跳过，属既有覆盖范围）。
- 消息幂等、重复、乱序、断网和离线补偿：自动留存同租户同日唯一索引幂等已实测（INSERT 0 0）；WebSocket 序列化失败与单连接发送失败安全降级已由源码与单测确认；跨实例实时分发/Outbox 本批非目标。
- 数据迁移与回滚：V1–V28 全新迁移与 V27→V28 增量迁移均 PASS，历史迁移未改；V28 为兼容性扩展（requested_by 改可空、新增列/索引/CHECK），旧代码忽略新增列；交接单回滚方案为停新版本+回退构建+升级前备份演练（未在生产演练，属 R-05）。
- 日志、敏感数据与密钥：验收应用日志无密码/令牌/Bearer 敏感串、0 条 ERROR 堆栈；源码无硬编码 SECRET_KEY/API Key；请求 ID 全链路回传。
- 依赖安全与许可证：依赖审计入口已提供并可运行，但 NVD 首次数据下载需 API Key，本次 BLOCKED，未形成漏洞结论；许可证清单需生产候选阶段独立评审（R-04）。
- Agent 工具授权、人工审批、失败兜底和审计（如适用）：本批不含 Agent 新功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-02 | 已解除 | 无 Git 基线 | — | — | 首次提交 `47a5d517…` 已建立，工作区干净 | 无需处理 |
| R-04 | 一般（未覆盖） | 依赖 CVE / 许可证未形成结论 | 运行 `Invoke-DependencyAudit.ps1` → NVD API Key 长度 0 → `UpdateException`/`NoDataException` | 无法判断依赖漏洞，不阻断本批（非生产发布） | `target/dependency-audit.log` | 配置 `HAOCHAT_NVD_API_KEY` 后重跑并独立评审许可证 |
| R-05 | 一般（未覆盖） | 回滚未在生产数据量演练 | — | V28 锁时间/回滚窗口未经真实数据量验证 | 交接单回滚章节 | 生产执行前用升级前备份演练 |
| R-12 | 一般（既有） | 需求工作簿分期张力 | — | 工作簿 P0 与本批排除范围（EP-12 未进入）分期张力 | `docs/acceptance/HC-HARDEN-001.md` | 后续阶段规划时对齐 |
| R-22 | 一般（未覆盖） | 需求规格工作簿未在本次工作区定位 | 在 `F:/HaoChat` 下 find `*.xlsx` 无结果 | 以 `docs/acceptance/HC-HARDEN-001.md` 为准，未猜测业务规则 | find 输出 | 归档工作簿至可追溯目录 |
| R-23 | 一般（环境） | 验收方独立 verify 89 项因 Docker 不可用跳过 | 本机 Docker Desktop 守护进程未启动 → Testcontainers 用例跳过 | 验收方以本机 PG 18.4 隔离实例补偿迁移与 HTTP 验证；开发方 Docker 环境全量 108/0 通过 | `target/acceptance-harden001-verify-20261204.log` | 具备 Docker 时复跑以消除跳过 |

本批未发现可复现的功能、安全、权限、数据完整性或迁移回滚缺陷（FAIL 级问题为 0）。唯一 BLOCKED 子项为外部依赖 NVD API Key 缺失导致的依赖审计，未用于降低任何失败结论。

## 发布建议

- 是否允许进入下一阶段：**是**（可进入 EP-12 客户端开发；本批为工程基线加固，不涉及生产发布）
- 必须修复项：无
- 可接受风险及批准人：R-04（依赖 CVE/许可证未审计，需 NVD Key）、R-05（回滚未演练）、R-22（工作簿未定位）、R-23（Docker 跳过已补偿）——均为一般/未覆盖项，建议由发布负责人书面接受并在进入生产候选前闭环。
- 重验范围：配置 `HAOCHAT_NVD_API_KEY` 后重跑依赖审计并评审许可证；具备 Docker 时复跑全量 verify 消除 89 项跳过；生产候选阶段在真实数据量下演练 V28 迁移与回滚；多实例部署前须先实现跨实例实时分发/Outbox 完整闭环（本批明确未交付）。
