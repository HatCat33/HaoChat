# HC-EP-14-ANDROID-UX11 开发交接单

## 交付标识

- 需求名称：Android 聊天会话状态栏
- 需求版本：UX11
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 聊天顶部统一显示单聊/内部群、群成员数、实时/补偿状态和当前消息数量。
- 输入区拆分为可滚动协作动作条及文本发送行，保留回复和提及摘要。
- 文件、重要消息、群提及和发送行为继续复用既有流程。

## 权限、兼容与回滚

- 状态栏只展示当前会话与本地同步引擎已有信息，不伪造在线成员或已读状态。
- 文件发送继续校验大小、类型及服务端文件权限；提及仍受群成员范围限制。
- 无接口、数据库、依赖或配置变化；回滚 UX11 Android 文件和文档即可。

## 验证记录

- UX11 聊天展示回归（4 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.ChatPresentationTest' :app:compileDebugKotlin`，
  用时约 1 分 58 秒；仅有既有定位兼容 API 弃用提示，无失败。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
