# HC-EVE-20261220-CONNECT 开发交接单

## 交付标识

- HaoChat 移动联调、文档表格与外部服务配置，2026-12-20，北京时间 16:59 至 22:00，开发者 Codex。仅开发自测，待 WorkBuddy 独立验收。
- master / e023a3e。未暂存、未提交、未推送。HEAD 不含累计成果。开工 442 项 Git 状态，1,113 个非忽略仓库文件。
- 条件见 docs/acceptance/HC-EVE-20261220-CONNECT.md，契约见 docs/contracts/HC-EVE-20261220-CONNECT.md。前序 HC-DAY-20261220-IM 待独验，最近限定 PASS 为 HC-DAY-20261219-ANDROID-UX。

## 实现范围

1. HC-ANDROID-SERVER-001 至 003。登录页 Debug 专用 HTTPS 地址、匿名 Echo、60 秒确认、恢复默认地址。前台与后台读取同一来源，旧代次不能写回会话。设备标识、工作区和语音缓存分区。
2. HC-TUNNEL-001 至 008。tools/local/HaoChat-Tunnel.cmd 复用本机 ngrok，显式开启，随机回环代理限制路由、转发头、大小和 WebSocket。新请求复核，存量聊天每 15 秒复核，失败断开。详见 docs/MOBILE_TEST_TUNNEL.md。只执行 check 和本机测试，没有开放公网。
3. HC-ADMIN-SERVICE-001 至 003。Web 和 Android 展示九项能力。服务端只读投影与本地固定提示，无密钥读写。
4. HC-DOC-SORT-001、HC-DOC-PASTE-001、HC-DOC-ROW-001。原生表格支持文本或十进制整行稳定排序、矩形粘贴、预览确认、撤销重做和失权保护。宽表纵向阅读、筛选、回原格见 docs/DOCUMENT_COLLABORATION_CONFIGURATION_AND_ROLLBACK.md。
5. HC-RTC-CHECK-001、HC-RTC-PREFLIGHT-004、HC-OFFICE-CHECK-001。TURN 与期限一致检查、系统网络和权限动态更新、Office 参数状态。
6. HC-VERIFY-GATEWAY-001、HC-OPS-INTEGRATIONS-001。验证码网关共享传输与校验，增加登录挑战幂等头。私有部署检查见 docs/EXTERNAL_SERVICE_SETUP.md、docs/PRIVATE_DEPLOYMENT_CONFIGURATION.md。
7. HC-OPS-SCHEMA-044。隔离 PostgreSQL 复现 V44 被 V42 检查误判。预检及恢复工具核对版本、缺口、重复及失败记录。

## 权限与数据

- 独立配置入口要求可信设备和 OPERATIONS，成功审计 INTEGRATION_CONFIGURATION_VIEWED。移动摘要沿用原权限。管理接口不经临时代理开放。仅使用隔离测试企业与账号。
- 登录、组织和文档沿用服务端认证、租户隔离和动作权限。只读用户可逐行查看已授权内容。排序和粘贴进入原编辑器，正式发布沿用 EDIT_CONTENT、CREATE_VERSION、版本校验及审计。下载、转发、外发、删除、恢复和管理权限不变。
- 配置状态不证明实际到达或连接。未使用真实收件人或用户文件。

## 验证记录

证据根目录 F:/HaoChat-LocalData/iterations/2026-12-20-connect。CMD 启动，Java 21，Maven Wrapper 和 Gradle 离线。定向复测与全量有重叠，不累加。

| 检查项 | 执行方法 | 结果 | 证据 |
|---|---|---|---|
| 服务端 | mvnw.cmd -B -o -Dhaochat.test.localRelay=true test | 331 通过，0 跳过 | server-full.log、server-full-surefire |
| 版本核对 | DoctorMigrationTest 与 ConfigurationDoctorTest | 旧版复现，修复后 9 通过 | doctor-red.log、doctor-01.log |
| 代理与 Spring | TunnelEchoIntegrationTest 启用 Node，隔离 PostgreSQL | 真实回显及匿名目录拒绝通过 | relay-spring-02.log、relay-spring-02-surefire |
| Android | :app:testDebugUnitTest、:core-sync:test --rerun | 798 与 19 通过 | android-final-xml、core-final-xml |
| 文档与 Lint | :app:lintDebug 及基线脚本 | 文档 75 通过，Lint 0 错误、既有 10 警告 | reading-01.log、lint-03.log |
| Web 与联调 | Node 测试及隔离 Chromium | 52 和 9 项通过 | web-final.log、browser-02.log |
| 私有配置 | Test-HaoChatDeliveryConfiguration 和 OperationsAssets | 25 场景通过、V1 至 V44 连续 | private-01/cases.json、final-Test-HaoChatOperationsAssets.log |
| Android 静态检查 | Manifest、Storage、SecretLogging 脚本 | 前两项通过，后者扫描 194 文件零发现，缺 Release DEX 阻塞 | final-Test-HaoChatAndroid*.log |

中间失败记录保留。首次跨阶段编译未包含新方法，重编通过。新增编辑回调遗漏 Debug 预览，已补齐。超限夹具原先替换大字段使正文缩小，改为空列追加并断言 2 MiB 错误。Lint 曾新增两处偏好设置警告，改用后台写入和同步回滚，未修改基线。

## 部署、迁移与回滚

- 没有新增 SQL、依赖或打包。数据库目标 V44，配置医生见 docs/UPGRADE_ROLLBACK_PRIVATE_DEPLOYMENT.md。部署脚本辅助文件须同目录分发。历史 V42 恢复演练不代表 V44 通过。
- 默认关闭测试隧道，启用与撤回需重启隔离测试实例。先 stop、核对外部入口已关、关闭开关，退出测试账号并恢复构建地址。回滚客户端前核对草稿、退出登录。验证码网关和 TURN 须先更新配置，不能启用不合规地址或短令牌。
- delta.csv 包含仓库与外置计划。baseline.zip 为本批开工状态。按 before 和 after 哈希逐个核对，只还原本批文件，遇到后续修改立即停止并人工合并。不得从 HEAD 覆盖。snapshot.py check 只模拟逆向差异，不实际恢复。

## 已知风险与独验关注

- 模拟器优先。需另获授权验证界面、系统授权、窄屏键盘、旋转、TalkBack、域名切换、聊天重连、草稿与失权。独验重点核对非运维和不可信设备拒绝、配置无明文、整行排序与矩形粘贴一次撤销、跨服务会话隔离。
- 未接通真实 WebRTC、TURN/TLS/SFU、外部 Office 编辑与回写、邮件短信及厂商推送。未运行新鲜 NVD 审计、生产 KMS 或规模恢复。没有生产发布授权。
- 原回环测试于北京时间 20:54 左右同时中断，原因未确认。soak-01、watch、catalog-soak 各记录 429、367、21 个完整周期，均无正常结束标记。原持续时长目标未完成。合成升级连接不代表真实音视频。
- 最终版独立补测 resumed.mjs 从 21:37 至 21:56 正常退出。181 个周期、1267 个合成业务响应、18 次撤销断开重连，每周期同时验证目录、管理路径拦截和 4 MiB 二进制往返。日志 resumed.log，核对结果 closeout.json。此补测只证明约 18 分钟连续运行。仍需重新安排完整时长稳定性测试。

## 交接与复核

2026-12-20 北京时间 22:00 批次。外置证据目录中的 closeout.py 读取 XML、各项门禁、持续测试和差异哈希。verify.py 的 --final 严格要求三组原始持续测试均正常结束，本次不满足，须保留 INCOMPLETE。保护本批 delta.csv，后续批次不要在此目录重新生成基线或差异清单。
