# HC-EP-14-ANDROID-UX21 开发交接单

## 交付标识

- 需求名称：Android 可操作计数一致性
- 需求版本：UX21
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 首页、工作台和审批中心统一只统计 `PENDING` 审批任务。
- 今日工作主路径显式区分是否已取得今日考勤响应；无响应且有文件时进入安全文件。
- 无待办、考勤和文件时仍以考勤作为安全兜底入口，不执行业务动作。

## 权限、兼容与回滚

- 计数和路径只读取当前授权数据，不改变审批、公告、考勤或文件状态。
- 无接口、数据库、依赖或配置变化；回滚 UX21 Android 文件和文档即可。

## 验证记录

- UX21 工作台展示回归（5 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.WorkspacePresentationTest' :app:compileDebugKotlin`，
  用时约 2 分 4 秒；仅有既有定位兼容 API 弃用提示，无失败。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
