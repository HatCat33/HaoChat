# HC-WINDOW-20261202-EP09D-EP10ABC-FIX01 开发交接单

## 交付标识

- 需求名称：考勤查询参数错误语义修复
- 需求版本：`HC-WINDOW-20261202-EP09D-EP10ABC-FIX01`
- 原失败报告：`docs/reports/HC-WINDOW-20261202-EP09D-EP10ABC-ACCEPTANCE-2026-12-02.md`
- 原阻断缺陷：`DEF-03`
- 交接时间：2026-12-02 18:54（Asia/Shanghai）
- Git：仓库仍无首个提交，本次未擅自创建提交
- 最终 JAR SHA-256：`D045597A098B3CDB4B2D616A614E722786AA8F58170F0146E59131416BF7D151`
- 开发者：Codex

## 实现范围

- `GlobalExceptionHandler` 新增 `MissingServletRequestParameterException` 和 `MethodArgumentTypeMismatchException` 的显式处理，统一映射为 HTTP 400。
- 缺失参数返回准确参数名和“必填查询参数缺失”；日期与 UUID 转换失败分别返回安全、稳定的格式提示。
- 错误响应使用 `REQUEST_PARAMETER_INVALID`，继续回传 request ID，不回显用户输入或底层异常。
- `RequestIdFilterTest` 新增缺少必填参数、非法日期、非法 UUID 三项自动化回归。
- 明确未实现：任何新业务能力、数据库迁移、无关重构、生产发布，以及非阻断风险 `R-16` 的可复现 JAR 构建治理。

## 权限与数据

- 本修复发生在控制器参数绑定阶段，不改变身份认证、角色授权、租户范围或考勤数据查询条件。
- 不读写业务数据，不修改原始打卡、纠正历史、排班、审批或文件授权记录。
- 不改变文件查看、预览、下载、上传、编辑、转发、外发、分享、删除、恢复或管理权限。
- 预期客户端参数错误不再进入通用异常 ERROR 日志；request ID 仍可用于审计关联。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 定向参数回归 | `RequestIdFilterTest` | PASS，7 项；含新增 3 项错误语义回归 | `target/surefire-reports/TEST-com.haochat.shared.api.RequestIdFilterTest.xml` |
| Java 21 全量回归 | `mvnw.cmd -B verify` | PASS，86 项，0 失败、0 错误、0 跳过，BUILD SUCCESS | `target/verify-ep10abc-fix01-20261202.log` |
| 原失败场景真实 HTTP 重放 | 对最终 JAR 重放原报告 9 个失败请求和 1 个合法基线 | PASS，9 项均为结构化 400；合法基线 200 | `target/user-review/ep10abc-fix01-http-probes.json` |
| 三账号真实浏览器回归 | 全新企业和 admin/member/member2 运行完整审核脚本 | PASS，36 项 | `target/user-review/ep10abc-fix01-browser.log` |
| 应用日志错误扫描 | 扫描最终审核实例 stdout/stderr | PASS，目标异常和通用未处理堆栈 0 命中 | `target/user-review/haochat.out.log`、`target/user-review/haochat.err.log` |
| 日志敏感信息扫描 | 扫描密码、Bearer、accessToken、refreshToken 模式 | PASS，0 命中 | 同上最终审核日志 |
| 健康与制品 | `/actuator/health`、SHA-256 | `UP`；`D045597A...7D151` | 本机最终审核实例及 JAR |

第一次浏览器重放复用了已有体验企业，成员已存在生效排班组，因此在重复创建排班组时超时。该次未作为通过证据，也未删除旧数据；随后创建全新企业和三个新账号，使用同一最终 JAR 完整重放 36 项并通过。

## 部署、迁移与回滚

- 无配置变化、无数据库迁移、无生产部署；Flyway 仍为 V23。
- 接口成功响应和业务契约保持兼容，仅把原先错误的 500 更正为可识别的 400 参数错误。
- 如必须回滚，只需回退 `GlobalExceptionHandler` 和对应测试；不需要数据回滚。
- 本机审核服务运行于 `http://127.0.0.1:18080/chat`，仅供 WorkBuddy 独立重验。

## 已知风险与重验要求

- 仓库仍无首个 Git 提交，无法提供提交级 diff、版本标签和标准 Git 回滚点。
- 原报告的 JAR 构建不可复现风险 `R-16` 未纳入本次阻断缺陷修复，需在后续工程治理批次处理。
- WorkBuddy 必须保留原 FAIL 报告并另建 FIX01 重验报告，独立验证 9 个失败路径、1 个合法基线、错误日志降噪及敏感信息不泄漏。
- 本交接只表明开发修复和自测完成，不代表 WorkBuddy 已 PASS；重验 PASS 后仍需等待用户审核。
