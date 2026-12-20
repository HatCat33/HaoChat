# HC-NIGHT-20261211-12-ANDROID-COLLAB-UX367-UX750 合并开发交接单

## 交付标识

- 需求名称：Android 企业协作连续迭代（媒体协作、外部联系、隐私、业务空间与群协作）
- 需求版本：UX367–UX750
- Git 分支：`master`
- Commit/hash：基线 `e023a3eab0e9688b927306e24fddadf660681324`，本批保持未提交工作区
- 交接时间：2026-12-12（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- UX367–UX414：相册/相机图片发送确认、受控图片预览、文本复制、多选和服务端重新授权的合并转发。
- UX415–UX462：内外部/访客身份、资料隐藏、常用联系人、黑名单、四类企业群与群模板策略快照。
- UX463–UX510：Android 统一搜索、通知免打扰与正文裁剪、敏感审批/文件详情防截屏和动态水印、Web 企业隐私策略配置。
- UX511–UX558：业务空间、区域、独立成员资格、开放/审批/邀请加入、Android 成员操作和 Web 管理配置。
- UX559–UX606：群投票创建、单选/多选、匿名聚合、更新选择、截止与关闭。
- UX607–UX654：群定位签到、用途确认、时间/范围校验、补签申请/审批和最小字段 CSV 导出。
- UX655–UX702：群资料收集字段、本人材料隔离、管理员完成统计、关闭和 CSV 导出。
- UX703–UX750：企业群受控重要通知、业务原因、固定群范围、10 分钟限频、确认统计、单聊拒绝和审计。
- 明确未实现：短视频、语音、音视频通话、移动端地图供应商 SDK、第三方表单、跨企业广播、生产推送供应商、生产发布。
- 关键设计：Android 是成员主客户端；Web 仅承担企业管理配置。服务端始终执行身份、租户、群/空间成员关系、角色和具体动作授权，前端隐藏入口不作为授权依据。

## 权限与数据

- 外部联系、黑名单、群模板、通知隐私、业务空间、投票、签到、收集和受控触达均按 `tenant_id` 与活动成员关系裁剪；跨租户和群外访问拒绝且不泄露对象存在性。
- 业务空间角色不升级为企业管理员或通用 RBAC；投票不返回其他投票人身份；普通签到成员不获得中心坐标、他人位置或明细；普通收集成员只获得本人提交。
- 图片与文件继续复用安全文件逐动作权限；本批未把预览、下载、转发或外发合并为单一“可访问”权限。
- 受控触达只允许群主、群管理员或本人在群中的企业管理员发起；企业管理员入口和待确认详情与服务端权限已在封口审查中对齐。
- 新增行为均保留审计；V30–V35 连续追加，未修改历史迁移。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android app 全量 | `:app:testDebugUnitTest` | PASS，最终 229 项；07:00 后与 core-sync、Lint 再次统一执行，退出码 0 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\android-regression2.log`、`android-final-verification1.log` |
| Android core-sync | `:core-sync:test` | PASS，11 项 | 同上 |
| 服务端合并回归 | 群组、直接消息、协作、组织、治理、空库和 V29→V35 增量迁移 | PASS，封口批次 33 项，0 失败/错误/跳过 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\server-regression1.log` |
| 服务端全量回归 | 全部服务端单元、架构、HTTP、流程、空库与逐版本增量迁移测试 | PASS，最终 137 项，0 失败/错误/跳过，Maven 退出码 0 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\server-full-test4.log`；较早证据 `server-full-test1.log`、`server-full-test2.log`、`server-full-test3.log` 均保留 |
| 架构边界修复验证 | 通知偏好应用服务改为依赖仓储端口，JDBC/SQL 下沉基础设施；架构测试与通知偏好 API | PASS，聚焦 11 项；全量回归再次覆盖 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\architecture-notification-fix1.log`、`server-full-test2.log` |
| 新增表所有权防回归 | 架构扫描纳入业务空间、群投票/签到/收集及通知偏好表族，阻止其他模块直接访问物理表 | PASS，ModuleBoundariesTest 9 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\architecture-ownership-regression1.log` |
| 增量迁移边界验证 | V28→V29、V29→V30、V30→V31 测试明确目标版本，防止未来迁移越界执行 | PASS，聚焦 3 项；全量迁移回归再次覆盖 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\migration-boundaries-fix1.log`、`server-full-test2.log` |
| 租户复合外键封口 | V32–V35 的业务空间、群投票、签到、资料收集父子关系使用 `(tenant_id, id)` 复合外键，数据库层阻止跨租户错配 | PASS，空库与 V31→V35 逐版本迁移 5 项、14 个复合外键结构断言、Group/BusinessSpace API 12 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\tenant-composite-fk-migration1.log`、`tenant-composite-fk-migration2.log`、`tenant-composite-fk-api1.log` |
| 租户唯一范围封口 | 投票选项与资料字段唯一约束包含 `tenant_id`，避免全局 UUID 假设扩大唯一范围 | PASS，空库、V32→V33 与 V34→V35 迁移共 3 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\tenant-unique-scope-migration1.log` |
| 受控触达权限回归 | GroupApiTest + DirectMessagingApiTest；企业管理员与 Android 展示模型 | PASS | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\controlled-delivery-permission-fix-server3.log`、`controlled-delivery-permission-fix-server4.log`、`controlled-delivery-permission-fix-android2.log` |
| 权限反向补充回归 | 群投票/签到/收集普通成员管理越权、群外提交、关闭后写入、业务空间跨租户管理、普通成员邀请与最后管理员退出 | PASS，GroupApiTest + BusinessSpaceApiTest 共 11 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\permission-negative-regression1.log` |
| 群协作跨租户反向回归 | 另一企业管理员访问群投票、签到、资料收集及伪造受控重要通知 | PASS，GroupApiTest 10 项；跨租户路径均返回 404 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\group-cross-tenant-regression1.log` |
| 租户限定写入封口 | 群消息编辑/撤回和部门归档更新语句显式包含租户及资源范围，不依赖 UUID 全局唯一作为授权边界 | PASS，GroupApiTest + OrganizationApiTest 共 14 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\tenant-scoped-write-regression1.log` |
| 租户限定群消息读取封口 | 新创建群文本/文件消息的回读查询显式绑定租户和群，不仅按消息 UUID 查询 | PASS，GroupApiTest 10 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\tenant-scoped-group-read-regression1.log` |
| 集合输入空元素防护 | 群投票选项和资料收集字段列表显式拒绝 null 元素，统一返回请求校验错误而非运行时异常 | PASS，GroupApiTest 11 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\group-null-element-validation3.log`；两次编译失败证据 `validation1.log`、`validation2.log` 保留 |
| DTO 集合/Map 边界加固与契约同步 | 资料收集 Map 拒绝空 Map、空 key/null value；组织/业务空间集合数量与权限代码元素受限；OpenAPI 补齐资料提交和空间邀请请求结构 | PASS，GroupApiTest + BusinessSpaceApiTest 13 项；OpenAPI YAML 解析通过 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\dto-validation-hardening-test1.log`、`dto-validation-hardening-summary1.log`、`openapi-yaml-parse3.log` |
| 相邻模块租户 SQL 封口 | 单聊发送/文件发送、编辑、撤回、已读回读显式绑定租户/会话；群消息 @ 提醒读取和组织角色权限替换绑定租户所有者 | PASS，直接消息/协作 10 项，群组/组织 15 项 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\direct-tenant-scoped-regression1.log`、`residual-tenant-scope-regression2.log`；编译失败证据 `residual-tenant-scope-regression1.log` 保留 |
| Android Lint | `:app:lintDebug` | PASS，0 Error；07:00 后与单元测试再次统一执行成功 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\android-lint-final1.log`、`android-final-verification1.log` |
| Android 六项质量闸门 | PowerShell 语法、Lint 基线、Manifest、敏感日志、存储、资料包 | PASS，07:28 最终 6/6 | `F:\HaoChat-LocalData\test-results\night-20261212-final-gates7`，日志 `android-quality-gates7.log` |
| Git 与敏感边界 | `git diff --check`、Git 状态敏感路径和密钥模式检查 | PASS；07:36 最终检查退出码 0，仅 LF/CRLF 提示，敏感路径与密钥模式均为 0 | `F:\HaoChat-LocalData\logs\codex-20261212-night-final\final-integrity-summary3.json`、`git-diff-check-final3.log` |
| 依赖 CVE 审计 | OWASP Dependency-Check 13.0.0，使用进程/用户级 `HAOCHAT_NVD_API_KEY` | BLOCKED：NVD 返回 403/404；缓存分析显示 0 项，但新鲜度未建立，不得宣称正式通过 | `F:\HaoChat-LocalData\test-results\night-20261212-dependency-audit` |
| 端到端/视觉 | 未构建、未安装本轮源码 | 未执行；遵守用户“无指令不打包”约束，不以旧安装包冒充本轮证据 | 本交接“已知风险” |

## 部署、迁移与回滚

- 配置变化：无生产配置变化；未读取或提交账号、密码、令牌或 NVD Key。
- 数据迁移：V30 外部联系/群模板，V31 通知隐私，V32 业务空间，V33 群投票，V34 群签到，V35 群资料收集。空库与逐版本增量测试均覆盖；V32–V35 新表父子关系使用租户复合外键，数据库层同时约束租户一致性。
- 向后兼容：新接口为增量路径；现有单聊、群聊、消息游标、文件授权、审批和考勤契约保持兼容。单聊 `important=true` 被有意收紧为拒绝。
- 回滚：优先停用空间、关闭投票/签到/收集任务；应用代码可回退但保留新增业务事实与 V30–V35 表结构。正式数据回滚必须依赖升级前备份，不删除或改写 Flyway 历史。
- 预期停机或影响：迁移仅新增表、列、视图、约束和索引，不回填合成业务数据；正式执行前仍需备份与迁移窗口评估。

## 已知风险

- 本交接是开发侧合并交接，不替代 WorkBuddy 独立验收或生产发布批准。
- 本轮未生成 APK、未安装、未进行模拟器/真机 UI、TalkBack、360dp、2.0 字体、深色主题或 API 26–33 设备矩阵；原因是用户未授权本阶段打包，且不能把旧安装包当作本轮源码证据。
- `HAOCHAT_NVD_API_KEY` 已在进程和用户环境中生效，但 2026-12-12 重跑仍收到 NVD 403/404。缓存分析为 0 个漏洞，只能记录为 `BLOCKED_FRESH_NVD_UPDATE`；许可证审计亦未形成独立结论。
- 首次服务端全量回归暴露的通知偏好架构越界和三项旧增量迁移测试边界均已修复；失败证据 `server-full-test1.log` 保留，成功复跑证据为 `server-full-test2.log`。
- 最终全量结束阶段在 Testcontainers 已关闭后出现连接拒绝及 Surefire 等待 fork JVM 清理日志；实际 137 项测试全部通过、Maven `BUILD SUCCESS` 且退出码为 0。该非测试失败日志保留于 `server-full-test4.log`，验收时应以 Results 与退出码判断。
- 定位签到使用系统最后已知位置；无位置时安全失败。地图、地址解析、轨迹和正式考勤联动需独立批准。
- 资料收集当前只支持结构化字段；附件必须另行接入安全文件逐动作授权闭环。
- 固定 10 分钟 3 条受控触达限频尚不可按企业策略配置；离线系统级推送不在本批范围。
- 需要验收方重点反向验证：跨租户、群外访问、普通成员伪造管理员参数、企业管理员非群成员、敏感响应裁剪、截止/关闭后写入、CSV 导出权限、单聊重要标记和限频。
