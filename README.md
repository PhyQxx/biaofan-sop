<div align="center">
  <img src="frontend/public/sail.svg" alt="Biaofan SOP logo" width="88" height="88" />
  <h1>标帆 SOP · Biaofan SOP</h1>
  <p><strong>Write procedures, assign the work, and track how each step gets done.</strong></p>
  <p><strong>English</strong> · <a href="README.zh-CN.md">简体中文</a></p>
  <p>
    <img src="https://img.shields.io/badge/Web-Vue%203-42B883?logo=vuedotjs&logoColor=white" alt="Vue 3" />
    <img src="https://img.shields.io/badge/Backend-Spring%20Boot%203-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 3" />
    <img src="https://img.shields.io/badge/Java-17-ED8B00" alt="Java 17" />
    <img src="https://img.shields.io/badge/Mobile-UniApp-249F83" alt="UniApp" />
    <img src="https://img.shields.io/badge/Data-MySQL%20%2B%20Redis-336791" alt="MySQL and Redis" />
  </p>
  <p><a href="docs/FEATURES.md"><strong>Illustrated feature guide (简体中文)</strong></a> · <a href="docs/SETUP.md">Deployment and verification (简体中文)</a></p>
</div>

![Biaofan SOP workbench with demo data](docs/screenshots/workspace.png)

---

## Overview

Biaofan SOP manages standard operating procedures from drafting through execution. Use a personal workspace to write and organize procedures, or switch to an organization to review, publish, assign, and track them with your team. The desktop console handles authoring and administration; the mobile client focuses on receiving and executing work.

## Highlights

- **Author and maintain procedures.** Build step-by-step instructions, reorder steps, use templates, and review version history as procedures change.
- **Publish and assign work.** Review organizational procedures before publication, assign them to eligible members, and track scheduled or recurring work.
- **Record execution evidence.** Check off steps, attach photos or notes when required, raise exceptions, and monitor progress in the team dashboard.
- **Get help from AI.** Generate drafts, suggest missing steps, review a procedure, or ask questions within an authorized organization. AI functions depend on configured models and retrieval; an AI suggestion is not an approval.
- **Reuse templates and reward participation.** Browse and save marketplace templates, and track points, levels, badges, and leaderboards where enabled.

## Screenshots & documentation

The [illustrated feature guide](docs/FEATURES.md) covers the main workflows and where to find them. Screenshots show the actual UI with synthetic data, not production organization records. The [setup guide](docs/SETUP.md) covers database prerequisites, environment variables and validation.

## Repository layout

| Directory | Role | Stack |
| :--- | :--- | :--- |
| `frontend/` | Desktop workspace and administration | Vue 3, TypeScript, Vite, Element Plus, Pinia |
| `backend/` | API, procedures, assignments, scheduling and AI | Java 17, Spring Boot 3.2, MyBatis-Plus, MySQL, Redis |
| `mobile/` | H5, mini-program and app project | UniApp, Vue 3, Pinia |
| `docs/` | Feature guide, screenshots and setup | Markdown |

## Run from source

Use JDK 17, Maven, MySQL, Redis, and a Node version supported by the desktop Vite package (Node 20.19+ in the 20.x line, or Node 22.12+). Prepare a compatible base schema first: **the checked-in SQL files are upgrades, not a fresh database installer.** Configure database and Redis connection settings and a new `JWT_SECRET` of at least 32 characters; see [Deployment and verification](docs/SETUP.md).

Run each block from the repository root in a separate terminal:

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

Default ports are **8013** for the API, **8011** for desktop web, and **8080** for the mobile H5 preview. For App and mini-program builds, use the scripts in [mobile/package.json](mobile/package.json) and configure the target platform before publishing.

## Copyright

© 2026 标帆软件.
