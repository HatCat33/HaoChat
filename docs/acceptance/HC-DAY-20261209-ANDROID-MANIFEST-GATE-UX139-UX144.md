# HC-DAY-20261209-ANDROID-MANIFEST-GATE-UX139-UX144 合并验收单

## 目标

对最终合并后的 Android Debug/Release Manifest 建立可执行安全闸门，防止依赖合并或后续开发静默引入未审核权限、无保护的导出组件、Release 明文网络或备份泄漏。

## 验收范围

- UX139：解析 Debug 与 Release 合并 Manifest，输出权限、导出组件和应用安全属性的结构化证据。
- UX140：权限采用审核允许表；任何未审核权限立即失败，现有依赖权限必须明确列入并说明来源。
- UX141：所有组件必须显式声明 exported；导出组件只允许审核清单，系统调度或诊断组件必须受系统权限保护。
- UX142：Release 必须禁止明文网络；Debug 可为本机联调显式允许，二者不得混淆。
- UX143：备份必须关闭，数据提取规则必须排除敏感域；FileProvider 必须不导出且只授予临时 URI 权限。
- UX144：真实 Manifest 正向通过；合成未审核权限、Release 明文网络和无保护导出组件均正确失败，完成脚本、指南和交接。

## 验收条件

1. 最新 Debug/Release 合并 Manifest 均能解析，package、minSdk 与 targetSdk 符合当前基线。
2. 权限集合不超出审核允许表；相机、麦克风、系统通讯录、短信、广泛存储、安装包和悬浮窗等未批准权限不存在。
3. 所有组件显式声明 `android:exported`；除 Launcher、Debug Preview 和受系统权限保护的 AndroidX 组件外，不存在导出面。
4. Release `usesCleartextTraffic=false`，Debug `usesCleartextTraffic=true`；备份关闭且数据提取规则完整排除敏感域。
5. FileProvider `exported=false`、`grantUriPermissions=true`，authority 为 `com.haochat.mobile.files`。
6. 正向检查退出 0；产品安全边界违规退出 1；输入缺失或不可解析退出 2。
7. 不连接设备、不读取凭据或业务数据，不提交、推送或发布。

## 回滚

删除 Manifest 安全闸门脚本、验收单、指南补充和交接即可；无应用代码、配置、数据或服务端状态需要回滚。
