# 移动联调与集成配置接口 v1

## 匿名连接检查

`POST /api/v1/system/echo` 保留原有 JSON message 字段、100 字符上限及现有校验错误。Android Debug 向规范 HTTPS 根地址提交临时 UUID，要求 HTTP 200、application/json、不超过 2048 字节、X-Request-Id 和 message 同时原样返回。检查不携带账号、Cookie 或设备标识，不跟随重定向。它只验证接口兼容性。

本机联调代理使用同一接口，额外发送 `X-HaoChat-Tunnel-Check: mobile-test-v1`。仅明确选择隔离测试、环境为 development 或 test、限流开启、初始化及两种本机回显关闭时，响应附带同名同值字段。缺标记拒绝转发。本字段不作为登录或权限凭据。外部请求的同名字段不会转发。

## 运维配置状态

`GET /api/v1/admin/operations/integrations`。无查询参数和请求体。使用既有 Bearer 会话，要求 OPERATIONS 和当前有效可信设备。通过时审计 INTEGRATION_CONFIGURATION_VIEWED，只记录域、操作者、租户及关联请求等元数据。无会话返回 401，角色或设备条件不足返回 403，沿用既有错误格式。禁止在临时 ngrok 入口访问。

HTTP 200 返回只读数组，元素具有 name、status、code、detail 四个字符串字段。数组不包含端点、密钥、验证码、用户信息、风险事件或审计内容。与移动运维摘要 readiness.capabilities 使用相同字段。新增 RTC_ENGINE、ANDROID_PUSH 和 DEVICE_CODE，旧客户端应忽略未识别项。只有 READY 且 CONFIGURED 表示已声明配置，没有任何值证明端到端通过。BLOCKED 表示关闭、缺配置、配置不完整或适配未完成。投递不完整为 DELIVERY_CONFIGURATION_INVALID。现有客户端接口、信令、错误码和数据库 V44 兼容。

集成状态由实例启动配置派生，刷新重新读取当前实例的投影。配置变更需由部署管理员在受控环境注入并重启实例。Web 管理端没有写密钥或对外发起探测的接口。

## 外部服务补充

- Office 保持 BLOCKED。未设置沿用 BLOCKED_EXTERNAL_OFFICE_INTEGRATION。仅提供部分字段、非合规 HTTPS 或密钥形态不合格时为 OFFICE_CONFIGURATION_INVALID。预留字段形态齐全返回 OFFICE_ADAPTER_PENDING。非 disabled 适配器返回 OFFICE_ADAPTER_UNAVAILABLE。检查不访问外部地址。
- ICE 凭据有效期 60 至 3600 秒，TURN 共享密钥至少 32 个可见 ASCII 字符，不含空白与 change-me（忽略大小写）。过去依赖期限自动纠正或短密钥的测试环境须先改配置。越界时拒绝新媒体凭据，适配器继续返回 503 RTC_MEDIA_UNAVAILABLE。
- 原生表格排序和矩形粘贴仅产生一次现有本地表格编辑，仍按原草稿和版本保存契约提交，无新增接口。

## 登录验证码投递与部署检查

登录投递新增请求头 Idempotency-Key，值为 challengeId，JSON 和 2xx 受理语义不变。新设备仍只接受 200 和 204。两个网关使用独立凭据，仅接受 HTTPS 且无用户信息、片段、查询，有效端口，令牌至少 32 个可见 ASCII 字符，不含空白或 change-me。旧测试环境需先更新配置，否则阻止外发并按投递失败处理。不跟随跳转。无新增用户登录接口。

配置医生沿用 v1 输出与迁移退出码 30，新增 DATABASE_MIGRATION_HISTORY_INVALID 和 DATABASE_MIGRATION_HISTORY_UNREADABLE。恢复脚本状态 INVALID 后返回失败。具体维护及回退见 UPGRADE_ROLLBACK_PRIVATE_DEPLOYMENT.md。
