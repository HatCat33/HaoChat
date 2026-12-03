# HC-NIGHT-20261128 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：2026-11-28 夜间累计交付 / `HC-NIGHT-20261128`，合并闭环 `HC-EP-02`、`HC-EP-03`、`HC-EP-04`、`HC-EP-05`、`HC-EP-06`
- 被验收 Commit/hash：**无**。`master` 分支尚无提交（`git log` 报 `does not have any commits yet`），工作区 16 个顶层条目全部未跟踪。以文件 SHA-256 指纹、构建产物 SHA-256、测试报告和数据库状态绑定证据。
- 验收时间：2026-11-29 05:00–05:20（Asia/Shanghai）
- 验收者：WorkBuddy（`haochat-acceptance-reviewer`，独立验收）
- 环境：Windows / Git Bash；系统 Java 17.0.10（未用于构建），构建使用项目内 JDK 21.0.13.1（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；PostgreSQL 17.7-alpine、Redis 8.4.0-alpine（Docker 26.1.4）；Node 22.23.4。既有审核服务占用 18080（未触碰），增量迁移探针使用 18092。
- 判定说明：五份验收条件共 56 条可验证条目，阻断级条目均取得可复现证据；全量回归 55 项 0 失败/0 错误/0 跳过，JAR SHA-256 与交接单一致，独立 V5→V10 增量迁移与服务端反向探针全部通过。未发现可复现的功能、权限、数据完整性或迁移缺陷。未覆盖项列明，不擅自降级或掩饰。

## 资料与范围

- 需求文件：`C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat企业级需求规格说明书_最新版.xlsx`（只读解析）。相关条目包括 GRP-003/005、MSG-006/007/008/009/010/011、NTF-001、DOC-005/006/008、IAM-004/005/006、SCH-001、SEC-004/008 及“会话安全”工程规范。工作簿与验收条件未发现直接业务规则矛盾；工作簿中若干 P0 条目被批准验收条件明确列为非目标或外部资源范围（如真实短信/邮件投递、审批内核），作为范围张力 R-01 记录，不自行改写业务规则。
- 验收条件：`docs/acceptance/HC-EP-02.md` 至 `HC-EP-06.md`。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261128-2026-11-29-development.md`（2026-11-29 03:58）。这是 `docs/handoffs/` 中最新且此前无对应报告的交付；本次未重复验收历史批次。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、模块边界通过自动化规则检查）。
- 本次覆盖：Java 21 全量回归与打包；V1–V10 全新迁移（测试容器）+ 独立 V5 基线库 V6–V10 增量迁移；群治理/公告/@/禁言/成员可见性/会话偏好/通知；文件上传校验、票据绑定与撤权、版本/回收站/授权/保全/水印/策略；设备挑战/令牌撤销/账号生命周期/离职双人审批；消息引用、收藏、编辑留痕、撤回、转发、重要确认、搜索、租户策略与留存清理；服务端权限反向、跨租户隔离、消息可靠性、文件动作权限、日志脱敏与静态 DOM 安全。
- 本次未覆盖及原因：CVE/许可证扫描入口不存在且禁止安装新工具（R-03）；备份恢复、生产规模增量、并发/容量、TLS/反向代理、多实例 WebSocket 未演练（R-04）；四组浏览器脚本未由验收方重跑，原因为交接单中的 `demo-accounts.json` 普通账号已被前次离职交接置为 `LEFT`，本次以服务端探针 + 自动化 UI 静态断言替代（R-05）；真实短信/邮件挑战投递缺少已验证供应商（R-07）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 只读边界 | 新建本报告前，对 `src/`、`pom.xml`、`mvnw*`、`docs/`、`tools/` 逐文件 SHA-256 汇总并复核；`git status --short` | 产品代码/测试/需求/架构/交接单未变，历史报告未覆盖 | 两次聚合摘要均为 `8d46ec8e12db12a23eb10235891536c9be4efc16f386d0d5f891420bdf07671b`（汇总范围不含本报告）；Git 仍为 16 个未跟踪顶层条目；`docs/reports/` 仅新增本报告 | PASS | 本报告“执行记录” |
| 全量回归与打包 | `JAVA_HOME=<项目内 JDK21> ./mvnw -B verify` | 全部测试通过，JAR 生成 | `Tests run: 55, Failures: 0, Errors: 0, Skipped: 0`；`BUILD SUCCESS`；JAR 45,809,538 字节，SHA-256 `1FB367A37B194AA81E15A6307701473634DC6F636ECF2A3D7CB87C909CA458CA`，与交接单一致 | PASS | `target/acceptance-reviewer-verify-20261129.log`；`target/surefire-reports/TEST-*.xml`；`target/haochat-server-0.1.0-SNAPSHOT.jar` |
| 全新库迁移 V1–V10 | `DatabaseMigrationTest`（Testcontainers PostgreSQL 17.7） | 10 个迁移成功，关键表齐全 | `flywayCreatesInitialSchema` 通过；群治理、文件、设备、消息协作相关表与列断言通过 | PASS | `target/surefire-reports/TEST-com.haochat.migration.DatabaseMigrationTest.xml` |
| 独立 V5→V10 增量迁移 | 手工应用 V1–V5 SQL 至 `accreview_night_inc_20261129`，插入 1 租户/1 用户；以 `--spring.flyway.baseline-on-migrate=true --spring.flyway.baseline-version=5` 启动 JAR（18092） | V6/V7/V8/V9/V10 依次增量执行；原数据保留 | 日志显示 baseline v5、五次 `Migrating schema` 与 `Successfully applied 5 migrations ... now at version v10`；历史为 `5,6,7,8,9,10` 全 success；租户=1、用户=1；新表 `group_chats/stored_files/account_devices/message_edit_history` 存在；健康 200 | PASS | `target/acceptance-evidence/hc-night-inc-20261129.out.log`；`docker exec ... psql` 查询结果 |
| 服务端反向探针（15 项） | `python target/acceptance-evidence/hc-night-reverse-probe.py`（18080，新建两个本地测试账号） | 越权/隐藏/自确认/转发目标均按契约拒绝 | 15/15 PASS：消息策略读写、生命周期列表、文件策略写入均按角色 403/200；重要消息发送者自确认 403；普通发送者看不到待确认 ID（0）而群主可见（2）；非成员目标转发 404 | PASS | `target/acceptance-evidence/hc-night-reverse-probe.py`、`.log` |
| 群治理与会话偏好 | `GroupFlowTest.governanceAnnouncementMentionsAndPreferencesEnforceServerPolicies`、`GroupApiTest.importantMessageRejectsSenderConfirmationAndHidesPendingMemberDetailsFromOrdinarySender` | 角色、禁言、公告幂等、@所有人、成员列表可见性、偏好隔离 | 全部断言通过；普通成员改资料/发 @所有人/成员列表/禁言期间发送均 403；偏好按用户隔离 | PASS | `target/surefire-reports/TEST-com.haochat.group.*.xml` |
| 文件安全与生命周期 | `SecureFileFlowTest`、`SecureFileApiTest` | 签名/类型拒绝、票据绑定与过期、来源撤权隔离、版本/软删除/保全/授权/策略 | 伪装与 EXE 415；跨租户 404；错用户/错动作/过期票据 403；仅撤 `MANUAL` 后 `DIRECT/GROUP` 来源仍可用；保全下彻底删除 409；策略普通用户 403 | PASS | `target/surefire-reports/TEST-com.haochat.file.*.xml` |
| 设备与账号生命周期 | `IdentityFlowTest`、`IdentityLifecycleApiTest`、`DirectMessagingApiTest.disablingUserClosesExistingRealtimeConnection` | 首设备信任、挑战哈希/次数/重放/过期、令牌即时失效、离职双人批准、跨用户 404 | 未知设备 428；重放/过期/超次 409/401；禁用后 REST/刷新令牌 401、WebSocket 断开；自批离职 403、第二管理员批准幂等 | PASS | `target/surefire-reports/TEST-com.haochat.identity.*.xml`、`TEST-com.haochat.messaging.DirectMessagingApiTest.xml` |
| 消息协作与可靠性 | `MessageCollaborationApiTest`、`DirectMessagingFlowTest`、`GroupFlowTest` | 引用/编辑留痕/撤回后搜索不泄露、转发源与目标校验、幂等/顺序/游标补偿、策略管理员限定 | 全部通过；撤回后收藏不返回正文；合并/单条转发校验成员关系；重复 `clientMessageId` 返回同一消息；214 条游标补齐；普通成员策略读写 403 | PASS | `target/surefire-reports/TEST-com.haochat.collaboration.*.xml`、`TEST-com.haochat.messaging.*.xml` |
| 模块边界 | `ModuleBoundariesTest`（4 项） | 跨模块仅通过公开 API/事件 | 4/4 PASS | PASS | `target/surefire-reports/TEST-com.haochat.architecture.ModuleBoundariesTest.xml` |
| DOM 与日志脱敏 | `grep -c innerHTML src/main/resources/static/chat/index.html`；对审核日志计数测试密码前缀、Bearer、错误 | 不使用 `innerHTML`；日志无密码/令牌/票据/正文 | `innerHTML=0`，`textContent=74`；`accreviewmember=0`、`AcCreview!=0`、`Bearer =0`、`ERROR=0`；`haochat.err.log` 0 字节；增量迁移日志 `level=ERROR` 0 | PASS | `src/main/resources/static/chat/index.html`；`target/user-review/haochat.{out,err}.log`；`target/acceptance-evidence/hc-night-inc-20261129.out.log` |

说明：反向探针首轮曾对普通成员策略写入返回 400。排查为探针请求体 `retentionDays=1` 低于服务端 `@Min(30)` 校验，属探针输入错误；改为合法值 30 后返回契约要求的 403。首轮失败不作为产品缺陷，也不作为通过证据；最终证据以修正后 `hc-night-reverse-probe.log` 为准。

## 企业级专项

- 权限反向测试：15 项独立 HTTP 探针全部通过；覆盖普通成员读取/修改租户消息策略、生命周期列表、文件策略、重要消息自确认、普通发送者确认明细、非成员转发目标。自动化测试另覆盖跨租户/非成员/被移除成员的 404 与角色降级 403，服务端逐动作校验，不依赖前端隐藏。
- 多租户隔离：SQL 与服务方法均绑定 `tenant_id`；跨租户文件/群/消息/设备/生命周期目标统一 404；确认明细仅群主/管理员可见。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：四类基础动作与版本、恢复、重命名、移动、复制、软删除、恢复、彻底删除、授权/撤权分别审计；票据最长 5 分钟且绑定租户/用户/文件/动作；撤权/软删除/移群/解散/版本变更使旧票据失效；`MANUAL` 撤权不破坏 `DIRECT/GROUP` 来源权限；外发策略默认关闭且普通用户不可改；保全/留存下彻底删除 409。
- 消息幂等、重复、乱序、断网和离线补偿：重复 `clientMessageId` 返回同一消息；并发序号连续唯一；游标分页 214 条补齐；编辑/撤回 WebSocket 通知触发重新同步；撤回后搜索、收藏、转发快照不返回原正文。
- 数据迁移与回滚：独立 V5 基线库依次应用 V6–V10 成功且保留原租户/用户；回滚方案为停止新版本、恢复升级前备份、回退应用版本，禁止修改 Flyway 历史。未做备份恢复演练（R-04）。
- 日志、敏感数据与密钥：审核日志与增量迁移日志未发现测试密码前缀、Bearer、令牌或错误级别记录；引导令牌、验证码、文件正文未进入日志；新建测试账号名与密码在日志中 0 命中。
- 依赖安全与许可证：仓库 `pom.xml` 未配置 CVE/许可证扫描入口；按只读边界未安装扫描工具，本次不宣称该项 PASS（R-03）。
- Agent 工具授权、人工审批、失败兜底和审计：本批交付不含 Agent 功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| — | — | 未发现可复现的阻断/严重缺陷 | — | — | 55 项回归 + 15 项反向探针 + 增量迁移全部通过 | — |
| R-01（范围张力） | 一般 | 需求工作簿部分 P0 条目被验收条件列为非目标 | 对照工作簿 GRP-004/MSG-003/IAM-004/SEC-004 与各验收条件“非目标”章节 | 真实短信/邮件投递、审批内核、客户端水印等不在本批闭环 | 工作簿只读解析；`docs/acceptance/HC-EP-02.md`～`HC-EP-06.md` | 由用户在后续批次决定范围，不自行补写 |
| R-02（既有） | 一般 | 无 Git 提交与提交级差异 | `git -C F:/HaoChat log` → `does not have any commits yet` | 无法给出 commit hash 与 Git 回滚点 | `git status --short`；本报告聚合 SHA-256 | 修复/重验前建立基线提交；当前以文件与 JAR 指纹绑定 |
| R-03（既有） | 一般 | 依赖 CVE 与许可证扫描入口缺失 | 检查 `pom.xml` 无 OWASP/license 插件 | 无法给出依赖安全结论 | `pom.xml` | 建立扫描门槛后单独报告 |
| R-04（既有） | 一般 | 备份恢复、生产规模增量、并发/容量、TLS/反向代理、多实例 WebSocket 未演练 | 交接单“已知风险”及本次未做演练 | 生产上线仍需专项批准 | 交接单第 60–74 行；本报告未覆盖项 | 生产专项演练后再决定发布 |
| R-05（本次新增） | 一般 | 浏览器 UI 脚本未由验收方重跑 | `demo-accounts.json` 中 member/member2 已被前次离职交接置为 LEFT，脚本登录会失败 | 三账号 UI 主流程依赖开发者记录；本次以服务端探针与静态 DOM 断言替代 | `target/user-review/demo-accounts.json`；`hc-night-reverse-probe.log` | 需要时用全新体验账号重跑四组脚本并另建重验报告 |
| R-06（既有） | 一般 | 测试日志出现 Testcontainers 关闭后 Hikari 告警 | `grep 'Failed to validate connection' target/acceptance-reviewer-verify-20261129.log` | 仅测试上下文资源释放噪声，不影响 55 项通过；真实服务日志无该告警 | 同上日志；`target/user-review/haochat.out.log` | 后续收敛测试上下文释放 |
| R-07（既有） | 一般 | 新设备挑战无已验证短信/邮件供应商 | 交接单“已知风险”；`IdentityFlowTest` 通过测试适配器注入挑战 | 真实新设备投递不能宣称成功 | 交接单第 74 行；`IdentityFlowTest` | 接入已验证渠道后补验 |

## 发布建议

- 是否允许进入下一阶段：**是，仅限提交用户统一审核**。按交接单约定，新的夜间开发须在用户审核结论之后进行。
- 必须修复项：无。
- 可接受风险及批准人：R-01～R-07 均需用户在决定是否进入生产/下一开发批次时明示接受；本验收不代替生产发布批准。
- 重验范围：若修复产品代码、测试、迁移或补充浏览器证据，保留本报告并新建重验报告；至少重跑 `mvnw.cmd verify`、15 项反向探针、V5→V10 增量迁移及受影响的 UI 脚本。
