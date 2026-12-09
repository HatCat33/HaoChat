# HC-EP-14-ANDROID-UX07 开发交接单

## 交付标识

- 需求名称：Android 审批工作队列
- 需求版本：UX07
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 待我审批页新增待处理/已处理数量摘要。
- 授权任务在完成搜索和状态筛选后按待处理、已处理分区，各区按创建时间倒序。
- 保留原有审批卡片、详情、附件、节点和轨迹；未增加列表快捷审批。

## 权限、兼容与回滚

- 队列仅重排服务端已授权返回的任务，详情及动作继续校验租户、处理人和任务状态。
- 未知非 `PENDING` 状态保留原文并进入已处理区，不在客户端猜测业务含义。
- 无服务端、数据库、依赖或配置变化；回滚 UX07 Android 文件和文档即可。

## 验证记录

- UX07 审批展示回归（8 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.ApprovalPresentationTest' :app:compileDebugKotlin`，
  用时约 1 分 56 秒；仅有既有定位兼容 API 弃用提示，无失败。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
