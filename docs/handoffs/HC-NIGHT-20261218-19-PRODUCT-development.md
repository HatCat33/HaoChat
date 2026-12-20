# HC-NIGHT-20261218-19-PRODUCT 开发交接单

## 交付标识

- 需求名称：移动群协作、文件与文档连续性及权限边界。
- 需求版本：2026-12-18 21:20 至 2026-12-19 05:00 的整晚工作树增量，北京时间；03:45 冻结新增功能。
- Git 分支：master；Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`，未提交、推送或发布。HEAD 不是本批可复现源码快照。
- 开发者：Codex。交接状态：可执行范围开发自测已完成，2026-12-19 05:00 观察窗口已结束并完成封存；本批 WorkBuddy 独立验收待执行。
- 起点已有 319 项未提交变更、暂存 0；不得整树回退或误把前批成果算作本晚新增。源文件增量按外置 `baseline.csv` 与最终 `final-snapshot/touched-paths.csv` 定义，完整源码身份见 `all-source-hashes.csv`。
- 依据：根 AGENTS.md、已批准原始需求、`docs/acceptance/HC-NIGHT-20261218-19-PRODUCT.md`。上一批 12-18 WorkBuddy PASS 保持原文；本批等待独验。
- 证据根：`F:\HaoChat-LocalData\iterations\2026-12-18-19-product`；本单以下相对证据路径均相对此目录。详细命令、真实失败和修复记录在 `progress.log`、`patches.log`、各次 Maven/Gradle 日志。

## 实现范围

### 手机群协作与界面

| 需求 ID | 本晚可验收行为 |
|---|---|
| HC-ANDROID-COLLAB-004 / HC-ANDROID-PRODUCT-UX-004 | 群投票、签到、收集分别显示加载/空/失败/回执，切账号、群和页面丢弃迟到投影；单飞、关闭确认、失败输入保留。真实组件 Preview、窄屏可滚动布局和信息层级调整，未取得设备视觉通过。 |
| HC-GROUP-POLL-002 | 始终可见、投票后可见、结束后可见三种结果规则；管理员也不能绕过。隐藏票数明确 null；受限创建使用 v2，旧节点不降级；截止日期/时区及无效时间保护。 |
| HC-GROUP-COLLECTION-002 | 四种字段类型、稳定键、排序/删除、必填/长度/数字/日期校验与截止；成员关闭后本人只读、管理员已授权完整材料/搜索。 |
| HC-GROUP-CHECKIN-002 | 立即/计划签到、时间边界、补签资格与管理名单/筛选/确认；前台定位最多等 12 秒，只接受 30 秒内且精度 ≤100 米样本，切群/后台/销毁取消。 |
| HC-GROUP-COLLAB-ENTRY-002 / HC-GROUP-TASK-UX-003 | 群聊最小协作摘要与快捷栏；当前授权任务本机检索/筛选，前台截止更新。未开始签到跨开始点需刷新，不自行升级旧权限状态。 |
| HC-GROUP-MANAGEMENT-003 | 群资料/治理/成员/公告/退出统一归属与单飞；角色降级清理弹窗、候选目录按用途/部门隔离；禁言真实到期与当前取消有明确反馈。 |

### 文件、文档和认证边界

| 需求 ID | 本晚可验收行为 |
|---|---|
| HC-ANDROID-FILES-004 / HC-FILE-FEEDBACK-003 | 文件列表、详情、历史分别读取与报错；逐动作权限、系统选择器归属、写单飞；未知写结果须成功刷新核对，成功回执与刷新失败分开。 |
| HC-FILE-VERSION-UX-002 | 比较两份已授权版本的哈希三态、大小/类型/时间/来源；当前版本取真实指针，不下载正文比较。 |
| HC-FILE-CONSISTENCY-002 | 文件版本、生命周期和权限按行锁串行，等锁后重新授权；多文件稳定锁序；过期/撤销投影统一。LocalFileWriter 仅清理本次失败事务新对象，提交未知保留对账。 |
| HC-FILE-INTEGRITY-002 | 复制/历史恢复先验证来源 SHA-256 和长度，不传播损坏来源；不扫描、修复或删除既有对象。 |
| HC-DOCUMENT-BOUNDARY-004 | 持久 document_kind 阻断原生文档的普通二进制上传版本/复制/恢复；文件库和聊天引导文档中心。JSON 数据导出明确类型，不冒称 Office/PDF。 |
| HC-FILE-POLICY-004 | 下载限制在票据/正文/权限投影一致；分级变更作废票据，解除限制不复活；副本保留密级、下载/open-with、水印、留存和 legal hold。 |
| HC-DOCUMENT-AUTHORITY-005 | 草稿/保存/恢复/转移锁后重查动作；版本/授权变化作废对应票据，历史正文再次校验 VERSION_READ。 |
| HC-FILE-DELEGATION-004 | 普通与文档授权共用可再授权来源及期限；真实 OWNER 兼容旧记录，非委托永久来源不能延长有限期委托；记录真实 grantor，不默认继续委托。 |
| HC-DOCUMENT-CONTENT-006 | 同版目录/正文/保存/恢复 ETag 使用持久哈希；普通格式误用原生入口拒绝；正文结构或哈希元数据损坏固定诊断，不输出内容片段。 |
| HC-DOCUMENT-FEEDBACK-005 | 文档目录按账号写单飞、未知结果阻断、当前取消结束忙碌；重开等旧写完成再读，另一账号不继承旧状态，成功与刷新失败分开。 |
| HC-AUTH-REQUEST-003 / HC-AUTH-ENTRY-004 | 普通写/上传/票据/流按调用会话绑定，同登录跨实例单飞刷新；迟到刷新/退出不覆盖新登录。密码/验证码/设备验证/邀请按认证尝试保存，取消旧实例不破坏新尝试。 |
| HC-ANDROID-DISPATCH-005 / HC-ANDROID-TRANSFER-004 | 群/文件排队命令发出前核对归属；传输每块检查会话与取消，发布前核当前访问，限定清理本次失败目标。 |
| HC-FILE-EXTERNAL-VIEW-005 | 外部预览必须经过 open-with + DOWNLOAD；服务端锁内核当前策略，刷新不降级，403/404 失败关闭。仅 PREVIEW 保留应用内图片/原生查看，普通 PDF 未声称内置渲染。 |
| HC-GROUP-EXPORT-002 | 既有签到/收集 CSV 风险单元格加可见「文本：」，控制字符转空格并转义；原始数据库/JSON 不变，不能作为无损导入格式。 |

明确未实现：真实 RTC/会议媒体接通、第三方 Office、消息内嵌投票/自动置顶、新外部分享投递、新后台定位、生产配置和部署；没有新增第三方依赖或手机安装。界面改善是当前页面实现与 Preview 编译，不能宣称像素复刻或设备视觉验收。

关键设计决定：服务端授权为最终裁决；客户端生命周期/会话归属不替代服务端。已发出操作不能靠页面关闭撤销，网络未知结果不自动重放。读状态与写回执分开，当前取消须结束忙碌而旧访问取消不污染新页面。存储与数据库不宣称跨资源原子事务。

变更模块：Android `files/`、`group/`、`document/`、`network/`、`security/`、`location/`、对应 `ui/` 与 debug Preview；服务端 file/group 实现及公开契约；V44、OpenAPI、对应测试、结构/运行指南/双份计划。精确文件清单以最终 manifest 为准，不以全部 Git dirty 清单冒充本批增量。

## 权限与数据

- 文件动作分别检查 VIEW_METADATA、PREVIEW、DOWNLOAD、VERSION_READ、CREATE_VERSION、VERSION_RESTORE、COPY、MANAGE_PERMISSIONS、OWNERSHIP_TRANSFER 等；客户端按钮不能授予权限。普通二进制写先校验动作与租户，再校验持久类型，缺权限/跨租户/删除态按 404 隐藏。
- 文档与普通文件共用文件行锁与权限来源；再授权同时要求可委托的管理权及各动作，子期限不能超过最严有效来源。真实所有者须与持久 owner 和 OWNER 来源匹配，租户管理员角色不自动绕过。
- 下载策略可否决已有 DOWNLOAD；PREVIEW 独立。Android 外部预览入口还要求 PREVIEW、元数据与格式可用，服务端 open-with 检查当前 DOWNLOAD 与策略；已授予外部应用的副本不能撤回。
- 群读写仍限同租户当前成员，管理动作限既有管理者；投票规则对管理员同样生效。摘要不含其他成员材料、坐标、票数或匿名身份；普通成员解析也丢弃矛盾管理字段。
- 认证沿用原 AES-GCM/Keystore 格式，无明文凭据持久化；日志不输出令牌、原始文档内容和定位信息。固定存储诊断码与 request ID 可用于隔离对账。
- 审计沿用现有文件版本/复制/授权/分级/文档保存恢复及群管理/导出事件，受控外部票据记录 DOCUMENT_OPEN_WITH_TICKET_ISSUED。拒绝动作不生成成功审计；历史报告和审核不改。

## 验证记录

### 最终统一回归

| 检查项 | 执行命令/方法 | 当前结果 | 证据位置 |
|---|---|---|---|
| 服务端单元、接口、真实数据库并发及迁移 | JDK21 / Maven Wrapper offline，`test` + JaCoCo 报告，跳过 repackage | 61 类 302 项，0 失败/错误/跳过；03:45 开始、04:02:29 结束 | `final-backend.log`、`final-surefire/`、`final-backend-execution.json`、`final-coverage/` |
| Android 单测、core-sync 与 Lint | 初次 app/core-sync/Lint；诊断修正后重跑 app 单测/Lint，offline / no-daemon | app 541 项，0 失败/错误/跳过；core-sync 14 项为未变输入 UP-TO-DATE；Lint 0 错误、10 个基线内警告 | `final-android.log`、`final-android-fix.log`、`final-android-fix-tests.csv` |
| Android 静态门槛与验收资料 | `Invoke-HaoChatAndroidQualityGates.ps1` | 修复后 5 PASS / 0 FAIL / 1 BLOCKED，summary exitCode=2；128 文件扫描零发现，缺 Release DEX，未打包 | `final-quality-fixed/`；原始 FAIL 保留 `final-quality/` |
| 运维资产/迁移序列 | `Test-HaoChatOperationsAssets.ps1` | PASS：脚本语法、V1–V44 连续性、YAML/JSON 及生产备份失败关闭约束 | `final-operations/operations-assets.json`、`final-operations.log` |
| Git/历史/原需求/双计划/源码身份 | `Save-NightSnapshot.ps1` | PASS：观察及最终封存均保持 HEAD/暂存/历史87项/原需求/双计划；108份本晚变更以最终哈希定义 | `review-0335/`、`freeze-snapshot/`、`ready-snapshot/`、`final-snapshot/` |
| 当前设备 UI、SAF、定位、Keystore、外部应用 | 无新增安装授权，本晚未操作设备 | BLOCKED / 未执行 | 本单风险与 SESSION_HANDOFF.md |
| 依赖安全 | 无新增外部依赖；新鲜 NVD key 曾被拒绝，离线旧缓存不代表新鲜审计 | 新鲜 NVD、Android 完整依赖审计仍 BLOCKED | 原依赖证据，不伪造本轮更新 |

### 真实失败与聚焦修复证据

最终 XML 汇总为 857 项，0 失败/错误/跳过，其中 843 项本轮实际执行（服务端302、Android app541），core-sync14 项因输入未变为 UP-TO-DATE 复用，不能声称857项均重新执行。精确类名、计数、报告时间/哈希及 Lint 证据见 `final-results/tests.csv`、`totals.csv`、`summary.json`。空库与 V43→V44 两个迁移用例均实际执行通过。

覆盖率仅使用本次 `final.exec`，分析515个服务端类。原 `jacoco:report` CLI 未采用 execution 专属外置配置，曾生成 `target/site/jacoco`；已验证精确路径并完整迁入 `coverage-default-path-preserved/`，可恢复，没有删除。保存实际旧命令为 `final-backend.executed.cmd`，后用 `final-coverage.cmd` 的 `jacoco:report@coverage-report` 只重生成外置报告，不重跑测试或打包；修正后的 `final-backend.cmd` 供后续复验，原运行日志保持。当前报告位于 `final-coverage/`，不残留本次 target/site/jacoco。

聚焦组合相互重叠，不可累加作最终测试总数；`server-focused/` 会留旧类，以每次日志和 `current-run.csv` 为准。

| 边界 | 原始证据 | 修复证据 |
|---|---|---|
| 文件并发/授权/事务对象 | `file-consistency-before` 8 项中 7 FAIL；`file-storage-before` 4 FAIL | `file-storage-passed` 26 PASS；跨入口撤权与审批后续已覆盖 |
| HTTP/登录归属 | `session-ownership-before` 7 FAIL；`authentication-before` 7 FAIL；`auth-instance-before` 1 FAIL | `session-shared-refresh-passed`、`authentication-extended-passed`、`file-auth-followup-passed`（53 PASS） |
| CSV/文件反馈/传输 | `group-export-before` 2 FAIL；`file-feedback-before` 17 项中 4 FAIL；`transfer-cancel-before` 新取消唯一 FAIL | `group-export-passed` 45、`file-auth-followup-passed` 53、`transfer-passed` 164 PASS |
| 来源/原生/下载策略 | `file-integrity-before` 2 FAIL（原循环只跑到 copy 失败）；`native-boundary-before` 7 项中 6 FAIL；`file-policy-before` 10 项中 8 FAIL | `file-integrity-passed` 33（copy/restore 均实际执行）、`native-boundary-passed` 125、`file-policy-passed` 60 PASS |
| 锁内授权/委托/内容 | `document-authority-before` 10 项中 8 FAIL；`delegation-before` 8 项中 7 FAIL；`document-content-before` 8 项中 7 FAIL | `document-authority-passed` 58、`delegation-passed` 87、`document-content-passed` 50 PASS |
| 排队命令/文档反馈 | `queued-dispatch-before` 2 FAIL；`document-feedback-real-before` 6 项中 5 FAIL | `queued-dispatch-passed` 55、`document-feedback-passed` 125 PASS |
| 外部查看器 | `external-view-before` 7 项中 OPEN_WITH 唯一 FAIL | `external-view-passed` 服务端 40 / Android 181 PASS，均零失败/错误/跳过 |

文档反馈首次 `gradle-18565` 仅 JUnit 非 void 初始化失败，不能充作功能基线。之后精确重建夜间起点控制器，SHA-256 与 baseline.csv 相同，取得 5 个真实功能失败；finally 已恢复修复版并重跑。`Replay-DocumentFeedbackBaseline.ps1` 仅保留审计证据，勿再执行。BigDecimal 边界、读屏日期和 JUnit fixture 修正有原失败保留，没有删除用例或降低生产门槛。

冻结后首次 Android 回归：app 538 项全部通过，core-sync 14 项为输入未变化的 UP-TO-DATE 结果，Lint 0 错误/10 个基线内警告；日志 `final-android.log`，原 XML 保留 `final-android-initial/`。03:52 静态门槛发现 FileTransferSupport 固定 Log.w 违反生产日志规则，`final-quality/` 的原始 FAIL 保留。现已改成无参数、仅类别、有界进程内 `FileTransferDiagnostics`，不写系统日志/磁盘/网络；取消与旧访问仍隔离。新增三项流程回归，`final-android-fix.cmd` 重跑 app 541 项全部通过，Lint 0 错误/10 个原基线警告；04:00 静态复验为5 PASS/0 FAIL/1 BLOCKED（仅缺 Release DEX）。没有修改或放宽门槛脚本；诊断不承诺持久审计。

## 部署、迁移与回滚

- 配置变化：没有新增生产配置、投递凭据或依赖。测试 JDK21、Gradle 缓存和 TEMP 在 F 盘。Android 最终测试 API 参数为既有模拟器 `http://10.0.2.2:18586/`，仅匹配已有 Debug DEX；不改用户热点配置，不安装、不打 APK/AAB/Release。
- 数据迁移：唯一 V44 为 group_polls 新增 result_visibility，NOT NULL、默认 ALWAYS、三值约束。V1–V43 不改；空库与 V43→V44 测试纳入最终回归。线上先备份并在隔离副本演练，所有读取节点升级后才允许受限规则。
- 向后兼容：v1 旧创建默认 ALWAYS，v2 受限创建不降级，v1 读结果新增可见性与 nullable 票数；旧客户端须适配才能可靠展示。旧服务端会忽略受限规则，不支持混合旧读取节点。文档继续 baseVersion/expectedVersion/expectedDraftKey，不新增 HTTP If-Match。
- 回滚步骤：先保存整个未提交工作树与本批路径清单，按本晚补丁逐项逆向，不能 git reset 整树或把 baseline 哈希表当源码备份。保留文件策略/类型/锁内授权/完整性/委托闸门，或暂停对应操作，避免重新开放已复现漏洞。
- 若已有非 ALWAYS 投票，不能直接退旧服务端继续读，也不能改数据为 ALWAYS；保留支持规则的服务端或关闭相关读取，按已演练的隔离备份恢复方案处理。V44 不删列、不改 Flyway 历史。无本次真实停服、部署或回滚操作。
- 存储失败只清理本次新对象；崩溃、断电、操作系统拒删、提交结果未知仍可能需隔离对账。提交未知保留对象，不能批量扫掉旧存储。旧损坏原生正文、旧子授权和旧副本不自动改写。

## 已知风险

- 当前源码设备视觉、SAF/外部查看器、定位及 Keystore 未验证；前晚 ATD 纯色图无效，不能复用为本批截图。唯一一次模拟器 Debug 安装授权已用完，没有新授权便不安装、不操作真机、不关闭 FLAG_SECURE。
- 真实音视频仍为 DisabledRtcMediaEngine，缺经审计 WebRTC、TURN/TLS、SFU 与跨网双设备；本晚没有补成真实通话。第三方 Office、公网 Webhook DNS/TLS/出口、生产 KMS 与 20 GiB DB + 50 GiB 文件恢复环境仍待配置/演练。
- Release DEX 缺失与新鲜 NVD 分开记 BLOCKED；已有 Debug DEX 不是本晚全部源码重新打包产物。纯源码/单测通过不能替代发布二进制或生产依赖审计。
- CSV 可读安全投影不适合无损导入，真实 Excel/WPS 尚未验证；外部应用副本、已返回字节、阻塞网络/provider 不保证即时撤回/中断。当前完整性检查不等于全库哈希巡检。
- 验收重点：三账号+跨租户投票可见性；锁等待中撤权/改策略；有限期与不可委托来源；同账号重登/多实例刷新/迟到登录；文件与文档未知写核对；原生类型误入口；外部查看器禁止降级；V43→V44 数据保持及隐私回退。
- 需要人工决策：新增模拟器 Debug 安装及有效截图授权、可用新鲜 NVD 配置和真实外部媒体/Office/生产演练资源。以上不阻止本批可执行开发自测，但不能自动关闭为 PASS；本批 WorkBuddy 独验仍待执行。
