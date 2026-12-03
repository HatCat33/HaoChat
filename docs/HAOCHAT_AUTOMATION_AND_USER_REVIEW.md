# HaoChat 自动编排与用户审核操作手册

## 一 已配置的协作闭环

HaoChat 使用三个相互独立的角色：

| 角色 | 责任 | 不允许做的事 |
|---|---|---|
| Codex | 开发、自测、修复、迁移、交接 | 修改 WorkBuddy 结论、替用户批准、擅自发布生产 |
| WorkBuddy | 独立验收并生成 PASS、FAIL 或 BLOCKED 报告 | 默认修改产品代码或开发交接单 |
| 用户 | 查看交付并决定通过、返工或调整 | 无需手工整理 WorkBuddy 已写明的缺陷 |

统一状态机如下：

| 当前状态 | Codex 自动动作 |
|---|---|
| 有交接单但无 WorkBuddy 报告 | 等待 WorkBuddy，不修改代码 |
| WorkBuddy `FAIL` | 自动复现、修复、补回归测试、创建 `FIX` 交接并等待重验 |
| WorkBuddy `BLOCKED` | 处理可安全解决的环境问题；需要账号、资源或业务决定时等待用户 |
| 上一整晚合并交付 `PASS`，用户未审核 | 等待用户，不开始新的开发夜；同一夜内部的 EP 不设置用户审核闸门 |
| 用户“通过” | 自动进入计划中的下一夜间交付包 |
| 用户“返工” | 按审核意见修复并重新交付 |
| 用户“调整” | 先调整范围和验收条件，再实现并重新交付 |

Codex 与 WorkBuddy 都不能代替用户做最终产品判断。自动化只消除重复发送“继续”的操作，不取消用户审核闸门。

### 会话自动拆分

会话内容过多、发生上下文压缩、完成一个夜间交付包/修复批次或跨入新里程碑时，Codex 会先更新 `docs/SESSION_HANDOFF.md`，再使用新会话继续。命名格式为 `HaoChat-阶段-工作内容-YYYYMMDD`；修复会话带需求 ID 和 `FIX` 序号。

桌面端提供会话创建/重命名工具时可直接创建并命名。当前本机 CLI 可以创建持久新会话，但没有精确标题参数，所以自动创建的会话会在首条写入“会话建议名称”，桌面侧最终显示标题可能由 Codex 自动概括，不能保证逐字一致。不会修改 Codex 内部数据库强行改名。

## 二 Codex 定时任务

### 2.1 已使用的任务

| Windows 任务名称 | 时间 | 用途 |
|---|---|---|
| `HaoChat-Codex-Develop` | 每周四、周六 22:00 | 正式夜间开发；先处理 FAIL，否则连续完成下一个夜间交付包；用户明确指令可随时人工启动 |
| `HaoChat-Codex-Reconcile` | 每周五、周日 07:15 | 读取 WorkBuddy 和用户审核结果，自动修复、推进或等待 |

两个任务均在 `F:\HaoChat` 中运行，最长运行 7 小时，重复触发时不会启动第二个实例。夜间开发采用自动续轮：一轮 Codex 提前完成后，只要尚未到 03:45 且没有真实阻断，调度器立即启动下一轮并读取会话交接继续相邻 EP；03:45–04:30 统一回归和生成一份合并交接。任务使用当前 Windows 用户的 Codex 登录，不把账号或密钥写入项目文件。

旧编排曾规定“一次只能完成一个小批次/EP”，导致一个 30 至 90 分钟闭环完成后提前停止。现已改为整晚累计交付：完成一个 EP 并验证后继续下一个相邻 EP，充分使用夜间窗口；不以无关重构或低价值功能凑时间。完整范围见 `docs/PROJECT_PLAN_M1.md`。

限制：任务配置为“仅用户登录时运行”。因此不是只按开机键就可以，而是需要开机并登录 Windows 的 `admin` 账号；登录后可以锁屏，不需要打开 Codex 应用或保持 Codex 聊天窗口。Docker Desktop 与 WorkBuddy 已配置为登录后自动启动。若电脑关机或尚未登录，任务不能运行；登录后会按“尽快补跑”执行。保持电源连接、网络可用，并允许计划任务唤醒电脑。

不建议通过保存 Windows 密码启用系统自动登录。当前配置保留登录安全边界，同时已经把登录后的人工操作降到最低。

### 2.2 首次注册或重新注册

打开 PowerShell，运行：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\automation\Register-HaoChatCodexTasks.ps1
```

如需注册后立即检查一次状态：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\automation\Register-HaoChatCodexTasks.ps1 -StartNow
```

该命令可以重复执行，会更新同名任务，不会创建重复任务。

### 2.3 在 Windows 中查看和手动运行

1. 按 `Win + R`，输入 `taskschd.msc`，回车。
2. 打开左侧“任务计划程序库”。
3. 找到 `HaoChat-Codex-Develop` 和 `HaoChat-Codex-Reconcile`。
4. 右键任务可选择“运行”“结束”“禁用”或“属性”。
5. “历史记录”和 `F:\HaoChat\target\automation` 可查看执行结果。

最近一次 Codex 总结位于：

```text
F:\HaoChat\target\automation\latest-result.md
```

### 2.4 暂停或恢复

暂停：

```powershell
Disable-ScheduledTask -TaskName HaoChat-Codex-Develop
Disable-ScheduledTask -TaskName HaoChat-Codex-Reconcile
```

恢复：

```powershell
Enable-ScheduledTask -TaskName HaoChat-Codex-Develop
Enable-ScheduledTask -TaskName HaoChat-Codex-Reconcile
```

自动任务不会执行生产发布，也不会创建 Git commit。

### 2.5 WorkBuddy 一次性调整

WorkBuddy 保持每周两次验收，与开发批次对齐：

1. 打开 WorkBuddy，进入定时任务/自动化列表。
2. 保留两个 HaoChat 验收任务：周五 05:00、周日 05:00。
3. 任务名称分别设为“HaoChat 周五独立验收”和“HaoChat 周日独立验收”。
4. 周五任务验收周四交付；周日任务验收周六交付。人工启动批次按开发交接单安排验收。
5. 项目目录选择或授权 `F:\HaoChat`。
6. 专家列表没有项目专家时保持默认模式，无需强行选择。
7. 保存下面的任务正文：

```text
打开项目 F:\HaoChat，读取 CODEBUDDY.md。
读取 .codebuddy/agents/haochat-acceptance-reviewer.md，并严格按该角色执行独立验收。查找 docs/handoffs 中最新且尚无对应验收报告的开发交接单。
如果没有待验收交付，只回复 NO_PENDING_DELIVERY，不创建报告、不修改文件。
如果存在待验收交付：
1. 从交接单取得需求 ID，并读取 docs/acceptance 中对应验收条件。
2. 保持产品代码、测试、需求、架构、用户审核记录和交接单只读。
3. 确认工作区状态和实际环境，运行相关测试、权限反向测试和安全检查。
4. 按 CODEBUDDY.md 检查本批适用的租户隔离、消息可靠性、文件权限、迁移和回滚项目。
5. 在 docs/reports 中新建报告，不覆盖历史报告。
6. 最终结论只能是 PASS、FAIL 或 BLOCKED，并提供证据和复现步骤。
```

推荐时间顺序为：周四/周六 Codex 夜间开发 → 周五/周日 05:00 WorkBuddy 验收 → 周五/周日 07:15 Codex 读取结论。用户明确指令可在其他时间人工启动开发。WorkBuddy 只有发现新的、尚无对应报告的交接单时才验收并创建报告；没有新交付时只回复 `NO_PENDING_DELIVERY`，不创建文件。WorkBuddy 当前没有可安全调用的命令行入口，因此这一步需要在界面中配置一次，不能通过修改其内部数据代替。

## 三 WorkBuddy PASS 后的用户审核

### 3.1 审核前准备

电脑需要：

- Windows 10/11。
- Docker Desktop，使用 Linux containers。
- 网络可用，以便首次拉取容器镜像。
- 项目目录 `F:\HaoChat`。

不需要另外安装 Maven。项目使用 Maven Wrapper。系统全局 Java 当前可以保持 Java 17；审核脚本会自动使用项目自带的 JDK 21，不需要修改系统环境变量。

建议使用 IntelliJ IDEA 查看 Java 代码；Community 或 Ultimate 均可。如果尚未安装，安装 JetBrains Toolbox，再安装 IntelliJ IDEA，保持默认插件即可。当前阶段不需要安装 Flutter、Android Studio、Node.js 或前端工具链。

### 3.2 一键启动审核环境

先启动 Docker Desktop，然后在 PowerShell 运行：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Start-HaoChatReview.ps1 -OpenBrowser
```

脚本依次执行：

1. 使用项目自带 JDK 21。
2. 启动 PostgreSQL 和 Redis，并等待健康。
3. 执行全部自动化测试。
4. 构建并启动 HaoChat 服务。
5. 打开健康检查页面。

脚本优先使用 `8080`，如果该端口已被其他程序占用则自动使用 `18080`，并在 PowerShell 中输出实际健康检查地址。成功时浏览器显示：

```json
{"status":"UP"}
```

当前项目仍处于后端基础阶段，尚未交付可点击的聊天 Web 页面。此时审核重点是 WorkBuddy 报告、接口行为、测试和数据库迁移；Web 用户端会在 M1 后续批次提供。

### 3.3 启动失败怎么处理

按以下顺序检查：

1. Docker Desktop 是否处于 Running。
2. PowerShell 输出中 PostgreSQL、Redis 是否 healthy。
3. `F:\HaoChat\target\user-review\haochat.err.log` 是否有启动错误。
4. `F:\HaoChat\target\surefire-reports` 中是否有失败测试。
5. 端口 `5432`、`6379` 是否被其他程序占用；应用端口 `8080` 被占用时会自动切换到 `18080`。

不要删除数据库卷来“试试看”。如果确实需要清空本地审核数据，先确认其中没有需要保留的数据，再单独决定。

### 3.4 停止审核环境

只停止 HaoChat 应用：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Stop-HaoChatReview.ps1
```

同时停止 PostgreSQL 和 Redis 容器，但保留数据：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Stop-HaoChatReview.ps1 -StopDependencies
```

## 四 高效查看项目

### 4.1 IntelliJ IDEA 打开方式

1. 打开 IntelliJ IDEA。
2. 选择 `Open`，打开 `F:\HaoChat`，不要只打开某一个 Java 文件。
3. 若提示 Maven 项目，选择 `Load Maven Project`。
4. Project SDK 选择 `F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2`。
5. 等待右下角索引和 Maven 导入完成。
6. 不要把 `.env`、令牌、密码或真实企业数据提交到项目。

### 4.2 推荐阅读顺序

| 顺序 | 位置 | 看什么 |
|---|---|---|
| 1 | `docs/reports/` | WorkBuddy 的最终结论、失败证据和复现步骤 |
| 2 | `docs/handoffs/` | 本批完成了什么、测试结果、剩余风险 |
| 3 | `docs/acceptance/` | 本批应该达到什么可验证结果 |
| 4 | `docs/PROJECT_PLAN_M1.md` | 当前里程碑、下一批和整体进度 |
| 5 | `src/test/java/` | 用自动化测试快速理解业务规则和边界 |
| 6 | `src/main/java/com/haochat/` | 对照测试查看实际实现 |
| 7 | `src/main/resources/db/migration/` | 数据库结构如何随版本变化 |

不要从所有代码第一行开始逐个文件阅读。先看报告和测试，再顺着具体类进入实现，效率更高。

### 4.3 IDEA 常用操作

- 按两次 `Shift`：按类名、接口名或文件名全局查找。
- `Ctrl + B`：进入定义。
- `Alt + F7`：查看某个类或方法在哪里被使用。
- `Ctrl + Shift + F`：全项目搜索需求 ID、错误码或接口地址。
- 在测试类或测试方法左侧点击绿色三角：只运行相关测试。
- 打开 Maven 工具窗口，运行 `Lifecycle > verify`：执行完整验证。

重点关注：服务端是否真正校验租户和权限、跨租户测试是否存在、敏感操作是否审计、失败路径是否有测试、迁移是否可以重复执行和回滚。

## 五 提交用户审核结论

WorkBuddy 出现最新 `PASS` 后，完成体验和代码查看，然后运行以下任意一条。命令会写入不可被 Codex 改写的用户审核记录，并立即触发 Codex 编排任务，不需要再发送“继续”。

通过并自动进入下一批：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Set-HaoChatUserReview.ps1 -Decision 通过 -Notes "本批通过"
```

要求返工：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Set-HaoChatUserReview.ps1 -Decision 返工 -Notes "请修复这里写具体问题和复现方式"
```

调整下一步范围：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Set-HaoChatUserReview.ps1 -Decision 调整 -Notes "先做这里写具体调整内容"
```

“返工”和“调整”必须填写具体意见。“通过”是对上一整晚合并交付的最终审核。下一次夜间开发可连续推进多个相邻 EP，直到 03:45 统一收尾，再等待 WorkBuddy。

如果暂时只想记录、不立即触发 Codex，在命令末尾添加：

```powershell
-DoNotStartCodex
```

## 六 日常最简操作

正常情况下只需要：

1. 开机并登录 Windows `admin` 账号；之后可以锁屏，不需要打开 Codex 应用。
2. 保持电脑接通电源和网络；Docker Desktop、WorkBuddy 会在登录后自动启动。
3. 早上查看 WorkBuddy 报告。
4. 报告为 `FAIL`：无需重复发送继续指令，Codex 在周五或周日 07:15 自动处理；用户也可明确指令立即处理。
5. 报告为 `PASS`：运行一键审核环境，完成查看。
6. 运行用户审核结论脚本；Codex 自动继续。
7. 查看 `target\automation\latest-result.md` 获取最近一次自动任务结果。

这套流程不要求用户重复给 Codex 发启动指令，但仍保留用户对每个 PASS 交付的最终审核权。
