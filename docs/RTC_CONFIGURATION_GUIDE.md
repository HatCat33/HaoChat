# HaoChat RTC 配置指南

## 1. 安全默认值

`HC-RTC-CALL-001` 默认关闭信令和媒体。没有 STUN、TURN、TLS 与公网可达资源时，服务端返回 `RTC_MEDIA_UNAVAILABLE`，Android 显示“媒体服务未配置，已安全停止连接”，不得进入 `CONNECTED`。

项目内配置位置：

- 服务端：`src/main/resources/application.yml` 的 `haochat.rtc`；占位环境变量同步列在 `.env.example`。
- 企业运行策略：管理端 `/admin/enterprise`，落库 `rtc_tenant_policies`；初始 `enabled=false`、`media_enabled=false`。
- 信令契约：`docs/contracts/rtc-signaling-v1.yaml`。
- Android：供应商中立边界位于 `clients/android/app/src/main/kotlin/com/haochat/mobile/media/RtcMediaEngine.kt`。当前仅有 `DisabledRtcMediaEngine`，不可发起真实通话。解析层已支持 webrtc-ice-v1 短期 MediaSession，按通话、成员、音视频类型和有效期检查，不放入 UI 状态或持久化。仓库不得保存 TURN 长期凭据。

## 2. 环境变量

| 环境变量 | 本地默认 | 生产要求 |
|---|---|---|
| `HAOCHAT_RTC_ENABLED` | `false` | 完成 TURN/TLS/监控后才设 `true` |
| `HAOCHAT_RTC_ADAPTER` | `disabled` | 使用自托管 WebRTC ICE 时设 `webrtc` |
| `HAOCHAT_RTC_STUN_URLS` | 空 | 逗号分隔，例如 `stun:rtc.example.com:3478` |
| `HAOCHAT_RTC_TURN_URLS` | 空 | 至少含 `turns:rtc.example.com:5349?transport=tcp`，建议同时提供 UDP/TCP |
| `HAOCHAT_RTC_TURN_SHARED_SECRET` | 空 | 至少 32 个可见 ASCII 字符，不含空白或 change-me，与 coturn `static-auth-secret` 相同；只注入运行环境/密钥管理，不入库 |
| `HAOCHAT_RTC_CREDENTIAL_TTL_SECONDS` | `600` | 60–3600，建议 600 |
| `HAOCHAT_RTC_SIGNALING_VERSION` | `v1` | 协议升级时并行兼容，不直接覆盖 v1 |
| `HAOCHAT_RTC_MEETING_ADAPTER` | `disabled` | 仅在经许可证/CVE 审核并完成真实会议媒体验证后配置受支持实现 |

企业管理员还必须在 `/admin/enterprise` 显式启用“呼叫信令”和“媒体连接”。环境变量只表示部署能力存在，不替代租户授权。

## 3. 官方来源与版本

- WebRTC TURN 官方说明：`https://webrtc.org/getting-started/turn-server`
- WebRTC PeerConnection 官方说明：`https://webrtc.org/getting-started/peer-connections`
- coturn 官方仓库、许可证与发布：`https://github.com/coturn/coturn`
- coturn 官方容器说明：`https://github.com/coturn/coturn/blob/master/docker/coturn/README.md`
- Android 音频焦点：`https://developer.android.com/media/optimize/audio-focus`
- Android 蓝牙权限：`https://developer.android.com/develop/connectivity/bluetooth/bt-permissions`
- Android 通信设备路由：`https://developer.android.com/reference/android/media/AudioManager#setCommunicationDevice(android.media.AudioDeviceInfo)`
- Android 画中画：`https://developer.android.com/develop/ui/views/picture-in-picture`
- Android MediaProjection：`https://developer.android.com/media/grow/media-projection`
- Android 前台服务类型：`https://developer.android.com/develop/background-work/services/fgs/service-types`

建议固定 coturn 官方容器版本 `coturn/coturn:4.19.2-r0`，部署前再核对官方发行说明、镜像 digest 与许可证。coturn 是 BSD-3-Clause；基础镜像和间接依赖仍须单独做许可证/CVE 审计。

## 4. coturn 自托管示例

仓库不提供含密钥的 compose 文件。把以下配置保存在部署主机受控目录，例如 `/etc/haochat/turnserver.conf`：

```ini
listening-port=3478
tls-listening-port=5349
min-port=49160
max-port=49200
fingerprint
use-auth-secret
static-auth-secret=<从密钥管理注入的高强度随机值>
realm=rtc.example.com
server-name=rtc.example.com
cert=/etc/letsencrypt/live/rtc.example.com/fullchain.pem
pkey=/etc/letsencrypt/live/rtc.example.com/privkey.pem
no-multicast-peers
no-cli
stale-nonce
```

示例启动（生产请固定镜像 digest，并由编排平台挂载只读配置/证书）：

```text
docker run --name haochat-coturn --network host --restart unless-stopped \
  -v /etc/haochat/turnserver.conf:/etc/coturn/turnserver.conf:ro \
  -v /etc/letsencrypt:/etc/letsencrypt:ro \
  coturn/coturn:4.19.2-r0 -c /etc/coturn/turnserver.conf
```

必须开放：

- 3478/UDP 与 3478/TCP：STUN/TURN。
- 5349/TCP（以及部署需要时的 UDP）：TURN over TLS/DTLS。
- 49160–49200/UDP：示例 relay 端口范围；容量增大时按并发与网络模型扩容。

若 coturn 位于 NAT 后，配置官方文档要求的 `external-ip=<公网IP>/<内网IP>`。生产证书域名必须与 `turns:` URL 一致，禁止使用自签名证书冒充生产就绪。

## 5. 本地与生产差异

本地开发可以：使用局域网 DNS/hosts、测试 CA、较小 relay 端口范围，并保持企业 `media_enabled=false` 与 Android `DisabledRtcMediaEngine` 验证安全拒绝。Compose Preview 只验证展示层，不等于媒体或系统权限 E2E。只有在经审计 Android 适配器、两台独立网络设备和可访问 TURN 同时存在时才打开媒体。

生产必须：使用公网域名和受信任 TLS、至少两个可用区/实例、UDP/TCP/TLS 回退、外部健康检查、带宽/分配数/失败率监控、密钥轮换、日志脱敏、防火墙和容量压测；Android 媒体二进制还必须锁定版本、许可证和 CVE 结论。屏幕共享必须由 MediaProjection 系统授权和专用前台服务通知共同约束。TURN 是媒体中继，带宽和成本不可按普通 API 流量估算。

Android 项目内配置和行为位置：

- `clients/android/app/src/main/AndroidManifest.xml`：麦克风、摄像头、蓝牙、网络状态、唤醒锁与画中画声明；生产不得额外授予无关权限。
- `clients/android/app/src/main/kotlin/com/haochat/mobile/ui/RtcPreflightDialog.kt`：通话前权限、网络与明确音频/视频意图。
- `clients/android/app/src/main/kotlin/com/haochat/mobile/ui/RtcCallScreen.kt`：路由、质量、重连、接近传感器和画中画可见边界。
- `clients/android/app/src/main/kotlin/com/haochat/mobile/ui/RtcMeetingScreen.kt`：大厅、成员网格、主持治理、屏幕共享隐私和录制同意边界。
- `clients/android/app/src/main/kotlin/com/haochat/mobile/notification/RtcIncomingCallNotification.kt`：私密来电通知与不可变接听/拒绝 PendingIntent。

## 6. 验证方法

1. DNS/TLS：确认 `rtc.example.com` A/AAAA 与证书链正确。
2. 端口：从企业外网分别探测 3478 UDP/TCP、5349 TCP 和 relay UDP 范围。
3. coturn 工具：使用官方 `turnutils_uclient` 对临时账号验证 UDP/TCP/TLS 分配。
4. 浏览器辅助：可使用 WebRTC 官方 Trickle ICE 示例验证候选包含 `relay`；它只验证 TURN，不代表 HaoChat 权限与信令通过。
5. HaoChat：企业管理员启用策略后，两台真实 Android 设备分别在 Wi-Fi 与蜂窝网络发起/接听；检查服务端只返回短期用户名/凭据，不返回共享密钥。
6. 故障：关闭 TURN、撤销麦克风/蓝牙权限、切换网络、后台停留超过重连超时，确认显示失败/重连/结束而不是假接通。
7. 审计：管理端只能看到呼叫元数据；日志和 `audit_events.metadata` 不得出现 SDP、ICE candidate、访问令牌或 TURN 共享密钥。

## 7. 当前外部阻塞

本轮未提供公网域名、受信任 TLS、可达 TURN、独立网络设备和真实 Android 媒体引擎运行资源，因此一对一真实媒体端到端验证为 `BLOCKED_EXTERNAL_RTC_MEDIA_E2E`，多人会议/屏幕共享为 `BLOCKED_EXTERNAL_MEETING_MEDIA_E2E`。服务端状态机、可靠信令、短期 ICE 凭据边界、Android 安全拒绝和配置文档可独立验收。

## 8. 移动端检查范围

HC-RTC-PREFLIGHT-004 在通话前弹窗中监听默认网络、显示 VPN 和计费提醒。返回前台或手动检查会重新读取权限和系统网络状态，不读取 SSID 或 IP。系统尚未验证互联网连接时阻止继续，隔离内网需注意这一限制。未配置引擎时不索取通话权限。服务端和移动端均要求至少一个 turns 地址。超出有效期范围时拒绝签发。系统网络检查不会验证 TURN 或真实媒体。
