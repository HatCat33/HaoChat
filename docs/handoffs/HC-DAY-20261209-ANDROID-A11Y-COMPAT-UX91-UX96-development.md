# HC-DAY-20261209-ANDROID-A11Y-COMPAT-UX91-UX96 开发交接单

## 交付标识

- 需求名称：Android 最小触控目标、API 35、TalkBack 与兼容证据收口
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、集中验证和开发证据完成；未提交、未推送、未发布

## 前置验收与范围

- WorkBuddy 已对 `HC-NIGHT-20261209-ANDROID-UX67-UX90` 给出正式 `PASS`，允许进入下一开发阶段；历史报告未被修改。
- 本批关闭报告 R-31，并补充 R-27、R-29、R-30 的可审计证据。R-28 NVD Key 无效和 R-22 需求工作簿定位属于外部/归档风险，不在客户端代码内伪造关闭。
- 不新增服务端接口、数据库迁移、角色、权限、业务写操作、生产签名或生产发布。

## 实现范围

- UX91：考勤日期详情关闭按钮使用共享的 48dp 最小触控目标；图标保持 Material 默认视觉尺寸。
- UX92：`AdaptivePresentation.kt` 提供 `minimumTouchTargetDp = 48`，单元测试锁定该值；源码扫描未发现其他显式小于 48dp 的 `IconButton Modifier.size(...)`。
- UX93：Pixel 3 API 35 图形模拟器完成最新 Debug APK 安装、冷启动、登录页截图、UIAutomator、PID 与产品 FATAL/ANR 检查。
- UX94：新增仅允许模拟器使用的 TalkBack 探测脚本。已确认 TalkBack Bound、触摸探索开启和登录页真实辅助焦点；脚本结束后精确恢复辅助功能状态。自动化不冒充人工耳听顺序通过。
- UX95：兼容脚本和 AVD 创建脚本接受 API 26–35 任意子集；缺少 AVD/镜像时只报告 `BLOCKED`。新增 SDK 能力解析，避免本机多个 SDK 根目录导致工具与镜像错配。
- UX96：修正本批证据目录和状态命名；运行指南、兼容矩阵与交接如实区分运行时支持、人工验收和外部阻塞。
- 额外关闭 R-27 证据缺口：新增 `Test-HaoChatApkContentIdentity.ps1`，逐条目计算 SHA-256，同时校验签名证书和 16 KiB zipalign，不把文件哈希不同误报为内容变化。

## 权限与数据

- TalkBack 探测仅接受 `emulator-*`，不会在个人真机自动启用辅助功能。
- 本批 API 35 运行停留在登录页；未输入账号、密码或令牌，未发送消息、建群、邀请、打卡或修改服务端偏好。
- 模拟器检查结束后 HaoChat 应用数据已清理；辅助功能为 `0`，启用服务为 `null`。
- APK 身份脚本只读取本地 APK ZIP 条目、签名证书和对齐信息，不读取账号、密钥或业务数据。
- 不涉及文件动作权限、多租户授权或服务端审计变化；既有服务端仍为最终授权权威。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 定向展示测试 | `:app:testDebugUnitTest`，限定 Adaptive/Accessibility/Attendance 三组 | PASS：24 项，0 失败/错误/跳过 | `clients/android/app/build/test-results/testDebugUnitTest/` |
| 集中自动化 | `gradlew.bat test lintDebug --no-daemon --no-parallel` | PASS：app 173 项、core-sync 11 项，共 184 项；0 失败/错误/跳过 | 两模块 `build/test-results/` |
| Android Lint | 同上，读取 XML | PASS：0 Error、18 Warning | `clients/android/app/build/reports/lint-results-debug.xml` |
| PowerShell 工具 | 解析全部 `tools/android/*.ps1` | PASS：0 个语法错误 | 当前工作区 |
| 最小触控目标 | 单测 + 源码扫描 | PASS：共享值 48dp；日期详情关闭按钮使用共享值 | `AdaptivePresentationTest.kt`、`HaoChatApp.kt` |
| API 35 图形模拟器 | 安装、冷启动、截图、UIAutomator、PID、logcat | PASS：API 35；登录页正常；进程存活；最终扫描无 HaoChat FATAL/ANR | `target/android-device/ux91-ux96-api35/` |
| TalkBack 运行时 | 服务绑定、触摸探索、辅助焦点、状态恢复 | `SUPPORTED_RUNTIME`；人工连续听读仍保留 | `target/android-talkback/20261209-090356/` |
| APK 内容身份 | 对交付/重建 Debug 包逐条目、证书、16 KiB 对齐核验 | `PASS_CONTENT_IDENTITY`：139/139 内容一致；证书一致；均对齐；文件 SHA 不同 | `target/android-apk-identity/20261209-091037/` |
| 工作区卫生 | `git diff --check` | PASS：无空白错误；仅既有 LF→CRLF 提示 | 当前工作区 |

## 部署、兼容与回滚

- 配置变化：无应用运行配置变化；工具可显式选择具备目标能力的 Android SDK 根目录。
- 数据迁移：无。
- 向后兼容：应用最低 API 仍为 26；脚本参数范围改为 API 26–35，不代表缺失设备已经运行通过。
- 回滚：回退触控常量、日期详情按钮、对应测试、Android 工具和文档即可；无服务端数据需要恢复。
- 预期停机或影响：无。

## 风险与验收重点

- R-31 已由 48dp 共享触控目标关闭。
- R-29 部分关闭：API 35 图形运行、TalkBack 服务/触摸探索/真实辅助焦点已有证据；人工耳听完整朗读顺序仍需独立验收。
- R-27 已有稳定内容身份校验：本机两个 SDK 根目录和不同 build-tools 可改变 Debug ZIP 排序/填充；139/139 条目内容、签名证书和 zipalign 一致。Debug 仍不具备字节级可复现性，也不是发布制品。
- API 26–33 仍无完整运行矩阵；API 29 镜像不完整。脚本会如实 `BLOCKED`，不得用 API 34/35 或编译兼容替代。
- NVD 官方仍判定需求目录中的 Key 无效，新鲜 CVE 审计保持外部 `BLOCKED`；不得进入生产候选或发布。
- WorkBuddy 验收方应重点复核 48dp 实际触控、探测脚本状态恢复、API 35 证据以及 APK 内容身份脚本的失败退出语义。
