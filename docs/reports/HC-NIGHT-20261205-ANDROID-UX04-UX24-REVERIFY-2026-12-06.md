# HC-NIGHT-20261205-ANDROID-UX04-UX24 独立重验报告

## 结论摘要

- 最终结论：PASS
- 需求名称与版本：Android 企业协作体验整夜合并交付，UX04 至 UX24
- 被验收 Commit/hash：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 工作区状态：`master`，`HEAD` 与 `origin/master` 一致；本批原有开发变更仍未提交。本次验收未修改产品代码、测试、验收条件、开发交接单或历史报告，仅新增本报告。
- 验收时间：2026-12-06 11:31–11:55（Asia/Shanghai）
- 验收者：Codex（经用户明确授权，仅本次临时代管独立验收）
- 环境：Windows；后端 `http://127.0.0.1:8080`；小米 13（型号 `2211133C`，Android 16 / API 36，1080×2400）；Android Debug 热点联调包；上午 WorkBuddy 的 API 35 模拟器、自动化和服务端证据复用。
- 结论理由：上午报告中的自动化、Lint、Debug/Release 构建、后端验证和服务端权限反向探针均已通过；本次在干净真机补齐“卸载 → 安装 → 登录 → 新设备验证 → 四主导航”、关键页面、定位隐私、会话恢复和崩溃日志证据。原产物身份链仍完整，上午发现的配置变化确认为用户授权的局域网热点 API 地址调整，不属于产品缺陷。依赖新鲜审计和 API 26–34 覆盖继续作为生产候选前风险，不阻断本 UX 批次验收。
- 上午原报告 `HC-NIGHT-20261205-ANDROID-UX04-UX24-ACCEPTANCE-2026-12-06.md` 的 `BLOCKED` 结论保持原样，本报告不覆盖或改写历史结论。

## 资料与范围

- 验收条件：`docs/acceptance/HC-NIGHT-20261205-ANDROID-UX04-UX24.md`，以及 UX04 至 UX24 的 21 份原子验收单。
- 开发交接单：`docs/handoffs/HC-NIGHT-20261205-ANDROID-UX04-UX24-development.md`，以及 UX04 至 UX24 的 21 份原子开发交接单。
- 前次报告：`docs/reports/HC-NIGHT-20261205-ANDROID-UX04-UX24-ACCEPTANCE-2026-12-06.md`。
- 本次覆盖：前次 B1/B2/B3 重新定性；真机干净安装与登录；新设备验证审计；四主导航；工作台、审批、公告、考勤、安全文件、通知、搜索/收藏、群聊/群详情、通讯录、我的和设备安全；定位权限；杀进程重开；崩溃/ANR；后端安全模式恢复；Git 与敏感文件边界。
- 本次未重复执行：Android 155 项单元测试、Lint、Debug/Release 全构建、后端 118 项验证及 18 项权限反向探针。这些已由 WorkBuddy 于同日对同一源码基线执行并留存证据；本次只为热点 API 地址单独构建一次 Debug 包，没有把联调地址差异伪装成原交付产物。
- 本次未覆盖及原因：API 26–34 真机/AVD、Windows/iOS 客户端、音视频、生产签名和生产发布，均非本批目标；外勤确认后的单次位置授权未执行，以避免产生考勤写操作。

## 产物身份与前次阻断关闭

- 原交付 APK 仍保存于 `target/acceptance-evidence/hc-night-ux04-ux24/device-base.apk`，大小 19,421,359 字节，SHA-256 为 `DC60A248E615D1787526D0FABB88EB833F219D1FEDD8616915750AD86E214DD6`，与开发交接单一致，原交付身份链未断裂。
- 真机热点联调包大小 19,427,494 字节，SHA-256 为 `A7651BEDEB74CE253A4172891782C11249386AF1ADDA5CB63A0EF35A76FE8861`。其 Debug `API_BASE_URL` 为用户为手机热点测试明确设置的 `http://10.123.230.63:8080/`；Release 仍为 `https://invalid.local/`。该包用于同源码真机网络可达性验收，不替代原交付 APK。
- 前次 B1：关闭。`build.gradle.kts` 的变化发生在上午全量 Gradle 门槛完成后，是用户授权的局域网联调参数变化；原交付 APK 及哈希仍完整保存，不能据此认定产品代码在独立验收中被篡改。
- 前次 B2：关闭。本次已在卸载后的干净小米真机完成安装、登录、新设备验证和四主导航，并形成截图、UI 树、审计事件和日志证据。
- 前次 B3：降为生产候选前风险。NVD/许可证新鲜审计不在本合并 UX 验收单的通过条件内，不能阻断当前 UX 批次；在生产候选或发布审批前仍必须形成有效结论。

## 执行记录

| 用例/检查 | 命令或步骤 | 预期 | 实际 | 结果 | 证据 |
|---|---|---|---|---|---|
| 自动化与构建基线 | 复核上午 WorkBuddy 证据 | 同一源码基线门槛通过 | Android 155 项测试全通过；Lint 0 Error/13 Warning；Debug/Release 构建成功；后端 118 项测试全通过；权限反向探针 18/18 PASS | PASS | `target/acceptance-evidence/hc-night-ux04-ux24/`；前次报告 |
| 真机干净安装 | 卸载 `com.haochat.mobile`，安装热点 Debug APK，冷启动 | 安装、启动成功，进入登录页 | 卸载和安装成功；冷启动进入登录页 | PASS | `uninstall.txt`、`install.txt`、`phone-clean-login.png/xml` |
| 登录与新设备验证 | 用户亲自输入测试账号并完成验证；查询审计事件 | 进入首页，验证事件可审计，不泄露验证码 | 11:41:31 记录 `DEVICE_VERIFICATION_REQUIRED`，11:41:37 记录 `DEVICE_CHALLENGE_VERIFIED`；进入消息首页 | PASS | `backend-device-audit-events.csv`、`phone-post-login.png/xml` |
| 消息首页与实时状态 | 登录后检查会话列表 | 数据可达并实时在线 | 全部 2、单聊 1、群聊 1，显示“实时在线” | PASS | `phone-post-login.png/xml` |
| 四主导航 | 依次进入消息、工作台、通讯录、我的 | 四页可达，无阻断布局异常 | 四页均可达；工作台显示审批、公告、考勤、安全文件；通讯录显示 4 位在职成员；我的显示账号与安全摘要 | PASS | `phone-message-return.*`、`phone-workbench.*`、`phone-contacts.*`、`phone-profile.*` |
| 审批与公告 | 从工作台进入审批、公告 | 列表、筛选和空态可读 | 审批队列、搜索/筛选、已处理分区可见；群公告搜索/筛选和空态可见 | PASS | `phone-approval.*`、`phone-announcement.*` |
| 考勤与小屏快捷区 | 进入今日考勤，检查月历、日详情和底部操作 | 三入口完整等宽，仅打卡为主操作，无截断/重叠 | “请假 / 补卡/申诉 / 打卡”完整；仅打卡使用主色；1080×2400 真机无截断或重叠 | PASS | `phone-attendance-detail.png/xml` |
| 定位隐私 | 冷启动、登录、工作台、考勤后检查权限 | 不主动请求定位 | FINE/COARSE 均为 `granted=false`，全过程未出现位置授权框 | PASS | `location-permission-before-login.txt`、`phone-attendance-location-permissions.txt` |
| 安全文件 | 点击安全文件入口 | 进入受控系统文件通道 | 成功唤起系统文件选择器；未执行另存或外发 | PASS | `phone-secure-files.png/xml` |
| 通知与搜索/收藏 | 打开通知中心和搜索与收藏 | 页面可达，筛选/空态清晰 | 通知分类、搜索和空态可见；消息搜索、收藏和类型筛选可见 | PASS | `phone-notification-center.*`、`phone-enterprise-search.*` |
| 群聊与群详情 | 打开 Android 联调群和群详情 | 消息、文件权限提示、成员与治理概览可达 | 实时在线并同步 4 条；受控文件权限文案可见；3 位成员及治理入口可见 | PASS | `phone-group-chat.*`、`phone-group-detail.*` |
| 设备安全 | 从我的进入登录设备页 | 仅展示本人设备，风险语义一致 | 本机为已信任/风险正常；需关注设备单独分区；未触发禁用等高风险动作 | PASS | `phone-device-security.*` |
| 会话恢复 | 清空 logcat，强制停止应用，再从 Launcher 启动 | Keystore 会话恢复并重新在线 | 无需再次登录，直接回到消息首页并显示“实时在线” | PASS | `phone-session-restore.png/xml`、`phone-session-restore-logcat.txt` |
| 崩溃/ANR | 扫描本次重启和最终日志 | 无产品崩溃或 ANR | 未发现 `FATAL EXCEPTION`、`ANR in com.haochat.mobile` 或产品 `am_anr` | PASS | `phone-session-restore-logcat.txt`、`phone-final-logcat.txt` |
| 后端安全恢复 | 停止临时审核模式，无开关重启后端 | 默认关闭本机验证码模式，健康为 UP | 8080 端口健康 `UP`，启动命令不含本机审核验证码开关；手机随后重新实时在线 | PASS | `backend-default-security-mode.txt`、`backend-health-after-restore.json`、`phone-after-backend-security-restore.*` |
| Git 与敏感文件 | 核对 HEAD/origin、状态和已跟踪文件 | 不提交、不推送；产物、日志、账号和本地配置不纳入版本控制 | HEAD 与 origin 一致；未产生提交/推送；禁止项未被跟踪 | PASS | `git-boundary.txt` |

## 企业级专项

- 权限反向测试：沿用同日同源码的 18/18 PASS 证据；本次没有执行审批处理、设备禁用、考勤写入或文件外发等业务状态变更。
- 多租户隔离：沿用同日服务端反向探针结论；本次真机只访问当前账号服务端返回的数据，未尝试伪造租户或用户标识。
- 文件权限：受控文件显示“可安全预览 / 可另存为”或“仅可另存为”等服务端权限提示；安全文件入口使用系统文件通道；本次未执行写操作。
- 消息可靠性：同日自动化覆盖消息实时/Outbox/迁移；本次验证登录后、杀进程重开后以及后端安全模式重启后的会话恢复与重新实时在线。
- 数据迁移与回滚：本批无服务端迁移；回滚仍为回退 Android 展示层和文档，已在服务端完成的业务动作不随客户端回滚撤销。
- 日志、敏感数据与密钥：报告和证据不记录密码、令牌或验证码；APK、日志、`target`、本地账号和本地配置未被 Git 跟踪。
- 依赖安全与许可证：新鲜 NVD/许可证审计仍是生产候选前风险。本 UX 批次 PASS 不等于允许生产发布。
- Agent 工具授权、人工审批、失败兜底和审计：本批不是 Agent 功能；新设备验证由用户亲自操作，服务端保留验证要求与成功事件审计。

## 缺陷与阻塞项

本次未发现阻断或严重缺陷。保留以下非阻断风险：

| 编号 | 严重级别 | 标题 | 影响 | 证据 | 建议 |
|---|---|---|---|---|---|
| R1 | 一般 | API 26–34 未覆盖 | 低版本兼容性未由本批真实设备证明 | 验收单非目标；本次设备为 API 36，上午模拟器为 API 35 | 生产候选前安排低版本 AVD/真机矩阵 |
| R2 | 一般 | 依赖漏洞与许可证新鲜审计未闭环 | 不能据本报告宣称生产候选或批准发布 | 开发交接单已知风险 | 在生产候选审批前使用有效数据源完成审计并独立留档 |
| R3 | 一般 | Debug 热点地址为本地联调参数 | 离开当前热点后该 Debug 包无法连接后端 | `build.gradle.kts` 与热点包身份记录 | 后续改为 `local.properties`/Gradle 参数注入，避免把个人网络地址作为默认值 |

## 发布建议

- 是否允许进入下一开发阶段：是。本报告仅关闭 `HC-NIGHT-20261205-ANDROID-UX04-UX24` 的 UX 合并验收阻断。
- 是否允许生产发布：否。本批未包含生产签名、低版本兼容矩阵、依赖/许可证新鲜审计或生产部署审批。
- 必须修复项：当前 UX 批次无。
- 可接受风险及批准人：R1–R3 作为下一阶段/生产候选前风险保留；本报告不代替用户或发布负责人的风险批准。
- 重验范围：已完成，无需再次覆盖本批；若产品代码、权限条件、数据库迁移或 Release 配置变化，应按新任务重新验收。
