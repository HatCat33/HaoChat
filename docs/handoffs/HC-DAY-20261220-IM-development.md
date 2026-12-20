# HC-DAY-20261220-IM 开发交接单

## 交付标识

- 2026-12-20 16:32 北京时间，开发者 Codex，需求 V1.2.0 MSG-006，接续 HC-IM-HISTORY-039，另处理上批独验 OBS-01。批次条件见 docs/acceptance/HC-DAY-20261220-IM.md。
- master / e023a3e 加开工 439 项累计变更。本批开发自测完成，待独立验收。未获生产批准。
- 证据目录 `F:\HaoChat-LocalData\iterations\2026-12-20-im`。对照上批交付 1,108 个文件，新增其独验报告，另有 22 个 Android 文件哈希已变，来源未确认。本轮以 1,109 个实际文件为准，保留这些差异。

## 实现范围

- HC-IM-HISTORY-048 在 HistoryFind 和 MessageHistoryScreen 中按原文偏移高亮可见发送人和文字，按消息计数。查找使用独立列表位置，清空和退出可回到阅读位置。支持键盘、清空、上下循环及读屏计数提示。只查当前最多 61 条，未扩展服务端搜索。
- HC-IM-REPLY-050 在 MessageHistory 内存窗口内记录最近 16 个引用来源 ID。跳转来源取点击的那一行，可能与页面定位点不同。返回重走原上下文请求，失败允许重试或继续返回。顶栏可直接关闭，退回原消息入口清空引用路径。加载中按返回直接关闭页面。未增加本地历史存储。
- HC-WEB-READY-049 在 Test-HaoChatAdminBrowser.mjs 中以 150 毫秒合成延迟覆盖原固定等待边界。组织目录打开和重置时每 50 毫秒检查内容与两名合成成员，最多 30 次，虚拟时间预算 5 秒。管理页产品逻辑未改。

## 权限与数据

仅当前登录用户可见的单聊或群聊。上下文请求复用既有 DirectMessaging 与 Group 服务的身份、租户、会话和消息授权。无新增接口、错误码、审计事件、文件动作或依赖。引用路径不缓存正文。撤回正文不进入高亮，不触发自动已读。服务端权限反向检查未在本批重跑。

## 验证记录

| 检查 | 方法 | 开发自测 | 外置证据 |
|---|---|---|---|
| 查找定向 | Gradle 离线 testDebugUnitTest 过滤 HistoryFindTest、MessageHistoryTest、HistoryNavigationTest | 12 项通过 | history-01.log、history-xml |
| Android 阶段回归 | gradlew.bat --offline :app:testDebugUnitTest :app:lintDebug | 762 项通过，Lint 0 错误、10 警告 | android-verified.log、android-xml、lint-results-debug.xml |
| Web 本机隔离 | node --test tools/review/Test-HaoChatAdminBrowser.mjs，设置 HAOCHAT_TEST_BROWSER_TEMP 为外置临时目录 | 两轮各 8 项通过 | browser.log、browser-repeat.log |
| 负对照 | 外置副本仅替换合成成员 Beta 并运行 directory | 按预期触发 directory-ready-timeout | negative.mjs、negative.log |

首轮 android-close.log 中新测试使用序号从 1 开始的首页错误期待可向前翻，762 项中该项失败。保留首页不可前翻断言，另构造中间页验证两个方向。未改变产品翻页判断。首轮另有 Gradle 元空间告警，复跑仅对本次进程调整内存。

中间回归 android-final.log 单测已通过，Lint 新增两处 FrequentlyChangingValue 警告。去掉组合阶段对滚动位置的读取，由 LaunchedEffect 在进入查找或清空查询时同步位置，最终核验见 android-verified.log。

## 部署、迁移与回滚

无需配置、迁移或停机，数据库沿用 V44。仅客户端与测试代码变化。可从仓库根目录运行外置 `python -B -X utf8 F:\HaoChat-LocalData\iterations\2026-12-20-im\verify.py` 核对交付时清单。后续新增验收报告会使清单变化，须另核对。回滚前按 delta.csv 验证当前哈希等于 after，若不同须人工合并。按 baseline.zip 中对应路径逐项恢复本批修改，新增项确认无后续改动后单独撤出。同步核对 external 下的外部计划备份。保留历史验收及后续审核。代码回滚后复跑相关测试。仅做内存模拟，未回退工作区。

## 已知风险与独验重点

- 设备安装与截图未授权。请在获授权后优先用模拟器检验大字、窄屏、软键盘、读屏、长消息查找后的滚动位置、连续引用、切换会话与断网恢复。JVM 单测不证明真实渲染。
- 建议独验复查权限变化后不可见的引用、非定位行发起的引用、分页及连续返回、超过 16 层时回到原消息，以及浏览器合成延迟。OBS-01 的独立复验由 WorkBuddy 维护。
- 本批未改服务端及 core-sync，未执行对应回归、设备端到端、新鲜 NVD 或 Release DEX 检查。未连接生产服务。



