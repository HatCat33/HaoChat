# HC-NIGHT-20261129-FIX01 开发交接单

## 交付标识

- 需求名称：禁止将审批申请人加签为本轮处理人
- 需求版本：`HC-NIGHT-20261129-FIX01`
- 原失败报告：`docs/reports/HC-NIGHT-20261129-ACCEPTANCE-2026-11-30.md`
- 原缺陷：`DEF-03-01`
- 交接时间：2026-11-30（Asia/Shanghai）
- Git：仓库仍无首个提交，本次未擅自创建提交
- 最终 JAR SHA-256：`063D510E5FF13C5355AA8730D68519118E1D2CC1AF86C4834569B3271BD073AD`
- 开发者：Codex

## 实现范围

- `ApprovalService.countersign` 在锁定当前待办和审批实例后读取服务端 `applicant_user_id`；目标用户等于申请人时返回 HTTP 400。
- 回归测试断言拒绝后的审批待办数不变，且没有加签历史或 `APPROVAL_COUNTERSIGNED` 通知。
- Web 加签下拉同步排除 `instance.applicantUserId`，保留对当前操作者和本轮已有处理人的既有过滤。
- 三账号真实浏览器脚本新增“加签候选排除申请人”检查。
- 明确未实现：任何新审批能力、EP-09C 及后续范围、历史数据改写、数据库迁移或无关重构。

## 权限与数据

- 服务端仍以认证主体、租户条件、当前有效待办和同租户在职成员为授权基础；客户端过滤不作为授权依据。
- 申请人身份来自服务端已锁定审批实例，不接受客户端传入或推断。
- 拒绝发生在任何待办、加签历史、通知、附件授权、轨迹和审计写入之前。
- 不改变文件权限、多租户数据范围或既有审计结构。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据 |
|---|---|---|---|
| 审批定向回归 | `mvnw.cmd -B -Dtest=ApprovalFlowTest test` | PASS，9 项，0 失败、0 错误 | `target/surefire-reports/TEST-com.haochat.approval.ApprovalFlowTest.xml` |
| 实际 REST / DB 反向探针 | 当前处理人调用 `POST /api/v1/approvals/tasks/{taskId}/countersign`，目标为申请人；随后查询数据库 | PASS，HTTP 400；待办/加签历史/加签通知计数为 `1/0/0` | 独立数据库 `haochat_fix01` |
| 完整回归与打包 | `mvnw.cmd -B verify` | PASS，16 套件、73 项，0 失败、0 错误、0 跳过 | `target/surefire-reports/` |
| 全新审核环境复核 | `Start-HaoChatReview.ps1 -CreateDemoAccounts`，独立本地数据库 `haochat_fix01` | PASS，再次 73/73；V1-V19 全新迁移成功 | `target/user-review/haochat.out.log`、`target/surefire-reports/` |
| 三账号浏览器回归 | `node tools/review/Verify-HaoChatThreeAccountApprovalBrowser.mjs` | PASS，23 项；含加签候选排除申请人 | 命令输出 |
| 会话隔离回归 | `node tools/review/Verify-HaoChatSessionIsolationBrowser.mjs` | PASS，6 项 | 命令输出 |
| 前端脚本语法 | `node --check` 两个审核脚本 | PASS | 命令输出 |
| 静态安全检查 | 密钥式赋值扫描；聊天页 `innerHTML` 计数 | PASS，0 命中；`innerHTML=0` | 命令输出 |
| 健康与制品 | `http://127.0.0.1:18080/actuator/health`；SHA-256 | `UP`；`063D510E...73AD` | 本机审核环境、最终 JAR |

首次两次三账号脚本复跑使用了 00:40 创建的旧 demo 租户，因当日既有打卡记录在旧考勤步骤超时，未作为通过或失败证据。最终证据来自独立数据库 `haochat_fix01`、全新租户和最终 JAR，23 项全部通过。

## 部署、迁移与回滚

- 无生产部署、无配置或数据库迁移变化；Flyway 仍为 V19。
- 本机审核实例运行于 `http://127.0.0.1:18080/chat`，仅供 WorkBuddy 重验；使用独立本地测试数据库，不影响既有审核数据。
- 接口保持兼容，仅补齐原验收条件要求的拒绝分支。
- 回滚应用代码和静态资源即可；不得删除或覆盖历史审批、审计及验收报告。

## 已知风险与重验要求

- 仓库仍无首个 Git 提交，缺少提交级标准回滚点。
- 原报告 R-01 至 R-04 未因本次小修复而改变。
- WorkBuddy 必须保留原 FAIL 报告并新建 FIX01 重验报告，重点验证服务端 HTTP 400、拒绝后没有新增待办/加签历史/加签通知，以及 Web 候选过滤。
- FIX01 重验 PASS 后仍须等待用户审核；用户通过前不得开始后续 EP。
