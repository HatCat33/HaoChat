# HaoChat 备份恢复与 RPO/RTO

## 1. 恢复集与边界

一致性恢复集包含 PostgreSQL 与 `haochat.files.storage-path` 的本地文件数据。数据库保存文件元数据、版本、权限、legal hold 和 SHA-256，文件卷保存二进制。Redis 只包含可重建限流、Pub/Sub 和临时运行态，不备份；可靠消息依赖 PostgreSQL Outbox 和客户端 REST 游标。

本次没有外部对象存储，因此只验证本地文件后端。S3/OSS 等外部适配器必须另行执行版本、checksum、删除标记、legal hold 和跨账号恢复演练。

## 2. 目标、保留和加密

- 目标 RPO：每日一致性全备，最大 24 小时。
- 目标 RTO：20 GiB DB 加 50 GiB 文件在不低于基线规格的节点上 60 分钟。
- 默认保留：7 个日备、4 个周备、12 个月备。legal hold 标记的备份不允许自动删除。
- 生产备份必须由外部 KMS/HSM、age 或 GPG 适配器加密，密钥与备份分离。当前脚本不执行任意外部命令，所有非演练调用及 `-EncryptionCommand` 都明确拒绝，状态为 `BLOCKED_PRODUCTION_BACKUP_ENCRYPTION_KMS`。`-AllowUnencryptedRehearsal` 只允许隔离演练，manifest 明确写 `UNENCRYPTED_REHEARSAL`，不能进入生产备份库。

## 3. 备份流程

`Backup-HaoChatPrivate.ps1` 只接受 `haochat-private-*` 或 `haochat-ep18-drill-*` 项目和仓库外窄路径。它按标签解析唯一 app/PostgreSQL 容器，短时 quiesce 应用，生成 PostgreSQL custom dump 与文件 tar，恢复应用，再写含工具版本、关联 ID、UTC 切点、Flyway 和逐归档 SHA-256 的 manifest/checksum 及备份新鲜度标记。任何失败均不生成成功 manifest。

生产必须在维护窗或有一致性快照能力的存储上执行。大数据量环境不能依赖长时间暂停容器，应采用 PostgreSQL PITR/WAL 归档和同一切点的存储快照；采用前需要独立 ADR 与演练。

## 4. 恢复流程

`Restore-HaoChatPrivateDrill.ps1` 只允许 `haochat-ep18-drill-*` 新项目、空白数据库和空文件目录。顺序是：

1. 验 manifest 与 archive SHA-256。
2. 恢复 PostgreSQL，检查 Flyway 最大版本和失败迁移。
3. 恢复本地文件，再逐文件/数据库 SHA-256 对账。
4. 以当前应用启动，确认 startup/readiness、登录、文件 metadata 和基本消息路径。
5. 记录从新资源创建到 readiness 的 RTO，只清理本次标签资源。

禁止恢复到已有数据库、覆盖已有目录、修改 Flyway history、把旧应用连接到未知新 schema，或为赶时间删除校验。

## 5. 2026-12-16 隔离演练结果

- 数据规模：1 个租户、1 个用户、1 个 57-byte 本地文件；数据库 dump 与文件 archive 均有 SHA-256。
- 备份耗时：9.292 秒。
- 实测 RPO：244.327 秒，从最后一个已验证文件事实到完成 manifest；小于 24 小时目标。
- 实测 RTO：117.134 秒，从全新依赖容器创建到恢复后当前应用 readiness=UP。
- 完整性：V42、失败迁移 0、文件 1、用户 1、Outbox 0；恢复文件和 API metadata SHA-256 均为 `3cc030...4cf11`。
- Redis：使用全新空 Redis，恢复应用与数据库登录可用；不声称恢复 Redis 数据。
- 加密：`UNENCRYPTED_REHEARSAL`，只在指定 F: 证据目录。本结果不批准生产备份。
- 最终脚本/镜像复验：更新后的 manifest 含 `toolVersion=HC-PRIVATE-DEPLOY-001/1.0` 与 `correlationId`，备份 6.896 秒；以最终 image ID 新建第二个空目标后，配置医生 READY、V42/失败迁移 0、三类 health UP、文件与 metadata hash 一致，应用阶段启动 18.347 秒。原始端到端 RTO 仍以包含新依赖创建的 117.134 秒为准。

该演练数据量远低于 20/50 GiB 目标，证明流程和边界可执行，不证明生产规模 RTO。上线前必须用脱敏且接近生产规模的数据重跑，并配置批准的外部加密/KMS。
