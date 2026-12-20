# HC-DAY-20261219-ANDROID-UX 独立验收报告

## 结论摘要

- **最终结论：PASS**（仅限本报告列明的可复现验收范围，不构成生产发布批准，不宣称设备级/真实媒体/外部投递可用）
- 需求名称与版本：Android 消息与移动协作，需求 V1.2.0（MSG-001/002/004/006/008/009/010、GRP-006/007、DOC-004、CLI-001）+ 移动优先指令；合并 HC-ANDROID-GROUP-LINK-001 至 HC-OPS-SETUP-047 共 47 条验收条件（六轮合并）
- 被验收 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`（master），工作区 438 项跨批未提交变更、暂存 0；本批相对开工基线 218 个增量文件（122 新增 / 96 修改）
- 验收时间：2026-12-19 19:16–19:46（GMT+8）
- 验收者：WorkBuddy（独立验收者，`haochat-acceptance-reviewer` 角色，严格依 `CODEBUDDY.md`）
- 环境：Windows / JDK 21.0.13.1（`.tools/jdk21-extracted`）、Gradle 9.6.0、Node v22.23.4、Docker 26.1.4（Testcontainers postgres:16-alpine / redis:7）、Chrome（隔离浏览器测试）

## 资料与范围

- 需求文件：`C:/Users/m1839/OneDrive/桌面/ch/我的公司/即时通讯软件/HaoChat企业级需求规格说明书_最新版.xlsx`（SHA-256 `27D1E1DD…`，本次**可用**，已核对功能需求表 MSG/GRP/DOC/CLI 等 ID 命中）；`HaoChat项目计划_M1.md`（`0AB81D7E…`）
- 验收条件：`docs/acceptance/HC-DAY-20261219-ANDROID-UX.md`（284 行，47 条条件）
- 开发交接单：`docs/handoffs/HC-DAY-20261219-ANDROID-UX-development.md`（2026-12-19 17:53，目录中最新且此前无对应报告）
- 外置证据：`F:/HaoChat-LocalData/iterations/2026-12-19-android-ux/`（baseline.csv/zip、final-delta.csv、evidence-hashes.csv、validated-runs.csv、verify-delivery.py 等）
- 本次覆盖（验收方**独立重跑**，不采信开发自测、不沿用上批 HTTP 结果）：
  - 服务端全量测试（63 组 315 项）、Android app（117 组 755 项）、core-sync（2 组 19 项）、Lint
  - Web 五组 Node 逻辑测试（37 项）、隔离浏览器管理页交互（8 项）
  - 运维资产、私有/投递配置预检（10 组）
  - 独立 HTTP 反向探针（19 项）：设备码投递 fail-closed、静态资源契约、未认证/跨租户/角色降级、健康端点脱敏
  - 源码哈希基线复核（1108 文件）、迁移版本（V1–V44）、日志脱敏、只读边界
- 本次未覆盖及原因（验收条件明示非目标或外部阻塞，均单列，不判失败）：
  - 设备级/真机/视觉/像素级验收、TalkBack、软键盘、横竖屏、字体、深浅色、相机/SAF/Keystore —— 验收条件明确"不安装设备、不截图、不打 APK/AAB/Release、不访问真机"
  - Release DEX 扫描（SecretLogging 门禁 BLOCKED，`findingCount=0`，仅因缺 `minifyReleaseWithR8/classes.dex`；验收条件不打 Release）
  - 真实 HTTPS 投递、厂商推送、真实媒体/TURN、外部 Office、公网 E2E、生产规模备份恢复 —— 需供应商资源/授权/生产环境
  - 新鲜 NVD CVE / 依赖许可证扫描 —— 无离线漏洞数据源/API Key

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 只读基线复核 | 依 baseline.csv + final-delta.csv 重建 1108 文件期望哈希并逐一比对 | 全一致 | 1108/1108 OK，0 不符/缺失 | PASS | 验收方独立脚本（外置目录） |
| 源码与工作簿一致性 | `python -B -X utf8 verify-delivery.py` | 清单/测试结果/门禁全匹配 | EXIT=0，All matched | PASS | 外置目录 stdout |
| 服务端全量测试 | `./mvnw.cmd -B -o -Dspring-boot.repackage.skip=true -Dsurefire.reportsDirectory=…/reports test`（JDK21） | 全绿、正常退出 | 63 组 315 项 0/0/0，BUILD SUCCESS 23:57，无超时转储 | PASS | `…/backend-test.log`、reports/*.xml |
| 关键新增服务端类 | 核对 XML | 均执行且通过 | DeviceCodeGateway 4、ConfiguredIce 2、RealtimeOutboxRelay 4、Integration 4、ConfigurationDoctor 7、Governance 4、Organization 4、OpenPlatformFlow 5，全 0/0 | PASS | reports/TEST-*.xml |
| Android app 单测 | `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :core-sync:test --rerun-tasks`（JDK21，40 任务强制重跑） | 全绿 | 117 组 755 项 0/0/0 | PASS | `…/android-test.log`、app/build/test-results |
| core-sync 单测 | 同上 | 全绿 | 2 组 19 项 0/0/0 | PASS | core-sync/build/test-results |
| Android Lint | `lintDebug` | 0 错误 | 0 Error / 10 Warning（既有基线） | PASS | lint-results-debug.xml |
| Web Node 逻辑 | `node --test` 五个治理/策略/目录/记录 .mjs | 全绿 | 37/37，0/0/0 | PASS | `…/web/node-logic.log` |
| 隔离浏览器管理页 | `node --test tools/review/Test-HaoChatAdminBrowser.mjs`（隔离 profile、环回端口、禁对外） | 8/8 | 首轮 7/8（organization directory 得 `loaded`，virtual-time-budget=2500ms 边界偶发）；重跑 8/8 | PASS（重跑） | `…/web/browser.log`、`browser-rerun.log` |
| 运维资产 | `Test-HaoChatOperationsAssets.ps1 -EvidenceDirectory <外置>` | PASS | status=PASS，setupVariables=22，迁移 V1–V44 | PASS | accept-ops-1219/operations-assets.json |
| 交付配置预检 | `Test-HaoChatDeliveryConfiguration.ps1 -EvidenceDirectory <新外置>` | 10 组通过 | "Delivery configuration cases passed 10" | PASS | acc-delivery-1219b |
| 迁移 | 隔离库启动 app，观察 Flyway | V1→V44 | Successfully applied 44 migrations, now v44 | PASS | `…/app.log` |
| 静态资源契约 | HTTP GET 3 管理页 + 5 JS | 均 200 | 8/8 200 | PASS | probe-results.json |
| 设备码投递 fail-closed | 默认配置 POST /device-challenges，再 verify | 不泄露验证码、不可验证 | delivered=false、无 reviewCode、hint=未配置、verify 409 | PASS | probe-results.json |
| 跨租户/角色降级/未认证 | /me 未认证、owner 访问治理审计 | 401 / 404 | 401 / 404 | PASS | probe-results.json |
| 日志脱敏 | app.log 正则扫描 bearer/password/webhook token/turn secret | 0 命中 | 4 类均 0 | PASS | 验收方扫描 |
| 只读边界 | 复核 1108 文件哈希、HEAD、暂存 | 全一致 | 1108/1108、HEAD 未变、暂存 0 | PASS | 验收方脚本 + git |

## 企业级专项

- **权限反向测试**：owner（非平台治理角色）访问 `/api/v1/governance/audit` 返回 404（fail-closed），未认证 `/me` 返回 401；未投递设备挑战 verify 返回 409。Web 管理页浏览器测试覆盖匿名、权限拒绝（governance denied）、组织筛选、取消重放、切换身份 8 场景。源码审阅确认服务端逐动作鉴权/审计未改。
- **多租户隔离**：两个独立租户 bootstrap/login 成功，`/me` 返回各自 tenantCode；探针租户每次使用新 code 避免串扰。本批未改租户隔离逻辑（上批 45 项 HTTP 结果未沿用，本批重新验证基本隔离）。
- **文件查看/预览/下载/编辑/转发/外发/删除/恢复权限**：本批预览为 Android 端"仅 PREVIEW、内部读取、离开清空"的客户端行为（HC-DOC-PREVIEW-012/021），服务端文件权限逻辑未改；相关 JVM 逻辑由 Android 单测覆盖，设备渲染/水印/后台恢复明示单列未执行，不宣称通过。
- **消息幂等、重复、乱序、断网和离线补偿**：HC-IM-OUTBOX-022 中继租约经 `RealtimeOutboxRelayTest`(4) + `RealtimeOutboxIntegrationTest`(4) 覆盖（过期认领、失去租约不写成功、错误码区分、指标分离）；HC-SYNC-ORDER-024 顺序归并含固定种子对照在 core-sync 单测覆盖；离线补偿/已读视口等客户端时序由 Android 755 项覆盖。真实断网/多实例未做设备级演练。
- **数据迁移与回滚**：无新增 Flyway 脚本，仍为 V44；隔离库空库 V1→V44 连续迁移成功。回滚按外置 baseline.zip + final-delta.csv 逐文件哈希核对（内存模拟），未在工作区实际回退；源码哈希可支撑逐文件还原。
- **日志、敏感数据与密钥**：app.log 四类敏感模式 0 命中；设备码网关默认关闭，响应无明文验证码；ConfigurationDoctor 输出仅含 code（如 `WEBHOOK_DISABLED`），不含 URL/密钥/目标地址（源码审阅 + ConfigurationDoctorTest 7 项）。
- **依赖安全与许可证**：本批无新增依赖（dependency 未变，运维资产脚本已解析 yaml/json）。新鲜 NVD CVE / 许可证扫描无离线数据源，单列未覆盖。
- **Agent 工具授权/人工审批/失败兜底/审计**：本批无新增 Agent 工具能力；生命周期操作保留既有管理员权限、原因、精确确认词与本人限制（HC-ADMIN-MOBILE-014），由 JVM 单测与静态资源契约覆盖。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| OBS-01 | 观察（非阻断） | 浏览器管理页测试首轮 1 项偶发失败 | 以 `--virtual-time-budget=2500` 运行 Test-HaoChatAdminBrowser 首轮，organization directory 得 `data-verdict="loaded"` 而非 `passed` | 无产品功能影响；重跑 8/8 通过，开发者历史亦 8/8 | `browser.log` / `browser-rerun.log` | 将该用例虚拟时间预算适度上调或加显式就绪等待，消除边界抖动 |
| OBS-02 | 观察（非阻断） | SecretLogging 门禁 BLOCKED | close-gates-01/stages.csv 中 SecretLogging=BLOCKED，缺 `minifyReleaseWithR8/classes.dex` | findingCount=0，源码扫描无命中；验收条件明示不打 Release | `close-gates-01/secret-logging/summary.json` | 需发布 Release DEX 后在发布流水线单独复核 |
| OBS-03 | 观察（非阻断） | 需求规格工作簿为本次首次可用 | 此前批次记录工作簿缺失，本批 verify-delivery.py 引用桌面路径且文件存在 | 无负面影响，事实来源更完整 | verify-delivery.py:9 + 文件 stat | 后续批次继续以该工作簿为第 2 优先级事实来源 |

本批**未发现**可复现的功能、安全、权限、数据完整性或迁移缺陷；无 FAIL 项。上述均为观察项或明示非目标边界。

## 发布建议

- **是否允许进入下一阶段：是**（仅限进入设备授权验收/联调准备阶段；不构成生产发布批准）
- 必须修复项：无（阻断级验收条件全部通过）
- 可接受风险及批准人：设备级视觉/交互、真实媒体/投递、生产恢复、Release DEX、新鲜 NVD 均按验收条件明示单列；需相应环境授权后由发布负责人单独批准，本报告不代为批准
- 重验范围：
  1. 若修复 OBS-01 的虚拟时间抖动，重跑隔离浏览器 8 场景；
  2. 设备授权后按验收条件"后续独立验收建议"覆盖窄屏/大字/横屏/深色/TalkBack/相机/SAF/受控预览进程，以及会议离开结果、聊天已读视口、跨群搜索、群模板变化、通知全量确认、业务空间权限变化等失败—恢复场景；
  3. Release DEX 产出后重跑 SecretLogging；供应商资源就绪后核验真实 HTTPS 投递、RTC/TURN、厂商推送；
  4. 开发方修复后须另建重验报告，不得覆盖本报告。
- 证据路径：`F:/HaoChat/target/acceptance-evidence/hc-day-1219-ux/`（backend-test.log、reports/、android-test.log、web/、probe-results.json、app.log、package.log 等）。
