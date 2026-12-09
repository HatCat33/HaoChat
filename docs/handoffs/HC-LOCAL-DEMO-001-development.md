# HC-LOCAL-DEMO-001 开发交接单

## 交付标识

- 需求名称：Android 真机本地体验企业、账号与权限测试闭环
- 需求版本：1.0
- Git 分支：`master`
- Commit/hash：本次 Git 提交（开发基线 `0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`）
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：可重复执行的 `demo-1` 初始化脚本，通过现有 Bootstrap、登录和企业管理员创建用户 API 创建/复用 `admin-x` 与 `person-x`。
- 已实现：临时密码生成、12 位最低策略保护、两个角色登录验证和本地忽略账号文件。
- 已实现：Android 真机 USB 反向端口联调、最新 Debug APK 安装验证和人工权限测试指南。
- 明确未实现：弱密码 `123`、生产账号/生产部署、生产签名、自动删除演示租户、访问手机其他应用或数据。
- 关键设计决定：演示数据不进入 Flyway 或源码；不直接写数据库；Release API 地址保持 `invalid.local`；账号密码只保存在 `target/user-review/`。
- 变更文件/模块：`tools/review/Initialize-HaoChatDemoTenant.ps1`、`docs/ANDROID_DEMO_TEST_GUIDE.md`、对应验收单与交接单。

## 权限与数据

- 受影响角色和数据范围：仅本地 `demo-1`；`admin-x=TENANT_ADMIN`，`person-x=MEMBER`。
- 服务端授权点：沿用 `/api/v1/identity/bootstrap`、`/login`、`/users` 和 `/lifecycle/users`，成员创建仍要求企业管理员 Bearer Token。
- 文件权限：未修改；指南强调查看、预览、下载、编辑、转发、外发、删除、恢复和授权独立校验。
- 多租户隔离方式：所有用户创建和查询由当前管理员 Token 的 `tenantId` 绑定，不接受脚本侧任意租户 UUID。
- 审计事件：沿用 `TENANT_BOOTSTRAPPED`、`LOGIN_SUCCEEDED`、`USER_CREATED` 等既有服务端审计。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 服务端全量 | `mvnw.cmd verify` | 118 项，0 失败/错误；BUILD SUCCESS | `target/surefire-reports/`（忽略） |
| 脚本与账号 | 初始化脚本首次创建、再次复用、角色与登录 API 校验 | `PASS_DEMO_TENANT_READY`；管理员/成员登录通过 | `target/user-review/demo-1-accounts.json`（忽略） |
| 权限反向 | `person-x` 调用 `/api/v1/identity/lifecycle/users` | HTTP 403，PASS | 本地接口探针 |
| Android 自动化 | `gradlew test assembleDebug`；质量总入口 | 185 项 0 失败/错误；6/6 闸门 PASS | `target/android-quality-gates/hc-local-demo-001-final2/`（忽略） |
| 真机安装 | 设备 `81953018`，USB reverse、`install -r`、启动、日志检查 | 安装成功；MainActivity 前台；0 FATAL/ANR | `target/android-device/hc-local-demo-001/`（忽略） |
| 产物身份 | Debug APK SHA-256 | `B1E12BC4C90DA968267EE3BECBE448E5CEBAB270B533B389C4745E341D7F7BD0` | 本地 APK（忽略） |
| Git 安全 | 密钥/密码扫描、忽略项、`git diff --check` | 提交前最终执行 | 本交接最终记录 |

## 部署、迁移与回滚

- 配置变化：仅 Debug 构建时通过 Gradle 属性设置本地地址；Release 配置未改。
- 数据迁移步骤：无 Flyway 迁移。首次脚本执行通过 API 创建本地演示数据。
- 向后兼容：不改变任何现有 API、数据库结构或产品行为。
- 回滚步骤：移除 ADB reverse、卸载/覆盖 Debug APK，并回退新增脚本和文档；不自动删除数据库数据。
- 预期停机或影响：无生产影响；仅本机审核后端和 `demo-1`。

## 已知风险

- 已知问题：最新 WorkBuddy PASS 仅关闭 UX163–UX168 资料完整性闸门；UX91–UX162 产品实现仍需逐批独立验收。
- 未覆盖项及原因：本地双账号无法同时在同一手机保持两个独立应用会话，可交替登录或配合 Web 浏览器验证实时互动。
- 需要验收方重点验证：管理员/普通成员入口差异、群治理、文件细粒度权限、审批与考勤的服务端拒绝路径。
- 需要人工决策：若确需固定易记密码，应选择至少 12 位的测试专用密码，不能降低全局密码策略。
