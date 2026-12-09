# HC-EP-14-ANDROID-UX06 开发交接单

## 交付标识

- 需求名称：Android 工作通知收件箱
- 需求版本：UX06
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 通知中心新增未读及分类摘要、可见内容关键词检索、未读/已读分区。
- 全部/未读、业务分类与关键词可组合，结果在分区内按时间倒序。
- 搜索仅使用已显示标题、发送人和摘要，不匹配资源 ID 或隐藏正文。
- 通知点击继续复用现有审批、群聊、公告、文件和消息安全回跳。

## 权限、兼容与回滚

- 所有详情在打开时仍由服务端校验身份、租户、参与者和资源权限。
- 未知资源不猜测目标，只能标记已读；搜索不会扩大通知可见范围。
- 无服务端、数据库、依赖或配置变更；回滚 UX06 Android 文件和文档即可。

## 验证记录

- UX06 通知展示回归（7 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.NotificationPresentationTest' :app:compileDebugKotlin`。
  首次发现 UX05 图标镜像导入缺失导致编译失败，补齐明确导入后同范围重验成功，用时约 1 分 57 秒；仅有既有定位兼容 API 弃用提示。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
