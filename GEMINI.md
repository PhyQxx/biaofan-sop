# GEMINI.md

本项目是一个 Monorepo，包含后端（SpringBoot）、PC 前端（Vue3 TS）和移动端（UniApp）。进行开发和维护时，请遵循以下准则。

## 开发原则

1. **类型安全 (PC 前端)**: 严格遵守 TypeScript 类型定义。新增功能时，优先在 `frontend/src/types/index.ts` 中定义接口。
2. **统一响应 (后端)**: 确保所有新的 Controller 接口返回 `com.biaofan.dto.Result<T>`；
   业务异常抛 `ForbiddenException`（403）/ `NotFoundException`（404）或 `RuntimeException`（400），
   由 `Result.fail(RuntimeException, fallbackCode)` 统一映射。
3. **权限校验 (后端)**: SOP 读写走 `SopAccessService`；执行记录走 `ExecutionScopeService`；
   组织内管理操作校验 owner/admin 角色；平台级接口加 `@PreAuthorize("hasRole('ADMIN')")`。
4. **游戏化逻辑**: 涉及用户行为奖励时通过 `GamificationService.onExecutionCompleted` 触发；
   积分变动一律用 `GamificationUserStatsMapper` 的原子 SQL，禁止读改写。
5. **AI 适配**: 新增 AI 功能通过 `AiModelFactory` 获取实例；向量化用全局配置（`AiService.getGlobalConfig`）。
6. **数据库结构**: 修改表结构时在 `backend/sql/migrations/` 新增按日期命名的 SQL 文件（无 Flyway）。
7. **移动端一致性**: 移动端用 JS，Token 存储键与 PC 端一致（`bf_token` / `bf_refresh_token`）。

## 常用命令

### 后端
- 启动：`cd backend && mvn spring-boot:run`（端口 8013）
- 测试：`cd backend && mvn test`

### PC 前端
- 启动：`cd frontend && npm run dev`（端口 8011）
- 构建含类型检查：`cd frontend && npm run build`

### 移动端
- H5 启动：`cd mobile && npm run dev:h5`
- 小程序编译：`cd mobile && npm run build:mp-weixin`

### Docker 部署
- `cd docker && JWT_SECRET=<32位随机串> MYSQL_ROOT_PASSWORD=<密码> docker compose up -d`
- 首次部署执行 `backend/sql/migrations/*.sql`

## 目录索引

- `/backend/src/main/java/com/biaofan/ai`: AI 适配层
- `/backend/sql/migrations`: 数据库迁移脚本
- `/frontend/src/views/org`: 组织相关页面（审核 / 派发 / 团队看板 / 管理 / 异常处理）
- `/frontend/src/views/admin`: 平台管理后台
- `/docker`: Docker Compose 部署
