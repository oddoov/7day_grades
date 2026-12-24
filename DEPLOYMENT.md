# 部署 7DG 到宝塔或独立 Linux 服务器

[返回 README](README.md) · [数据库与服务器迁移](SERVER_MIGRATION.md) · [微信小程序](miniapp/README.md) · [iOS](ios/README.md)

本指南适用于**新站点和独立空库**。目标是由 Nginx 提供 HTTPS 和静态文件，systemd 管理一个 Java 进程，MySQL 保留业务数据。宝塔可以负责网站、证书和数据库。已运行 7DG 的站点请先阅读 [迁移说明](SERVER_MIGRATION.md)。

## 1. 明确部署位置

用自己的域名替换下文的 `grades.example.invalid`。这个示例域名不会解析。建议先在测试站点把登录、权限和备份恢复跑通。

| 内容 | 示例路径或端口 | 访问范围 |
| --- | --- | --- |
| Web | `/www/wwwroot/grades.example.invalid/dist` | 网站根目录只放 `frontend/dist` 中的文件 |
| 后端 | `/opt/seven-dg/backend.jar` | root 所有，服务账号可读 |
| 配置 | `/etc/seven-dg/backend.env` | root 所有，权限 600，systemd 负责读取 |
| 工作目录 | `/var/lib/seven-dg` | `seven-dg` 服务账号可写，包含可选的 `config/` |
| HTTP 接口 | `127.0.0.1:8080` | 本机 Nginx 和本机监控服务 |
| MySQL | `127.0.0.1:3306` | 本机应用用户或受控私网 |
| 可选监控 | `127.0.0.1:8796` | 复用同域 `/monitor/` 反代 |

外网业务只需开放 HTTPS 443。HTTP 80 可用于跳转和证书验证。SSH、宝塔面板和数据库应限制管理来源。证书、环境文件、Git 工作区、JAR 和备份应放在网站根目录之外。

## 2. 从源码构建

可在本机或独立构建机完成。需要 JDK 17、Maven 3.9、Node.js 22 或 24。

```bash
git clone https://github.com/oddoov/7day_grades.git
cd 7day_grades
git rev-parse HEAD
mvn -f backend/pom.xml clean package
(cd frontend && npm ci && npm run build)
```

记录提交号。上传以下内容到服务器独立的受限目录，例如 `/var/tmp/seven-dg-release`。以下安装命令假设当前目录仍按仓库相对路径组织。用宝塔文件管理器上传时，保留相同目录结构。

- `backend/target/seven-dg-backend-0.0.1-SNAPSHOT.jar`
- `frontend/dist/`，包含 `index.html`、`assets/`、湖景背景、`LICENSE.txt` 和 `THIRD_PARTY_NOTICES.txt`
- `deploy/seven-dg.service`、`deploy/backend.env.example`、`deploy/nginx-7dg.conf`

如果已经安装 [监控服务](https://github.com/oddoov/fswl_monitor_board)，可将构建命令改为 `(cd frontend && npm ci && VITE_MONITOR_ENABLED=true npm run build)`。如有自定义改动，还需把 `VITE_SOURCE_URL` 指向对应版本的公开源码。

## 3. 宝塔中的准备工作

1. 在「软件商店」确认 Nginx 和 MySQL 8 正常。系统安装 Java 17，执行 `/usr/bin/java -version`。如宝塔使用独立 JDK，请在服务模板的 `ExecStart` 使用实际 Java 17 绝对路径。
2. 在「网站」新建纯静态站点并绑定自己的域名。设置站点目录为 `/www/wwwroot/你的域名/dist`。确认域名解析正确，申请证书、启用 HTTPS 和自动续签。
3. 在「数据库」创建独立的 UTF-8 `utf8mb4` 数据库及应用用户。仅允许应用来源连接，授予该库所需的建表、索引、变更和数据权限。使用独立 MySQL 时，可参考 [建库命令](README.md#2-创建独立空库)。
4. 打开「终端」或自己的 SSH 会话完成后续操作。以下命令以 Linux 管理员身份运行。若已使用宝塔的 Java 项目管理器来启动同一 JAR，请只保留一种进程管理方式，以免两个进程争用端口。

## 4. 创建服务账号与安装文件

以下示例适用于有 systemd 和 `useradd` 的 Linux。把 `SITE` 改成自己的域名。初次部署前确认目标目录没有需要保留的站点文件。

```bash
SITE='grades.example.invalid'
getent group seven-dg >/dev/null || groupadd --system seven-dg
id -u seven-dg >/dev/null 2>&1 || useradd --system --gid seven-dg \
  --home-dir /var/lib/seven-dg --no-create-home --shell "$(command -v nologin)" seven-dg
install -d -o root -g seven-dg -m 0750 /opt/seven-dg
install -d -o root -g root -m 0700 /etc/seven-dg
install -d -o seven-dg -g seven-dg -m 0700 /var/lib/seven-dg /var/lib/seven-dg/config
install -o root -g seven-dg -m 0640 \
  backend/target/seven-dg-backend-0.0.1-SNAPSHOT.jar /opt/seven-dg/backend.jar
install -o root -g root -m 0644 deploy/seven-dg.service /etc/systemd/system/seven-dg.service
if [ ! -e /etc/seven-dg/backend.env ]; then
  install -o root -g root -m 0600 deploy/backend.env.example /etc/seven-dg/backend.env
fi
mkdir -p "/www/wwwroot/$SITE/dist"
cp -R frontend/dist/. "/www/wwwroot/$SITE/dist/"
```

检查 Nginx 运行用户对静态文件可读、对上级目录可进入。通常静态目录权限 755、文件 644 即可。后端只需读取 JAR 并写入自己的工作目录。不要为了排查权限错误把目录改成 777。

## 5. 填写后端配置

用可信的本机编辑器打开 `/etc/seven-dg/backend.env`，按 [完整模板](deploy/backend.env.example) 填写。下面仅列出最少要核对的字段。

| 字段 | 怎么填 |
| --- | --- |
| `DB_URL` | MySQL 地址和独立库名，保留字符集与时区参数 |
| `DB_USERNAME`、`DB_PASSWORD` | 应用账号和密码，注意 MySQL 用户被授权的主机 |
| `JWT_SECRET` | 在安全终端用 `openssl rand -hex 32` 生成，保存到受控的密码管理器。以后升级沿用 |
| `BOOTSTRAP_ADMIN_PASSWORD` | 首次启动用独立强密码，至少 12 个字符、最多 72 个 UTF-8 字节。确认初始化成功后移除 |
| `SERVER_ADDRESS`、`SERVER_PORT` | 同机部署保留 `127.0.0.1` 和 `8080` |
| `PUBLIC_BASE_URL` | 完整站点来源，如 `https://grades.example.invalid`，换成你的域名，不加 `/api` |

每行格式为 `名称=值`，不加 `export`，不做命令替换。特殊字符与引号按 systemd `EnvironmentFile` 语法处理。不要用 Shell 的 `source` 加载模板，不要把程序启动参数和管理员密码一起粘贴进命令行。外部服务项目可留空。

## 6. 启动和确认初始化

```bash
systemctl daemon-reload
systemctl enable --now seven-dg.service
systemctl status seven-dg.service --no-pager
journalctl -u seven-dg.service -n 80 --no-pager
curl -fsS http://127.0.0.1:8080/api/site-content
```

首次启动会建表，确认日志中迁移成功且进程持续运行。若缺少首次密码，程序会在初始化阶段退出。补齐后可重新启动，已完成的迁移不会重复执行。

在完成 HTTPS 配置并成功登录后，从 `backend.env` 删除 `BOOTSTRAP_ADMIN_PASSWORD` 整行，再执行 `systemctl restart seven-dg.service` 并重新登录验证。仅修改环境文件时重启即可，修改了单元文件才需要再执行 `systemctl daemon-reload`。

## 7. 配置 Nginx

### 宝塔托管的网站

在网站设置中备份当前配置。打开 [nginx-7dg.conf](deploy/nginx-7dg.conf)，合并其中的 `client_max_body_size`、`location /api/`、`location ^~ /assets/` 和 `location /` 到已有 HTTPS 的 `server`。已存在相同路径时编辑原有规则，保留面板生成的证书、续签和其他业务配置。不要为同一域名重复添加整个 `server`。

- `/api/` 反代到 `http://127.0.0.1:8080/api/`，保留 Host 和 `X-Forwarded-Proto`。不要缓存含有用户数据的响应。
- `/` 通过 `try_files $uri $uri/ /index.html` 支持浏览器刷新子路由。若宝塔的伪静态规则已有相同回退，合并成一处。
- `/assets/` 使用构建哈希文件名。`index.html` 使用重新验证缓存策略，避免发版后读取旧资源。
- 已装监控的站点应保留已有 `/monitor/` 路由。监控运行在自己的端口，不能让 SPA 回退截获该路径。
- Nginx 请求上限为 3 MB，Spring 单文件上限为 2 MB。证书自动验证路径按宝塔原配置保留。

使用宝塔的配置检查与重载功能。宝塔的 Nginx 可能位于 `/www/server/nginx/sbin/nginx`，以实际使用的实例为准。

### 独立 Nginx

将模板中的域名、证书绝对路径和静态根目录改成实际值，确认有效证书已经就位。将配置放入主配置实际包含的目录，再检查并重载。

```bash
nginx -t && systemctl reload nginx
```

## 8. 验收清单

- [ ] `https://你的域名/api/site-content` 返回 JSON。浏览器访问 `/login` 能显示背景图，刷新 `/grades` 也能回到应用。
- [ ] 使用管理员密码登录，删除引导变量后重启，账号继续可用。未授权访问业务接口得到 401 或 403。
- [ ] 使用虚构名单验证建班、教师绑定、学生与家长可见性。用测试数据检查发布和撤回，验收前保持外部通知关闭。
- [ ] 从外网无法直连数据库、8080 或 8796。确认网站根目录没有后端配置、源码压缩包或数据库文件。
- [ ] 登录页和登录后的「查看源码」均可用，`/LICENSE.txt` 和 `/THIRD_PARTY_NOTICES.txt` 可以读取。
- [ ] 如启用监控，管理员总览出现服务器状态，其他角色无法通过监控摘要鉴权。

## 9. 更新、故障与回退

更新前保存旧版 JAR、静态文件、环境文件、数据库和工作目录，记录原提交号。在数据库副本验证新版，安排维护窗口，等待同步或阅卷任务结束。不要同时启动两个指向同一生产库的同步实例。

| 现象 | 优先检查 |
| --- | --- |
| Java 服务反复退出 | `journalctl -u seven-dg -n 100 --no-pager` 中的原因，JDK 版本、密钥长度、库权限、JAR 路径 |
| 502 | `curl http://127.0.0.1:8080/api/site-content` 是否成功，反代端口、SELinux 和进程状态 |
| 静态资源 403 | Nginx 用户的目录访问权限、站点防跨站设置、上传目录是否多了一层 `dist` |
| API 返回 HTML | `/api/` 反代被 SPA 回退或其他匹配规则覆盖 |
| 登录 403 | 站点来源、`PUBLIC_BASE_URL` 和代理转发的协议是否一致 |
| 413 | 文件大小，以及 Nginx 和后端各自的请求上限 |
| 同步卡住 | 查看 [后台任务与重试](deploy/score-sync-timeout-20261103.md)，避免重复提交 |
| 线路配置保存失败 | `seven-dg` 是否可写 `/var/lib/seven-dg/config`，详见 [线路说明](deploy/seven-day-routes.md) |

如新旧数据库结构不兼容，应恢复经过验证的同一时间点的数据库、应用和配置。回退前核对上线后是否已有新增数据，防止覆盖新记录。详情见 [迁移与恢复](SERVER_MIGRATION.md)。
