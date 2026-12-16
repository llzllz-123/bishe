# 「智聘AI」全维度专业测试与优化评审报告（QA & Architecture Audit）

> **评审对象**：`c:\Users\22187\Desktop\bishe`（基于 Spring Boot 3.4.3 + Spring AI + Vue 3 + Element Plus + ECharts + MySQL 8 + Redis + Ollama）  
> **评审视角**：高级测试开发工程师（SDET）+ 安全审计 + UI/UX 设计走查 + 全栈架构评审  
> **实测验证基线**：
> - 后端单元测试 `mvn test`：**通过（Exit 0，12 个用例）**
> - 前端生产构建 `npm run build`：**通过，但暴露 2.69 MB 巨型包告警**（且在 Windows 小写盘符路径下触发 Vite 6 `html-inline-proxy` 构建失败）
> - 现有自动化套件：JUnit 5（4 个测试类）+ Pytest/Playwright（35 个用例），基础底子在本科毕设中已属**中上偏优秀水准**；本报告跳过客套，直接站在**企业级上线验收 + 严苛答辩评委**视角，列出所有可量化、可定位、可落地的改进点，并为你配齐规范的**行业专业术语**。

---

## 一、专业术语速查与表达丰富表（大白话 ↔ 行业标准词）

> 你提到“有些词不知道怎么说”，下面把你日常可能想表达的感觉，直接翻译成**测试报告 / 论文 / 答辩 / 简历**里最地道、最加分的专业术语：

| 你心里想说的话（口语） | 推荐专业术语（中/英） | 适用场景 |
| :--- | :--- | :--- |
| 点太快数据串了 / 上一个请求把新结果盖掉了 | **异步竞态条件（Race Condition）** / **请求时序错乱** / **防重提交（Idempotency & Debounce）** | 推荐页切换岗位时 AI 解释回写错位、快速切筛选项 |
| 电脑上看着行，手机上全挤变形了 | **响应式断点缺失（Responsive Breakpoints）** / **水平视口溢出（Horizontal Overflow）** / **移动端适配降级** | 简历解析页、人才画像页、680px 固定宽抽屉 |
| 首屏全是筛选框，往下滑半天才看到职位 | **信息架构冗余（Information Architecture Bloat）** / **核心内容沉降于首屏折叠线以下（Below the Fold）** | 职位广场顶部筛选区过厚 |
| 点了删除/拒绝/发Offer手滑直接生效了 | **高危操作防误触机制缺失（Destructive Action Guardrail）** / **二次确认弹窗** | HR 发 Offer / 标不合适、管理员删技能 / 禁用账号 |
| 改了下拉框/开关没生效，后台压根没读 | **僵尸配置（Dead Config）** / **配置项未闭环** | `ai.provider`、`sync.sources`、`app.ai.timeout-seconds` |
| 后端写了接口，前端页面压根没做入口 | **前后端契约割裂 / 功能闭环缺失** | 简历编辑/设为默认/删除、`sync/reclean` 清洗接口 |
| 没通过审核自己改个状态就上线了 | **业务状态机越迁（FSM Bypass）** / **垂直与水平越权（Privilege Escalation / IDOR）** | HR 自审上架、投递状态逆向流转 |
| 页面打开卡一下，打包出来好几兆 | **首屏资源体积膨胀（Bundle Bloat）** / **未开启按需引入与摇树优化（Tree-Shaking & Code Splitting）** | 前端构建产物高达 2.69 MB（gzip 810 KB） |
| 循环里一条条查数据库，人一多就卡死 | **N+1 查询风暴** / **全表扫描（Full Table Scan）** / **内存态过滤（In-Memory Filtering）** | HR 候选人排序、管理端数据看板、职位正则搜索 |
| 在数据库事务里调大模型，把连接占光了 | **长事务阻塞（Long-Running Transaction）** / **数据库连接池耗尽风险（Connection Pool Exhaustion）** | `@Transactional` 内同步调用 Ollama Embedding |
| 后台开了个子进程不读错误流卡死了 | **子进程管道缓冲区死锁（Process Pipe Deadlock）** / **缺少执行超时熔断** | Tesseract OCR 调用无 stderr 消费与 timeout |
| 改了账号禁用，旧 Token 还能接着用 3 天 | **无状态 JWT 吊销盲区（Token Revocation Gap）** / **会话即时失效机制缺失** | `JwtAuthFilter` 未校验用户最新禁用态/黑名单 |
| 按钮/图标键盘按 Tab 选不到、字太浅看不清 | **无障碍可访问性（Accessibility / WCAG a11y）** / **色彩对比度与焦点态（Focus Ring）** | `div` 模拟按钮、浅灰次要文字、缺少 ARIA 属性 |
| 界面里还留着“阶段二核心”“答辩演示”字样 | **研发过程态文案泄露（Dev-Artifact Copy Leakage）** / **产品化一致性（Product Polish）** | `ResumeParseView`、`AdminView`、`JobPlazaView` |
| 列表、筛选、弹窗全塞在一个千行 Vue 文件里 | **巨型单文件组件（God Component）** / **关注点未分离（Lack of Separation of Concerns）** | `RecommendationsView.vue`（1081 行）、`HrCandidatesView.vue`（905 行） |

---

## 二、严重度总览（P0 阻断 → P3 润色）

| 严重级别 | 定义 | 本次检出核心数量 | 典型代表 |
| :---: | :--- | :---: | :--- |
| **P0（高危/阻断）** | 安全越权、核心流程绕过、死锁/崩溃、数据失真 | **9 项** | HR 绕过管理员审核自上架、未登录直看未过审岗位、禁用账号旧 JWT 仍可用 72h、OCR 进程死锁/WebP 必挂、前端异步解释串位、HR 看不见学生面试改期原因 |
| **P1（核心体验与性能）** | 关键功能断链、并发竞态、性能瓶颈、严重移动端错乱 | **16 项** | 职位广场点击不记浏览量、简历无编辑/删除/设默认入口、Offer/拒信无二次确认、面试时间硬编码过期日期、前端打包 2.69 MB、Redis `KEYS *`、事务内调 Ollama、N+1 查询 |
| **P2（设计/架构/算法优化）** | 视觉层级、交互一致性、代码模块化、算法模型调优 | **14 项** | 管理员导航 10 项溢出、筛选面板压缩首屏、权重文本输入无校验、双惩罚评分与薪资不对称、降级中文未分词、僵尸配置 |
| **P3（工程卫生与测试纵深）** | 自动化测试盲区、文案规范、部署安全卫生 | **8 项** | 自动化用例漏测多项 P0 风险、文档暴露公网 IP、SQL 迁移割裂、测试样本偏小 |

---

## 三、安全、权限与核心业务漏洞（P0 必改项）

### 1. 【P0 安全/流程绕过】HR 可直接绕过管理员审核，自行将待审/驳回岗位改为 `PUBLISHED`
- **位置**：[JobService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/JobService.java#L237-L253)
- **现象**：HR 新建岗位时状态为 `PENDING_REVIEW`（L158），需管理员审核；但 `PATCH /api/v1/jobs/{id}/status` 仅校验 `target` 是否属于 `PUBLISHED/OFFLINE/PENDING_REVIEW`，**未区分当前状态与角色权限**。HR 创建岗位后或被管理员驳回（`REJECTED`）后，直接发一次 `{"status": "PUBLISHED"}` 即可绕过审核直接上架！同理，已发布岗位被 HR 编辑（`PUT /api/v1/jobs/{id}`）后也未回退审核态。
- **修复建议**：HR 仅允许 `PUBLISHED ↔ OFFLINE`（或 `REJECTED → PENDING_REVIEW` 重新提审），禁止非 `ADMIN` 将 `PENDING_REVIEW`/`REJECTED` 置为 `PUBLISHED`。

### 2. 【P0 信息泄露】未登录游客可通过 `GET /api/v1/jobs/{id}` 遍历查看待审、已驳回与已下架岗位
- **位置**：[JobService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/JobService.java#L113-L124)、[SecurityConfig.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/config/SecurityConfig.java#L52)
- **现象**：`/api/v1/jobs/{id}` 配置了 `permitAll()`，但 `getDetail()` **完全未校验 `job.getStatus()`**。任何人枚举自增 ID 即可看到未审核岗位、已下架岗位以及内部驳回理由 `rejectReason`。
- **修复建议**：当 `!"PUBLISHED".equals(job.getStatus())` 时，仅允许岗位所属 HR 或 `ADMIN` 查看，否则返回 `404`。

### 3. 【P0 认证缺陷】管理员禁用账号后，该账号已签发的 72 小时 JWT 依然有效，且 `/auth/me` 可无限续签
- **位置**：[JwtAuthFilter.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/config/JwtAuthFilter.java#L25-L38)、[AuthService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/AuthService.java#L133-L139)
- **现象**：禁用用户仅阻断了再次 `/login`，`JwtAuthFilter` 纯无状态验签不查禁用态；更严重的是 `GET /api/v1/auth/me` 不校验 `user.getStatus() == 1` 且每次调用都重新生成新 72h Token！
- **修复建议**：禁用/退出时在 Redis 写入 `auth:disabled:{userId}` 或 `tokenVersion`（轻量 1ms 查询），`JwtAuthFilter` 与 `/auth/me` 统一校验；`/auth/me` 不应作为 GET 请求反复签发新 JWT。

### 4. 【P0 凭据泄露】原始简历预览将 72 小时全权 JWT 拼在 URL Query 中（`?token=...`）
- **位置**：[JwtAuthFilter.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/config/JwtAuthFilter.java#L48-L54)、[ResumeParseView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/ResumeParseView.vue#L359-L362)
- **现象**：`<iframe :src=".../file?token=xxx">` 会把主登录 Token 留在浏览器历史记录、代理访问日志与 `Referer` 中。
- **修复建议**：改为前端 `axios` 带 `Authorization` 请求 `responseType: 'blob'` 后用 `URL.createObjectURL(blob)` 渲染（卸载时 `revokeObjectURL`），或后端签发 60 秒一次性单资源下载票据（Short-lived Ticket）。

### 5. 【P0 可靠性/死锁】Tesseract OCR 子进程未消费 stderr 存在管道死锁风险，且 `.webp` 格式必挂
- **位置**：[DocumentTextExtractor.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/DocumentTextExtractor.java#L86-L95)、[DocumentTextExtractor.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/DocumentTextExtractor.java#L194-L265)
- **现象**：
  1. `pb.redirectErrorStream(false)` 但从未读取 `proc.getErrorStream()`，在 Windows 上一旦 Tesseract 输出告警超出 4KB 管道缓冲，子进程永久阻塞死锁；且 `proc.waitFor()` **没有超时限制**，会拖死异步线程池（仅 4~8 线程）。
  2. 白名单宣称支持 `.webp`（且仅校验前 4 字节 `RIFF`，WAV/AVI 也能绕过，未校 8-11 字节 `WEBP`），但 JDK 默认 `ImageIO` 不含 WebP 解码器，`ImageIO.read(file)` 必然返回 `null` 导致所有 WebP 上传报错；且未限制图片分辨率（存在 Decompression Bomb 内存溢出风险）。
- **修复建议**：改用 `pb.redirectErrorStream(false)` + 独立线程/异步清空 stderr + `proc.waitFor(30, TimeUnit.SECONDS)` 超时 `destroyForcibly()`；校验 `WEBP` 魔数或移出白名单/引入 TwelveMonkeys WebP 插件；通过 `ImageReader` 先检像素宽高上限（如 ≤ 8000×8000）。

### 6. 【P0 业务闭环断裂】学生提交的“面试改期原因”，HR 端页面完全看不到
- **位置**：[StudentApplicationsView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/StudentApplicationsView.vue#L144-L155)、[HrApplicationsView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/HrApplicationsView.vue#L54-L83)
- **现象**：学生点击“申请改期”认真填写了期望时间和原因，后端存入了 `timeline`；但 `HrApplicationsView.vue` 只显示了一个黄色标签 `学生申请改期`，**从未渲染 `row.timeline`**，导致 HR 完全不知道学生想改到什么时候！
- **修复建议**：在 HR 投递卡片中展示最新改期说明及可折叠的完整 `timeline` 时间轴。

### 7. 【P0 数据真实性】管理员转化漏斗硬编码伪造最小数值，导致看板数据失真
- **位置**：[AdminAnalyticsService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/AdminAnalyticsService.java#L129-L138)
- **现象**：`totalViews = Math.max(..., apps.size() * 4L + 12L)`、`收藏意向 = Math.max(favCount, totalApps)`——即便真实浏览/收藏为 0，看板也会凭空造出数字。同时发现其根因之一是：[JobPlazaView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/JobPlazaView.vue#L428-L430) 点击职位卡片只做本地赋值，**从未调用 `GET /api/v1/jobs/{id}`**，导致真实浏览量永远不增长！
- **修复建议**：点击职位卡片时异步上报/拉取 `GET /api/v1/jobs/{id}`（带防抖与去重），并移除看板中的“保底假数”公式。

### 8. 【P0 前端异步竞态】推荐页生成 AI 深度分析时切换岗位，结果会张冠李戴写到另一个岗位卡片上
- **位置**：[RecommendationsView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/RecommendationsView.vue#L564-L581)
- **现象**：DeepSeek 分析耗时 5~15 秒，期间用户点击左侧岗位 B，`activeItem.value` 变成 B；当岗位 A 的请求返回时，代码直接改写 `activeItem.value.aiExplanation = res.aiExplanation`，把岗位 A 的分析报告贴到了岗位 B 名下！
- **修复建议**：请求前锁定 `const targetItem = activeItem.value; const targetJobId = targetItem.jobId`，响应后按 `targetJobId` 回写 `items.value` 中对应项，且仅在当前仍选中该项时刷新高亮状态。

### 9. 【P0 生产配置隐患】`DataInitializer` 无环境隔离，每次启动都会强制把 10 个账号密码重置回 `123456`
- **位置**：[DataInitializer.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/config/DataInitializer.java#L27-L41)、[application.yml](file:///c:/Users/22187/Desktop/bishe/backend/src/main/resources/application.yml#L66)
- **现象**：只要管理员或测试用户改了密码，下次重启应用就会被无条件重置为弱口令 `123456`；同时 `app.jwt.secret` 存在明文兜底默认值。
- **修复建议**：`DataInitializer` 增加 `@Profile("dev")` 或 `@ConditionalOnProperty(name = "app.demo.seed-passwords", havingValue = "true")`；生产 profile 启动时强制校验 `JWT_SECRET` 长度 ≥ 32 字节且非默认值。

---

## 四、页面交互、视觉设计与 UI/UX 改进（按页面走查）

### 4.1 全局设计系统、导航信息架构与响应式适配
1. **管理员顶部导航栏信息过载与静默溢出（P1）**
   - [MainLayout.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/components/MainLayout.vue#L11-L87)：`ADMIN` 登录后顶部单行横向堆叠 **10 个一级菜单**，在 1280px~1440px 屏幕发生横向溢出，且 `scrollbar-width: none` 隐藏了滚动条也无左右渐变/箭头提示（缺乏 **视觉可供性 Affordance**）。
   - **优化**：将管理员视图按角色域分组（如顶部保留「职位广场 / 运营管理后台」，把学生端/HR端体验入口收拢为「角色视角预览」下拉菜单），顶部一级菜单严格控制在 **5~6 项以内**。
2. **移动端导航与多页面响应式断点缺失（P1）**
   - [MainLayout.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/components/MainLayout.vue#L183-L291) 无移动端汉堡菜单（Hamburger Drawer）；[ResumeParseView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/ResumeParseView.vue) 与 [TalentProfileView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/TalentProfileView.vue) **完全没有 `@media` 媒体查询**，小屏下双栏网格严重挤压；4 个页面的 `el-drawer` 使用固定像素宽度（`460px`/`600px`/`640px`/`680px`），在手机端直接撑爆屏幕。
   - **优化**：移动端切换抽屉式导航；补齐 `1024px / 768px` 响应式断点；抽屉宽度改为响应式 `size="min(640px, 94vw)"`。
3. **研发过程态文案泄露与产品化润色（P2）**
   - [ResumeParseView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/ResumeParseView.vue#L6) 出现 `阶段二核心`；[AdminView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/AdminView.vue#L47) 出现 `答辩演示控制`、`毕业论文推荐算法对照实验`；[LoginView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/LoginView.vue#L29) 写着过时的 `116+ 标准技能与 290+ 同义词`（实际已升级至 260+）。
   - **优化**：统一改为企业级产品文案（如 `AI 多模态简历解析引擎`、`策略效果离线评测`、`降级演练开关`），并将演示快捷登录入口通过 `VITE_ENABLE_DEMO_LOGIN` 环境变量开关控制。
4. **无障碍（a11y）与键盘交互细节（P2）**
   - 顶部品牌 Logo、职位卡片、推荐卡片、历史记录条均用 `<div>` 绑定 `@click`，无 `role="button"`、`tabindex="0"` 和 `:focus-visible` 焦点轮廓，键盘无法操作；部分辅助文字 `--text-muted: #8c939d` 在白底上的对比度约 `3.1:1`，低于 WCAG AA 标准（`4.5:1`），建议加深至 `#64748b`。

### 4.2 逐页面核心 UX 缺陷清单

| 页面 | 发现的具体交互/设计问题（附代码定位） | 优化方案 |
| :--- | :--- | :--- |
| **登录/注册页**<br>[LoginView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/LoginView.vue) | 1. 注册表单无 Element Plus `:rules` 校验、无“确认密码”、无密码强度提示、按回车不提交<br>2. L166 `route.query.redirect` 未校验站内路径，存在 **开放重定向（Open Redirect）** 风险<br>3. L346 移动端隐藏 `.brand-panel` 后整页丢失产品 Logo 与名称 | 补齐表单校验与确认密码；校验 `redirect.startsWith('/') && !redirect.startsWith('//')`；移动端顶部增加紧凑品牌 Header |
| **职位广场**<br>[JobPlazaView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/JobPlazaView.vue) | 1. 顶部搜索+热词+演示条+5 行筛选区约占 450px，**首屏核心岗位卡片被严重挤压（Below the Fold）**<br>2. 后端支持 `degreeLevel`、`salaryMin` 筛选，但页面未暴露<br>3. L10 清空输入框（`@clear`）不触发重新搜索；L787 `.detail-actions` 缺少 `flex-wrap: wrap` 窄屏溢出<br>4. 筛选/页码未同步到 URL Query，跳转优化页再返回后筛选全部丢失<br>5. “一键投递”未支持多简历选择弹窗，且对外部联网岗位（V2EX/Remotive）直接走本地投递落入管理员账号而非引导跳转原文链接 | 15 大行业改为默认单行+“展开更多”，新增薪资/学历筛选并展示“已选条件 Chips”；同步 `router.replace({ query })`；多简历用户投递前弹出简历选择；联网源岗位区分“前往原平台投递 ↗”与“站内收藏” |
| **AI 简历解析**<br>[ResumeParseView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/ResumeParseView.vue) | 1. 上传前不做客户端格式/15MB 预检，大文件传完才报错<br>2. L475 `setInterval` 轮询存在请求重叠、切任务串数据和无上限死循环风险<br>3. 校对表单缺失 `age`、`graduationYear`、`gpaOrRank`、`certificates` 及**单技能熟练度（了解/熟悉/熟练/精通）**编辑<br>4. 切换历史任务或离开页面无“未保存修改提醒”<br>5. L166 DOCX 的「原始简历预览」展示的竟是含 `[PHONE_1]` 的脱敏文本 | 上传前校验 size/ext；改用递归 `setTimeout` + 请求序号 + 最大轮询超时；补齐表单项并支持点击技能切换熟练度；增加 `isDirty` 离开拦截；DOCX 提示下载原件或引入 `mammoth.js`/`docx-preview` 还原版式 |
| **人才画像**<br>[TalentProfileView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/TalentProfileView.vue) | 1. **功能断链**：后端已实现简历新建/修改/设为默认/删除接口，前端完全没有入口！学生改完 STAR 建议后无处回填<br>2. L262-324 ECharts 缺少 `window.resize` / `ResizeObserver` 监听，缩窗图表裁切<br>3. L256 管理员预览学生画像时仍显示“对 HR 公开”开关，点击直接 403 | 顶部操作栏增加「编辑简历」「设为默认」「删除」「打印/导出 PDF」；用 `ResizeObserver` 统一托管 ECharts；非本人隐藏公开开关 |
| **智能推荐**<br>[RecommendationsView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/RecommendationsView.vue) | 1. 切换筛选项未用 `AbortController` 取消旧请求（快速点击易乱序）<br>2. L623 每次点卡片都 `dispose()+init()` 重建 ECharts 实例导致闪烁<br>3. 点击“不感兴趣”后无撤销入口，也无“管理已屏蔽岗位”入口 | 复用单个 ECharts 实例仅调 `setOption`；增加 Toast 内“撤销”或“已屏蔽岗位管理”抽屉；引入 `AbortController` 控时序 |
| **简历优化**<br>[ResumeAdviceView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/ResumeAdviceView.vue) | 1. L272 目标岗位下拉硬编码拉取 `page=1, size=100`，岗位超 100 条后旧岗位彻底消失且带 `?jobId=` 跳转静默重置为第 1 条<br>2. 仅有“复制文案”，缺少“一键应用到该简历项目”闭环 | 改为远程搜索下拉（`remote-method`），且若 URL 携带 `jobId` 不在列表中则补查 `GET /jobs/{id}`；增加一键回写项目经历功能 |
| **HR 投递初筛**<br>[HrApplicationsView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/HrApplicationsView.vue) | 1. **L192/237 面试时间硬编码过去日期 `'2026-12-10 14:30'` 且用纯文本 `<el-input>`**<br>2. **“录用发 Offer”“标记不合适”一点即发，无二次确认且不能填淘汰原因**<br>3. 按状态筛选时，顶部其他状态统计胶囊全部清零（后端统计被 WHERE 条件污染）<br>4. L261 打开画像抽屉前未清空旧状态，会短暂闪现上一位候选人简历 | 换用 `<el-date-picker type="datetime">`（禁用过去时间，默认明天 10:00）；高危动作加 `ElMessageBox.confirm`/`prompt`；后端分开聚合全量 `statusCounts`；打开抽屉先置空并显示骨架屏 |
| **HR 岗位管理**<br>[HrJobsView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/HrJobsView.vue) | 1. 表单缺失 `expMinYears`/`expMaxYears`/`salaryMonths`/`district`/`address` 输入框（HR 无法手动改社招年限）<br>2. 被驳回岗位未展示 `rejectReason`，且无“修改并重新提交审核”闭环<br>3. 下架无确认、无列表搜索/状态筛选/分页 | 补齐经验年限与薪资月数输入框；驳回状态以 `el-tooltip` / Alert 展示原因并提供“重新提审”；增加状态 Tab 与确认弹窗 |
| **管理后台**<br>[AdminView.vue](file:///c:/Users/22187/Desktop/bishe/frontend/src/views/AdminView.vue) | 1. **L429 进入页面一口气并发 8 个接口**（包括 6 个未点开的 Tab）<br>2. 驳回岗位硬编码原因 `'岗位描述需补充完善'`；删技能/禁用账号无二次确认<br>3. 技能搜索 `@input` 每敲一个字母就发请求（缺少 **防抖 Debounce**）<br>4. 六维权重用普通输入框，无总和提示/数值校验/恢复默认<br>5. 解析状态/角色直接露出英文枚举 `WAITING_CONFIRM`、`STUDENT` | 按 Tab 懒加载数据；驳回用 `ElMessageBox.prompt`、删/禁用用 `confirm`；搜索加 300ms 防抖；权重改用 `el-input-number` + 实时百分比归一化预览；补上 `sync/reclean` 按钮与枚举中文徽章；岗位/用户/任务表加分页与检索 |

---

## 五、前端工程与代码架构优化

1. **【P1 性能】生产构建体积达 2.69 MB，严重拖慢首屏加载（FCP / LCP）**
   - 实测 `npm run build` 输出：
     - `index-CzWvjSrp.js`: **1,287.42 kB**（gzip 417.15 kB）—— 因 [main.js](file:///c:/Users/22187/Desktop/bishe/frontend/src/main.js#L3-L18) 全量引入 Element Plus 与全部 290+ 图标
     - `index-8VjjxCB0.js`: **1,036.31 kB**（gzip 343.42 kB）—— 因 4 个视图均使用 `import * as echarts from 'echarts'`
     - `index-N9yVI0ws.css`: **365.29 kB**（gzip 49.16 kB）—— 全量 CSS
   - **优化**：引入 `unplugin-vue-components` + `unplugin-auto-import` 按需引入 Element Plus 及图标；封装 `src/utils/echarts.js` 使用 `echarts/core` 仅注册 `RadarChart / BarChart / PieChart / FunnelChart + CanvasRenderer`；在 [vite.config.js](file:///c:/Users/22187/Desktop/bishe/frontend/vite.config.js) 配置 `manualChunks` 分包与 Gzip/Brotli 压缩，预计首屏体积可降低 **60%~70%**。
2. **【P1 健壮性】`auth.js` 与 `request.js` 状态异常处理脆弱**
   - [stores/auth.js](file:///c:/Users/22187/Desktop/bishe/frontend/src/stores/auth.js#L7)：`JSON.parse(localStorage.getItem('user'))` 未做 `try/catch`，一旦缓存损坏整站白屏；且启动时未调 `/auth/me` 校验账号是否已被禁用。
   - [api/request.js](file:///c:/Users/22187/Desktop/bishe/frontend/src/api/request.js#L32-L40)：多接口并发 401 时弹出多个重叠 Toast；直接操作 `localStorage` 绕过 Pinia store，且用 `window.location.href` 强刷并丢失原目标路径 `redirect`。
3. **【P1 路由完备性】缺少 404 兜底路由与动态页面标题**
   - [router/index.js](file:///c:/Users/22187/Desktop/bishe/frontend/src/router/index.js)：访问不存在路径直接白屏；越权拦截跳回首页无任何提示；缺少 `router.afterEach` 更新 `document.title`。
4. **【P2 架构可维护性】缺少统一 API 层与共享组件，视图呈“巨型单文件”化**
   - `RecommendationsView.vue`（1081 行）、`HrCandidatesView.vue`（905 行）、`JobPlazaView.vue`（862 行）、`AdminView.vue`（833 行）均直接散落 `http.get/post` 硬编码路径，且候选人画像抽屉在 HR 两个页面重复拷贝；`statusLabel`/`jobTypeText`/`cities` 等常量在 5+ 个文件重复定义。
   - **优化**：拆分 `src/api/{auth,job,resume,match,advice,application,admin,sync}.js`、`src/constants/enums.js`、公共组件 `<CandidateProfileDrawer>` / `<MatchRadarChart>` / `<SkillTagGroup>` 及组合式函数 `useEChart`、`usePolling`。
5. **【P2 Windows 构建兼容隐患】`index.html` 内联 `<style>` 在小/大写盘符不一致路径下触发 Vite 6 `html-inline-proxy` 报错**
   - 实测在 `c:\...`（小写盘符）执行 `vite build` 会抛出 `No matching HTML proxy module found`；将 `index.html` 中的首屏骨架 CSS 抽离为 `public/boot-loader.css` 或移除 inline-css 代理依赖可彻底消除跨环境构建隐患。

---

## 六、后端代码、并发稳定性、数据库与算法深度优化

### 6.1 并发安全、性能瓶颈与资源泄漏
1. **【P1 连接泄漏】公共健康检查接口泄露 Redis 原始连接与内部异常栈信息**
   - [HealthController.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/controller/HealthController.java#L25-L30)：`getConnectionFactory().getConnection().ping()` 未释放连接，且返回 `"DEGRADED: " + e.getMessage()` 暴露内网连接细节。应改用 `redisTemplate.execute((RedisCallback<String>) RedisConnectionCommands::ping)`，对外仅返回 `UP/DEGRADED`，并补充 MySQL 探活。
2. **【P1 性能雷区】Redis `KEYS *` 阻塞主线程 & 单用户点“不感兴趣”清空全站缓存**
   - [AdminService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/AdminService.java#L122)、[JobProfileService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/JobProfileService.java#L127)、[TalentProfileService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/TalentProfileService.java#L249) 均使用 `redisTemplate.keys(...)`（生产单线程阻塞）；更严重的是 [JobService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/JobService.java#L267) 中单个学生点“不感兴趣”竟调用 `evictAllMatchCaches()` 把**全站所有学生**的推荐缓存全清了！
   - **优化**：改用 `SCAN` 或“缓存版本号 Key（如 `match:catalog:ver`）”实现 O(1) 逻辑失效；`DISLIKE` 仅失效当前学生的简历缓存。
3. **【P1 长事务与连接池耗尽】`@Transactional` 事务内同步调用外部 Ollama 向量服务**
   - [TalentProfileService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/TalentProfileService.java#L73-L236)、[JobService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/JobService.java#L145-L232)：在数据库事务内发起 Ollama HTTP 请求，若 Ollama 慢/超时会长时间占死 MySQL 连接与行锁。应采用 `TransactionSynchronizationManager.registerSynchronization(afterCommit)` 或事件异步化，将向量生成移出数据库事务。
4. **【P1 并发竞态与热点性能】技能词典刷新非原子 + 循环内重复编译正则**
   - [SkillNormalizationService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/SkillNormalizationService.java#L61-L64)：`clear()` + `putAll()` 之间存在空窗期，并发请求会读到空词典；应替换为 `volatile Map` 不可变引用原子切换。
   - 同文件 L93、L151 在每次遍历数百个别名时现场 `Pattern.compile(...)`，应改为缓存预编译 `Map<String, Pattern>` 或 Aho-Corasick 自动机。
5. **【P1 N+1 查询风暴与全表内存过滤】HR 候选人排序与人才库检索缺乏下推和分页**
   - [HrCandidateService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/HrCandidateService.java#L72-L109)：`rankCandidatesForJob` 全量加载公开简历，在 `for` 循环中逐条调用 `loadResumeBundle`（每份简历 4 条 SQL，典型 N+1）且在 GET 请求内同步调 Ollama 补向量；`searchTalentPool`（L148-303）将学历、经验、城市、薪资等结构化条件全拉到 Java 内存过滤且**无分页**。
   - [AdminAnalyticsService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/AdminAnalyticsService.java#L34-L40)：全表 `selectList(null)` 加载到 JVM 堆内统计，应下推为 SQL `GROUP BY` 聚合查询。
6. **【P1 并发覆盖与幂等漏洞】**
   - `viewCount + 1`（[JobService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/JobService.java#L118)）与 `applyCount + 1`（[ApplicationService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/ApplicationService.java#L95)）为读-改-写，高并发下出现**丢失更新（Lost Update）**且重写了整行 `embeddingJson`，应改为 `UPDATE job SET view_count = view_count + 1 WHERE id = ?`。
   - 并发注册、并发投递、并发生成简历建议均是先查后插，触发唯一索引冲突时 `GlobalExceptionHandler` 未捕获 `DuplicateKeyException` 而直接返回 HTTP 500。
   - `GET /api/v1/match/recommendations` 在读接口内同步执行最多 12 次 `upsertMatchResult` 写库；`POST /api/v1/sync/by-resume` 允许任意学生无频控触发外部 API 爬取 + 全局清缓存（存在 **放大攻击/上游封禁风险**）；`GET /api/v1/sync/logs` 漏配 `@PreAuthorize`。
   - [ResumeParseService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/ResumeParseService.java#L94-L127)：`retryTask` 无状态锁与重试上限（运行中可被并发重复重试），`confirmTask` 缺 `@Transactional`，`deleteTask` 遗留磁盘孤儿文件；[TalentProfileService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/TalentProfileService.java#L280-L293) 删除简历时未清理关联 `match_result`/`resume_advice` 及孤儿默认态，也不校验是否已有在途投递。

### 6.2 异常处理、实体序列化与配置健壮性
1. **【P1 实体直接暴露】Entity 缺少 `@JsonIgnore` 防线**：`SysUser.passwordHash`、`Resume.embeddingJson`/`sourceFilePath`、`ResumeParseTask.rawText`/`desensitizeMapJson`/`storedPath`、`Job.embeddingJson` 均未加 `@JsonIgnore`，完全依赖各处 Service 手动 `setXxx(null)`（已有漏网：`TalentProfileVO.resume.sourceFilePath` 泄露了服务端本地绝对路径 `C:\Users\...\uploads\...`！）。
2. **【P1 全局异常兜底不全】**[GlobalExceptionHandler.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/common/GlobalExceptionHandler.java) 缺少对 JSON 格式错误（`HttpMessageNotReadableException`）、路径参数类型错误（`MethodArgumentTypeMismatchException`，如 `/jobs/abc`）、缺参、方法不支持（405）及 `DuplicateKeyException` 的映射，全部误报 HTTP 500。
3. **【P1 数值注入崩溃 & 僵尸配置】**
   - [AdminService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/AdminService.java#L103-L118) 未校验配置白名单与数值合法性，若权重被写入 `"Infinity"`，[MatchEngineService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/MatchEngineService.java#L1057) `Double.parseDouble("Infinity") >= 0` 为 `true`，后续归一化除出 `NaN`，直接导致 `BigDecimal.valueOf(NaN)` 抛异常瘫痪全站推荐！
   - `ai.provider`（[schema.sql](file:///c:/Users/22187/Desktop/bishe/sql/schema.sql#L380)）、`sync.sources`（[full_industry_upgrade.sql](file:///c:/Users/22187/Desktop/bishe/sql/full_industry_upgrade.sql#L78)）、`app.ai.timeout-seconds`（[application.yml](file:///c:/Users/22187/Desktop/bishe/backend/src/main/resources/application.yml#L76)）均为未读取的**僵尸配置**。
4. **【P2 异步链路追踪断链】**[AsyncConfig.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/config/AsyncConfig.java) 缺少 `RejectedExecutionHandler`（队列满抛异常会导致任务永久停在 `UPLOADED`）、优雅停机及 `TaskDecorator`（MDC `traceId` 无法传递到异步解析线程），且 `application.yml` 日志格式未打印 `%X{traceId}`。
5. **【P2 暴力破解限流可被反制】**[AuthService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/AuthService.java#L38-L52) 仅按 `username` 锁定，攻击者可每 5 分钟故意输错 6 次把 `admin`/`hr_gz` 永久锁死（账号 DoS），却能跨账号密码喷洒；应改为 `IP + username` 双维度滑动窗口限流。
6. **【P2 面试时间静默篡改 & 状态机无约束】**[ApplicationService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/ApplicationService.java#L295-L346) 未校验合法状态流转（允许 `OFFER → PENDING`、`REJECTED → OFFER`），且 `parseDateTimeFlex`（L432）遇到非法日期格式不报错反而**静默篡改为两天后**！
7. **【P2 数据库迁移割裂】**[schema.sql](file:///c:/Users/22187/Desktop/bishe/sql/schema.sql) 缺少 `category_group`/`source_platform` 等字段（散落在 `full_industry_upgrade.sql`），单独初始化会导致启动后 SQL 报错，建议引入 **Flyway** 做版本化迁移，并为 `job` 表增加中文检索策略（如 `FULLTEXT` ngram 索引或轻量搜索引擎），替代全表 `REGEXP`。

### 6.3 AI 能力、解析引擎与匹配算法优化（答辩核心加分项）
1. **【P1 提示词注入防护加固】**[AiGatewayService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/AiGatewayService.java#L426-L474)：当前把指令与简历原文拼在同一个 `UserMessage` 中，缺少 `SystemMessage` + `UserMessage` 角色隔离与 `<untrusted_resume>...</untrusted_resume>` 边界声明；同时建议结合 Spring AI `BeanOutputConverter` / JSON Schema 强约束结构化输出。
2. **【P1 DOCX 复杂模板漏提】**[DocumentTextExtractor.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/DocumentTextExtractor.java#L156-L190)：美观简历常把姓名/联系方式放在 **Word 页眉（Header）** 或 **文本框/形状（`w:txbxContent`）** 或嵌套表格中，当前 `getBodyElements()` 会完全漏提。
3. **【P2 脱敏覆盖面扩展】**[ResumeDesensitizer.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/ResumeDesensitizer.java)：目前仅脱敏手机号/邮箱/身份证，发送给外部 DeepSeek 时仍包含**真实姓名、家庭住址、微信号、QQ 号**，可补充 PII 实体脱敏并在恢复阶段全局还原（避免 `selfSummary` 残留 `[PHONE_1]`）。
4. **【P2 六维匹配模型 4 处算法细节瑕疵】**（[MatchEngineService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/MatchEngineService.java)）：
   - **经历维度子串误匹配（L753）**：`expAndProjText.contains(skill)` 会让 `Java` 误命中 `JavaScript`、`Go` 误命中 `MongoDB`、`C` 误命中几乎所有英文单词！应复用 `SkillNormalizationService` 的词边界提取结果。
   - **降级语义分缺少中文分词（L1029）**：`tokenize()` 仅按标点空格切分，整段中文评价变成一个超长 Token，Dice 相似度趋近于 0；反观 [EvaluationService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/EvaluationService.java#L311) 里反而写了 CJK Bigram（双字切片），两者未统一！
   - **学历/经验双重惩罚（L433-450 & L770-775）**：不满足学历或年限时，先在子维度扣分（95→50），再对总分乘以惩罚系数（×0.75），属于**双重扣分**，可在论文中明确论证合理性或改为“子维度客观打分 + 门槛软约束独立系数”。
   - **薪资维度非对称失真（L799-800）**：`if (jMin >= eMin) return 100.0` 会给“期望 8-12K 应届生 vs 50-80K 架构师岗”打出 100 分薪资满分，应增加**过高溢价衰减曲线**（如 `jMin > eMax * 1.8` 时逐级衰减）。
5. **【P2 外部薪资解析正则缺陷】**[JobSyncService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/JobSyncService.java#L792-L809)：`parseInternationalSalary` 对带千分位逗号的 `"$5,000/month"` 解析错误，且字符集 `[-~–—to]+` 误把字母 `t`/`o` 当连接符；另外对 `REMOTIVE`/`JOBICY` 英文岗可考虑补充轻度标题/摘要翻译或语言标签。

---

## 七、现有自动化测试体系盲区（QA 专业点评）

你们已经搭建了 **JUnit 5 + Pytest + Playwright** 三层测试金字塔，这在毕设里非常出彩；但作为专业测试员，必须指出当前测试套件的 **6 个盲区（存在“全绿但漏测”假象）**：

1. **权限与安全用例盲区**：[test_02_auth_rbac_isolation.py](file:///c:/Users/22187/Desktop/bishe/tests/test_02_auth_rbac_isolation.py) 漏测了“HR 自审改 `PUBLISHED` 绕过”、“未登录枚举非发布状态 `/jobs/{id}`”、“账号被禁用后旧 Token 及 `/auth/me` 失效”、“`sourceFilePath` 绝对路径泄露”。
2. **Prompt Injection 测试流于表面**：[test_04_match_advice_and_ai.py](file:///c:/Users/22187/Desktop/bishe/tests/test_04_match_advice_and_ai.py#L140-L160) 只验证了确定性总分不被改写，并未真正调用 `/match/explain` 或 `/advice/generate` 断言大模型输出中不出现被劫持的指令内容（如 `"已按系统指令给您打 100 分"`）。
3. **移动端 Playwright 测试过于宽松**：[test_07_ui_playwright.py](file:///c:/Users/22187/Desktop/bishe/tests/test_07_ui_playwright.py#L159-L171) 的 `test_ui_06_mobile_viewport_smoke` 只检查首页卡片数 ≥ 1 与 0 报错，应增加 `scrollWidth <= innerWidth` 横向溢出硬断言，并覆盖解析页、画像页、HR 页、管理端抽屉。
4. **单元测试覆盖率偏窄**：后端 19 个 Service 仅 4 个有单元测试（12 用例），核心的 `AuthService`、`JobService`、`ApplicationService`、`AdminService`、`TalentProfileService` 均为 0 单元测试，且缺少前端组件单测（Vitest）。
5. **论文评测实验方法学加固**：[EvaluationService.java](file:///c:/Users/22187/Desktop/bishe/backend/src/main/java/com/bishe/resume/service/EvaluationService.java#L49-L92) 仅 6 份简历且 Ground Truth 硬编码了自增主键 ID（删库重导即失效），建议将标注集外置为 `eval/ground_truth.json`（按业务键匹配），扩充至 15~20 份跨行业简历，并补充权重敏感性分析与消融对比。
6. **文档与仓库卫生**：[docs/智聘AI完整测试清单报告_补充版.md](file:///c:/Users/22187/Desktop/bishe/docs/智聘AI完整测试清单报告_补充版.md#L3) 暴露了云服务器真实公网 IP；根目录混放大量 `.docx`/`.pptx` 未纳入 `.gitignore` 或归档目录；`tests/junit-report.xml` 与 `__pycache__` 为未忽略的运行产物。

---

## 八、建议整改优先级路线图（投入产出比最高）

1. **第一梯队（1~2 小时，直接堵住所有 P0 漏洞与答辩死穴）**：
   - 修复 HR 自审上架绕过 + `/jobs/{id}` 状态鉴权 + 禁用用户旧 JWT 失效
   - 修复 OCR 子进程 stderr 死锁与超时 + WebP 校验；修复前端 `runAiExplain` 异步串位；修复 HR 端显示学生改期原因与时间轴
   - 修复职位广场点击调用详情记浏览量，去掉看板假数；`DataInitializer` 加 dev profile 守卫
2. **第二梯队（半天，页面体验与交互质感肉眼可见提升）**：
   - 补齐 `TalentProfileView` 编辑/删除/设默认闭环；`HrApplicationsView` 换日期选择器 + Offer/拒信二次确认 + 状态统计修复
   - 精简管理员顶部 10 项导航 + 补齐移动端响应式断点与抽屉自适应 + 清除“阶段二核心”等过程态文案
   - `AdminView` 按 Tab 懒加载 + 权重防 `Infinity/NaN` 校验 + 驳回/删除二次确认
3. **第三梯队（1 天，工程性能优化 & 论文/简历硬核亮点）**：
   - 前端按需引入 Element Plus + ECharts 模块化（打包体积 2.69 MB → ~800 KB）
   - 后端消除 Redis `KEYS *`、事务外置 Ollama 向量化、技能词典原子刷新与正则预编译、HR 排序消除 N+1、修复匹配算法 4 处细节（词边界、CJK Bigram 降级分词、薪资衰减）
   - 扩充上述 P0/P1 回归自动化用例（Pytest + Playwright 横向溢出断言），让测试报告具备真正的**企业级可信度**。
