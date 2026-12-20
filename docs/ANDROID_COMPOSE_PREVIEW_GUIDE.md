# Android Compose Preview 使用指南

## 目的

HaoChat Android 页面大多依赖登录态、网络、数据库和 `MainViewModel`。为保证 Android Studio 能稳定预览界面，项目在 Debug 源集中提供独立的静态预览场景。预览数据均为固定脱敏数据，不读取真实账号、令牌、文件、数据库或后端接口。

## 打开方式

1. 使用 Android Studio 打开 `clients/android`。
2. 等待 Gradle Sync 和索引完成，并确保 Build Variant 为 `debug`。
3. 打开 `app/src/debug/kotlin/com/haochat/mobile/ui` 下任一 `*Previews.kt` 文件。
4. 在编辑器右上角选择 `Split` 或 `Design`，再点击刷新按钮。
5. 可通过 Preview 面板的 Group 筛选“认证”“核心”“协作”“文档”“群协作”“安全”“管理”“RTC”或“暗色”。

如果右侧没有 Preview 面板，使用 `View > Tool Windows > Preview` 打开。首次预览需要完成一次 Debug Kotlin 编译；预览不要求启动后端、模拟器或真机。

## 当前覆盖

- 认证：登录、验证码登录、企业邀请。
- 核心：消息首页、单聊、群聊、工作台、通讯录、成员资料、我的。
- 协作：通知、审批、考勤、安全文件、企业公告、企业信息查找。
- 文档：`CollaborationPreviews.kt` 查看文档中心，`DocumentEditingPreviews.kt` 查看段落、表格、历史比较及本机修改/正式版本/本人云端草稿核对。示例不提交任何实际版本。
- 群协作与安全：群聊详情、新建群聊、设备安全、业务空间、群投票、群签到、资料收集。
- 管理：企业管理手机/宽屏、运维摘要、安全审计暗色；四域使用固定脱敏投影和纯回调。
- 企业管理分区：在 `AdminAndRtcPreviews.kt` 可直接预览组织岗位、窄屏成员、角色授权、登录邀请、暗色通话会议及大字号分区待刷新。预览入口与实际页面共享布局，示例不会提交管理命令。
- RTC：加入前大厅、会议成员网格和媒体适配器缺失时的一对一安全停止页面；不把 Preview 当作真实媒体证据。
- 主题：消息首页和群聊提供独立暗色预览。

## 代码约束

- Preview 代码仅位于 `src/debug`，不会进入 Release 包。
- Preview 不创建或模拟真实 `MainViewModel`，避免网络、存储和生命周期副作用。
- 通用演示组件集中在 `PreviewComponents.kt`，页面预览按业务领域拆分。
- 新增用户可见主页面时，应同时增加至少一个 393 × 852 的 Debug Preview；深色适配风险较高的页面应增加暗色 Preview。
- Preview 中禁止放入真实手机号、邮箱、密码、令牌、企业数据和本地绝对路径。

## 常见问题

- `No Preview Found`：确认打开的是带 `@Preview` 的 `*Previews.kt` 文件，而不是生产页面文件。
- Preview 一直加载：执行 Gradle Sync，并确认当前使用 JDK 21 和 `debug` Build Variant。
- 中文显示或主题不一致：确认预览外层使用 `PreviewTheme`，生产页面使用 `HaoChatTheme`。
- 生产页面改动后预览未更新：点击 Preview 面板刷新；涉及签名变更时先编译 `:app:compileDebugKotlin`。
