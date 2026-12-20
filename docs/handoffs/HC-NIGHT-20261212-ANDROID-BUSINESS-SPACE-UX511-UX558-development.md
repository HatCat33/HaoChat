# HC-NIGHT-20261212 Android 企业业务空间开发交接（UX511–UX558）

## 交付标识

- 需求名称：Android 企业业务空间
- 需求版本：UX511–UX558 / ORG-004
- Git 分支：`master`
- Commit/hash：基线 `e023a3eab0e9688b927306e24fddadf660681324`，本批未提交
- 交接时间：2026-12-12（Asia/Shanghai）
- 开发者：Codex

## 交付范围

- 企业管理员在 Web 管理端创建、配置、停用或恢复业务空间，并配置企业全员、指定部门、仅成员三种可见范围。
- 业务空间支持下级区域、独立空间管理员、开放加入、审批加入和仅邀请三种规则。
- Android 工作台提供业务空间入口，成员可发现授权范围内空间、直接加入、申请/取消申请、退出空间；空间管理员可批准或拒绝申请。
- 服务端提供邀请成员、状态留痕、重复请求幂等、租户隔离、部门范围校验和审计。
- 空间角色不映射为部门岗位、企业管理员或通用 RBAC 角色。

## 实现范围

- 完成服务端、Android 和 Web 管理配置闭环；详细范围以“交付范围”和“关键实现”为准。

## 权限与数据边界

- 创建、全量配置和停用空间仅企业管理员可执行；区域、邀请和申请审批允许企业管理员或该空间管理员执行。
- 列表读取由服务端按租户、可见范围、部门成员关系和空间成员资格裁剪。
- 成员资格使用 `ACTIVE/LEFT/REMOVED` 状态保留事实；加入申请使用 `PENDING/APPROVED/REJECTED/CANCELLED` 保留处理人和处理时间。
- 停用空间拒绝新加入和邀请；最后一名空间管理员不能退出。
- 重复审批申请通过数据库部分唯一索引与 `ON CONFLICT ... DO NOTHING` 幂等处理，不在失败事务中吞异常。

## 关键实现

- 数据库：`V32__business_spaces.sql`，包含空间、区域、成员资格和加入申请四组表。
- 服务端：`OrganizationController`、`OrganizationService`、`JdbcOrganizationService`。
- Android：`BusinessSpaceScreen.kt`、`MainViewModel.kt`、`HaoChatApi.kt` 和业务空间模型。
- Web：`/admin/organization` 的空间创建、管理员选择、区域新增和启停管理。
- 契约：`src/main/resources/static/openapi/haochat-v1.yaml`。

## 迁移与回滚

- V32 连续追加，未修改 V1–V31。
- V31→V32 不生成合成业务数据，既有租户默认没有空间。
- 代码回退不得删除空间、成员和申请事实；正式数据回滚依赖升级前备份，禁止篡改 Flyway 历史。
- 业务层优先通过停用空间进行可逆回滚。

## 验证证据

- 当前批日志：`F:\HaoChat-LocalData\logs\codex-20261212-business-space`。
- Android 聚焦：`android-focused-rerun.log`、`android-focused-lifecycle.log`。
- 服务端接口：`server-api-rerun3.log` 及后续生命周期聚焦日志。
- 验收前集中验证应覆盖 Android app、core-sync、Lint、Android 六项质量闸门、服务端接口、空库/V31→V32 迁移及 `git diff --check`。

## 验证记录

- 聚焦与批量结果保存在上述 F 盘日志目录；整晚合并回归以 `codex-20261212-night-final` 最终证据为准。

## 禁止事项

- 本批不生成 APK、不安装、不提交、不推送、不发布生产。
- 不修改历史 WorkBuddy 报告、用户审核记录、原始需求或既有迁移。

## 验收重点

- 分别以普通成员、空间管理员、企业管理员和跨租户账号检查列表可见范围与操作按钮。
- 检查三种加入规则、重复申请、取消、批准、拒绝、邀请、退出和停用空间。
- 检查指定部门空间只有该部门成员与已加入成员可见，且空间角色不会改变组织权限。
- Android 为主要成员操作端；Web 只承担企业管理员配置，不作为主要聊天客户端。

## 风险

- 需要重点复核部门可见范围、最后一名空间管理员退出保护和停用空间后的写入拒绝。
