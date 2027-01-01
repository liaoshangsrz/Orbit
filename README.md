# Orbit

个人日历与待办应用，支持 iCloud CalDAV 双向同步。

## 技术栈

- 后端：Java 17、Spring Boot 3.5、Spring JDBC、H2、ical4j
- 前端：Vue 3、Vite
- 部署：Nginx + systemd，静态资源与 API 同域

## 功能

- 月视图、周视图、日视图与年视图
- 日程创建、编辑、拖动改时间、长按时间段新建
- 提醒事项、截止时间与优先级
- 多日历、多提醒列表管理
- iCloud CalDAV 日程与提醒双向同步
- 浅色 / 深色外观、移动端悬浮底栏

## 目录结构

```text
backend/    Spring Boot 服务
frontend/   Vue 3 前端
deploy/     Nginx 与 systemd 配置示例
```

## 本地运行

### Orbit 1.1 本地演示（推荐先体验）

在独立的 `feature/orbit-1.1` 分支提供今天首页、周安排、任务搜索、逾期分类与快速批量添加。完成状态通过专用 PATCH 接口更新，避免完整覆盖其他任务字段。

```bash
cd frontend
npm ci
npm run demo
```

打开终端输出的本地地址（通常为 `http://127.0.0.1:5173`）。演示模式仅在开发服务器中启用，所有任务与日程均为模拟数据，服务器重启后重置；不会连接或写入真实日历、提醒事项，不需要后端。正常 `npm run dev` 连接本地 Spring Boot（默认 8100），可通过 `ORBIT_API_TARGET` 环境变量自定义代理。

快速添加每行一项任务，支持 `今天 | 任务标题 | 备注`、`明天 19:00 | 任务标题`、`YYYY-MM-DD | 任务标题` 和单独标题，保存前可核对预览。发生未确认的保存结果时，请检查列表后再手动重试，以免重复创建。

纯前端逻辑测试：`cd frontend && npm test`；完整前端构建：`npm run build`。完整后端回归测试：`cd backend && mvn test`。请在构建和测试通过后再部署，演示数据不会随正式构建进入生产环境。

### 后端

```bash
cd backend
mvn spring-boot:run
```

默认监听 `127.0.0.1:8100`，数据保存在 `./data`。

### 前端

```bash
cd frontend
npm install
npm run dev
```

开发模式通过 Vite 代理访问后端 `/api`。

### 构建

```bash
cd frontend
npm run build
cd ../backend
mvn clean package
```

后端产物为 `backend/target/dash.jar`，静态资源位于 `backend/src/main/resources/static`。

## 部署

参考 `deploy/` 目录中的 Nginx 反代配置与 systemd 服务配置。
