# HaoChat 测试手机跨网络联调

适用 HC-EVE-20261220-CONNECT。以下操作由获准的测试环境操作员在 CMD 执行。只允许隔离测试企业、合成用户、独立存储和测试凭据。公网服务可被其他人访问，第三方会处理流量。不得使用真实聊天、公司文件和生产账号。普通 HTTP 隧道不承载 WebRTC UDP 中继。

## 1. 先确认测试实例

先完成隔离测试企业初始化并停止旧实例。核对数据库、Redis、文件与密钥均指向专用测试环境。仅给本次服务端进程设置以下配置，启动方式沿用既有开发运行说明。不要把测试开关写入生产或私有化部署模板。

```cmd
cd /d F:\HaoChat
set SERVER_ADDRESS=127.0.0.1
set HAOCHAT_ENVIRONMENT=test
set HAOCHAT_TEST_TUNNEL_ENABLED=true
set HAOCHAT_BOOTSTRAP_ENABLED=false
set HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED=false
set HAOCHAT_LOCAL_REVIEW_VERIFICATION_CODE_ENABLED=false
set HAOCHAT_RATE_LIMIT_ENABLED=true
```

不得设置测试审核码回显。共享网关后 API 的源地址可能相同，应监测 429，不能关闭限流。仅准备了本机开发实例的联调路径，端口可选 8080 或 18080。私有 Compose 默认不允许测试隧道，不要为了通过检查修改生产实例。

## 2. 使用原有 ngrok 工具

需 Node 22 和原先已配置账号的 `F:\ragagent-main\ngrok\ngrok.exe`。可用 HAOCHAT_NGROK_EXE 指向受信任的其他绝对路径。先核对账号是否允许使用、其他项目是否正在使用该域名。脚本不复制、读取或写入账号配置内容。

```cmd
cd /d F:\HaoChat
tools\local\HaoChat-Tunnel.cmd check 8080
```

无参数也只检查本地配置及服务。返回 0 仅表示本地满足条件，1 表示未就绪，2 表示参数不支持或取消。检查通过不证明外网或账号可用。

在确认允许向公网公开移动测试接口后，操作员才可执行下一条命令。

```cmd
tools\local\HaoChat-Tunnel.cmd start 8080
```

交互输入 `OPEN 8080` 确认。入口只转发指定移动业务路径及聊天升级。支持文档目录的业务空间列表 GET，禁用空间管理、加入审批和邀请链接。请提前准备已加入测试企业的账号。默认丢弃浏览器 Origin、管理/运维、初始化和其他未列入的路径。仅允许 HTTPS 转发标记，禁止 HTTP 跳转和超过 11 MiB 的请求，不支持分块上传。代理每次新请求先复核本机标记，已有聊天连接每 15 秒共享一次复核，超时 4 秒或不合格时断开。紧急关停请直接执行 stop。禁用 ngrok 本地请求检查。只向操作员显示 HTTPS 入口，不保存请求内容或原始代理日志。使用同一个 CMD 窗口输入 `status` 或 `stop`，结束后在 ngrok 控制台核对端点已下线。异常断电或强制关窗后也要核对。不得用按名称批量结束进程的方式关闭。

## 3. 在 Android Debug 连接

退出当前账号，登录页选择服务器设置。核对完整域名并输入 HTTPS 根地址。测试成功后一分钟内再次确认切换。客户端重新打开登录页，不自动迁移登录凭据。使用测试账号验证两台设备的单聊、群聊、离线回拉和小文件，核对 WebSocket 连接。服务端 API 短期票据不可记录。默认构建地址可在设置中恢复，若为 HTTP 则仅限隔离开发网络。Release 禁止此入口。

设备标识、工作区和语音缓存使用服务地址分区，切换版本号防止旧请求写回。原本机默认地址继续使用旧路径，已更换构建地址的存量无来源会话需重新认证。未使用设备进行本批视觉验证。测试地址不得指向未经核验的第三方。

## 4. 回退

用 stop 停止专属进程。撤销临时域名与测试会话，关闭 HAOCHAT_TEST_TUNNEL_ENABLED 并重启测试实例。核验 check 拒绝转发，客户端退出并恢复默认地址。回滚客户端前先退出登录，避免旧客户端读取缺少来源隔离的会话。无数据库迁移。
