# 7DG iOS 客户端

[返回项目首页](../README.md) · [后端部署](../DEPLOYMENT.md) · [完整许可](../LICENSE)

使用 SwiftUI 的原生 iPhone 与 iPad 工程，最低部署版本为 iOS 17。客户端直接请求 7DG 的 `/api` 接口。主要页面包括总览、成绩、小组、小题分、同步、AI 分析、违纪、账号和用户功能授权。实际入口取决于当前角色及后端授权。

## 连接自己的站点

1. 确认你自己的 HTTPS 站点已经上线，`/api/site-content` 可返回 JSON，测试账号能在 Web 登录。
2. 在 [SevenDG/ContentView.swift](SevenDG/ContentView.swift) 顶部修改 `apiBaseURL`，把 `https://grades.example.invalid/api` 替换为自己的完整 API 地址。末尾保留 `/api`，不再加斜杠。真机中的 `127.0.0.1` 指向手机自身。
3. 若发布了修改版本，将同文件的 `sourceURL` 指向实际运行版本的公开源码。登录和账号页均提供「查看源码」入口。
4. 打开 [SevenDG.xcodeproj](SevenDG.xcodeproj)。选择 `SevenDG` scheme 和 iOS 17 以上的模拟器，按 `⌘R` 运行。使用测试账号核对菜单与成绩可见性。
5. 真机调试时，进入目标的 **Signing & Capabilities**，选择自己的 Team 并设置唯一 Bundle Identifier。证书、描述文件和本地用户配置不能随源码发布。

## 命令行构建

在仓库根目录使用已安装 iOS Simulator SDK 的 Xcode 执行。

```bash
xcodebuild -project ios/SevenDG.xcodeproj \
  -scheme SevenDG -configuration Debug \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath "$PWD/ios/DerivedData" \
  CODE_SIGNING_ALLOWED=NO build
```

该命令验证模拟器目标编译。安装到真实设备、归档、签名、隐私说明和分发许可需要单独完成。

## 发布前检查

- 用教师、学生与家长测试账号分别核对数据范围，确认成绩发布和撤回后能正确刷新。模拟器网络与真机网络都要检查证书链、域名和 API 路径。
- 账号资料与令牌当前通过 `UserDefaults` 保存，切换环境前退出并清理测试会话。实际部署前按学校的设备和数据保护要求评估 Keychain、设备锁、截屏和会话清理策略。
- 切勿把数据库、JWT、微信或 AI 的服务端密钥写进应用。调试日志、崩溃报告和测试截图同样需要保护个人信息。
- 分发应用前确认所选渠道的条款与 [AGPL-3.0-only](../LICENSE) 相容，备妥对应源码、构建说明及所需许可声明。
