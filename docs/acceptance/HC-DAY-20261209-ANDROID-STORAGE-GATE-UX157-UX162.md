# HC-DAY-20261209-ANDROID-STORAGE-GATE-UX157-UX162 合并验收单

## 目标

把 Android 本机敏感会话、备份排除与 FileProvider 暴露边界固化为静态安全闸门，防止后续改动将令牌明文落盘或扩大受控文件共享范围。

## 验收范围

- UX157：校验会话仅使用私有 SharedPreferences 的 `ciphertext` 与 `iv` 键。
- UX158：校验 AES/GCM/NoPadding、AndroidKeyStore、随机化加密和非导出密钥材料。
- UX159：校验解密失败会清空会话，不保留损坏或不可解密状态。
- UX160：校验云备份与设备迁移排除 root、sharedpref、file、database、external。
- UX161：校验 FileProvider 只共享 cache 下的 `controlled-files/` 子目录，Manifest provider 不导出且仅授予临时 URI 权限。
- UX162：真实边界正向通过；合成明文 token 偏好和宽泛 FileProvider 路径反例正确失败，完成文档交接。

## 验收条件

1. SecureSessionStore 不直接 `putString` accessToken、refreshToken 或 password，持久化键只有 ciphertext 与 iv。
2. Keystore 算法、模式、填充和 randomized encryption 要求保持明确。
3. 数据提取规则完整排除五类域，FileProvider 不开放 root-path、files-path 或 external-path。
4. 预览缓存创建于 `cacheDir/controlled-files`，authority 与 Manifest 一致。
5. 正向退出 0；边界违规退出 1；必需输入缺失退出 2。
6. 不读取运行时会话、不连接设备、不提交、推送或发布。

## 回滚

删除闸门脚本与本批文档即可；不改变现有存储格式、密钥或缓存文件。
