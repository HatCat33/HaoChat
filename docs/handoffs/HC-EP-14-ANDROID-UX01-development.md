# HC-EP-14-ANDROID-UX01 开发交接单

## 交付标识

- 需求名称：Android 会话与通讯录体验闭环
- 需求版本：UX01
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-05（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、自动化、Lint、Debug/Release 构建和文档闭环完成；用户于 2026-12-05 确认本轮验收完成；未提交、未推送、未发布生产

## 实现范围

- 通讯录增加姓名、账号、工号搜索、空结果状态、本人标记和停用状态；输入 300ms 防抖后调用服务端目录检索，避免客户端首屏最多 200 人时漏检；只有其他活动成员可发起单聊。
- 联系人已有单聊时直接打开；否则调用现有 `POST /api/v1/messaging/conversations` 由服务端幂等创建，再进入真实聊天页，不生成本地假会话。
- 单聊和群聊列表增加个人偏好菜单，可切换置顶和免打扰；请求保留现有草稿字段，避免覆盖 Web 或其他客户端草稿。
- 会话行同时展示内部群、置顶、免打扰、未读、最新内容和时间；排序与筛选逻辑继续由独立展示层函数承载。
- Debug 默认 API 地址从本机局域网地址恢复为 `http://10.0.2.2:8080/`；真机联调使用未提交的 Gradle 参数覆盖。
- Android Studio Java 工具链固定为 21；构建采用受限 JVM、最多 4 workers、非并行和进程内 Kotlin 编译，降低 Windows commit 紧张时的崩溃风险。
- 网络层补充可注入的会话存储和 HTTP 客户端测试边界；正式运行仍使用 Android Keystore 加密会话与原有超时配置。接口契约测试覆盖创建单聊、偏好更新保留草稿和目录关键词编码，不连接真实服务或读取真实凭据。
- 运行指南补充 Android Studio 真机地址配置及 WorkManager 合并权限说明；兼容矩阵补充服务端通讯录和无系统联系人权限边界。

明确未实现：本需求不新增服务端接口或迁移；不导入手机联系人；不进入 Windows、iOS 真机构建、音视频、生产签名或发布。参考图只用于信息层级和交互方向，没有复制第三方品牌、账号、人物或素材。

关键变更：`clients/android/app`、`clients/android/gradle.properties`、`clients/android/settings.gradle.kts`、Android 运行/兼容文档及本需求验收单。

## 权限与数据

- 通讯录仍由服务端按登录令牌绑定的租户与成员字段权限返回；客户端不请求系统通讯录权限，也不能跨租户检索。
- 打开单聊、置顶和免打扰均复用现有受认证接口；服务端继续验证会话成员身份和租户范围。
- 置顶、免打扰和草稿是当前用户的个人偏好，不修改对方或群成员状态；无高风险操作和新增审计事件。
- 文件权限、票据、Access Token、Keystore 会话和数据备份边界均未改变。
- 合并 Manifest 除 INTERNET/POST_NOTIFICATIONS 外包含 WorkManager 引入的 WAKE_LOCK、ACCESS_NETWORK_STATE、RECEIVE_BOOT_COMPLETED、FOREGROUND_SERVICE 和签名级动态广播权限；没有存储、位置、相机、麦克风或系统通讯录权限。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 定向单元测试与编译 | `gradlew.bat testDebugUnitTest compileDebugKotlin --no-daemon --no-parallel`；`gradlew.bat :app:testDebugUnitTest --tests com.haochat.mobile.network.HaoChatApiContractTest --no-daemon --no-parallel` | PASS；展示层测试与 4 项接口契约测试通过 | `clients/android/app/build/test-results/testDebugUnitTest/` |
| Android 完整门槛 | `gradlew.bat test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel` | PASS；6 分 43 秒；105 tasks | Gradle 终端记录及 `clients/android/*/build/` |
| 自动化统计 | 汇总 `TEST-*.xml` | PASS；19 项，0 失败、0 错误、0 跳过 | `clients/android/app/build/test-results/`、`clients/android/core-sync/build/test-results/` |
| Lint | 解析 `lint-results-debug.xml` | PASS；0 错误，13 个非阻断警告 | `clients/android/app/build/reports/lint-results-debug.html` |
| Debug APK | SHA-256 与生成 BuildConfig | 18,760,768 字节；`6DD7B728BE4FB7E312580F15C303FED826AC171DF8CE2B21339A368D185D1B05`；默认 API 为 `10.0.2.2` | `clients/android/app/build/outputs/apk/debug/app-debug.apk`（产物不提交） |
| Release 边界 | SHA-256、BuildConfig 与构建配置 | 未签名，1,506,822 字节；`A2F1993D177F1CEC9BC5B16988833D0DD81EE472C34BF667A42580316BEB0CA1`；固定 `https://invalid.local/`、拒绝明文 | `clients/android/app/build/outputs/apk/release/app-release-unsigned.apk`（产物不提交） |
| 权限清单 | 检查 merged manifest | PASS；只有声明的网络/通知与 WorkManager 非危险权限，无敏感硬件/联系人/存储权限 | `clients/android/app/build/intermediates/merged_manifests/` |
| 空白与忽略规则 | `git diff --check`、`git check-ignore -v` | PASS；崩溃日志、Gradle/build、`local.properties` 均被忽略 | 仓库命令输出 |
| 人工运行 | `adb devices -l` | 本轮交接时无连接设备，未宣称 UX01 人工运行通过 | 待 WorkBuddy 或后续 AVD 复验 |

## 部署、迁移与回滚

- 配置变化：Debug 默认地址恢复为模拟器宿主机；真机地址仅使用 `HAOCHAT_API_BASE_URL` Gradle 属性临时覆盖。Release 配置不变。
- 数据迁移：无。服务端 API 与数据库结构均未修改。
- 向后兼容：最低 API 26、目标 API 35、包名和版本号不变；新客户端只调用已有 `/api/v1` 契约。
- 回滚：撤销本需求 Android 与文档变更或卸载测试 APK；不会删除服务端会话或消息。系统“另存为”文件不会随卸载删除。
- 预期停机或影响：无；未部署、未发布。

## 已知风险

- UX01 新界面尚需在状态正常的 AVD/真机人工验证：通讯录搜索、从联系人打开/创建单聊、置顶与免打扰切换及失败提示。
- API 26–34 仍无真实设备运行证据；不能用 API 35 或构建兼容替代。
- Lint 12 个警告包含目标 SDK/依赖新版本提示、API 33 常量静态分析和 KTX 建议；无错误，但升级需单独评估兼容与依赖风险。
- Android 源码仍是未跟踪目录。下一次用户授权 Git 提交时必须把源代码、Wrapper 和文档纳入版本控制，同时确认 build、APK、日志、缓存和 `local.properties` 未进入暂存区。
- NVD 官方接口仍判定当前 Key 无效，依赖 CVE 审计保持外部 `BLOCKED`；不得宣称生产安全候选。

需要验收方重点验证：真实后端数据下的联系人发起单聊、偏好持久化与跨端草稿不丢失；无设备时本交接不把自动化构建扩写为人工 UI 通过。
