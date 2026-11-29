# BareZen-OA — 极简模块化全栈开发骨架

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
