# HaoChat 私有部署与配置指南

## 1. 适用范围

本指南对应 `HC-PRIVATE-DEPLOY-001`。它提供单节点 Linux x86_64 的可复现参考拓扑，用于私有部署准备、离线导入和受控演练。它不是生产发布批准，也不替代高可用、异地灾备、KMS、DNS/TLS、WAF、容量与数据合规评审。

根目录 `compose.yaml` 继续用于本地开发。私有部署只使用 `deploy/private/compose.private.yaml`，不得复用开发项目名、端口或卷。

## 2. 参考拓扑

- edge 网络：应用和外部反向代理边界。Compose 只把应用绑定到宿主机 loopback；生产由批准的反向代理提供 TLS。
- data 内部网络：应用、PostgreSQL 和 Redis。数据库与 Redis 不发布宿主机端口。
- operations 内部网络：应用和 Prometheus。Prometheus 可选绑定 loopback，指标端点需要独立 32 字节以上令牌。
- 持久卷：PostgreSQL、Redis、本地文件、运维状态、Prometheus。Redis 只保存可重建运行态，不属于一致性事实备份。

基线假设为 8 vCPU、16 GiB RAM、200 GiB 可用 SSD。应用、PostgreSQL、Redis、Prometheus 的上限分别为 2 GiB、4 GiB、1 GiB、1 GiB。超过 100 并发会话、25 RPS、20 GiB 数据库或 50 GiB 本地文件时必须重新压测和恢复演练。

## 3. 构建与不可变镜像

使用 Java 21 和 Maven Wrapper：

```powershell
$env:JAVA_HOME = (Get-Content .tools\jdk21-home.txt -Raw).Trim()
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd verify
docker build --file deploy/private/Dockerfile --tag registry.example/haochat/server:0.1.0 .
docker push registry.example/haochat/server:0.1.0
docker buildx imagetools inspect registry.example/haochat/server:0.1.0
```

把 registry 返回的 manifest digest 写入仓库外环境文件，例如 `registry.example/haochat/server@sha256:...`。本地演练可用 `docker image inspect --format '{{.Id}}'` 得到不可变 image ID；生产不得只使用 tag。

基础镜像固定为：

- Eclipse Temurin 21 JRE Alpine：`sha256:5d7689...c4ce70`
- PostgreSQL 17.7 Alpine：`sha256:bb377b...e7c0f2`
- Redis 8.4.0 Alpine：`sha256:4eec45...ca809d`
- Prometheus 3.7.3：`sha256:492147...0e8038`

完整值以 `compose.private.yaml` 和 `offline-images.json` 为准。

## 4. 仓库外配置与秘密

复制 `private.env.example` 到仓库外。`HAOCHAT_COMPOSE_PROJECT_NAME` 必须为唯一的 `haochat-*` 名称；公共基址必须是 HTTPS；`HAOCHAT_TRUSTED_PROXY_HOPS` 必须与真实反向代理链一致，不能用任意 `X-Forwarded-*` 作为信任依据。

在 `HAOCHAT_SECRETS_DIR` 创建以下只对部署账号可读的文件：

- `db_password`：至少 16 字节。
- `redis_password`：至少 16 字节。
- `metrics_token`：至少 32 字节。
- `open_platform_signing_master_key`：至少 32 字节。Webhook 关闭时仍预置便于 fail closed 校验。
- `bootstrap_token`：至少 32 字节。生产必须保持 `HAOCHAT_BOOTSTRAP_ENABLED=false`。
- `rtc_turn_shared_secret`：至少 32 字节；RTC 关闭时仍预置，启用时由入口加载。
- `office_callback_secret`：至少 32 字节；Office 关闭时仍预置，启用时由入口加载。

启动前执行：

```powershell
.\tools\operations\Test-HaoChatPrivateConfiguration.ps1 `
  -EnvironmentFile F:\HaoChat-LocalData\site01\private.env -Observability
```

再启动：

```powershell
docker compose --env-file F:\HaoChat-LocalData\site01\private.env `
  -f deploy/private/compose.private.yaml --profile observability up -d --wait
```

配置医生先于 Spring Boot 运行。稳定退出码为 0 READY、10 配置错误、20 依赖不可达、30 迁移要求、40 不安全存储、50 内部错误。输出只有检查码，不包含连接密码、token 或 URL 凭据。生产首次迁移必须在升级维护窗显式设置 `HAOCHAT_DOCTOR_ALLOW_PENDING_MIGRATIONS=true`；迁移成功后立即改回 false 并重建应用容器。

## 5. 健康与安全默认值

- `/actuator/health/liveness`：只判断进程。
- `/actuator/health/readiness`：包含 DB、Redis 和文件卷。
- `/actuator/health/startup`：应用完成迁移和启动后可用。
- `/actuator/prometheus`：无正确独立 Bearer token 时返回 404。

应用固定 UID/GID 10001、只读根文件系统、drop all capabilities、`no-new-privileges`，只对文件卷和运维状态卷写入。PostgreSQL/Redis 官方入口需要为卷 ownership 和降权保留明确的 `CHOWN/DAC_OVERRIDE/FOWNER/SETGID/SETUID`，没有额外网络或管理 capability。

生产默认关闭 bootstrap、debug、本地审核验证码、Webhook、RTC 媒体和 Office。启用 Webhook 时必须声明 HTTPS 出站预检 URL；RTC 需要 webrtc、STUN、含 turns 的 TURN 列表及仅用于连通性预检的 host/port。当前 Office 和会议仅注册 disabled，配置其他适配器将失败。验证码可选覆盖文件见 EXTERNAL_SERVICE_SETUP.md，投递地址只校验格式。配置医生只连接这些显式目标，不扫描其他主机或端口。补齐 TLS、密钥、出口、超时和实际 E2E 验证之前不得启用。

## 6. 离线导出与导入

联网区先从 `offline-images.json` 记录的官方来源拉取并核验 digest，再运行 `Export-HaoChatOfflineImages.ps1`。目标必须是仓库外窄目录。生成清单保留逻辑名、来源、不可变引用、平台、归档名、字节数和 SHA-256。离线区用 `Import-HaoChatOfflineImages.ps1` 先验 checksum 再 `docker load`。镜像 tar、checksum、SBOM 和日志不得提交 Git。

离线区仍需独立核对目标平台、镜像来源、许可证、签名/证明和恶意软件策略。Docker digest 只保证内容寻址，不代替发布方签名与企业准入。

## HC-OPS-INTEGRATIONS-001 外部服务离线检查

在 CMD 调用现有私有部署预检，确保 Test-HaoChatPrivateConfiguration.ps1 与 IntegrationSettings.ps1 保持同目录。仅使用管理员准备的外置测试环境文件。

```cmd
powershell.exe -NoProfile -File tools\operations\Test-HaoChatPrivateConfiguration.ps1 -EnvironmentFile F:\HaoChat-LocalData\private-test\test.env
```

路径为示例。此检查调用 docker compose config，不执行服务启动、登录、投递或网络拨测。不要把密码或密钥放入环境文件。HAOCHAT_SECRETS_DIR 下的 rtc_turn_shared_secret、office_callback_secret、device_code_webhook_token、verification_webhook_token 应分别独立生成，每个至少 32 个可见 ASCII 字符，无空白或 change-me，文件可有结尾换行。启用邮件或短信时用 verification_webhook_token，启用新设备投递时用 device_code_webhook_token。保留既有必备密钥文件。

保持 Office 适配器 disabled。私有启动脚本仅在启用适配器时注入回调密钥。因此只填写预留端点后，离线预检可能通过，运行中仍提示配置不完整。切勿为消除提示强制启用未实现的适配器。RTC 默认关闭，已启用环境预检需要 webrtc、STUN、含 turns 的 TURN、有效凭据期限和预检主机。离线格式检查不能代替真实连接和配置医生。来源与步骤见 EXTERNAL_SERVICE_SETUP.md。
