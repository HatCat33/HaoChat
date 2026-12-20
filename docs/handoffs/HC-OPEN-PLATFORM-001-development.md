# HC-OPEN-PLATFORM-001 开发交接单

## 交付标识

- 需求名称：EP-18 企业开放平台基础
- 需求版本：`HC-OPEN-PLATFORM-001`
- Git 分支：`master`
- Commit/hash：基线 `e023a3eab0e9688b927306e24fddadf660681324`；按要求未提交
- 交接时间：2026-12-16 11:22 Asia/Shanghai
- 开发者：Codex

## 实现范围

- 已实现：V42 租户隔离应用、owner/display name/状态、allowlisted scopes、IP allowlist、应用/租户 Redis 双层限流（有界本机降级）、BCrypt 凭据强哈希、一次性 client secret、轮换/撤销/过期与 last-used 元数据。
- 已实现：独立 `HaoChat-App` 机器令牌和人类 Bearer 会话隔离；服务端校验应用/凭据状态、租户、scope、动作、安装资源、来源 IP 和限流，默认拒绝并返回稳定错误/请求 ID。
- 已实现：v1 Webhook allowlist 信封、HTTPS/公网 DNS/SSRF 边界、HMAC-SHA256 timestamp/nonce/signature、幂等键、有界超时、禁重定向、响应体上限、指数退避、attempt 历史、死信、安全 replay、订阅暂停/启用/撤销和签名 secret 版本轮换。
- 已实现：受控 BOT identity/app 绑定、`[Bot]` 人类可见标识、显式 DIRECT/GROUP 安装和移除、纯文本发送、幂等、限流和脱敏审计；发送只调用 `DirectMessagingService`/`GroupService` 公开端口。
- 已实现：企业 Web 应用/凭据/多 scope/状态、Webhook 生命周期/投递/死信/replay、机器人安装记录与移除、只读审计；OpenAPI、事件 YAML、ADR-0008、配置/迁移/回滚、STRUCTURE 和双份项目计划同步。
- 明确未实现：自治 Agent、文件/语音/视频/外发/资金/审批执行、插件市场、跨租户应用、公网 Webhook E2E、生产 TLS/DNS/受控出口、EP-18 私有化/压测/灾备/候选版冻结。
- 关键设计决定：开放平台归属 `com.haochat.integration`；机器身份不写入人类会话；secret 只在创建/轮换返回，数据库不保存可恢复 secret；Webhook 每次尝试重新解析并拒绝非公网地址；机器人不访问消息/群内部表。
- 变更文件/模块：`integration`、identity BOT 公开端口、`SecurityConfig`、V42、企业开放平台页面、OpenAPI/事件契约、架构/验收/配置/计划/结构文档和 integration/migration/architecture 测试。

## 权限与数据

- 受影响角色和数据范围：租户管理员仅管理本租户；机器身份仅限应用租户、显式 scope、allowlisted IP 和已安装目标；普通成员只能看到现有消息模型中的 BOT 标识。
- 服务端授权点：后台全部调用 `AuthContext` 并要求 `TENANT_ADMIN`；机器 API 由专用过滤器解析短期哈希令牌；bot 发送再次校验 `bot.text.send`、应用/凭据/安装和 messaging/group 公开端口权限。
- 文件查看/编辑/删除/下载/转发/外发等权限：本需求未开放任何文件或外发动作，默认拒绝。
- 多租户隔离方式：V42 复合外键与 tenant 条件；应用、凭据、订阅、投递、安装、幂等和审计查询均绑定 tenant；跨租户测试返回不可见/拒绝。
- 审计事件：应用/凭据、token/IP 拒绝、Webhook 生命周期/replay、bot 绑定/安装/移除/发送；metadata 不含 secret、token、签名、消息/文件正文或回调正文。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 聚焦回归 | `mvnw.cmd -Dtest=OpenPlatformFlowTest,WebhookSecurityTest,ModuleBoundariesTest,RequestIdFilterTest test` | PASS，23/23 | `F:\HaoChat-LocalData\iterations\2026-12-16-until-noon\focused-gates-final.log` |
| Java 21 全量 | `mvnw.cmd verify` | PASS，172/172，0 failure/error/skip | `F:\HaoChat-LocalData\iterations\2026-12-16-until-noon\final-maven-verify-4.log` |
| Webhook 受控传输 | 本机真实 HTTP receiver + 明确替换生产地址策略 | PASS：真实非 2xx、两次 attempt、dead-letter、签名验证、replay 后 204；不宣称公网 E2E | 聚焦回归日志与 `OpenPlatformFlowTest` |
| 迁移 | 空库 V1→V42 与 V41→V42 Testcontainers | PASS | 全量日志、`OpenPlatformIncrementalMigrationTest` |
| 静态/契约/扫描 | diff、V1–V42 连续性、OpenAPI/event YAML、凭据/禁用产物扫描 | 见最终静态闸门 | `F:\HaoChat-LocalData\iterations\2026-12-16-until-noon\static-gates-final.log` |
| Android | 无 Android 代码变更 | 不适用 | 复用既有 BOT 显示名/群发送者展示，无构建或安装 |

说明：第一次全量 verify 暴露 `@WebMvcTest` 切片加载机器过滤器时缺少开放平台 Service，已用 `@ConditionalOnBean` 修复并由 7 项 RequestId 回归及最终全量验证；失败日志保留在仓库外证据目录，不作为通过证据。

## 部署、迁移与回滚

- 配置变化：新增 `HAOCHAT_OPEN_PLATFORM_RATE_LIMIT_BACKEND`、`HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED`、`HAOCHAT_OPEN_PLATFORM_SIGNING_MASTER_KEY`、Webhook timeout/poll delay；默认真实投递关闭，签名主密钥缺失 fail closed。
- 数据迁移步骤：备份并记录恢复点；保持 dispatcher disabled；正常执行连续 V42；验证健康后配置 Redis、至少 32 字节 KMS 主密钥、生产 DNS/TLS/CA 和受控出口，经审批再开启。
- 向后兼容：V42 仅增表并给 `users.identity_type` 增加默认 `HUMAN`；现有人类 API/客户端保持兼容；V1–V41 未修改。
- 回滚步骤：先关闭 Webhook 并回退应用；保留 V42/Flyway 历史和审计数据；需要数据库回退时恢复升级前完整备份，不 DROP 或篡改 Flyway；轮换/吊销外部信任与主密钥。
- 预期停机或影响：迁移不要求业务数据回填；生产密钥轮换需要接收方协调窗口。

## 已知风险

- 已知问题：无已知代码 FAIL；Redis 短时不可用时限流降级为进程内窗口并告警，生产必须监控且不能把降级视为正常多实例能力。
- 未覆盖项及原因：无公共 DNS、受信 TLS 证书和生产出口，未做公网 Webhook E2E；未修改 Android，因此未运行 Android 门槛；生产依赖漏洞/许可证新鲜结论仍受外部 NVD 服务条件限制。
- 需要验收方重点验证：secret 不可回读/审计脱敏、机器/人类身份隔离、跨租户与缺 scope、Redis 双层限流、SSRF 地址集、真实 receiver 重试/死信/replay、bot 未安装/移除和群公开端口权限。
- 需要人工决策：生产 DNS/证书/CA/出口/DNS resolver/KMS/Redis 监控与容量；EP-18 私有化、压测、备份恢复/RPO/RTO 和候选版冻结需另行批准闭环。
