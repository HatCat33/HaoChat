# HC-NIGHT-20261209-ANDROID-UX67-UX90 开发交接单

## 交付标识

- 需求名称：Android 群成员、考勤月历、可访问性与多人选择连续性
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：实现与集中回归完成；未提交、未推送、未发布

## 实现范围

- UX67–UX72：群成员按群主、管理员、成员、未知角色稳定分层；同角色使用简体中文 Collator 与账号兜底排序；全部/管理者/已禁言显示可见数量；当前用户标注“我”；仅服务端角色层级允许的目标显示管理入口；禁言显示截止、到期或安全回退；说明成员列表可见策略与动作边界。
- UX73–UX78：周一开头月历补齐相邻月份日期；相邻月灰显且不可选；历史月份可返回本月；今天、选中、普通日期区分；`corrected=true` 显示“修”；状态点只来自选定月份服务端结果；无结果继续解释不等于缺卡或异常。
- UX79–UX84：会话、消息操作、群成员和考勤日期补齐读屏组合语义；免打扰仍朗读真实未读数；消息操作不读取正文；不可管理成员没有点击动作；高频更多/取消操作与日历日期使用最小交互尺寸；颜色、图标和状态点均有对应文字语义。
- UX85–UX90：新建群与邀请成员使用 ID→成员快照保存选择，跨部门/搜索切换不丢已选姓名；显示稳定排序的姓名摘要；支持单独移除和清空；服务端写入前展示群名/目标群、成员姓名和人数并允许返回修改；本人、已有成员和非在职候选继续排除。
- 不新增服务端接口、数据库迁移、角色、权限、定位读取、通知策略、生产签名或生产发布。

## 权限与数据

- 所有成员、会话、消息、文件、考勤和审批数据仍来自服务端对当前账号授权后的响应；客户端只整理展示，不扩大数据范围。
- 群成员动作继续由服务端校验租户、群角色、目标角色、成员状态、确认词和审计；客户端可管理入口不是授权依据。
- 新建群/邀请成员确认页只保留当前对话框内的成员 ID 和已显示姓名，不持久化账号清单；提交时服务端重新校验在职、重复、本人和现有成员。
- 消息操作的辅助功能标签只使用发送者显示名、顺序和状态，不拼接正文、令牌、文件内容或隐藏字段。
- 考勤日期状态只使用服务端返回结果；相邻月份和缺失日期不推断异常。

## 验证记录

| 检查项 | 方法 | 结果 | 证据 |
|---|---|---|---|
| Android 应用单元测试 | `gradlew.bat test` | PASS：app 172 项，0 失败/错误/跳过 | `clients/android/app/build/test-results/testDebugUnitTest/` |
| 同步核心单元测试 | `gradlew.bat test` | PASS：core-sync 11 项，0 失败/错误/跳过 | `clients/android/core-sync/build/test-results/test/` |
| Android Lint | `gradlew.bat lintDebug` | PASS：0 错误、18 警告 | `clients/android/app/build/reports/lint-results-debug.html` |
| Debug 构建 | `gradlew.bat assembleDebug` | PASS；20,244,261 bytes；SHA-256 `37640F60DFAAF50B078E92D620C0177CC63427AC4F45E955155FA9A013E6336D` | `clients/android/app/build/outputs/apk/debug/app-debug.apk` |
| Release 构建 | `gradlew.bat assembleRelease` | PASS；unsigned 1,801,778 bytes；SHA-256 `98369A8B726BF700759DF5F259AB6C24F624E6C7D9121CB9CC2606915A1651B4` | `clients/android/app/build/outputs/apk/release/app-release-unsigned.apk` |
| API 34 ATD 最终包 | 覆盖安装、冷启动、进程/前台窗口、UIAutomator、桌面测试账号登录与本机验收码 | PASS：进入消息首页，无产品 FATAL/ANR；后端 `10.0.2.2:8080` 可达 | `target/android-device/ux67-ux90-emulator/` |
| API 35 图形模拟器 | Pixel 3 API 35 冷启动、覆盖安装、登录、新建群确认前流程、群详情与考勤跨月只读检查 | PASS：登录页、挑战页与登录后核心业务页完整可见；跨搜索保留两名已选成员并显示提交前确认；群成员层级/本人/只读边界正确；考勤支持跨月与回到本月；未执行业务写入；无 HaoChat FATAL/ANR。系统 Google Play 服务在冷启动时发生独立 ANR，不属于 HaoChat 进程 | `target/android-device/pixel3-api35-boot/`、`target/android-device/pixel3-api35-business/` |
| 依赖漏洞审计 | 使用需求目录 44 位 Key 执行 `Invoke-DependencyAudit.ps1 -FailOnWarning` | BLOCKED：NVD 官方返回 `Invalid API Key`；本地缓存报告不是新鲜结论 | `target/dependency-audit.log`、`target/dependency-check-report.html` |
| 工作区卫生 | `git diff --check`；敏感产物边界核对 | 无空白错误；仅既有 LF→CRLF 提示；APK/build/target/账号/密钥不纳入提交 | 当前工作区 |
| 独立验收准备复核 | `gradlew.bat test lintDebug --rerun-tasks --no-daemon --no-parallel`；API 34 六种自适应配置、主题重启保持、安装 APK 内容级比对 | PASS：183 项 0 失败/错误/跳过；Lint 0 Error/18 Warning；设置恢复；浅色重启保持后恢复跟随系统；安装包 Manifest/classes.dex/resources 与最终 APK 一致 | `target/acceptance-evidence/hc-night-ux25-ux90/`、`target/android-adaptive/20261209-034646/` |

## 部署、兼容与回滚

- 数据迁移：无。
- 接口变化：无，继续使用既有版本化 REST/WebSocket 契约。
- 最低版本：Android API 26；本批运行证据为 API 34 ATD 与 API 35 Pixel 3 图形模拟器，Android 16 真机未重复打扰。
- 本机验收模式：模拟器登录时临时启动 `HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED=true`；只读复验结束后已使用 `Start-HaoChatReview.ps1 -SkipVerify` 重启默认模式。新设备探针确认登录返回 428、挑战 `delivered=false`，且原始响应不包含 `reviewCode` 字段。
- 设备收尾：API 35 图形模拟器已关闭；API 34 ATD 保持运行；用户真机未被本批次访问。
- 回滚：回退 `AccessibilityPresentation.kt`、`GroupSelectionPresentation.kt`、群详情/主 UI 变更及对应测试和文档即可；无服务端数据需要回滚。

## 已知风险与验收重点

- API 34 ATD 截图仍受黑屏限制，运行证据以 UIAutomator、前台 Activity、进程和异常日志为准；API 35 图形模拟器已补齐登录、挑战和登录后核心业务页的只读视觉/UIAutomator 证据。
- API 29 镜像下载不完整，其余 API 26–33 尚无本晚新增运行证据。
- 读屏自动化覆盖的是确定性语义生成与 UIAutomator 暴露，不替代 TalkBack 人工走查；请重点检查会话行、消息更多、群成员和考勤月历朗读顺序。
- 新建群和邀请成员是业务写操作；独立验收时建议使用可清理的测试群，核对确认页后再提交，勿在生产企业执行。
- 2026-12-09 03:04 使用需求目录 44 位 Key 重跑 OWASP Dependency-Check，NVD 官方仍返回 `Invalid API Key`；新鲜 CVE 审计保持外部 BLOCKED，本交付不能作为生产候选或发布依据。
