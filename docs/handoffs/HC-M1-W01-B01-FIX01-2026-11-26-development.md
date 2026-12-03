# HC-M1-W01-B01-FIX01 开发交接单

## 交付标识

- 需求名称：DEF-01 统一 HTTP 404/405 错误语义修复
- 需求版本：HC-M1-W01-B01-FIX01
- Git 分支：当前工作区
- Commit/hash：无；按项目规则未擅自创建 Git commit
- 交接时间：2026-11-26 13:38（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：为 `NoResourceFoundException` 增加 404 `RESOURCE_NOT_FOUND` 处理；为 `HttpRequestMethodNotSupportedException` 增加 405 `METHOD_NOT_ALLOWED` 处理；保留统一 `ApiError` 和请求 ID。
- 已实现：增加未知路径和错误 HTTP 方法的 MockMvc 回归测试，验证状态、错误码、中文提示和请求 ID。
- 明确未实现：未改变业务权限、租户、登录和令牌逻辑；未新增数据库迁移；未处理 WorkBuddy 建议的 Git 初始提交，因为项目规则禁止 Codex 擅自提交。
- 关键设计决定：预期的客户端错误由专门处理器返回，不进入通用 500 兜底和 ERROR 堆栈；未知异常仍由通用处理器记录并返回 500。
- 变更文件/模块：`GlobalExceptionHandler.java`、`RequestIdFilterTest.java`、本验收条件和交接单。

## 权限与数据

- 受影响角色和数据范围：所有调用者的 HTTP 错误语义；不读取或修改业务数据。
- 服务端授权点：无变化。
- 文件权限：不适用。
- 多租户隔离方式：无变化；完整身份测试继续覆盖跨租户停用拒绝和同名账号隔离。
- 审计事件：无新增业务审计事件；404/405 不再作为未处理服务端异常记录 ERROR 堆栈。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 定向回归 | `.\mvnw.cmd -Dtest=RequestIdFilterTest test` | PASS：4 项通过，0 失败 | `target/surefire-reports/TEST-com.haochat.shared.api.RequestIdFilterTest.xml` |
| 完整验证 | `.\mvnw.cmd verify` | PASS：9 项通过，0 失败、0 错误、0 跳过 | `target/surefire-reports/TEST-*.xml` |
| 真实 HTTP 404 | 启动 jar 后请求 `/definitely-not-found` | PASS：404、`RESOURCE_NOT_FOUND`、请求 ID 一致 | `target/fix01/result.json`、`target/fix01/app.out.log` |
| 真实 HTTP 405 | 启动 jar 后 GET `/api/v1/system/echo` | PASS：405、`METHOD_NOT_ALLOWED`、请求 ID 一致 | `target/fix01/result.json`、`target/fix01/app.out.log` |
| 日志检查 | 扫描本次真实探针应用日志 | PASS：无通用异常堆栈 | `target/fix01/result.json`、`target/fix01/app.out.log` |
| 数据库迁移 | 完整验证中的 Testcontainers PostgreSQL 17.7 | PASS：v1、v2 迁移成功 | `DatabaseMigrationTest` 测试报告 |

## 部署、迁移与回滚

- 配置变化：无。
- 数据迁移步骤：无数据库变更。
- 向后兼容：成功响应和原业务错误不变；仅把错误的 500 修正为标准 404/405。
- 回滚步骤：恢复 `GlobalExceptionHandler` 和对应测试的本次改动；无需回滚数据库。
- 预期停机或影响：重新部署应用进程时按现有发布方式重启；本地验证进程已停止。

## 已知风险

- 已知问题：仓库仍无 Git 基线，WorkBuddy 无法绑定不可变 commit；本次按规则未擅自提交。
- 未覆盖项及原因：未执行在线 CVE/许可证扫描，属于既有工程治理待办；不影响本缺陷的 HTTP 语义验证。
- 需要验收方重点验证：404、405、请求 ID、日志无通用异常堆栈；W02 身份和跨租户主线完整回归。
- 需要人工决策：是否由用户授权建立 Git 初始基线提交。

## 重验请求

请 WorkBuddy 基于本交付新建重验报告，不覆盖两份历史 FAIL 报告。若本修复全部通过，应明确关闭 `HC-M1-W01-B01` 的 DEF-01，并解除 `HC-M1-W02-B01` 因该既有缺陷产生的阻断。
