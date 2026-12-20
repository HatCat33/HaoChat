# HC-NIGHT-20261211-ANDROID-MEDIA-COLLAB-UX367-UX414 开发交接单

## 交付标识

- 需求名称：Android 图片消息与高级消息操作闭环
- 需求版本：v1.0，UX367–UX414
- Git 分支：`master`
- 基线 Commit/hash：`e023a3eab0e9688b927306e24fddadf660681324`；本批工作区未提交
- 交接时间：2026-12-11 20:30（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：聊天工具把系统相册、系统相机和普通文件分成独立入口；读取后先显示名称、类型、大小和图片身份，再由用户确认上传；上传期间防重复提交，失败保留待发送内容供重试。
- 已实现：图片继续复用受控文件上传和文件消息契约；消息卡按 `PREVIEW` 权限加载内存缩略图，保留安全预览和另存为入口，不创建新的公开文件路径。
- 已实现：文本消息复制；消息多选、2–50 条选择约束、选中态、取消及合并转发；合并转发复用服务端 `MERGED` 契约并保留服务端源/目标成员校验和审计。
- 已实现：OpenAPI 补齐 `/message-forwards` 的 SINGLE/MERGED 请求响应、数量限制和权限语义。
- 明确未实现：短视频、语音消息、音视频通话、外部分享、删除本人视图、Windows/iOS、生产发布。
- 关键设计决定：相机通过系统 `TakePicture` 契约和非导出的 FileProvider 写入 `cacheDir/captures`；图片缩略图按权限下载到内存并用 Android SDK 解码，不引入新图像依赖；原始图片字节只存在待发送页面状态，取消即释放。
- 变更模块：Android `MainViewModel`、网络契约、聊天页面/组件、文件传输辅助、FileProvider 白名单、展示与网络测试；服务端仅增加既有合并转发的回归测试和 OpenAPI 文档，无产品 Java 行为或数据库变更。

## 权限与数据

- 受影响角色和数据范围：已登录且属于源/目标单聊或群聊的企业成员。
- 服务端授权点：文件上传、文件消息发送、`SecureFileAccess.Permission.FORWARD`、源会话成员资格、每条源消息所属关系和目标会话成员资格均沿用服务端校验。
- 文件权限：缩略图和打开预览都必须具备 `PREVIEW`；另存为必须具备 `DOWNLOAD`；合并转发文件只产生“需在原会话按权限访问”的安全摘要，不复制文件访问权。
- 多租户隔离：客户端不持有跨租户目录；服务端查询继续包含 `tenant_id` 和会话范围，非成员请求在反向测试中保持不可见。
- 审计事件：合并转发沿用 `MESSAGE_FORWARDED`，记录源/目标类型、模式和数量，不记录完整正文或文件内容。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| Android 全量单元测试 | `gradlew test` | PASS：app 211 项、core-sync 11 项，0 失败/错误/跳过 | `F:\HaoChat-LocalData\test-results\ux367-ux414\android-test-lint.log` |
| Android Lint | `gradlew lintDebug` | PASS：0 Error；既有 10 条上游版本提示纳入精确计数基线 | `F:\HaoChat-LocalData\test-results\ux367-ux414\android-lint-final.log` |
| 服务端合并转发集成 | `mvnw.cmd -B -Dtest=MessageCollaborationApiTest test` | PASS：3 项；源成员反向、顺序、摘要和审计覆盖 | `F:\HaoChat-LocalData\logs\codex-20261211-media-collab\iteration.log` |
| Android 安全闸门 | `Invoke-HaoChatAndroidQualityGates.ps1` | PASS：6/6；Manifest、敏感日志、缓存/FileProvider、验收资料均通过 | `F:\HaoChat-LocalData\test-results\ux367-ux414-quality-gates-final3` |
| 空白检查 | `git diff --check` | PASS，仅 Windows LF/CRLF 提示 | Git 工作区 |

## 部署、迁移与回滚

- 配置变化：无；Debug API 地址、身份和服务端配置不变。
- 数据迁移步骤：无 Flyway 或数据库结构变化。
- 向后兼容：逐条转发仍调用同一方法并发送 `SINGLE`；旧服务端契约已支持 `MERGED`；旧消息和文件数据无需转换。
- 回滚步骤：回退本交接单列出的 Android、OpenAPI、测试及质量脚本变更；不删除已经正常发送的文件消息或合并摘要。
- 预期停机或影响：无服务端停机需求；本批未部署。

## 已知风险

- 本轮按用户要求未打包或安装 APK，尚未生成模拟器视觉截图；需要下一次用户要求构建/安装时验证系统相册、系统相机、图片缩略图、失败重试和合并转发交互。
- 图片当前沿用安全文件 10 MB 上限和支持的 PNG/JPEG/GIF/WebP 类型；尚未新增客户端压缩或 EXIF 清理，服务端仍以签名和媒体类型为权威。
- Android API 26–33、TalkBack 人工听读和 NVD 新鲜 CVE 审计仍是既有生产候选前风险，不因本批 PASS 自动关闭。
- 需要验收方重点验证：权限不足时缩略图不加载、撤回消息不能选择、50 条上限、非源会话成员不能合并转发、相机临时文件仅位于 cache 目录。
