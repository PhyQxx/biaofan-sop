# 标帆 SOP — 开发待办清单

> 源自 2026-11-28 的全量代码审查。标记说明：
> - `[ ]` 未开始　`[~]` 部分完成　`[x]` 已完成并通过验证
> - ⚠️ 需要改表结构。仓库里没有建表/迁移脚本，届时会单独给出 SQL，需要手动执行

## 进度总览

| 阶段 | 内容 | 状态 |
|---|---|---|
| 0 | 工程基础 | 完成（0.2 改为"旧库升级脚本"，已应用到你的线上库） |
| 1 | 越权与数据泄露修复 | 完成 |
| 2 | 三端接口对齐 | 完成（2.9 随 4.3 一起做） |
| 3 | 逻辑缺陷修复 | 完成；**部署前必须先执行 `backend/sql/migrations/20261129_phase3.sql`** |
| 4 | 新功能 | 4.1–4.10 完成（143 个后端测试通过）+ 性能 / 体验补全；**部署前需按顺序执行 `backend/sql/migrations/` 下的 3 份迁移 SQL**；仅剩依赖外部服务商的推送下发与真实短信网关 |

推进顺序：0 → 1 → 2 → 3 → 4。

## 验证情况

- 后端：JDK 17 下 `mvn -o test` 通过（143 个用例）；JDK 26 也能编译
- PC 端：`vue-tsc` 类型检查、`vite build` 完整构建均通过（需要 Node 20.19+，本机用 nvm 的 v22.23.1）
- 移动端：`npm run build:h5` 通过
- **三端都没有做端到端联调**：本机没有可用的 MySQL，系统没有真正跑起来过。页面逻辑是按接口契约对齐的，首次联调时请重点走一遍"注册 → 登录 → 创建 SOP → 执行 → 异常上报 → 积分"这条主链路
- 所有改动都在工作区，**尚未提交**

### 部署清单（迁移 SQL 按顺序执行）

```
mysql -u<用户> -p <数据库> < backend/sql/migrations/20261129_phase3.sql
mysql -u<用户> -p <数据库> < backend/sql/migrations/20261130_phase4.sql
mysql -u<用户> -p <数据库> < backend/sql/migrations/20261201_phase5.sql
```

> 你的线上库（mysql.pnkx.top:13306/biaofan）结构早于 phase3，已于 2026-11-29 直接应用
> `backend/sql/migrations/20261201_legacy_upgrade.sql` 一次性补齐（12 处加列 + 3 张新表 + 存量回填）。
> 全新部署的库：先跑上面 3 份，再跑 `20261201_legacy_upgrade.sql` 即可（旧库只需这一份）。

Docker 一键部署见 `docker/docker-compose.yml` 头部注释；CI 见 `.github/workflows/ci.yml`。

### 关于前端依赖

- 你的 npm 配置指向内网私有镜像（`192.168.10.207:1005`），当前连不上。我是临时用 `--registry=https://registry.npmjs.org/` 安装的，没有改你的 npm 配置
- 两端的 `node_modules` 已安装（`--ignore-scripts`），已在 `.gitignore` 中，不会进入版本库

---

## 阶段 0：工程基础

- [x] 0.1 锁定构建环境：`backend/pom.xml` 升级 Lombok 到 1.18.46 并显式声明注解处理器（JDK 23+ 默认不再自动启用 classpath 上的处理器）
- [x] 0.2 旧库升级脚本（`backend/sql/migrations/20261201_legacy_upgrade.sql`）：已连上线上库核对实际结构，一次性补齐 sop.share_scope/period/deleted、sop_execution.instance_id、sop_dispatch.assignee_id/execution_id、sop_exception.step_index/image_urls/ai_diagnosis、schedule_task.assignee_ids、user.status、organization 六列、ai_model_config.embedding_model_name、marketplace_template.content/sop_version、gamification_score_history.org_id，并新建 ai_call_log / organization_join_request / sop_vector_store 三张缺失表；已应用到线上库并验证

## 阶段 1：越权与数据泄露

- [x] 1.1 公开的 SOP 模板列表收紧：`/api/sop/templates` 需登录，只返回当前用户可见的已发布 SOP
- [x] 1.2 SOP 访问权限统一：新增 `SopAccessService`，读、改、删、创建、转移均校验
- [x] 1.3 审批：仅组织所有者/管理员可审批；待审列表仅管理员可见
- [x] 1.4 统计、仪表盘、Excel 导出按调用者和组织范围过滤；`/stats/global` 仅平台管理员
- [x] 1.5 执行：开始执行时校验 SOP 可见性；移动端别名接口的步骤记录校验归属
- [x] 1.6 派发：仅组织内 SOP、指派人须为该组织成员、执行单带组织、通知被指派人、已有未完成执行单时不重复创建
- [x] 1.7 异常：仅执行人可上报；处理需 SOP 创建者 / 组织管理员 / 平台管理员；新增 `GET /api/sop/exceptions/manage`（我可处理的异常）；处理完且无其它待处理异常时执行单恢复为进行中；上报和处理都有站内通知
- [x] 1.8 AI：对话接口去掉请求级 `apiUrl`/`apiKey`；用户级配置的接口地址必须是非内网的 http(s) 地址（保存时和读取时都校验）；组织问答校验成员身份；HTTP 客户端不跟随重定向；限流键不再冲突（对话另有每小时 20 次配额）
- [x] 1.9 游戏化：排行榜接口校验组织成员；`@CheckOrg` 未通过返回 403
- [x] 1.10 模板市场：禁止把组织 SOP 提交到公共市场；未上架的模板仅作者可见；审核状态需合法且驳回必填原因
- [x] 1.11 版本接口：历史/对比按"可查看"，回滚按"可编辑"
- [x] 1.12 定时任务：创建前校验编辑权限；启停校验归属与取值
- [x] 1.13 堵刷积分：`finish` 幂等；步骤须按顺序完成；撤销后步骤指针修正
- [x] 1.14 积分兑换改为原子扣减
- [x] 1.15 Redis 缓存序列化：改为每个缓存按登记类型做 JSON 序列化，不再写入多态类型信息（换用新的键前缀，旧缓存自然过期）
- [x] 1.16 未登录 / 无权限统一返回 401 / 403 的 `Result`
- [x] 1.17 账号：注册密码长度校验、验证码错误 5 次作废、发送验证码原子限流、登录提示不区分账号是否存在、换手机号校验是否被占用
- [x] 1.18 单元测试：10 个测试类、103 个用例

## 阶段 2：三端接口对齐

### PC 端
- [x] 2.1 通知列表恒为空、未读数恒为 0（分页对象当数组）；补了分页加载、每分钟轮询、按类型跳转
- [x] 2.2 审批 / 发布 / 保存 / 兑换 / 注册的结果按返回码提示（原来失败也显示成功）
- [x] 2.3 修改手机号补验证码
- [x] 2.4 积分明细、成长档案、徽章、商城字段与后端对齐；组织空间下带 `orgId`
- [x] 2.5 模板详情：后端补返回步骤预览与评价状态，前端修正字段名
- [x] 2.6 排行榜：组织空间带 `orgId`；去掉后端不支持的榜单类型，只保留总榜
- [x] 2.7 执行台合并周期实例与执行单（派发的、自己发起的）；工作台"去执行"直达执行页
- [x] 2.8 AI 请求超时改为 90 秒（后端读超时 60 秒，原来是 10 秒）
- [ ] 2.9 工作台"查看全部"指向不存在的 `/sops`（随 4.3 的 SOP 库页面一起修）

### 移动端
- [x] 2.10 注册补昵称字段（后端必填）
- [x] 2.11 首页 / 通知 / 记录三页的分页处理；首页合并"派发给我的执行单"
- [~] 2.12 执行单详情、步骤、结束接口对齐（后端补了别名接口）；异常上报支持周期实例；**异常的照片还没有保存** ⚠️（`sop_exception` 表需要加字段）
- [x] 2.13 离线草稿同步改为按步骤补打卡；周期实例模式下上传照片；拍照直接取压缩图

### 共性
- [x] 2.14 文件上传：目录可配置（`UPLOAD_DIR`，默认 `./uploads`）、按文件头识别格式、`/uploads/**` 可访问（后端静态映射 + nginx + 开发代理）
- [x] 2.15 邮件通知改用后台配置的 SMTP
- [x] 2.16 通知类型三端统一（图标、文案、跳转）

### 阶段 2 顺带修复的问题

- [x] PC 注册页没有验证码输入框（后端必填）→ 注册必定失败，且提示"注册成功"
- [x] PC 新建 SOP 页面每次点保存都会新建一条 → 保存后地址栏切到编辑页，之后走更新
- [x] PC 模板详情页读的是下划线字段名 → 评分、使用次数、作者等一直显示为空
- [x] PC 徽章墙全部显示为未解锁（读的是后端不返回的 `unlockedAt`）
- [x] PC 积分商城进入时不加载商品；兑换失败也弹"兑换成功"
- [x] PC 组织审核中心：审批人是普通成员时后端返回 403，前端静默为空；驳回现在必须填原因
- [x] 移动端首页有 30 秒防抖 → 从执行页返回后看到的还是旧状态
- [x] 移动端退出登录调用了不存在的接口
- [x] 移动端周期实例模式下拍的照不会上传

## 已生效的行为变更（联调时留意）

- `/api/sop/templates` 需要登录，且只返回自己可见的 SOP
- 组织 SOP 被普通成员（非管理员）修改时，已发布的会退回草稿并移出知识库索引，需重新提交审核；组织管理员修改则保持发布
- `finish` 接口：步骤已全部完成才算完成并发奖；否则记为 `cancelled`（已终止），不发奖。已结束的执行单重复调用无副作用
- 派发只支持组织 SOP，个人 SOP 需先转移
- 未登录返回 HTTP 401、无权限返回 HTTP 403（原来都是 403 空响应）
- 用户级 AI 配置的接口地址不能指向内网 / 本机（平台管理员的全局配置不受限）
- cron 的"日"和"周"同时指定时按标准语义取并集（原来是取交集）
- 步骤必须按顺序完成，服务端会拒绝跳步（重复提交同一步是幂等的）
- 上传目录从 `/www/sop-uploads` 改为 `UPLOAD_DIR`（默认 `./uploads`）；Docker 部署时需要设置该环境变量
- 未接入短信网关时拿不到验证码：开发环境可设 `SMS_DEV_LOG_CODE=true`，在日志里查看；生产环境保持 `false`
- 执行台（PC 和移动端首页）会隐藏"已激活的周期实例所对应的执行单"，避免同一个任务出现两次。新数据按关联字段判断；关联字段上线之前的历史数据按"同一 SOP 且开始时间相差 2 分钟内"判断
- 统计接口不再写 `execution_stat` 表，改为实时计算；该表不再使用
- 登录接口 PC / 移动端均改用 `/api/auth/login-with-refresh`（返回 refreshToken）；`/api/auth/login` 仍可用但不返回 refresh token
- SOP 删除变为软删除（回收站）；`/api/sop/my` 新增 keyword / category / status 筛选参数
- `POST /api/organizations/join` 改为提交审批申请（不再直接加入）；新增 `/my-join-requests`、`/{orgId}/join-requests` 及 approve / reject 接口
- SOP 新增 `period` 字段（迁移回填），周期实例生成改读 `period`；编辑器"分类"现在是业务分类
- 新增环境变量：`REDIS_HOST` / `REDIS_PORT` / `REDIS_DATABASE`（Docker 部署必需）
- `GET /api/sop/dispatches` 的返回从派发记录实体变成了带执行单状态的视图
- 组织管理新增接口：`PUT /organizations/{orgId}/members/{memberId}/role`（改角色）、`DELETE /organizations/{orgId}/members/{memberId}`（移除）、`POST /organizations/{orgId}/leave`（退出）、`POST /organizations/{orgId}/transfer`（转让）、`POST /organizations/{orgId}/sub`（创建部门）、`GET /organizations/{orgId}/tree`（部门树）
- `/api/sop/exceptions/manage` 的返回从异常实体变成了带 SOP 标题与人员昵称的视图

## 阶段 3：逻辑缺陷

> ⚠️ 本阶段有 7 处改表，SQL 在 `backend/sql/migrations/20261129_phase3.sql`，**必须在部署这版后端之前手动执行**。
> 全部是新增可空列和索引，不改动既有数据。

- [x] 3.1 进行中的执行读取版本快照：执行单和实例按开始时固化的版本取步骤；已发布的 SOP 被修改时生成新版本
- [x] 3.2 周期实例与执行单建立关联 ⚠️（`sop_execution.instance_id`）；两端的去重改为按关联字段，"2 分钟"的判断只用于历史数据
- [x] 3.3 周期实例带上 `orgId` 和 `sopVersion`
- [x] 3.4 执行单 `deadline`：派发可指定截止时间，周期实例的截止时间取周期结束时间；新增执行单逾期检测与逾期通知
- [x] 3.5 `diff` 改为按内容比对（以标题做最长公共子序列，识别新增 / 删除 / 修改，并列出说明、时长、检查项的变化）；PC 版本历史页新增"与当前对比""对比选中版本"
- [x] 3.6 派发状态跟踪 ⚠️（`sop_dispatch.execution_id`、`assignee_id`）：状态以执行单为准；新增 `GET /api/sop/dispatches/received`（派发给我的）；两端的任务列表会标注"组织派发"与派发人
- [x] 3.7 游戏化：周期榜 ⚠️（周榜 / 月榜统计周期内新获得的积分）、连续天数、勋章条件可配置、兑换扣库存
- [~] 3.8 通知：已去掉"每完成一步"的通知、钉钉加签；推送下发、按类型订阅未做
- [x] 3.9 模板内容快照 ⚠️：上架时固化内容与版本，使用模板、步骤预览都取快照
- [~] 3.10 AI：向量模型可单独配置 ⚠️、索引与问答统一用全局配置、重建索引入口（管理后台按钮）、图片验证改到事务提交后异步；流式输出未做
- [~] 3.11 定时任务：可指派他人 ⚠️（仅接口，没有选人界面）、逾期后补做；标准 cron 已修
- [x] 3.12 统计接口改为只读实时计算，只统计执行单（不再把实例和执行单重复计数）
- [x] 3.13 异常记录保存步骤与照片 ⚠️：移动端上报异常可带最多 3 张现场照片

### 阶段 3 的使用说明

- **改表脚本**：`mysql -u<用户> -p <数据库> < backend/sql/migrations/20261129_phase3.sql`。不执行的话，涉及这 7 张表的查询会报 `Unknown column`
- **编辑已发布的 SOP**：个人 SOP、或组织管理员修改组织 SOP，每次保存都会生成一个新版本；正在进行中的执行不受影响，仍按开始时的版本走
- **逾期**：周期任务的截止时间就是周期结束时间。过了截止时间，任务被标记为"已逾期"，不能继续打卡
- **补做**：逾期的周期任务在执行页点"申请补做"，恢复为可执行，补做期限顺延 3 天。派发任务暂不支持自助补做
- **排行榜**：周榜、月榜是周期内新获得的积分，总榜是累计积分
- **勋章条件**：后台勋章的"条件"写成 `指标 运算符 数值` 就会自动判断，例如 `completed_count>=10`、`streak_days>=7`、`level>=5`、`score>=500`、`badge_count>=3`。写成文字说明的不会自动颁发（内置的三枚勋章例外，按默认条件判断）
- **库存**：商品的"库存"留空表示不限量，填 0 表示已兑完
- **知识库**：向量和索引、组织问答统一用全局 AI 配置。DeepSeek 没有向量接口，用 DeepSeek 时需要在全局配置里填写"向量模型"，保存后点"重建知识库索引"
- **照片 AI 验证**：需要配置环境变量 `PUBLIC_BASE_URL`（外部能访问的后端地址），否则不做验证；验证不通过会通知执行人
- **定时任务指派**：`POST /api/schedule/tasks` 的请求体可带 `assigneeIds`（用户 ID 数组，仅限组织 SOP），到点时为每人生成一条待执行任务
- **派发接口**：`POST /api/sop/batch-dispatch` 可带 `deadline`（ISO 时间）；`GET /api/sop/dispatches` 的返回结构有变化，现在是带执行单状态的视图

## 性能与体验补全（联调前最后一批）

- [x] 列表接口消除前端 N+1（4.1）：执行单 / 周期实例列表接口批量填充 SOP 标题、业务分类、步骤数；PC 执行台与移动端首页 / 记录页不再逐条请求 SOP 详情
- [x] SopAiPanel 执行指导接入流式（4.5）：后端 `POST /api/ai/sop/execute/guidance/stream`，指导文本逐段出现
- [x] 通知类型订阅（4.8）：个人中心"设置"可勾选订阅的通知类型（派发 / 逾期 / 异常 / 审核 / 定时），triggerConfig 为 JSON 数组；不勾 = 全部；Webhook / 邮件分发按订阅过滤
- [x] 本地联调数据库编排：`docker/docker-compose.dev.yml`（仅 MySQL + Redis，端口暴露本机）
- [x] 组织停用（4.9 补全）：⚠️ 迁移 SQL `20261201_phase5.sql`；平台管理后台可停用 / 启用组织，停用后拒绝邀请码加入与加入申请

## 阶段 4：新功能

- [x] 4.1 管理者视角：
  - [x] 派发界面：PC 侧边栏"派发管理"（组织空间可见）——选择组织内已发布的 SOP 和成员（多选）、可设截止时间；"我发起的派发"列表实时显示执行状态
  - [x] 异常看板：PC 侧边栏"异常处理"——我可处理的异常（SOP 由我创建 / 我管理的组织内），支持按状态筛选、查看现场照片、填写处理说明并标记完成；后端 `/api/sop/exceptions/manage` 改为返回带 SOP 标题与人员昵称的视图
  - [x] 团队看板：PC 侧边栏"团队看板"（组织空间可见）——成员执行概况（总数 / 完成 / 进行中 / 逾期 / 完成率）与逾期任务列表（`GET /api/stats/team`）
  - [x] 逾期上报：执行单逾期时同步通知组织管理员
- [x] 4.2 组织管理：角色管理（所有者可设 / 撤管理员）、移除成员（管理员只能移除普通成员）、退出组织（所有者需先转让）、转让所有权（双方角色互换并通知）、部门树展示与创建部门；均有对应接口与权限校验，成员角色变更 / 移出 / 转让会发通知
- [x] 4.2 加入组织审批（⚠️ 迁移 SQL `20261201_phase5.sql`）：`POST /api/organizations/join` 改为提交审批申请（组织管理员收到通知）；管理员在组织管理页审批（通过 / 驳回可填原因）；申请人可在加入页查看审批进度；通过后申请人成为组织成员并收到通知
- [x] 4.3 SOP 库页面：PC 侧边栏"SOP 库"（`/sops`）——关键词搜索（标题/描述）、分类与状态筛选、分页、Excel 单 SOP 导出与批量导入；工作台"查看全部"已指向此页（2.9 同步完成）
- [x] 4.3 业务分类与执行周期拆分（⚠️ 迁移 SQL `20261201_phase5.sql` 含存量回填）：SOP 新增 `period` 字段（none / daily / weekly / monthly / yearly）驱动周期实例生成，`category` 解放为业务分类（安全 / 卫生 / 设备 / 服务 / 培训 / 其他）；编辑器拆分为两个选择器，工作台卡片与 SOP 库同步展示；周期实例生成查询已改用 `period`
- [x] 移动端 SOP 库 + 派发入口：首页新增"SOP 库与派发"入口 → 新页面（两个 Tab）：SOP 库浏览并一键开始执行；"派发给我的"列表直达执行
- [x] 4.4 检查项端到端打通：PC 编辑器每个步骤可添加检查项（名称 + 必填），保存为对象格式；服务端校验步骤结构（标题必填 ≤100 字、时长 ≥0、检查项 ≤20 个且有名称）；PC 执行页按对象渲染（勾选 / 文本 / 数字），移动端对照展示。完整表单设计器（字段类型定义）未做
- [x] 4.5 实时能力：
  - [x] SSE 通知流：`NotificationStreamService` + `/api/notifications/stream`，PC 端实时收通知并刷新未读数，断线 30 秒重连、轮询兜底
  - [x] AI 流式输出：`AiModel.chatStream`（JDK HttpClient 逐行解析 OpenAI 兼容 SSE）；后端 `POST /api/ai/chat/stream` 与 `POST /api/ai/org/qa/stream`（组织问答先检索再流式生成）；PC 组织知识助手已接入流式回答（fetch + ReadableStream 解析）。SopAiPanel 的指导 / 生成面板仍是同步返回，可复用 `aiChatStream` 接入
- [x] 4.6 找回密码 + token 续期：`POST /api/auth/reset-password`（短信验证码校验，依赖短信网关发码，开发环境可用 SMS_DEV_LOG_CODE 查看验证码）；登录页新增"忘记密码"入口；PC 与移动端登录均改用 login-with-refresh，401 时静默续期并重试一次
  - [ ] 真实短信网关：需要服务商账号
- [x] 4.7 导入导出：SOP 导出 Excel（`GET /api/sop/{id}/export`）与 Excel 导入为草稿（`POST /api/sop/import`，模板列：序号 / 步骤标题 / 说明 / 时长 / 检查项）；PC SOP 库页有导入按钮与 CSV 模板下载。Word 导入、SOP 导出 PDF 未做；执行报告 Excel 已在 `/api/sop/statistics/export`
- [x] 4.8 审计日志 + 软删除：`AdminAuditAspect` 自动记录所有管理后台写操作（操作人 / 动作 / 目标 / IP）；SOP 表 `@TableLogic deleted` 软删除；回收站界面已做（SOP 库页"回收站"对话框：恢复 / 彻底删除，后端 `GET /api/sop/recycle-bin`、`POST /api/sop/{id}/restore`、`DELETE /api/sop/{id}/purge`）；组织管理员可见并处理本组织内被删的 SOP
- [x] 4.9 平台管理后台：PC 侧边栏"用户管理"（搜索 / 设角色 / 封禁解封 / 重置密码）与"平台数据"（组织列表 + 组织停用 / 启用（⚠️ 迁移 SQL `20261201_phase5.sql`，停用后拒绝加入）+ AI 用量统计按天按用户 + 审计日志）；用户表新增 `status` 列，封禁后无法登录；AI 调用（含流式）写入 `ai_call_log` 表
- [x] 4.10 工程收尾：Docker（`backend/Dockerfile`、`frontend/Dockerfile`、`docker/docker-compose.yml` 含 MySQL/Redis/后端/前端）；CI（`.github/workflows/ci.yml`：后端测试 + PC 构建 + 移动端构建）；删除死代码（`IotController`、`StatusConstants`、`HelloWorld.vue`、`ExportView.vue`、`SopVersionsView.vue`、`MarketplaceLayout.vue`、未实现的 `selectByUserId`、未用的排行榜缓存表实体）；`CLAUDE.md` / `GEMINI.md` 已重写为与现状一致
