# HC-WINDOW-20261202-EP09D-EP10ABC-FIX01 验收条件

## 交付标识

- 修复目标：查询参数缺失或格式错误的统一 HTTP 400 语义
- 原需求：`HC-WINDOW-20261202-EP09D-EP10ABC`
- 原失败报告：`docs/reports/HC-WINDOW-20261202-EP09D-EP10ABC-ACCEPTANCE-2026-12-02.md`
- 原阻断缺陷：`DEF-03`
- 修复批次：`HC-WINDOW-20261202-EP09D-EP10ABC-FIX01`

## 范围

- 处理 Spring MVC 必填查询参数缺失和查询参数类型转换失败。
- 覆盖原报告列出的考勤结果、汇总、工作日历、纠正历史、打卡记录和排班查询接口。
- 保持合法请求、认证授权、租户隔离、考勤计算、原始打卡和纠正历史行为不变。
- 不新增考勤、审批或其他产品能力，不修改数据库结构，不处理原报告中的非阻断风险 `R-16`。

## 可验证验收条件

1. 缺少必填查询参数时返回 HTTP 400、错误码 `REQUEST_PARAMETER_INVALID`、总提示“查询参数错误”，并在 `violations` 中返回准确参数名和“必填查询参数缺失”。
2. 日期参数无法转换为 `YYYY-MM-DD` 时返回 HTTP 400，并在对应字段提示“参数格式错误，应为 YYYY-MM-DD 日期”。
3. UUID 参数无法转换时返回 HTTP 400，并在对应字段提示“参数格式错误，应为 UUID”。
4. 响应头和响应正文保留同一安全 request ID；响应不得回显非法输入、底层异常、堆栈、令牌或密码。
5. 原报告中的 9 个失败请求全部由 500 修正为结构化 400，合法考勤结果查询仍返回 200。
6. 上述预期客户端错误不再记录 `MissingServletRequestParameterException`、`MethodArgumentTypeMismatchException` 或 `Unhandled request failure` ERROR 堆栈。
7. Java 21 全量构建和测试通过，既有考勤、消息、文件、群聊、身份、组织、审批和迁移测试无回归。
8. 使用全新体验企业和三个独立账号完成真实浏览器主链路，至少覆盖排班/弹性班、打卡、考勤纠正与汇总、审批流和附件最小权限。

## WorkBuddy 重验要求

- 保留原 FAIL 报告，不得覆盖或修改；为本修复批次另建独立重验报告。
- 独立复现原报告列出的 9 个失败场景，并检查 HTTP 状态、错误码、字段名、提示、request ID 和应用日志。
- FIX01 得到 WorkBuddy PASS 且用户审核通过前，不得继续后续新功能。
