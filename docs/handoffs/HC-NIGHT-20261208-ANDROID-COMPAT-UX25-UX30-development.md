# HC-NIGHT-20261208-ANDROID-COMPAT-UX25-UX30 开发交接单

## 交付标识

- 需求名称：Android 配置、主题、协作密度与兼容证据闭环
- 需求版本：UX25–UX30
- Git 分支：`master`
- Commit/hash：基线 `0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`；工作区未提交
- 交接时间：2026-12-09 00:30（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：Debug API 地址由 Gradle 属性注入，默认恢复模拟器宿主机 `10.0.2.2`，移除个人热点 IP；Release 继续使用无效 HTTPS 占位。
- 已实现：“跟随系统 / 浅色 / 深色”三态主题，本机偏好持久化在独立 SharedPreferences，不进入账号会话或服务端。
- 已实现：会话行紧凑层级，展示现有内部群、草稿、置顶、免打扰、未读和时间状态，并保持长文本省略。
- 已实现：群聊文件、重要、提及、查找和群详情快捷区；单聊保留文件和重要消息入口，不显示群专属快捷区。
- 已实现：考勤月历展开/收起，折叠摘要优先保留所选日期服务端结果，否则展示本月正常、异常、请假和休息统计；日详情和底部快捷操作不受影响。
- 已实现：兼容 AVD 创建及 ADB 证据脚本，API 34 ATD 完成安装、冷启动、进程、前台 Activity、UI 层级和错误日志冒烟。
- 明确未实现：API 29 运行验证（本机镜像下载不完整）；API 26–33 其他版本；登录后的 API 34 业务页面视觉验收；iOS、Windows、音视频和生产发布。
- 关键设计决定：本批只整理服务端已有能力的客户端可发现性，不新增接口、数据库、角色、权限或考勤规则；ATD 全黑截图不计视觉通过，以 UI 层级和前台 Activity 证明首屏结构运行。
- 变更文件/模块：`clients/android/app`、`tools/android`、Android 运行说明与兼容矩阵、项目计划、验收单和会话交接。

## 权限与数据

- 受影响角色和数据范围：仅已登录用户本人的客户端展示和本机偏好；服务端返回范围不变。
- 服务端授权点：消息、文件、群成员、搜索、考勤和群详情继续使用既有接口的身份、租户、状态与动作授权。
- 文件权限：文件快捷入口不绕过查看、预览、下载、上传、转发等既有逐项权限。
- 多租户隔离方式：客户端不缓存或合并未授权租户数据；所有业务数据继续来自当前会话的版本化 API。
- 审计事件：本批没有新增业务写行为；既有消息、文件、考勤和群治理动作继续由服务端审计。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 单元测试 | `gradlew.bat test --no-daemon --no-parallel` | PASS；app 149、core-sync 11，合计 160；0 失败/错误/跳过 | `clients/android/*/build/test-results/`（不提交） |
| Lint | `gradlew.bat lintDebug` | PASS；0 错误、14 警告 | `clients/android/app/build/reports/lint-results-debug.html`（不提交） |
| Debug/Release | `gradlew.bat assembleDebug assembleRelease` | PASS；Debug/Release 均成功 | `clients/android/app/build/outputs/apk/`（不提交） |
| APK 核对 | SHA-256 | Debug `65FD7649135965C67B2CD52F1042BB1930FB053B7B59D32F7826FCE45076E0C5`；Release unsigned `EC9536B779479D5B0A3C15209D5C35A7F1A176197F374CACF587B271B3F5409F` | 本地构建产物，不提交、不发布 |
| API 34 冒烟 | `Invoke-HaoChatAndroidCompatibility.ps1 -ApiLevels 34` | PASS；安装、冷启动、进程、前台 Activity、登录页 UI 层级通过，无产品致命异常 | `target/android-compatibility/20261209-001709/`（不提交） |
| API 29 | 完整镜像文件检查及 AVD 创建脚本 | BLOCKED；仅有下载残留，缺少系统镜像文件 | 本机 SDK；兼容矩阵已如实记录 |
| 依赖安全 | 仅本进程读取 `nvd_key.txt` 后执行 Dependency-Check 13.0.0 | BLOCKED；NVD 官方返回 Invalid API Key，未形成新鲜审计结论 | `target/dependency-audit.log`、`target/dependency-check-report.html`（不提交） |
| 仓库卫生 | `git diff --check`、IP 搜索、状态检查 | PASS；无空白错误；个人热点 IP 不在本批源码/脚本/验收文档中 | 命令输出 |

## 部署、迁移与回滚

- 配置变化：Debug 缺省地址为 `http://10.0.2.2:8080/`；真机通过 `HAOCHAT_API_BASE_URL` 本地覆盖。主题偏好写入应用私有 SharedPreferences。
- 数据迁移步骤：无数据库和服务端迁移；已有安装首次读取主题时默认“跟随系统”。
- 向后兼容：最低 API 26 不变；Compose、Keystore、网络契约和业务接口不变。
- 回滚步骤：回退本批 Android 展示、主题偏好、Gradle 默认值、脚本和文档即可；卸载应用会清除本机主题偏好。
- 预期停机或影响：无服务端停机；不部署生产。

## 已知风险

- API 34 ATD 的 `screencap` 全黑，登录页结构由 UIAutomator 层级证实，主题和业务页面视觉仍需常规 AVD/真机验收。
- API 29 镜像未完整下载；API 26–33 兼容仍不能宣称通过。
- NVD Key 即使从用户指定本地文件读取，官方仍判定无效；依赖漏洞结论不新鲜，生产候选闸门仍未关闭。
- Lint 的 14 项警告主要是版本建议、KTX 建议和既有兼容检查，本批无 Error；升级依赖需单独验收，不在本批顺带处理。
- 需要验收方重点验证：三态主题重启保持、深浅色可读性、360dp 会话行、群聊快捷区、考勤折叠后日详情和底部操作、Release 明文策略。
- 需要人工决策：补齐 API 29/其他低版本镜像资源，以及获取有效 NVD API Key。
