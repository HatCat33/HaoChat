# HC-EP-13 开发交接单

## 交付标识

- 需求名称：Android 聊天、受控文件与后台通知恢复
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-04（Asia/Shanghai）
- 状态：开发、自测、Debug/Release 构建和 Lint 通过；Pixel 3 API 35 AVD 核心聊天与恢复流程通过，等待 WorkBuddy 独立验收；未提交、未推送、未发布生产

## 实现范围

- 单聊与群聊共用有序游标核心，支持增量拉取、文本发送、已读推进、实时事件和断线补偿。
- 系统文件选择器只接受图片、PDF 和文本；内容采用流式 10 MB 上限，上传成功取得真实 fileId 后才创建文件消息。
- 文件卡片读取服务端元数据，只按 `PREVIEW`、`DOWNLOAD` 权限显示动作；每次动作先申请短时访问票据。
- 预览写入应用内部临时缓存并以一次性只读 URI 打开；下载通过 Android 系统“另存为”，由用户明确选择目标位置。
- 通知中心展示服务端通知并支持全部已读；Android 13+ 请求通知权限，锁屏通知不显示正文。
- WorkManager 每 15 分钟在有网络且存在加密会话时补拉未读；失败由系统指数退避，最多保留 200 个本机已提示 ID。
- Wrapper 固定 Gradle 9.6.0 官方 SHA-256；Release 开启 R8 与资源裁剪、拒绝明文流量且使用无效 API 占位，避免被误作生产包。

## 验证记录

| 检查项 | 结果 |
|---|---|
| `gradlew.bat test lintDebug assembleDebug assembleRelease` | PASS；最终可靠性加固后全量门槛耗时 6 分 13 秒，Android 13 项测试 0 失败/0 错误/0 跳过 |
| `gradlew.bat assembleRelease` | PASS；未配置发布签名，不得发布 |
| Android Lint | PASS；剩余提示为固定 SDK/依赖有新版及第三方 lint 兼容性，不含错误 |
| Debug APK | 最终可靠性加固后 `app/build/outputs/apk/debug/app-debug.apk`；23,504,355 字节；SHA-256 `F7958EA7B37828BAB457DFBF5090EF4B37AC56A6147678A7C0CA7F4844C5CD3C`；包名 `com.haochat.mobile`、版本 `0.1.0`、minSdk 26、targetSdk 35 |
| API 35 AVD | Pixel 3 完成登录、会话恢复、单聊/群聊收发、返回键、已读与摘要刷新、搜索、未读筛选、通知中心、断网保持和恢复补偿；最终应用 `FATAL EXCEPTION` 为 0 |
| 文件人工流程 | 文件接口、上传/预览/下载边界与系统入口已实现；本轮未在 AVD 完整人工走通预览和“另存为”，保持待验收 |

## 安全与平台边界

- Access Token 不写 URL；WebSocket 使用一次性票据。文件内容 URL 只有短时动作票据，同时仍需 Authorization。
- 应用禁止云备份与设备迁移会话数据；凭据由 Keystore AES-GCM 加密。
- Android 无法对所有外部预览应用强制禁止截图/录屏；服务端水印、审计和动作权限仍生效。强制安全窗口会影响所有界面，本次未擅自启用。
- WorkManager 不是即时推送通道，周期任务最短约 15 分钟且受系统省电策略影响；实时前台通知依赖 WebSocket，生产即时后台推送需后续接入受控推送服务。
- 文件选择读取移入后台线程；上传和预览各限制 10 MB，下载最多 100 MB 并直接流式写入系统选择的位置，失败时清理不完整文档；边界由 `copyLimited` 自动化覆盖。
- 有效 NVD 数据未更新：本地 Key 被 NVD 官方接口判定无效，依赖 CVE 审计仍为外部 BLOCKED。
- Pixel 8 API 35 的系统 Launcher、图形输出和无障碍根节点异常，记录为 AVD 环境问题；不把它作为产品失败或视觉通过证据。API 26–34 尚无本轮真机/AVD运行证据。

## 回滚

EP-13 不含服务端迁移。撤销 Android 客户端和本任务文档即可回滚；卸载应用会清理密钥、密文和内部预览缓存。通过系统“另存为”导出的用户文件不由卸载自动删除。
