# HC-DAY-20261209-ANDROID-QUALITY-RUNNER-UX151-UX156 开发交接单

## 交付标识

- 需求名称：Android 静态质量闸门总入口
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：四阶段真实正向通过；未提交、未推送、未发布

## 实现范围

- UX151：集中解析全部 `tools/android/*.ps1`，语法失败时停止后续执行。
- UX152：复用现有 Lint 基线脚本及其允许表，不复制审核标准。
- UX153：复用合并 Manifest 安全闸门。
- UX154：复用敏感信息与调试输出闸门。
- UX155：输出阶段名称、状态、退出码、耗时、证据目录、日志、`stages.csv` 和总摘要。
- UX156：总入口以 FAIL 优先于 BLOCKED 的规则返回 0/1/2，真实环境四阶段通过。
- 不重复构建、不连接设备、不修改任何子闸门标准或产品代码。

## 首次总入口失败与修复

- 第一次运行总摘要错误显示 3 个 FAIL，但各子脚本实际退出码记录为 0、证据均为 PASS。
- 根因是成功的 PowerShell 子脚本没有显式 `exit 0` 时，调用方的 `$LASTEXITCODE` 可能保留前一外部命令状态。
- 修复为每个子阶段调用前显式重置全局退出码，并在调用后读取该值；没有把误判解释为产品失败，也没有修改子闸门结论。
- 修复后同一环境 4/4 PASS，总入口 exit 0。
- UX157–UX162 接入后最终集中回归为 5/5 PASS、exit 0；原 4 阶段证据保留，不覆盖。
- UX163–UX168 AcceptancePack 接入后最终集中回归为 6/6 PASS、exit 0；原 4/5 阶段证据继续保留。

## 权限与数据

- 总入口只编排本地静态工具；不读取账号、令牌、需求目录密钥或业务数据。
- 无设备、网络、服务端、权限、租户或数据库影响。

## 验证记录

| 检查项 | 结果 | 证据位置 |
|---|---|---|
| 首次编排回归 | 误判 3 个 FAIL，根因锁定为残留 `$LASTEXITCODE` | `target/android-quality-gates/20261209-1135/` |
| 修复后总入口 | `PASS_ANDROID_QUALITY_GATES` / exit 0，4 PASS、0 FAIL、0 BLOCKED | `target/android-quality-gates/20261209-1137/` |
| PowerShell 语法 | PASS：11 个脚本 | 同上 `stages.csv` |
| Lint 基线 | PASS | 同上 `lint/` |
| Manifest 安全 | PASS | 同上 `manifest/` |
| 敏感泄漏 | PASS | 同上 `secret-logging/` |
| 加入存储闸门后的最终回归 | `PASS_ANDROID_QUALITY_GATES`，5 PASS、0 FAIL、0 BLOCKED | `target/android-quality-gates/20261209-1141/` |
| 加入验收包后的最终回归 | `PASS_ANDROID_QUALITY_GATES`，6 PASS、0 FAIL、0 BLOCKED | `target/android-quality-gates/20261209-1149/` |

## 部署、兼容与回滚

- 配置与迁移：无。
- 兼容：总入口依赖三个子脚本的稳定参数 `-EvidenceDirectory`；子闸门新增必需参数时应同步更新总入口回归。
- 回滚：删除总入口、验收单、指南补充和本交接即可；子闸门仍可独立运行。
- 预期停机或影响：无。

## 已知风险与验收重点

- 总入口只涵盖静态质量，不替代单元测试、设备兼容、TalkBack 人工听读或业务端到端验收。
- 日志文件可能包含工具错误详情，但不得包含凭据；当前子工具均不读取凭据。
- 正式验收结论由 WorkBuddy 独立维护，不允许生产发布。
