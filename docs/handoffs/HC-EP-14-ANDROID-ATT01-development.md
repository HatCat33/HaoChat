# HC-EP-14-ANDROID-ATT01 开发交接单

## 交付标识

- 需求名称：Android 只读考勤工作台
- 需求版本：ATT01
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-05（Asia/Shanghai）
- 开发者：Codex
- 状态：实现、自动化、Lint、Debug/Release 构建、AVD 启动冒烟和文档闭环完成；未提交、未推送、未发布生产

## 实现范围

- 将工作台首张卡片从日程占位升级为真实考勤入口，根据今日数据显示班次、休息日或未排班。
- 今日卡片展示服务端日期、日历状态、考勤组、班次、工作时间和已有上下班打卡记录。
- 假期余额展示已用、总额和剩余时长；以服务端分钟为事实源，客户端按 8 小时工作日格式化。
- 我的申请展示请假类型、起止日期、申请时长、原因和状态。
- 提供刷新、空状态、系统返回和只读边界说明；未知打卡类型或申请状态原样保留。
- 参考考勤图片的信息架构和清晰状态层级，没有复制第三方品牌、人物、账号、插画或素材。

## 权限与数据

- 受影响角色和数据范围：当前登录成员本人；三个接口均复用服务端身份、租户和本人范围校验。
- 服务端授权点：`AttendanceService.today`、`AttendanceWorkflowService.balances` 与 `leaveRequests`；Android 不传其他用户 ID。
- 高风险动作：未实现移动端打卡、请假提交、补卡、销假、纠正、配置和导出，不申请位置或存储权限。
- 多租户隔离：完全依赖当前 Bearer 会话和服务端租户范围；客户端没有指定租户或用户的旁路参数。
- 审计事件：本阶段只有读取，不新增业务变更审计；现有服务端写操作审计不变。

## 验证记录

| 检查项 | 执行命令/方法 | 结果 |
|---|---|---|
| 定向测试与编译 | `gradlew.bat :app:testDebugUnitTest :app:compileDebugKotlin --no-daemon --no-parallel` | PASS；3 分 10 秒 |
| Android 完整门槛 | `gradlew.bat test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel` | PASS；6 分 18 秒，105 tasks |
| 自动化统计 | 汇总 `app` 与 `core-sync` 的 `TEST-*.xml` | PASS；32 项，0 失败、0 错误、0 跳过；app 21 项、core-sync 11 项 |
| 考勤接口契约 | `HaoChatApiContractTest` | PASS；三个请求均为 GET，且不携带其他用户 ID；解析班次、打卡、余额和申请 |
| 展示规则 | `AttendancePresentationTest` | PASS；覆盖班次/休息日/未排班、信息层级、正负时长及未知值保留 |
| Lint | 解析 `lint-results-debug.xml` | PASS；0 错误、13 个非阻断警告 |
| Debug APK | 大小与 SHA-256 | 18,774,103 字节；`08CF7A7B749D7D465BB56C00DC35DE2097711DEBC2CDAA4EE162EFC1447FA35F`（产物不提交） |
| Release 边界 | 大小与 SHA-256 | 未签名，1,523,206 字节；`2D58572A9C8A9B38C1C5DFC9ED15D81EB0F1DE93FA04548FEDA3B4988721CF8A`（不提交、不得发布） |
| AVD 冒烟 | Pixel 2 API 35 覆盖安装、冷启动、PID 与 `AndroidRuntime` 日志 | 安装成功，boot completed，HaoChat PID 存活，未发现本应用 `FATAL EXCEPTION` |

## 部署、迁移与回滚

- 配置、权限、服务端接口和数据库：无变化。
- 向后兼容：现有服务端响应不变；旧客户端不受影响。
- 发布：无。Release 未签名且使用无效 HTTPS 占位，不得用于生产。
- 回滚：撤销 ATT01 的 Android 模型、网络、状态、界面、测试和文档，不会删除或改写考勤及审批数据。
- 预期停机或影响：无。

## 已知风险

- Pixel 2 API 35 AVD 已完成系统启动、最新 APK 安装和 HaoChat 进程启动，但截图仍停留在启动画面；本机 Pixel 3 曾出现 `Process system isn't responding`，多个 AVD 的无障碍/图形链路不稳定。因此本证据只计安装和进程冒烟，不宣称考勤页面人工视觉通过。
- API 26–34 仍缺少稳定设备运行证据。
- Android 当前没有考勤写操作；这是一项明确的风险控制边界，不应在验收时把受控 Web 写入口误判为客户端缺陷。

## 验收重点

- 在状态正常的 AVD 或已验证真机核对工作台摘要、今日班次/休息日、打卡记录、余额、申请列表、刷新和返回。
- 使用普通成员账号确认只能看到本人余额和申请；不要以管理员账号的数据范围替代普通成员验证。
