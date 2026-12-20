# HC-DAY-20261219-ANDROID-UX 开发交接单

## 交付标识

- 2026-12-19，Android 移动工作流与消息协作。基于需求 V1.2.0。开发者 Codex。master / e023a3e 加开始时 366 项未提交成果及本批增量。
- 本批为 2026 年 12 月 19 日北京时间 10:42 至 18:00 合并开发交接。开发自测已完成，待 WorkBuddy 独立验收，未批准发布。验收条件在同名 acceptance 文档。外置证据目录为 F:\HaoChat-LocalData\iterations\2026-12-19-android-ux。

## 收尾核验摘要

| 验证范围 | 最后一次有效证据 | 结果 |
|---|---|---|
| 服务端 | server-regression-02-surefire、server-regression-02.log | 63 组 315 项均通过，测试进程正常退出，Flyway 覆盖 V1 至 V44 |
| 管理页 Spring 定向 | admin-policy-01-surefire | 9 项通过，覆盖全量后补充的静态资源断言 |
| Android app | android-close-01-app | 117 组 755 项通过，含 046 两个新增用例 |
| 同步引擎 | android-final-01-core-sync | 2 组 19 项通过 |
| Web | web-final-05.log、browser-close-01.log | Node 37 项、隔离 Chromium 8 个场景通过 |
| Android 静态检查 | meeting-final-lint-results-debug.xml、close-gates-01/stages.csv | Lint 0 错误、10 个既有警告。5 项门禁通过，SecretLogging 缺 Release DEX |
| 部署材料 | ops-setup-01.log、setup-negative/checks.csv、delivery-close-01.log | 22 个变量、5 个异常样例、10 组配置模型符合预期，未部署 |

以上测试失败、错误和跳过均为 0，各定向结果与全量有重叠，不能相加。缓存使用见命令日志。安卓静态检查有独立阻塞项。隔离浏览器使用本地合成数据，不涉及已有浏览器会话。本批没有复跑上批 WorkBuddy 的 45 项独立 HTTP 验证。

本批在原有未提交内容上继续开发。F 盘外置证据包含 baseline.csv、baseline.zip、final-delta.csv、final-delta-verification.json、validated-runs.csv。本批相对开工备份共 218 个增量文件，其中新增 122 个，修改 96 个，基线文件缺失 0 个。增量清单的文件名和前后 SHA-256 界定本批范围。基线还原通过内存哈希模拟核验，不在工作区实际回退。Git 的 438 项状态包括多批次与未跟踪目录折叠，不能作为本批文件数。

### 只读复核

在本机外置证据目录用 CMD 执行 `python -B -X utf8 verify-delivery.py`。脚本校验 evidence-hashes.csv 所列 211 份材料、开工归档、1,108 个非忽略文件、工作簿与双计划，复算关键测试结果和门禁状态。只读复核不触发编译、下载、安装、部署或 Git 写入。后续工作区或材料有变动时可能正常报告差异，应先核对差异来源。清单用于一致性复核，未做第三方签名，不替代独验。

## 实现范围

- 第一轮。消息首页本地筛选、主动企业查找、置顶折叠与按未读定位。输入面板、表情、连续气泡、多选和群任务定向进入。已读回执检查会话访问、前台焦点、列表停稳、最新消息键和同步游标。
- 通讯录部门搜索、成员资料与个人偏好，工作台待审批及公告直达，公告按群重新核对，通知策略读写、退出确认与外观。相机和系统文件选择绑定访问，确认框展示目标及尺寸受限缩略图，发送重试复用上传结果与消息键。
- 第二轮。ConversationPreferences 按会话序列化偏好写入，后台索引刷新保留待同步草稿，失败可主动重试。群详情可直接提及，临时选择点击完成才应用。站内转发先选目标，再核对身份及来源，失败保留选择并复用消息键。
- 第三轮。DocumentNavigation、DocumentDifferenceList 支持定位原文和逐项对照，ControlledPreview 提供图片及 PDF 内部预览。PDF 通过非导出隔离服务按页处理，内部读取使用预览票据，限制 10 MB。普通文件与新版本选择后需确认，发送时核对联系人、组织和访问范围。
- 主要模块位于 clients/android/app/src 的 main、debug 与 test。第一轮增量见外置 ux-interim.csv，最终以收尾清单为准。未开发 Windows 客户端，未部署、打包、安装或操作手机。

### 第四轮 HC-ADMIN-MOBILE-014 至 HC-ADMIN-ORG-016

移动成员筛选、授权范围和确认，Web 治理角色、告警、审计和组织目录、部门与身份筛选、变更复核。部署静态页面时同步发布对应 assets 脚本，回退时成组还原。无数据库与 API 变更。

### 第五轮及第六轮首项 HC-IDENTITY-DELIVERY-017 至 HC-OPS-READINESS-020

- 新设备验证码专用 HTTPS 投递网关，企业网关负责查找已验证目标。Android 工作通知后台补偿读取分类和免打扰，撤回已读/静音提醒，保留应用内未读。群内提及归群协作，时区按设备。
- Android 接收并校验短期媒体会话，通话操作按账号、通话与版本判断有效性。服务端签发前校验 STUN/TURN，配置诊断识别未注册适配器与投递配置。仅控制面及模拟测试，不代表实际通话或短信送达。

### 第六轮 HC-FILE-PREVIEW-021 至 HC-OPS-COMPOSE-023

预览按文件长度单次分配并在离开后清空原文，长 PDF 页码直达。实时中继按批隔离认领，超时恢复与指标分离。私有 Compose 传入完整 RTC 参数及可选网关密钥挂载。运维说明见 MONITORING_ALERT_RUNBOOK.md 和 EXTERNAL_SERVICE_SETUP.md。旧基础部署不要求新增密钥文件。

### 同步及移动办公 HC-SYNC-ORDER-024 至 HC-ATTENDANCE-027

- 同步引擎仅整理增量，顺序归并，跳过旧页以保护已加载修订。Android 积压继续同步或离线重试，阻止未追平时发送已读，同会话重进不复用旧访问结果。
- 移动审批独立申请表单、日历、附件上传及申请复核、转交与加签候选人。请假和考勤纠正表单保留校验失败内容，检查最小单位和当前流程，外勤定位支持撤回同意及取消。未新增设备授权、网络接口或迁移。回退时同步还原 core-sync 与调用方，已发审批和打卡以服务端为准，禁止盲目重试。

### 导航、协作与后台 HC-MOBILE-NAV-028 至 HC-IM-VOICE-032

- 首页各入口按账号独立保存列表位置和通讯录分类，再次点按消息定位未读，其余回顶部。群投票复核与本人资料提交保护。原生文档可在正文或单列预览和批量替换，复用一次编辑与撤销。
- Web 开放平台记录筛选、尝试详情和审计关联，原有死信入口要求核对应用与事件，未知结果阻止本页面重复提交。配套页面与 assets/open-platform-records.js 同步部署和回退。语音加载可取消并显示播放器进度，保留原权限及已听要求。无新增迁移。

### 附件与会议 HC-IM-MEDIA-CANCEL-033 至 HC-RTC-HISTORY-035

- 选择文件后可取消读取，相机缓存按读取任务释放。群会议入口仅浏览最近 20 场范围内本人可进入的会议，选择成员后单独确认创建、加入、离开与管理；无媒体能力时关闭设备控制。控制失败保留提示与刷新路径。通话历史仅查本人最近 50 条，文字会话按双方身份和会话 ID 核对，状态时长不代表媒体可用。
- 无表结构变化。回退时保持会议与媒体策略关闭，旧客户端的群会议入口在未发现活动会议时会尝试建会，不应在未核对邀请范围时使用。已创建会议不随客户端回退自动撤销。

### 通知与业务空间 HC-NOTIFICATION-036、HC-ORG-SPACE-037

通知中心区分初载、失败、空白与正在写入，搜索与筛选仅驻留内存，全部已读按服务端全范围确认，单项点击和刷新隔离。本机已读后按工作提醒 ID 撤回，过期 Worker 发布批次失效。业务空间增加区域、成员和审批筛选，角色裁剪，申请、退出及审批复核，成功后以重查列表为准，操作结果未知时不自动重发。

### 企业搜索和历史浏览 HC-IM-DISCOVERY-038、HC-IM-HISTORY-039

全局搜索按类别展示已返回的成员、群聊与文件，成员和群聊进入前重新查询，文件进入既有授权详情。搜索限定到聊天时不混入全局结果。历史窗口只读浏览最多 61 条，保留定位起点和已撤回消息占位，支持本页查找与引用定位。不写入普通消息游标、已读或离线缓存。翻页仍按已有服务端前取 30 条、总计最多 61 条的上下文语义。

### 建群及邀请 HC-IM-GROUP-CREATE-041

建群表单和完整名单按需滚动，跨部门复核本人以外 1 至 499 位不同成员，模板变化后要求重新选择。已读候选仅在当前选择会话使用。管理员邀请和建群都能核对完整名单。创建时校验候选和模板，服务器最终校验身份与权限，关闭旧窗口后不打开会话。创建接口未增加幂等键，超时先核实会话列表，不能盲目重试。回退不自动解散已建群或移除受邀人。

### 重要消息 HC-IM-RECEIPT-042

消息操作面板展示本人确认状态，可手动刷新计数。自动补查按四条分批，迟到读取不能撤销成功确认，主动查询按会话访问和修订号核对。无新增已读回执、确认人员名单或审计字段。

### Web 管理 HC-ADMIN-BROWSER-043、HC-ADMIN-SESSION-044、HC-ADMIN-POLICY-045

新增管理页浏览器交互回归工具。三个后台统一校验当前登录上下文，401、换号或页面离开时停止请求，关闭对话框并隐藏原页面，清空一次性字段。403 保留业务错误。企业策略显示各项新旧值，保存前比对字段与更新时间，禁止重复提交，未知结果先重新读取。通话仍用 PATCH、会议与文档仍用 PUT。服务端没有条件版本写入，最后一次核对和写入之间仍可能发生其他修改。原有服务端逐动作鉴权与审计继续生效。

### 会议回执 HC-RTC-RECHECK-046

加入与离会核对本人 JOINED 或 LEFT，终态允许关闭。冲突、断网或状态不符时仅允许返回和刷新会议列表，不允许沿用旧模型发起下一次操作。无真实媒体、录制、屏幕共享或供应商联调。

### 外部配置 HC-OPS-SETUP-047

运维静态脚本只核对仓库内的示例、绑定、预检和挂载名称，不访问真实凭据。运行 Test-HaoChatOperationsAssets.ps1 后在 operations-assets.json 中增加兼容字段 setupVariables。回退时与 EXTERNAL_SERVICE_SETUP.md 同步，既有属性保留。错误样本位于外置 setup-negative，原脚本和工作树均未用错误数据覆盖。

## 权限与数据

不新增后端能力、依赖或权限。继续使用当前登录和服务端租户、成员、角色、文件动作校验及原有审计。公告确认、群协作提交、拉黑、文件发送均需显式动作。企业通知预览限制保留，读取未完成时维持敏感页保护。目录按可见名单过滤，访客和外部联系人资料裁剪。附件选择、搜索词及提及临时选择不写入新增存储。服务端已完成的发送和业务动作仍以服务端记录为准。

## 验证记录

外置目录同名 cmd 和 log，测试 XML 与 counts.csv 在运行名加 -app 或 -core-sync 的目录。各次选择有重叠，不相加。

| 范围 | 运行 | 开发自测 |
|---|---|---|
| 群任务及输入 | group-input-02 | 115 项通过 |
| 时间线 | timeline-01 | 64 项通过 |
| 首页与通讯录 | inbox-directory-02 | 62 项通过 |
| 个人偏好 | profile-01 | 49 项通过 |
| 工作台与公告 | work-01 | 56 项通过 |
| 聊天媒体 | media-01 | 74 项通过 |
| 首轮全量 | ux-regression-01 | Android 609 项通过，core-sync 复用 14 项，Lint 新增警告及提示已在下次修正 |
| 草稿和偏好 | draft-lint-01 | Android 49 项通过，core-sync 强制重跑 14 项通过，Lint 0 错误 10 警告 |
| 群提及及群管理 | mentions-01 | 109 项通过 |
| 转发及 API 契约 | forward-01 | 110 项通过 |
| 文档定位与差异 | doc-nav-01 | 86 项通过 |
| 文件预览 | preview-01 | 81 项通过 |
| 文件协作 | file-flow-01 | 93 项通过 |

静态门禁 ux-gates-01 的语法、Lint 基线、Manifest、存储和验收资料通过。SecretLogging 因缺少 Release DEX 阻塞，未擅自构建。

初次 group-01 和 inbox-01 编译未通过，已分别在后续合并测试通过，原日志保留。没有沿用上批服务端和 HTTP 结果充当本批测试。

- 第四轮 mobile-admin-01 41 项、web-admin-02 Node 15 项、governance-api-01 和 organization-api-01 Maven 分别 9 项通过。未进行浏览器实机联调。

- 第五轮 device-delivery-01 Maven 20 项，notification-recovery-01 Android 25 项，rtc-session-01 Android 21 项，rtc-readiness-01 Maven 28 项，包括模块边界。均无失败、错误、跳过。

- preview-performance-01 Android 78 项，relay-recovery-01 Maven 14 项，ops-delivery-01 十种配置、ops-assets-01 脚本与 V1–V44 连续性通过。只解析 Compose，未部署。

- sync-order-01 同步 19 项含固定种子 500 轮对照及十万条历史，catchup-01 Android 71 项、approval-mobile-01 29 项、attendance-mobile-01 46 项通过。无真机定位或真实申请。

- navigation-02 47 项、group-review-01 112 项、document-replace-01 94 项、voice-progress-01 122 项 Android 定向通过。web-admin-03 三组 Node 21 项、platform-static-01 Maven 1 项通过。未真实重放、外发或设备播放。

- media-cleanup-01 Android 37 项，修复两条新增 UseKtx 后 Lint 0 错误、原有 10 警告。meeting-lobby-01 130 项、call-history-01 39 项 Android 自测通过。

- notification-inbox-01 Android 102 项、business-space-01 Android 92 项通过。未执行真实设备提醒或业务审批。

- discovery-01 Android 81 项、history-01 Android 50 项通过。server-regression-01 有 63 组 XML，315 项无失败、错误或跳过，构建成功但退出超时。线程转储位于同名 -surefire 目录，SpringApplicationShutdownHook 等待 HikariPool.shutdown。HC-OPS-TEST-LIFECYCLE-040 仅调整 pom.xml 的 Surefire 子进程，限制缓存上下文至 4 个及最小空闲连接至 0。未放宽退出时限。回退只还原本批新增的 systemPropertyVariables 段。

- create-group-01 Android 122 项通过，web-final-01 三套 Node 21 项全部通过，未连接真实管理租户。

- important-01 Android 36 项通过。server-regression-02 执行 mvnw.cmd 离线 test，63 组 315 项与第一次逐组相同，失败、错误、跳过均为 0。17:07 正常退出，无超时终止或 JVM 线程转储。保留 Surefire 启动时的 Manifest classpath 提示，未放松 JVM 校验。
- android-final-01 强制执行 app 的 testDebugUnitTest 和 core-sync 的 test，117 组 753 项、2 组 19 项通过。lintDebug 编译检查 0 错误、原有 10 警告。此全量在 046 之前。final-gates-01 五项通过，SecretLogging 已扫描源文件且未发现命中，缺 Release DEX 导致该项 BLOCKED。
- web-final-05 五组 Node 共 37 项通过。web-browser-04 本机 Chromium 8 项通过，覆盖未登录、权限、组织筛选、告警检索、策略核对、取消重放及切换身份。第一次脚本遗漏公共样式、误点了关联审计，修正测试夹具后再运行。Node 策略模拟输入已修正为与 DOM 一致的字符串。admin-policy-01 复跑 9 项 Spring 测试，含三管理页与共享脚本实际加载。与服务端全量有重叠。
- 浏览器验证在仓库根目录使用 CMD 设置 HAOCHAT_TEST_BROWSER_TEMP 为 F 盘外置临时目录，执行 node --test tools/review/Test-HaoChatAdminBrowser.mjs。可用 HAOCHAT_TEST_BROWSER 指定已安装的 Chromium 可执行文件。脚本仅监听环回临时端口，创建独立临时配置，阻止页面对外请求，退出清理。其余五组执行 node --test 加 tools/review 下的 Test-HaoChatAdminSession、Test-HaoChatEnterprisePolicy、Test-HaoChatGovernanceWorkspace、Test-HaoChatOpenPlatformRecords、Test-HaoChatOrganizationDirectory 五个 .mjs 文件。无真实身份、无外发、未截屏。

- 046 完成后 meeting-final-01 复跑会议、RTC、时间线和 API 契约 97 项，lintDebug 无新增警告。android-close-01 强制重新执行 :app:testDebugUnitTest，最终 755 项通过。未运行设备级或 Release 任务。详细证据以收尾核验表为准。

## 部署、迁移与回滚

第一、二轮无需配置、迁移、服务端停机或 API 升级，数据库仍为 V44。按验收文档回滚段逐文件核对本批清单，恢复外置基线，不整树重置。不得重复提交已确认的业务请求。

第三至六轮无数据库变更。参考 docs/EXTERNAL_SERVICE_SETUP.md 和 docs/RTC_CONFIGURATION_GUIDE.md。保持外部服务默认关闭，升级前先检查配置，特别是只使用非 TLS 的 TURN 现在不能签发会话。回滚先关新入口和独立投递网关，再还原代码与环境变量。配置诊断新增检查项，使用方按检查 ID 解析。

Web 管理三页面须与 assets 下的 admin-session.js、enterprise-policy.js、governance-workspace.js、organization-directory.js、open-platform-records.js 同版更新或回退，刷新静态缓存并重新登录。回退前核对在途策略、角色、重放、成员及会议操作，回退代码不撤销已生效数据。数据库仍为 V44，未新增 Flyway 脚本，无额外停机要求，服务端环境变量由部署环境注入，切换服务实例需重新加载配置。

## 已知风险

- 测试覆盖 JVM 逻辑、真实 Compose 编译及静态分析。设备端滚动焦点、软键盘、TalkBack、字体、深浅色、相机、SAF 和 Keystore 需授权后验证。现有 Lifecycle 自定义 Lint 检查不兼容，部分检查跳过。
- 上传响应本身丢失可能产生未引用文件，重试复用限已收到上传结果且确认框仍在。设备或进程重建不会恢复待选文件。未承诺所有图片格式可解码。
- PDF 进程绑定、真实图片与 PDF 显示、后台恢复和水印需模拟器单独核验。加密、损坏、超限文档不支持。
- 未核验 Release DEX、新鲜 NVD、真实外部服务及生产环境。后续独验应覆盖多账号、受限群、网络中断、日期边界及确认后切页。

## 后续独立验收建议

1. 先核对外置增量清单、未提交基线和环境，按 acceptance 同名文档复测。对会议离开结果不明确、聊天已读视口、跨群搜索、群模板变化、通知全量确认和业务空间权限变化分别设计失败再恢复场景。
2. 授权后优先在模拟器核对窄屏、大字体、横屏、深色、输入法、浮动导航、系统返回、读屏、通知撤回与受控预览进程。不得使用真实员工文件或在未授权设备安装。
3. 联调需单独准备租户、测试网关和供应商资源。验证服务端拒绝跨租户、角色撤回及文件逐动作越权，核对审计无敏感正文。部署、真实外发、现场录制、生产恢复与发布均不在本批授权内。
