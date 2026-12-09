# HC-EP-14-ANDROID-WB01 开发交接单

## 交付标识

- 需求名称：Android 工作台审批中心
- 需求版本：WB01
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-05（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、自动化、Lint、Debug/Release 构建、AVD 启动冒烟和文档闭环完成；未提交、未推送、未发布生产

## 实现范围

- 将工作台“审批”从占位卡接入现有服务端，只读聚合待我审批与我的申请。
- 新增待办/我的申请双视图、刷新、数量摘要、空状态、卡片状态和时间层级。
- 新增审批详情，展示申请人、流程、状态、提交时间、动态表单字段和审批轨迹。
- 系统返回先从详情返回列表，再退出审批中心；未知状态和动作原样保留，避免隐藏服务端审计语义。
- Android 客户端只调用审批 GET 接口；所有审批写操作继续留在现有受控 Web 入口。
- 参考图只用于工作台聚合入口、卡片密度和状态层级，没有复制第三方品牌、人物、账号或素材。

## 权限与数据

- 受影响角色和数据范围：所有已登录企业成员；结果完全取决于服务端按当前会话返回的待办、本人申请和可见详情。
- 服务端授权点：复用现有 `ApprovalService` 身份、租户、申请人、待办人和观察人可见范围；客户端不扩大可见性。
- 高风险动作：Android 不实现审批决策、撤回、催办、转交、退回、加签或附件访问。
- 多租户隔离与审计：没有客户端绕过路径；未知服务端状态/动作不被吞掉。只读浏览不新增业务审计事件。
- 数据迁移：无；服务端 API、数据库和历史轨迹无变化。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 |
|---|---|---|
| 定向测试与编译 | `gradlew.bat :app:testDebugUnitTest :app:compileDebugKotlin --no-daemon --no-parallel` | PASS；2 分 1 秒 |
| Android 完整门槛 | `gradlew.bat test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel` | PASS；3 分 7 秒，105 tasks |
| 自动化统计 | 汇总 `app` 与 `core-sync` 的 `TEST-*.xml` | PASS；28 项，0 失败、0 错误、0 跳过；其中 app 17 项、core-sync 11 项 |
| 审批接口契约 | `HaoChatApiContractTest` | PASS；覆盖待办、我的申请、详情 GET、动态表单、轨迹及不触发写请求 |
| 审批展示规则 | `ApprovalPresentationTest` | PASS；覆盖摘要优先级、常见中文状态/动作和未知值保留 |
| Lint | 解析 `lint-results-debug.xml` | PASS；0 错误、13 个非阻断警告 |
| Debug APK | 大小与 SHA-256 | 18,758,648 字节；`F108CEB3AA87EDCE8C87CCB0C0FCACDBBE503B93381F47A8EC1F28A18D9A7083`（产物不提交） |
| Release 边界 | 大小与 SHA-256 | 未签名，1,523,206 字节；`8931CBD1ECE978A87BBD87F148F5D872F8AABAE055E14EA926E1F2E69E4FEA82`（不提交、不得发布） |
| AVD 冒烟 | Pixel 2 API 35 冷启动、覆盖安装、启动、PID 与 `AndroidRuntime` 日志 | APK 安装成功，HaoChat PID 存活，未发现本应用 `FATAL EXCEPTION` |

## 部署、迁移与回滚

- 配置、权限、服务端接口和数据库：无变化。
- 向后兼容：现有服务端返回字段不变；旧客户端不受影响。
- 发布：无。Release 未签名且使用无效 HTTPS 占位，不得用于生产。
- 回滚：撤销 WB01 的 Android 模型、网络、状态、界面、测试及文档即可；不会删除或改写审批数据。
- 预期停机或影响：无。

## 已知风险

- Pixel 2 API 35 AVD 已安装并启动最新 APK，但无障碍根节点为空、截图停留于启动画面；此前 Pixel 3 同时出现 `Process system isn't responding`。这是本机多 AVD 复现的系统/图形异常，只能证明安装、进程存活和无应用崩溃，不能作为审批页面人工视觉通过。
- 使用独立探针账号访问真实审批接口触发了新设备验证，且服务端不回显验证码；自动化未绕过安全策略。真实业务账号的页面联调应由已验证设备完成。
- API 26–34 仍缺少稳定设备运行证据。

## 验收重点

- 在状态正常的 AVD 或已验证真机上登录后，确认工作台审批数量、双视图、详情、空状态、刷新与返回。
- 用有待办和无待办账号分别核对服务端数据；任何审批业务变更仍应在受控 Web 入口操作。
