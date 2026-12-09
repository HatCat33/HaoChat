# HC-EP-12 开发交接单

## 交付标识

- 需求名称：客户端共享同步核心与 Android 移动端底座
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-04（Asia/Shanghai）
- 当前状态：开发完成、自测通过，等待 WorkBuddy 独立验收；未提交、未推送、未发布生产

## 实现范围

- 新增原生 Android 多模块工程：`app` 承载平台、安全、网络和 Compose UI，`core-sync` 承载平台无关的游标同步与重连退避。
- 登录携带稳定设备身份；服务端返回 `DEVICE_VERIFICATION_REQUIRED` 时创建新设备挑战并进入 6 位验证码流程。
- Access/Refresh Token 由 Android Keystore AES-GCM 密钥加密保存；退出登录清除本机密文。
- 401 刷新使用互斥单飞和“被拒绝 Access Token”复核，避免并发请求重复轮换一次性 Refresh Token。
- 会话、群聊和组织通讯录接入真实 `/api/v1` 接口；单聊支持历史增量读取、文本发送和已读推进。
- WebSocket 只携带 60 秒一次性票据；指数重连后按最后序号 REST 补偿、排序和去重。
- Compose 提供登录、设备验证、会话分类、企业协作底部导航、通讯录、工作台入口、个人与单聊页，并适配系统深浅色。

明确未实现：本交付不包含图片/文件主流程、系统通知、完整群聊页、后台保活、Windows、音视频和生产发布；相邻移动端聊天/文件能力进入 EP-13。

## 验证记录

| 检查项 | 结果 |
|---|---|
| `gradlew.bat test assembleDebug` | PASS，`BUILD SUCCESSFUL` |
| 同步核心测试 | PASS，覆盖乱序排序、重复覆盖、游标保持和退避封顶/复位 |
| APK | `app-debug.apk`，18,062,146 字节；包名 `com.haochat.mobile`，minSdk 26，targetSdk 35 |
| Manifest | 仅声明 Internet 权限；生产默认拒绝明文流量，调试版仅为本地联调开放 |
| AVD 运行尝试 | 环境 BLOCKED：`Pixel_2_API_35` 冷启动后持续 `adb offline`，已停止进程；未声称安装/首屏通过 |

## 验收重点

- 用状态正常的 API 35 AVD 或 Android 设备安装 APK，复验首屏、首次可信设备登录、第二台设备挑战和退出登录。
- 服务端关闭/恢复期间观察“正在恢复连接”，恢复后确认选中会话按游标补拉且不重复。
- 并发触发多接口 401，确认服务端只发生一次有效 Refresh Token 轮换。
- 检查本机偏好不得出现明文 Access/Refresh Token，日志不得出现凭据、密码或消息正文。
- 本地 NVD Key 已安全载入并被官方接口判定无效，依赖 CVE 结论仍为外部 `BLOCKED`，不影响本地 APK 开发但阻止生产候选声明。

## 回滚

EP-12 未新增服务端迁移或 API。撤销 `clients/android/` 及本次 Android 文档即可回滚；设备上卸载 `com.haochat.mobile` 会移除其本机密钥和密文。
