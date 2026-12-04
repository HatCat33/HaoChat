# HC-HARDEN-001 独立验收报告（补充重验）

## 结论摘要

- 最终结论：**BLOCKED**（仅依赖 CVE 审计一项外部依赖不足；产品功能/权限/安全/迁移/回滚全部 PASS）
- 需求名称与版本：EP-12 前企业级加固闸门，v1.0（需求 ID `HC-HARDEN-001`）
- 被验收 Commit/hash：`47a5d517ef6ef5ebeb0f7c5a9a302f1721b60e24`（仓库首次提交；与初次验收一致）
- 被验收 JAR SHA-256：`22452BB52CC18FBC4CFC76131D10A547C85615ECF12F6D91D241E5D38CFA06AC`（重验重跑 verify 后哈希不变，与交接单一致）
- 验收时间：2026-12-04（Asia/Shanghai）
- 验收者：WorkBuddy（独立验收者）
- 环境：Windows；JDK 21（`.tools/jdk21-extracted/jdk-21.0.13.1+2`）；**Docker Desktop 已恢复**（ServerVersion 26.1.4），`haochat-postgres-1`（PG 17.7）/ `haochat-redis-1`（Redis 8.4）健康运行；验收端口 18140；8080 未使用
- 本报告性质：对 `HC-HARDEN-001-ACCEPTANCE-2026-12-04.md`（初次验收 PASS）的**补充重验**，专测上次未覆盖项；不覆盖、不修改原报告

## 资料与范围

- 验收条件：`docs/acceptance/HC-HARDEN-001.md`；开发交接单：`docs/handoffs/HC-HARDEN-001-development.md`
- 本次补测范围（上次未覆盖）：
  1. 正式 Redis 分布式限流后端（上次仅验证本机保底）
  2. Docker 环境 Testcontainers 全量测试（上次 89 项跳过）
  3. 浏览器 UI 独立重放（上次沿用开发方证据）：三账号群聊、考勤治理、消息协作、文件权限
  4. V28 回滚兼容性演练（上次未演练）
  5. WebSocket 真实连接安全（上次仅源码+单测）
  6. 依赖 CVE 审计（用户声称已配置 NVD API Key）
- 未覆盖及原因：跨实例实时分发/Outbox（交接单明确非目标）；需求规格工作簿仍未在工作区定位（R-22，以验收条件文档为准）

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 正式 Redis 限流后端 | 18140（backend=redis，Redis UP）循环 login 12 次；检查 Redis 键 | 计数写 Redis，第 11 次 429 | Redis 键 `haochat:rate:login:…=12` TTL=52；req11 起 429 + Retry-After 60；**0 条降级告警** | PASS | `target/acceptance-harden001-redis-18140.log`、探针输出 |
| Redis 运行时故障切换 | `docker stop haochat-redis-1` 后探测 | 本机保底接管且有告警 | WARN `Distributed rate limiter failed… QueryTimeoutException`；req11 起 429；随后 `docker start` 恢复 PONG | PASS | `target/acceptance-harden001-redis-18140.log` |
| health 依赖联动 | Redis+DB UP 时 `/actuator/health` | 200 | 200 `{"status":"UP"}` | PASS | 18140 探针 |
| Docker 全量 verify | Java 21 `./mvnw.cmd -B verify`（Docker 可用） | 上次跳过 89 项真实执行 | **108 项，0 失败，0 错误，0 跳过**，BUILD SUCCESS（12m07s） | PASS | `target/acceptance-harden001-docker-verify-20261204.log` |
| 浏览器三账号群聊 | `Verify-HaoChatThreeAccountBrowser.mjs` 副本指向 18140 | 8 类主流程 PASS | PASS：建群/实时消息/管理员/退出/转让/解散 | PASS | `target/acceptance-harden001-three-account-browser.log` |
| 浏览器考勤治理 | `Verify-HaoChatAttendanceGovernanceBrowser.mjs` 副本 | 10 项 PASS | PASS：规则/余额/报表/后台权限/角色拒绝 | PASS | `target/acceptance-harden001-attendance-browser.log` |
| 浏览器消息协作与可靠性 | `Verify-HaoChatMessageCollaborationBrowser.mjs` 副本 | 10 项 PASS | PASS：重要消息确认/引用/编辑同步/站内转发/撤回后搜索不泄露正文/群同步 | PASS | `target/acceptance-harden001-message-collab-browser.log` |
| 浏览器文件权限 | `Verify-HaoChatThreeAccountFileBrowser.mjs` 副本 | 7 项 PASS | PASS：上传/安全文本渲染/动态水印/授权撤销/软删除恢复/策略权限 | PASS | `target/acceptance-harden001-file-browser.log` |
| V28 回滚兼容性演练 | 隔离库 `accreviewharden001inc` 执行 pre-V28 列子集插入/读取 | 旧代码列子集在 V28 schema 可读写 | 旧式 INSERT 成功，trigger_type 默认 MANUAL；pre-V28 列 SELECT 成功（2 行） | PASS | `target/acceptance-harden001-rollback-drill.log` |
| WebSocket 真实握手 | Node 原生 WebSocket 对 `/ws/chat` 探针 | 无票据拒绝、有效票据连接、票据一次性 | 无 ticket → 拒绝；有效 ticket → opened=true；重放 → 拒绝；ping/pong 未单独捕获（由单测+浏览器实时在线覆盖） | PASS | `target/acceptance-harden001-ws-probe.log` |
| 依赖 CVE 审计 | `Invoke-DependencyAudit.ps1`（用户配置 key 后） | 形成漏洞结论 | **仍失败**：`Invalid API Key, length of 0 too short`；`NoDataException` | **BLOCKED** | `target/dependency-audit-reverify-20261204.log` |
| JAR 哈希可复现 | `sha256sum` 重验后 JAR | 与交接单一致 | `22452BB5…06AC` 一致（R-16 未复现） | PASS | 命令输出 |
| 工作区/提交 | `git status` / `git log -1` | 产品文件只读、仅新增报告 | Commit 未变；工作区唯一差异为验收报告 | PASS | 命令输出 |

## 企业级专项（本次补充）

- 权限反向测试：三账号浏览器独立重放中，普通成员企业后台拒绝、平台后台拒绝、消息策略入口隐藏、文件策略入口隐藏、企业报表仅管理员可见，均 PASS。
- 多租户隔离：本次沿用初次验收实测的跨租户群 404 结论，未重复；Docker 全量 verify 中各租户隔离测试类（GroupFlowTest/IdentityFlowTest 等）0 失败。
- 文件查看/预览/下载/上传/编辑/转发/外发/删除/恢复权限：浏览器重放 7 项全 PASS（上传可见、文件名安全渲染、动态身份水印、撤销授权不破坏群聊来源、软删除可恢复、策略入口权限、外链未生成）。
- 消息幂等、重复、乱序、断网和离线补偿：消息协作脚本 10 项 PASS（重要消息确认、引用回复、编辑同步、站内转发、撤回后搜索不泄露正文、群编辑/撤回实时同步与搜索隐私）；自动留存唯一索引幂等沿用初次实测结论。
- 数据迁移与回滚：V1–V28 全新迁移与 V27→V28 增量迁移沿用初次实测结论；本次新增 pre-V28 列子集读写演练通过，旧代码兼容性确认。
- 日志、敏感数据与密钥：重验应用日志 0 条 ERROR；未发现敏感信息或硬编码密钥。
- 依赖安全与许可证：**依赖 CVE 审计 BLOCKED**（见下）；许可证清单仍需生产候选阶段独立评审。
- Agent 工具授权等：本批不含 Agent 新功能，不适用。

## 缺陷与阻塞项

| 编号 | 严重级别 | 标题 | 复现步骤 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|---|
| BLK-01 | **阻断**（外部依赖） | 依赖 CVE 审计无法形成结论 | 运行 `tools/quality/Invoke-DependencyAudit.ps1` → NVD API 返回 `Invalid API Key, length of 0 too short` + `NoDataException` → BUILD FAILURE | 无法判断依赖漏洞，不能对依赖安全下 PASS 结论 | `target/dependency-audit-reverify-20261204.log` | **用户提供有效的 NVD API Key**：须为 NVD 官网申请的 36 位 UUID 格式（如 `xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx`），设置为用户级环境变量 `HAOCHAT_NVD_API_KEY`，重开终端后重跑审计。当前用户配置的值以"你的NV"开头、仅 13 位，是占位说明文本而非有效 Key。 |
| R-05 | 已部分解除 | 回滚未演练 | pre-V28 列子集读写演练通过 | 真实生产数据量下的锁时间与删列回滚仍未验证 | `target/acceptance-harden001-rollback-drill.log` | 生产前按真实数据量演练 |
| R-23 | 已解除 | Docker 跳过 89 项 | Docker 恢复后全量 108 项 0 跳过通过 | — | `target/acceptance-harden001-docker-verify-20261204.log` | 无需处理 |
| R-22 | 一般（未覆盖） | 需求工作簿未在本次工作区定位 | find `*.xlsx` 无结果 | 以验收条件文档为准 | find 输出 | 归档工作簿 |
| R-12 | 一般（既有） | 需求工作簿分期张力 | — | 工作簿 P0 与本批排除范围分期张力 | 验收条件文档 | 后续阶段对齐 |

## 发布建议

- 是否允许进入下一阶段：**有条件**——产品功能/权限/安全/迁移/回滚均已通过，可进入 EP-12 开发；但在依赖 CVE 审计形成结论前，不得进入生产候选或对外发布。
- 必须修复项：BLK-01（用户提供有效 NVD API Key 并重跑依赖审计）。
- 可接受风险及批准人：R-05（生产数据量回滚演练）、R-22/R-12 需发布负责人书面接受。
- 重验范围：仅需重跑 `Invoke-DependencyAudit.ps1`（在配置有效 Key 后），并独立评审许可证清单；产品功能无需重复验收。

## 附：用户配置 Key 的诊断说明

PowerShell 用户级环境变量 `HAOCHAT_NVD_API_KEY` 已设置，但值为占位说明文本（长度 13，前缀"你的NV"，非 UUID 格式）。审计脚本据此传入时，OWASP dependency-check 插件读取到无效/空 Key（`Invalid API Key, length of 0`），导致 NVD 数据更新失败。验收方未记录、未传播该 Key 的实际值。请用户替换为 NVD 官网签发的有效 API Key 后重开终端重跑。
