# HC-DAY-20261209-ANDROID-COMPAT-RUNNER-UX121-UX126 合并验收单

## 目标

提高 Android API 26–35 兼容脚本的结论可信度，明确区分环境资源不足的 BLOCKED 与产品安装/启动/崩溃/无障碍问题的 FAIL，并用最新 Debug 包补齐 API 34 登录页证据。

## 验收范围

- UX121：兼容脚本输出逐 API JSON/CSV 摘要，包含 AVD、状态、阶段和详情。
- UX122：缺少 AVD、模拟器未启动或系统未完成启动记为 BLOCKED；安装失败、进程不存活、UI 层级持续为空、产品 FATAL/ANR 或 UI 审计失败记为 FAIL。
- UX123：UIAutomator 层级最多重试三次，仍为空时不得通过。
- UX124：可选 `-AuditAccessibility`，对每个 API 登录页执行 48dp、输入标签和密码语义审计。
- UX125：脚本退出码 0=全 PASS、1=存在 FAIL、2=只有 PASS/BLOCKED 且至少一个 BLOCKED。
- UX126：使用最新 Debug APK 在 API 34 ATD 执行安装、冷启动、PID、UI 层级、产品日志和基础无障碍审计；API 35 证据保持可追溯。

## 验收条件

1. PowerShell 语法和 `git diff --check` 通过。
2. API 34 有已配置 AVD 时产生 PASS 或真实 FAIL，不得因截图黑屏伪称视觉通过。
3. API 34 登录页 UI XML 非空，基础 UI 审计 0 issue，HaoChat 进程存活且无产品 FATAL/ANR。
4. 缺少 AVD 的 API 使用离线参数复验为 BLOCKED 并退出 2。
5. 人为提供无效 APK 或失败条件时不得降级为 BLOCKED。
6. 脚本只启动已存在 AVD，不下载镜像、不访问个人真机和其他应用。
7. 不登录、不输入凭据、不执行业务写操作。
8. 不新增服务端接口、权限、迁移、Git 提交、推送或生产发布。

## 回滚

回退兼容脚本、验收单、交接和证据即可；不影响 Android 应用或服务端数据。
