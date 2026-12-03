# HC-M1-W01-B01-FIX01 验收条件

## 基本信息

- 需求名称：DEF-01 统一 HTTP 404/405 错误语义修复
- 需求版本：HC-M1-W01-B01-FIX01
- 原失败需求：`HC-M1-W01-B01`；同时解除 `HC-M1-W02-B01` 的既有缺陷阻断
- 原失败报告：`docs/reports/HC-M1-W01-B01-ACCEPTANCE-2026-11-26.md`、`docs/reports/HC-M1-W02-B01-ACCEPTANCE-2026-11-26.md`
- 计划验收日期：2026-11-27

## 范围

- 本次包含：未知路径 404、已存在路径的不支持方法 405、稳定错误码、请求 ID 回传、异常日志降噪和自动化回归测试。
- 本次不包含：新业务接口、身份业务调整、数据库迁移、Git 初始提交、组织/消息/文件功能。
- 依赖与前置条件：JDK 21、现有 Spring Boot 服务、PostgreSQL 和 Redis 健康。

## 可验证的验收条件

| 编号 | 前置条件 | 操作 | 预期结果 | 优先级 |
|---|---|---|---|---|
| AC-01 | JDK 21 与 Docker 可用 | 执行 `.\mvnw.cmd verify` | 9 项测试全部通过，0 失败、0 错误、0 跳过 | 阻断 |
| AC-02 | 应用已健康启动 | `GET /definitely-not-found` 并设置 `X-Request-Id` | HTTP 404；`code=RESOURCE_NOT_FOUND`；正文和响应头回传同一请求 ID | 阻断 |
| AC-03 | 应用已健康启动 | `GET /api/v1/system/echo` 并设置 `X-Request-Id` | HTTP 405；`code=METHOD_NOT_ALLOWED`；正文和响应头回传同一请求 ID | 阻断 |
| AC-04 | 完成 AC-02、AC-03 | 检查应用日志 | 不出现 `Unhandled request failure`、`NoResourceFoundException` 或 `HttpRequestMethodNotSupportedException` 的 ERROR 堆栈 | 重要 |
| AC-05 | 应用已健康启动 | 重验空消息和非法请求 ID | 原 400 参数校验、稳定错误码与安全请求 ID 行为不回归 | 重要 |
| AC-06 | 完成全部测试 | 重验 W02 身份主线 | 登录、令牌轮换、停用失效、角色拒绝和跨租户隔离保持通过 | 阻断 |

## 反向与异常测试

- 无权限用户：本修复不新增授权点；原身份权限回归测试必须通过。
- 跨租户/跨组织：本修复不访问租户数据；原跨租户反向测试必须通过。
- 非法输入与超限：原参数校验 400 和请求 ID 清洗测试必须通过。
- 数据迁移与回滚：无数据库变更；代码回滚为恢复异常处理器与测试改动。

## 批准

- 状态：已批准，依据 WorkBuddy DEF-01 失败证据进入修复
