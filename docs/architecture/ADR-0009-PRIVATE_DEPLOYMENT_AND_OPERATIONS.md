# ADR 0009 私有部署与受控运维边界

- 状态：已接受
- 日期：2026-12-16
- 需求：`HC-PRIVATE-DEPLOY-001`

## 背景

HaoChat 已有模块化单体、PostgreSQL、Redis、Flyway 和本地开发 Compose，但缺少可离线复制的私有部署、生产前配置校验、完整运维指标和实际恢复演练。把这些能力直接混入开发 Compose 或管理后台会增加误操作、秘密泄露和覆盖本地数据的风险。

## 决策

1. 保留根目录开发 Compose。私有部署资产位于 `deploy/private/`，使用独立项目名、镜像 digest、网络、卷、宿主机备份根目录和仓库外 secret files。应用是唯一连接边界网与数据网的服务；PostgreSQL 和 Redis 不发布端口。
2. 应用镜像以 Java 21 JRE 运行，固定非 root UID/GID、只读根文件系统、drop all capabilities、`no-new-privileges` 和显式可写文件卷。反向代理/TLS 位于本部署边界之外，应用只接受显式公共 HTTPS 地址和代理跳数。
3. 启动入口先运行配置医生。医生只检查已声明依赖，输出脱敏的稳定 JSON 和退出码；生产限制或安全存储不满足时不启动 Spring Boot。开发环境仍可直接使用 Maven Wrapper，不受私有部署入口约束。
4. Actuator 分离 liveness、readiness 和 startup；Prometheus 端点需要独立抓取令牌。低基数 HTTP 分类、数据库/Redis池、Outbox、Webhook、文件/文档、RTC/会议和备份新鲜度形成生产前指标，告警均映射 runbook。
5. PostgreSQL 和本地文件后端组成一致性恢复集。备份脚本生成 manifest/checksum，但当前只允许显式的未加密隔离演练；生产调用 fail closed，直到批准的 KMS/HSM 加密适配、密钥轮换和恢复授权被实现并独立验证。Redis 是可丢失、可重建运行态，不作为事实备份；其故障由 PostgreSQL Outbox 和 REST 游标补偿。
6. Flyway 迁移前向追加。旧应用不得连接已执行未知迁移的数据库；无状态回滚仅适用于兼容窗口，否则恢复升级前备份。任何脚本都不得修改 Flyway 历史或 V1-V42。
7. 管理 Web 在本需求中保持只读运维视图。备份、恢复、升级、数据删除和导出只允许受控命令行与人工确认，不通过浏览器按钮触发。

## 后果与兼容

- 现有 API、数据库结构、根目录 Compose 和本地审核流程保持兼容；本需求不需要 V43。
- 私有 Compose 是单节点参考拓扑，不替代生产 HA、异地灾备、KMS、负载均衡、DNS/TLS 和容量评审。
- 外部对象存储、RTC、Office 与公网 Webhook 仍由各自适配器和外部资源负责。本次只验证本地文件后端及禁用/失败关闭边界。
- 离线镜像归档、备份、日志、SBOM 和扫描缓存只保存在仓库外，不进入 Git。
