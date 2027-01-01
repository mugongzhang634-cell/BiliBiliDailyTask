# Android 环境审计 APK

独立只读检测应用，不申请 Root 权限、不执行 su 命令、不修改系统。

## 检测范围
- Root 常见路径、构建标签与可见系统修改痕迹
- Bootloader 状态属性（flash.locked / vbmeta.device_state / verifiedbootstate）
- AVB / Verified Boot 属性、Virtual A/B、动态分区与 slot 信息
- Android Keystore 硬件保护能力，以及是否返回 Key Attestation 扩展
- 常见模块目录、注入框架与系统属性痕迹

## 重要限制
这是普通 Android 应用权限下的本地检查。Root 隐藏、属性 Hook、内核级修改可以影响结果。BL 属性不是硬件可信证明；Key Attestation 扩展存在也不代表证书链已验证或 RootOfTrust 已可信验证。完整验证需要可信服务端校验证书链和 RootOfTrust。结果应视为诊断线索，不是设备安全认证。

## 构建
GitHub Actions 工作流 Build Android APK 会同时构建本项目和 BiliBili 辅助应用，并分别上传 APK artifact。
