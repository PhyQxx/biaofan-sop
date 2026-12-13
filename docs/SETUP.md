# 标帆 SOP 部署与验收

[English README](../README.md) · [简体中文 README](../README.zh-CN.md) · [功能手册](FEATURES.md)

## 1. 准备数据库和环境变量

- 安装 JDK 17、Maven、MySQL、Redis，以及桌面 Vite 支持的 Node.js（20.x 需 20.19+，或使用 22.12+）。
- 仓库的 [SQL 文件](../backend/sql/migrations)是对既有 schema 的增量变更。新环境需要从维护者获取**与目标版本兼容的脱敏基础库结构**。不要直接对空库运行升级脚本，也不要使用真实生产数据做演示。
- 先核对库版本和已有列，再选择对应迁移。若现有库早于 2026-11-29 的第三阶段且符合脚本说明，可评估 `20261201_legacy_upgrade.sql` 这一整合路径；它包含第三至第五阶段的变更，不应和对应的独立脚本重复执行。一些 ALTER 非幂等，先在备份恢复出来的临时库验证。
- 以[后端配置](../backend/src/main/resources/application.yml)为准；把凭证和模型密钥放在环境或合适的密钥服务中，不写进 README 或版本库。

| 环境变量 | 说明 |
| :--- | :--- |
| `MYSQL_URL`、`MYSQL_USERNAME`、`MYSQL_PASSWORD` | MySQL JDBC 地址、账号和密码 |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_DATABASE`、`REDIS_PASSWORD` | Redis 地址、端口、库号与密码（部署需要时） |
| `JWT_SECRET` | 至少 32 字符的独立随机签名密钥 |
| `SOP_CORS_ORIGINS` | 跨域部署时明确允许的前端来源 |
| `UPLOAD_DIR` | 上传文件持久化目录，安排备份并按部署策略保护访问 |
| `PUBLIC_BASE_URL` | 后端可访问基址，按需用于模型读取步骤图片；是否可用取决于配置和模型 |
| `VITE_API_BASE` | 移动端 API 地址。真机或小程序中的 localhost 不指向开发 Mac，请配置其可达地址 |
| `SMS_DEV_LOG_CODE` | 仅本机隔离调试可用；生产保持关闭，不在日志中记录验证码 |

## 2. 启动顺序

1. 启动 MySQL 与 Redis，核对连接及基础 schema。进入 `backend/` 执行 `mvn spring-boot:run`，默认端口 8013。
2. 进入 `frontend/` 执行 `npm install`、`npm run dev`；默认 8011。[桌面代理配置](../frontend/vite.config.ts)在开发模式转发 `/api` 和 `/uploads`。
3. 需要手机网页时，在 `mobile/` 执行 `npm ci`、`npm run dev:h5`；[移动开发配置](../mobile/vite.config.js)默认端口 8080。App 和小程序按 [mobile/package.json](../mobile/package.json) 的平台脚本构建。
4. 配置文件上传、组织管理员、验证码和可选 AI 模型。不要默认假定此检出会创建旧 README 上的演示账号；若维护者提供了本地测试账号，只在隔离环境使用。当前仓库未附 Compose 编排文件。

## 3. 发布前最低验收

- **构建与单测**：后端在 `backend/` 执行 `mvn test`；桌面端在 `frontend/` 运行 `npm run build`；移动 H5 在 `mobile/` 运行 `npm run build:h5`。原生 App 和小程序须另行实机验收。
- **角色与空间**：用临时账号分别验证个人、组织成员、审批人和平台管理员可见的入口及所属数据。
- **业务闭环**：用演示 SOP 验草稿、提审、审批、发布、派发和步骤打卡。提交一条演示异常，核对工作台、处理状态及执行记录一致。
- **可选配置**：单独验邮件、验证码、文件、离线恢复和 AI 模型流式结果。模型和外部服务未配置、没有权限或未进行真机测试的项目，记录为未验收，不从截图推断服务可用。
