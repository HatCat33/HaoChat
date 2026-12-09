# HC-DAY-20261209-ANDROID-LINT-GATE-UX127-UX132 开发交接单

## 交付标识

- 需求名称：Android Lint 审核基线与新增问题失败闸门
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：工具、真实报告正向与合成报告反向验证完成；未提交、未推送、未发布

## 实现范围

- UX127：新增 `Test-HaoChatAndroidLintBaseline.ps1`，读取 Lint XML 并汇总总数、Error、Warning 和各 ID 数量。
- UX128：Error/Fatal 无条件失败，不修改 severity、不加 suppress。
- UX129：审核基线为 `ObsoleteLintCustomCheck=1`、`OldTargetApi=1`、`GradleDependency=1`、`NewerVersionAvailable=4`；允许减少，不允许增长。
- UX130：任何未审核 Warning ID 或已知 ID 超出上限均失败。
- UX131：输出 `summary.json`、`warning-counts.csv`、`violations.csv`；PASS 退出 0，FAIL 退出 1。
- UX132：真实 7 Warning 报告通过；合成新增 Warning 和 Error 均失败。
- 本批不修改 Android 源码、Gradle 版本、Lint 配置或 suppress 注解。

## 权限与数据

- 工具只读取本地 Lint XML，不连接设备、不读取凭据或业务数据。
- 无服务端、权限、租户、数据库或本机偏好变化。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 | 证据位置 |
|---|---|---|---|
| PowerShell 语法 | Parser 解析 | PASS：0 错误 | 当前工作区 |
| 当前真实报告 | 默认运行质量闸门 | `PASS_LINT_BASELINE`：0 Error、7 Warning、0 violation | `target/android-lint-baseline/20261209-102320/` |
| 新 Warning 反向 | 合成 `SyntheticNewWarning` | `FAIL_LINT_BASELINE`、exit 1 | `target/android-lint-baseline/self-test/unknown-warning-evidence/` |
| Error 反向 | 合成 `SyntheticError` | `FAIL_LINT_BASELINE`、exit 1 | `target/android-lint-baseline/self-test/error-evidence/` |
| 工作区卫生 | `git diff --check` | PASS：无空白错误 | 当前工作区 |

## 部署、兼容与回滚

- 配置变化：无。
- 数据迁移：无。
- 兼容：脚本接受自定义 XML 和自定义审核上限，默认指向 Debug Lint 报告。
- 回滚：删除脚本、验收单、交接和证据即可。
- 预期停机或影响：无。

## 已知风险与验收重点

- 基线不是风险豁免；剩余版本类 Warning 仍需在独立依赖/target SDK 升级批次处理并完成兼容回归。
- 数量减少会通过，因此修复旧警告不需要先改基线；全部清零后应同步收紧允许表。
- 工具当前按 ID/数量控制，不验证每条消息或文件位置不变；新增同 ID 警告会因数量增长失败。
