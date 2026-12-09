# HaoChat

HaoChat 是面向企业的即时通讯与协作系统，也是未来企业 Agent 平台的人机协作入口之一。当前仓库提供基于 Java 21、Spring Boot、PostgreSQL、Redis 和 Flyway 的模块化单体服务、由服务端直接托管的 Web 内测页面，以及处于开发验收阶段的原生 Android 客户端。

> 当前状态：企业 Web 内测版已覆盖身份、组织、单聊、群聊、文件、审批、考勤和三类治理后台；Android EP-12/EP-13 及 EP-14 已形成可构建 APK，并在 API 34/35 模拟器与 Android 16 真机积累兼容证据。最新正式 WorkBuddy 报告已通过 UX67–UX90；UX91–UX168 的兼容、无障碍、安全闸门和验收资料已完成开发闭环，等待独立验收。项目未发布生产，Windows 客户端和音视频尚未开始。

## 已实现能力

- 企业、成员、部门、岗位、角色、数据范围与组织管理。
- 密码登录、访问/刷新令牌、设备与账号生命周期、锁定和停用。
- 可靠单聊和群聊、未读已读、离线补偿，以及事务 Outbox 驱动的多实例 WebSocket 实时推送。
- 文件消息、版本和生命周期，以及细分的查看、预览、下载、编辑、转发、分享、删除、恢复和授权权限。
- 消息引用、收藏、编辑留痕、撤回、转发、重要消息确认、搜索、通知和留存。
- 审批定义、版本、实例、待办、会签、转交、加签、退回、撤回、催办和敏感附件。
- 班次、考勤组、日历、打卡、请假、补卡、纠正、报表和受控 Excel 导出。
- 企业管理、平台运营和运维安全三类独立治理权限域。
- API 默认认证、入口限流、安全响应头、审计、版本化 OpenAPI 和自动化质量检查。

## 架构与安全边界

项目采用模块化单体。模块只通过公开应用服务、公开接口或领域事件协作，不跨模块直接访问内部表。身份、租户、角色、数据范围和具体动作由服务端校验；跨租户访问默认拒绝并由反向测试覆盖。

```text
Web / REST / WebSocket
          |
Controller / Gateway
          |
Application Service / Public Port
          |
Repository Port
          |
JDBC Infrastructure -> PostgreSQL
```

可靠消息以数据库序号和 REST 游标同步为准，WebSocket 不作为唯一数据来源。业务事务把实时事件写入 PostgreSQL Outbox，后台中继通过 Redis Pub/Sub 广播到各实例，每个实例只投递自己的本机连接；Redis 故障时事件保留并指数退避重试。外部业务系统只能通过版本化 API、事件或 Webhook 集成，不直接共享数据库。

详细目录与模块边界见 [STRUCTURE.md](STRUCTURE.md)，开发约束见 [AGENTS.md](AGENTS.md)。

## 环境要求

- Windows 10/11 或兼容的开发环境
- JDK 21
- Docker Desktop（Linux containers）
- Git

项目使用 Maven Wrapper，无需全局安装 Maven。本机 `.tools/` 中的工具缓存不会进入版本库，新环境应自行准备 JDK 21。

## 本地启动

1. 启动 PostgreSQL 和 Redis：

   ```powershell
   docker compose up -d --wait
   docker compose ps
   ```

2. 运行全量测试和构建：

   ```powershell
   .\mvnw.cmd verify
   ```

3. 启动服务：

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

4. 访问主要入口：

   | 用途 | 地址 |
   |---|---|
   | 健康检查 | `http://127.0.0.1:8080/actuator/health` |
   | 聊天页面 | `http://127.0.0.1:8080/chat` |
   | 组织管理 | `http://127.0.0.1:8080/admin/organization` |
   | 考勤工作台 | `http://127.0.0.1:8080/attendance` |
   | 企业治理 | `http://127.0.0.1:8080/admin/enterprise` |
   | 平台运营 | `http://127.0.0.1:8080/admin/platform` |
   | 运维安全 | `http://127.0.0.1:8080/admin/operations` |
   | OpenAPI | `http://127.0.0.1:8080/openapi/haochat-v1.yaml` |

本地 `compose.yaml` 中的账号仅用于开发，不得复用于共享、测试或生产环境。不要把数据库、Redis 或当前开发服务直接开放到公网。

更完整的一键启动、停止、审核账号和 IntelliJ 操作见 [运行说明](docs/HAOCHAT_RUN_GUIDE.md)。

Android 构建、模拟器连接和本地 API 地址配置见 [Android 运行说明](docs/ANDROID_RUN_GUIDE.md)。本地 `demo-1` 双角色真机体验、内容发布和权限反向测试见 [Android 演示测试指南](docs/ANDROID_DEMO_TEST_GUIDE.md)。演示账号由受控脚本调用现有 API 创建，密码文件只保存在被 Git 忽略的 `target/user-review/`，不得用于生产。

## 配置

复制 `.env.example` 中的变量到本机安全的环境配置，不要提交 `.env`。常用变量包括：

| 变量 | 用途 |
|---|---|
| `HAOCHAT_DB_URL` | PostgreSQL JDBC 地址 |
| `HAOCHAT_DB_USERNAME` / `HAOCHAT_DB_PASSWORD` | 数据库凭据 |
| `HAOCHAT_REDIS_HOST` / `HAOCHAT_REDIS_PORT` | Redis 地址 |
| `HAOCHAT_INSTANCE_ID` / `HAOCHAT_REALTIME_CHANNEL` | 多实例唯一标识与版本化广播通道 |
| `HAOCHAT_OUTBOX_POLL_DELAY_MS` / `HAOCHAT_OUTBOX_BATCH_SIZE` / `HAOCHAT_OUTBOX_LOCK_DURATION` | Outbox 轮询、批次和租约参数 |
| `HAOCHAT_RATE_LIMIT_ENABLED` / `HAOCHAT_RATE_LIMIT_BACKEND` | API 限流开关与后端 |
| `HAOCHAT_RETENTION_CRON` / `HAOCHAT_RETENTION_ZONE` | 自动留存计划 |
| `HAOCHAT_BOOTSTRAP_TOKEN` | 可选的企业初始化保护令牌 |

## 测试与质量检查

```powershell
.\mvnw.cmd verify
```

该命令执行单元、集成、迁移、架构边界和 JaCoCo 质量检查。涉及数据库的测试需要可用的 Docker 环境；如果 Testcontainers 不可用，必须查看跳过项，不能把跳过视为完整通过。

依赖漏洞审计是独立的联网检查：

```powershell
.\tools\quality\Invoke-DependencyAudit.ps1 -FailOnWarning
```

首次同步 NVD 漏洞库需要在本机安全设置有效的 `HAOCHAT_NVD_API_KEY`。密钥不得写入命令历史、README、日志或版本库。审计未形成结论时，项目不得据此宣称依赖安全已通过。

Android 已生成产物的静态质量与验收资料可集中检查：

```powershell
.\tools\android\Invoke-HaoChatAndroidQualityGates.ps1
```

该入口不重复构建或连接设备，集中执行工具语法、Lint 基线、合并 Manifest、敏感泄漏、本机存储和验收资料六个阶段。全部通过只代表这些开发质量闸门通过，不替代 WorkBuddy 独立产品验收。

## 数据库迁移与回滚

- Flyway 迁移位于 `src/main/resources/db/migration/`，已执行过的迁移不得修改、重命名或覆盖。
- 新变更必须使用下一个连续版本，并同时验证全新数据库和现有版本增量升级。
- 正式回滚依赖升级前备份和经过演练的恢复流程，不通过手工篡改 Flyway 历史完成。
- `docker compose down` 默认保留命名数据卷；不要在未确认数据可删除时使用带 `-v` 的删除操作。

## 项目文档

| 文档 | 用途 |
|---|---|
| [项目结构](STRUCTURE.md) | 模块、表所有权、测试和扩展落点 |
| [项目计划](docs/PROJECT_PLAN_M1.md) | 当前里程碑、交付节奏和完成标准 |
| [运行说明](docs/HAOCHAT_RUN_GUIDE.md) | 启停、健康检查、日志和 IDE 操作 |
| [Android 运行说明](docs/ANDROID_RUN_GUIDE.md) | Android 构建、安装、API 地址和安全边界 |
| [Android 演示测试指南](docs/ANDROID_DEMO_TEST_GUIDE.md) | `demo-1` 真机登录、内容发布、角色与权限测试 |
| [自动编排与审核](docs/HAOCHAT_AUTOMATION_AND_USER_REVIEW.md) | Codex、WorkBuddy 和用户审核流程 |
| [GitHub 发布说明](docs/GITHUB_PUBLISH_GUIDE.md) | 私有仓库上传范围、审阅重点、脚本和回滚 |
| [架构决策](docs/architecture/) | 已接受的架构约束 |
| [验收条件](docs/acceptance/) | 开发前确定的可验证条件 |
| [开发交接](docs/handoffs/) | 实现、测试、迁移和回滚记录 |
| [独立验收报告](docs/reports/) | WorkBuddy 原始验收结论，不追改历史 |
| [安全说明](SECURITY.md) | 漏洞报告和密钥处理要求 |

## 当前限制

- 当前不是生产发布版本，不包含生产 TLS、容量承诺、灾备承诺或合规认证。
- 多实例链路已经具备持久 Outbox、Redis 广播、故障重试和本机去重；生产容量与灾备承诺仍需在候选版阶段实测。
- Android 客户端已完成 EP-12/EP-13、EP-14 及 UX91–UX168 开发闭环；API 34/35 已有运行证据，但 API 26–33 运行兼容、API 26–29 定位 fallback、TalkBack 完整人工听读及文件导出完整人工流程仍待独立验收。Windows 客户端与音视频尚未开始。
- 依赖 CVE 结论取决于有效 NVD API Key 和成功完成的联网审计；许可证仍需在生产候选阶段独立评审。

## 仓库策略

本仓库当前按私有企业项目维护，未授予开源许可证。未经项目所有者明确批准，不得公开、镜像或发布生产环境。
