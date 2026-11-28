# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概述

企业标准化操作流程（SOP）管理系统。Monorepo 结构：

```
backend/    → Spring Boot 3.2 / Java 17 / MyBatis-Plus / MySQL / Redis / JWT
frontend/   → Vue 3 + TypeScript + Vite + Element Plus + Pinia（PC 端）
mobile/     → UniApp + Vue 3 + Pinia（移动端 H5 / 微信小程序，纯 JS，无 TypeScript）
docker/     → Docker Compose 部署（MySQL / Redis / 后端 / PC 前端）
```

## 构建与运行

```bash
# 后端（需要 MySQL + Redis 可用）
cd backend && mvn spring-boot:run          # → localhost:8013

# PC 前端
cd frontend && npm ci --ignore-scripts && npm run dev  # → localhost:8011，/api 代理到 8013

# 移动端 H5
cd mobile && npm ci --ignore-scripts && npm run dev:h5 # → localhost:8080

# Docker 部署
cd docker && JWT_SECRET=<32位随机串> MYSQL_ROOT_PASSWORD=<root密码> docker compose up -d
# 首次部署前执行 backend/sql/migrations/*.sql（见 docker-compose.yml 头部注释）
```

测试账号：`13800138000` / `test123`（需要按 SQL 初始化数据后可用）
端口：后端 8013，PC 前端 8011，移动端 H5 8080

## 后端关键约定

- **包路径**：`com.biaofan.{controller, service, mapper, entity, dto, util, job, ai, aspect, exception}`
- **统一响应**：所有 Controller 返回 `Result<T>`，字段：`code / message / data / success / timestamp`；
  业务失败时 HTTP 可能仍是 200/400/403，由 `Result.fail(RuntimeException, fallbackCode)` 统一映射
  （ForbiddenException → 403，NotFoundException → 404）
- **权限模型**：
  - SOP 访问统一走 `SopAccessService`（个人 SOP 限本人；组织 SOP 限成员；`sub_shared` 对下级组织开放）
  - 执行记录可见范围走 `ExecutionScopeService`
  - 平台级管理接口 `/api/admin/**` 需要 `ROLE_ADMIN`
  - 组织内角色（owner/admin/member）存在 `organization_member.role`
- **认证**：Spring Security + JWT。Controller 用 `@AuthenticationPrincipal Long userId`；
  SSE 通知流 `/api/notifications/stream` 通过查询参数传 token（控制器自行校验）
- **ORM**：MyBatis-Plus，无 XML mapper；SOP 表带 `@TableLogic deleted` 软删除
- **数据库迁移**：无 Flyway，手动执行 `backend/sql/migrations/*.sql`（新迁移文件按日期命名）
- **AI 模块**：`AiModelFactory` 多模型适配（DeepSeek/GLM/MiniMax/自定义）；
  向量化统一用全局配置的向量模型；用户级配置的 apiUrl 有 SSRF 校验（`UrlSafetyService`）
- **定时任务**：`ScheduleTaskJob`（周期实例 / cron 触发 / 逾期检测 / SSE 心跳），Redis 锁防多实例重复执行

## 测试

- 后端单元测试：`cd backend && mvn test`（JUnit 5 + Mockito，无需数据库）
- 无端到端测试；前端用 `vue-tsc` 类型检查兜底

## PC 前端关键约定

- **TypeScript strict 模式**，`noUnusedLocals` + `noUnusedParameters` 已开启；构建 = `vue-tsc -b && vite build`
- **模块化路由**：`/sops` SOP 库、`/execution` 执行台、`/org/*` 组织相关（审核/派发/团队看板/管理）、`/admin/*` 管理后台
- **状态管理**：Pinia Composition API；**HTTP**：axios 实例在 `src/api/index.ts`，
  401 时自动用 refresh token 续期并重试一次（`bf_refresh_token`）
- **UI**：Element Plus

## 移动端关键约定

- **纯 JavaScript**，无 TypeScript
- **路由**：`src/pages.json`；**HTTP**：`uni.request` 封装在 `src/api/index.js`，
  BASE_URL 取 `VITE_API_BASE` 环境变量（默认 `http://localhost:8013`）
- **Token 存储**：`bf_token`（与 PC 端一致），`bf_refresh_token` 用于静默续期
- **离线草稿**：`src/store/draft.js`，按步骤顺序补打卡

## 环境变量（后端）

| 变量 | 说明 |
|---|---|
| `MYSQL_URL` / `DB_PASSWORD` | 数据库连接 |
| `REDIS_HOST` / `REDIS_PORT` | Redis 连接 |
| `JWT_SECRET` | JWT 签名密钥（≥32 字符，启动时校验） |
| `UPLOAD_DIR` | 上传文件目录（默认 `./uploads`，通过 `/uploads/**` 访问） |
| `PUBLIC_BASE_URL` | 外部可达的后端地址（步骤照片 AI 验证需要） |
| `CORS_ORIGINS` | 允许的跨域来源（逗号分隔） |
| `SMS_DEV_LOG_CODE` | `true` 时在日志打印验证码（仅开发环境） |
