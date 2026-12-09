# HC-EP-14-ANDROID-UX05 开发交接单

## 交付标识

- 需求名称：Android 考勤月视图
- 需求版本：UX05
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 月份导航提升到页面首位，新增周一开始的本人考勤月历及状态图例。
- 日历只映射所选月份内服务端返回的结果，缺失与跨月数据均不补造。
- 今日安排、余额、每日结果和两类申请历史采用统一章节层级。
- 请假、补卡/申诉和打卡集中到底部快捷区，复用原有表单与隐私规则。

## 权限、兼容与回滚

- 仍只调用不含 `userId` 的本人考勤结果与汇总接口；服务端负责租户、身份和业务校验。
- 打开考勤页和查看月历不会申请定位；只有外勤打卡经用户明确确认才请求一次性定位。
- 无接口、数据库、依赖或配置变化；回滚 UX05 Android 文件和文档即可。

## 验证记录

- UX05 月历及考勤展示回归（10 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.AttendancePresentationTest' :app:compileDebugKotlin`
  用时约 1 分 58 秒。仅有既有定位兼容 API 弃用提示，无失败；新增图标镜像提示已随后消除。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
