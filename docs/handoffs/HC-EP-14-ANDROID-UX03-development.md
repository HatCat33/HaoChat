# HC-EP-14-ANDROID-UX03 开发交接单

## 交付标识

- 需求名称：Android 聊天时间层级
- 需求版本：UX03
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-05（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、自动化、Lint、Debug/Release 构建和文档闭环完成；用户于 2026-12-05 确认本轮验收完成；未提交、未推送、未发布生产

## 实现范围

- 群聊顶部标题补充“内部群”标识，单聊保持原样。
- 新增纯展示函数，以服务端 sequence 排序识别消息的本地日期边界；同一天只产生一个日期标记。
- 日期标记支持今天、昨天、当年其他日期和跨年日期，无法解析的时间被安全忽略。
- 聊天气泡仍按既有反向列表、服务端顺序、发送者身份和权限逻辑展示；未修改消息同步或文件访问。
- 新增 JVM 测试覆盖乱序输入、同日多条、昨天和跨年边界。

参考图只用于群属性和日期信息层级，没有复制第三方品牌、账号、人物或素材。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 |
|---|---|---|
| 定向测试与编译 | `gradlew.bat :app:testDebugUnitTest :app:compileDebugKotlin --no-daemon --no-parallel` | PASS；首次测试按上海时区正确返回“昨天”，修正错误测试预期后 1 分 35 秒通过 |
| 日期边界测试 | `ChatPresentationTest` | PASS；覆盖 sequence 排序、同日去重、今天/昨天和跨年格式 |
| Android 完整门槛 | `gradlew.bat test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel` | PASS；新增无效时间回归后最终复跑 1 分 58 秒；105 tasks |
| 自动化统计 | 汇总 `TEST-*.xml` | PASS；23 项，0 失败、0 错误、0 跳过；包含无效消息时间安全忽略 |
| Lint | 解析 `lint-results-debug.xml` | PASS；0 错误，13 个非阻断警告 |
| Debug APK | SHA-256 与文件大小 | 18,736,619 字节；`CE2F2E065216600DF8986DDD0A181CCF3AB412C9D096D0D128CBA6C49428E9FF`（产物不提交） |
| Release 边界 | SHA-256 与文件大小 | 未签名，1,506,822 字节；`F5A719FB346D6B66DF3124DF3D9726AB939C8D9D89115549A986EBC9F0112BA0`（产物不提交、不得发布） |
| 服务端回归 | Java 21 `mvnw.cmd -B verify` | PASS；2026-12-05 13:52 完成，118 项，0 失败/0 错误/0 跳过，29 个迁移验证成功，`BUILD SUCCESS` |

## 部署、迁移与回滚

- 接口、数据库、权限和配置：无变化。
- 发布：无；Release 未签名且仍不可用于生产。
- 回滚：撤销 UX03 展示、测试及文档，不影响消息数据。

## 已知风险

- 最新 Debug APK 已在 Pixel 2 API 35 AVD 成功覆盖安装并启动，HaoChat 进程存活且日志无本应用 `FATAL EXCEPTION`；但截图再次出现系统级 `System UI isn't responding`，因此该 AVD 不能作为 UX03 视觉验收证据。日期分隔和群标识仍需在状态正常的 AVD/真机人工确认。
- API 26–34 仍待真实设备运行证据。
