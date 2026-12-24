# 7DG 微信小程序

[返回项目首页](../README.md) · [后端配置](../deploy/backend.env.example) · [部署指南](../DEPLOYMENT.md)

使用原生微信小程序，页面入口见 [app.json](app.json)。包括登录、成绩、小组分析、AI 分析、违纪、账号、用户授权、班级对比、个人进退步和站点素材管理。账号权限及已发布考试范围由后端统一控制。

## 导入项目

1. 先部署好可从手机访问的 HTTPS 站点。浏览器访问 `https://你的域名/api/site-content`，确认得到 JSON。
2. 在微信开发者工具中导入整个 `miniapp` 目录，目录下直接包含 `app.js` 和 `project.config.json`。项目使用原生框架，无需额外构建 npm 依赖。
3. [project.config.json](project.config.json) 中的 `touristappid` 是占位值。需要真机授权或发布时，请在本地工作副本使用自己登记的小程序 AppID。保持域名校验开启，上传源码映射默认关闭。
4. 修改 [app.js](app.js) 的 `globalData.apiBaseUrl`，替换为站点的 HTTPS 地址并保留 `/api`。在微信公众平台配置 request 合法域名，填写协议和域名，不含 `/api` 路径。如需下载文件或图片，按实际调用配置相应的合法域名。
5. 如运行修改版，更新 `globalData.sourceUrl`。登录页与账号页的「复制源码地址」会在用户点击后复制这一网址。
6. 先用账号密码及虚构的测试账号验证基本功能。微信登录、手机号能力与订阅消息需另外完成服务端配置并通过微信的资格审核。

## 微信身份与订阅消息

服务端变量只保存在后端受限配置中。更改后重启 Java 服务。微信 AppSecret 不得写入小程序目录。

| 能力 | 配置与验收 |
| --- | --- |
| 微信登录 | `WECHAT_MINIAPP_APP_ID` 与客户端登记的 AppID 一致，设置 `WECHAT_MINIAPP_SECRET`。已绑定用户可用微信登录 |
| 手机号登录 | 需要小程序具备手机号授权能力。先由管理员核对用户资料与手机号归属，在用户授权后由后端匹配和绑定 |
| 违纪通知 | 配置 `WECHAT_DISCIPLINE_TEMPLATE_ID`、`WECHAT_DISCIPLINE_PAGE` 及四个字段键，默认跳转 `pages/discipline/index` |
| 成绩通知 | 配置 `WECHAT_GRADE_TEMPLATE_ID`、`WECHAT_GRADE_PAGE` 和 `WECHAT_GRADE_*_KEY`，默认跳转 `pages/grades/index` |

模板 ID 默认留空。请根据自己审核通过的模板逐个核对字段类型和编号。订阅结果由用户决定，发送还取决于模板、授权次数、绑定关系及微信返回结果。成绩可见性与通知发送分开管理，先发布再通知。仅使用获授权的测试接收人验收。

## 校验与排错

在仓库根目录执行以下命令。

```bash
node tools/check_miniapp.mjs
```

脚本检查 JSON、JavaScript 语法、注册页面和本地引用。接着在微信开发者工具和真机上核对以下项目。

- 域名证书和请求路径正确。遇到 `request:fail` 时先核对合法域名、设备网络和证书，不要长期关闭校验。
- 账号密码、已绑定微信登录、手机号登录和用户拒绝授权时的提示各自符合预期。
- 退出和令牌过期后无法继续访问前一账号的数据。更换 API 地址前请清除开发者工具和设备上的旧缓存。
- 未绑定学生、未发布成绩和无权限用户均不会看到不属于自己的记录。对真实用户发布前完成微信平台隐私保护指引和必要的授权说明。
- 上传前检查 `project.private.config.json`、本地调试配置、会话记录和截图，确保没有账号密码或学生信息进入版本库及发布包。
