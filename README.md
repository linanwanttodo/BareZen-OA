# BareZen-OA — 极简模块化全栈开发骨架

<div align="center">
<img src="docs/image/logo.png" alt="BareZen-OA" width="100%"/>
</div>

（此项目正在逐渐完善打磨中，拥有良好的开发骨架）

**BareZen-OA** 是一个面向现代个人开发者和小型团队的全栈开发骨架，基于 Java 21 + Spring Boot 3.2 + Vue 3.4 + TypeScript。

## 核心特性

- **微内核架构**：核心底座不绑定任何业务表结构，企业权限作为"插件"按需加载
- **纯净 JWT 鉴权**：告别 Spring Security 的臃肿，自定义 JWT 拦截器，代码透明可控
- **一后带两前**：管理后台（Vue 3 + TDesign）+ 用户前台（Vue 3 + Tailwind CSS）
- **Java 21 虚拟线程**：充分利用现代 JDK 的 I/O 性能优势
- **Gradle Kotlin DSL**：现代化的构建配置

## 技术栈

| 层 | 技术 |
|:---|:---|
| 后端 | Spring Boot 3.2.4 / Java 21 / MyBatis-Plus 3.5.7 |
| 安全 | JWT (jjwt 0.12) / BCrypt / AOP 权限注解 |
| 缓存 | Redis 7.0 |
| 数据库 | MySQL 8.0 |
| 文档 | Knife4j (`/doc.html`) |
| 管理端 | Vue 3.4 / TDesign / Pinia / ECharts |
| 用户端 | Vue 3.4 / Tailwind CSS + TDesign / Pinia |
| 构建 | Gradle 8+ / Vite 5 |
| 部署 | Docker / Docker Compose |

## 快速开始

### 1. 启动基础设施

```bash
cd backend
make env-up        # 启动 MySQL + Redis Docker 容器
```

### 2. 初始化数据库（Flyway 自动迁移）

数据库结构由 **Flyway 自动迁移**管理，无需手动执行 SQL 脚本。首次启动后端时会自动创建 `barezen_oa` 库表并写入种子数据（V1-V58）：

```bash
# 只需确保 MySQL 存在 barezen_oa 数据库（或由连接配置自动创建）
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS barezen_oa CHARACTER SET utf8mb4;"
```

后续结构变更一律新增 `backend/bz_web_app/src/main/resources/db/migration/V{编号}__*.sql`，启动时按版本号顺序自动应用，历史脚本不可修改。

### 3. 启动后端

```bash
cd backend
make dev-api       # 默认启动在 http://localhost:8080
```

### 4. 启动前端

```bash
# 管理后台（端口 5173）
cd frontend_admin
npm install
npm run dev

# 用户前台（端口 5174）
cd frontend_user
npm install
npm run dev
```

### 5. 默认账号

- 用户名：`admin`
- 密码：`admin123`

> **注意**：`admin/admin123` 仅用于本地开发环境。该弱口令不满足生产强密码策略
> （8 位+大小写+数字+特殊字符，见 `PasswordUtil.validatePasswordPolicy`），
> **生产部署后必须立即改密**，禁止将默认账号用于任何对外环境。

## 项目结构

```
BareZen-OA/
├── backend/                  # 后端 Gradle 多模块
│   ├── bz_framework_core/    # 核心底座 + RBAC + 业务域（hr/office/asset/kb/system）
│   ├── bz_web_app/           # Web 启动模块
│   │   └── src/main/resources/db/migration/  # Flyway 迁移脚本（V1-V58）
│   ├── docker-compose.yml    # MySQL + Redis
│   └── Dockerfile            # 后端容器化
├── frontend_admin/           # 管理后台（Vue 3 + TDesign）
├── frontend_user/            # 用户前台（Vue 3 + Tailwind CSS）
├── design-system/            # 设计规范文档
└── docs/                     # 项目文档（.md）
```

## 模块功能

| 功能 | 后端 | 管理端 | 用户端 |
|:---|:---|:---|:---|
| 用户/角色/菜单/部门 CRUD | 是 | 是 | — |
| JWT 登录/登出 | 是 | 是 | 是 |
| 验证码 | 是 | 是 | 是 |
| 数据字典 / 参数配置 | 是 | 是 | — |
| 文件上传/下载 | 是 | 是 | — |
| 通知公告 | 是 | 是 | 是 |
| 消息中心（站内信） | 是 | — | 是 |
| 操作日志 / 登录日志 | 是 | 是 | — |
| 在线用户监控 | 是 | 是 | — |
| 数据库备份 / 定时任务 | 是 | 是 | — |
| 员工档案 / 排班管理 | 是 | 是 | — |
| 员工通讯录 | 是 | — | 是 |
| 考勤打卡（上下班/迟到早退统计） | 是 | 是 | 是 |
| 请假/加班/出差申请 | 是 | 是 | 是 |
| 用车申请 | 是 | 是 | 是 |
| 多级审批引擎（模板配置 + 节点链） | 是 | 是 | 进度展示 |
| 待办中心 | 是 | 是 | 是 |
| 会议预订（行锁防冲突） | 是 | 是 | 是 |
| 办公用品申领/库存预警 | 是 | 是 | 是 |
| 资产台账 + 分类 + 借用归还 | 是 | 是 | — |
| 知识库 + 分类 + 文档版本 | 是 | 是 | — |
| 日程管理 | 是 | 是 | 是 |
| 工作日志 | 是 | 是 | 是 |
| 工资管理（结构/发放/统计/试算） | 是 | 是 | — |
| 插件管理（生命周期状态） | 是 | 是 | — |
| 开放平台（API Key / Webhook） | 是 | 是 | — |
| 仪表盘 | 是 | 是 | 是 |
| 接口限流 | 是 | — | — |
| 防重复提交 | 是 | — | — |

## 插件机制的真实边界

插件是编译期装配（Spring Bean + 清单文件），不是运行期热插拔，运维与二次开发需按下表理解：

| 动作 | 实际行为 | 是否需要重启 |
|:---|:---|:---|
| 加载 / 启动 / 停用 | 只改变插件状态与门控（`@PluginGate` 挡住已停用插件的接口） | 否 |
| 卸载 | 移除注册与清单，门控保持关闭；但插件类仍在 classpath，不会释放 | 否（但类不会卸载） |
| 新增 / 升级插件代码 | 重新构建部署 | 是 |

依赖关系在加载时校验（`checkDependencies`），依赖未满足的插件不会被启用。`PluginManifest` 的 `migrations` 等字段目前只是描述性声明，表结构由 Flyway 统一迁移（`V1` 起的共享库结构），插件不自带独立迁移执行器。

## 环境变量

参考各目录下的 `.env.example`。

### 后端关键变量

| 变量 | 默认值 | 说明 |
|:---|:---|:---|
| `DB_PASSWORD` | 无（必填） | MySQL 密码，未设置时 compose 直接报错 |
| `DB_SSL_MODE` | prod REQUIRED / dev PREFERRED | 连接加密档位：`REQUIRED` 加密不校验证书（自签证书的容器库）；`PREFERRED` 能加密则加密（本地/内网）；`DISABLED` 明确不加密 |
| `REDIS_PASSWORD` | 无（必填） | Redis 密码，未设置时 compose 直接报错 |
| `SPRING_PROFILES_ACTIVE` | prod | 本地开发需显式设为 dev |
| `JWT_SECRET` | 无（必填） | 生产用 `openssl rand -base64 32` |
| `AUTH_REGISTER_ENABLED` | false | 开放注册开关 |
| `CORS_ALLOWED_ORIGINS` | 空（prod 启动失败） | 生产必须配置具体域名，如 `https://oa.example.com` |

## 单实例部署形态

**当前版本为单实例部署形态，不支持直接横向扩展到多个后端实例。** 启动日志会打印调度模式（`调度模式: name=..., clustered=false`），运维核对时以此为准。

以下能力依赖单实例，多实例部署会出问题：

| 能力 | 现状 | 多实例时的表现 |
|:---|:---|:---|
| Quartz 定时任务 | 内存 JobStore（日志实例名带 NON_CLUSTERED） | 每个实例各自调度同一任务：重复发提醒、重复发库存预警 |
| WebSocket 在线状态 | 单机内存会话表，跨实例推送靠 Redis 发布订阅 | 送达率取决于订阅端，目标用户连在另一实例时可能收不到实时推送 |
| 调度器分布式锁 | Redis SET NX（Redis 故障时跳过本次执行） | 多实例竞争同把锁，正常；但 Quartz 层仍会重复触发 |

**多实例改造路径**（按顺序做，缺一不可）：

1. Quartz 换 JDBC JobStore（`spring.quartz.job-store-type=jdbc` + 建表脚本）或改为「仅一个实例跑调度 + 其他实例不启用」
2. WebSocket 在线状态改集中存储（Redis Hash），跨实例推送走 Redis 发布订阅
3. 会话/限流/黑名单已在 Redis，无需改造

**Redis 是全局关键依赖**：多实例必须共用一套外部 Redis，不允许各实例本地各起一个。Redis 短暂不可用时：黑名单查询 fail-closed（请求返回 503）、限流降级为本地窗口（口径放宽）、定时任务锁失败跳过本轮执行。

## 生产部署（Nginx + HTTPS）

推荐拓扑：`Nginx（443，同域名）-> app:8080（127.0.0.1）`，MySQL 与 Redis 只在 127.0.0.1 暴露。仓库内 `backend/deploy/nginx.conf.example` 是可用的反代示例，关键约束：

| 约束 | 原因 |
|:---|:---|
| 前后端同源 | 认证走 HttpOnly Cookie（`bz_token`），跨域需额外 CORS 且必须透传 `X-Access-Token` 续期头 |
| `/api/` 反代到 8080 | 后端所有接口都在 `/api/**` 下，含 `/api/open/**`（API Key 鉴权，不要额外开公网端口） |
| `/ws/` 放行 Upgrade 且读超时 > 600s | 通知用 SockJS，后端空闲超时 600s，反代先断会导致前端反复重连 |
| `client_max_body_size 100m` | 与后端 `spring.servlet.multipart.max-file-size` 一致，否则大文件上传被 413 |
| 屏蔽 `/doc.html`、`/v3/api-docs` | prod 已关闭 springdoc，knife4j 静态页仍会打包，反代层再挡一层 |

部署步骤：

```bash
# 1. 构建前端（管理端与用户端各自一份）
cd frontend_admin && npm ci && npm run build      # 产物 dist/
cd ../frontend_user && npm ci && npm run build

# 2. 部署静态资源
sudo rsync -a --delete frontend_admin/dist/ /var/www/barezen-admin/
sudo rsync -a --delete frontend_user/dist/  /var/www/barezen-user/

# 3. 启动后端（数据库/Redis 密码与 JWT 密钥必须显式注入）
cd backend
export DB_PASSWORD=*** REDIS_PASSWORD=*** JWT_SECRET="$(openssl rand -base64 32)"
export CORS_ALLOWED_ORIGINS=https://oa.example.com
export WEBSOCKET_ALLOWED_ORIGINS=https://oa.example.com
docker compose up -d --build

# 4. 健康检查（容器 HEALTHCHECK 也在用同一个地址）
curl -fsS http://127.0.0.1:8080/api/common/v1/health

# 5. 反代
sudo cp deploy/nginx.conf.example /etc/nginx/conf.d/barezen.conf
sudo nginx -t && sudo systemctl reload nginx
```

上线后核对项：启动日志出现 `调度模式: name=..., clustered=false`；`/doc.html` 返回 404；日志文件 `/app/logs/barezen.log` 有业务 INFO（生产已把 `com.linan` 调到 INFO）；上传一个附件确认 `/app/uploads` 可写。

## 备份与恢复

备份接口 `POST /api/system/v1/backup/create`（需 `system:backup:add` 权限，管理员账号）调用容器内 `mysqldump`，产物落在 `BAREZEN_BACKUP_PATH`（compose 默认挂载命名卷 `app-backup` 到 `/app/backup`），保留 30 天。

启动时会自检备份环境，日志为：

```
数据库备份环境就绪: dir=/app/backup, dumpCommand=mysqldump
```

若显示 `mysqldump 不可用`，说明镜像缺少 `mariadb-client`（Dockerfile 已内置），或 `barezen.mysqldump-command` 指向了不存在的路径。

恢复演练（务必先在临时库验证，不要直接覆盖生产库）：

```bash
# 1. 取最新备份文件
docker compose exec app sh -c 'ls -lt /app/backup | head -3'
docker cp "$(docker compose ps -q app):/app/backup/<备份文件名>.sql" ./restore-check.sql

# 2. 导入临时库验证
mysql -h127.0.0.1 -P3306 -uroot -p -e 'CREATE DATABASE barezen_restore_check'
mysql -h127.0.0.1 -P3306 -uroot -p barezen_restore_check < ./restore-check.sql
mysql -h127.0.0.1 -P3306 -uroot -p barezen_restore_check -e 'SHOW TABLES' | wc -l

# 3. 演练后清理
mysql -h127.0.0.1 -P3306 -uroot -p -e 'DROP DATABASE barezen_restore_check'
```

真实恢复（停机窗口内执行）：`docker compose stop app` -> 导入生产库 -> `docker compose start app`。Flyway 会校验已执行版本，恢复的库版本低于代码要求时会自动补齐迁移。

## 升级与回滚

```bash
# 升级：拉取代码后重建镜像（Flyway 迁移在启动时自动执行）
git pull && docker compose up -d --build

# 回滚：回退到上一个提交并重建
git checkout <上一个上线提交> && docker compose up -d --build
```

注意：数据库迁移是只前不退的。回滚代码前先确认上一版本能否在已迁移的库结构上运行（新增列一般兼容，删列/改语义不兼容）。需要回滚数据时用升级前的备份恢复。

## 安全注意事项

1. **JWT 密钥**：生产环境务必通过 `JWT_SECRET` 环境变量设置随机密钥，缺失或使用开发占位密钥时应用拒绝启动
2. **数据库与 Redis 密码**：生产环境禁用默认密码，compose 已强制要求注入
3. **CORS**：生产环境必须设置 `CORS_ALLOWED_ORIGINS`，为空时应用拒绝启动
4. **注册**：生产建议关闭开放注册（默认关闭）
5. **文件下载**：管理员私有文件需登录才能访问
6. **端口暴露**：compose 已把 MySQL/Redis/应用端口绑定到 127.0.0.1，对外统一由 Nginx 反向代理
7. **跨域与续期头**：前后端建议同源部署（Nginx 反代同域下不涉及 CORS）。跨域部署时后端 CORS 已配置暴露 `X-Access-Token`（滑动续期头），若自行实现网关必须原样透传该响应头，否则前端续期静默失效

## 许可

MIT
