# HC-DAY-20261209-ANDROID-LINT-GATE-UX127-UX132 合并验收单

## 目标

把当前 Android Lint 结果转换为不降低标准的可执行质量闸门：Error 必须为 0，剩余警告只允许已审核的版本/工具链 ID 和上限，任何新警告类型或数量增长立即失败。

## 验收范围

- UX127：读取 Android Lint XML，汇总 Error/Warning 及每个 ID 数量。
- UX128：任何 Error 直接 FAIL；不允许通过 suppress 或修改 severity 绕过。
- UX129：默认允许 `ObsoleteLintCustomCheck=1`、`OldTargetApi=1`、`GradleDependency=1`、`NewerVersionAvailable=4`，数量只能减少不能增长。
- UX130：出现未审核 Warning ID 或已知 ID 超过上限时 FAIL。
- UX131：输出 JSON 摘要和明确退出码，支持 CI/WorkBuddy 重跑。
- UX132：当前真实 Lint 报告正向通过；合成新增警告报告反向失败；文档与交接闭环。

## 验收条件

1. 当前 Lint 报告输出 `PASS_LINT_BASELINE`、0 Error、7 Warning。
2. 合成未允许 Warning ID 时输出 `FAIL_LINT_BASELINE`、exit 1。
3. 合成 Error 时输出 `FAIL_LINT_BASELINE`、exit 1。
4. 警告数量低于基线仍允许通过，促进逐步清零。
5. 工具不修改 Lint XML、Gradle 配置、源码 severity 或 suppress 注解。
6. PowerShell 语法和 `git diff --check` 通过。
7. 不新增服务端、权限、迁移、业务写操作、Git 提交、推送或生产发布。

## 回滚

删除质量闸门脚本、验收单、交接和证据即可；不影响 Android 构建或业务数据。
