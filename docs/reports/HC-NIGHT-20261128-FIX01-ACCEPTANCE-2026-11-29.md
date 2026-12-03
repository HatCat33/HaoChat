# HC-NIGHT-20261128-FIX01 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：人工体验账号新设备登录修复 / `HC-NIGHT-20261128-FIX01`
- 被验收 Commit/hash：**无**。`master` 分支仍无提交（`git log` 报 `does not have any commits yet`），工作区 16 个顶层条目全部未跟踪。以只读文件聚合指纹、可复现 JAR 指纹与测试/探针证据绑定本次交付：
  - 产品与文档 131 个文件聚合 SHA-256：`99bd8d762c1550f0084b538f4dc7fcb5da893702e47d007bb75bac697562f5e1`（验收前后两次一致，不含本报告）
  - `target/haochat-server-0.1.0-SNAPSHOT.jar` SHA-256：`9444a305c94e5a6da2f73101df8eb00dbedd2fae29517de0917f7f798fee0eac`（全量 `verify` 重新打包前后一致，45,810,560 字节）
- 验收时间：2026-11-29 10:48–11:00（Asia/Shanghai）
- 验收者：WorkBuddy（`haochat-acceptance-reviewer`，独立验收）
- 环境：Windows / Git Bash；系统 Java 17.0.10 未用于构建，构建与运行使用项目内 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；Node 22.23.4；Docker 26.1.4 + PostgreSQL 17.7-alpine + Redis 8.4.0-alpine；Chrome/Edge headless + CDP。既有人工审核服务 18080 未停止、未改动；验收独立实例使用 18092（审核模式）和 18093（默认模式），验收后均已停止。
- 判定说明：`docs/acceptance/HC-NIGHT-20261128-FIX01.md` 的 8 条可验证条件全部取得可复现证据：56 项 Java 回归 0 失败/0 错误；真实浏览器验证首设备登录、未知设备挑战、Enter 与按钮两种提交、成功后进入聊天页；默认模式 API 与浏览器均不暴露验证码且提示联系管理员；验证码哈希/次数/重放/跨挑战隔离成立；三账号状态未被验收污染；`demo-*` 生命周期脚本在变更前拒绝。未发现可复现的功能、安全、权限、数据完整性或迁移缺陷。未覆盖项与既有风险按实列明，不掩饰、不降级。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（只读，经 ZIP/XML 解析共享字符串，未安装依赖）。命中条目包括“多因素与新设备验证：新设备登录触发邮箱/短信二次验证；未验证新设备无法访问企业数据；验证、失败和豁免均写入日志”“失败次数触发限流与风控”“设备远程退出/禁用与令牌失效”“审计日志防篡改”。工作簿与本次验收条件未见直接业务规则矛盾；“真实短信/邮件投递”在工作簿中为能力要求、在本次验收条件中明确为非目标，按验收条件执行，不自行改写范围。
- 验收条件：`docs/acceptance/HC-NIGHT-20261128-FIX01.md`（8 条）。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261128-FIX01-2026-11-29-development.md`（2026-11-29 10:40）。这是 `docs/handoffs/` 中最新且此前无对应报告的交付；本次未重复验收历史批次。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS，模块边界自动化检查纳入回归）。
- 本次覆盖：AC1–AC8；Web 登录页新设备闭环（自动建挑战、输入区、按钮/Enter 提交、登录后进入聊天）；显式本机审核开关与正式默认值；验证码过期/次数/重放/哈希/跨挑战隔离；全新体验企业三账号 `ACTIVE` 状态、群聊、文件与消息协作真实浏览器流程；`demo-*` 破坏性脚本前置拒绝；全量 Java 回归；日志脱敏与静态 DOM 安全；Flyway v10 校验。
- 本次未覆盖及原因：真实短信/邮件供应商接入（交接单列为非目标，R-02）；CVE/许可证扫描入口不存在且禁止安装新工具（R-03）；备份恢复、生产规模增量、并发容量、TLS/反向代理、多实例 WebSocket 未演练（R-05）；本批未执行代码/脚本回滚演练，仅核对交接单回滚方案（R-06）；未访问生产系统或真实客户数据。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 只读边界 | 验收前后对 `src/`、`pom.xml`、`mvnw*`、`docs/`、`tools/`、`.codebuddy/` 及顶层配置逐文件 SHA-256 聚合；`git status --short`；历史报告 mtime 核对 | 产品代码/测试/需求/架构/交接单不变，历史报告不覆盖 | 两次聚合摘要均为 `99bd8d76...`；Git 仍为 16 个未跟踪条目；`docs/reports/` 仅新增本报告 | PASS | 本报告“结论摘要”；`docs/reports/` 列表 |
| AC8 全量 Java 回归与打包 | `JAVA_HOME=<项目内 JDK21> ./mvnw -B verify` | 56 项，0 失败/0 错误；JAR 生成 | `Tests run: 56, Failures: 0, Errors: 0, Skipped: 0`；`BUILD SUCCESS`；JAR SHA-256 与交接单前构建一致 | PASS | `target/acceptance-reviewer-verify-fix01-20261129.log`；`target/surefire-reports/TEST-*.xml` |
| AC1/5 设备与登录（自动化） | `IdentityFlowTest`（7 项）、`DirectMessagingApiTest`（6 项）、`IdentityLifecycleApiTest`（2 项） | 首设备信任、未知设备 428、挑战哈希/重放/超次/过期、禁用即时撤权 | 全部通过；重放 409、超次 409、过期 409、禁用后令牌 401 | PASS | `target/surefire-reports/TEST-com.haochat.identity.*.xml`、`TEST-com.haochat.messaging.DirectMessagingApiTest.xml` |
| AC1 首设备/未知设备（API，双模式） | `python target/acceptance-evidence/hc-fix01-api-probe.py local/default`，全新 `e2e-*` 租户，18092/18093 | 首设备 200、新设备 428 | 两种模式下均 200 / 428 | PASS | `hc-fix01-local-probe.log`、`hc-fix01-default-probe.log` |
| AC2 Web 新设备闭环（真实浏览器） | `node target/acceptance-evidence/hc-fix01-browser-probe.mjs`，全新租户 `e2e-browser-fix01-*`，18092 | 自动创建挑战、显示 6 位验证码、Enter 与按钮提交后进入聊天页 | 4/4 项通过；`status: PASS`，含 “Enter 提交验证码后进入聊天页”“验证按钮提交后进入聊天页” | PASS | `target/acceptance-evidence/hc-fix01-browser-probe.log`；探针脚本同目录 |
| AC3 正式默认安全值（API + 浏览器） | 18093 不设置审核开关；默认模式探针 + `HAOCHAT_PROBE_DEFAULT_MODE=1` 浏览器探针 | 响应无 `reviewCode`、`delivered=false`；页面不显示输入区并提示联系管理员 | `delivered=false`、无验证码字段、未投递挑战验证 409；页面错误提示为“新设备验证暂不可用：未配置已验证的投递渠道。请联系管理员。”，输入区保持隐藏 | PASS | `hc-fix01-default-probe.log`、`hc-fix01-default-browser.log`；`application.yml:54` 默认 false |
| AC4 审核模式边界（API + 浏览器） | 18092 显式 `HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED=true` | 仅审核环境返回一次性验证码并提示正式环境不显示 | `delivered=true`、`channelHint=本机审核页面（仅当前本地环境）`；页面提示含“正式环境不会在页面显示验证码” | PASS | `hc-fix01-local-probe.log`、`hc-fix01-browser-probe.log` |
| AC5 验证码安全规则 | 重放/5 次错误/错误凭据/跨挑战探针；DB 查询 `code_hash` | 409/401/401/401；仅存哈希 | 重放 409、超次后正确码 409、错误凭据建挑战 401、跨挑战码 401/401；DB `code_hash` 与 `sha256(challengeId:码)` 前缀一致，无明文码列 | PASS | `hc-fix01-local-probe.log`、`hc-fix01-cross-challenge.log`；`device_verification_challenges` 查询结果 |
| AC6 三账号与协作（真实浏览器） | 三组开发者脚本在 18080 全新体验企业上重跑 | 三账号仍 ACTIVE；聊天/群治理、文件、消息协作通过 | 三脚本 `status: PASS`；DB 复核 `demo-20261129104512` 的 admin/member/member2 均 ACTIVE | PASS | `hc-fix01-three-account.log`、`hc-fix01-three-account-file.log`、`hc-fix01-message-collab.log`；`psql` 状态查询 |
| AC7 人工企业保护 | `HAOCHAT_EP05_TENANT=demo-... node Verify-HaoChatDeviceLifecycleBrowser.mjs` | 变更前拒绝运行 | 脚本第 16 行抛出“拒绝在人工体验企业执行破坏性账号生命周期验收”，未启动浏览器/未发起变更；三账号状态仍 ACTIVE | PASS | `hc-fix01-lifecycle-demo-guard.log` |
| 迁移与Flyway校验 | 两个独立实例启动日志；`DatabaseMigrationTest` | schema v10 校验通过，无新迁移 | 日志显示 `Successfully validated 10 migrations`、`Current version ... 10`；交接单声明本批无数据迁移 | PASS | `hc-fix01-live-local.out.log`、`hc-fix01-live-default.out.log`；`TEST-com.haochat.migration.DatabaseMigrationTest.xml` |
| 日志脱敏与 DOM | 对应用日志计数密码前缀/Bearer/ERROR；静态计数 `innerHTML`/`textContent` | 0/0/0；不使用 innerHTML | 18080 与两个独立实例日志均 0 命中；`innerHTML=0`、`textContent=77` | PASS | `target/user-review/haochat.{out,err}.log`；三个 `hc-fix01-live-*.out.log`；`src/main/resources/static/chat/index.html` |

说明：开发者提供的 `Verify-HaoChatNewDeviceLoginBrowser.mjs` 与本验收方首次复用其在 18080 的探针均在“首台 Web 设备登录”处超时。排查显示该企业 admin 已有 4 台 TRUSTED 设备（`account_devices` 查询），任何新设备都会按契约返回 428，脚本“首设备直接登录”的前置条件不成立；这不是产品缺陷。验收方改用全新 `e2e-*` 租户重跑同一浏览器流程，全部通过（R-04）。原失败日志保留于 `target/acceptance-evidence/hc-fix01-new-device-login.log`，不作为通过证据，也不作为产品失败证据。

## 企业级专项

- 权限反向测试：本批变更集中在登录/设备挑战与浏览器脚本。执行了错误凭据不得创建挑战（401）、已投递挑战重放（409）、超次后正确码仍拒绝（409）、跨挑战验证码互用（401/401）、默认模式未投递挑战不可验证（409）。生命周期脚本对 `demo-*` 的前置拒绝在变更前生效。角色/资源反向与跨租户隔离另由全量回归覆盖（普通成员策略/生命周期/文件动作 403、跨租户与群目标 404、重要消息自确认 403），本批未改变相关服务端授权逻辑。
- 多租户隔离：所有探针使用独立 `e2e-*` 租户，挑战、设备、令牌均绑定租户/用户/设备；全新租户之间无串扰。既有租户隔离自动化断言在 `IdentityFlowTest`、`SecureFileApiTest`、`GroupApiTest` 中全部通过。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未变更文件权限代码；三账号文件浏览器脚本通过，覆盖群内上传/可见、安全文本渲染、水印预览、授权撤销后群来源权限保留、软删除恢复、普通成员策略入口隐藏；全量回归中的文件专项 7 项通过。
- 消息幂等、重复、乱序、断网和离线补偿：本批未变更消息核心；`MessageCollaborationApiTest`、`DirectMessagingFlowTest` 相关断言与消息协作浏览器脚本通过，覆盖编辑/撤回实时同步与搜索不泄露、引用/转发/收藏/重要确认/策略隐藏。
- 数据迁移与回滚：本批无数据库迁移（交接单与验收条件一致）；两实例 Flyway v10 校验通过。回滚方案为停止服务、回退代码与审核脚本后重建，明确禁止关闭生产新设备保护；未执行真实回滚演练（R-06）。
- 日志、敏感数据与密钥：18080 与两个验收实例的应用日志对测试密码前缀、`Bearer`、ERROR 级别均为 0 命中；验证码仅以 `sha256(challengeId:码)` 形式入库；引导令牌仅通过环境注入，启动脚本在启动子进程后清除环境变量（源码核对）。
- 依赖安全与许可证：`pom.xml` 未配置 CVE/许可证扫描入口；按只读边界未安装扫描工具，本次不宣称该项 PASS（R-03）。
- Agent 工具授权、人工审批、失败兜底和审计：本批交付不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| — | — | 未发现可复现的阻断/严重缺陷 | 56 项回归 + 双模式 API 探针 + 真实浏览器流程 + 三账号脚本全部通过 | — | 本报告“执行记录” | — |
| R-01（既有） | 一般 | 无 Git 提交与提交级差异 | `git -C F:/HaoChat log` → `does not have any commits yet` | 无法给出 commit hash 与 Git 回滚点 | `git status --short`；本报告聚合 SHA-256 | 后续批次建立基线提交 |
| R-02（范围） | 一般 | 真实短信/邮件投递未接入 | 交接单“已知风险”；默认模式探针显示 `未配置已验证的投递渠道` | 正式环境新设备验证只能提示联系管理员，不能远程投递 | `hc-fix01-default-probe.log`、`hc-fix01-default-browser.log` | 接入已验证渠道后补验 |
| R-03（既有） | 一般 | 依赖 CVE 与许可证扫描入口缺失 | `pom.xml` 无 OWASP/license 插件 | 无法给出依赖安全结论 | `pom.xml` | 建立扫描门槛后单独报告 |
| R-04（本次） | 一般 | 新设备浏览器脚本对存量可信设备租户不可直接复用 | 对含 TRUSTED 设备的租户运行 `Verify-HaoChatNewDeviceLoginBrowser.mjs` → 等待“首台设备登录”超时；查询 `account_devices` 可见 4 台 TRUSTED | 仅影响验收脚本的可重复执行，不影响产品新设备判定 | `hc-fix01-new-device-login.log`；`account_devices` 查询；全新租户下 `hc-fix01-browser-probe.log` PASS | 脚本增加“全新租户或清理设备”前置检查；验收以全新租户证据为准 |
| R-05（既有） | 一般 | 备份恢复、生产规模增量、并发容量、TLS/代理、多实例 WebSocket 未演练 | 交接单“已知风险”及本次未做演练 | 生产上线仍需专项批准 | 交接单；本报告未覆盖项 | 生产专项演练后再决定发布 |
| R-06（既有） | 一般 | 回滚仅核对方案，未实际演练；测试日志存在 Testcontainers 关闭后 Hikari 告警 | 交接单回滚章节；`grep 'Failed to validate connection' target/acceptance-reviewer-verify-fix01-20261129.log` | 回滚有效性未取得实证；告警仅测试上下文噪声，真实服务日志无该告警 | 同上日志；应用日志扫描结果 | 发布前执行回滚演练；收敛测试上下文释放 |

## 发布建议

- 是否允许进入下一阶段：**是，仅限提交用户统一审核**。本批为 FIX01 修复批，按交接单约定不代替生产发布批准。
- 必须修复项：无阻断/严重项。R-04 建议在后续批次改进脚本前置检查，但不构成本批发布阻断。
- 可接受风险及批准人：R-01～R-06 需用户在决定是否进入生产或下一开发批次时明示接受；本验收不代替生产发布批准。
- 重验范围：若修复产品代码、测试、审核脚本或真实投递渠道，保留本报告并新建重验报告；至少重跑 `./mvnw -B verify`、双模式 API 探针、真实浏览器新设备闭环、`demo-*` 生命周期拒绝探针，并复核三账号状态与日志脱敏。
