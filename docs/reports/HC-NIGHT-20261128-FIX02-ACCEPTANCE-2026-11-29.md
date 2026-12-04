# HC-NIGHT-20261128-FIX02 独立验收报告

## 结论摘要

- 最终结论：**FAIL**
- 需求名称与版本：账号多设备、会话隔离与登录身份可见性修复 / `HC-NIGHT-20261128-FIX02`
- 被验收 Commit/hash：仓库仍无首个提交（`git log` 报 `master does not have any commits yet`，`git status` 16 项未跟踪）。以交付文件聚合 SHA-256 `f7a019fb56cec006546565863e5f8e4b1413faad00c098ae4e770a9c2763634d`（新增本报告前验收前后一致；报告创建后按清单逐项复核 132 个基线文件全部 `OK`）和 JAR SHA-256 `57c407ee2f8232a613baa9b3c3dfa107a3293d786e186c0895a149ab01f02e0b` 作为交付指纹。
- 验收时间：2026-11-29 22:37–22:51（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收角色，遵循 `CODEBUDDY.md` 与 `.codebuddy/agents/haochat-acceptance-reviewer.md`）
- 环境：Windows 11 / Git Bash；系统 Java 17.0.10 未用于构建，构建使用项目自带 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；Docker 26.1.4；PostgreSQL 17.7-alpine、Redis 8.4.0-alpine；Node 22.23.4；Chrome/Edge headless。既有 8080/18080 服务未触碰；本次验收实例使用 18094（V10→V11 迁移）和 18095（API/浏览器），测试后已停止。
- 判定说明：9 条可验证验收条件中，AC-01～AC-07、AC-09 取得可复现通过证据；AC-08 存在可复现的审计上下文缺失（DEF-02-01），按规则不得降级为提醒，故结论为 FAIL。其余未覆盖项见下文。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即时通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（只读解析共享字符串；其中“验证、失败和豁免均写入日志”“设备管理/远程退出后令牌立即失效”“审计日志记录登录、权限、文件、审批、管理操作和高风险查询”等条目与本批范围一致，未见与验收条件直接矛盾）。
- 验收条件：`docs/acceptance/HC-NIGHT-20261128-FIX02.md`（9 条可验证条件 + 兼容/迁移/回滚约束）。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261128-FIX02-2026-11-29-development.md`（2026-11-29 21:59 新建，是 `docs/handoffs/` 中唯一无对应报告的最新交付）。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Maven Wrapper、Spring Security、Flyway、PostgreSQL、WebSocket、JUnit/Testcontainers）。
- 报告模板：`docs/reports/ACCEPTANCE_REPORT_TEMPLATE.md`。本报告为新建，未覆盖任何历史报告。
- 本次覆盖：Java 21 全量 60 项回归；V1–V11 全新库迁移；独立 V10 基线库（含 3 条同设备重复活动会话）V11 增量迁移与数据收敛；会话隔离/刷新/退出/设备整体退出 21 项独立 HTTP 反向探针；旧访问令牌、旧刷新令牌、旧实时票据撤销；跨租户设备操作、角色降级、普通成员越权；真实浏览器同设备替换、双设备并存与三账号聊天/群聊流程；登录/刷新/退出/群业务审计上下文数据库核验；日志脱敏、静态 DOM 安全、产品文件只读基线。
- 本次未覆盖及原因：无 Git 基线提交，无法提供提交级 diff（R-01）；项目无 CVE/许可证扫描入口且未授权安装工具（R-02）；备份恢复、生产规模增量、并发/容量、TLS/反向代理、多实例 WebSocket、真实短信/邮件渠道未演练（R-03）；消息重复/乱序/离线补偿与文件逐动作深度浏览器探针未在本批重跑，本批未改动消息幂等/文件权限核心逻辑，改以 60 项自动化回归、真实群聊与代码审计覆盖可适用部分（R-04）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 交付指纹与只读边界 | 计算 `src/tools/docs/pom/mvnw/compose/AGENTS/README/STRUCTURE/CODEBUDDY` 聚合 SHA-256（新增报告前），报告创建后执行 `sha256sum -c` 逐项复核；`git status/log` | 产品/测试/需求/架构/交接单与历史报告不变；仅新建本报告 | 新增报告前聚合哈希一致 `f7a019fb...`；报告后 132/132 基线文件 `OK`；JAR 前后一致 `57c407ee...` | PASS | `target/acceptance-evidence/hc-fix02-product-sha256-before.txt`、`.after.txt` |
| 完整自动化回归 | `JAVA_HOME=<项目JDK21> ./mvnw.cmd -B verify` | 交接单声称 60 项 0 失败/0 错误 | `Tests run: 60, Failures: 0, Errors: 0, Skipped: 0`；`BUILD SUCCESS`； JAR 重新打包后哈希不变 | PASS | `target/acceptance-reviewer-verify-fix02-20261129.log` |
| 全新库 V1–V11 迁移 | `DatabaseMigrationTest` 与各类 Spring Boot 测试的 Testcontainers PostgreSQL | 11 个迁移成功、关键表/字段齐全 | 日志多次显示 `Successfully applied 11 migrations ... now at version v11`；测试全通过 | PASS | `target/acceptance-reviewer-verify-fix02-20261129.log`；`target/surefire-reports/` |
| 独立 V10→V11 增量迁移 | 在 `accreview_fix02_v10` 依次应用 V1–V10 SQL，插入 1 租户/1 用户/1 设备/3 条同设备活动会话及 1 条审计；以 `--spring.flyway.baseline-on-migrate=true --spring.flyway.baseline-version=10` 启动 JAR（18094） | V11 应用成功；历史重复会话收敛为最新 1 条；旧数据保留 | 日志：`Successfully baselined schema with version: 10` → `Migrating ... version 11` → `Successfully applied 1 migration ... now at v11`；活动会话 3→1，保留 `444...443`；租户和历史审计各 1 条保留；唯一索引/新列存在；健康 `UP` | PASS | `target/acceptance-evidence/hc-fix02-v10-db-create.log`、`hc-fix02-v10-seed.sql`、`hc-fix02-v10-migration.out.log`；psql 查询结果见本节文字 |
| `/api/v1/identity/me` 身份字段（AC-04） | 独立探针 GET `/me`，断言企业代码/名称、账号、昵称、角色、deviceId/deviceName/devicePlatform | 全部返回且与令牌绑定设备一致 | 200，字段齐全，`devicePlatform=WEB` | PASS | `target/acceptance-evidence/hc-fix02-api-probe.py`、`.log` |
| 同设备替换与旧令牌失效（AC-01） | 同一 `X-HaoChat-Device-Id` 连续登录两次；旧 access 调 `/me`、旧 refresh 调 `/refresh` | 旧 access/refresh 均 401，新 access 200 | 旧 access 401、旧 refresh 401、新 access 200；设备活动会话数=1 | PASS | `hc-fix02-api-probe.log` |
| 旧实时票据撤销（AC-01） | 旧会话 POST `/api/v1/messaging/realtime-ticket` 后再次登录同设备；服务端查 `realtime_connection_tickets` | 旧会话票据被删除 | 票据签发成功；旧会话替换后该 session 票据行数为 0 | PASS | `hc-fix02-api-probe.py`；`docker exec ... psql` 查询 |
| 跨设备并存与互不误伤（AC-02/07） | 第二设备登录 → 428 → `device-challenges` → `verify`（reviewCode）→ 两设备 `/me` → 退出当前窗口 → 刷新 → 整设备退出 | 两设备可同时在线；退出/刷新不误伤另一设备；整设备退出后令牌失效 | 21/21 探针通过：两设备各 1 活动会话；当前窗口退出后另一设备仍 200；刷新轮换旧令牌 401；整设备退出后 401 | PASS | `hc-fix02-api-probe.log` |
| 权限反向与跨租户（AC-03） | A 租户令牌对 B 租户设备执行 remote-logout；普通成员读生命周期列表、自升管理员；越权拒绝后目标仍可用 | 404/403 拒绝，不泄露/不误伤 | 跨租户设备退出 404，B 令牌仍 200；成员列表 403；自升角色 403 | PASS | `hc-fix02-api-probe.log` |
| 审计上下文正向（AC-08 部分） | 对探针租户查询 `audit_events` 按事件类型统计 `device_id/session_id` 非空比例 | 登录成功、刷新、退出、远程退出、用户创建及群业务审计带上下文 | `LOGIN_SUCCEEDED 3/3`、`TOKEN_REFRESHED 1/1`、`LOGOUT 1/1`、`DEVICE_REMOTE_LOGOUT 1/1`、`USER_CREATED 1/1`；浏览器租户 `GROUP_*` 审计全部带上下文 | PASS | `hc-fix02-api-probe.log`；psql 分组查询 |
| 审计上下文反向（AC-08） | 同一探针租户查询 `DEVICE_CHALLENGE_VERIFIED` 与同时刻新建的 `auth_sessions` 行 | 新设备验证成功这一登录事件应带可用设备/会话上下文 | `DEVICE_CHALLENGE_VERIFIED` 的 `device_id`、`session_id` 均为 NULL；同一时间戳会话 `377cc536...` 与设备 `a971730e...` 均存在 | **FAIL** | `target/acceptance-evidence/hc-fix02-audit-gap.log`；代码 `IdentityService.java:452-454` |
| 浏览器会话隔离（AC-05/06/07/09） | `node tools/review/Verify-HaoChatSessionIsolationBrowser.mjs`（全新租户、本机审核验证码开启） | 6 项检查 PASS | `status: PASS`，6/6：身份展示、同设备旧窗口/旧连接失效、活动会话数、双设备并存、当前窗口退出不误伤、整设备退出回登录页 | PASS | `target/acceptance-evidence/hc-fix02-session-browser.log` |
| 浏览器三账号聊天/群聊（AC-09） | `node tools/review/Verify-HaoChatThreeAccountBrowser.mjs`（全新 admin/member/member2，均 ACTIVE） | 8 项检查 PASS，实时消息与角色变更生效 | `status: PASS`，8/8；三账号实时收到群消息，管理员变更、退群、群主转让与解散均通过 | PASS | `target/acceptance-evidence/hc-fix02-three-account-browser.log`、`hc-fix02-browser-accounts.log` |
| 聊天页静态安全与文案（AC-05） | `grep -c innerHTML/textContent`；检查 `currentUser/currentContext` 与退出按钮文案 | 不使用 `innerHTML`；固定显示企业/账号/角色/设备；退出按钮为“退出当前窗口” | `innerHTML=0`、`textContent=77`；`index.html:130,141,236,320,321` 与预期一致 | PASS | `src/main/resources/static/chat/index.html` |
| 日志与敏感数据 | 对验收应用日志、迁移日志、Maven 日志执行 `Bearer|password=|refreshToken|accessToken|验证码|PREFIX!` 计数；审计 metadata 正则扫描 | 0 命中 | 三份日志均 0；审计 metadata 敏感正则 0 | PASS | `target/acceptance-evidence/hc-fix02-*.log`；psql 查询 |
| 探针输入修正说明 | 首轮 API 探针使用中文设备名作为 HTTP 头，`latin-1` 编码失败；改为 ASCII 设备名后重跑 | 探针错误不作为产品缺陷 | 21/21 PASS 以修正后证据为准 | PASS（非产品问题） | `hc-fix02-api-probe.log` |

## 企业级专项

- 权限反向测试：21 项独立 HTTP 探针中覆盖跨租户设备远程退出 404、普通成员读取生命周期列表 403、普通成员给自己升管理员 403；拒绝后原资源仍可用。浏览器三账号流程进一步验证普通成员退群、管理员角色实时生效、群主转让与显式确认解散。自动化测试 60 项覆盖其他越权/角色降级路径。
- 多租户隔离：两个全新租户分别 bootstrap；A 租户令牌无法退出 B 租户设备（404），B 租户会话未被误伤；`/me` 与设备列表均按令牌绑定的 tenant/user 查询。测试库与验收库相互独立，未使用生产数据。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批未改动文件权限核心逻辑，未重跑逐动作浏览器探针；全量 60 项回归中 `SecureFileApiTest`/`SecureFileFlowTest` 通过，文件审计写入点静态核验包含 `device_id/session_id`；作为 R-04 未覆盖项保留。
- 消息幂等、重复、乱序、断网和离线补偿：本批仅涉及实时票据与会话绑定，已验证旧票据删除、票据绑定 session/device/tenant、旧窗口实时连接断开及三账号实时消息投递；幂等/乱序/离线补偿未重跑（R-04）。
- 数据迁移与回滚：全新库 V1–V11 通过；独立 V10 基线库（3 条同设备活动会话）升级到 V11 后仅保留最新 1 条，其余标记撤销，租户/用户/历史审计保留，唯一索引与新列存在。回滚方案按交接单：停止写入、保留新增可空字段与索引、恢复升级前备份；未做备份恢复演练（R-03）。
- 日志、敏感数据与密钥：三份日志与审计 metadata 敏感模式 0 命中；前端无 `innerHTML`；引导令牌仅经本地请求头传递，未进入日志。
- 依赖安全与许可证：项目未提供 CVE/许可证扫描入口，且验收角色不得安装新工具，未形成扫描证据（R-02）。
- Agent 工具授权、人工审批、失败兜底和审计：本批交付不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-02-01 | 阻断（AC-08 未满足） | 新设备验证成功的登录审计缺少设备 ID 与会话 ID | 1) 开启本机审核验证码并启动服务；2) bootstrap 全新租户，第一台 WEB 设备登录；3) 第二台设备登录得到 428，调用 `/device-challenges` 获取 `reviewCode`，调用 `/device-challenges/{id}/verify` 成功；4) 查询该租户 `audit_events` 中 `DEVICE_CHALLENGE_VERIFIED`，并查询同时刻 `auth_sessions` | 该事件 `device_id`、`session_id` 均为 NULL，而同一时间戳确有会话 `377cc536-9d28-4a41-859f-733976a0bdb6` 与设备 `a971730e-a8cb-4714-a8c1-3d34f23531a7`；新设备验证这一登录路径无法按设备/会话追溯，违反 AC-08，不满足“登录...审计记录包含可用的设备 ID 和会话 ID” | `target/acceptance-evidence/hc-fix02-audit-gap.log`；`src/main/java/com/haochat/identity/IdentityService.java:452-454` | 在 `verifyDeviceChallenge` 写入 `DEVICE_CHALLENGE_VERIFIED` 时传入 `deviceId` 与 `tokens.sessionId()`；补充针对该事件的设备/会话非空回归断言；另建重验报告，不覆盖本报告 |

补充说明：首轮 Maven 命令因外层 PowerShell 日志编码/超时被中断、首轮探针因中文 HTTP 头输入错误失败，均属验收工具输入问题，已修正后重跑，最终证据以修正后日志为准；不作为产品缺陷，也不作为通过证据。

## 发布建议

- 是否允许进入下一阶段：**否**（AC-08 存在可复现阻断项 DEF-02-01）。
- 必须修复项：补齐 `DEVICE_CHALLENGE_VERIFIED` 审计的设备/会话上下文并增加回归测试；修复后重新执行完整 `verify`、21 项 API 探针、两组浏览器脚本、V10→V11 增量迁移及审计上下文反向查询。
- 可接受风险及批准人：R-01（无 Git 基线）、R-02（无 CVE/许可证扫描）、R-03（备份恢复/生产规模/TLS/多实例 WebSocket/真实渠道未演练）、R-04（消息幂等与文件逐动作未本批重跑）均需产品/安全负责人书面批准后方可进入生产阶段；本报告不代替批准。
- 重验范围：保留本报告及全部历史报告，针对修复后的新交付新建重验报告；至少复跑 60 项回归、DEF-02-01 专门反向探针、会话浏览器 6 项、三账号浏览器 8 项、V10→V11 增量迁移、日志脱敏与产品文件只读基线核验。
