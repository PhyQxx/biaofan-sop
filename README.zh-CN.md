<div align="center">
  <img src="frontend/public/sail.svg" alt="Biaofan SOP logo" width="88" height="88" />
  <h1>标帆 SOP · Biaofan SOP</h1>
  <p><strong>把操作标准写成流程，把流程变成可派发、可检查、可复盘的任务。</strong></p>
  <p><a href="README.md">English</a> · <strong>简体中文</strong></p>
  <p>
    <img src="https://img.shields.io/badge/Web-Vue%203-42B883?logo=vuedotjs&logoColor=white" alt="Vue 3" />
    <img src="https://img.shields.io/badge/Backend-Spring%20Boot%203-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 3" />
    <img src="https://img.shields.io/badge/Java-17-ED8B00" alt="Java 17" />
    <img src="https://img.shields.io/badge/Mobile-UniApp-249F83" alt="UniApp" />
    <img src="https://img.shields.io/badge/Data-MySQL%20%2B%20Redis-336791" alt="MySQL and Redis" />
  </p>
  <p><a href="docs/FEATURES.md"><strong>图文功能手册</strong></a> · <a href="docs/SETUP.md">部署与验收</a></p>
</div>

![标帆 SOP 工作台与演示数据](docs/screenshots/workspace.png)

---

## 项目概览

标帆 SOP 管理标准作业流程的编写、审批、派发、执行和复盘。个人空间用于整理自己的流程，组织空间用于团队审核发布、派发任务和查看进度。桌面端主要用来编写和管理，移动端重点是接收任务和逐步执行。

## 功能亮点

- **编写和维护 SOP**：把标准拆成步骤，可调整顺序、从模板开始，并通过版本历史追踪改动。
- **审核发布与派发**：组织 SOP 提审后按权限发布，可派给指定成员，并跟踪计划和周期任务。
- **执行留痕与异常处理**：逐步打卡，按要求添加照片或说明，异常可上报；团队看板集中呈现进度。
- **AI 辅助**：生成草稿、补全步骤、审阅流程，或在已获授权的组织范围内问答。功能依赖模型及检索配置，AI 建议不代替人工审批。
- **模板与激励**：用模板市场复用常用流程，按配置查看积分、等级、徽章和榜单。

## 截图与文档

[打开图文功能手册](docs/FEATURES.md)，查看各模块入口、流程和真实界面截图。截图使用演示数据，不展示生产组织资料。[部署与验收](docs/SETUP.md)单独说明数据库前置条件、配置和检查方法。

## 项目结构

| 目录 | 用途 | 技术 |
| :--- | :--- | :--- |
| `frontend/` | 桌面工作区与管理后台 | Vue 3、TypeScript、Vite、Element Plus、Pinia |
| `backend/` | API、SOP、派发、调度与 AI | Java 17、Spring Boot 3.2、MyBatis-Plus、MySQL、Redis |
| `mobile/` | 手机 H5、小程序与 App 工程 | UniApp、Vue 3、Pinia |
| `docs/` | 图文手册、截图与部署说明 | Markdown |

## 本地运行

准备 JDK 17、Maven、MySQL、Redis，以及桌面 Vite 支持的 Node.js（20.x 需 20.19+，或使用 22.12+）。先准备兼容的基础数据库结构。**仓库里的 SQL 是升级脚本，不能用于空库初始化。** 设置数据库、Redis 连接和至少 32 字符的新 `JWT_SECRET`，详见[部署与验收](docs/SETUP.md)。

从仓库根目录分别打开终端运行：

```bash
cd backend
mvn spring-boot:run
```

```bash
cd frontend
npm install
npm run dev
```

```bash
cd mobile
npm ci
npm run dev:h5
```

默认端口为 **8013**（后端）、**8011**（桌面 Web）、**8080**（移动 H5）。App 和小程序的构建命令见 [mobile/package.json](mobile/package.json)，正式发布另需目标平台配置。

## 版权

© 2026 标帆软件。
