# HaoChat 项目运行说明

## 一 最简单的运行方法

### 1. 开机并登录 Windows

登录 Windows `admin` 账号，确认网络正常。Docker Desktop 已设置为登录后自动启动。

第一次开机后，建议等待 Docker Desktop 完全启动再执行下面的命令。

### 2. 一键启动 HaoChat

打开 PowerShell，复制执行：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Start-HaoChatReview.ps1 -OpenBrowser -CreateDemoAccounts
```

该命令会自动完成：

1. 使用项目自带的 Java 21。
2. 启动 PostgreSQL 数据库。
3. 启动 Redis。
4. 执行全部自动化测试。
5. 构建 HaoChat。
6. 启动 HaoChat 后端服务。
7. 可选创建本机体验企业和三个测试账号。
8. 打开 HaoChat 聊天登录页。

PowerShell 显示“审核环境已就绪”表示启动成功。健康检查仍可看到：

```json
{"status":"UP"}
```

脚本优先使用 `8080` 端口。如果 `8080` 已被其他程序占用，会自动改用 `18080`。请以 PowerShell 最后输出的“健康检查”地址为准。

### 3. 一键停止 HaoChat

只停止 HaoChat 应用，保留数据库和 Redis 运行：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Stop-HaoChatReview.ps1
```

同时停止 HaoChat、PostgreSQL 和 Redis，但保留本地数据：

```powershell
powershell -ExecutionPolicy Bypass -File F:\HaoChat\tools\review\Stop-HaoChatReview.ps1 -StopDependencies
```

日常使用只需要记住上面的启动和停止命令。

## 二 当前启动后能看到什么

目前 HaoChat 处于 M1 初期开发阶段，已经完成：

- Java 21、Spring Boot、Maven 工程底座。
- PostgreSQL、Redis 和数据库迁移。
- 企业租户和成员账号。
- 密码登录、访问令牌、刷新令牌和退出。
- 账号停用、登录失败锁定、租户隔离和安全审计。
- 部门、岗位、成员目录、角色权限、部门数据范围和组织审计。
- 可点击的企业组织管理内测页面。
- 自动化测试和健康检查。

当前已经可以使用聊天 Web 内测页面完成账号密码登录、按姓名/账号/工号查找同事、单聊、群聊、群成员与角色管理、未读已读、实时推送和断线补偿。文件能力仍在后续批次。

本机体验账号只在使用 `-CreateDemoAccounts` 时创建，具体登录方法见下方“访问地址”。

## 三 运行前需要什么

当前电脑需要：

- Windows 10 或 Windows 11。
- 项目目录：`F:\HaoChat`。
- Docker Desktop，并使用 Linux containers。
- 网络连接，首次运行可能需要拉取容器镜像。

当前不需要另外安装：

- Maven：项目自带 Maven Wrapper。
- Java 21：项目目录已经带有可用的 JDK 21。
- Node.js：日常启动不需要；执行三账号真实浏览器自动验收时需要，当前电脑已安装。
- Flutter 和 Android Studio：移动端阶段再安装。

系统全局 Java 即使是 Java 17 也没有关系，一键启动脚本会自动切换到项目自带的 Java 21。

## 四 手动运行方法

一般建议使用前面的一键脚本。只有排查问题或开发时才使用本节命令。

### 1. 打开项目目录

```powershell
Set-Location F:\HaoChat
```

### 2. 设置 Java 21

```powershell
$env:JAVA_HOME = (Get-Content F:\HaoChat\.tools\jdk21-home.txt -Raw).Trim()
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
```

输出中应看到 Java 21。

### 3. 启动数据库和 Redis

```powershell
docker compose up -d --wait
docker compose ps
```

正常情况下，`postgres` 和 `redis` 都显示 `healthy`。

多实例运行时，每个实例必须设置唯一的 `HAOCHAT_INSTANCE_ID`，并使用相同的数据库、Redis 和 `HAOCHAT_REALTIME_CHANNEL`。默认 Outbox 每 500 毫秒最多领取 100 条，租约 30 秒；可通过 `.env.example` 中的参数调整。Redis 暂时不可用时，本机连接仍会收到提交后的降级投递，Outbox 事件保持待重试；客户端断线后仍以 REST 游标补偿。

运维可通过 Actuator metrics 观察 `haochat.realtime.outbox.pending`、`retrying`、`expired_locks`、`published` 和 `failed`。失败日志只包含事件 ID 与安全失败码，不包含消息正文或文件内容。积压持续增长时应先检查 Redis、数据库连接和实例唯一标识，不得直接删除 Outbox 数据。

### 4. 运行测试并构建

```powershell
.\mvnw.cmd verify
```

看到 `BUILD SUCCESS` 表示测试和构建通过。

覆盖率报告生成在 `target/site/jacoco/index.html`。依赖漏洞审计是独立联网检查，可执行：

```powershell
.\tools\quality\Invoke-DependencyAudit.ps1
```

漏洞库首次下载或网络不可用时，脚本会保留 `target/dependency-audit.log`，不会伪装成审计通过。

### 5. 启动服务

使用默认端口：

```powershell
.\mvnw.cmd spring-boot:run
```

如果 8080 被占用：

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=18080"
```

手动启动时，PowerShell 窗口需要保持打开。按 `Ctrl + C` 停止服务。

若直接运行构建后的 JAR，使用受控内存参数，避免异常占满本机内存或页面文件：

```powershell
java -Xms256m -Xmx1g -XX:MaxMetaspaceSize=384m `
  '-XX:ErrorFile=F:\HaoChat-LocalData\user-review\hs_err_pid%p.log' `
  -jar target/haochat-server-0.1.0-SNAPSHOT.jar
```

## 五 访问地址

默认端口启动：

| 用途 | 地址 |
|---|---|
| 健康检查 | `http://127.0.0.1:8080/actuator/health` |
| HaoChat 聊天登录页 | `http://127.0.0.1:8080/chat` |
| 企业组织管理内测页 | `http://127.0.0.1:8080/admin/organization` |
| 服务信息 | `http://127.0.0.1:8080/actuator/info` |
| 运行指标 | `http://127.0.0.1:8080/actuator/metrics` |
| OpenAPI 契约 | `http://127.0.0.1:8080/openapi/haochat-v1.yaml` |

备用端口启动时，把地址中的 `8080` 改成 `18080`。

聊天页面直接输入企业代码、账号和密码登录，不需要手工获取访问令牌。使用 `-CreateDemoAccounts` 时，本次生成的三个账号 `admin`、`member`、`member2` 保存在 `F:\HaoChat\target\user-review\demo-accounts.json`，该文件仅用于本机审核且不会进入版本库。可使用不同浏览器或普通/隐私窗口分别登录三个账号，体验单聊和三人群聊。

组织管理页当前仍是独立的技术内测入口；完整企业后台登录态会在后续管理端完善时统一。

不要把数据库、Redis 或当前开发服务直接开放到公网。

### 临时开启内网穿透

先使用一键脚本启动 HaoChat，再在新的 PowerShell 窗口执行：

```powershell
$haochatReviewPort = (Get-Content F:\HaoChat\target\user-review\haochat.port -Raw).Trim()
& 'F:\ragagent-main\ngrok\ngrok.exe' http $haochatReviewPort
```

打开 ngrok 显示的 `https://...ngrok-free.dev/chat`。此窗口需保持运行，按 `Ctrl + C` 关闭穿透。内网穿透只用于临时人工验收，不要公开体验账号文件，也不要把 PostgreSQL、Redis 或管理端口暴露到公网；公网实时状态和三账号收发需要由你在该次隧道中实际确认。

### 自动执行三账号真实浏览器验收

HaoChat 本地运行且已生成三个体验账号后执行：

```powershell
node F:\HaoChat\tools\review\Verify-HaoChatThreeAccountBrowser.mjs
```

脚本会让管理员使用手机宽度页面，另外两个账号使用桌面宽度页面，验证查找、勾选建群、实时消息、设置管理员、退出、转让群主和解散。输出 `"status": "PASS"` 才代表该流程通过。

## 六 怎么确认项目正在运行

### 方法一：查看健康检查

在浏览器打开 PowerShell 输出的健康检查地址。显示 `UP` 即为正常。

### 方法二：PowerShell 检查

默认端口：

```powershell
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

备用端口：

```powershell
Invoke-RestMethod http://127.0.0.1:18080/actuator/health
```

### 方法三：查看容器

```powershell
Set-Location F:\HaoChat
docker compose ps
```

PostgreSQL 和 Redis 应显示 `healthy`。

## 七 日志在哪里

使用一键启动脚本时，运行日志与本次测试证据外置。进程标记和演示账号的读取位置保持兼容，不迁移旧文件。手动运行时请先创建日志目录，仅限本机本人访问；不要将诊断文件或包含身份信息的测试报告上传仓库。正常审核默认不生成可能包含凭据的堆转储。

| 内容 | 位置 |
|---|---|
| 应用普通日志 | `F:\HaoChat-LocalData\user-review\haochat.out.log` |
| 应用错误日志 | `F:\HaoChat-LocalData\user-review\haochat.err.log` |
| 审核脚本测试报告与覆盖率 | `F:\HaoChat-LocalData\user-review\<时间戳>\surefire`、`jacoco.exec`、`coverage` |
| 当前应用进程 ID | `F:\HaoChat\target\user-review\haochat.pid` |
| 当前应用端口 | `F:\HaoChat\target\user-review\haochat.port` |

仅开发自测时使用下列方式，不会制作 JAR 或启动审核环境。每次选独立目录；不传参数的 Maven 命令仍沿用默认 `target`，供原 CI 使用。

```powershell
$evidence = Join-Path 'F:\HaoChat-LocalData\test-results' (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
New-Item -ItemType Directory -Path $evidence -ErrorAction Stop | Out-Null
.\mvnw.cmd -B "-Dsurefire.reportsDirectory=$evidence\surefire" "-Djacoco.destFile=$evidence\jacoco.exec" test *> "$evidence\maven.log"
if ($LASTEXITCODE -ne 0) { throw "测试未通过：$evidence\maven.log" }
```

查看最后 100 行普通日志：

```powershell
Get-Content F:\HaoChat-LocalData\user-review\haochat.out.log -Tail 100
```

查看最后 100 行错误日志：

```powershell
Get-Content F:\HaoChat-LocalData\user-review\haochat.err.log -Tail 100
```

## 八 常见问题

### 1. 提示 Docker Desktop 未就绪

打开 Docker Desktop，等界面显示 Running 后重新执行一键启动命令。

检查命令：

```powershell
docker info
```

### 2. PostgreSQL 或 Redis 没有 healthy

运行：

```powershell
Set-Location F:\HaoChat
docker compose ps
docker compose logs postgres
docker compose logs redis
```

不要直接删除 Docker 数据卷。确需清空本地数据时，应先确认没有需要保留的数据。

### 3. 测试失败

查看 PowerShell 中第一条失败信息，以及：

```text
F:\HaoChat\target\surefire-reports
```

测试失败时，一键脚本不会继续启动应用，避免把不合格版本误当成可审核版本。

### 4. 端口 8080 被占用

一键脚本会自动切换到 `18080`，通常不需要处理。

手动查看占用程序：

```powershell
Get-NetTCPConnection -LocalPort 8080 -State Listen
```

不要直接结束不认识的系统或其他项目进程。

### 5. 浏览器没有聊天页面

如果 `/chat` 无法打开，先确认审核脚本输出的实际端口；`8080` 被占用时地址应改为 `18080`。

### 6. 一键启动提示项目自带 JDK 21 不存在

检查下面文件是否存在：

```text
F:\HaoChat\.tools\jdk21-home.txt
```

以及该文件指向目录中的：

```text
bin\java.exe
```

如果被安全软件或清理工具删除，需要重新安装或恢复 JDK 21。

## 九 使用 IntelliJ IDEA 运行

### 1. 打开项目

1. 打开 IntelliJ IDEA。
2. 点击 `Open`。
3. 选择整个目录 `F:\HaoChat`。
4. 允许 IDEA 载入 Maven 项目。
5. Project SDK 选择 `F:\HaoChat\.tools\jdk21-extracted\jdk-21.0.13.1+2`。

### 2. 先启动依赖

在 IDEA Terminal 中运行：

```powershell
docker compose up -d --wait
```

### 3. 运行应用

打开：

```text
src/main/java/com/haochat/HaoChatApplication.java
```

点击类左侧绿色三角，选择 Run。

如果 8080 被占用，在 Run Configuration 的 Program arguments 中填写：

```text
--server.port=18080
```

### 4. 运行全部测试

在 IDEA 的 Maven 工具窗口中运行：

```text
Lifecycle > verify
```

或者在 Terminal 中运行：

```powershell
.\mvnw.cmd verify
```

## 十 数据保留说明

下面的停止命令只停止容器，不删除数据：

```powershell
docker compose stop
```

`docker compose down` 会删除容器和网络，但默认保留命名数据卷。

不要随意执行带 `-v` 的删除命令。它会删除本地 PostgreSQL 和 Redis 数据，只有在明确需要重建本地环境并确认数据可删除时才能使用。

## 十一 推荐的日常操作顺序

1. 开机并登录 Windows。
2. 等 Docker Desktop 启动完成。
3. 执行一键启动命令。
4. 确认测试为 `BUILD SUCCESS`。
5. 确认健康检查为 `UP`。
6. 按 WorkBuddy 报告和本批交接单进行审核。
7. 审核结束后执行停止命令。

完整自动编排和用户审核流程见：

```text
F:\HaoChat\docs\HAOCHAT_AUTOMATION_AND_USER_REVIEW.md
```

