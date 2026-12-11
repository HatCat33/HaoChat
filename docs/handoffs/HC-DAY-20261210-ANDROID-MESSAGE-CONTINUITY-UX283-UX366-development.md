# HC-DAY-20261210-ANDROID-MESSAGE-CONTINUITY-UX283-UX366 开发交接单

## 交付标识

- 需求名称：Android 手机端消息操作与查找连续性
- 需求版本：v1.0（UX283–UX366，共 84 项）
- Git 分支：`master`
- Commit/hash：`b8ecb20284bd08456c803a5fe91bdd749287bbb0`（工作区累计增量，未提交、未推送）
- 交接时间：2026-12-10 02:52（Asia/Shanghai）
- 开发者：Codex

## 实现范围

- UX283–UX294：统一消息长按/更多底部操作面板，复用既有回复、转发、收藏、编辑、撤回意图。
- UX295–UX306：单聊/群聊同源可收起输入工具栏，输入法区域保持紧凑。
- UX307–UX318：统一会话置顶/免打扰底部偏好面板，列表长按和更多入口同源。
- UX319–UX330：回复引用定位当前同步记录并短暂高亮，缺失/撤回来源安全降级。
- UX331–UX342：企业消息查找范围、分类、收藏和结果读屏语义升级。
- UX343–UX354：已编辑、已收藏、受控文件和确认进度的气泡底部状态可见性。
- UX355–UX366：依据结构化字段显示 `@所有人`、`@我` 和提及人数。
- Android 质量脚本默认将证据写入 `F:\HaoChat-LocalData\test-results`，可用 `HAOCHAT_LOCAL_DATA_ROOT` 覆盖；不再默认写项目 `target/`。

## 权限与数据

- 所有操作继续调用现有 `MainViewModel` 意图和版本化 API；客户端不授予权限。
- 编辑、撤回、转发、收藏、置顶、免打扰、搜索范围和消息可见性仍由服务端最终校验。
- 提及展示只读取服务端结构化字段，不从正文推导接收人。
- 本批未修改身份、租户隔离、文件动作授权、审计或消息持久化格式。

## 验证记录

| 检查项 | 结果 | 证据位置 |
|---|---|---|
| 各批定向测试 | PASS；中途失败均保留并按根因修复 | `F:\HaoChat-LocalData\logs\codex-20261210-mobile-iteration\ux283-ux366-*targeted-tests*.log` |
| Android 全量测试 | PASS；app 204、core-sync 11，0 失败/错误/跳过 | `...\ux283-ux366-full-tests.log` |
| Android Lint | PASS；0 Error、7 Warning | `...\ux283-ux366-lint.log` |
| PowerShell 语法 | PASS | `...\ux283-ux366-powershell-syntax.log` |
| Manifest 安全 | PASS；0 违规 | `F:\HaoChat-LocalData\test-results\ux283-ux366-quality-gates-final\manifest` |
| 敏感信息/调试输出 | PASS；0 finding | `...\ux283-ux366-quality-gates-final\secret-logging` |
| 存储/FileProvider | PASS；0 finding | `...\ux283-ux366-quality-gates-final\storage-security` |
| 空白检查 | PASS；仅 Windows LF/CRLF 提示 | `...\ux283-ux366-diff-check.log` |

## 部署、迁移与回滚

- 配置变化：质量证据默认根目录移至仓库外 F 盘，可通过环境变量覆盖。
- 数据迁移：无；未新增或修改 Flyway。
- 兼容性：复用既有 REST/WebSocket、ViewModel 和模型字段。
- 回滚：回退本批 Android UI/展示模型/测试/脚本与文档即可；服务端数据不受影响。
- 未生成 APK、未安装、未部署、未发布。

## 已知风险

- WorkBuddy 尚未独立验收 UX283–UX366，开发自测不得表述为正式 PASS。
- 未进行本批真机/模拟器视觉、TalkBack 人工走查；360dp、2.0 字体、深色主题和输入法遮挡需集中验收。
- API 26–33 设备矩阵和 NVD 新鲜依赖审计的历史外部阻塞仍未关闭。
- 工作区同时包含 UX169–UX282 未提交成果，不得拆散或覆盖其验收边界。
