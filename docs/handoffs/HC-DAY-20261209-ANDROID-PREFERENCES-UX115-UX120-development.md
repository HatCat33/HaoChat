# HC-DAY-20261209-ANDROID-PREFERENCES-UX115-UX120 开发交接单

## 交付标识

- 需求名称：Android SharedPreferences KTX 一致性与静态质量收口
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、全量测试、Lint、Debug 构建和 API 35 冷启动完成；未提交、未推送、未发布

## 实现范围

- UX115：设备 ID 首次生成改用 AndroidX KTX `edit`，懒加载、UUID 格式、偏好名和 Key 不变。
- UX116：通知权限“已请求”标记改用 KTX `edit`，仍在权限启动器调用前异步写入。
- UX117：通知去重 ID 集合改用 KTX `edit`，仍保留最近 200 个 ID。
- UX118：加密会话 ciphertext 与 IV 在同一个 KTX editor lambda 内成对写入；clear 使用同一 KTX API。
- UX119：主题偏好改用 KTX `edit`，偏好值和 Compose 状态更新顺序不变。
- UX120：关闭全部 6 个 `UseKtx` 警告，并完成自动化、Lint、构建与 API 35 冷启动。
- 所有 KTX edit 均使用默认 `commit=false`，保持原先 `.apply()` 的异步语义。

## 权限与数据

- 未修改偏好文件名、Key、加密算法、密钥别名、Base64 格式、设备 ID 或通知内容。
- 安全会话仍只存 ciphertext/IV，不记录明文令牌；本批没有读取或输出已有会话。
- API 35 运行使用空登录页，不输入凭据、不登录、不触发通知权限。
- 无服务端接口、权限、租户或数据变化。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android 全量测试 | `gradlew.bat test lintDebug --no-daemon --no-parallel` | PASS：app 173、core-sync 11，共 184 项；0 失败 | 两模块 `build/test-results/` |
| Android Lint | 同上 | PASS：0 Error；Warning 从 13 降至 7；`UseKtx` 6→0 | `clients/android/app/build/reports/lint-results-debug.xml` |
| 源码扫描 | `rg "\.edit\(\)"` | PASS：生产 Kotlin 源码无旧链式写法 | 当前工作区 |
| Debug 构建 | `gradlew.bat :app:assembleDebug` | PASS；SHA-256 `E0FB6BAE4765B55658E77F9FE4F33894B4132D8FAA0CA0632E5CB8B5CD7BA860` | `clients/android/app/build/outputs/apk/debug/app-debug.apk` |
| API 35 冷启动 | 覆盖安装、PID、UIAutomator、logcat | PASS：PID 7859；UI 8,359 bytes；0 FATAL/ANR；辅助功能关闭 | `target/android-device/ux115-ux120-api35/` |
| 工作区卫生 | `git diff --check` | PASS：无空白错误；仅既有 LF→CRLF 提示 | 当前工作区 |

## 部署、兼容与回滚

- 配置变化：无。
- 数据迁移：无；偏好数据格式完全兼容。
- 向后兼容：AndroidX Core KTX 已是现有依赖；最低 API 26 不变。
- 回滚：回退五个 Kotlin 文件的 KTX edit 调用即可；无需清理偏好或会话数据。
- 预期停机或影响：无。

## 已知风险与验收重点

- 剩余 7 个 Lint Warning 均为依赖/compileSdk/targetSdk 升级提示或旧依赖 lint registry；未在无专项兼容批次时升级版本。
- API 35 UIAutomator 首次采集偶发 null root，有限重试后成功；应用安装、PID 和日志均正常。这是已记录的模拟器工具环境波动。
- 本批未用已登录会话验证 Keystore 恢复，因为偏好 Key/密文格式未变且不应为静态迁移读取用户凭据；验收方可在隔离测试账号上验证保存—重启—恢复。
