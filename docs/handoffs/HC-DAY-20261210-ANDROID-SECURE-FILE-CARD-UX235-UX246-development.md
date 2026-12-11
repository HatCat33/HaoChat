# HC-DAY-20261210-ANDROID-SECURE-FILE-CARD-UX235-UX246 开发交接单

## 交付标识

- 需求名称：Android 聊天受控文件卡片深化
- 需求版本：v1.0（UX235–UX246）
- Git 分支：`master`
- Commit/hash：`b8ecb20284bd08456c803a5fe91bdd749287bbb0`（工作区增量，未提交、未推送）
- 交接时间：2026-12-10 02:35（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- 已实现：文件卡统一展示可信媒体类型、归一化大小、当前版本和受控访问状态。
- 已实现：安全预览与另存为动作完全由 `previewSupported`、`PREVIEW`、`DOWNLOAD` 决定。
- 已实现：同时具备两项权限时安全预览为主操作；仅下载时只显示另存为；无动作时不显示按钮。
- 已实现：加载中不推测权限；文件名最多两行；读屏标签只包含文件元信息与允许动作。
- 明确未实现：在线编辑、外部分享、公开链接、缩略图服务、水印或第三方文档能力。
- 关键设计决定：新增 `FileMessagePresentation` 纯展示模型，不改变文件 API、缓存或服务端动作授权。
- 变更文件/模块：`FileMessagePresentation.kt`、`ChatComponents.kt` 及测试。

## 权限与数据

- 服务端授权点：未修改；客户端只渲染服务端返回的动作集合。
- 文件权限：查看元数据、预览和下载继续分别控制；其他文件动作未暴露。
- 多租户隔离与审计：未修改。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| 文件展示定向测试 | `FileMessagePresentationTest`、`WorkspacePresentationTest` | PASS | `F:\HaoChat-LocalData\logs\codex-20261210-mobile-iteration\ux235-ux246-targeted-tests.log` |
| Android 全量单元测试 | `:app:testDebugUnitTest :core-sync:test` | PASS | `...\ux235-ux246-full-tests.log` |
| Android Lint | `:app:lintDebug` | PASS；0 Error | `...\ux235-ux246-lint.log` |
| 存储安全 | `Test-HaoChatAndroidStorageSecurity.ps1` | PASS；0 finding | `...\ux235-ux246-storage.log`、`F:\HaoChat-LocalData\test-results\ux235-ux246-storage` |
| 敏感信息/日志 | `Test-HaoChatAndroidSecretLogging.ps1` | PASS；0 finding | `...\ux235-ux246-secret.log`、`F:\HaoChat-LocalData\test-results\ux235-ux246-secret` |
| 空白检查 | `git diff --check` | PASS；仅 LF/CRLF 提示 | `...\ux235-ux246-diff-check.log` |

## 部署、迁移与回滚

- 配置、API、数据库、存储格式与迁移：无变化。
- 回滚步骤：回退文件卡组件、展示模型、测试与本批文档。
- 发布：未生成安装包、未部署、未发布。

## 已知风险

- 尚未由 WorkBuddy 独立验收；360dp 大字体下的最终按钮换行需设备集中验收。
- 不构成文件外发或生产发布批准。
