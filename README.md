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
