# HC-DAY-20261209-ANDROID-SECRET-LOG-GATE-UX145-UX150 开发交接单

## 交付标识

- 需求名称：Android 敏感信息与调试输出泄漏闸门
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：真实扫描、生成配置/DEX 边界及三类反向验证完成；未提交、未推送、未发布

## 实现范围

- UX145：扫描 Android 生产 Kotlin/Java 中的 Log、println、printStackTrace、System.out/err 和常见日志框架调用。
- UX146：扫描生产源码与 Gradle 配置中的私钥、AWS、Google、GitHub 和 OpenAI 风格高置信度密钥格式。
- UX147：核对 Debug 仍通过 `HAOCHAT_API_BASE_URL` 支持本机覆盖，Release 固定为无效 HTTPS 占位。
- UX148：核对生成的 Debug/Release BuildConfig 与 DEX 字符串；Release 不得包含模拟器或 localhost 地址。
- UX149：PASS/FAIL/BLOCKED 分别返回 0/1/2，并输出 summary 与 findings JSON。
- UX150：真实源码/配置/产物通过；合成 println、AWS 风格密钥和 Release localhost DEX 均正确失败。
- 本批不修改应用业务代码、日志实现、Gradle 配置、API 地址或产物，仅增加可执行审核闸门。

## 权限与数据

- 工具只读取 `clients/android/app/src/main`、Gradle 配置和本地生成的 BuildConfig/DEX。
- 不扫描测试凭据、不读取 `nvd_key.txt`、`demo-account.json` 或需求目录中的个人资料。
- 无设备连接、网络请求、服务端写入、权限或数据库变化。

## 验证记录

| 检查项 | 方法 | 结果 | 证据位置 |
|---|---|---|---|
| 真实正向 | 默认运行 | `PASS_SECRET_LOGGING`，33 个生产源文件，0 finding | `target/android-secret-logging/20261209-1125/` |
| 日志反向 | 合成 `println` | `FAIL_SECRET_LOGGING` / exit 1，`PRODUCTION_DEBUG_OUTPUT` | `target/android-secret-logging/self-test/log/evidence3/` |
| 密钥反向 | 合成 AWS 风格访问键 | `FAIL_SECRET_LOGGING` / exit 1，`AWS_ACCESS_KEY` | `target/android-secret-logging/self-test/secret/evidence3/` |
| Release 地址反向 | 将 Release DEX 占位替换为 localhost | `FAIL_SECRET_LOGGING` / exit 1，缺失无效 HTTPS 且发现本机地址 | `target/android-secret-logging/self-test/endpoint/evidence3/` |
| 缺失输入 | 不存在的 Release DEX | `BLOCKED_SECRET_LOGGING` / exit 2 | `target/android-secret-logging/self-test/blocked-evidence/` |

## 部署、兼容与回滚

- 配置、迁移与运行行为：无变化。
- 兼容：当前默认 Debug DEX 期望模拟器地址；若开发者显式覆盖 Debug API，需通过参数传入对应生成产物并在独立批次调整可接受策略。
- 回滚：删除脚本、验收单、指南补充和本交接即可。
- 预期停机或影响：无。

## 已知风险与验收重点

- 正则扫描只能拦截高置信度格式和直接日志调用，不能证明任意编码、分片或运行时拼接的秘密绝对不存在。
- `Authorization`、`accessToken` 等模型字段是协议必要内容，不等于硬编码秘密；本闸门刻意避免把字段名误报为密钥。
- Release APK 未签名且端点无效，只能用于本地边界验证；不得发布生产。
- 正式验收结论由 WorkBuddy 独立维护。
