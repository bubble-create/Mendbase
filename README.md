# Mendbase · 设备维修与工单协作平台

Mendbase 面向学校机房等集中管理的设备场景。报修人可以扫码定位设备、上传故障照片并查询进度。维修人员在工作台按机房查看工单、接单和登记完工。

**设备报修 → 工单实时推送 → 维修人员接单 → 登记完工 → 报修人查询进度**

## 界面预览

### 管理端 · 维修工作台

在机位图定位待接单或处理中的设备，也可从右侧工单队列进入详情。

![Mendbase 管理端的机位图与工单队列](docs/screenshots/admin-workbench.png)

### 移动端 · 扫码报修

扫码打开报修页后，楼栋、机房和机位会自动填入。报修人可以描述故障、上传照片，并在提交后凭查询码查看进度。

<img src="docs/screenshots/mobile-report.png" alt="Mendbase 移动端报修页面，已预填设备位置" width="360">

## 功能

| 模块 | 能力 |
| --- | --- |
| 维修工作台 | 按楼栋与机房切换，联动机位图和工单队列，查看故障详情与完工记录 |
| 手机报修 | 扫设备二维码预填机位，也可手动选择位置。支持上传一张故障照片，提交后凭工单号和查询码查看进度 |
| 工单处理 | 管理员可接取待接单工单，接单人可登记完工。同一机位同时只允许一张未完工工单 |
| 权限管理 | 普通管理员查看待接单及自己接取的工单，超级管理员查看全部工单并维护团队账号 |
| 设备管理 | 维护楼栋、机房和设备数量，批量下载机位二维码 ZIP |
| 状态通知 | 管理端通过 WebSocket 和 STOMP 接收新报修与接单通知。SMTP 配置后可发送接单及完工邮件 |

机位图按编号示意排列，其状态来自当前账号可查看的工单。

## 技术栈

- **后端** · Java 21、Spring Boot、Spring Security、MyBatis-Plus、MySQL、Redis、Flyway
- **前端** · Vite、JavaScript、Vue 3 与 Vant（移动端）
- **接口** · REST、OpenAPI、WebSocket / STOMP

## 本地运行

准备 JDK 21、Node.js 22.12+（也可用 Node.js 24）、MySQL 和 Redis。启动 MySQL 与 Redis，并用 MySQL 客户端创建空库。应用启动时会由 Flyway 初始化表结构。

```sql
CREATE DATABASE repair CHARACTER SET utf8mb4;
```

### 启动后端

在项目根目录打开 PowerShell。以下值用于本地示例，请换成自己的数据库连接和初始管理员信息。通过 IDE 启动时，也可以把同样的环境变量填入运行配置。

```powershell
Set-Location back
$env:REPAIR_DB_URL = 'jdbc:mysql://localhost:3306/repair?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
$env:REPAIR_DB_USER = 'root'
$env:REPAIR_DB_PASSWORD = 'replace-with-your-local-db-password'
$env:REPAIR_ADMIN_PHONE = '19900000009'
$env:REPAIR_ADMIN_EMAIL = 'admin@example.test'
$env:REPAIR_ADMIN_PASSWORD = 'replace-with-your-admin-password'
.\mvnw.cmd spring-boot:run
```

macOS 或 Linux 使用 `./mvnw spring-boot:run`，并通过 Shell 导出上述环境变量。Redis 默认使用 `localhost:6379`，可用 `REPAIR_REDIS_HOST`、`REPAIR_REDIS_PORT` 和 `REPAIR_REDIS_PASSWORD` 覆盖。初始管理员只在管理员表为空时创建，后续修改环境变量不会重置已有账号。

### 启动前端

另开终端，从项目根目录执行。

```powershell
Set-Location front
npm ci
npm run dev
```

| 地址 | 用途 |
| --- | --- |
| `http://localhost:5173/admin/` | 管理端，使用初始化的账号登录 |
| `http://localhost:5173/report/` | 免登录设备报修与进度查询 |
| `http://localhost:8080/swagger-ui/index.html` | Swagger UI |
| `http://localhost:8080/v3/api-docs` | OpenAPI 定义 |

空库可以先在管理端新增一栋楼和一间机房。也可以在 Flyway 完成后将 [演示数据](back/MySQL/demo-data.sql) 导入本地测试库，体验已有的工单和角色。脚本里的公开演示账号仅用于本地测试。前端代理、HTTPS 与手机扫码测试见 [前端 README](front/README.md)。

## 构建与部署

- 后端在 `back/` 执行 `mvnw.cmd clean verify`，Linux 或 macOS 使用 `./mvnw clean verify`。JAR 位于 `back/target/`，也可使用 [Dockerfile](back/Dockerfile) 构建镜像。
- 前端在 `front/` 执行 `npm ci` 和 `npm run build`，部署生成的 `front/dist/`。静态站点需要把同一域名的 `/api/` 请求和 `/ws` WebSocket 连接代理到后端。
- 扫码前可通过 `REPAIR_REPORT_URL` 指定手机能够访问的报修页地址。地址更改后需要重新生成二维码。报修页调用相机需要受信任的 HTTPS。
- 发信按需启用。通过部署环境注入 `SPRING_MAIL_HOST`、`SPRING_MAIL_PORT`、`SPRING_MAIL_USERNAME`、`SPRING_MAIL_PASSWORD` 和 `REPAIR_MAIL_FROM`。465 隐式 TLS 对应 `REPAIR_SMTP_SSL=true` 与 `REPAIR_SMTP_STARTTLS=false`。使用 STARTTLS 时按服务商要求配置端口，并设 `REPAIR_SMTP_SSL=false` 与 `REPAIR_SMTP_STARTTLS=true`。

## 项目结构

```text
back/                          Spring Boot 服务、Flyway 迁移与演示数据
front/                         管理端与手机报修端
Mendbase-Agent-Roadmap.md       Agent 学习路线及后续开发计划
RepairSystem-Agent-Plan.md     智能报修助手的详细设计
```

Agent 相关文档描述后续规划，目前可运行功能为上面的报修与维修流程。

## 测试用例

| 用户        | 密码        |
| ----------- | ----------- |
| 19900000002 | repair@demo |

