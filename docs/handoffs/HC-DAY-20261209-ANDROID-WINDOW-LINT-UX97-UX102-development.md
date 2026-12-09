# HC-DAY-20261209-ANDROID-WINDOW-LINT-UX97-UX102 开发交接单

## 交付标识

- 需求名称：Android 真实窗口尺寸、滚动组合性能与通知权限平台边界
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、自动化、Lint、Debug 构建和 API 35 运行证据完成；未提交、未推送、未发布

## 实现范围

- UX97：主页导航模式改用 `LocalWindowInfo.current.containerSize` 经当前 Density 换算的实际容器宽度，不再使用会因系统栏/目标 SDK 产生差异的 `Configuration.screenWidthDp`。
- UX98：会话标签密度使用同一窗口宽度来源，原 600dp 临界规则不变。
- UX99：聊天消息气泡宽度使用实际窗口容器宽度，继续保留头像空间与 420dp 阅读宽度上限。
- UX100：“回到最新”按钮改用 `derivedStateOf` 过滤列表首项的高频变化，只在阈值结论改变时触发组合更新。
- UX101：通知权限启动封装为 `@RequiresApi(33)` 方法，并在调用点显式检查 `Build.VERSION_CODES.TIRAMISU`；API 26–32 不会调用 Android 13 权限入口。
- UX102：保留既有纯函数回归测试，完成 Lint、Debug 构建和 API 35 登录页运行证据。
- 不新增业务入口、服务端接口、权限声明、数据库迁移或业务写操作。

## 权限与数据

- Manifest 权限没有变化；`POST_NOTIFICATIONS` 仍只在登录后且 Android 13+、未授权、未请求过时触发。
- API 35 运行验证停留在登录页，没有输入凭据、登录或请求通知权限。
- 窗口宽度仅来自当前 Compose 容器像素与屏幕 Density，不读取设备标识或个人数据。
- 本批不触及租户、角色、文件动作权限或服务端审计逻辑。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android app 单元测试 | `gradlew.bat :app:testDebugUnitTest :app:lintDebug --no-daemon --no-parallel` | PASS：173 项，0 失败/错误/跳过 | `clients/android/app/build/test-results/testDebugUnitTest/` |
| Android Lint | 同上，读取 XML | PASS：0 Error；Warning 从 18 降至 13 | `clients/android/app/build/reports/lint-results-debug.xml` |
| 目标警告关闭 | 核对 Lint ID | PASS：3 个 `ConfigurationScreenWidthHeight`、1 个 `FrequentlyChangingValue`、1 个 `InlinedApi` 均关闭 | Lint XML |
| Debug 构建 | `gradlew.bat :app:assembleDebug --no-daemon --no-parallel` | PASS；SHA-256 `0BA802536EA6C6C469692DD4939202B9F40D13D5FB21D49FD9641DEFC9C5BD19` | `clients/android/app/build/outputs/apk/debug/app-debug.apk` |
| API 35 图形模拟器 | 覆盖安装、登录页截图/UIAutomator、PID、logcat | PASS：API 35；PID 5327；UI XML 8,359 bytes；登录页完整；无 HaoChat FATAL/ANR | `target/android-device/ux97-ux102-api35/` |
| 辅助功能状态 | 运行结束读取 secure settings | PASS：`accessibility_enabled=0`、服务 `null` | 同目录 `summary.json` |
| 工作区卫生 | `git diff --check` | PASS：无空白错误；仅既有 LF→CRLF 提示 | 当前工作区 |

## 部署、兼容与回滚

- 配置变化：无。
- 数据迁移：无。
- 向后兼容：最低 API 26 不变；通知权限仍只在 API 33+ 路径访问；窗口宽度纯函数的 599/600dp 临界测试保持通过。
- 回滚：回退 `HaoChatApp.kt` 的容器宽度/派生状态和 `MainActivity.kt` 的 API 封装即可；无服务端或本机业务数据需要回滚。
- 预期停机或影响：无。

## 已知风险与验收重点

- 当前剩余 13 个 Lint Warning 为：依赖/SDK 有新版本提示、旧 Lifecycle lint registry、target SDK 提示和 6 个 SharedPreferences KTX 建议；无 Error。
- 不在缺少 API 26–33 设备证据时宣称全版本运行通过。
- API 35 `am start -W` 曾因模拟器窗口响应超过 20 秒返回 timeout，但随后 PID、截图和 UIAutomator 均证明应用已正常启动；日志无产品 FATAL/ANR。验收方应以完整证据而非单一等待返回判断。
- 建议验收方重点复核可调整窗口/宽屏时导航临界行为、长聊天滚动按钮以及 API 32/33 的通知权限边界。
