# HC-NIGHT-20261216-17-ANDROID-ADMIN-RTC-UX 开发交接单

## 交付标识

- 需求名称：Android 企业管理、移动运维安全、产品视觉一致性与 RTC 移动加固合并夜间交付
- 子需求：`HC-ANDROID-ADMIN-001`、`HC-ANDROID-ADMIN-OPS-001`、`HC-ANDROID-PRODUCT-UX-003`、`HC-RTC-MOBILE-003`
- Git 分支：`master`
- 基线 HEAD：`e023a3eab0e9688b927306e24fddadf660681324`
- 交接时间：2026-12-17 Asia/Shanghai
- 开发者：Codex
- 验收条件：`docs/acceptance/HC-ANDROID-ADMIN-001.md`、`docs/acceptance/HC-ANDROID-ADMIN-OPS-001.md`、`docs/acceptance/HC-ANDROID-PRODUCT-UX-003.md`、`docs/acceptance/HC-RTC-MOBILE-003.md`
- 夜间原始验收快照：`F:\HaoChat-LocalData\iterations\2026-12-16-17-mobile-admin-rtc-ux\evidence\`

## 实现范围

### 企业移动管理

- Android 仅先请求 `/api/v1/admin/access`。只有服务端返回 `enterpriseAdmin=true` 才展示企业管理域；普通成员不展示入口，也不请求企业管理数据。
- 原生管理工作区覆盖本租户概览、部门/岗位、成员检索和生命周期、角色/数据范围、群治理、登录/邀请摘要、审批/考勤/文件/文档策略摘要、RTC/会议策略与最近质量摘要。
- 生命周期动作复用既有服务端确认词和审计边界，并由 Android 提交租户/操作者绑定幂等键；RTC 移动策略新增兼容端点 `PATCH /api/v1/admin/enterprise/rtc/policy/mobile`，强制 2–500 字原因、`CONFIRM_RTC_POLICY_CHANGE` 和幂等键。
- 邀请 token、秘密、聊天正文、文件/文档内容不进入移动管理页面。创建/撤销邀请、角色授予等未形成完整移动二次确认的操作明确引导至浏览器强流程，不伪造可用按钮。
- 手机采用紧凑分区标签，宽屏采用导航栏；覆盖加载、空、错误、离线、无权限、重试、敏感页面截屏保护和会话过期清理。

### 平台、运维与安全移动管理

- 企业、平台运营、运维和安全审计是四个独立域。平台/运维/安全域除现有服务端角色外，每次请求还校验当前会话设备属于当前用户/租户且为 `TRUSTED` + `NORMAL`。
- 新增只读低基数接口 `GET /api/v1/admin/platform/mobile-summary` 与 `GET /api/v1/admin/operations/mobile-summary`，响应在固定最多 50 条租户/告警/审计元数据窗口内分页；每次读取记录页码/页大小审计，并限制为每身份/IP 每分钟 30 次。
- 运维摘要覆盖运行/存储状态、备份新鲜度、实时 Outbox、Webhook 重试/死信、开放平台应用/Webhook/Bot 数量，以及 RTC/会议/Office/Webhook/邮件/短信就绪度。
- 安全审计员可在既有服务端授权、原因、确认词、幂等和审计边界内处置告警；运维角色只读。跨租户修改、临时接管、冒充、导出、备份恢复、凭据轮换/吊销和生产发布在移动端不可用，并说明必须进入更强浏览器/审批流程。
- 投影不包含秘密、令牌、消息/文件/文档正文、SDP、ICE candidate、媒体内容或完整 IP。

### Android 产品体验与 Preview

- 在既有 HaoChat 设计系统上统一消息、聊天、通讯录、工作台、我的、文档、审批、考勤、RTC 与管理页面的标题层级、卡片/表单、状态反馈、暗色、系统栏和紧凑/宽屏结构；保留各页面不同的信息层级。
- 管理与 RTC 主要页面已拆出纯展示 Surface。`AdminAndRtcPreviews.kt` 提供企业管理手机/宽屏、运维、安全暗色、会议大厅和一对一失败关闭 Preview；不构造 ViewModel、不联网、不读取真实数据。
- 本轮没有生成截图。当前没有已连接模拟器；虽有停止的 AVD 定义，但当前源码视觉冒烟需要被明确禁止的 APK 打包/安装，证据为 `evidence/emulator-visual-smoke-blocked.md`，状态 `BLOCKED_EMULATOR_VISUAL_SMOKE`。

### RTC/会议移动加固

- 发起前明确 AUDIO/VIDEO 意图，检查麦克风/摄像头、网络和隐私边界；提供来电通知接听/拒绝、呼叫状态、未接/历史和用户可读诊断。
- 一对一页面覆盖静音、摄像头开关/切换、听筒/扬声器/有线/Bluetooth、音频焦点、接近传感器、视频亮屏、重连、弱网提示和 PiP 边界。
- 修正媒体成功顺序：接听后必须先取得短期媒体会话，再由本机适配器 `prepare` + `start` 成功，最后才调用服务端 `connected`；媒体控制只有真实 `CONNECTED` 才改变 UI 状态。当前 `DisabledRtcMediaEngine` 始终失败关闭，绝不显示“媒体已连接”、不进入 PiP，也不宣称可听/可见。
- 群会议提供显式加入前大厅、列表/宫格、活跃发言展示、主持/联席主持治理、弱网/重入提示、录制同意边界和屏幕共享隐私说明。屏幕共享当前因禁用适配器保持不可用，不请求伪造权限或启动伪前台服务。
- 未引入任何媒体二进制；没有在日志或审计中增加 SDP/ICE/媒体内容。

## 权限与数据

- `TENANT_ADMIN`：只管理当前租户；服务端仍校验租户、角色和动作。普通成员只能得到布尔访问投影。
- `PLATFORM_OPERATOR`：可信正常设备上的平台低敏只读摘要；无移动跨租户写操作。
- `OPERATIONS`：可信正常设备上的运行/集成/告警/审计只读摘要；不能处置告警。
- `SECURITY_AUDITOR`：可信正常设备上的安全摘要，可复用 `CONFIRM_ALERT_HANDLING` 处置告警。
- 审计：成员生命周期、告警处置和移动 RTC 策略重复相同幂等命令不会重复产生副作用或审计；移动 RTC 策略写 `RTC_POLICY_CHANGED`，元数据增加原因，不含秘密或媒体内容；移动投影读取记录 `MOBILE_*_SUMMARY_VIEWED`。
- 模块边界：治理只通过 `identity.api.IdentityAdministration` 校验设备，通过 `integration.api.OpenPlatformOperationsProjection` 读取开放平台投影；没有跨模块直接修改内部表。

## 接口与兼容

- 新接口：`GET /api/v1/admin/platform/mobile-summary`、`GET /api/v1/admin/operations/mobile-summary`、`PATCH /api/v1/admin/enterprise/rtc/policy/mobile`。
- 复用接口：企业概览、组织、成员生命周期、角色/范围、群摘要、登录/邀请策略、RTC/会议策略和 RTC 质量审计。
- 兼容：既有 `/api/v1/admin/enterprise/rtc/policy` 与浏览器管理端保持不变；新增端点只收紧移动端原因边界。OpenAPI 3.1 契约已同步。
- 稳定失败：沿用 401/403/404/409/429，并补充 `RTC_POLICY_REASON_REQUIRED`、各域幂等键无效/复用冲突和分页参数错误；客户端对 401 清除会话及旧租户状态，对 403 显示角色/设备/数据范围拒绝，对离线显示可重试状态。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 服务端聚焦 | 管理、身份生命周期、RTC、限流、空库与 V42→V43 增量迁移测试 | PASS：24 tests，0 failure/error/skip | `logs/post-review-focused-java-final3.log` |
| 服务端全量 | Java 21 `mvnw.cmd -B -Dspring-boot.repackage.skip=true verify` | PASS：185 tests，0 failure/error/skip，BUILD SUCCESS；测试库关闭后的 Hikari WARN 不影响结果 | `logs/final-java-verify-v43.log` |
| Android 编译、app + core-sync 单元测试、Lint | `gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :core-sync:test :app:lintDebug --no-daemon` | PASS：app 268 + core-sync 11 tests，0 failure/error/skip；Lint 0 error、15 warning | `logs/final-android-gate-v43.log`、`logs/android-counts-v43.txt` |
| Android 编译/聚焦契约 | `:app:compileDebugKotlin` 与管理/RTC/API 契约测试 | PASS | `logs/focused-android-admin-rtc.log`、`logs/post-hardening-android-focused.log` |
| OpenAPI | Python YAML parse + 新增/变更路径断言 | PASS：OpenAPI 3.1.0，116 paths，50 schemas | `logs/openapi-v43-parse.log` |
| 迁移 | 空库 V1→V43、V42→V43 增量、连续性与运维资产检查 | V43 连续追加三类移动管理命令幂等事实；V1–V42 未改写 | `logs/final-java-verify-v43.log`、`logs/operations-assets-v43.log` |
| 视觉冒烟 | ADB/AVD 只读探测 | BLOCKED；无截图、未打包/安装 | `evidence/emulator-visual-smoke-blocked.md` |

## 部署、迁移与回滚

- 配置：没有新增必须环境变量；RTC/会议/Office/邮件/短信沿用既有配置。外部资源的项目位置、官方来源、本地/生产差异见 `docs/RTC_CONFIGURATION_GUIDE.md`。
- 数据迁移：新增连续 V43，创建 identity、rtc、governance 各自拥有的三张移动高风险命令幂等表；只保存租户/操作者、请求指纹、目标/结果元数据。V1–V42 内容和顺序保持不变，没有空迁移；步骤见 `docs/MOBILE_ADMIN_COMMAND_MIGRATION_AND_ROLLBACK.md`。
- 向后兼容：所有既有浏览器/客户端端点保持；新增移动投影为只读，移动 RTC 端点为额外收紧的兼容入口。
- 回滚：先关闭 Android 高风险动作和移动投影，再回退应用；V43/Flyway 历史和命令事实保留审计，必须回退数据库时恢复 V43 前完整备份。已有策略数据仍与旧接口兼容。不得通过回滚放松可信设备、幂等或媒体成功边界。
- 预期停机：无；尚未部署。

## 已知风险、阻塞与未完成

- `BLOCKED_EXTERNAL_RTC_MEDIA_E2E`：缺少经许可证/CVE 审核的 Android WebRTC 引擎、可达 TURN/TLS 与两台独立网络设备。
- `BLOCKED_EXTERNAL_MEETING_MEDIA_E2E`：缺少经审计 SFU/会议/屏幕共享引擎和公网资源。
- `BLOCKED_EXTERNAL_OFFICE_INTEGRATION`、`BLOCKED_PUBLIC_WEBHOOK_E2E`、`BLOCKED_FRESH_NVD_UPDATE` 保持原结论。
- 生产 KMS 备份加密和生产规模恢复仍未获资源/批准；本交付不是生产批准。
- `BLOCKED_EMULATOR_VISUAL_SMOKE`：禁止 APK 打包/安装的本轮约束下，无法把当前源码运行到停止的 AVD；已用 Preview 编译与展示纯函数测试替代结构验证，不冒充截图或运行视觉 PASS。
- 没有完成真实音频/视频、云录制、真实屏幕共享、真实通知后台媒体前台服务或外部媒体 E2E；UI 明确失败关闭。

## 请求独立验收

请 WorkBuddy 仅对本合并交付执行一次独立验收，重点验证：普通成员零管理数据加载、四域角色/可信设备反向路径、跨租户与脱敏分页/限流/读取审计、高风险原因/确认/幂等/审计、Android 管理手机/宽屏/状态/可访问性、RTC 默认禁用引擎绝不显示媒体成功，以及 V1–V43/OpenAPI/回滚边界。中间切片无需单独验收。
