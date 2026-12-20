# HC-NIGHT-20261212-ANDROID-GROUP-COLLECTION-UX655-UX702 开发交接单

## 交付标识

- 需求名称：Android 群资料收集、本人材料隔离与完成统计
- 需求版本：DOC-004 / UX655–UX702
- Git 分支：master
- Commit/hash：未提交工作区，基线 `e023a3eab0e9688b927306e24fddadf660681324`
- 交接时间：2026-12-12（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：V35 任务/字段/提交；服务端创建、列表、本人提交或更新、关闭、CSV 导出；Android 群聊入口与发布/填写/统计页；OpenAPI、迁移和测试。
- 明确未实现：文件附件、公开或匿名表单、跨群数据汇总、第三方表单集成、生产发布。
- 关键设计决定：普通成员仅获得本人提交；群主/管理员只获得当前群范围提交；字段和截止规则由服务端强制执行。
- 变更文件/模块：`group`、V35、Android `GroupCollectionScreen`/API/状态模型、OpenAPI、结构和测试。

## 权限与数据

- 受影响角色和数据范围：群成员可读取任务及维护本人提交；群主/管理员可创建、关闭、查看明细和导出；全部限定当前租户和活动群。
- 服务端授权点：所有接口先校验活动群成员；管理动作使用 `requireManager`；任务状态、截止时间、字段和必填项由服务端校验。
- 文件权限：本批仅结构化字段和受控 CSV，不新增安全文件授权，也不授予外发或长期分享权限。
- 多租户隔离方式：所有任务、字段、提交查询与外键均带 `tenant_id`；非成员统一返回资源不存在。
- 审计事件：`GROUP_COLLECTION_CREATED`、`GROUP_COLLECTION_SUBMITTED`、`GROUP_COLLECTION_CLOSED`、`GROUP_COLLECTION_EXPORTED`。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android 编译与 app 测试 | `:app:testDebugUnitTest` | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-group-collection\android-app-batch1.log` |
| 服务端接口与迁移 | GroupApiTest 资料收集方法 + V34→V35 | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-group-collection\server-focused1.log` |
| 整晚服务端合并回归 | 群组、消息、组织、治理与 V33/V34/V35 迁移批次 | PASS，33 项，0 失败/错误/跳过 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\server-regression1.log` |
| Android 合并回归 | `:app:testDebugUnitTest :core-sync:test` | PASS，最终 app 229 项、core-sync 11 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\android-regression2.log` |
| Lint 与 Android 安全闸门 | `:app:lintDebug` + 六项质量闸门 | PASS；Lint 0 Error，闸门 6/6 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\android-lint-final1.log`；`F:\HaoChat-LocalData\test-results\night-20261212-final-gates2` |

## 部署、迁移与回滚

- 配置变化：无。
- 数据迁移步骤：服务启动时 Flyway 从 V34 连续执行 V35。
- 向后兼容：原群聊、投票、签到、消息、文件和考勤接口不变；新接口为增量路径。
- 回滚步骤：回退应用代码但保留 V35 数据；正式回滚依赖升级前备份，不直接删除提交事实。
- 预期停机或影响：迁移仅新建表、约束和索引，无历史数据回填。

## 已知风险

- 当前仅支持结构化文本/数字字段；附件材料需要复用安全文件授权端口另做闭环，不应直接向普通成员暴露文件元数据。
- Android 管理员页面展示完成统计，CSV 仍通过受保护接口提供，未在移动端实现本地保存流程。
- 需要验收方重点验证：群外访问、普通成员响应隔离、截止后提交、未知/必填字段、重复更新和普通成员导出。
