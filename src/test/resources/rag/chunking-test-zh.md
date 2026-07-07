# 系统安装与运维手册

本文档涵盖系统的安装部署、日常运维、故障排查以及安全加固等内容，适用于运维工程师和系统管理员。

---

## 一、环境要求

### 1.1 硬件配置

| 组件 | 最低配置 | 推荐配置 |
|------|----------|----------|
| CPU | 4 核 | 8 核及以上 |
| 内存 | 8 GB | 16 GB |
| 磁盘 | 100 GB SSD | 500 GB SSD |
| 网络 | 100 Mbps | 1000 Mbps |

### 1.2 软件依赖

安装前请确保以下软件已就绪：

- **操作系统：** Ubuntu 22.04 LTS 或 CentOS 8+
- **运行环境：** Python 3.10+、Node.js 18+
- **数据库：** PostgreSQL 15+、Redis 7+
- **容器化：** Docker 24+、Docker Compose v2+

---

## 二、安装部署

### 2.1 快速安装

使用一键安装脚本：

```bash
# 下载安装脚本
curl -fsSL https://example.com/install.sh -o install.sh

# 运行安装
chmod +x install.sh
./install.sh --env production

# 验证安装
systemctl status app-service
```

安装完成后，访问 `http://localhost:8080/health` 确认服务正常运行。

### 2.2 容器化部署

```yaml
# docker-compose.yml
version: '3.8'
services:
  app:
    image: example/app:latest
    ports:
      - "8080:8080"
    environment:
      - DB_URL=jdbc:postgresql://db:5432/app
      - REDIS_URL=redis://cache:6379
    depends_on:
      - db
      - cache

  db:
    image: postgres:15
    environment:
      POSTGRES_DB: app
      POSTGRES_PASSWORD: ${DB_PASSWORD}

  cache:
    image: redis:7-alpine
```

### 2.3 配置说明

配置文件位于 `config/application.yml`，主要参数如下：

```yaml
server:
  port: 8080

logging:
  level:
    root: INFO
    com.example: DEBUG

spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/app
    username: ${DB_USER:admin}
    password: ${DB_PASSWORD}
```

---

## 三、日常运维

### 3.1 日志管理

系统日志默认存储在 `/var/log/app/` 目录下：

- `app.log` — 应用运行日志
- `access.log` — HTTP 访问日志
- `error.log` — 错误日志（仅含 WARN 及以上级别）

日志轮转策略：

```bash
# 手动触发日志轮转
logrotate -f /etc/logrotate.d/app

# 查看实时日志
tail -f /var/log/app/app.log | grep ERROR
```

### 3.2 备份策略

三种备份方案按需选择：

1. **全量备份（每日）：** 凌晨 2:00 执行 `pg_dump`，保留最近 7 天
2. **增量备份（每小时）：** 使用 WAL 归档，保留 24 小时
3. **异地备份：** 每日全量备份同步至 S3，保留 30 天

执行备份：

```bash
#!/bin/bash
BACKUP_DIR="/backup/$(date +%Y%m%d)"
mkdir -p "$BACKUP_DIR"

# 数据库备份
pg_dump -h localhost -U admin app_db > "$BACKUP_DIR/db.sql"

# 配置文件备份
tar -czf "$BACKUP_DIR/config.tar.gz" /etc/app/

# 上传至 S3
aws s3 cp "$BACKUP_DIR" s3://app-backups/ --recursive
```

### 3.3 监控告警

以下是核心监控指标及其告警阈值：

| 指标 | 告警阈值 | 严重级别 | 响应时间 |
|------|----------|----------|----------|
| CPU 使用率 | > 80% 持续 5 分钟 | 警告 | 30 分钟 |
| 内存使用率 | > 90% | 严重 | 15 分钟 |
| 磁盘使用率 | > 85% | 警告 | 1 小时 |
| 接口响应时间 | > 2000ms | 严重 | 10 分钟 |
| 错误率 | > 1% | 严重 | 5 分钟 |

---

## 四、故障排查

### 4.1 服务无法启动

故障现象：执行 `systemctl start app` 后服务立即退出。

排查步骤：

1. 查看服务状态：
   ```bash
   systemctl status app --no-pager
   ```

2. 检查日志文件：
   ```bash
   journalctl -u app -n 50 --no-pager
   ```

3. 验证端口占用：
   ```bash
   ss -tlnp | grep 8080
   ```

4. 检查配置文件语法：
   ```bash
   python -c "import yaml; yaml.safe_load(open('config/application.yml'))"
   ```

### 4.2 数据库连接超时

故障现象：应用日志频繁出现 `Connection refused` 或 `timeout`。

可能原因及解决方案对照表：

| 原因 | 排查命令 | 解决方案 |
|------|----------|----------|
| 数据库服务未启动 | `systemctl status postgresql` | `systemctl start postgresql` |
| 连接数耗尽 | `SELECT count(*) FROM pg_stat_activity` | 增大 `max_connections` |
| 防火墙拦截 | `iptables -L -n \| grep 5432` | 放行 5432 端口 |
| DNS 解析异常 | `nslookup db-host` | 修改 `/etc/hosts` |

### 4.3 磁盘空间不足

自动化清理脚本：

```bash
#!/bin/bash
# 清理 30 天前的日志
find /var/log/app -name "*.log.*" -mtime +30 -delete

# 清理临时文件
find /tmp/app -type f -mtime +7 -delete

# 清理 Docker 无用镜像
docker image prune -af --filter "until=168h"

# 发送告警
DISK_USAGE=$(df -h / | awk 'NR==2 {print $5}' | sed 's/%//')
if [ "$DISK_USAGE" -gt 85 ]; then
    curl -X POST http://alert.example.com/api/alert \
         -H "Content-Type: application/json" \
         -d '{"metric":"disk_usage","value":'"$DISK_USAGE"'}'
fi
```

---

## 五、常见问题（FAQ）

### Q1: 如何修改默认端口？

编辑 `config/application.yml`，修改 `server.port` 字段后重启服务。

### Q2: 忘记管理员密码怎么办？

执行以下命令重置密码：

```bash
python manage.py reset-password --username admin --password NewP@ss123
```

### Q3: 如何查看 API 文档？

启动服务后访问 `/swagger-ui.html`，或在 `docs/api/` 目录下查看 OpenAPI 规范文件。

### Q4: 支持哪些身份认证方式？

- **OAuth 2.0：** 支持 GitHub、Google、企业微信
- **LDAP：** 兼容 OpenLDAP 和 Active Directory
- **JWT Token：** 适用于服务间调用

### Q5: 日志文件增长过快如何控制？

调整 `logback-spring.xml` 中的日志级别和轮转策略：

```xml
<appender name="FILE" class="ch.qos.logback.core.rolling.RollingFileAppender">
    <rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
        <maxFileSize>100MB</maxFileSize>
        <maxHistory>30</maxHistory>
        <totalSizeCap>2GB</totalSizeCap>
    </rollingPolicy>
</appender>
```

---

## 六、安全加固

### 6.1 网络安全

```bash
# 仅开放必要端口
iptables -A INPUT -p tcp --dport 22 -s 10.0.0.0/8 -j ACCEPT
iptables -A INPUT -p tcp --dport 443 -j ACCEPT
iptables -A INPUT -p tcp --dport 80 -j ACCEPT
iptables -A INPUT -j DROP
```

### 6.2 数据加密

| 数据类型 | 加密方式 | 密钥管理 |
|----------|----------|----------|
| 传输中 | TLS 1.3 | ACME / Let's Encrypt |
| 存储中 | AES-256-GCM | Vault / KMS |
| 备份 | GPG 对称加密 | 离线存储密钥 |
| 日志 | 脱敏后明文 | 访问控制 RBAC |

### 6.3 访问控制

基于 RBAC 的权限模型：

| 角色 | 权限范围 | 适用人员 |
|------|----------|----------|
| admin | 全部功能 | 系统管理员 |
| operator | 查看日志、重启服务 | 运维工程师 |
| developer | 查看日志、查看配置 | 开发人员 |
| auditor | 只读审计日志 | 审计人员 |

---

## 附录

### A. 常用命令速查

```bash
# 服务管理
systemctl start|stop|restart|status app

# 日志查询
journalctl -u app --since "1 hour ago"
tail -f /var/log/app/app.log

# 数据库
psql -h localhost -U admin -d app_db
pg_dump -h localhost -U admin app_db > backup.sql

# 容器
docker compose ps
docker compose logs -f app
docker compose restart app
```

### B. 版本历史

| 版本 | 日期 | 变更内容 |
|------|------|----------|
| v1.0 | 2025-06-01 | 初始版本 |
| v1.1 | 2025-09-15 | 新增容器化部署章节 |
| v1.2 | 2026-01-20 | 新增安全加固章节，更新备份策略 |
| v2.0 | 2026-06-01 | 重构全文，新增故障排查章节 |

### C. 参考资料

1. PostgreSQL 官方文档：https://www.postgresql.org/docs/15/
2. Docker 从入门到实践：https://yeasy.gitbook.io/docker_practice/
3. Nginx 配置安全最佳实践：https://nginx.org/en/docs/
4. Prometheus 监控实战：https://prometheus.io/docs/practical-overview/
