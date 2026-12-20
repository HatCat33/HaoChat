# HaoChat Android 运行说明

## 环境

- Java 21。
- Android SDK 35；最低运行版本 Android 8.0（API 26）。
- 项目入口：`clients/android/`。
- 服务端应按 `docs/HAOCHAT_RUN_GUIDE.md` 启动；不得把本地开发服务直接暴露到公网。

## 构建与测试

在 PowerShell 中执行：

```powershell
cd F:\HaoChat\clients\android
$env:JAVA_HOME = '<本机 JDK 21 目录>'
$env:ANDROID_HOME = '<本机 Android SDK 目录>'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
.\gradlew.bat :core-sync:test :app:testDebugUnitTest :app:lintDebug
```

以上是开发自测，不制作安装包。仅在获得打包授权后按需执行 `:app:assembleDebug`，输出到 `app/build/outputs/apk/debug/app-debug.apk`；安装另需确认目标设备和次数。Release 构建与验证需单独安排，产物未签名且 API 地址为无效占位，不能安装或发布为生产版本。`app/build/`、Gradle 缓存、SDK 路径和本地配置不得提交。

## API 地址

Debug 地址优先读取 Gradle 属性 `HAOCHAT_API_BASE_URL`，未设置时取 `app/build.gradle.kts` 中的本地回退值，可能指向真机热点。模拟器访问宿主机 8080 时在当前运行参数显式加 `-PHAOCHAT_API_BASE_URL=http://10.0.2.2:8080/`，端口按实际服务调整。需要连接局域网开发机时，通过命令行临时覆盖：

```powershell
.\gradlew.bat assembleDebug -PHAOCHAT_API_BASE_URL=http://192.168.1.10:8080/
```

在 Android Studio 中联调真机时，在项目根目录的本机 `gradle.properties` 或用户级 Gradle 配置中临时加入：

```properties
HAOCHAT_API_BASE_URL=http://192.168.1.10:8080/
```

将示例地址替换为电脑当前局域网 IPv4，重新 Sync 并运行；完成联调后删除该行。不要直接修改 `app/build.gradle.kts` 的默认值，也不要提交本地地址。以本次 Debug 生成的 `BuildConfig.API_BASE_URL` 为准，保留末尾斜杠。

真机通过 USB 调试时可以避免依赖局域网互访，临时构建回环地址并配置反向端口：

```powershell
.\gradlew.bat assembleDebug -PHAOCHAT_API_BASE_URL=http://127.0.0.1:8080/
adb -s <真机序列号> reverse tcp:8080 tcp:8080
adb -s <真机序列号> install -r .\app\build\outputs\apk\debug\app-debug.apk
```

USB 断开或电脑重启后应重新执行 `adb reverse`。结束测试可执行 `adb -s <真机序列号> reverse --remove tcp:8080`。这种回环地址只允许用于 Debug；敏感信息闸门会校验 Debug 地址仅属于 loopback、Android 模拟器或 RFC1918 私网，并继续禁止 Release 携带任何本机地址。

仅调试构建允许明文 HTTP；正式构建固定拒绝明文且默认使用无效占位域名，必须在未来发布流程中通过受控配置提供 HTTPS 地址。不要把令牌或密钥写入 Gradle 参数。

## 安装

启动已创建的 Android 模拟器或连接测试设备，确认 `adb devices` 状态为 `device` 后执行：

```powershell
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.haochat.mobile/.MainActivity
```

如果模拟器持续显示 `offline`，停止该 AVD 后冷启动或换用另一 AVD；不得把 `offline` 状态记录为运行通过。

需要使用本地 `demo-1` 企业测试管理员/成员、消息发布、群公告和权限拒绝路径时，按 [Android 演示测试指南](ANDROID_DEMO_TEST_GUIDE.md) 操作。弱密码 `123` 不符合服务端最小 12 位策略，不得为了演示降低安全规则。

## 设备验收清单

使用干净安装或清除应用数据后的设备逐项复验：

1. 未登录冷启动不申请通知权限，也不创建 HaoChat 周期后台任务。
2. 登录后才申请 Android 13+ 通知权限；拒绝后重启不应重复弹出，应用内通知仍可使用。
3. 验证消息、工作台、通讯录、我的四个主导航，以及会话搜索、全部/未读/单聊/群聊数量与筛选、置顶/普通会话分区、单聊和群聊收发。通讯录应支持姓名、账号和工号搜索；点击活动联系人应打开或创建真实单聊。会话菜单应能切换置顶和免打扰。
4. 从工作台进入审批中心，核对“待我审批/我的申请/我关注”、只统计 `PENDING` 的可操作数量、搜索与状态筛选、详情表单、附件、审批轨迹和系统返回。提交申请、催办、撤回及待办同意/拒绝/转交/加签/退回应继续经过服务端权限、状态和确认校验；客户端不得根据按钮可见性推断授权。
5. 从工作台进入考勤，核对本人月历、服务端已有日期结果、日详情、今日班次/休息日、打卡记录、假期余额及本人申请。Wi-Fi/外勤打卡、请假、销假、补卡和申诉均应经过表单校验、确认与服务端授权；管理配置、部门报表和导出继续使用受控 Web 入口。
6. 群聊标题应显示“内部群”，聊天记录按设备本地时区显示每天一个日期分隔；在聊天页按系统返回键应回到会话列表，关闭会话后已读徽标、最新消息和时间摘要应刷新。
7. 杀进程重开后会话应能从 Keystore 密文恢复；退出或最终 401 后应清除会话并取消后台任务。
8. 断开服务端连接时应用应保留当前页面并显示等待恢复，不应出现 `FATAL EXCEPTION`；恢复后应通过 REST 游标补齐离线消息并恢复实时连接。
9. 对图片、PDF 和文本分别复验上传、权限控制的预览和系统“另存为”；在安全文件工作区核对可用文件/回收站、位置筛选、稳定排序、版本脉络及服务端返回的逐项权限。取消或失败时不得留下不完整导出文件。
10. 核对消息页快捷入口、工作通知收件箱、公告阅读、群协作概览、企业信息查找、组织通讯录以及“我的”中的设备安全分区。搜索与收藏只能回到当前可见且类型匹配的会话；需关注设备统一按风险状态异常或信任状态禁用判定。
11. 在 1080x1920 或更小的有效可用高度复验考勤底部“请假 / 补卡/申诉 / 打卡”三个等宽固定高度入口，文字不得截断或重叠，且仅“打卡”为主操作。
12. 冷启动、登录、进入工作台和打开考勤页均不得自动请求位置权限；只有用户明确选择外勤、确认隐私说明并提交时才请求一次位置。拒绝授权、定位超时或取消必须安全返回，不得退化为静默采集。
13. 在“我的 > 外观”切换跟随系统、浅色和深色，杀进程重启后选择应保留；该偏好仅存在本机。
14. 群聊输入区上方应显示文件、重要、提及、查找和群详情快捷入口；单聊不得显示群专属快捷区。
15. 考勤月历可展开或收起；收起后月份摘要、已选日期详情和底部三个快捷操作仍保持可见与可用。
16. 群聊他人消息应展示本机生成的首字头像和发送者，文件卡按服务端媒体类型显示 PDF/图片/文本及独立预览/另存权限；重要消息接收人可直达“确认收到/回复”。
17. 从搜索或收藏打开消息应定位并强调真实目标；目标已不可见时明确提示。长聊天离开最新区域后应出现“回到最新”，阅读历史时新消息不强制抢回底部。
18. 文本发送期间按钮不可重复点击；重要消息发送前需确认，取消后草稿/回复/提及保持；文件读取期间不得重复打开选择器。
19. 会话时间区分今天、昨天、本年日期和跨年日期；免打扰未读显示圆点，普通未读超过 99 显示 `99+`，从聊天返回后列表位置保持。
20. 从聊天页进入查找时默认只显示当前结构化会话的搜索/收藏结果；切换“查全部”后才展示全部服务端可见会话。从首页进入不得继承旧范围。

## 移动产品批次 HC-NIGHT-20261217-18-PRODUCT 复验路径

1. 消息页：标题切换会话分类，搜索框只筛选已加载会话。至少两个置顶时点分区标题折叠；输入关键词或切到未读、群聊等分类后命中项不得被折叠。窄屏新建群聊位于更多菜单。检查深浅色下未读数、免打扰点、外部身份和底栏当前页。
2. 聊天：查找当前聊天 → 搜索或收藏 → 定位；引用不在本地的原消息同样进入只读窗口。更早/后续以窗口首尾 ID 重新定位，可回原消息。单次至多 61 条，不累计大窗口；定位本身不改变正常会话已读。打开最新会话后才进入常规同步。测试过程中让另一人编辑、撤回或移除群成员，核对旧正文消失。
3. 录音先试听、重录或确认放弃；取消待发需要确认。拒绝录音/相机后文字仍可发送。语音消息与实时语音通话不同，未配置媒体引擎时不得以呼叫面板替代双端媒体验收。
4. 文档 → 新建或打开原生文档：用序号菜单插入、移动、删除段落或行列；在段落内可换行。查找模式只读，点序号回原位置。撤销/重做只在当前编辑器、有限容量内生效。版本标签打开只读对比，不直接写入；未保存修改先处理。历史正文需 PREVIEW 和 VERSION_READ，恢复还需当前授权与二次确认。
5. 两个账号从 vN 打开同一文档：甲保存新版本，乙的迟到草稿、保存或携带旧期望版本的恢复应收到冲突。核对后选择保留整份本机修改或使用新正式版；不会自动逐段合并或自动发布。选择正式版不删除其他设备可能还在更新的恢复草稿。离线草稿只在界面明确提示成功时可依赖；超限、失权或未保存时不要直接退出。
6. 审批与考勤：切月、返回、切换账号，分别模拟模板、余额或待办接口失败。其他可用区仍可浏览；未授权、不可用和空列表应区分。已收到成功回执但刷新失败时只刷新；未收到回执先核对结果，不要直接重复提交。
7. 我的 → 登录设备：只能筛选本账号设备，本机不能对自身执行远程操作。移动管理的查询只针对已返回的成员或本页数据。核对受信任设备、角色、处置确认词及结果；管理员本人不在生命周期操作目标内。受保护页面禁止截屏，不绕过保护。

8. 同一账号两台设备从同一正式版本开始：甲自动保存后乙再改，乙不得覆盖甲。点击「核对最新版本」，逐项检查正式版本、我的修改、云草稿，以及三者的版本基线。选择本机修改将允许自动保存替换本人云草稿，正式发布仍需手动保存。核对期间再变更云草稿，下一次写入仍须重新核对。未读取到云状态不表示草稿为空。新客户端的并发保护要求配套服务端，旧客户端省略条件字段仍使用原行为。
9. 退出时选择「保存到本机并离开」，本机分区加密保存 24 小时，不跨账号同步。写入超限或失败应停留在编辑器；不要将恢复草稿当作长期备份。重开时明确选择恢复或从正式版开始。个人文件夹按创建者隔离，群、业务空间需先选有效范围；新建前核对位置和标题。列表失败只刷新列表，未确认的写入先查结果。
10. 在登录页查询对应企业方式，分别验证仅邮箱、仅手机、多种及全部关闭。切换企业不继承先前的验证目的地；旋转后需重新输入邀请口令或密码。未配置邮件或短信投递服务时不把本地验收码当作实际投递证明。
11. 获授权的企业管理员进入移动管理，选择概览、组织岗位、成员、角色授权、登录邀请或通话会议。成员搜索只作用于当前可见数据。模拟网络故障时缺数据的区域应给出刷新入口，不应把上一次的授权数据当作当前结果；授权被拒时应停止显示管理摘要。权限确认、管理回执以及媒体链路可用性分别核对，不能把开关打开当作媒体接通。
12. 设备时区为上海时，`2026-12-17T18:26:33Z` 应显示为次日 02:26，文档版本日期为 12 月 18 日；审计显示 `+08:00`。纯日期形式的考勤业务日不跨天。通话、公告、审批、文件、设备、通知和检索事件采用相同转换，不修改原始记录。
13. 用模拟接口在元数据返回后撤回文档访问权。草稿返回 403 或不能明确表示「无本人草稿」的 404，编辑器和核对页都应退出，不显示已有的私人草稿。若反向代理删除错误响应体，请先保留服务端 JSON 错误封装再复验，不能把所有 404 都当作草稿为空。网络不可用时不应直接覆盖未知的云端状态。
14. 当前媒体引擎不可用，离开语音、呼叫或会议页都不应自动进入画中画。将来接入真实媒体后，需分别验证 API 26–30 手动进入、API 31 及以上系统自动进入，且只允许本人已连接的视频通话。切至敏感内容、登出或挂断后，小窗不得显示聊天、文档或账号数据。策略测试不等于真机和跨网验收。

Android Studio 使用 Debug 变体，在 `app/src/debug/kotlin/com/haochat/mobile/ui/DocumentEditingPreviews.kt` 可查看小屏段落编辑、暗色表格、冲突与历史版本预览。`CorePreviews.kt` 复用会话行和筛选栏。Preview 使用虚构数据，不连接真实服务，也不是设备验收证据。

## 每轮迭代界面截图包

导出前在 F 盘中转位置用 `Assert-HaoChatScreenshot.ps1` 检查 PNG 头尾、解码和应用区域颜色变化。ATD 偶尔会返回同一张纯色图，即使进程与 UI 节点正常。遇到 `CAPTURE_UNIFORM` 时不落入需求目录，不登记成功清单，记录视觉复验阻塞；不能关闭敏感页保护。用获准的图形镜像重新验证前，应先确认是否还有安装权限。抽样通过也不能代替人工视觉确认。

无需连接设备即可运行 `Test-HaoChatScreenshotRegression.ps1 -ExistingScreenshot <已确认的项目截图> -UniformCapture <实际纯色截图>`。两份输入只读，不能拿历史图片冒充本批效果。日志门槛 `Test-HaoChatAndroidSecretLogging.ps1` 用 0/1/2 分别表示完整通过、发现违规、缺少必需证据。缺 Release DEX 时仍扫描可用源码和 Debug 配置，不会视作完整通过；发现敏感标记仅写 `[redacted]`。`Test-HaoChatPartialLoggingRegression.ps1` 需指定外置证据目录和只含 `println` 及无密钥内容的私钥起始标记的临时 Kotlin 反例目录，不能使用真实凭据。

每轮 Android 界面迭代完成并准备交接时，应在已授权真机或图形正常的模拟器上打开若干关键页面，逐页执行：

```powershell
cd F:\HaoChat
.\tools\android\Export-HaoChatIterationScreenshot.ps1 `
  -BatchId '2026-12-10_UX283-UX366' `
  -PageName '消息首页' `
  -Serial '<adb 设备序列号>'
```

截图固定保存到需求目录的 `图片\迭代截图\<批次>/`，同时维护 `截图说明.md` 和 `screenshots.csv`。建议至少覆盖消息首页、单聊或群聊、该轮新增的关键交互、工作台以及受影响的详情页；只截与本轮变化相关的页面，不为凑数量重复截图。

脚本只允许在 `com.haochat.mobile` 已安装且处于前台时截图，不负责登录、导航或提交业务操作，也不会访问手机中的其他应用和数据。默认把安装包与当前源码的关系标为“未核验”；只有已明确知道设备安装包来自哪个 Git 修订时，才传入 `-InstalledSourceRevision '<完整提交哈希>'`。安装来源未核验、模拟器黑屏或设备安装版落后时，图片只能作为参考，不得标记成最新源码实机效果或替代 WorkBuddy 验收。

截图目录属于仓库外需求资料，不复制进 Git，不截取账号密码、令牌或与项目无关的私人内容。详细自动化日志和测试证据仍写入 `F:\HaoChat-LocalData`。

定位兼容复验时按系统版本分别检查：API 26–29 使用受限的 legacy single-update 路径，API 30+ 使用 current-location 路径。两类设备都必须先确认冷启动、登录、进入工作台和打开考勤不会请求位置；只有选择外勤、确认隐私说明并点击“获取当前位置”后才允许请求。取消、拒绝、关闭系统定位或超时后不得自动提交打卡，也不得用占位经纬度代替真实结果。

## API 兼容冒烟脚本

已配置目标 AVD 后，可集中执行安装、启动、PID、错误日志和截图采集：

```powershell
cd F:\HaoChat
.\tools\android\Invoke-HaoChatAndroidCompatibility.ps1 -ApiLevels 29,34
```

同一 API 有多个 AVD 时可显式选择，避免命中已知不稳定设备：

```powershell
.\tools\android\Invoke-HaoChatAndroidCompatibility.ps1 -ApiLevels 35 -AvdName Pixel_3_API_35
```

脚本只使用已存在的 AVD，不会自动下载镜像或伪造运行结果。证据写入 `target/android-compatibility/<时间>/`，该目录不提交。返回码 `2` 表示至少一个目标 API 因未配置 AVD或环境问题而 `BLOCKED`，应先在 Android Studio Device Manager 用已安装镜像创建 AVD 后重跑。

返回码 `1` 表示至少一个目标出现产品或产物失败（安装、API 错配、进程、UI 层级、FATAL/ANR 或可选无障碍审计），不能降级解释为环境问题。添加 `-AuditAccessibility` 可检查基础 48dp/输入/密码语义；添加 `-ClearAppData` 可在模拟器上显式清除 HaoChat 测试状态后复验登录页，该选项不会对真机执行。

脚本会依次检查 `ANDROID_HOME`、`ANDROID_SDK_ROOT` 和本机已知 SDK 目录，并选择同时具备所需 `adb`、模拟器及系统镜像能力的根目录。若电脑存在“工具目录”和“镜像目录”分离的多个 SDK，建议显式传入 `-AndroidSdk`，避免 AVD 找不到 `system-images`。

TalkBack 环境探测只允许在模拟器执行，并在结束时恢复辅助功能开关：

```powershell
.\tools\android\Invoke-HaoChatTalkBackProbe.ps1 -Serial emulator-5554
```

`SUPPORTED_RUNTIME` 只证明 TalkBack 服务成功绑定且触摸探索已启用，不能替代人工听读顺序验收；镜像没有 TalkBack 或服务不能绑定时必须保留 `BLOCKED`。

对当前前台 HaoChat 页面执行基础 UIAutomator 无障碍审计：

```powershell
.\tools\android\Test-HaoChatUiAccessibility.ps1 `
  -Serial emulator-5554 `
  -RequiredText '欢迎使用 HaoChat','企业代码','账号','密码','安全登录'
```

实时模式只允许 `emulator-*`，会核对 HaoChat 是否为前台应用，并按实际 density 检查 48dp 触控目标、输入标签和密码语义。也可使用 `-UiXmlPath` 与 `-DensityDpi` 离线审计已保存层级。`PASS_UI_AUDIT` 是基础静态语义/尺寸证据，不能替代 TalkBack 人工耳听、颜色对比或完整业务流程验收。

Debug APK 受不同 Android SDK/build-tools 的 ZIP 排序和填充影响时，文件 SHA-256 可能不同。可用内容身份脚本同时核对每个 ZIP 条目的未压缩内容、签名证书和 16 KiB 对齐：

```powershell
.\tools\android\Test-HaoChatApkContentIdentity.ps1 `
  -ReferenceApk .\target\acceptance-evidence\hc-night-ux67-ux90\delivered-debug.apk `
  -CandidateApk .\clients\android\app\build\outputs\apk\debug\app-debug.apk
```

只有输出 `PASS_CONTENT_IDENTITY` 才能说明两包内容身份一致；`byteIdentity=false` 仍必须保留并解释，不能把内容级一致冒充为字节级可复现。Debug 包不作为发布制品，正式发布仍需受控、可复现的 Release 构建和生产签名流程。

Lint 完成后执行审核基线闸门：

```powershell
.\tools\android\Test-HaoChatAndroidLintBaseline.ps1
```

任何 Error、未审核 Warning ID 或已知 Warning 数量超出上限都会失败。现有上限为 `ObsoleteLintCustomCheck` 和 `OldTargetApi` 各 1、`GradleDependency` 和 `NewerVersionAvailable` 各 4，以 `Test-HaoChatAndroidLintBaseline.ps1` 为准。该闸门不是 suppress 或风险豁免，依赖与 target SDK 升级仍需独立兼容批次。

Debug 与 Release Manifest 合并完成后执行权限和组件暴露安全闸门：

```powershell
.\tools\android\Test-HaoChatAndroidManifestSecurity.ps1
```

脚本检查最终合并产物，而不只检查应用自身 Manifest：未审核权限、未显式声明 exported、未审核的导出组件、受系统权限保护不正确、Release 明文网络、备份开启、数据提取规则缺失或 FileProvider 暴露都会失败并返回 1；输入 Manifest 或规则文件缺失时返回 2。Debug 仅为本机联调允许明文 HTTP，Release 必须保持 `usesCleartextTraffic=false`。权限允许表包含应用直接声明的网络、通知和受控外勤定位，以及 WorkManager 合并引入的网络状态、唤醒、开机、前台服务和签名级动态广播权限；新增权限必须先独立审核，不能直接扩大允许表。

生成 Debug/Release BuildConfig 和 DEX 后执行敏感信息与调试输出闸门：

```powershell
.\tools\android\Test-HaoChatAndroidSecretLogging.ps1
```

脚本只扫描 Android 生产源码、Gradle 配置和本地生成产物，不读取测试账号或需求目录密钥文件。直接 Log/println/堆栈输出、高置信度私钥或云密钥格式、Release 本机地址、缺失的 R8/资源裁剪、错误的 Debug/Release API 地址都会失败并返回 1；必需输入缺失返回 2。字段名、模型属性和测试源码中的假令牌不作为真实密钥结论。Release DEX 必须包含无效 HTTPS 占位且不得包含模拟器或 localhost 地址；未签名 Release 仍禁止发布。

经本次授权审核的媒体权限仅限录音、相机、音频路由、旧蓝牙（最高 API 30）和蓝牙连接；相机不得声明为必须具备。只读复核两种合并清单，并用 `Test-HaoChatMediaManifestRegression.ps1` 验证允许与拒绝分支。清单通过不代表已授予运行时权限。

WorkBuddy 可用总入口一次执行工具语法、Lint 基线、Manifest 安全、敏感泄漏、存储与验收资料六个闸门：

```powershell
.\tools\android\Invoke-HaoChatAndroidQualityGates.ps1
```

总入口不重复构建、不连接设备，保留每个子闸门的独立目录与日志，并生成 `stages.csv` 和总 `summary.json`。全部通过返回 0；任何产品/产物 FAIL 返回 1；没有 FAIL 但至少一个环境 BLOCKED 返回 2。若 PowerShell 工具语法失败，总入口不会继续执行不可信脚本。

本机敏感存储边界可独立复验：

```powershell
.\tools\android\Test-HaoChatAndroidStorageSecurity.ps1
```

该闸门验证 Keystore AES-GCM 会话只以 ciphertext/iv 持久化、解密失败会清除状态、云备份与设备迁移排除敏感域，以及 FileProvider 只开放 `cacheDir/controlled-files` 子目录。发现明文 token 偏好、宽泛 root/files/external 路径、导出 provider 或 authority 不一致时返回 1；输入缺失返回 2。它只审查源码与 XML，不读取设备中的真实会话。

提交独立验收前核对当前会话的资料包完整性（无需安装）：

```powershell
.\tools\android\Test-HaoChatDeliveryIdsRegression.ps1
.\tools\android\Test-HaoChatAndroidAcceptancePack.ps1
```

在 `SESSION_HANDOFF.md` 用二级标题 `## HC-批次编号 · 日期` 声明本次交付。脚本核对验收条件、开发交接与必需章节，仍支持旧 UX 数字索引。`PASS_ACCEPTANCE_PACK` 仅表示材料齐全。`reports.csv` 只读列出符合 `HC-…-ACCEPTANCE-日期.md` 或 `HC-…-REVERIFY-日期.md` 的正式文件，排除模板；读取「最终结论」字段或旧版「结论」标题下的首项，不搜索全文猜测 PASS。`pendingIndependentAcceptance` 表示尚无同编号正式文件或最新文件结论不明确，不代表其他批次已通过。FIX 重验仅覆盖报告声明范围。独立结论始终以 WorkBuddy 原文为准。

若系统镜像完整但本机缺少命令行 AVD 管理工具，可创建专用测试 AVD：

```powershell
.\tools\android\New-HaoChatCompatibilityAvd.ps1 -ApiLevel 34
```

该脚本不会下载镜像，也不会覆盖已有 AVD；镜像不完整时会立即失败。AVD 位于用户的 `.android/avd`，属于本机测试状态，不进入 Git。

对已连接的单台设备或模拟器执行尺寸、方向与字体缩放巡检：

```powershell
.\tools\android\Invoke-HaoChatAdaptiveSmoke.ps1 -Profiles compact-normal,compact-medium,compact-large,compact-largest,landscape-normal,wide-normal
```

脚本会在每个配置下重启 HaoChat、采集启动结果、UI 层级和截图，并在结束时精确恢复设备原有的分辨率覆盖、密度覆盖、字体比例、自动旋转和固定方向。它不会登录、输入账号或提交业务数据；证据默认写入 `F:\HaoChat-LocalData\test-results\android-adaptive\时间戳`（可通过 HAOCHAT_LOCAL_DATA_ROOT 更换外置根），不得提交。个人真机应显式传入 `-Serial`，并优先先在获准模拟器执行。

需要同时检查每种配置的 48dp 触控目标、输入标签和密码语义时添加 `-AuditAccessibility`。如果横屏首屏只显示滚动控件的一部分，脚本会记录裁剪 observation、自动滚动并对完整控件再次审计；只有滚动后问题为 0 才通过。UIAutomator 空根节点会有限重试，连续失败仍明确停止。

2026-12-04 已在 Pixel 3 API 35 AVD 完成基础核心流程和断网恢复验证。2026-12-05 已在小米 13 Android 16 / API 36 真机完成登录后核心流程、UX01–UX03 展示、Keystore 会话恢复、断网自动回连及 PDF 系统预览选择器验证。2026-12-06 又在 API 35、1080x1920 模拟器用最终 Debug 包完成登录、新设备验证、四主导航、UX04–UX24 的消息/工作台/审批/考勤/文件/通讯录/设备安全集中巡检；考勤快捷区无截断或重叠，冷启动、登录和打开考勤均未自动请求定位。2026-12-09 在 API 34 ATD 对 1.0、1.3、1.5、2.0 字体、横屏和 600dp 以上宽屏完成登录页结构巡检；横屏滚动后登录主操作和 Keystore 提示可达，测试前后模拟器设置一致。ATD 截图全黑，因此该证据只证明窗口尺寸、语义层级和操作可达，不作为视觉样式通过。为避免污染体验数据，巡检未提交审批、打卡、文件或设备高风险写操作。API 26–33 和完整文件导出仍待设备证据，不能以 API 34–36 或编译结果代替。

## 本批群协作与文件复验

`HC-NIGHT-20261218-19-PRODUCT` 的投票结果规则、v2 创建兼容边界、V44 迁移、群签到定位及文件库权限操作，见 [群协作与文件版本复验](GROUP_AND_FILE_COLLABORATION_GUIDE.md)。混合旧服务端不能安全读取受限投票，升级/回退须遵守该说明。当前仅编译与自动化验证，无新的设备安装或视觉 PASS。

本批还完善了原生文档与普通文件操作边界、下载策略与委托期限、旧票据失效和文档中心未知结果核对。聊天原生附件显示「查看文档详情」，再进入文档中心编辑；保存的是 JSON 文档数据，不能按 Office/PDF 导出理解。权限、回执和复验矩阵以 `docs/GROUP_AND_FILE_COLLABORATION_GUIDE.md` 为准。

## 安全与回滚

- 会话凭据用 Android Keystore 的 AES-GCM 密钥加密，本机偏好中只有密文和随机 IV。
- 设备 ID 只用于服务端设备信任，访问令牌不进入 WebSocket URL；连接使用 60 秒一次性票据。
- 401 刷新在进程内单飞；并发失败请求不会重复消费已轮换的刷新令牌。
- 刷新接口明确返回 401 时清除失效会话；断网或服务端 5xx 时保留加密会话，待网络恢复后重试。
- 文件选择器允许选择本机文件，服务端继续校验允许的文件类型；文件在后台读取，上传和预览限制 10 MB，系统“另存为”下载限制 100 MB 并直接流式写入目标位置，避免把完整下载长期保存在内存或普通缓存。
- 「外部预览」先经过文档 `open-with` 当前策略/权限校验，再以 DOWNLOAD 票据写入应用内部 `controlled-files` 临时缓存，通过 FileProvider 只读 URI 交给外部应用；403/404 或旧节点不支持时不回退 PREVIEW。应用内图片缩略图和原生文档查看独立使用已有预览权限，普通 PDF 等格式尚无内置渲染器。后续外部预览时尝试清理超过一小时的缓存，外部应用的截图/复制能力不受 HaoChat 完全控制；本批设备行为仍待验。
- 清理失败保留当前页面的明确提示；旧页面和取消不弹入新页面。开发调试器可读取 `FileTransferDiagnostics.process.snapshot()`：无失败为 null，观察到清理失败为 CLEANUP_FAILED；只保存一个进程内布尔标记，不含文件名、URI、账号、异常内容或次数，不输出 Logcat、不写磁盘。它不是持久审计、当前清理状态或已自动修复证明，进程结束即消失。
- 聊天与文件库预览/保存按账号及本次页面归属发布，聊天还检查原消息仍可见且未撤回。返回同一聊天不会接受旧访问结果。取消在下一次输出写入前被检查；正在阻塞的网络/系统 provider 仍受其返回和超时影响，不保证立即中断。未完成传输仅尝试清理本次已开始写入的目标，失败诊断为 FILE_TRANSFER_CLEANUP_FAILED；成功保存文件保留。当前源码尚无新增 SAF/查看器设备验证。
- Android 13+ 需用户授权通知；锁屏只显示通用工作通知，不显示正文。WorkManager 周期补拉最短约 15 分钟且受省电策略影响，不等同于即时推送。
- 合并后的 Manifest 包含 WorkManager 所需的网络、唤醒和后台调度声明；不申请广泛存储或系统通讯录权限。`CAMERA` 和 `RECORD_AUDIO` 按拍摄、录音及相应通话操作请求，相机硬件可选。音频路由使用 `MODIFY_AUDIO_SETTINGS`；旧 `BLUETOOTH` 最高 API 30，较新平台使用 `BLUETOOTH_CONNECT`，不授权蓝牙扫描。粗略/精确位置仅用于明确发起的外勤打卡、群签到及签到地点设置；应用启动、登录、后台同步、Wi-Fi 打卡和单纯进入页面均不得请求位置。
- 卸载应用会删除本机数据；服务端仍可通过设备管理执行远程退出。
- EP-12/EP-13 没有服务端迁移。回滚 Android 客户端只需卸载 APK 或撤销 `clients/android/`，不会改变服务端数据；用户通过系统“另存为”导出的文件不会随卸载自动删除。
- EP-14 Android 加固同样不含服务端迁移；Windows、iOS 真机构建与音视频不在本轮范围。
- 审批中心已支持受控申请和待办动作，但最终授权、实例状态、附件权限和高风险确认均由服务端决定；客户端回滚不回滚已经由服务端接受的业务动作。
- 考勤已支持受控 Wi-Fi/外勤打卡、请假、销假、补卡和申诉；外勤位置只在明确操作后一次性取得。移动管理入口由服务端角色与具体权限决定。
