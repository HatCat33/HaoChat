# HC-EP-14-ANDROID-UX24 开发交接单

## 交付标识

- 需求名称：Android 考勤快捷操作适配
- 需求版本：UX24
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 请假、补卡/申诉和打卡改为固定高度、等宽、图标上文字下的底部快捷区。
- 打卡保持唯一主操作，其他入口使用次要按钮样式。
- 复用既有表单、校验、确认和定位隐私规则。

## 权限、兼容与回滚

- 快捷入口不提交业务，只打开既有受控流程；定位仍只由明确外勤操作触发。
- 无接口、数据库、依赖或配置变化；回滚 UX24 Android 文件和文档即可。

## 验证记录

- UX24 考勤展示回归（12 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.AttendancePresentationTest' :app:compileDebugKotlin`，
  用时约 2 分钟；仅有既有定位兼容 API 弃用提示，无失败。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
