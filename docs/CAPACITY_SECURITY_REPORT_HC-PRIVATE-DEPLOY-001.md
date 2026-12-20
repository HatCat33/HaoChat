# HC-PRIVATE-DEPLOY-001 容量与安全报告

## 1. 状态

- `CODE_READY`：部署、配置医生、指标/告警、备份恢复、离线和有界负载工具已实现。
- `LOCALLY_REHEARSED`：单节点 Docker Desktop 隔离栈、V1-V42、健康/Prometheus、备份恢复、Redis loss、Office disabled 和负载已运行。
- `EXTERNALLY_BLOCKED`：新鲜 NVD、生产 KMS/加密、近生产规模恢复、公网 TLS/DNS/Webhook、真实 RTC/会议/Office E2E。
- `PRODUCTION_UNAPPROVED`：没有生产发布、候选版冻结或正式灾备承诺。

## 2. 本地容量基线

环境为 Windows Docker Desktop Linux containers；应用限制 3 CPU/2 GiB，PostgreSQL 2 CPU/4 GiB，Redis 1 CPU/1 GiB。数据为 1 租户、1 用户、1 小文件，无生产消息正文。

有界只读负载覆盖 liveness、密码认证建立 session、`identity/me` 和会话列表。工具只允许 loopback，最大并发 100、最大请求 10,000、超时 5 秒、p95 2 秒/错误率 2% 中止线。

| 并发 | 请求 | 吞吐 | p50 | p95 | p99 | 错误 |
|---:|---:|---:|---:|---:|---:|---:|
| 25 | 1,500 | 252.78 RPS | 94.82 ms | 186.12 ms | 269.22 ms | 0 |
| 100 | 3,000 | 428.84 RPS | 204.28 ms | 434.73 ms | 618.09 ms | 0 |

两轮均未触发中止线。数据量和路径比生产简单，因此这是非生产下界，不是 SLA。文件大对象、长连接、消息写并发、Webhook、RTC 和接近 20/50 GiB 的饱和点仍需专项环境。

## 3. 容器与配置安全

- 官方基础镜像与 Prometheus 使用固定 digest；应用生产引用要求 registry manifest digest，本地演练使用不可变 image ID。
- 应用非 root UID 10001、只读根、drop all capabilities、`no-new-privileges`。DB/Redis 不发布端口，Redis 密码由 secret file 生成临时配置。
- bootstrap、debug、审核验证码及外部适配器生产默认关闭。无 token metrics 与 bootstrap 均实际返回 404。
- Compose/YAML/告警/dashboard 解析、PowerShell 语法和 V1-V42 连续性 PASS；固定 Prometheus 3.7.3 镜像的 `promtool` 对配置和 12 条规则 PASS。没有 V43。
- 最终应用 image ID `sha256:92ad6956...171b4d` 与 3 个固定官方镜像已在仓库外实际导出，清单含来源；逐归档和 manifest SHA-256 通过后重新导入，结果 `IMPORTED count=4`。这不替代企业镜像签名/准入。

## 4. 供应链与许可证

CycloneDX Maven plugin 2.9.1 生成 JSON/XML SBOM 到仓库外，共 123 个组件。许可证清单 123/123 有声明，未知 0。SBOM 是清单，不等于法律批准；生产仍需法务审批镜像 OS packages、传递许可证和 NOTICE。

OWASP Dependency-Check 13.0.0 使用批准需求目录的 44 字符 NVD key，仅注入子进程环境且日志脱敏。NVD 官方返回 `Invalid API Key`，工具随后使用缓存分析但构建失败。结论严格保持 `BLOCKED_FRESH_NVD_UPDATE`；缓存报告不能作为新鲜漏洞 PASS，生产候选继续阻断。

## 5. 遗留项

- `BLOCKED_PRODUCTION_BACKUP_ENCRYPTION_KMS`：需要安全团队批准的 KMS/HSM/age/GPG 身份、轮换、托管与恢复授权。
- `BLOCKED_PRODUCTION_SCALE_RESTORE`：需要至少 20 GiB DB、50 GiB 本地文件或生产目标规模的脱敏数据与同规格节点。
- 既有公网 Webhook、RTC/会议媒体、外部 Office 阻塞保持不变。
