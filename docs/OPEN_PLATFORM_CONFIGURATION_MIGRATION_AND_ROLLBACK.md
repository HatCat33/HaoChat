# HC-OPEN-PLATFORM-001 配置、迁移与回滚

## 配置

| 环境变量 | 默认 | 说明 |
|---|---|---|
| `HAOCHAT_OPEN_PLATFORM_RATE_LIMIT_BACKEND` | `redis` | 应用/租户双层分布式限流；Redis 短时不可用时使用有界进程内降级并告警，本地测试可显式设为 `memory` |
| `HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED` | `false` | 是否运行真实 Webhook dispatcher；生产完成网络评审后才开启 |
| `HAOCHAT_OPEN_PLATFORM_SIGNING_MASTER_KEY` | 空 | 至少 32 字节，来自部署密钥管理系统；用于按订阅/version 派生 HMAC secret，不得写日志或仓库 |
| `HAOCHAT_OPEN_PLATFORM_WEBHOOK_TIMEOUT` | `PT5S` | 单次连接/响应总超时，应用强制不超过 10 秒 |
| `HAOCHAT_OPEN_PLATFORM_WEBHOOK_POLL_DELAY_MS` | `1000` | 投递扫描间隔 |

生产还必须从官方 DNS/证书颁发机构取得受信域名与 TLS 证书，并由企业网络/安全团队批准固定受控出口、DNS resolver、代理/防火墙规则和接收方 IP/域名。不要将 loopback、私网地址或自签证书作为生产替代。

机器认证 IP allowlist 默认使用服务端 TCP 对端地址，不信任客户端可伪造的 `X-Forwarded-For`。若生产入口经过负载均衡或反向代理，必须由平台团队限制可信代理来源、在边界统一清洗转发头，并在应用 allowlist 中配置实际可审计的代理/调用方地址；未经该配置不得把任意转发头作为授权依据。

应用 client secret 与 Webhook signing secret 的创建/轮换结果必须立即写入企业密钥管理系统；管理列表和历史接口不会再次返回。Webhook secret 轮换会递增签名版本并立即停用旧 secret，接收方变更需要按正式窗口协调。部署级 signing master key 只能来自生产密钥管理系统；直接替换会改变所有订阅的派生 secret，应按全量轮换与接收方切换方案执行。

## 迁移

- V42 是 V1-V41 后的连续 Flyway 迁移，添加开放平台应用/凭据/短期令牌、Webhook、attempt/死信、bot 绑定/安装/幂等和审计表；`users.identity_type` 默认 `HUMAN` 并更新只读身份投影。
- 部署前备份数据库并记录恢复点；先保持 Webhook disabled，完成 V42 和应用健康检查，再配置密钥、DNS/TLS/出口，最后按变更审批开启 dispatcher。
- V42 不修改 V1-V41，不要求停机回填；旧客户端和旧 API 不变。

## 回滚

1. 首先将 `HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED=false` 并回退应用版本，停止新机器令牌、机器人发送和投递。
2. 保留 V42 表和 Flyway 历史，供审计、失败调查和前滚恢复；禁止手工删除 V42 或修改 `flyway_schema_history`。
3. 若数据库必须恢复，使用升级前经过验证的备份恢复整个实例，并按正式变更/数据恢复流程处理，不做局部 DROP。
4. 回退期间吊销部署密钥管理系统中的签名主密钥和外部接收方信任，记录影响窗口。恢复时使用新主密钥并重新创建订阅，旧签名不再受信。

## 本地与生产验证边界

自动化真实调用受控 loopback HTTP receiver 仅验证传输引擎对非 2xx、重试、dead-letter、签名 header 和 replay 的行为，并显式替换生产地址策略。产品运行时仍拒绝 loopback/private 且要求 HTTPS。本批没有公共 DNS/TLS 资源，因此不声明公网 E2E。
