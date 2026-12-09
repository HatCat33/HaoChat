# HC-DAY-20261209-ANDROID-STORAGE-GATE-UX157-UX162 开发交接单

## 交付标识

- 需求名称：Android 本机敏感存储与 FileProvider 边界闸门
- 需求版本：1.0
- Git 分支：`master`
- Git 基线：`0f6f23570d6dfa62acfc844545c09bd2a3eec0a4`
- 交接时间：2026-12-09（Asia/Shanghai）
- 开发者：Codex
- 状态：真实边界正向、两类反向与 BLOCKED 分流完成；未提交、未推送、未发布

## 实现范围

- UX157：验证专用私有 SharedPreferences 和唯一 ciphertext/iv 持久化键，不允许明文 token/password `putString`。
- UX158：验证 AES/GCM/NoPadding、AndroidKeyStore 与 randomized encryption 要求。
- UX159：验证解密异常时清空会话并返回 null。
- UX160：验证 cloud-backup/device-transfer 对 root、sharedpref、file、database、external 的完整排除。
- UX161：验证 FileProvider 只有 `cache-path controlled_files -> controlled-files/`，Manifest 不导出、允许临时 URI、authority 一致。
- UX162：真实检查通过；合成明文 access token 偏好和 `root-path .` 均正确失败，缺失规则文件正确 BLOCKED。
- StorageSecurity 已接入静态质量总入口，现为第五个阶段。

## 权限与数据

- 仅静态读取源码与 XML，不读取模拟器/真机 SharedPreferences、Keystore、缓存内容或真实会话。
- 无密钥生成、清除、迁移、文件删除、设备或服务端操作。

## 验证记录

| 检查项 | 结果 | 证据位置 |
|---|---|---|
| 真实正向 | `PASS_STORAGE_SECURITY`，0 finding | `target/android-storage-security/20261209-1140/` |
| 明文会话反向 | `FAIL_STORAGE_SECURITY` / exit 1，`PLAINTEXT_SECRET_PREFERENCE` | `target/android-storage-security/self-test/plaintext/evidence/` |
| 宽泛共享反向 | `FAIL_STORAGE_SECURITY` / exit 1，`FILE_PROVIDER_PATH_TOO_BROAD` | `target/android-storage-security/self-test/broad-path/evidence/` |
| 缺失输入 | `BLOCKED_STORAGE_SECURITY` / exit 2 | `target/android-storage-security/self-test/blocked/` |

## 部署、兼容与回滚

- 存储格式、配置和迁移：无变化。
- 兼容：未来更换加密存储、DataStore 或受控缓存目录时，必须先有迁移/回滚设计，再更新闸门。
- 回滚：删除脚本、验收单、指南补充、总入口阶段和本交接即可。
- 预期停机或影响：无。

## 已知风险与验收重点

- 静态检查证明声明与源码边界，不替代真机 Keystore 不可导出性、Root 设备威胁模型或外部预览应用行为测试。
- `DeviceIdentity`、通知已见游标和主题偏好不是会话秘密，但仍被全域备份排除。
- 正式验收结论由 WorkBuddy 独立维护；不得生产发布。
