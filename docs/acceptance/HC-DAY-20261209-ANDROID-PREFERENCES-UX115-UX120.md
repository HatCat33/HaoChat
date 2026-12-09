# HC-DAY-20261209-ANDROID-PREFERENCES-UX115-UX120 合并验收单

## 目标

统一 Android 本机偏好写入为 AndroidX KTX `edit`，保持异步 `apply` 语义和现有安全边界，关闭剩余可安全处理的 6 个 `UseKtx` Lint 警告。

## 验收范围

- UX115：设备 ID 首次生成写入使用 KTX edit，ID 格式和懒加载行为不变。
- UX116：通知权限“已请求”标记使用 KTX edit，仍在启动权限请求前写入。
- UX117：通知去重 ID 集合使用 KTX edit，仍限制最近 200 个。
- UX118：加密会话 ciphertext/IV 的成对写入和 clear 使用 KTX edit，仍使用异步 apply。
- UX119：主题偏好写入使用 KTX edit，状态更新顺序保持先持久化调用后更新 Compose 状态。
- UX120：自动化、Lint、Debug 构建、API 35 冷启动与交接形成闭环。

## 验收条件

1. 生产 Kotlin 源码不再出现 `SharedPreferences.edit()` 链式写法。
2. 所有迁移点使用 `androidx.core.content.edit` 且不启用 `commit=true`，保持原异步语义。
3. 会话 ciphertext 和 IV 仍在同一个 editor lambda 中写入；clear 仍清空同一偏好文件。
4. Android app 和 core-sync 测试无新增失败；Lint 0 Error，`UseKtx` 从 6 降为 0。
5. 最新 Debug 包在 API 35 模拟器冷启动，空登录页可见，HaoChat 无 FATAL/ANR。
6. 本批不修改偏好文件名、Key、加密算法、通知内容、权限声明或业务数据。
7. 不新增服务端接口、迁移、Git 提交、推送或生产发布。

## 回滚

回退五个 Kotlin 文件的 KTX edit 迁移即可；偏好 Key 与数据格式不变，无数据迁移或清理要求。
