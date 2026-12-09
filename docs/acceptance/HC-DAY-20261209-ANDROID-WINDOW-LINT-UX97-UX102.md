# HC-DAY-20261209-ANDROID-WINDOW-LINT-UX97-UX102 合并验收单

## 目标

使用 Compose 实际窗口容器尺寸驱动主页导航、会话标签和消息气泡布局，并减少聊天滚动产生的无意义重组；显式锁定 Android 13 通知权限调用边界，关闭当前可安全处理的运行正确性与性能 Lint 警告。

## 验收范围

- UX97：主页底部导航/宽屏侧栏由当前窗口容器宽度决定，不再依赖 `Configuration.screenWidthDp`。
- UX98：会话标签显示数量由同一容器宽度来源决定，600dp 临界行为保持不变。
- UX99：聊天消息气泡宽度由实际窗口容器宽度决定，小屏/宽屏算法与既有上限保持不变。
- UX100：“回到最新”只在首个可见项越过阈值时更新组合状态，不直接在组合期间读取高频滚动值。
- UX101：Android 13+ 通知权限启动器只在显式 API 33 平台保护内调用；API 26–32 不触发新权限请求。
- UX102：相关单元测试、Lint、API 35 登录页结构/稳定性证据和开发交接形成闭环。

## 验收条件

1. `HaoChatApp.kt` 不再读取 `LocalConfiguration.current.screenWidthDp`。
2. 主页导航、会话标签和消息气泡继续使用现有纯函数，600dp 临界值和宽度上限测试保持通过。
3. `FrequentlyChangingValue` Lint 不再指向消息列表的 `firstVisibleItemIndex` 组合读取。
4. 通知权限调用具备显式 `Build.VERSION.SDK_INT >= 33` 边界，`InlinedApi` Lint 不再出现。
5. Android app 与 `core-sync` 自动化无新增失败；Lint 为 0 Error，且上述 4 个警告关闭。
6. API 35 模拟器安装最新 Debug 包后，登录页 UI 层级非空，HaoChat 进程存活且无产品 FATAL/ANR。
7. 本批不登录、不请求通知权限、不发送消息、不修改服务端业务数据。
8. 不新增服务端接口、权限、迁移、生产签名、Git 提交、推送或生产发布。

## 回滚

本批无服务端或数据迁移。可回退窗口容器宽度适配、滚动派生状态、通知权限平台保护、测试与文档；不影响本机已有加密会话或服务端数据。
