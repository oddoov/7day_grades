# 7DG 成绩分析平台

[![License AGPL-3.0-only](https://img.shields.io/badge/License-AGPL--3.0--only-254f95.svg)](LICENSE)
[![Java 17](https://img.shields.io/badge/Java-17-266845.svg)](backend/pom.xml)
[![React 19](https://img.shields.io/badge/React-19-167a98.svg)](frontend/package.json)
[![MySQL 8](https://img.shields.io/badge/MySQL-8-22658d.svg)](backend/src/main/resources/db/migration)
[![iOS 17+](https://img.shields.io/badge/iOS-17%2B-374151.svg)](ios/README.md)
[![微信小程序](https://img.shields.io/badge/WeChat-Mini_Program-16824a.svg)](miniapp/README.md)

7DG 是一套可自行部署的成绩管理与分析系统。老师可以比较班级表现、跟踪个人进退步、查看小题得分，管理员可以控制成绩的发布与撤回，学生和家长可以查看已发布且与自己绑定的成绩。

**[本地启动](#本地启动) · [宝塔和 Linux 部署](DEPLOYMENT.md) · [已有数据库迁移](SERVER_MIGRATION.md) · [iOS](ios/README.md) · [微信小程序](miniapp/README.md) · [监控面板](https://github.com/oddoov/fswl_monitor_board)**

![7DG 湖光主题登录页，演示环境未填写账号](docs/images/login.webp)

> [!IMPORTANT]
> 首次体验只需 Java、MySQL 和 Node.js。空库启动时自行设置管理员密码，仓库没有通用密码、学生名单或成绩档案。外部平台、微信、AI 和监控均可暂不配置。
>
> 已运行其他版本的站点，请先读 [迁移说明](SERVER_MIGRATION.md)。公开版删除了 V1 中的预置账号和业务数据，旧库可能出现 Flyway 校验和不一致。请在隔离环境验证后再迁移。

## 界面预览

下面的分析页面使用 3 个虚构班级、18 名演示学生和 4 场模拟周测。仓库只保留截图，全新安装不会自动写入演示成绩。

| 班级对比 | 个人进退步 |
| --- | --- |
| [![班级平均分、分数范围和相对全年级的差距](docs/images/class-comparison.webp)](docs/images/class-comparison.webp) | [![单个演示学生的分数与排名变化](docs/images/progress.webp)](docs/images/progress.webp) |

<details>
<summary>展开查看成绩、空库总览和手机登录页</summary>

![按班级、考试、科目及学生筛选成绩](docs/images/grades.webp)

![第一次启动后的管理员总览](docs/images/overview.webp)

<img src="docs/images/mobile-login.webp" width="285" alt="手机浏览器上的湖光登录界面">

</details>

## 功能与权限

| 业务 | 可以完成的工作 |
| --- | --- |
| 成绩 | 按考试、班级、科目和学生筛选，查看总分、单科、排名、个人趋势，导出表格 |
| 发布与通知 | 按整场考试发布或撤回可见性，单独发送成绩通知，保留操作记录 |
| 教学分析 | 比较各班均分与分差，查看个人进退步，管理学习小组，观察各科表现 |
| 试卷 | 在授权范围内查询小题分、薄弱题与答题卡，查看相似答题提示 |
| 纪律与家校 | 记录违纪事项和扣分，按范围查询统计，接入微信订阅通知 |
| AI 辅助 | 基于成绩或答题卡生成分析，按配置给出评分建议，管理阅卷任务 |
| 系统管理 | 用户与班级绑定、功能授权、站点文案、Logo、水印、同步任务和操作日志 |
| Web 外观 | 湖光、经典、人文三种主题，湖光登录页支持日间与夜间切换 |
| 服务器状态 | 可选接入 [FUTSU 监控面板](https://github.com/oddoov/fswl_monitor_board)，从总览打开多台 Linux 和 Windows 服务器的状态页 |

### 五种角色

| 角色 | 默认的数据范围 | 管理边界 |
| --- | --- | --- |
| `ADMIN` 管理员 | 全局 | 管理账号、分配权限、设置站点资源与同步线路，拥有全部功能 |
| `DIRECTOR` 主任 | 跨班与年级视图 | 可按授权使用教学与管理功能，发布成绩需单独授权 |
| `TEACHER` 教师 | 以所绑定班级为主 | 按授权进行教学分析、同步和管理，发布成绩需单独授权 |
| `STUDENT` 学生 | 账号绑定的本人 | 查看已发布的本人成绩及获准查看的个人记录 |
| `PARENT` 家长 | 账号绑定的学生 | 查看已发布的相关成绩和获准查看的记录，可按配置订阅消息 |

管理员在「用户管理」编辑角色、绑定关系和功能权限。每个接口还会经过 [Spring Security](backend/src/main/java/top/itfswl/sevendg/config/SecurityConfig.java) 和业务服务的校验。账号角色、数据绑定与功能授权均需核对。教师和主任默认拥有多项操作权限，上线前请按岗位逐项收紧，并用各角色的测试账号验收。

**发布、通知、撤回是三步独立操作。** 保存或同步成绩后，先由具有 `GRADE_PUBLISH` 的人员核对并发布。本场考试的发布范围覆盖全部班级。需要通知时再由具有 `GRADE_NOTIFY` 的人员发送。撤回会阻止后续查看，无法收回已送达的消息或导出文件。详见 [发布与权限](deploy/grade-publication-20260928.md)。

## 系统架构

```mermaid
flowchart LR
    Web["React Web"] --> HTTPS["Nginx · HTTPS"]
    iOS["iOS · SwiftUI"] --> HTTPS
    WX["微信小程序"] --> HTTPS
    HTTPS -->|"/api/"| API["Spring Boot · Java 17"]
    API --> DB[("MySQL 8 · Flyway")]
    API -. "按需" .-> Sync["授权成绩平台"]
    API -. "按需" .-> Provider["微信 / AI 服务"]
    HTTPS -. "/monitor/" .-> Monitor["FUTSU 监控"]
    Monitor -. "校验管理员身份" .-> API
```

后端通过 Spring Security、BCrypt 和 JWT 处理身份，JPA 访问 MySQL，Flyway 管理 V1 至 V20 的数据库版本。前端使用 React 19、TypeScript 与 Vite。三端共享同一套 API，各自按场景提供界面。Python Excel 导出程序可独立运行。

| 目录 | 从哪里开始读 |
| --- | --- |
| [backend](backend) | [配置](backend/src/main/resources/application.yml) · [API 控制器](backend/src/main/java/top/itfswl/sevendg/controller) · [数据库迁移](backend/src/main/resources/db/migration) · [测试](backend/src/test) |
| [frontend](frontend) | [路由与导航](frontend/src/app/App.tsx) · [功能权限](frontend/src/lib/permissions.ts) · [请求封装](frontend/src/lib/api.ts) · [主题](frontend/src/styles/themes) |
| [ios](ios/README.md) | Xcode 工程、SwiftUI 页面与 API 客户端 |
| [miniapp](miniapp/README.md) | 原生微信小程序、页面注册与请求工具 |
| [deploy](deploy) | systemd 服务、Nginx HTTPS 模板、环境变量和运维说明 |
| [7day_grade_crawling.py](7day_grade_crawling.py) | 经授权的独立成绩汇总工具，输出 Excel |
| [grade-management.html](grade-management.html) | 早期静态页面原型，只显示示例数据 |
| [tools](tools) | 小程序静态检查、前端第三方声明、项目说明文档生成 |

更完整的表关系、同步流程、权限过滤、分析方式和接口导航见 [项目逻辑说明](PROJECT_LOGIC.md)。

## 本地启动

### 1. 环境准备

- JDK 17，Maven 3.9，MySQL 8.0.18 或更高版本。下面的建库命令使用 MySQL 的随机密码功能，建议使用 MySQL 8.4。
- Node.js 22 或 24 及 npm。只运行已构建的后端时不需要 Node.js。
- 下文使用 Bash。在 macOS 的 zsh 终端中可先输入 `bash`。使用 Windows 时可用 WSL，也可以在 IDE 的运行配置中设置相同的后端环境变量。

```bash
git clone https://github.com/oddoov/7day_grades.git
cd 7day_grades
java -version
mvn -version
node -v
mysql --version
```

### 2. 创建独立空库

通过本机管理员会话运行 `mysql -u root -p`，逐条执行下面的 SQL。数据库用户只授予该库权限，Flyway 需要在其中建表和修改索引。

```sql
CREATE DATABASE seven_dg CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'seven_dg'@'127.0.0.1' IDENTIFIED BY RANDOM PASSWORD;
GRANT ALL PRIVILEGES ON seven_dg.* TO 'seven_dg'@'127.0.0.1';
```

将 MySQL 返回的随机密码保存到密码管理器。若使用宝塔创建数据库，直接使用面板分配的独立库名、账号、密码及允许来源即可。不要复用其他系统的业务库或数据库管理员账号。

### 3. 启动后端

在仓库根目录的第一个终端执行以下命令。隐藏输入的第一个密码来自上一步，第二个密码用于网站的 `admin` 账号。临时测试可用 `openssl rand -hex 32` 生成独立密钥，长期环境请安全保存并在每次启动时使用同一值。

```bash
export DB_URL='jdbc:mysql://127.0.0.1:3306/seven_dg?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai'
export DB_USERNAME=seven_dg
read -rs -p 'MySQL 应用密码 > ' DB_PASSWORD
printf '\n'
export DB_PASSWORD
export JWT_SECRET="$(openssl rand -hex 32)"
export PUBLIC_BASE_URL='http://127.0.0.1:5173'
read -rs -p '首次管理员密码 > ' BOOTSTRAP_ADMIN_PASSWORD
printf '\n'
export BOOTSTRAP_ADMIN_PASSWORD
mvn -f backend/pom.xml clean package
java -jar backend/target/seven-dg-backend-0.0.1-SNAPSHOT.jar
```

- 空库启动先执行 20 个迁移。`users` 表为空时，[初始化程序](backend/src/main/java/top/itfswl/sevendg/config/InitialAdministrator.java) 创建一个启用的 `admin` 管理员，密码以 BCrypt 保存。密码至少 12 个字符，最多 72 个 UTF-8 字节。
- 第一次登录成功后，在第一个终端按 `Ctrl+C` 停止服务，执行 `unset BOOTSTRAP_ADMIN_PASSWORD`，再运行上面最后一行 `java -jar` 命令。已有用户时引导密码不会重置任何账号。
- Spring Boot 默认只监听 `127.0.0.1:8080`。在另一终端执行 `curl -fsS http://127.0.0.1:8080/api/site-content`，应得到公开站点文案 JSON。接口文档可在本机访问 [Swagger UI](http://127.0.0.1:8080/swagger-ui.html)。

### 4. 启动 Web

在第二个终端进入刚克隆的仓库根目录。

```bash
cd frontend
npm ci
npm run dev -- --strictPort
```

打开 [http://127.0.0.1:5173](http://127.0.0.1:5173)，用 `admin` 和刚设置的密码登录。Vite 会将 `/api` 代理到 `127.0.0.1:8080`。如果改用 `localhost`、其他端口或域名，记得同步调整 `PUBLIC_BASE_URL`。初始没有考试、学生或操作日志，两个 SMTP 模板均停用。

### 5. 登录后先做什么

1. **核对站点。** 在「设置」里检查文案、Logo、水印和外部服务配置。先保持外部通知和自动任务关闭。
2. **准备班级。** 管理员进入「小组分析」，在空库中选择年级，填写首个班级编码，粘贴名单并点击「创建班级并导入名单」。也可使用授权成绩平台同步班级和学生。推荐每行使用唯一学号和姓名，例如 `DEMO01 示例甲`。同一学号会更新已有记录，导入名单本身不会产生考试成绩。
3. **创建账号。** 从「用户管理」创建教师、学生与家长账号。教师绑定管理班级，学生和家长绑定具体学生。为需要发布成绩的教职工单独开启相应权限。
4. **验证可见范围。** 用测试账号检查未发布、已发布、撤回三种状态，再决定是否启用真实通知。对照学号、班级与考试快照，特别留意转班和同名学生。

## 配置参考

[后端基础模板](backend/.env.example) 和 [完整部署模板](deploy/backend.env.example) 只列出配置项。Spring Boot 不会自动加载这两个文件。向进程传入环境变量，或交由 systemd 的 `EnvironmentFile` 读取。直接在 Shell 里赋值时请像上文一样给 JDBC URL 加引号，模板里的 `&` 有特殊含义。

| 变量 | 用途与默认值 |
| --- | --- |
| `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` | 默认连接 `127.0.0.1:3306/seven_dg`，账号 `seven_dg`，需提供应用密码 |
| `JWT_SECRET` | 必填且无默认值。至少 32 个非空格可打印 ASCII 字符，建议用随机生成的 64 位十六进制串 |
| `BOOTSTRAP_ADMIN_PASSWORD` | 仅首次空用户表引导时需要，初始化后移除 |
| `JWT_ISSUER` | 默认 `seven-dg`，访问令牌有效期默认 120 分钟 |
| `SERVER_ADDRESS`、`SERVER_PORT` | 默认 `127.0.0.1`、`8080` |
| `PUBLIC_BASE_URL` | 站点来源，包含协议和非默认端口，不加 `/api` 或路径。生产填写自己的 HTTPS 域名 |
| `SEVEN_DAY_USER_CODE`、`SEVEN_DAY_PASSWORD`、`SEVEN_DAY_SCHOOL_CODE` | 可选，授权同步的账号、密码、学校代码 |
| `SEVEN_DAY_BASE_URL`、`SEVEN_DAY_GRADE`、`SEVEN_DAY_EXAM_TYPE` | 默认 `https://fx.7net.cc`、`G2`、`周测`。核实学校的年级和班级编码 |
| `SEVEN_DAY_REQUEST_TIMEOUT`、`SEVEN_DAY_REQUEST_MAX_ATTEMPTS` | 默认 `90s`、`3`，仅对允许重试的查询生效 |
| `WECHAT_MINIAPP_APP_ID`、`WECHAT_MINIAPP_SECRET`、`WECHAT_*_TEMPLATE_ID` | 可选，微信登录、手机号授权和订阅消息配置，字段键见完整模板 |
| `AI_REVIEW_API_BASE_URL`、`AI_REVIEW_API_KEY`、`AI_REVIEW_MODEL_NAME` | 可选，文本服务的地址、密钥、模型名 |
| `AI_VISION_API_BASE_URL`、`AI_VISION_API_KEY`、`AI_VISION_MODEL_NAME`、`AI_VISION_MAX_IMAGES` | 可选，视觉服务配置。默认最多使用 3 张图片 |
| `MAIL_HOST`、`MAIL_PORT`、`MAIL_USERNAME`、`MAIL_PASSWORD` | Spring Mail 基础参数。SMTP 模板和业务通知需分别核实 |

`JWT_SECRET` 还用于服务端保存的阅卷凭据。随意更换会使已有会话失效，并可能需要重新录入外部账号密码。备份时应把密钥与数据库分开妥善保管。

前端变量见 [frontend/.env.example](frontend/.env.example)，可放在被 Git 忽略的 `frontend/.env.local` 中。`VITE_API_BASE_URL` 默认 `/api`，`VITE_SOURCE_URL` 指向实际运行版本的公开源码，`VITE_MONITOR_ENABLED` 默认 `false`。变更后重新启动 Vite 或重新构建。**浏览器可读取所有使用中的 `VITE_*` 配置，请勿把密钥写进去。**

## 可选服务

### 成绩同步和试卷

只接入有合法授权的数据源。确认学校允许的账号、班级、用途和范围后，先用一个班级、一场考试验证。内置班级编码是示例约定，请先检查 [SevenDayProperties](backend/src/main/java/top/itfswl/sevendg/config/SevenDayProperties.java) 和 [同步服务](backend/src/main/java/top/itfswl/sevendg/service/impl/SevenDaySyncService.java)。

「设置」中的后台同步任务会保存进度与结果。刷新页面后可继续查看最近任务。当前任务互斥限于单个后端实例。遇到上游拒绝、限流或身份核验时停止并联系数据提供方。参阅 [超时与重试](deploy/score-sync-timeout-20261103.md) 和 [授权网络设置](deploy/seven-day-routes.md)。

### 微信和 AI

[微信小程序说明](miniapp/README.md) 涵盖合法请求域名、AppID、手机号绑定和订阅模板。微信订阅需要用户同意，发送前请核对接收账号、绑定学生和通知内容。

AI 分析可能把成绩、题目或答题卡发送给配置的服务商。启用前应完成数据最小化、授权、留存与服务商审查。**自动阅卷可以向外部平台提交分数。** 初次验证请使用隔离环境、只生成建议并人工复核。相似答题提示和模型输出不能单独作为处分或最终评分依据。

### 与服务器监控面板联动

[oddoov/fswl_monitor_board](https://github.com/oddoov/fswl_monitor_board) 是独立部署的监控服务，复用 7DG 管理员登录。按监控仓库的说明安装到同一个 HTTPS 站点并保留 `/monitor/` 反代。以后更新 7DG 前端时，可在 `frontend` 目录执行以下构建命令，让页面继续加载监控组件。

```bash
VITE_MONITOR_ENABLED=true npm run build
```

启用后，管理员总览页会加载 `/monitor/7dg-status.js` 并读取 `/monitor/api/summary`。监控后端向 `/api/auth/permissions` 校验身份。本地开发默认将监控请求转发至 `127.0.0.1:8796`。没有部署监控时保留默认设置即可。

### Python 导出与文档工具

在仓库根目录创建虚拟环境。只运行 Java 后端和 Web 时可跳过。

```bash
python3 -m venv .venv
source .venv/bin/activate
python -m pip install -r requirements.txt
python tools/build_project_logic_docx.py
```

`python 7day_grade_crawling.py` 会读取上文的三个 `SEVEN_DAY_*` 凭据变量和年级，向已配置的外部平台请求数据，默认汇总最近 5 场考试的六科成绩。运行前确认脚本中的学科与班级映射，只选择授权班级。留空会请求全部可见班级。Excel 在当前目录生成，导出文件、文档和配置均应留在受控的本地环境。

## 构建与验证

在仓库根目录执行。前端产物在 `frontend/dist/`，后端产物在 `backend/target/`。

```bash
mvn -f backend/pom.xml clean package
(cd frontend && npm ci && npm run build)
node tools/check_miniapp.mjs
python3 -m py_compile 7day_grade_crawling.py tools/*.py
```

[小程序检查脚本](tools/check_miniapp.mjs) 校验 JavaScript 语法、JSON、页面注册与本地依赖。iOS 构建命令见 [iOS 指南](ios/README.md)。真机交互、微信授权和外部服务仍需在自己的测试环境验收。

## 故障排查

| 现象 | 处理方法 |
| --- | --- |
| 启动后立刻退出 | 从最后一段异常检查数据库连接、`JWT_SECRET` 和首次管理员密码。Spring 输出启动时间后仍可能因为引导失败而退出 |
| 登录返回 403 | 核对浏览器地址与 `PUBLIC_BASE_URL` 的协议、主机和端口，检查 Nginx 是否保留 Host 与转发协议 |
| 登录后看不到考试 | 先区分空库、尚未同步和未发布。检查角色的 `GRADE_VIEW`、学生绑定及考试可见性 |
| 教师看不到本班的历史成绩 | 检查管理班级、班级编码和考试快照。快照名称存在时优先参与过滤，例如 `D01班` 可匹配 `D01`，别名未必能匹配 |
| 刷新子页面显示 404 | 为 Web 添加 SPA 回退。`/api/` 与 `/monitor/` 应各自进入对应后端 |
| Flyway 报 checksum mismatch | 暂停升级，保留原程序与数据库副本，按 [迁移说明](SERVER_MIGRATION.md) 比较迁移文件与历史 |
| 小程序请求失败 | 检查 HTTPS 证书、微信后台合法域名和 `miniapp/app.js` 中的 `/api` 地址 |
| AI 或同步不可用 | 检查服务端环境变量、权限与操作日志。对外分享前去除姓名、考号、Cookie、令牌和原始回包 |

## 数据安全与参与贡献

- 只在具备授权的环境处理学生信息。限制数据库、备份、日志、阅卷账号和导出文件访问，制定清理周期。真实学生信息不得出现在公开 Issue、截图、PR 或测试夹具中。
- `.gitignore` 已排除环境文件、常见密钥、成绩表、数据库转储、构建包及本地签名配置。每次推送前仍需检查 `git diff --cached`。已泄露的密钥应立即轮换。
- 欢迎提交改进。请说明改动影响的角色、复现步骤和验证方式。变更数据库时追加新的 Flyway 版本，保持已发布迁移不变。修改前端依赖后运行 `python3 tools/frontend_notices.py` 更新 [第三方许可](THIRD_PARTY_NOTICES.txt)。
- 项目使用第三方平台提供的接口。部署者需要自行取得服务授权，遵守各平台条款和适用的数据保护要求。

## 开源许可

本项目自有代码和随附自有素材按 [GNU Affero General Public License v3.0 only](LICENSE)（`AGPL-3.0-only`）发布。第三方依赖保留各自许可。Web 构建会附带 `LICENSE.txt` 和 `THIRD_PARTY_NOTICES.txt`。

如果修改本程序后通过网络向用户提供交互服务，请按照 AGPL 第 13 条向所有远程交互用户显著提供免费获取该运行版本完整对应源码的途径，包括相关构建与安装脚本。部署修改版时，请同步更新 Web 的 `VITE_SOURCE_URL`、iOS 的 `sourceURL` 和微信小程序的 `sourceUrl`。源码中不应包含私密配置、真实账号、学生数据或第三方密钥。
