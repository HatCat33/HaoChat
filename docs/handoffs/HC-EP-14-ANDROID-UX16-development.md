# HC-EP-14-ANDROID-UX16 开发交接单

## 交付标识

- 需求名称：Android 审批详情阅读层级
- 需求版本：UX16
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 审批头部新增当前节点、节点进度、表单项、附件及轨迹数量摘要。
- 继续按内容、附件、节点和轨迹组织详情，在操作区前增加核对及审计提示。
- 摘要只读取当前详情响应，不参与授权和业务状态判断。

## 权限、兼容与回滚

- 审批详情与动作继续由服务端按租户、申请人、处理人、关注人和任务状态授权。
- 受控附件继续通过文件独立权限打开；列表不新增快捷业务动作。
- 无接口、数据库、依赖或配置变化；回滚 UX16 Android 文件和文档即可。

## 验证记录

- UX16 审批展示回归（9 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.ApprovalPresentationTest' :app:compileDebugKotlin`，
  用时约 1 分 59 秒；仅有既有定位兼容 API 弃用提示，无失败。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
