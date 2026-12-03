# HC-M1-B03 开发交接单

## 交付标识

- 需求名称：组织权限与企业管理基础闭环
- 需求版本：HC-M1-B03
- Git 分支：当前工作区
- Commit/hash：无；项目尚无初始提交，Codex 未经授权不创建 commit
- 交接时间：2026-11-27 10:10（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：部门树增删改查与循环/非空删除保护；岗位创建与查询；成员多部门、主部门、岗位、直属上级、工号、手机号和邮箱。
- 已实现：企业通讯录按姓名、账号、工号及获权后的手机号/邮箱搜索；普通成员默认不返回手机号和邮箱，且不能通过隐藏字段搜索结果推断资料。
- 已实现：6 个稳定权限代码、自定义角色、权限更新、租户/部门/本人数据范围、授权列表与撤权；部门范围自动包含子部门。
- 已实现：组织操作审计和只读审计查询，审计查询本身留痕。
- 已实现：`/admin/organization` 最小管理页，可加载部门、岗位和成员，新增顶级部门/岗位并搜索目录；所有业务数据由受控 API 获取，动态文本安全转义。
- 明确未实现：系统运营/运维后台、外部成员、业务空间、消息、群组、文件、审批考勤和 Agent；成员目录分页与完整角色管理 UI 留在后续管理端完善批次。
- 关键设计决定：角色决定动作权限，数据范围决定目标范围；租户管理员仅覆盖所属租户；跨租户对象返回不可见；客户端页面不作为授权边界。

## 接口清单

- 部门：`GET/POST /api/v1/organization/departments`，`PUT/DELETE /api/v1/organization/departments/{id}`。
- 岗位：`GET/POST /api/v1/organization/positions`。
- 成员：`GET /api/v1/organization/directory`，`PATCH /api/v1/organization/members/{id}`。
- 角色：`GET /api/v1/organization/permissions`，`GET/POST /api/v1/organization/roles`，`PUT /api/v1/organization/roles/{id}/permissions`。
- 授权：`GET/POST /api/v1/organization/role-assignments`，`DELETE /api/v1/organization/role-assignments/{id}`。
- 审计：`GET /api/v1/organization/audit-events`。

## 权限与数据

- 受影响角色和数据范围：企业管理员、部门管理员、普通成员和本人资料查看角色；范围为租户、部门子树或本人。
- 服务端授权点：所有写接口、角色/权限接口和审计接口均在服务端校验；目录读取按调用者逐条脱敏。
- 文件权限：本批不包含文件能力，未改变文件查看、预览、下载、编辑、转发、外发、删除、恢复和授权规则。
- 多租户隔离方式：所有组织查询与变更带当前 `tenant_id`；外部 UUID 不能绕过租户条件；反向测试覆盖跨租户部门、成员和角色。
- 审计事件：`DEPARTMENT_*`、`POSITION_CREATED`、`MEMBER_ORGANIZATION_UPDATED`、`ORGANIZATION_ROLE_*`、`ORGANIZATION_AUDIT_READ`。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 完整构建与回归 | `mvnw.cmd verify`（JDK 21、Docker 可用） | PASS：17 项，0 失败、0 错误、0 跳过 | `target/surefire-reports/TEST-*.xml` |
| 迁移集成测试 | 全新 Testcontainers PostgreSQL 17.7 执行 V1-V3 | PASS：3 个迁移成功 | `DatabaseMigrationTest` 报告 |
| 组织权限测试 | 企业管理员、部门管理员、普通成员、本人范围、跨租户、树完整性 | PASS：5 项 | `TEST-com.haochat.organization.OrganizationFlowTest.xml` |
| HTTP 与页面测试 | 未登录 401、管理员成功、普通成员 403、页面转发与 UTF-8 安全内容 | PASS：3 项 | `TEST-com.haochat.organization.OrganizationApiTest.xml` |
| 真实服务探针 | jar 使用 18081 临时端口启动 | PASS：健康 UP、页面 200、未登录 401、V1/V2/V3 为 true | `target/m1-b03-live.out.log`、`target/m1-b03-live.err.log` |
| 架构与历史回归 | 模块边界、身份、404/405 与请求 ID | PASS | `target/surefire-reports/` |

## 部署、迁移与回滚

- 配置变化：无新增环境变量。
- 数据迁移：应用启动自动执行 `V3__organization_rbac.sql`；已在现有本地 V2 数据库验证增量迁移成功。
- 向后兼容：V3 只新增用户可空字段和组织/RBAC 表；现有身份接口与令牌继续兼容。
- 回滚：代码可回退到上一交付；数据库升级前必须做备份。若 V3 已被业务写入，恢复升级前备份并进行维护窗口切换，不手工删除生产表。
- 预期影响：迁移包含新增表和索引；当前数据规模下本地执行成功，生产前仍需在数据副本演练耗时和备份恢复。

## 已知风险

- 仓库没有 Git 初始提交，验收仍只能绑定工作区状态；需用户授权后建立不可变基线。
- 管理页是内测最小入口，暂时需要粘贴访问令牌；正式管理端登录态和完整角色编辑体验后续完善。
- 成员目录当前单次最多 200 条，尚未实现分页与大租户性能基准。
- 未执行在线 CVE/许可证扫描、生产数据量迁移演练和备份恢复演练。
- 需要 WorkBuddy 重点验证：部门范围递归、敏感字段搜索防推断、授权撤销即时生效、跨租户不可见、组织审计查询留痕和页面动态内容转义。
