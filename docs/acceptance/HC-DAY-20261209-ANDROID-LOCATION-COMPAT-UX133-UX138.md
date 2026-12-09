# HC-DAY-20261209-ANDROID-LOCATION-COMPAT-UX133-UX138 合并验收单

## 目标

显式锁定外勤一次性定位在 API 26–29 与 API 30+ 的平台分流，隔离旧系统必需的弃用接口，保持权限、隐私确认、超时、取消和不伪造位置的安全语义。

## 验收范围

- UX133：提供可单测的定位请求策略，API 26–29 使用 legacy single update，API 30+ 使用 current location。
- UX134：API 30+ 继续使用 `CancellationSignal` 和主执行器，协程取消同步取消系统请求。
- UX135：API 26–29 的 `requestSingleUpdate` 只存在于最小兼容适配函数，弃用抑制限定到该函数并说明最低版本原因。
- UX136：无可用 provider、权限异常或协程已取消时安全返回，不重复 resume。
- UX137：定位仍只在用户选择外勤、确认隐私并点击获取后触发；不修改权限声明和提交字段。
- UX138：策略单元测试、全量自动化、Lint、编译警告核对、API 35 冷启动和交接闭环。

## 验收条件

1. API 26、29 返回 legacy 策略；API 30、35 返回 current 策略。
2. `requestSingleUpdate` 仅出现在带原因注释的兼容适配器中，编译不再输出未说明的 deprecated warning。
3. 所有 `continuation.resume` 均在 active 状态下执行；取消会移除旧监听或取消新请求。
4. Android app 与 core-sync 测试无新增失败；Lint 基线继续通过。
5. API 35 最新 Debug 包冷启动登录页可见，无自动定位权限请求、无 FATAL/ANR。
6. 不实际请求位置、不打卡、不产生服务端写入。
7. 不新增服务端接口、权限、迁移、Git 提交、推送或生产发布。

## 回滚

回退定位策略、兼容适配函数、测试和文档即可；无位置数据或服务端数据需要回滚。
