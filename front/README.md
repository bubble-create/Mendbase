# Mendbase 前端

管理端与手机报修端共用 Mendbase 品牌和黑白主题，并通过同一域名访问后端。移动端继续使用 Vant。

## 本地运行

先启动更新后的 Spring Boot 后端及其 MySQL、Redis 依赖，再进入本目录执行以下命令。

```powershell
npm ci
npm run dev
```

打开 Vite 打印的地址。默认端口为 5173，API 和 WebSocket 默认转发到 `http://localhost:8080`。如果后端使用其他地址，在运行 `npm run dev` 前设置 `REPAIR_API_TARGET`，例如 `$env:REPAIR_API_TARGET = 'http://localhost:8082'`。管理端使用后端已有的账号登录。

## 入口与权限

| 路由 | 用途 |
| --- | --- |
| `/` | 直接进入网页管理端。旧扫码链接携带设备参数时进入手机报修。 |
| `/admin/` | 管理端入口，未登录进入 `#login`，登录后默认进入 `#workbench`。 |
| `/admin/#workbench` | 按机房查看机位和当前工单。普通管理员仅能在图中看到自己有权查看的工单。 |
| `/admin/#orders` | 所有管理员可查看并接取待接单工单。普通管理员可查看自己接过的工单，超级管理员可查看全部工单。未完工的工单由接单账号编辑，超级管理员也可编辑待接单工单。完工由接单账号登记，已完工的工单不可编辑。 |
| `/admin/#locations` | 维护楼栋和机房，按编号区间下载设备二维码 ZIP。 |
| `/admin/#admins` | 超级管理员维护账号。普通管理员直接访问时返回工作台。 |
| `/report/` | 免登录的手机报修、进度查询与扫一扫。设备二维码携带 `buildingId`、`roomId` 和 `computerNumber`，打开后预填设备。 |

`/admin/index.html` 和 `/report/index.html` 也是有效入口。管理端登录会话保存在当前标签的浏览器会话存储里。手机端提交成功后应保存工单号和查询码，稍后可凭这两项查询。

## 接口和目录

- `src/api/` 统一处理 JSON、文件、错误和分页请求。
- `src/router/` 定义管理端路由与角色入口。最终权限由后端校验。
- `src/modules/` 按报修、登录、工单、楼栋机房和管理员划分，桌面工作台入口位于 `modules/admin/`。
- `src/styles/` 分别存放移动端与管理端样式。
- 手机报修新增使用 `GET /api/report/locations/buildings` 和 `GET /api/report/locations/rooms?buildingId=…`。两处均支持 `page`、`size`，只返回表单所需的设备位置字段。重新启动新版后端后，可在 `/v3/api-docs` 看到新增接口。
- 管理端使用 STOMP 订阅 `/topic/receiveOrder` 和 `/topic/orderQueueChanged`。新报修、接单和重新连接时，工作台和工单中心会自动刷新。
- 报修无需填写姓名。联系方式用于维修沟通，工单的 `userName` 表示接单管理员姓名。

## 构建和部署

`npm run build` 生成 `dist/`。通过静态 HTTP 服务提供该目录，并在同一域名下将 `/api/` 和 `/ws` 转发至后端。`/ws` 需要支持 WebSocket 升级。使用 HTTPS 时，浏览器会通过 WSS 连接。

生成二维码时，在管理端选择电脑编号范围。下载文件名为 `repair-楼栋名-机房名-起始编号-结束编号.zip`。系统优先使用后端的 `REPAIR_REPORT_URL`。未配置时，系统使用管理端当前访问地址的 `/report/`。通过 `localhost` 打开管理端也能下载 ZIP，此时若未配置固定地址，生成的链接供电脑本机测试。给手机系统相机扫描的二维码应使用手机可访问的地址，例如同一 Wi-Fi 下的电脑局域网 IP。更改地址后需要重新生成旧二维码。

网页的「打开相机」需要手机信任的 HTTPS 证书和相机授权。用 Vite 在局域网测试 HTTPS 时，可将 `REPAIR_HTTPS_CERT`、`REPAIR_HTTPS_KEY` 分别设为证书和私钥文件的路径，证书应覆盖手机访问的地址。只有 HTTP 时，可以使用系统相机扫描并打开链接，也可以在报修页选择「从相册识码」。
