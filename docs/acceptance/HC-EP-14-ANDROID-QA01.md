# HC-EP-14-ANDROID-QA01 Android 跨批次源码与仓库卫生验收单

## 目标

在统一全量回归前审查 UX04–UX24 的源码一致性、交互叠层、敏感展示和 Android 本地缓存排除规则。

## 范围

- 核对所有 UX 验收单与开发交接单成对存在。
- 检查 Compose 展示代码中是否出现令牌、租户内部 ID、设备内部 ID 或遗留 TODO。
- 检查审批附件、考勤审批、通知、安全文件等叠层返回关系。
- 补充 `.kotlin`、原生构建缓存、Android Studio captures 与 `*.iml` 忽略规则。

## 非目标

- 不删除本地缓存或日志，不提交、不推送、不发布。
- 不修改历史验收报告、用户审核记录或原始需求。
- 不进入 Windows、iOS 真机构建或音视频。

## 验收条件

1. UX01–UX24 验收与交接文档数量一致且名称可配对。
2. `git diff --check` 无空白错误。
3. Android 展示代码不渲染访问令牌、刷新令牌或内部设备/租户 ID。
4. `.gradle`、`.kotlin`、`build`、`local.properties`、IDE、崩溃日志及原生构建缓存均不纳入 Git。
5. 统一全量测试、Lint、Debug/Release 构建和模拟器验证在 03:45 后一次执行。

## 回滚

仅新增忽略规则与审查文档；可撤销 QA01 文件和对应 `.gitignore` 条目。
