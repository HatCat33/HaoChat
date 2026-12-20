# HC-NIGHT-20261212-ANDROID-GROUP-CHECK-IN-UX607-UX654 开发交接单

## 交付标识

- 需求名称：Android 群定位签到、补签与最小权限统计
- 需求版本：GRP-007 / UX607–UX654
- Git 分支：master
- Commit/hash：未提交工作区，基线 `e023a3eab0e9688b927306e24fddadf660681324`
- 交接时间：2026-12-12（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：V34 群签到/签到记录/补签申请；服务端创建、列表、定位签到、补签审批、关闭、CSV 导出；Android 群聊签到入口和创建/参与/审批页；OpenAPI、迁移与测试。
- 明确未实现：持续后台定位、轨迹、正式考勤联动、地图供应商 SDK、人脸识别、生产发布。
- 关键设计决定：普通成员只获得聚合、本人状态和用途，不返回签到中心坐标、其他成员定位或明细；管理员导出也不包含原始坐标。
- 变更文件/模块：`group`、V34、Android `GroupCheckInScreen`/API/状态模型、OpenAPI、结构和测试。

## 权限与数据

- 受影响角色和数据范围：群成员可读取和本人签到/补签；群主/管理员可创建、关闭、审批、查看明细和导出；全部限定当前租户和活动群。
- 服务端授权点：所有接口先校验活动群成员；管理动作使用 `requireManager`；位置、时间、用途确认、距离和补签状态均由服务端校验。
- 文件权限：仅新增受控 CSV 响应，不进入安全文件库，不授予转发、外发或长期分享权限。
- 多租户隔离方式：所有表、查询和外键包含 `tenant_id`；非成员统一返回资源不存在。
- 审计事件：`GROUP_CHECK_IN_CREATED`、`GROUP_CHECK_IN_SUBMITTED`、`GROUP_CHECK_IN_MAKEUP_REQUESTED`、`GROUP_CHECK_IN_MAKEUP_APPROVED`、`GROUP_CHECK_IN_MAKEUP_REJECTED`、`GROUP_CHECK_IN_CLOSED`、`GROUP_CHECK_IN_EXPORTED`。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android 聚焦测试 | GroupCheckIn/MessageCollaboration/API contract | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-group-check-in\android-focused2.log` |
| 服务端接口与迁移 | GroupApiTest 群签到方法 + V33→V34 | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-group-check-in\server-focused4.log` |
| 整晚服务端合并回归 | 群组、消息、组织、治理与 V33/V34/V35 迁移批次 | PASS，33 项，0 失败/错误/跳过 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\server-regression1.log` |
| Android 合并回归 | `:app:testDebugUnitTest :core-sync:test` | PASS，最终 app 229 项、core-sync 11 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\android-regression2.log` |
| Lint 与 Android 安全闸门 | `:app:lintDebug` + 六项质量闸门 | PASS；Lint 0 Error，闸门 6/6 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\android-lint-final1.log`；`F:\HaoChat-LocalData\test-results\night-20261212-final-gates2` |

## 部署、迁移与回滚

- 配置变化：无；Android 复用已有前台精确/粗略定位权限，不新增后台定位权限。
- 数据迁移步骤：服务启动时 Flyway 从 V33 连续执行 V34。
- 向后兼容：原群聊、群投票、消息、考勤和文件接口不变；新接口为增量路径。
- 回滚步骤：回退应用代码但保留 V34 数据；正式回滚依赖升级前备份，不直接删除签到事实。
- 预期停机或影响：迁移仅新建表、约束和索引，无历史数据回填。

## 已知风险

- Android 当前使用系统最后已知位置，设备无可用定位时不会伪造位置，需在人工验收中确认错误反馈体验。
- CSV 由管理员授权接口直接返回，后续若进入安全文件库需另做文件生命周期与权限闭环。
- 需要验收方重点验证：拒绝定位权限、范围外、签到结束、重复补签、群外访问和普通成员响应不含敏感定位。
- 需要人工决策：是否引入地图供应商和地址逆地理编码；本批未擅自引入。
