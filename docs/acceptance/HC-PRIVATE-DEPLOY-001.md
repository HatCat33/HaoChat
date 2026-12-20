# HC-PRIVATE-DEPLOY-001 验收条件

## 基本信息

- 需求名称：EP-18 私有部署、可观测性、备份恢复与受控运维验证
- 需求版本：`HC-PRIVATE-DEPLOY-001`
- 需求来源：EP-18 项目计划、`HC-OPEN-PLATFORM-001` WorkBuddy PASS 后用户于 2026-12-16 的明确授权
- 性质：开发与隔离演练，不是生产发布、上线批准或灾备承诺
- 验收方式：完成后由 WorkBuddy 使用仓库声明资产和仓库外证据独立复现

## 目标拓扑与容量假设

- 单个 Linux x86_64 私有化节点运行 HaoChat 应用、PostgreSQL 17、Redis 8 和可选 Prometheus；应用、数据与运维网络分离。PostgreSQL/Redis 不发布宿主机端口，Prometheus 仅绑定 loopback 或受控运维网。
- TLS、证书续期、WAF 和外部反向代理位于本 Compose 边界之外；应用只信任显式配置的代理层数，生产公共地址必须是 HTTPS。
- 基线规格：8 vCPU、16 GiB RAM、200 GiB 可用 SSD；应用 2 GiB、PostgreSQL 4 GiB、Redis 1 GiB 资源上限。演练可按比例缩小，但必须记录实际限制。
- 容量验证假设：100 个并发会话，持续 25 RPS，消息正文不超过 4 KiB，普通 API 响应不超过 1 MiB，数据库不超过 20 GiB，本地文件后端不超过 50 GiB。超过假设必须重新压测和恢复演练。

## RPO、RTO 与数据边界

- 运维目标：PostgreSQL 与本地文件后端每天至少一次一致性全备，最大 RPO 24 小时；20 GiB 数据库加 50 GiB 文件在同等或更高规格节点的 RTO 目标 60 分钟。演练必须报告从备份切点到完成应用/Flyway 启动验证的实测耗时。
- PostgreSQL 是业务事实来源。Redis 仅保存限流、Pub/Sub 和可重建运行态，不进入一致性备份；Redis 丢失允许实时通知短时降级，可靠消息由 PostgreSQL Outbox 与 REST 游标恢复。
- 本闭环实际备份、恢复并核验本地文件后端。没有配置外部对象存储，因此不得宣称 S3、OSS 或其他对象存储恢复完成；外部适配器另行演练。
- 备份清单必须包含版本、UTC 切点、Flyway 版本、数据库与文件校验和、工具版本、加密状态和关联 ID。保留策略默认 7 日备份、4 周周备、12 月月备；法律保全标记禁止自动删除。

## 威胁、秘密与非目标

- 数据库密码、指标抓取令牌、Webhook 主密钥及其他秘密只从仓库外受限文件或秘密管理系统注入；仓库、Compose、镜像、日志、SBOM 和备份清单不得保存秘密值。
- 应用容器使用非 root、只读根文件系统、最小 Linux capabilities、`no-new-privileges` 和显式可写卷。数据库与 Redis 仅在内部数据网络可达。
- 备份默认写到仓库和工作区之外的显式绝对目录，拒绝根目录、用户目录、仓库目录、空值、通配符和过宽路径；恢复只允许全新且带演练标记的目标。
- 高风险生产动作、真实生产数据迁移、生产部署、跨地域灾备、KMS/HSM 采购、公网 DNS/TLS、真实 RTC/Office/Webhook E2E、Windows/iOS/Android 发布和候选版冻结不在本需求范围。
- Admin Web 在本范围只显示既有运维只读信息；不得新增能执行备份、恢复、升级、删除或外发的页面动作。

## 可独立验证的验收条件

### 私有与离线部署

1. 根目录开发 `compose.yaml` 保持兼容；私有部署使用独立目录、项目名、端口、网络、卷和秘密文件，不覆盖现有容器或本地数据。
2. 应用、PostgreSQL、Redis 镜像使用不可变 digest；离线清单记录逻辑名称、完整引用、平台、来源、导出文件名和 SHA-256，提供导出、校验、导入流程且不把镜像归档提交 Git。
3. 应用非 root、只读根文件系统、drop all capabilities、`no-new-privileges`、健康检查、restart policy、资源上限和显式临时/持久卷；PostgreSQL/Redis 具有健康检查、资源上限、命名卷和仅内部网络。
4. 生产默认关闭 debug、本地审核验证码、bootstrap、外部 Office、RTC 媒体和 Webhook 投递；缺少必需秘密、HTTPS 公共地址、受信代理或可写存储时 fail closed。
5. 配置模板只含变量名和安全说明，不含可用密码、令牌、私钥、账号或生产地址；启动前环境校验失败不得继续启动应用。

### 配置医生与健康状态

6. 配置医生检查 Java 21、数据库/Redis 可达性、公共 HTTPS 基址、TLS/代理信任、秘密存在性与最小长度、生产 debug/bootstrap 限制、本地文件后端、启用时的 Webhook/RTC/Office 依赖、可写卷/磁盘余量和 Flyway 当前/待迁移状态。
7. 配置医生只探测显式配置的主机、端口、URL、文件和数据库，不扫描无关端口、目录、进程或机器资源；所有输出隐藏秘密和凭据。
8. 配置医生输出稳定 JSON，包含 schemaVersion、status、exitCode 和有序 checks；`0=READY`、`10=INVALID_CONFIGURATION`、`20=DEPENDENCY_UNREACHABLE`、`30=MIGRATION_REQUIRED`、`40=UNSAFE_STORAGE`、`50=INTERNAL_ERROR`。
9. Liveness 只表示进程存活，readiness 覆盖数据库/Redis和必要存储，startup 在迁移与启动完成后成功；三者可由 Compose/Kubernetes 类编排独立使用。

### 可观测性与告警

10. Prometheus 端点使用独立长随机令牌保护并只位于运维网络；抓取、日志和指标不包含 token、请求/响应 body、文件名、消息/文档内容、tenant/user/file/message ID 或其他高基数标识。
11. 指标和规则覆盖 API 延迟/5xx、Hikari 数据库池、Redis 健康、实时 Outbox 积压/重试、文件/文档失败、Webhook 重试/死信、RTC/会议控制失败和备份新鲜度。
12. 告警规则 YAML 可解析；每条告警映射到明确 runbook、严重级别、观察窗口和无损处置/升级步骤。仪表板只引用现有指标并标明容量假设。
13. 外部或来访请求 ID 经安全字符/长度校验后贯穿响应与结构化日志；告警/错误日志不得包含业务正文或秘密。

### 备份、恢复与升级回滚

14. 备份脚本在受控目录生成 PostgreSQL 自定义格式备份、本地文件归档、版本化 manifest 和逐文件 SHA-256；失败不生成成功标记，明文备份默认拒绝或明确标为仅隔离演练。
15. 备份加密边界使用外部 KMS/HSM/age/GPG 密钥引用，密钥不与备份同存。生产必须加密；本地演练若无批准密钥只能标记 `UNENCRYPTED_REHEARSAL`，不能作为生产备份。
16. 恢复脚本只接受新建、空白、显式命名的隔离目标，先验证 manifest/checksum，再恢复数据库与本地文件，执行数据库完整性、文件哈希和 Flyway/app 启动验证。
17. 实际完成一次隔离 `backup -> fresh target restore -> checksum/integrity -> V42/current app boot` 演练，报告备份切点、数据规模、实测 RPO/RTO 和清理清单；只清理由本次演练创建的资源。
18. 验证当前应用在恢复库启动；记录旧应用不能安全消费前向迁移的边界。回滚优先回退无状态应用；涉及不兼容迁移时恢复升级前备份，禁止编辑 Flyway 历史或重写 V1-V42。
19. Redis 丢失/恢复演练证明基本数据库消息路径可用、Outbox 保留并在恢复后继续；选择外部 Office 作为非核心依赖，禁用/不可达时基本消息不受影响且 Office 操作 fail closed。

### 容量、安全与供应链

20. 有界负载工具只允许 loopback/显式批准的隔离基址，设置最大并发、最大请求数、最大正文和错误/延迟中止阈值，覆盖 health、auth/session 和安全消息或开放平台路径，并清理仅由工具创建的数据。
21. 容量报告包含实际硬件/容器限制、数据规模、并发、持续时间、p50/p95/p99、吞吐、错误率、饱和信号和中止结果；未达到生产规模时明确是本地基线。
22. 执行秘密/禁止产物扫描、Compose/YAML/Prometheus 解析和容器配置检查；生成 CycloneDX 或 SPDX SBOM 与许可证清单到仓库外证据目录，仓库不保存生成物。
23. NVD key 仅从批准需求工作簿读取到子进程环境，不打印、不写盘；官方拒绝或无法刷新时保持 `BLOCKED_FRESH_NVD_UPDATE`，不得用旧缓存或无漏洞结果伪装 PASS。

### 兼容、文档与收尾

24. 不新增空迁移、不修改 V1-V42；若无业务结构变化，迁移最大版本仍为 V42，并验证连续性。
25. Java 代码变化有聚焦测试且最终执行一次 Java 21 `mvnw.cmd verify`；部署/脚本变化有隔离运行证据。OpenAPI 只有在公共 API 改变时更新。
26. ADR、私有部署/配置、监控告警、备份恢复/RPO/RTO、升级回滚、容量安全报告、STRUCTURE、双份计划、开发交接和最终 SESSION_HANDOFF 齐全，明确 `CODE_READY`、`LOCALLY_REHEARSED`、`EXTERNALLY_BLOCKED`、`PRODUCTION_UNAPPROVED`。
27. 最终执行 `git diff --check`、迁移连续性、YAML/Compose/告警解析、凭据/禁止产物扫描、双份计划 SHA-256 相等和生成物扫描；清理本轮仓库内 target/build/log/cache，只保留仓库外证据。

## 完成标准

- 上述 27 条形成一个可复现闭环；任何无法安全执行的项目必须给出精确 `BLOCKED_*`、所需资源、官方来源和本地/生产边界。
- `F:\HaoChat-LocalData\iterations\2026-12-16-until-2000\codex-final.txt` 包含交付范围、命令与精确结果、实测 RPO/RTO、外部阻塞、清理和 Git 状态。
- 不 commit、push、publish、生产部署、打包/安装 Android，不修改历史 WorkBuddy 报告、用户审核或 V1-V42；请求 WorkBuddy 独立验收。
