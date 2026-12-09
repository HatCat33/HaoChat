# HC-EP-14-ANDROID-UX04 开发交接单

## 交付标识

- 需求名称：Android 核心信息架构
- 需求版本：UX04
- Git 分支：`master`
- 开发基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 状态：实现、定向验证、统一全量回归、API 35 模拟器集中巡检和文档闭环完成；等待整夜合并验收；未提交、未推送、未发布

## 实现范围

- 消息首页新增四个既有业务快捷入口及待办提示。
- 工作台新增“今日工作”摘要，并按待处理和日常协作分组；进入工作台时一次并行刷新既有授权数据。
- 聊天文件卡片强化文件身份、受控访问提示和主次动作。
- 审批和文件详情统一章节标题、说明、权限及操作层级。
- 新增展示规则单元测试；未新增接口、迁移或依赖。

## 权限、兼容与回滚

- 移动端只展示既有接口返回的数据和权限，服务端仍校验身份、租户、参与者与每个文件动作。
- 文件预览、下载、编辑、版本、移动、复制、转发和删除仍独立判断，默认不显示无权动作。
- 工作台任一加载失败由现有统一错误处理呈现，不以本地默认值冒充服务端结果。
- 无数据库、服务端契约或配置变化；旧客户端不受影响。回滚 UX04 Android 文件与文档即可。

## 验证记录

- UX04 展示规则测试（3 项）与 Kotlin 编译：PASS；2026-12-06 执行
  `:app:testDebugUnitTest --tests 'com.haochat.mobile.ui.WorkspacePresentationTest' :app:compileDebugKotlin`
  用时约 1 分 57 秒。仅出现既有 `LocationManager.requestSingleUpdate` 弃用提示，无失败。
- 统一全量门槛：PASS；2026-12-06 执行 `test lintDebug assembleDebug assembleRelease --no-daemon --no-parallel`，用时 4 分 46 秒。Android 应用 144 项、同步核心 11 项，合计 155 项，0 失败/错误/跳过；Lint 0 错误/13 警告；Debug/Release 构建成功。
- API 35、1080x1920 模拟器集中巡检：PASS；最终 Debug APK 完成安装、登录、新设备验证和四主导航，消息、工作台、审批、考勤、安全文件、通讯录、我的与设备安全可达，无 HaoChat `FATAL EXCEPTION` 或产品 ANR；冷启动、登录和打开考勤均未请求位置。整夜统一证据见 `HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`。
