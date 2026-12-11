# HC-DAY-20261210-ANDROID-NAVIGATION-BADGES-UX259-UX270 开发交接单

## 交付标识

- 需求名称：Android 主导航真实徽标与状态语义
- 需求版本：v1.0（UX259–UX270）
- Git 分支：`master`
- Commit/hash：`b8ecb20284bd08456c803a5fe91bdd749287bbb0`（工作区增量，未提交、未推送）
- 交接时间：2026-12-10 03:25（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：消息徽标汇总单聊与群聊真实未读，负值按 0，99 以上显示 `99+`。
- 已实现：工作台徽标只汇总 `PENDING` 审批和未确认公告。
- 已实现：通讯录与我的无虚假徽标；手机悬浮底栏和宽屏导航侧栏共用同一模型。
- 已实现：导航读屏说明包含栏目、选中状态和真实待处理数量。
- 明确未实现：会议、通话、第五栏目、系统桌面角标权限或参考产品专有入口。
- 关键设计决定：免打扰不抹除真实未读；徽标只做本地已加载数据汇总，不改变服务端未读游标。
- 变更文件/模块：`HaoChatDesignSystem.kt`、`HaoChatApp.kt`、`HomeNavigationBadgeTest.kt`。

## 权限与数据

- 服务端权限、租户、未读游标、审批与公告状态：未修改。
- 数据口径：仅使用当前服务端返回的会话、群、审批和公告数据。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 初次定向编译 | 新导航徽标测试 | FAIL；缺少 `Badge/BadgedBox` 显式导入 | `F:\HaoChat-LocalData\logs\codex-20261210-mobile-iteration\ux259-ux270-targeted-tests.log` |
| 第二次定向编译 | 补导入后重跑 | FAIL；测试辅助参数 `Int/Long` 不一致 | `...\ux259-ux270-targeted-tests-rerun.log`、`...rerun2.log` |
| 最终定向测试 | 修正测试类型后重跑 | PASS | `...\ux259-ux270-targeted-tests-rerun3.log` |
| Android 全量单元测试 | `:app:testDebugUnitTest :core-sync:test` | PASS | `...\ux259-ux270-full-tests.log` |
| Android Lint | `:app:lintDebug` | PASS；0 Error | `...\ux259-ux270-lint.log` |
| 空白检查 | `git diff --check` | PASS；仅 LF/CRLF 提示 | `...\ux259-ux270-diff-check-final.log` |

## 部署、迁移与回滚

- 配置、API、数据库、权限和迁移：无变化。
- 回滚步骤：回退导航徽标模型、组件参数、测试与本批文档。
- 发布：未打包、未部署、未发布。

## 已知风险

- 尚未由 WorkBuddy 独立验收；超长数字已视觉封顶但读屏仍朗读真实计数。
- 最终设备验收需关注 2.0 字体下徽标与标签是否拥挤。
