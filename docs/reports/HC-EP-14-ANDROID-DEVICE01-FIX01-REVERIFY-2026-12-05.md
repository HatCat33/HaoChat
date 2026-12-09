# HC-EP-14-ANDROID-DEVICE01-FIX01 重验报告

- 需求 ID：HC-EP-14-ANDROID-DEVICE01（重验对象：FIX01 对 F-01 的修复）
- 对应交接单：`docs/handoffs/HC-EP-14-ANDROID-DEVICE01-FIX01-development.md`
- 验收条件：`docs/acceptance/HC-EP-14-ANDROID-DEVICE01.md`（本次 FIX01 后新增）
- 原报告保留：`docs/reports/HC-EP-14-ANDROID-DEVICE01-ACCEPTANCE-2026-12-05.md`（BLOCKED）、`docs/reports/HC-EP-14-ANDROID-DEVICE01-REVERIFY-2026-12-05.md`（FAIL），未覆盖改写。
- 验收范围：仅重验 F-01「服务端数据与真机首页数量不一致」及 FIX01 新增的验收口径；按用户本次指示，不重新执行其余全部功能项。

## 环境与基准

- Git HEAD：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`；工作区跟踪修改 20 个（验收前后相同，均为开发方既有改动）。
- 设备：小米 13 `2211133C`、Android 16 / API 36，`adb reverse tcp:8080 tcp:8080` 有效；本机后端 `/actuator/health` 返回 `UP`。
- APK：本地 `app-debug.apk` SHA-256 = `620623da7cff6eaf515269c390e34cbb18bb57c214c691ef91a2fc2f1a2e04ce`，与原交接单一致；验收期间无重新构建。
- 凭据：从用户明确授权的本机 `demo-accounts.json` 读取 `admin` 测试账号；报告与命令输出不含密码或令牌。
- 只读边界：产品代码、测试、需求、架构、交接单均未修改；FIX01 后未发现 19:40 以后变更的产品/测试源码。

## 复现与证据

证据目录：`target/acceptance-evidence/hc-ep14-device01-fix01/`（`api-counts.txt`、`device-state.txt`）。

1. 设备账号确认：点按「我的」显示 `体验管理员 / 企业管理员`，即 `admin`；返回消息页显示 `全部 2 / 单聊 1 / 群聊 1 / 未读 0 / 实时在线`。
2. 以 `admin` 登录 `POST /api/v1/identity/login`（tenantCode=`demo-20261204193641`），令牌长度 64，不输出令牌。
3. `GET /api/v1/messaging/conversations` → 1 条单聊（`ACCEPTANCE_PROBE_1205`）；`GET /api/v1/groups` → 1 个群聊（`Android 联调群`）。合计 2，与设备首页 `全部 2 / 单聊 1 / 群聊 1` 完全一致。
4. 客户端口径核查：`HaoChatApi.kt` 第 62 行 `conversations()` → `/api/v1/messaging/conversations`，第 70 行 `groups()` → `/api/v1/groups`，证明首页数量由两个接口合并，原探针只查单聊接口属口径错误。
5. 反向对照：同租户 `member2` 账号两接口均返回 0 条，证明结果随账号变化，非全局固定值；无效/缺失令牌返回 401（见前次重验 `final-checks.txt`）。
6. 全程设备日志无 `FATAL EXCEPTION`、无产品 ANR；设备身份与 APK 哈希与交接单一致。

## 权限、隔离与可靠性

- 多租户与越权：证据中无跨租户成功访问；无效/无令牌均 401（本次沿用前次重验已记录的反向测试结果，未重新触发越权操作）。
- 消息可靠性、文件权限、迁移/回滚：本次 FIX01 无产品代码、接口、权限、数据库变更，无迁移；回滚方式为删除新增验收单与 FIX01 交接单，不影响历史报告。
- 未覆盖项（本次按用户要求不再执行）：旧会话失效、PDF 系统选择器、置顶/免打扰持久化、API 26–34 兼容、发送消息类写操作。

## 结论

**PASS**（仅限 FIX01 重验范围）：F-01 不成立，系验收方原探针账号与接口口径错误所致；同账号、同租户、同口径下服务端单聊 1 + 群聊 1 = 首页全部 2，真机状态与服务端数据一致。本结论不替代 DEVICE01 全部 10 项验收条件的完整通过判定。
