# HC-PRIVATE-DEPLOY-001 开发交接单

## 交付标识

- 需求名称：EP-18 私有部署、可观测性、备份恢复与受控运维验证
- 需求版本：`HC-PRIVATE-DEPLOY-001`
- Git 分支：`master`
- 基线 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`
- 交接时间：2026-12-16 16:40 Asia/Shanghai
- 开发者：Codex
- 状态：`CODE_READY`、`LOCALLY_REHEARSED`、`EXTERNALLY_BLOCKED`、`PRODUCTION_UNAPPROVED`

## 实现范围

- 已实现：27 条先行验收条件；单节点私有 Compose、digest 固定基础镜像、非 root/只读/最小 capabilities、网络与卷隔离、仓库外秘密；离线四镜像来源/导出/逐归档 SHA-256/导入；启动配置医生稳定 JSON/退出码；liveness/readiness/startup、受 token 保护的 Prometheus、低基数指标、12 条告警/仪表板/runbook；PostgreSQL+本地文件 manifest/checksum 备份恢复；V42/current app、Redis loss/recovery、Office disabled、previous-app 前向迁移边界；有界负载、SBOM、许可证与依赖检查。
- 明确未实现：生产发布/候选版冻结、HA/异地灾备、生产 KMS/加密适配、PITR、20 GiB+50 GiB 生产规模恢复、公网 Webhook/RTC/会议/Office E2E、外部对象存储恢复、Windows/iOS/Android 发布。
- 关键设计决定：根开发 Compose 不变；私有资产独立放在 `deploy/private`；配置医生只探测显式依赖；Redis 为可重建运行态；PostgreSQL+本地文件是一致性恢复集；生产备份入口在 KMS 适配完成前明确拒绝；Admin Web 不增加执行类运维动作。
- 变更文件/模块：`deploy/private`、`tools/operations`、`system.operations`/owner infrastructure metrics、Actuator/Prometheus 配置、`ADR-0009`、部署/监控/备份/升级/容量文档、STRUCTURE、双份计划。

## 权限与数据

- 受影响角色和数据范围：没有新增业务角色/API；Prometheus 使用独立长 token，配置与演练仅限部署/运维人员。
- 服务端授权点：`MetricsTokenFilter` 对 `/actuator/prometheus` 使用常量时间 token 校验并对未授权调用返回 404；bootstrap 可显式关闭，生产配置医生要求关闭或强 token。
- 文件权限：未改变既有查看/预览/下载/编辑/转发/外发/删除/恢复权限。备份工具只读取本地文件卷并在仓库外生成演练归档。
- 多租户隔离方式：指标只有全局聚合且无 tenant/user/file/message ID；工具不直接修改租户业务数据，负载只使用隔离租户和 loopback。
- 审计事件：沿用请求 ID/既有审计；运维日志与指标排除 token、body、文件名、消息/文档内容和高基数标识。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Java 21 全量验证 | `mvnw.cmd verify` | PASS，180 tests，0 failure/error/skip，42 migrations | `logs/final-maven-verify-success.log` |
| 配置/脚本/迁移 | operations assets + private configuration | PASS，8 scripts，V1-V42，YAML/JSON/Compose | `operations-assets-after-review/`、`drills/restore-v2-runtime/` |
| Prometheus | 固定 Prometheus 3.7.3 `promtool check config/rules` | PASS，12 rules | `promtool/` |
| 备份恢复 | 隔离 backup→fresh restore→checksum→V42/current boot | PASS；原始端到端 RPO 244.327s、RTO 117.134s；最终脚本备份 6.896s，应用阶段启动 18.347s | `drills/backup-restore-final.json`、`drills/restore-v2-*.json` |
| 完整性 | DB/Flyway、文件与 API metadata SHA-256 | PASS，`42|0|1|1|0`，57-byte hash 一致 | `drills/restore-v2-integrity.json` |
| 故障演练 | Redis stop/restart；Office disabled | PASS，liveness/DB 登录/基本消息保持，恢复 readiness UP | `drills/redis-loss-*.json`、`drills/office-degradation.json` |
| 有界容量 | 25×1500、100×3000 loopback 只读负载 | PASS，252.78/428.84 RPS，p95 186.12/434.73ms，错误 0 | `load/` |
| 离线流程 | 最终 image ID + PostgreSQL/Redis/Prometheus export/hash/import | PASS，`IMPORTED count=4` | `offline-images-v2/`、`offline-*-v2.txt` |
| SBOM/许可证 | CycloneDX 2.9.1 | 123 components，123 有声明许可证，unknown 0 | `sbom/` |
| 新鲜 CVE | OWASP Dependency-Check 13.0.0 + 官方 NVD | BLOCKED，官方返回 `Invalid API Key`；缓存报告不作为 PASS | `logs/dependency-check-nvd.log`、`sbom/dependency-check-cache-report-BLOCKED.json` |

## 部署、迁移与回滚

- 配置变化：新增私有部署 env/secret 文件边界、显式 proxy/public URL、外部依赖预检目标、指标 token、存储/备份标记和 bootstrap 开关；完整说明见 `docs/PRIVATE_DEPLOYMENT_CONFIGURATION.md`。
- 数据迁移步骤：无新迁移；V1-V42 未修改、未重命名、连续通过。配置医生拒绝 schema newer；允许待迁移只可在维护窗临时开启。
- 向后兼容：根 `compose.yaml` 与开发 bootstrap 兼容保留；公共 API 无变化，因此 OpenAPI 未因本需求修改。
- 回滚步骤：无数据库变化时回退应用 digest；不兼容前向迁移必须停止写入并恢复升级前 PostgreSQL+文件一致性备份，禁止编辑 Flyway history。
- 预期停机或影响：演练脚本短时暂停隔离应用以取得一致切点；生产大数据量不得照搬，应使用批准的 PITR/同切点快照设计。

## 已知风险

- `BLOCKED_FRESH_NVD_UPDATE`：批准目录的 NVD key 被官方接口拒绝，需要从 NVD 官方渠道获得有效 key 后重新刷新。
- `BLOCKED_PRODUCTION_BACKUP_ENCRYPTION_KMS`：需要批准的 KMS/HSM/age/GPG 适配、轮换、托管和恢复授权；当前生产调用 fail closed。
- `BLOCKED_PRODUCTION_SCALE_RESTORE`：需要至少 20 GiB DB + 50 GiB 本地文件的脱敏数据与同规格节点。
- 既有 `BLOCKED_PUBLIC_WEBHOOK_E2E`、`BLOCKED_EXTERNAL_RTC_MEDIA_E2E`、`BLOCKED_EXTERNAL_MEETING_MEDIA_E2E`、`BLOCKED_EXTERNAL_OFFICE_INTEGRATION` 保持。
- 需要验收方重点验证：秘密不泄露、生产默认 fail closed、配置医生稳定码、指标低基数、manifest/恢复安全路径、演练资源清理和状态边界。
- 需要人工决策：KMS/备份介质与保留、HA/PITR、生产 TLS/proxy/出口、容量规格、安全/许可证/数据合规审批。

## 证据与清理

- 仓库外证据根：`F:\HaoChat-LocalData\iterations\2026-12-16-until-2000`。
- 四个 `haochat-ep18-drill-*` Compose project 的容器、网络和命名卷已按标签核对并清空；卷不可恢复，但备份/恢复证据保留。
- 仓库 `target` 已由 Maven clean 删除；未 commit/push/publish/deploy production/package/install Android。
- 请求 WorkBuddy 对本交接执行独立验收；本交接不构成生产批准。
