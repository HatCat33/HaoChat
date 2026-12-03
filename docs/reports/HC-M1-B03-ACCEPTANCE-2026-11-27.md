# HC-M1-B03 独立验收报告

## 结论摘要

- 最终结论：**PASS**
- 需求名称与版本：组织权限与企业管理基础闭环 / HC-M1-B03
- 被验收 Commit/hash：**无**。仓库仍无初始提交（`git log` 报 `does not have any commits yet`，`git rev-parse HEAD` 失败）；本次以工作区状态与文件指纹绑定，见 DEF-02。
- 验收时间：2026-11-27 10:22–10:31（Asia/Shanghai）
- 验收者：WorkBuddy（按 `.codebuddy/agents/haochat-acceptance-reviewer.md` 与 `CODEBUDDY.md` 独立验收）
- 环境：Windows / Git Bash；JDK 21.0.13.1（项目内 `.tools/jdk21-extracted/jdk-21.0.13.1+2`，系统 Java 为 17.0.10）；Maven Wrapper 3.9.11；Spring Boot 4.2.0；Docker 26.1.4；PostgreSQL 17.7-alpine；Redis 8.4.0-alpine；验收专用端口 18082；8080 被未知进程 PID 8072 占用，未触碰。

判定说明：AC-01～AC-06 六条阻断级条件全部取得可复现证据；AC-07～AC-09 三条重要条件全部通过。未发现本次引入的功能、权限、租户隔离、数据完整性或迁移问题。需求工作簿缺失、无 Git 基线、未做 CVE/许可证扫描与生产回滚演练为既有/未覆盖风险，均不属于本批阻断条件，按结论规则判为 PASS，并在“缺陷与阻塞项”“发布建议”中明确列出，不降级、不隐瞒。

## 资料与范围

- 需求文件：`HaoChat企业级需求规格说明书_最新版.xlsx` 仍未在项目中发现（R-01，既有）。本次业务规则以用户指令、`docs/acceptance/HC-M1-B03.md`（已批准，2026-11-27）和开发交接单为准，未自行补写业务规则。
- 验收条件：`docs/acceptance/HC-M1-B03.md`（9 条 AC + 反向与异常测试 + 非功能指标）。
- 开发交接单：`docs/handoffs/HC-M1-B03-2026-11-27-development.md`（2026-11-27 10:10，最新且此前无对应报告）。
- 架构决策：`docs/architecture/ADR-0001-JAVA_BACKEND.md`（Java 21 LTS、Maven Wrapper、模块化单体、Spring Security、Flyway、Testcontainers）。
- 前置批次：`HC-M1-W01-B01-FIX01` 重验报告 PASS；`HC-M1-W02-B01` 身份与租户报告 PASS；验收条件中记录用户已审核通过，未重复验收历史交付。
- 本次覆盖：部门树、岗位、成员组织资料、多部门/主部门/上级/工号/手机号/邮箱；企业目录搜索与敏感字段脱敏；6 个权限代码、自定义角色、租户/部门/本人范围、授权与撤权；组织审计与审计查询留痕；最小管理页；V1-V3 全新迁移与 V2→V3 增量迁移；真实 HTTP 服务端反向测试；页面动态内容转义。
- 本次未覆盖及原因：需求工作簿逐条交叉核对（文件未提供）；在线 CVE/许可证扫描（仓库无扫描入口，角色边界禁止安装新工具）；生产数据量迁移耗时与备份恢复/回滚演练（无脚本与生产数据副本，禁止访问生产）；成员目录 200 条上限之外的大租户性能基准（代码明示后续批次）；移动端、消息、群组、文件、审批考勤、系统/运维后台与 Agent（本批明确不包含）。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| AC-01 全量构建与测试 | `JAVA_HOME=<项目内 JDK21> ./mvnw.cmd verify` | V1-V3 迁移成功；17 项测试全通过、0 跳过 | EXIT=0；`Tests run: 17, Failures: 0, Errors: 0, Skipped: 0`；BUILD SUCCESS；六个测试类 1/3/1/3/5/4 项 | PASS | `/tmp/b03-acceptance-verify.log`；`target/surefire-reports/*.txt` |
| AC-01 全新库迁移 | 上一步 `DatabaseMigrationTest`（Testcontainers PostgreSQL 17.7） | V1、V2、V3 成功 | 日志三次 `Migrating schema "public" to version "1/2/3 ..."`，`Successfully applied 3 migrations ... now at version v3` | PASS | `/tmp/b03-acceptance-verify.log` |
| AC-01 V2→V3 增量迁移（独立复验） | 新建 `accreviewb03`，psql 手工执行 V1、V2 SQL；应用以 `--spring.flyway.baseline-on-migrate=true --spring.flyway.baseline-version=2` 启动 | V3 可在既有 V2 库增量执行 | `flyway_schema_history` 出现 baseline v2 与 `3 organization rbac success=t`；应用日志 `Successfully applied 1 migration ... now at version v3`；健康 `UP` | PASS | Docker 库 `accreviewb03` 查询；`/tmp/b03-app.log` |
| AC-02 管理员组织写入 | 登录租户甲管理员，建研发中心/平台部/财务中心/工程师岗位；PATCH 目标成员多部门+主部门+岗位+上级+工号/手机/邮箱 | 数据落本租户，字段完整 | 三个部门与岗位均 201；成员 PATCH 200，响应含 `employeeNo=P-002`、手机号、邮箱、`primaryDepartmentId=平台部`、`managerUserId=管理员` | PASS | `/tmp/b03-full.out` CONTEXT 与 INFO 行 |
| AC-03 角色授权即时生效 | 建“范围管理员”角色（部门/成员管理权限）；授权前部门管理员在建子部门；授权 `DEPARTMENT=研发中心`；授权后重复 | 403 → 201；重复授权 409 | 403 → 201 → 409；授权后子树建“基础架构组”成功 | PASS | `/tmp/b03-full.out` AC-03/04 段 |
| AC-03 撤权即时失效 | `DELETE /role-assignments/{id}` 后再在平台部下建部门 | 撤权后立即 403 | DELETE 204；随后 POST 403 `ACCESS_DENIED` | PASS | `/tmp/b03-full.out` AC-03 revoke 段 |
| AC-03 审计留痕 | 连续两次 `GET /audit-events?limit=50` | 授权/建部门/建角色有事件；第二次可见第一次的审计读取事件 | 事件类型含 `ORGANIZATION_ROLE_ASSIGNED`、`DEPARTMENT_CREATED`、`ORGANIZATION_ROLE_CREATED`、`ORGANIZATION_AUDIT_READ`；自记录 1 条 | PASS | `/tmp/b03-full.out` AC-09 段 |
| AC-04 部门范围递归与越权 | 授权范围=研发中心；在平台部（子树）与财务中心/根部分别建部门、维护财务成员 | 子树成功；其他部门与根部门 403 | 子树 201；财务中心 403；顶级部门 403；修改财务成员 403 | PASS | `/tmp/b03-full.out` AC-03/04 段 |
| AC-05 目录搜索与脱敏 | 普通成员搜索姓名、工号、手机号、邮箱 | 姓名/工号可命中；手机号/邮箱不返回且不能推断 | 姓名、工号均返回目标但 `phone/email` 字段缺失；手机号与邮箱搜索均返回 `[]` | PASS | `/tmp/b03-full.out` AC-05 段 |
| AC-05 SELF/部门敏感范围 | 建 SELF 与 DEPARTMENT 敏感读取角色并授权；查看本人及子树成员 | 本人可见敏感字段；部门范围可按子树读取；无范围者不可 | SELF 用户看本人手机号 `13600136000`；部门范围用户按 `departmentId=平台部` 搜索手机号命中并可见；普通用户始终不可见 | PASS | `/tmp/b03-full.out`；SELF 定向复验输出 |
| AC-06 跨租户反向 | 租户乙管理员用甲的部门 UUID 查目录、删部门、改成员、授角色 | 404/空结果，不泄露存在性 | 四项均 404 `RESOURCE_NOT_FOUND`；租户乙角色列表 `[]`、审计 `0` 条 | PASS | `/tmp/b03-full.out` AC-06 段 |
| AC-07 树完整性/重复 | 删有子部门的部门；把父部门移到子部门/自身；重名部门/角色/工号/岗位；重复授权；非法权限代码与范围类型 | 409/400 | 409、400、400、409×4、400、400，全部符合 | PASS | `/tmp/b03-full.out` AC-07 段 |
| AC-08 真实服务与页面 | 健康页、`/admin/organization`、未登录接口；抽取页面 `escapeHtml` 用 Node 执行 `<img src=x onerror=alert(1)>"'&` | UP / 200 / 401 / 转义后无原始标签 | health `{"status":"UP"}`；页面 200 且含标题与 `escapeHtml`；未登录 401；Node 输出 `&lt;img ... &gt;&quot;&#39;&amp;`，`raw tag present: false`；8 处动态插值全部经 `escapeHtml` | PASS | `/tmp/b03-app.log`；`/tmp/b03-full.out` AC-08；`/tmp/b03-page.html` |
| AC-09 审计租户隔离 | 甲管理员两次查询审计；乙管理员查询；普通成员查询 | 仅本租户；审计查询留痕；无权限 403 | 甲仅见甲租户事件且含自记录；乙 0 条；普通成员 403 | PASS | `/tmp/b03-full.out` AC-09 段 |
| 权限代码清单 | `GET /permissions`（管理员/普通成员） | 6 个稳定代码；普通成员 403 | 200，6 个代码；普通成员 403；角色列表普通成员 403 | PASS | 定向复验输出 |
| 工作区只读核验 | 验收前后 `git status --porcelain` 与关键文件 SHA-256 对照 | 产品代码/测试/需求/架构/交接单未被验收方改动 | 前后均为 15 个未跟踪条目；关键文件指纹（见下）未变 | PASS | 本报告“环境绑定”段 |

环境绑定（SHA-256，验收开始时记录，验收过程只读）：

- `docs/handoffs/HC-M1-B03-2026-11-27-development.md` = `1130dbfa42127645c6cb6812a34d366d2dfe46d49f1d730807356cecd52b1278`
- `docs/acceptance/HC-M1-B03.md` = `2e91c31b554edc327f91c7180b988f798a48c4e20c24e221165183ae78e0f5ad`
- `src/main/java/com/haochat/organization/OrganizationService.java` = `2897cabbcf0317adad657fab0101455e5855dbc80949eaf246303b2efba2fea4`
- `src/main/java/com/haochat/organization/OrganizationAuthorizer.java` = `39a20dfa561557f003ea148abf6ca3c26d320e2d42474c6f632f3107eeb57008`
- `src/main/resources/db/migration/V3__organization_rbac.sql` = `ac4c61489505e17ba650187cae080365a7fe44ae394ee5fa85b5c4684e9cf7e1`

## 企业级专项

- 权限反向测试：普通成员建部门/岗位/角色、改成员、读角色与权限清单、读审计均返回 403；部门管理员未授权前建子部门 403，授权后跨部门与顶级部门 403，修改财务成员 403，撤权后立即 403；跨租户管理员用外部 UUID 操作均 404。
- 多租户隔离：租户甲 `96c48158-42a3-4836-bcda-73029d6a0ad0`、租户乙 `7f3431c3-15d5-41b8-9761-6e88fcdedaa6`；乙的部门/角色/用户 UUID 在甲的查询中不可见；乙的审计 0 条；DB 中部门仅落在各自 `tenant_id` 下。组织写接口与授权查询均带 `tenant_id`，跨租户对象走 `404`。
- 文件查看/预览/下载/编辑/转发/外发/删除/恢复权限：本批明确不包含文件能力，未改变相关规则，不适用。
- 消息幂等、重复、乱序、断网和离线补偿：本批不包含消息/事件能力，不适用。组织操作重复性以 409 约束验证（部门、岗位、角色、工号、授权）。
- 数据迁移与回滚：全新 Testcontainers PostgreSQL 17.7 下 V1→V2→V3 成功；独立 V2 库上 V3 增量成功。回滚方案仅文书描述（停止新版本 + 恢复升级前备份 + 维护窗口切换），**未做备份恢复演练**，列为 R-05；未对 Flyway 历史做手工反向修改。
- 日志、敏感数据与密钥：应用日志 `grep -iE "authorization|bearer|password|accessToken|refreshToken"` 无命中，无 ERROR/Exception；目录响应按权限去除 `phone/email`；管理页不内嵌业务数据；测试令牌仅存在于临时进程参数，未写入项目文件。
- 依赖安全与许可证：版本为 Spring Boot 4.2.0、Java 21.0.13.1、PostgreSQL 17.7、Redis 8.4.0、Maven 3.9.11；仓库无 CVE/许可证扫描入口，未做在线比对（R-04）。
- Agent 工具授权、人工审批、失败兜底和审计（如适用）：本批不包含 Agent，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| DEF-02（既有） | 一般 | 仓库无 Git 初始提交，无法绑定不可变 commit | `git log --oneline -5` → `does not have any commits yet` | 验收只能绑定工作区文件指纹，历史可追溯性不足 | 本报告环境绑定段 | 经用户授权后建立基线提交，后续验收绑定 commit |
| R-01（既有） | 资料限制 | 需求规格工作簿未提供 | 项目内查找 `HaoChat企业级需求规格说明书_最新版.xlsx` 未找到 | 无法与工作簿逐条交叉核对；本次按已批准验收条件执行 | 本次查找记录 | 后续验收提供可读路径 |
| R-03（本次验证的功能限制，非阻断） | 一般 | 部门/本人范围的敏感搜索需显式带 `departmentId`；SELF 用户不能用本人手机号作为搜索词 | 用 `org.member.sensitive.read` 的 DEPARTMENT 授权用户不带 `departmentId` 搜 `13900139000` → `[]`；带 `departmentId=平台部` → 命中并可见手机号；SELF 用户搜本人手机号 → `[]`，按姓名搜本人 → 可见 | 获权用户搜索体验受限；未造成越权或敏感字段泄露，AC-05 阻断条件仍满足 | `/tmp/b03-full.out` AC-05 段；定向复验输出 | 下批明确搜索范围语义或支持 SELF 目标参数 |
| R-04（既有） | 未验证风险 | 依赖 CVE 与许可证未扫描 | 仓库无扫描入口 | 依赖漏洞与许可证合规面未知 | 交接单“已知风险” | 引入扫描任务后重验 |
| R-05（既有） | 未验证风险 | 回滚与备份恢复未演练；生产规模迁移耗时未知 | 仓库无回滚脚本；禁止访问生产 | 升级失败时的恢复时间不可量化 | 交接单“部署、迁移与回滚” | 用数据副本演练后再上线 |
| R-06（既有） | 未验证风险 | 目录单次上限 200 条、无分页与容量基准；管理页内测需粘贴令牌 | 代码 `LIMIT 200`；页面输入框提示粘贴 accessToken | 大租户容量与正式管理端体验待完善 | `OrganizationService.directory`；页面静态检查 | 后续管理端批次处理 |

本次新引入的阻断/严重缺陷：无。既有问题：DEF-02、R-01。未验证风险：R-03～R-06。R-03 是本次通过实测确认的功能限制，未降至“已通过”掩饰，也不单独判 FAIL，因为批准条件未要求 SELF 敏感字段搜索。

## 复现步骤（关键证据）

以下租户与对象保留在验收专用 Docker 数据库 `accreviewb03` 中，便于复核；应用已停止，可用相同启动参数重启：

1. 启动：`java -jar target/haochat-server-0.1.0-SNAPSHOT.jar --server.port=18082 --spring.datasource.url=jdbc:postgresql://localhost:5432/accreviewb03 --spring.datasource.username=haochat --spring.datasource.password=local-haochat-password`。
2. 登录：`POST /api/v1/identity/login`，body `{"tenantCode":"accb03a7d5704","username":"admin","password":"strong-password-1"}`（租户乙将 `a` 改为 `b`）；普通用户密码 `strong-password-2`。
3. 跨租户：用租户乙令牌 `DELETE /api/v1/organization/departments/a34a2ee3-4915-4403-920c-3d588c7d10d7` → 404 `RESOURCE_NOT_FOUND`。
4. 部门范围：租户甲管理员建“范围管理员”角色（`org.department.manage`、`org.member.manage`），授权给 `deptadmin`，scope `DEPARTMENT` / `df950f35-6777-4f2a-8bc3-0a9904d14308`；用 `deptadmin` 令牌在 `ecc4c323-e6af-4c88-8431-05fc305f6075` 下建部门 → 201，在 `a34a2ee3-4915-4403-920c-3d588c7d10d7` 下建部门 → 403；撤销授权后前者也变 403。
5. 敏感脱敏：普通成员 `ordinary` 请求 `GET /api/v1/organization/directory?keyword=13900139000` → `[]`；`?keyword=P-002` → 返回目标但无 `phone/email`。
6. 审计留痕：管理员连续两次 `GET /api/v1/organization/audit-events?limit=50`，第二次结果含 `ORGANIZATION_AUDIT_READ`。
7. 页面转义：`GET /admin/organization` 取回 HTML，抽取 `escapeHtml` 函数并传入 `<img src=x onerror=alert(1)>"'&`，输出为实体编码且不含原始 `<img`。

## 发布建议

- 是否允许进入下一阶段：**是**。HC-M1-B03 的 9 条验收条件均有可复现证据，阻断项全部通过。
- 必须修复项：无本批新增阻断项。生产发布前仍需用户确认既有 DEF-02、R-01、R-04、R-05 的接受方式。
- 可接受风险及批准人：无 Git 基线、需求工作簿缺失、未做 CVE/许可证扫描、未做备份恢复与回滚演练、200 条目录上限、内测管理页令牌粘贴方式；以上均为既有或本批明确声明的限制，需用户确认后方可作为生产放行依据。
- 重验范围：若后续提供工作簿、建立 Git 基线或补充回滚/安全扫描，应重验资料一致性、迁移回滚路径与依赖安全，另建重验报告，不覆盖本报告。
