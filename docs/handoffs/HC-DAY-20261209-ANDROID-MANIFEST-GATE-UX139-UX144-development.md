# HC-DAY-20261209-ANDROID-MANIFEST-GATE-UX139-UX144 开发交接单

## 交付标识

- 需求名称：Android 合并 Manifest 权限与组件暴露安全闸门
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：工具、真实产物正向及三类合成反向验证完成；未提交、未推送、未发布

## 实现范围

- UX139：新增 `Test-HaoChatAndroidManifestSecurity.ps1`，解析 Debug/Release 最终合并 Manifest，而非只审查源 Manifest。
- UX140：权限采用明确允许表，输出 Debug/Release 权限 CSV；任何未审核权限失败。
- UX141：所有 activity、service、receiver、provider 必须显式声明 exported；导出组件采用名称与系统权限双重允许表。
- UX142：Debug 允许本机明文联调，Release 必须禁止明文网络。
- UX143：校验备份关闭、数据提取规则、签名级动态广播权限及 FileProvider 的非导出/临时 URI 授权/私有 authority。
- UX144：输出 `summary.json`、`permissions.csv`、`components.csv`、`violations.csv`；PASS/FAIL/BLOCKED 分别返回 0/1/2，并完成正反向证据。
- 本批不修改应用代码、Manifest、Gradle、权限声明或依赖，只把当前已审核安全边界固化为可执行闸门。

## 权限与数据

- 当前允许权限为 INTERNET、POST_NOTIFICATIONS、受控外勤粗略/精确位置，以及 WorkManager 合并引入的 WAKE_LOCK、ACCESS_NETWORK_STATE、RECEIVE_BOOT_COMPLETED、FOREGROUND_SERVICE 和签名级动态广播权限。
- 未允许相机、麦克风、系统通讯录、短信、电话、广泛存储、安装包、悬浮窗或全包查询权限。
- 工具只读取本地合并 Manifest 和数据提取规则，不连接设备、不读取凭据、业务数据或个人文件。

## 验证记录

| 检查项 | 方法 | 结果 | 证据位置 |
|---|---|---|---|
| PowerShell 语法 | Parser 解析 | PASS：0 错误 | 当前工作区 |
| 真实 Debug/Release | 默认运行安全闸门 | `PASS_MANIFEST_SECURITY`：18 条权限记录、33 条组件记录、0 violation | `target/android-manifest-security/20261209-110742/` |
| 新权限反向 | Release 合成 `CAMERA` | `FAIL_MANIFEST_SECURITY` / exit 1，`UNAPPROVED_PERMISSION` | `target/android-manifest-security/self-test/permission/evidence/` |
| Release 明文反向 | 合成 `usesCleartextTraffic=true` | `FAIL_MANIFEST_SECURITY` / exit 1，`CLEARTEXT_POLICY_MISMATCH` | `target/android-manifest-security/self-test/cleartext/evidence/` |
| 导出组件反向 | 合成无保护导出 service | `FAIL_MANIFEST_SECURITY` / exit 1，`UNAPPROVED_EXPORTED_COMPONENT` | `target/android-manifest-security/self-test/exported/evidence/` |
| 缺失输入分流 | 不存在的 Debug Manifest | `BLOCKED_MANIFEST_SECURITY` / exit 2 | `target/android-manifest-security/self-test/blocked-evidence/` |

## 部署、兼容与回滚

- 配置与迁移：无。
- 兼容：脚本以当前 package `com.haochat.mobile`、minSdk 26、targetSdk 35 和最终合并组件为审核基线；升级 SDK 或依赖导致合法变化时必须先复审再调整允许表。
- 回滚：删除脚本、验收单、指南补充和本交接即可；应用运行行为不变。
- 预期停机或影响：无。

## 已知风险与验收重点

- 允许表是审核闸门，不是永久豁免。依赖升级新增权限或导出组件必须解释来源和必要性，不能为通过检查直接加入允许表。
- Debug 的 Compose PreviewActivity 仅在 Debug 允许；若进入 Release 必须失败。
- 工具验证声明面，不替代运行时权限时机、服务端授权或外部预览应用行为测试。
- 不允许生产发布；正式验收结论由 WorkBuddy 独立维护。
