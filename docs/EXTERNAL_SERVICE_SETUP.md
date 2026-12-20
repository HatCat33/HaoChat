# 外部服务接入与验证

适用 HC-DAY-20261219-ANDROID-UX、HC-EVE-20261220-CONNECT。

## 先查看配置状态

使用受信设备及运维角色，打开 Web 运维后台的服务配置清单，或 Android 的运维页面。展开后按未完成项逐个核对。修改部署配置后重启测试实例，再刷新清单。已声明只表示启动参数通过本地检查。使用独立测试网络访问管理端，移动测试隧道不开放管理接口。原 ngrok 工具可复用，操作和撤销见 MOBILE_TEST_TUNNEL.md。该隧道不提供 TURN、SFU、Office 编辑或 Office 回调。

服务端运行变量在 src/main/resources/application.yml 绑定，.env.example 仅为字段清单。HAOCHAT_SECRETS_DIR 和 HAOCHAT_RTC_PREFLIGHT_HOST、HAOCHAT_RTC_PREFLIGHT_PORT 由私有部署使用，位置见 deploy/private/private.env.example。审计工具单独读取本机进程环境。由部署平台将配置与密钥注入服务进程环境并重启测试实例。禁止在仓库、命令行、工单、测试报告和网关访问日志保存明文凭证、请求体、验证码、个人地址或含票据的链接。仅在获准的测试企业完成联调，独立验收与发布审批另行执行。

## 验证码

1. 企业身份平台负责新设备投递，企业邮件中继或已签约短信服务商负责具体发送。由企业网关封装供应商 API、限流、模板、签名、目标归属核对和脱敏回执。先在供应商侧开通测试发件域名、短信签名和模板。验证码有效期 10 分钟，保留前导零。
2. 两个本机开关 HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED 和 HAOCHAT_LOCAL_REVIEW_VERIFICATION_CODE_ENABLED 均保持 false。本机审核会直接返回验证码，不允许在共享或生产环境启用。
3. 邮箱与手机登录沿用 HAOCHAT_EMAIL_CODE_WEBHOOK_URL 和 HAOCHAT_PHONE_CODE_WEBHOOK_URL，生产应使用受信 HTTPS 地址并注入 HAOCHAT_VERIFICATION_WEBHOOK_TOKEN。网关按 Bearer 鉴权。服务端要求 HTTPS 地址无账号、查询和片段，Bearer 令牌至少 32 个可见 ASCII 字符，不含空白或 change-me。新设备采用相同规则，使用独立令牌。网关按 Idempotency-Key（即 challengeId）去重。按企业登录策略分别启用邮箱、手机。JSON POST 字段为 tenantId、userId、challengeId、channel（EMAIL 或 PHONE）、destination、code、expiresInSeconds。原接口所有 2xx 均算受理。
4. 新设备单独配置 HAOCHAT_DEVICE_CODE_WEBHOOK_URL 和 HAOCHAT_DEVICE_CODE_WEBHOOK_TOKEN。地址必须为 HTTPS，不含查询、片段和用户信息。新设备不读取通讯录目标，不接受客户端指定收件人。网关必须按 tenantId 与 userId 查找当前有效且已验证的独立接收渠道，不存在或不唯一时拒绝。未建立绑定服务前保持两项为空。
5. 新设备 JSON POST 包含 version 数字 1、purpose 固定 DEVICE_VERIFICATION、tenantId、userId、challengeId 三个 UUID、code 六位字符串、expiresInSeconds 数字 600。请求头 Authorization 使用 Bearer，Idempotency-Key 等于 challengeId。网关应按企业及挑战 ID 去重。仅 200、202、204 算已受理，拒绝返回 4xx，临时故障 5xx。连接 4 秒、请求 8 秒，应用不自动重发，不跟随重定向。超时可能已投递，失败挑战不能登录。客户端接口与数据库 V44 保持兼容。受理不证明送达。
6. 核验未绑定、异租户、拒绝、超时、过期、重复验证与真实收件回执。回滚时先暂停对应入口，保留可用登录方式，撤销网关令牌并移除配置，重启核对关闭状态。已发出的挑战仍按原有效期处理。

## 音视频与会议

基础设施由企业自建 STUN、TURN/TLS、SFU 或采购经审查的媒体服务。按 RTC_CONFIGURATION_GUIDE.md 准备域名、证书、转发端口和监控，注入 HAOCHAT_RTC_STUN_URLS、HAOCHAT_RTC_TURN_URLS、HAOCHAT_RTC_TURN_SHARED_SECRET，HAOCHAT_RTC_CREDENTIAL_TTL_SECONDS 默认 600（仅接受 60 至 3600 秒，TURN 共享密钥至少 32 个可见 ASCII 字符，不含空白或 change-me），HAOCHAT_RTC_SIGNALING_VERSION 默认 v1。HAOCHAT_RTC_ADAPTER 设为 webrtc 只提供短期 ICE 凭据。Android 缺经审查的 RtcMediaEngine，会议缺可用的 SFU 适配器，HAOCHAT_RTC_MEETING_ADAPTER 保持 disabled。HAOCHAT_RTC_ENABLED 和企业媒体策略保持关闭。适配后需双端实测双向媒体、强制中继、切网、撤权、挂断释放与多人会议，回退先禁用企业策略和总开关，排空会话再撤销服务。

## 外部 Office

企业采购或自建有授权的在线编辑服务。由服务管理员提供专用端点、回调密钥和隔离测试租户。预留 HAOCHAT_DOCUMENT_OFFICE_ENDPOINT、HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET。端点必须使用不带账号、查询、片段的 HTTPS 地址。回调密钥独立生成，至少 32 个可见 ASCII 字符，不含空白或 change-me。若清单显示“已填参数，待接入”，表示格式检查通过，仍不能打开外部编辑器。目前只注册 disabled，HAOCHAT_DOCUMENT_OFFICE_ADAPTER 不得直接填厂商名称。需先实现 ExternalOfficeAdapter 与受控回写、版本冲突处理，确认租户文件策略、逐项权限、回调校验和审计后才可启用。回退按 DOCUMENT_COLLABORATION_CONFIGURATION_AND_ROLLBACK.md 停止新编辑、核对在途版本、关闭策略，保留原生文档。

## Android 离线提醒

当前仅有 WorkManager 周期补偿，周期参数为 15 分钟，实际执行受系统和网络调度影响，不能保障即时来电。厂商接入需由企业在目标手机厂商开发者平台登记应用包名和签名、申请推送服务和测试设备。现阶段无厂商 SDK、服务端路由或可用配置键。后续须审核依赖和隐私协议，服务端托管供应商密钥，绑定租户、账号与设备，注销时撤销。推送只作唤醒，鉴权后回拉，验证多端、换号、静音、重复唤醒和拒绝系统通知权限，回退关闭厂商通道保留补偿。

## 部署前检查

使用 PRIVATE_DEPLOYMENT_CONFIGURATION.md 的 ConfigurationDoctor。device-code、login-code 只做离线配置检查，密钥至少 32 字符，网关地址不能带账号、查询或片段。DELIVERY_DISABLED 表示未配置，DELIVERY_CONFIGURATION_VALID 仅说明格式满足预检。DELIVERY_CONFIGURATION_INVALID 时检查缺失项并重新注入，避免输出变量值。仅注册 disabled 的 Office、会议适配器不得自行开启。RTC 的 STUN 和 TURN 列表各限 32 个，使用小写协议名、有效主机与可选 1–65535 端口，至少一个 turns 地址，turns 不接受 UDP，禁止空项、用户信息、路径及无关查询。先配置 TLS 再升级只使用 turn 的环境。RTC 预检另需显式指定 HAOCHAT_RTC_PREFLIGHT_HOST 与 HAOCHAT_RTC_PREFLIGHT_PORT，连通不等于媒体可用。

## 私有 Compose 部署

复制 deploy/private/private.env.example 到仓库外部配置目录，保持本机审核关闭。基础文件 deploy/private/compose.private.yaml 已映射 STUN、TURN、信令版本和凭据寿命。仅在授权测试环境有投递网关时添加对应覆盖文件。

| 启用的地址变量 | 在基础文件后追加的 Compose 参数 | HAOCHAT_SECRETS_DIR 下独立文件 |
|---|---|---|
| HAOCHAT_DEVICE_CODE_WEBHOOK_URL | -f deploy/private/compose.device-code.yaml | device_code_webhook_token |
| HAOCHAT_PHONE_CODE_WEBHOOK_URL 或 HAOCHAT_EMAIL_CODE_WEBHOOK_URL | -f deploy/private/compose.login-code.yaml | verification_webhook_token |

两种可同时启用。密钥文件各用独立单行内容，不少于 32 字符，只允许目标服务读取，禁止写入 private.env。运行 tools/operations/Test-HaoChatPrivateConfiguration.ps1 -EnvironmentFile 指向外置文件，脚本自动选择覆盖文件并执行 compose config。实际部署时必须手动使用同一组 -f 参数和 --env-file，检查宿主环境无同名覆盖。镜像入口 app-entrypoint.sh 读取挂载文件，旧镜像无此逻辑。基础部署不依赖新增文件。预检通过不等于服务可达。回退时关入口、移除相应覆盖和地址、重建获批实例，再撤销对应令牌。

## 依赖审计与备份恢复

- 审计管理员从 NVD 官方渠道申请有效 API Key，通过受控环境注入 HAOCHAT_NVD_API_KEY，仅供 tools/quality/Invoke-DependencyAudit.ps1 使用。此项不写入应用配置、Compose 或交接材料。启动前确认外部数据源可用和缓存更新时间，留存脱敏时间戳与报告。历史缓存不能代替新鲜审计。
- 生产备份由企业安全负责人指定 KMS 或 HSM 服务、受控密钥和独立恢复角色。当前 Backup-HaoChatPrivate.ps1 禁止生产备份和任意加密命令，没有可以直接启用的生产 KMS 配置键。接入并审核加密适配器后才可安排生产数据演练。按 BACKUP_RESTORE_RPO_RTO.md 使用隔离资源和脱敏样本验证恢复，目标为 20 GiB 数据库和 50 GiB 文件在基线规格下 60 分钟，当前尚无该规模的通过证据。

## 离线配置核对

tools/operations/Test-HaoChatOperationsAssets.ps1 的 EvidenceDirectory 参数指向仓库外新目录。脚本核对本页列出的变量名与示例、应用绑定、部署预检和网关密钥文件映射。只检查静态材料，不读取真实密钥或验证供应商投递。实际私有部署仍需单独运行配置预检。
