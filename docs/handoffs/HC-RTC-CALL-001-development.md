# HC-RTC-CALL-001 开发交接单

## 交付标识

- 需求名称：一对一语音通话 MVP 与可部署媒体边界
- 需求版本：1.0
- Git 分支：master
- Commit/hash：基线 `e023a3e`；未 commit/push
- 交接时间：2026-12-13（Asia/Shanghai）
- 开发者：Codex
- 验收条件：`docs/acceptance/HC-RTC-CALL-001.md`
- 仓库外证据：`F:\HaoChat-LocalData\iterations\2026-12-13-rtc-call`

## 实现范围

- 已实现：一对一创建/邀请/振铃/接听/拒绝/取消/挂断/忙线/超时/断线/重连；单调版本、事件序号、幂等命令、过期/乱序拒绝、多设备接听决胜、对端离线、租户/成员/拉黑/可信设备校验、通话审计和历史。
- 已实现：`rtc.signaling.v1` SDP/ICE 信令，经既有事务 Outbox/WebSocket 投递；64 KiB/120 秒边界，信令正文不进入通用审计和日志。
- 已实现：默认拒绝媒体适配器与 `webrtc-ice-v1` 短期 ICE/TURN REST 凭据适配器；长期 coturn 共享密钥仅从环境变量读取。
- 已实现：Android 单聊呼叫入口、呼出/来电/振铃/连接/通话/重连/结束/错误 UI、麦克风权限、听筒/扬声器、静音、音频焦点、蓝牙权限声明、来电通知、前后台安全入口；媒体未配置时不显示接通。
- 已实现：企业管理端本租户 RTC 开关、媒体开关、容量、范围、振铃/重连超时与只读审计；无 Web 通话客户端。
- 已实现：V38、OpenAPI、信令契约、错误语义、ADR-0004、RTC 配置指南、迁移/回滚、STRUCTURE、双份项目计划同步。
- 明确未实现：多人会议、视频、屏幕共享、云录制、生产部署/发布、APK/设备安装、付费 SaaS 绑定。
- 明确未实现：未引入外部 Android WebRTC 二进制引擎；真实媒体 E2E 依赖公网 TURN/TLS/网络与后续经许可证/CVE 审计的引擎。
- 关键设计：控制面和媒体面分离；REST/持久事件是恢复依据，WebSocket 只做低延迟；企业策略和部署能力双开关；所有媒体缺失路径 fail closed。

## 权限与数据

- 受影响角色：企业成员可操作本人参与的一对一通话；企业管理员可配置本租户策略并读本租户通话审计。
- 服务端授权点：认证、租户、单聊成员、有效成员分类、双方拉黑、可信设备、动作角色、期望版本、状态、租户容量和媒体配置。
- 多租户隔离：V38 所有运行表包含 tenant_id 与复合外键；不可见对象返回 404；管理查询固定 actor.tenantId。
- 审计事件：`RTC_CALL_CREATED`、各终态/连接态 `RTC_CALL_*`、`RTC_SIGNAL_SENT`、`RTC_POLICY_CHANGED`；不记录 SDP/ICE 正文、令牌或共享密钥。
- 数据迁移：`V38__one_to_one_rtc_calls.sql`，已有租户默认关闭。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 服务端全量 | `mvnw.cmd verify`（Java 21） | PASS；150 项、0 failure/error，BUILD SUCCESS | `maven-verify.log` |
| RTC/架构聚焦 | `-Dtest=ModuleBoundariesTest,RtcCallFlowTest,DisabledRtcMediaAdapterTest,RtcCallIncrementalMigrationTest test` | PASS；15 项 | `rtc-final-focused.log` |
| 迁移 | 空库 V1→V38、V37→V38 | PASS | `maven-verify.log`、`rtc-final-focused.log` |
| Android 编译/单测/core-sync/lint | Gradle `--rerun-tasks` 四门槛 | PASS；40/40 executed；app 244、core-sync 11，0 failure/error；Lint BUILD SUCCESSFUL | `android-final-gates.log`、`android-test-counts.txt` |
| OpenAPI/信令解析 | Python YAML 解析及 RTC 路径断言 | PASS | `contract-parse.log` |
| Diff/敏感/禁止文件 | `git diff --check`、凭据模式、APK/AAB/JKS/keystore 扫描 | PASS；无真实凭据与禁止文件 | `git-diff-check.log`、`credential-scan-final.log`、`forbidden-files.log` |
| 真实媒体端到端 | 公网 TURN/TLS + 两设备独立网络 | BLOCKED_EXTERNAL_RTC_INFRASTRUCTURE | `docs/RTC_CONFIGURATION_GUIDE.md` |

`mvn verify` 结束阶段出现测试容器关闭后的 PostgreSQL connection-refused/Hikari 警告及既有 JaCoCo 类文件不匹配警告，但测试汇总 150/0/0 且 Maven 最终 BUILD SUCCESS；聚焦 RTC 重跑 15/0/0 无代码失败。

## 部署、迁移与回滚

- 配置变化：见 `docs/RTC_CONFIGURATION_GUIDE.md`。核心变量：`HAOCHAT_RTC_ENABLED`、`HAOCHAT_RTC_ADAPTER`、`HAOCHAT_RTC_STUN_URLS`、`HAOCHAT_RTC_TURN_URLS`、`HAOCHAT_RTC_TURN_SHARED_SECRET`、`HAOCHAT_RTC_CREDENTIAL_TTL_SECONDS`。
- 配置位置：`src/main/resources/application.yml`、`.env.example`；租户策略 `/admin/enterprise`。
- 官方获取网站：WebRTC `webrtc.org`、coturn 官方 GitHub、Android Developers；完整地址见配置指南。
- 本地/生产差异：本地可保持媒体关闭验证安全拒绝；生产必须公网域名、受信 TLS、UDP/TCP/TLS 回退、多实例、监控、带宽容量、密钥轮换和压测。
- 数据迁移/兼容/回滚：见 `docs/RTC_CALL_MIGRATION_AND_ROLLBACK.md`；首选关闭策略并回退代码且保留审计，彻底回退使用升级前备份，禁止篡改 Flyway 历史。

## 已知风险

- `BLOCKED_EXTERNAL_RTC_INFRASTRUCTURE`：缺公网域名、TLS、TURN、独立网络设备，不能验证 relay 候选、NAT 穿透和真实弱网重连。
- Android 当前没有经本批许可证/CVE 审计的 WebRTC 媒体二进制引擎，因此代码只允许进入 CONNECTING 并安全失败；不得宣传为可听见音频的生产通话。
- 新鲜 NVD/许可证审计沿用项目既有 `BLOCKED_FRESH_NVD_UPDATE`；本批服务端未增加 Maven/Gradle 第三方依赖，coturn 镜像仍需部署前固定 digest 并审计。
- 未打 APK、未安装设备、未发布；麦克风永久拒绝、蓝牙耳机、音频焦点抢占、来电通知和 OEM 后台行为需验收方在真实设备复验。
- 需要验收方重点验证：跨租户/拉黑/离线/忙线、多设备接听、信令过期/重复、媒体 503 安全拒绝、管理端只读审计和日志无信令正文。
