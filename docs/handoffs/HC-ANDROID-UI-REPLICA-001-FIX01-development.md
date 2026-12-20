# HC-ANDROID-UI-REPLICA-001-FIX01 开发交接

## 原失败

- 报告：`docs/reports/HC-ANDROID-UI-REPLICA-001-ACCEPTANCE-2026-12-12.md`
- 缺陷：`DEF-01-01`，电话图标错误绑定 `openCurrentChatMessageDiscovery`，造成视觉语义与实际行为不一致。

## 修复

- 通话入口改为明确不可用反馈，不再打开消息发现页面。
- TalkBack 描述由“发起通话”改为“通话暂不可用”。
- 抽取通话、语音、表情占位提示展示逻辑，避免再次错误绑定业务导航。
- 新增 `ChatUnavailableActionPresentationTest` 回归语义和提示。

## 验证与证据

- 日志统一位于 `F:\HaoChat-LocalData\iterations\2026-12-12-ui-replica-fix01`。
- 未修改原验收报告，未生成 APK，未提交、推送或发布。
