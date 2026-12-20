# HaoChat 私有部署升级与回滚

## 1. 升级前

1. 核对 WorkBuddy/用户闸门、应用 digest、SBOM、许可证和新鲜 CVE 结论。
2. 执行一致性备份并在隔离目标完成 checksum、V44 与当前应用启动验证。
3. 运行配置医生。若有待迁移，仅在维护窗临时允许 pending migrations；`DATABASE_SCHEMA_NEWER_THAN_APPLICATION` 必须停止。
4. 确认所有实例 ID 唯一，数据库/Redis/channel 一致，容量和磁盘余量满足假设。

## 2. 灰度与观察

先升级一个应用实例，观察 15 分钟：readiness、API 5xx/p95、Hikari、Redis、Outbox、Webhook、文件/文档和 RTC 告警。无阻断后再替换其他实例。数据库迁移只有一个实例执行，禁止并发手工 SQL。

当前源码要求 V1 至 V44 连续成功。历史 V42 演练仅适用于当时的镜像。V44 的隔离恢复仍需在获准的演练环境验证。配置医生拒绝 schema 大于应用已知版本，避免旧应用消费未知迁移。

## 3. 回滚边界

- 没有数据库变化或变化仍在明确的 expand/contract 兼容窗口时，可回退应用 digest并继续观察。
- 前向迁移包含旧应用未知结构/语义时，不能把旧应用直接指向新库。停止写流量和新应用，恢复升级前 PostgreSQL+文件一致性备份，再启动旧应用。
- Redis 可清空重建，不能把 Redis 快照当业务回滚点。
- 不修改、删除、重命名 V1-V44，不手工改 Flyway history，不在运行库试做降级 SQL。

## 4. 历史 V42 失败演练结论

- V42/current app：恢复库 startup/readiness PASS。
- previous-app/forward-only：配置医生对 schema newer 返回退出码 30；旧版本只允许兼容窗口或恢复旧备份。本轮没有发布可安全运行的历史应用镜像，故不伪称旧镜像 E2E。
- Redis loss/recovery：Redis 停止期间 liveness 与数据库登录 PASS，恢复后 Redis healthy、readiness UP。
- 非核心依赖：外部 Office 关闭且 fail closed，基本消息列表可用；真实 Office 服务未配置，保持外部阻塞。

## 5. HC-OPS-SCHEMA-044

V43 至 V44 使用既有 Flyway 脚本。对无历史的空库或连续旧版，仅在维护窗允许待迁移；空历史表、非空但缺历史、缺号、重复或失败返回 DATABASE_MIGRATION_HISTORY_INVALID，不能读取历史返回 DATABASE_MIGRATION_HISTORY_UNREADABLE。此时停止升级，核对授权、数据库与备份来源，不能手工改历史。检查器不替代 Flyway 校验和验证。

隔离恢复命令需同目录 RestoreSchema.ps1。只有清单版本和恢复库均为 V44 且无失败、缺号、重复时才报告 RESTORED。历史备份使用匹配当时版本的隔离工具链演练。不得用旧配置医生判断当前库。回滚本次检查代码不回滚数据库。
