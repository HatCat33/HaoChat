# HaoChat 项目结构说明

## 1. 文档用途

本文档说明 HaoChat 当前目录、模块职责、依赖边界和后续功能的推荐落点。开发者、Codex 和 WorkBuddy 在新增模块或调整目录前应先阅读本文档。

项目当前采用 Java 21、Spring Boot、Maven Wrapper、PostgreSQL、Redis 和 Flyway，架构形态为模块化单体。业务边界成熟并达到独立扩容条件后再拆分服务，不在早期按功能数量机械拆微服务。

## 2. 根目录

```text
F:\HaoChat
├─ src/                    应用代码、资源和自动化测试
├─ docs/                   计划、架构、验收、交接和审核资料
├─ deploy/private/         私有部署 Compose、固定镜像、离线清单与 Prometheus 声明资产
├─ tools/                  自动编排、审核启动和辅助脚本
├─ .mvn/                   Maven Wrapper 运行文件
├─ .tools/                 项目本机工具，例如项目自带 JDK 21
├─ .codebuddy/             WorkBuddy 验收角色配置
├─ .workbuddy/             WorkBuddy 项目配置
├─ target/                 构建、测试、运行日志和临时审核产物
├─ AGENTS.md               Codex 开发与企业级底线
├─ CODEBUDDY.md            WorkBuddy 独立验收规则
├─ STRUCTURE.md            本项目结构和模块边界说明
├─ README.md               项目简介和快速启动入口
├─ pom.xml                 Maven 依赖、插件和质量规则
├─ compose.yaml            本地 PostgreSQL 与 Redis
├─ mvnw / mvnw.cmd         Maven Wrapper
└─ .env.example            环境变量示例，不存放真实密钥
```

### 2.1 不应提交或直接维护的目录

- `target/`：构建、测试报告、审核账号和运行日志，可重新生成，不属于源代码。
- `.idea/`：开发机 IDE 状态，不作为业务事实来源。
- `.tools/`：本机工具缓存，不作为应用模块。
- `.git/`：Git 内部数据，不通过脚本或业务代码修改。

## 3. 应用代码

```text
src
├─ main
│  ├─ java/com/haochat
│  │  ├─ HaoChatApplication.java
│  │  ├─ identity/
│  │  ├─ organization/
│  │  ├─ messaging/
│  │  ├─ group/
│  │  ├─ collaboration/
│  │  ├─ file/
│  │  ├─ notification/
│  │  ├─ approval/
│  │  ├─ attendance/
│  │  ├─ governance/
│  │  ├─ rtc/
│  │  ├─ integration/
│  │  ├─ security/
│  │  ├─ shared/
│  │  └─ system/
│  │     └─ operations/    启动配置医生、健康状态与低基数运维指标
│  └─ resources
│     ├─ application.yml
│     ├─ db/migration/
│     └─ static/
└─ test
   └─ java/com/haochat
      ├─ architecture/
      ├─ identity/
      ├─ organization/
      ├─ messaging/
      ├─ group/
      ├─ collaboration/
      ├─ file/
      ├─ approval/
      ├─ attendance/
      ├─ governance/
      ├─ rtc/
      ├─ integration/
      ├─ migration/
      └─ shared/
```

各业务模块当前采用稳定抽象 Service 端口与 `infrastructure` 数据访问实现。Controller 和模块间调用只依赖端口，JDBC 实现反向继承端口并由 Spring 注入；业务包禁止依赖基础设施包。Controller/Service 不包含 JDBC 或 SQL；显式 SQL 仅允许位于模块基础设施和 Flyway。复杂查询保留显式 SQL，以可读性和数据库能力为准，不强制套用通用 ORM。

### 3.1 当前模块

| 包 | 职责 | 当前主要入口 |
|---|---|---|
| `com.haochat.identity` | 租户身份、账号、密码登录、访问/刷新令牌、退出、锁定、停用和当前调用人上下文 | `IdentityController`、`IdentityService`、`AuthTokenFilter` |
| `com.haochat.organization` | 部门、岗位、内部/外部/访客成员目录、常用联系人、外部联系人黑名单、角色、数据范围、业务空间/区域/独立成员资格与加入审批、组织授权和组织审计 | `OrganizationController`、`OrganizationService`、`OrganizationAuthorizer` |
| `com.haochat.messaging` | 单聊会话、可靠文本/文件/语音消息、按用户语音已听状态、未读已读、离线同步、实时连接票据、事务 Outbox、Redis 跨实例广播和本机 WebSocket 投递 | `DirectMessagingController`、`DirectMessagingService`、`RealtimePublisher`、`RealtimeOutboxRelay`、`MessagingRealtimeGateway` |
| `com.haochat.group` | 群生命周期、普通/部门/项目/业务空间群类型、企业群模板、成员和角色权限、可靠文本/文件/语音消息、群投票、定位签到、资料收集、未读已读与离线补偿 | `GroupController`、`GroupService` |
| `com.haochat.collaboration` | 引用、收藏、编辑留痕、撤回、转发、重要消息确认和统一搜索 | `MessageCollaborationController`、`MessageForwardController` |
| `com.haochat.file` | 安全文件消息、企业文档中心、原生富文本/基础表格、不可变版本/草稿/冲突、文件夹/模板、生命周期、细粒度授权与默认关闭的外部 Office 适配边界 | `SecureFileController`、`DocumentCollaborationController`、`SecureFileService`、`DocumentCollaborationService` |
| `com.haochat.notification` | 应用内通知、未读状态、消息协作提醒，以及用户免打扰、正文预览与降噪偏好 | `NotificationController`、`NotificationService`、`NotificationPreferenceService`、`NotificationPreferenceRepository` |
| `com.haochat.approval` | 审批定义、版本、实例、待办、会签、转交、加签、退回、撤回、催办、敏感附件和审批轨迹 | `ApprovalController`、`ApprovalService`、`approval.api` |
| `com.haochat.attendance` | 固定班/排班/弹性班、日历、原始打卡、结果纠正、假期余额、请假/补卡联动和受控报表导出 | `AttendanceController`、`AttendanceService`、`AttendanceWorkflowService`、`AttendanceReportService` |
| `com.haochat.governance` | 企业管理、平台运营、运维安全的独立权限域；灰度开关、租户状态、审计、风险告警、临时接管、治理角色和可信设备约束的移动只读投影 | `EnterpriseAdminController`、`PlatformAdminController`、`OperationsAdminController`、`GovernanceService` |
| `com.haochat.rtc` | 一对一音视频媒体就绪、群会议/参与者/媒体会话控制面、单调版本/可靠事件、租户策略、质量/失败审计及供应商中立媒体/屏幕共享边界；默认关闭且外部能力 fail closed | `RtcCallController`、`RtcMeetingController`、`RtcCallService`、`RtcMeetingService`、`RtcMediaAdapter`、`RtcMeetingMediaAdapter` |
| `com.haochat.integration` | 租户隔离的开放应用/凭据、机器认证与 scope/IP/限流、签名 Webhook 投递/重试/死信/重放、受控文本机器人安装/发送、脱敏审计和无 secret 的移动运维计数投影 | `OpenPlatformAdminController`、`OpenPlatformTokenController`、`OpenPlatformBotController`、`OpenPlatformService`、`WebhookDispatcher`、`OpenPlatformOperationsProjection` |
| `com.haochat.security` | Spring Security 过滤链和跨模块安全装配 | `SecurityConfig` |
| `com.haochat.shared.api` | 请求 ID、统一错误结构、字段校验错误和全局异常转换 | `RequestIdFilter`、`GlobalExceptionHandler` |
| `com.haochat.system.api` | 系统级技术探针和基础接口 | `EchoController` |
| `com.haochat.system.operations` | 脱敏启动前配置医生、startup/storage health、依赖与 API/备份运维指标，以及低基数移动 readiness 投影；不拥有业务表 | `ConfigurationDoctor`、`StartupStateHealthIndicator`、`OperationsMetrics`、`OperationsMobileProjection` |

`HaoChatApplication.java` 是服务端唯一启动入口。当前 Web 页面由 Spring Boot 静态资源提供，没有独立 Node.js 前端工程。

### 3.2 当前页面和实时入口

| 入口 | 位置 | 用途 |
|---|---|---|
| `/chat` | `src/main/resources/static/chat/index.html` | 企业成员登录、单聊和群聊内测页面 |
| `/admin/organization` | `src/main/resources/static/admin/organization.html` | 组织、成员与业务空间管理技术内测页面 |
| `/attendance` | `src/main/resources/static/attendance/index.html` | 成员请假、补卡、余额与报表，以及管理员考勤配置和导出工作台 |
| `/admin/enterprise` | `src/main/resources/static/admin/governance.html` | 当前企业管理入口 |
| `/admin/platform` | `src/main/resources/static/admin/governance.html` | 跨企业平台运营入口 |
| `/admin/operations` | `src/main/resources/static/admin/governance.html` | 运维安全、告警和审计入口 |
| `/admin/open-platform.html` | `src/main/resources/static/admin/open-platform.html` | 企业管理员开放应用、Webhook、机器人与只读审计配置入口 |
| `/ws/chat?ticket=...` | `MessagingWebSocketConfig` | 使用短期一次性票据建立实时消息连接 |
| `/actuator/health` | Spring Boot Actuator | 健康检查 |

访问令牌不得放入 WebSocket URL。实时连接只使用一次性短期票据；可靠消息以数据库序号和 REST 游标同步为准，WebSocket 不作为唯一数据来源。

实时事件由 `messaging.api.RealtimePublisher` 公开端口接收，并与业务数据在同一事务写入 `realtime_outbox_events`。中继使用 `FOR UPDATE SKIP LOCKED`、有限租约和指数退避安全抢占事件，成功广播 Redis 后才标记发布；各实例订阅版本化通道并按事件 ID 去重，再由 `MessagingRealtimeGateway` 仅向租户和用户都匹配的本机连接发送。群聊、通知等模块只依赖公开端口，不访问 Outbox 表。

## 4. 模块边界

### 4.1 基本规则

1. 模块只通过公开应用服务、公开接口或领域事件协作。
2. 禁止一个业务模块直接查询或修改另一个业务模块的内部表。
3. 身份、租户、角色、数据范围和具体动作必须由服务端校验，页面隐藏不是权限控制。
4. 跨租户对象统一返回不可见或拒绝，不泄露对象是否存在。
5. 共享模块只放稳定的技术能力，不放某个业务模块的领域规则。
6. 模块间需要异步解耦时使用明确事件；事件必须包含版本、租户、幂等键和追踪信息。
7. 外部系统只能通过版本化 API、事件或 Webhook 接入，不直接访问 HaoChat 数据库。

### 4.2 推荐的模块内部结构

模块变大后按下面结构演进；小模块不必为了形式创建空目录：

```text
feature/
├─ api/             对其他模块稳定公开的接口和数据类型
├─ application/     用例编排、事务边界和应用服务
├─ domain/          实体、值对象、领域规则和领域事件
├─ infrastructure/  数据库、缓存、对象存储和外部适配实现
└─ web/             HTTP/WebSocket 控制器和请求响应模型
```

`api` 不得依赖其他模块的 `internal` 或 `infrastructure`。当前 `ModuleBoundariesTest` 提供基础依赖检查；新增模块时必须同步增强边界测试，而不是只依赖代码评审。

## 5. 数据库与迁移

迁移文件位于 `src/main/resources/db/migration/`，由 Flyway 按版本顺序执行：

| 版本 | 归属 |
|---|---|
| `V1__initialize_platform_schema.sql` | 平台基础表 |
| `V2__tenant_identity_security.sql` | 租户、身份和账号安全 |
| `V3__organization_rbac.sql` | 组织、角色和数据范围 |
| `V4__direct_messaging.sql` | 单聊会话、消息、成员游标和实时票据 |
| `V5__group_messaging.sql` | 群、群成员、群角色、群消息和成员已读游标 |
| `V6__group_governance_and_conversation_preferences.sql` | 群治理、公告、禁言和会话偏好 |
| `V7__secure_file_messages.sql` | 安全文件消息、动作权限和访问审计 |
| `V8__file_lifecycle_and_permissions.sql` | 文件版本、目录、删除恢复、分享和细分权限 |
| `V9__device_and_account_lifecycle.sql` | 登录设备、风险状态、远程退出和账号生命周期 |
| `V10__message_collaboration.sql` | 引用、收藏、编辑、撤回、转发、确认、搜索和通知 |
| `V11__session_visibility_and_audit_context.sql` | 会话可见性与审计上下文 |
| `V12__approval_definition_and_runtime.sql` 至 `V17__approval_sensitive_attachments.sql` | 审批定义、运行态、轨迹顺序、扩展动作、会签和敏感附件 |
| `V18__attendance_fixed_shift_groups.sql` 至 `V24__attendance_leave_requests_and_reports.sql` | 班次、考勤组、打卡、日历、排班/弹性班、纠正、请假余额和报表 |
| `V25__enterprise_governance.sql` | 三类治理后台、功能开关、治理角色、告警和临时接管 |
| `V26__risk_alert_evidence.sql` | 风险告警证据去重和可追溯关联 |
| `V27__identity_public_projections.sql` | 身份/租户跨模块稳定只读投影，不暴露密码或令牌字段 |
| `V28__enterprise_hardening.sql` | 自动留存运行状态、调度幂等和失败码 |
| `V29__realtime_transactional_outbox.sql` | 多实例实时事件持久 Outbox、幂等、租约、重试和索引 |
| `V30__external_contacts_and_group_templates.sql` | 内外部/访客成员分类、联系人偏好与黑名单、四类企业群及群模板策略快照 |
| `V31__notification_and_screen_privacy_policies.sql` | 用户通知免打扰/降噪偏好、企业通知正文预览、敏感页面截图保护与动态水印策略 |
| `V32__business_spaces.sql` | 业务空间、下级区域、独立空间角色、成员资格与加入审批事实 |
| `V33__group_polls.sql` | 群投票、选项、成员当前选择、截止和关闭状态 |
| `V34__group_check_ins.sql` | 群定位签到、时间/范围校验、补签事实和审批状态 |
| `V35__group_collection_tasks.sql` | 群资料收集任务、字段要求、本人提交、完成统计和关闭状态 |
| `V36__identity_invitation_and_verification_login.sql` | 企业登录策略、邀请次数/撤销和邮箱/手机验证码挑战 |
| `V37__voice_messages_and_rtc_foundation.sql` | 单聊/群聊 `VOICE` 类型、1–60 秒时长约束和按用户语音已听事实；RTC 只落代码契约，不创建可连接媒体会话 |
| `V38__one_to_one_rtc_calls.sql` | 一对一语音呼叫策略、呼叫/参与者/命令/事件、短期信令、版本/幂等/租户约束和审计查询索引 |
| `V39__rtc_media_readiness.sql` | 一对一音频/视频策略、弱网音频优先与无内容质量遥测 |
| `V40__rtc_group_meetings.sql` | 群会议策略、参与者/角色、幂等命令、单调事件和供应商中立媒体会话 |
| `V41__enterprise_document_collaboration.sql` | 文档中心、原生结构化版本/草稿/模板/文件夹/收藏、授权主体与高风险生命周期 |
| `V42__enterprise_open_platform.sql` | 开放应用/强哈希凭据/短期机器令牌、Webhook 投递/attempt/死信、受控 BOT 身份/安装/幂等与开放平台审计 |
| `V43__mobile_admin_idempotency.sql` | 移动成员生命周期、本租户 RTC 策略与风险告警处置高风险命令的租户/操作者幂等预留、请求指纹和完成状态 |
| `V44__group_poll_result_visibility.sql` | 群投票结果 ALWAYS / AFTER_VOTE / AFTER_CLOSE 规则，旧记录默认 ALWAYS；新增 v2 受限创建入口防止旧节点忽略规则 |

新增迁移必须使用下一个连续版本，已经执行过的迁移不得修改、重命名或覆盖。生产回滚使用升级前备份和经过演练的恢复流程，不手工篡改 Flyway 历史。

### 5.1 表所有权与公开读取

| 所有者 | 私有表/表族 | 其他模块允许的入口 |
|---|---|---|
| `identity` | `users`、`tenants`、会话、设备、邀请、账号交接、`identity_lifecycle_commands` | `identity_user_projection`、`identity_tenant_projection`、`IdentityAdministration` |
| `organization` | `departments`、`department_memberships`、岗位、组织角色和授权、业务空间/区域/成员/申请 | `OrganizationAuthorizer`、`OrganizationReportingScope`、`OrganizationService` |
| `collaboration` | `tenant_message_policies`、保留策略运行、协作数据 | `MessagePolicyReader` 与消息协作公开 API |
| `notification` | 应用内通知、用户通知偏好和未读状态 | `NotificationService`、`NotificationPreferenceRepository`；JDBC/SQL 仅位于 `notification.infrastructure.JdbcNotificationPreferenceRepository` |
| `integration` | `open_platform_*` 应用、凭据、令牌、Webhook、机器人和审计表族 | `OpenPlatformService`；机器人只通过 identity/messaging/group 公开端口协作 |
| `rtc` | `rtc_*` 通话、会议、媒体就绪、质量、命令与策略表族（含 `rtc_tenant_policy_commands`） | `RtcCallService`、`RtcMeetingService` 与供应商中立媒体端口 |
| `governance` | 治理角色、风险告警、临时访问、特性开关与 `governance_alert_commands` | `GovernanceService` 与版本化治理 API |
| `shared.audit` | `audit_events` | `AuditLogPort`、`AuditQueryPort` |
| 其他业务模块 | 各自迁移创建的消息、群聊、文件、审批、考勤、治理表族 | 各模块公开 API/端口；不得跨模块直接写表 |

跨模块读取默认通过 Java 端口；身份/租户属于高频基础投影，使用只读数据库视图隔离物理表结构。架构测试会扫描物理表引用，防止后续代码重新跨界。

### 5.2 表或字段变更标准流程

1. 新增下一个 Flyway 迁移，禁止修改已经发布的迁移。
2. 由表 owner 先提供兼容变化；涉及身份字段时同步维护稳定投影。
3. 更新 owner 的 Repository/基础设施映射，跨模块调用方保持使用公开端口。
4. 增加迁移结构、映射、权限、租户隔离和旧数据兼容测试。
5. 从空库执行全部迁移，并在既有版本数据库演练增量升级。
6. 全量 `mvnw.cmd verify`，再执行三账号浏览器和受影响工作区回归。
7. 回滚以升级前备份和恢复演练为准；不可逆数据迁移必须采用扩展—迁移—收缩的多版本步骤。

## 6. 测试结构

| 测试目录 | 覆盖内容 |
|---|---|
| `architecture/` | 包依赖和模块边界 |
| `identity/` | 登录、令牌、锁定、停用和租户隔离 |
| `organization/` | 组织、RBAC、数据范围、业务空间生命周期、HTTP 与页面 |
| `messaging/` | 消息幂等、顺序、离线同步、WebSocket 和页面安全 |
| `group/` | 群生命周期、角色权限、群消息可靠性、群投票、定位签到、资料收集、HTTP 与实时推送 |
| `collaboration/` | 消息协作、转发、搜索、通知和审计 |
| `file/` | 文件动作权限、版本、生命周期、跨租户和安全访问 |
| `approval/` | 审批定义、运行态、扩展动作、附件权限和业务联动 |
| `attendance/` | 班次、日历、打卡、纠正、请假/补卡、报表和导出 |
| `governance/` | 三类后台权限、开关、租户状态、角色管理、风险告警和审计 |
| `rtc/` | 一对一音视频和群会议状态机、幂等/版本/乱序/多设备/容量/跨租户、质量遥测、媒体/屏幕共享 fail closed 和 V37→V40 迁移 |
| `integration/` | 应用/凭据、机器/人类身份分离、scope/IP/双层限流、Webhook 签名/SSRF/重试/死信/重放、机器人安装/幂等/移除和审计脱敏 |
| `file/` | 安全文件与文档中心的逐动作权限、原生版本/冲突/授权/批量部分成功、高风险删除、外部 Office fail closed 和 V40→V41 迁移 |
| `migration/` | 全新数据库的 Flyway 迁移 |
| `security/` | API 默认认证、身份上下文、限流及安全响应头反向测试 |
| `shared/api/` | 请求 ID、错误结构和 HTTP 边界 |
| `system/operations/` | 配置医生稳定状态/退出码/脱敏、显式依赖边界与低基数指标 |

业务功能至少应覆盖正常流程、无权限、跨租户、非法输入和关键失败场景。数据库、并发或网络行为优先使用集成测试验证；完整交付前统一运行：

```powershell
.\mvnw.cmd verify
```

项目要求 Java 21。手工运行前应按 `docs/HAOCHAT_RUN_GUIDE.md` 设置项目自带 JDK，或使用审核启动脚本。

## 7. 文档与交付资料

| 位置 | 权责 |
|---|---|
| `docs/PROJECT_PLAN_M1.md` | 当前执行计划；与需求目录的用户查看版保持完全一致 |
| `docs/architecture/` | 已接受的架构决策 |
| `docs/acceptance/` | 开发前确定的可验证验收条件 |
| `docs/handoffs/` | Codex 完成开发后生成的交接单 |
| `docs/reports/` | WorkBuddy 独立验收报告；Codex 不修改历史结论 |
| `docs/user-reviews/` | 用户审核记录；已有记录不得修改或删除 |
| `docs/SESSION_HANDOFF.md` | 最新会话状态和下一步，只保留一份最新交接 |
| `docs/HAOCHAT_RUN_GUIDE.md` | 项目启动、停止、日志和 IDEA 操作 |
| `docs/ANDROID_RUN_GUIDE.md` | Android 构建、安装、联调与安全边界 |
| `docs/ANDROID_COMPATIBILITY_MATRIX.md` | Android API 26–35 能力差异与可执行复验 |
| `docs/HAOCHAT_AUTOMATION_AND_USER_REVIEW.md` | Codex、WorkBuddy 和用户审核编排 |

## 7.1 Android 客户端

本阶段 UI 复刻与交接：`docs/acceptance/HC-ANDROID-UI-REPLICA-001.md`、`docs/handoffs/HC-ANDROID-UI-REPLICA-001-development.md`。

```text
clients/android
├─ app/         Android 平台壳、Compose UI、API/WebSocket 适配、安全存储和设备身份
└─ core-sync/   不依赖 Android 的有序游标、去重和重连退避核心
```

`app/src/main/kotlin/com/haochat/mobile/` 的移动业务边界（HC-CORE-QUALITY-002 / HC-NIGHT-20261217-18-PRODUCT）：

| 文件/模块 | 职责 |
|---|---|
| `messaging/MessageDelivery.kt` | 单聊/群聊待发命令、最小会话索引和近期消息快照；消息顺序与权威水位由 `core-sync` 管理 |
| `messaging/TimelinePolicy.kt` | 真实可读条件、订正/撤回修订批次和快照失效；不负责网络和 UI |
| `messaging/MessageHistory.kt` / `MessageDiscovery.kt` | 限定会话的历史窗口与检索、任务取消和返回校验；历史窗口不写最近消息快照或已读水位 |
| `office/OfficeController.kt` / `OfficeSections.kt` | 审批、考勤分区加载和命令回执、月份与选择隔离；局部失败不自动重放写命令 |
| `office/AdminActions.kt` | 管理操作前置条件、成员/设备/告警状态与本页筛选；不授予权限 |
| `office/EnterpriseSections.kt` | 企业管理概览授权后最多并发读取四区；部分不可用时清理旧值，身份或授权异常整体失败 |
| `storage/PrivateWorkspace.kt` | Keystore 加密的短期私有记录，负责租户、账号、有效期、退出清理，不存媒体文件或登录凭据 |
| `document/DocumentEditing.kt` / `DocumentEditorController.kt` | 文档权限映射、单元格和段落转换、本地/云草稿、串行保存和修订确认；不代替服务端鉴权 |
| `document/DraftReconciliation.kt` | 区分未知、确认无草稿、已确认草稿；同账号设备冲突、恢复快照与本机写入结果 |
| `document/DocumentCatalog.kt` / `DocumentCenterController.kt` | 目录资源分区读取、目标范围与动作验证、列表筛选及写入回执隔离；不覆盖首页组织数据 |
| `document/DocumentHistory.kt` / `DocumentStructure.kt` | 本机撤销重做、显式冲突处理及段落行列操作；不复制权限和写入标识 |
| `network/SectionLoader.kt` | 独立区块加载、取消和 401 传播，多个公告入口共用并发上限 |
| `notification/NotificationSyncWorker.kt` | 账号隔离的通知投递、去重与单次打开校验；业务资源仍需在线重新授权 |
| `notification/NotificationRouting.kt` | 群提及资源标识校验，按当前成员授权打开只读定位或回退查找 |
| `media/RtcDeviceChecks.kt` / `RtcMediaEngine.kt` | 设备权限、网络类型、媒体可用性和指定通话连接判定，独立于呼叫信令 |

`app/src/main/kotlin/com/haochat/mobile/ui/` 按页面与展示职责拆分：

| 文件/模块 | 职责 |
|---|---|
| `ChatComposer.kt` / `ChatHeaderActions.kt` / `VoiceDraftDialog.kt` | 输入选区、表情和聊天工具、通话/会议入口与录音试听 |
| `MessageHistoryScreen.kt` / `MessageDiscoveryScreen.kt` | 只读记录、定位原点与返回、收藏和范围查找 |
| `DocumentStructureEditor.kt` / `DocumentReviewScreen.kt` | 结构化编辑、按原始序号查找、版本只读查看与冲突处理确认 |
| `LoginChoices.kt` | 当前企业允许的密码、邮箱与手机登录选项；无策略时走原密码路径，不能替代服务端检查 |
| `EventTime.kt` | 事件时间按设备时区显示；审计保留偏移，业务日不按 UTC 换算 |
| `OfficeFeedback.kt` | 审批、考勤局部错误、在途提示及提交回执 |
| `HaoChatApp.kt` | 应用壳、登录入口、主页栏目路由和栏目标题；不得承载业务详情页或通用视觉组件 |
| `HaoChatDesignSystem.kt` | 主题无关的尺寸、状态、标题、摘要卡、头像、空状态、资料行和自适应主导航组件 |
| `ConversationScreen.kt` / `ConversationPresentation.kt` | 会话首页、五类筛选、会话排序、状态标签和空状态展示 |
| `ChatScreen.kt` / `ChatComponents.kt` / `ChatPresentation.kt` / `VoiceMessagePresentation.kt` | 单聊/群聊头部、消息列表、消息卡、输入区、快捷工具、提及、协作动作、转发、引用、管理员受控重要通知，以及文件/语音消息展示与纯展示规则 |
| `GroupPollScreen.kt` / `GroupCheckInScreen.kt` / `GroupCollectionScreen.kt` | 群投票、群定位签到与群资料收集；定位用途确认、时间/范围签到、补签审批、字段要求、本人材料和管理员完成统计展示 |
| `MessageCollaborationPresentation.kt` / `ReplyPresentation.kt` | 消息动作、状态、结构化提及、回复引用定位与可访问性纯展示规则 |
| `MessageDiscoveryScreen.kt` | 企业消息搜索、当前会话范围、收藏、分类和原消息安全定位 |
| `HomeHeaderPresentation.kt` | 手机端企业消息头部的企业名、本人身份、连接状态和顶部动作纯展示模型 |
| `FileMessagePresentation.kt` | 聊天受控文件的类型、大小、版本、动作权限和读屏文案纯展示模型 |
| `DirectoryScreen.kt` / `DirectoryPresentation.kt` | 企业通讯录、组织树、成员资料和目录展示模型 |
| `WorkbenchScreen.kt` / `WorkspacePresentationModels.kt` | 工作台入口、跨业务摘要和复用的展示数据结构 |
| `ProfileScreen.kt` / `DeviceSecurityScreen.kt` | 本人企业身份、主题偏好、会话和设备安全操作 |
| `AdminWorkspaceScreen.kt` | 企业、平台、运维、安全四个移动管理域；可信设备、原因/确认词、只读元数据与手机/宽屏布局边界 |
| `ApprovalCenterScreen.kt` | 审批队列、申请提交、详情、轨迹和既有授权动作编排 |
| `AttendanceCenterScreen.kt` | 今日考勤、月历、请假/补卡申请与结果展示 |
| `FileLibraryScreen.kt` / `DocumentCenterScreen.kt` | 受控文件库，以及 Android-first 文档中心、服务端授权搜索、授权群/业务空间选择、个人文件夹、原生模板、富文本/基础表格、草稿、冲突、版本和生命周期操作 |
| `RtcPreflightDialog.kt` / `RtcCallScreen.kt` / `RtcCallHistoryScreen.kt` / `RtcMeetingScreen.kt` | 通话前设备/权限/网络检查、音视频意图、来电/历史/路由/弱网/生命周期，以及群会议大厅、成员网格、主持治理、屏幕共享和录制同意边界；未配置媒体引擎时明确拒绝 |
| `NotificationCenterScreen.kt` / `AnnouncementCenterScreen.kt` | 应用内通知、群公告筛选、摘要和确认操作 |
| `FileTransferSupport.kt` | 聊天、审批附件和文件库共用的文件名读取、上传/预览/下载大小边界和受控缓存预览 |
| `media/VoiceMessageMediaController.kt` | Android 系统 AAC/MPEG-4 录音、单播放器互斥、私有草稿/播放缓存和 24 小时/50 MB 清理；不授予服务端文件权限 |
| `media/RtcCallAudioController.kt` / `RtcProximityController.kt` / `RtcMediaEngine.kt` | 通话音频焦点、听筒/扬声器/有线/蓝牙路由、真实连接后的接近传感器边界，以及供应商中立媒体端口；不包含服务端授权或长期媒体凭据 |
| `ui/RtcCallScreen.kt` | 呼出、来电、连接、通话、重连、结束/失败状态；媒体未配置时明确安全拒绝 |

`app/src/debug/kotlin/com/haochat/mobile/ui/` 保存仅供 Android Studio 使用的 Compose Preview。认证、核心导航、协作中心、群协作、安全页面和暗色主题预览按领域拆分，统一复用 `PreviewComponents.kt`；这些固定脱敏场景不连接 `MainViewModel`、网络、数据库或真实账户，也不会进入 Release 包。打开和维护方式见 `docs/ANDROID_COMPOSE_PREVIEW_GUIDE.md`。

页面模块只能调用 `MainViewModel` 的公开意图方法和展示模型，不直接访问网络、数据库或其他模块内部实现。文件权限仍由服务端逐动作授权；`FileTransferSupport.kt` 只负责本机流量边界和受控文件打开，不授予任何业务权限。

`core-sync` 不得依赖 Activity、Android 存储或具体网络库，以保留未来 iOS/桌面适配边界。`app` 只能通过现有版本化 REST/WebSocket 契约访问服务端，不直连数据库。访问令牌不得进入 URL；本机长期凭据必须由 Android Keystore 加密。

需求事实来源位于：

```text
C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件
```

原始需求文件和图片只读保留。最新版需求工作簿是业务范围依据；项目计划变更时必须同步更新两个位置的计划文件并校验 SHA-256 一致。

## 8. 工具目录

```text
tools
├─ automation/
│  ├─ Register-HaoChatCodexTasks.ps1   注册/更新 Windows 定时任务
│  ├─ Invoke-HaoChatCodex.ps1          无人值守调用 Codex
│  └─ codex-orchestrator-prompt.md      自动编排状态机和交付容量规则
├─ android/
│  ├─ Export-HaoChatIterationScreenshot.ps1   仅当前台为 HaoChat 时导出迭代截图、设备/版本清单和截图说明
│  ├─ Assert-HaoChatScreenshot.ps1           转存前 PNG 签名、完整性、解码与应用区域纯色抽检
│  ├─ Test-HaoChatScreenshotRegression.ps1    只读检查既有彩色截图、纯色截屏与错误格式
│  ├─ Test-HaoChatPartialLoggingRegression.ps1 缺 Release 仍阻塞、源码违规优先失败且命中值脱敏
│  ├─ Resolve-HaoChatDeliveryIds.ps1           解析本批标题、旧 UX 编号和正式验收/重验声明
│  ├─ Test-HaoChatDeliveryIdsRegression.ps1    索引边界、结论歧义、模板排除的无设备测试
│  ├─ Test-HaoChatMediaManifestRegression.ps1  媒体权限和硬件兼容性正反例
│  ├─ Invoke-HaoChatAndroidCompatibility.ps1   API 26–35 安装、启动和日志兼容巡检
│  ├─ Invoke-HaoChatAdaptiveSmoke.ps1           尺寸、方向、字体和无障碍自适应矩阵
│  ├─ Invoke-HaoChatTalkBackProbe.ps1           仅模拟器 TalkBack 运行环境探测
│  ├─ Invoke-HaoChatAndroidQualityGates.ps1     Android 静态质量与验收资料总入口
│  └─ Test-HaoChatAndroid*.ps1                  Lint、Manifest、敏感泄漏、存储和资料闸门
├─ review/
   ├─ Start-HaoChatReview.ps1           测试、构建并启动审核环境
   ├─ Test-HaoChatReviewEvidence.ps1    离线检查启动日志、诊断与 Maven 证据路径，不启动服务
   ├─ Stop-HaoChatReview.ps1            停止审核环境
   ├─ Initialize-HaoChatDemoTenant.ps1  通过受控 API 创建/复用本地 demo-1 双角色企业
   ├─ Set-HaoChatUserReview.ps1         记录用户通过/返工/调整
   └─ Verify-HaoChatThreeAccountBrowser.mjs  三账号真实 Chrome 与手机宽度主流程验收
├─ quality/
│  └─ Invoke-DependencyAudit.ps1       联网执行依赖漏洞审计并保留证据
└─ operations/
   ├─ Test-HaoChatPrivateConfiguration.ps1   仓库外配置/秘密与 Compose fail-closed 校验
   ├─ Export/Import-HaoChatOfflineImages.ps1 固定镜像导出、校验和离线导入
   ├─ Backup/Restore-HaoChatPrivate*.ps1     PostgreSQL+本地文件演练备份恢复
   ├─ New/Initialize-HaoChatPrivateDrill*.ps1 隔离资源和测试租户初始化
   ├─ Invoke-HaoChatBoundedLoad.mjs           仅 loopback 的有界非生产负载
   └─ Test-HaoChatOperationsAssets.ps1        V1-V44、脚本及 YAML/JSON 静态门槛
```

脚本不得写入真实生产密钥。审核脚本生成的随机体验账号或固定本地演示企业账号使用旧 `target/user-review/` 位置，不得提交或对外发送；初始化必须调用公开 API，不得用脚本绕过服务端直接写库。审核脚本输出、测试报告和 JVM 诊断在 `F:\HaoChat-LocalData\user-review`。Android 质量闸门默认使用外置 `F:\HaoChat-LocalData\test-results`，可指定证据目录。PASS/FAIL/BLOCKED 必须保持可区分，资料完整性 PASS 不等于产品验收 PASS。

## 9. 已落地边界与后续模块落点

文件/企业文档、通知、审批、考勤、治理、一对一音视频就绪、群会议控制面和企业开放平台基础已经落地，职责以第 3 节当前模块为准。EP-18 私有部署参考资产、配置医生、运维指标与隔离备份恢复工具位于 `deploy/private`、`system.operations` 和 `tools/operations`；本轮 V43 仅追加移动高风险管理命令幂等事实，不改写 V1–V42。真实音视频/屏幕共享端到端仍依赖公网 TURN/TLS、网络资源和经审计的 Android/会议媒体引擎；高保真 Office 仍依赖经审计的 ONLYOFFICE/Collabora 类外部服务；公网 Webhook 仍依赖生产 DNS/TLS、可信 CA 和受控出口验证。私有部署资产为 `CODE_READY/LOCALLY_REHEARSED`，不代表生产批准或候选版冻结。

`group` 通过 `messaging.api.RealtimePublisher` 使用实时发布能力，不依赖 WebSocket 实现；群成员资格、角色和群消息表由 `group` 自己维护，两者不能互相直接修改内部表。

文件权限必须把查看元数据、预览、下载、编辑、上传版本、重命名、移动、复制、站内转发、外部分享、删除、恢复、彻底删除和授权分别建模，不能用一个“可访问”布尔值代替。

### 9.1 本批移动协作入口（HC-NIGHT-20261218-19-PRODUCT）

Android `files/FileLibraryController.kt` 和 `FileWorkspaceState.kt` 管理文件列表、详情、历史与写入回执的独立状态和归属。`group/GroupWorkspace.kt` 管理投票、签到、资料收集的账号/群/访问生命周期；`ui/GroupWorkspaceScaffold.kt` 提供反馈壳，具体页面保留各自交互。`location/SingleLocation.kt` 只执行当前用途的前台定位，`LocationSample.kt` 负责坐标/时间/精度策略。`group/PollRules.kt`、`ui/GroupDeadlinePicker.kt` 负责投票创建草稿与截止安排。真实组件 Preview 位于 debug 源集 `ui/GroupAndFileLivePreviews.kt`，不连接真实服务。

服务端投票读取仍为 v1；`GroupPollController` 的 `/api/v2/groups/{groupId}/polls` 仅用于规则明确的创建，继续调用 group 模块公开服务和同一授权/审计。v1/v2 创建共享限流额度；新客户端只在 ALWAYS 下使用 v1，受限规则遇到旧节点不降级重试。隐藏时选项 voteCount 显式 null；具体升级和隐私回退限制见本批运行说明。

`file.infrastructure.LocalFileWriter` 负责当前事务新写文件的临时对象、目标保留和回滚清理，不处理业务授权、不扫描已有存储。`JdbcSecureFileService` 在同一文件行锁内重新授权、生成不可变版本并更新当前指针；会话多文件撤权按 ID 顺序锁定。文件读取仍经公开文件端口，不能由其他模块直读存储。

`location/ForegroundLocationRequest.kt` 绑定权限回调与当前前台用途，切群/页面销毁/ON_STOP 取消。`group/CollectionRules.kt` 管理已有四种字段类型、期限与可见结果投影；`ui/CollectionTaskEditor.kt`、`CollectionSubmissionForm.kt`、`CollectionResultsSheet.kt` 分离管理员创建、成员填写与只读材料查看。详细操作及安全回退见 `docs/GROUP_AND_FILE_COLLABORATION_GUIDE.md`。

`files/VersionComparison.kt` 和 `ui/FileVersionComparison.kt` 仅比较已授权版本元数据；`group/CheckInRules.kt`、`ui/CheckInTaskEditor.kt`、`CheckInManagementSheet.kt` 分离签到时间安排、本人补签资格和管理员确认。客户端管理投影解析在 canManage 缺省/false 时剔除名单和管理坐标。`group/GroupSummaryController.kt` 与 `ui/GroupWorkspaceQuickBar.kt` 提供群聊轻量协作入口，后端 `group.infrastructure.GroupWorkspaceReader` 仅从 group 自有表计算进行中/本人未处理数量及优先链接，不能把成员材料带入聊天快捷栏。

`group/GroupTaskRules.kt` 与 `ui/GroupTaskFilters.kt` 负责已授权任务的本机检索、时间边界与筛选，不承担服务端授权。`group/GroupManagementController.kt` 统一现有群管理命令的页面归属、单飞与读取回执；`ui/GroupInfoScreen.kt` 为真实详情入口，`GroupCenterScreen.kt` 保留创建/邀请/治理弹窗及展示规则，`GroupManagementFeedback.kt` 处理独立状态反馈。

`network/RequestSessionScopes.kt` 保存当前 HTTP 调用的内存会话归属，只允许同一归属内的合法刷新推进凭据；`HaoChatApi` 的 JSON、Multipart、票据和流式内容路径共享此边界。`security/SecureSessionStore.kt` 继续使用原 AES-GCM/Keystore 格式，条件更新/清理采用跨实例进程锁；流复制只比较已验证的加密记录版本，新的调用仍重新解密，不在磁盘保存明文凭据。

`group/GroupCandidatesController.kt` 隔离创建/邀请候选目录的账号、群、部门和弹窗访问；`GroupMemberRules.kt` 统一禁言到期和成员管理层级判断。服务端 `group.infrastructure.SpreadsheetCsvCell` 仅处理既有签到/资料收集导出的可读文本安全投影，不改原始数据、权限或数据库。

`files/OwnedFileTransfer.kt` 分离传输、当前访问核对、发布及失败清理；`FileTransferVisit` 使已销毁访问不能复活。`ui/FileTransferSupport.kt` 只适配 Android SAF/临时预览和固定诊断，聊天与文件库共用此流程。网络流每块写入检查会话与协程取消，已写字节仍由本次操作限定清理，不承诺外部 provider 原子性。服务端 `LocalFileWriter.copy` 在发布前核对来源版本的 SHA-256 和长度，不能把损坏来源当成新可信版本。

普通上传版本、复制和恢复在 `JdbcSecureFileService.requireBinaryMutation` 使用持久 document_kind 限定 BINARY，原生保存/恢复继续由 `JdbcDocumentCollaborationService` 管理。Android `FileWorkspaceState` 的动作判断与 `FileLibraryController.leaveForDocumentCenter` 统一文件库入口限制，跳转先废弃本次文件访问，再进入文档中心授权流程；不直接构造编辑器对象绕过目录校验。

文档下载策略在 `JdbcSecureFileService.require` 实际请求与权限投影共同生效，`JdbcDocumentCollaborationService.explain` 返回策略拒绝来源；分级和票据签发共享文件锁，复制保留保护字段。原生写入的 `lockedDocument` 在等锁后重查全部动作权限；新版本、授权/撤销和责任人转移分别作废相应票据，内容读取重查历史权限。无新增表或迁移。

`file.infrastructure.FileGrantAuthority` 在文件锁内统一普通手动授权与文档授权的可再授权来源及期限上限。当前 OWNER 以持久所有者和来源记录识别，其他来源须明确 delegated；无期限的旧手动授权 API 不得放大有限期委托。该类只处理 file 自有数据，不跨模块查内部表。

`document/DocumentCenterController.kt` 管理当前账号文档目录写单飞、未知结果核对和重开读取；`MainUiState.documentWriteBlocked` 只约束修改，刷新保留可用。群/文件命令发出前另核访问归属，网络层继续绑定原会话。

外部预览统一由 `HaoChatApi.writeExternalFileContent` 经过文档 open-with 与 DOWNLOAD，凭据刷新不降低策略；`FileWorkspaceState.canOpenExternalViewer` 供聊天和文件库共用入口条件。应用内图片/原生预览保持独立，`JdbcDocumentCollaborationService.openWith` 在文件锁内读取当前策略并签票。

`files/FileTransferDiagnostics.kt` 仅保存进程内清理失败类别，供测试/调试器读取；无参数记录避免携带文件/账号/异常数据，不输出生产系统日志或持久化。它不替代当前页面的清理失败提示，也不是审计历史。

## 10. 新增功能检查清单

新增功能时至少确认：

1. 功能属于哪个模块，是否需要公开接口或领域事件。
2. 是否新增数据库表、约束和索引，迁移能否从当前版本增量执行。
3. 服务端是否校验身份、租户、角色、数据范围和具体动作。
4. 是否包含跨租户、越权、重复、并发、断网、重试或补偿场景。
5. 日志、审计和错误响应是否避免密码、令牌、消息正文与文件内容泄露。
6. 是否同步更新验收条件、测试、接口兼容说明和开发交接单。
7. 是否需要更新本文档；新增模块、移动关键入口或改变目录职责时必须同步更新。
