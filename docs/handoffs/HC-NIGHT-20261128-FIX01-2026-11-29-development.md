# HC-NIGHT-20261128-FIX01 开发交接单

## 交付标识

- 需求名称：人工体验账号新设备登录修复
- 需求版本：FIX01
- Git 分支 / Commit：当前仓库尚无基线提交；未创建提交
- 交接时间：2026-11-29（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- Web 登录页已补齐新设备挑战创建、验证码输入、按钮/Enter 验证和验证后登录闭环。
- 正式环境继续默认拒绝暴露验证码；只有 `HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED=true` 的本机审核环境返回一次性审核验证码。
- 审核启动脚本仅在创建本地体验账号时开启上述模式，启动子进程后恢复环境变量。
- 新增真实浏览器新设备登录验收；三账号聊天、文件、消息协作脚本均兼容新设备验证。
- 账号生命周期浏览器脚本拒绝对 `demo-*` 人工体验企业执行破坏性操作。
- 未接入真实短信/邮件渠道，未发布生产，未修改历史 WorkBuddy 报告。

## 权限与数据

- 新设备挑战仍绑定租户、用户和设备，验证码以哈希保存并受次数、时效和防重放规则约束。
- 本机审核验证码开关默认关闭，不能作为生产配置使用。
- 本次不变更文件查看、编辑、删除、下载、转发和外发权限，不产生数据库迁移。
- 浏览器验收已确认全新体验企业 `admin`、`member`、`member2` 均为 `ACTIVE`；破坏性生命周期验收必须使用独立 `e2e-*` 企业。

## 验证记录

| 检查项 | 结果 | 证据 |
|---|---|---|
| Java 完整回归 | PASS，56 项，0 失败/错误 | Maven `verify` 与 `target/surefire-reports/` |
| 登录定向回归 | PASS，13 项，0 失败/错误 | `IdentityFlowTest`、`DirectMessagingApiTest` |
| 新设备真实浏览器 | PASS | `tools/review/Verify-HaoChatNewDeviceLoginBrowser.mjs` |
| 三账号聊天与群治理 | PASS | `tools/review/Verify-HaoChatThreeAccountBrowser.mjs` |
| 三账号文件权限 | PASS | `tools/review/Verify-HaoChatThreeAccountFileBrowser.mjs` |
| 消息协作 | PASS | `tools/review/Verify-HaoChatMessageCollaborationBrowser.mjs` |
| 人工企业保护 | PASS，`demo-*` 被立即拒绝 | `tools/review/Verify-HaoChatDeviceLifecycleBrowser.mjs` |
| 服务健康与日志 | PASS，健康状态 `UP`，错误日志为空，未命中密码/令牌/验证码 | `target/user-review/` |

## 部署、迁移与回滚

- 配置新增：`HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED`，默认 `false`；只允许本机审核环境显式开启。
- 数据迁移：无。
- 向后兼容：登录接口保持兼容，新字段为可选审核信息。
- 回滚：停止审核服务，回退本交付代码和脚本后重新打包启动；生产环境不得通过关闭新设备保护规避问题。

## 已知风险与重验重点

- 真实短信/邮件投递供应商仍未接入；正式环境新设备验证会给出“联系管理员”的明确提示，但不能完成远程验证码投递。
- WorkBuddy 应重点重验：新浏览器 admin 登录、正式默认不暴露验证码、三账号状态不被验收污染、聊天/群聊基础流程。
- 本交付等待 WorkBuddy 生成新的独立重验报告；Codex 不修改历史 `PASS` 报告。
