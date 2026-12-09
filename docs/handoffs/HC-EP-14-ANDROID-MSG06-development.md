# HC-EP-14-ANDROID-MSG06 开发交接单

## 交付标识

- 需求名称：Android 群成员提及
- 需求版本：MSG06
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-05（Asia/Shanghai）
- 状态：实现并纳入 MSG04–MSG06 批次定向验证；等待 05:00 统一全量回归；未提交、未推送、未发布生产

## 实现范围

- 进入群聊并行读取可靠消息与当前用户可见成员；失败不伪造候选。
- 提及选择器排除本人，支持显示名/账号搜索、多选、清空和 OWNER/ADMIN 优先排序。
- 输入区显示已选摘要；群消息只携带明确选择的用户 ID，`mentionAll` 固定为 false。
- 失败保留选择；成功仅清除当次未变化的选择；关闭/切换会话清理成员与临时状态。
- 接收模型保留 `mentionedUserIds` 和 `mentionAll`，不改变 sequence 或补偿游标。

## 权限、迁移与回滚

- 成员可见性、成员资格和提及权限继续由服务端校验；客户端不开放普通成员绕过策略的 @全体。
- 无服务端接口、数据库、配置或 Android 权限变化，无迁移、无停机。
- 回滚 Android MSG06 代码、测试和文档即可；既有消息和通知数据不删除。

## 验证记录

- `HaoChatApiContractTest`：PASS；覆盖成员读取、选定 ID 与 `mentionAll=false`。
- `MentionPresentationTest`：PASS；覆盖排除本人、名称/账号搜索、角色排序和摘要。
- `:app:compileDebugKotlin`：PASS。
- MSG04–MSG06 批次门槛：2026-12-05 22:18，1 分 37 秒，PASS。
