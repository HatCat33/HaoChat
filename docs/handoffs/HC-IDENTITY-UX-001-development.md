# HC-IDENTITY-UX-001 开发交接

## 交付概览

- 需求：企业邀请、邮箱/手机验证码认证、后台策略配置与 Android 核心视觉升级。
- 迁移：V36，新增企业登录策略、通用身份验证码挑战并扩展邀请使用控制。
- 服务端：公开登录策略、验证码请求/验证、邀请检查/接受；管理员策略、邀请创建/列表/撤销；限流、审计、租户隔离和设备绑定。
- Android：密码/邮箱/手机三种登录方式、验证码页、邀请加入流程；登录页、主题、悬浮导航、会话搜索和会话卡片视觉深化。
- Web：组织管理页新增登录策略和企业邀请管理。
- 投递：邮箱/短信使用可替换 HTTP Webhook；默认不返回本地验证码，开发环境需显式开启。

## 最终验证

- 服务端全量回归：139 项，0 失败、0 错误、0 跳过，`BUILD SUCCESS`；证据 `F:\HaoChat-LocalData\iterations\2026-12-12-auth-ui\server-full-test.log`。
- 身份/API/空库迁移聚焦回归：17 项，0 失败、0 错误、0 跳过；证据 `identity-test2.log`。
- V35→V36 真实 PostgreSQL 增量迁移：1 项通过，确认已有企业、用户和邀请保留，默认登录策略正确且不产生伪造挑战；证据 `v35-v36-migration-test.log`。
- Android：app 单元测试 230 项与 core-sync 11 项通过，合计 241 项，0 失败/错误/跳过；Debug Kotlin 编译和 Lint 通过；证据 `android-test1.log`、`android-compile1.log`、`android-final-gates.log`。
- OpenAPI：`yaml.safe_load` 解析通过，OpenAPI 3 契约共 48 个 path；证据 `openapi-yaml-check.log`。
- 完整性：`git diff --check` 无空白错误；禁止文件扫描和身份投递相关凭据形态扫描通过；证据 `git-diff-check.log`、`forbidden-files-scan.log`、`sensitive-scan.log`。
- 依赖 CVE：本轮未新增依赖，沿用既有 `BLOCKED_FRESH_NVD_UPDATE`，不得解释为生产安全审计通过。

## 配置

- `HAOCHAT_EMAIL_CODE_WEBHOOK_URL`：邮件验证码投递端点。
- `HAOCHAT_PHONE_CODE_WEBHOOK_URL`：短信验证码投递端点。
- `HAOCHAT_VERIFICATION_WEBHOOK_TOKEN`：可选 Bearer 凭据，不提交仓库。
- `HAOCHAT_LOCAL_REVIEW_VERIFICATION_CODE_ENABLED`：仅本地开发可设为 true，正式环境保持 false。

## 迁移与回滚

- 部署时从 V35 执行 V36；旧账号默认继续启用密码登录，邀请注册开启，公开注册关闭。
- 应用回退时保留 V36 表和列，旧版本会忽略新增结构；正式数据级回滚依赖升级前备份，不删除已创建账号和审计事实。
- 紧急停用验证码登录可在后台关闭邮箱和手机渠道，并保留密码登录。

## 已知边界

- 未提供真实 SMTP/短信供应商凭据，因此代码完成可替换投递协议与明确失败语义，真实外部送达需部署环境配置后复验。
- `openRegistrationEnabled` 本轮仅提供企业策略存储和后台开关，不包含无邀请公开注册流程。
- 未生成 APK、未发布生产、未自动提交或推送 Git。
