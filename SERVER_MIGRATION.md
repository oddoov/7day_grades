# 服务器迁移与数据库兼容性

[返回 README](README.md) · [首次部署](DEPLOYMENT.md) · [Flyway 脚本](backend/src/main/resources/db/migration)

## 先判断你的场景

| 场景 | 建议做法 |
| --- | --- |
| 新建测试站点 | 创建独立空库，按 [首次部署](DEPLOYMENT.md) 配置 |
| 同一公开版本迁往另一台服务器 | 恢复完整数据库，包括 `flyway_schema_history`，使用相同程序、配置和密钥验收。迁完再独立安排升级 |
| 公开版本之间升级 | 在备份副本中运行目标版，检查历史迁移校验和及新增迁移，确认业务正常后安排维护窗口 |
| 从旧的内部版本迁往公开版 | 保留原生产环境。使用独立迁移演练库验证差异，不能直接将公开版指向旧生产库 |

> [!WARNING]
> 公开版 `V1__init_schema.sql` 已移除预置账号、密码哈希和示例业务记录。即使迁移文件名相同，旧版本记录的 checksum 也可能不同。不要删除 Flyway 历史、关闭校验或直接在生产上执行 `repair` 来跳过差异。公开版默认关闭对已有非空 schema 的自动基线化。

## 1. 盘点与备份

1. 记录当前提交、JAR 与 Web 版本、Java 和 MySQL 版本、数据库名、字符集、时区、已应用的迁移、站点域名、Nginx 与 systemd 配置。
2. 等待正在运行的同步、发布、通知和自动阅卷任务结束。计划迁移时暂停写入，记录最后一条有效业务操作和回退时间点。
3. 在受限目录保存独立的数据库备份。下面的示例适用于 InnoDB，导出期间避免表结构变更。按实际环境调整库名、账号与连接方式。

```bash
umask 077
backup_dir="$(mktemp -d)"
printf '受保护的本地备份目录 %s\n' "$backup_dir"
mysqldump -h 127.0.0.1 -u seven_dg -p \
  --single-transaction --quick --no-tablespaces --hex-blob \
  --default-character-set=utf8mb4 --set-gtid-purged=OFF \
  seven_dg > "$backup_dir/seven_dg.sql"
```

检查命令退出码和备份大小，在独立环境做恢复演练。将备份加密后移到受控的持久存储，临时目录可能被系统清理。若有额外的存储过程、事件、用户或授权，单独由数据库管理员核对。

4. 安全备份 `/etc/seven-dg/backend.env`、`/var/lib/seven-dg/config/`、服务单元和站点配置。老安装的路径可能不同，可用 `systemctl show seven-dg -p WorkingDirectory -p ExecStart` 确认。避免把含密钥的输出发到公开场合。
5. 在数据库之外独立保护 `JWT_SECRET`。当前 [CredentialCipherService](backend/src/main/java/top/itfswl/sevendg/service/impl/CredentialCipherService.java) 同时依赖该值。更换后 JWT 会失效，已有阅卷账号的加密密码可能无法读取。旧密钥过短、已泄露或不符合新要求时，应安排新密钥、重新登录和重新录入外部凭据，不要降低密钥要求。

## 2. 在隔离环境核对

新建独立数据库及仅能访问该库的临时用户。使用副本时默认禁用外部投递，移除微信、邮件、AI 和成绩平台的实际授权，并在网络层隔离业务出口。真实数据副本需遵循与生产同等的访问限制。

```bash
mysql -h 127.0.0.1 -u seven_dg_restore -p seven_dg_restore < "$backup_dir/seven_dg.sql"
```

连接到恢复库，核对版本与关键表的记录数。以下是只读检查，按旧库实际存在的表选用。

```sql
SELECT DATABASE(), VERSION();
SELECT installed_rank, version, script, checksum, success
FROM flyway_schema_history ORDER BY installed_rank;
SELECT role_type, COUNT(*) AS accounts FROM users GROUP BY role_type;
SELECT COUNT(*) AS students FROM students;
SELECT COUNT(*) AS exams FROM exams;
SELECT COUNT(*) AS scores FROM exam_scores;
SELECT COUNT(*) AS publications FROM grade_publications;
```

**如果 V1 或其他已应用迁移不一致**，先保留旧程序和完整备份，逐一比较旧版对应 SQL、表定义、索引、快照字段和约束。可以在另一套空库运行公开版迁移，再由有权限的维护者按表设计数据迁移。保留主键和绑定关系，验证账号、学生、班级、成绩快照、发布状态、权限和通知去重记录。新库应保留自身的 Flyway 历史。演练用管理员与原库用户发生冲突时需事先制定 ID 和权限映射。

如果无法还原旧版本脚本或无法解释差异，请继续使用原服务，先完成兼容性评估。不同来源的旧数据库没有通用的一键转换命令。

## 3. 切换与恢复

- 在新服务器部署相同版本，确认服务用户对 `/var/lib/seven-dg/config` 有读写权限。若更换域名，更新证书、`PUBLIC_BASE_URL`、微信合法域名、iOS 地址和可选监控的站点配置。
- 在隔离环境验证管理员登录、教师班级范围、学生和家长绑定、未发布成绩不可见、历史分数及排名、Logo 与水印。验证操作仅使用测试身份与可控数据。
- 确认旧站停止写入，完成最后一次同步或备份恢复。避免新旧站同时发送通知或执行后台任务。先切小范围流量，观察登录、错误率和操作日志，再完成流量切换。
- 异常时先停止新站写入并保留故障现场。核实切换后的新增记录，按预定时间点恢复相互匹配的数据库、程序和配置。未确认数据差异前不要覆盖任何仍有新增写入的数据库。
- 验收完成后按保留策略处理临时库、授权、备份和测试账号。整个迁移过程中不向 Git、公开工单或第三方聊天上传数据库、令牌和真实学生记录。
